package com.example.node

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.view.Surface
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process-wide coordinator for the OmniView Android Camera Node stack:
 * - RtspNodeServer (RFC 2326 + RFC 6184 H.264 RTP over TCP/UDP)
 * - AndroidCameraRtspStreamer (Camera2 + Hardware MediaCodec)
 * - CameraNodeControlServer (HTTP remote telemetry + Torch/Lens/Zoom/Siren API)
 * - Dual-layer Zero-Config Discovery (Android NsdManager mDNS + UDP Broadcast Beacon)
 * - Eco Thermal Guard (auto quality throttling when spare Android gets hot)
 *
 * All heavy lifecycle operations (Camera2 open/close, MediaCodec init/teardown, ServerSocket binds,
 * NSD registration) are strictly serialized on a single background executor so the Main/UI thread
 * NEVER blocks or triggers ANRs.
 */
class CameraNodeRuntime private constructor(private val app: Application) : CameraNodeControlHandler {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val nodeOpExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "OmniView-NodeOps").apply { isDaemon = true }
    }
    private val startInFlight = AtomicBoolean(false)

    private val _config = MutableStateFlow(CameraNodePreferences.load(app))
    val config: StateFlow<CameraNodeConfig> = _config.asStateFlow()

    private val _telemetry = MutableStateFlow(
        NodeTelemetrySnapshot(
            nodeId = _config.value.nodeId,
            nodeName = _config.value.nodeName,
            role = _config.value.role,
            ipAddress = "127.0.0.1",
            rtspPort = _config.value.rtspPort,
            controlPort = _config.value.controlPort,
            streamPath = _config.value.streamPath,
            lensFacing = _config.value.lensFacing,
            width = _config.value.resolutionPreset.width,
            height = _config.value.resolutionPreset.height,
            fps = _config.value.resolutionPreset.fps,
            bitrateKbps = _config.value.resolutionPreset.bitrateKbps,
            audioEnabled = _config.value.audioEnabled,
            requiresAuth = _config.value.requireAuth
        )
    )
    val telemetry: StateFlow<NodeTelemetrySnapshot> = _telemetry.asStateFlow()

    private val sirenController = NodeSirenController { sirenActive ->
        _telemetry.value = _telemetry.value.copy(sirenActive = sirenActive)
    }

    private val rtspServer: RtspNodeServer = RtspNodeServer(
        onClientCountChanged = { count ->
            val cur = _telemetry.value
            if (cur.activeClients != count) {
                _telemetry.value = cur.copy(activeClients = count)
            }
        },
        onKeyFrameRequested = {
            streamer.requestKeyFrame()
        }
    )

    private val streamer: AndroidCameraRtspStreamer = AndroidCameraRtspStreamer(
        context = app,
        rtspServer = rtspServer,
        onStateChanged = { update ->
            val cur = _telemetry.value
            val isNowStreaming = update.isStreaming && rtspServer.isRunning
            _telemetry.value = cur.copy(
                isStreaming = isNowStreaming,
                isStarting = if (isNowStreaming || update.error != null) false else cur.isStarting,
                lensFacing = update.lensFacing,
                torchEnabled = update.torchEnabled,
                zoomRatio = update.zoomRatio,
                width = update.width,
                height = update.height,
                previewWidth = update.previewWidth,
                previewHeight = update.previewHeight,
                sensorOrientation = update.sensorOrientation,
                fps = update.fps,
                bitrateKbps = update.bitrateKbps,
                encodedFramesCount = update.framesEncoded,
                lastError = update.error
            )
        }
    )

    private val controlServer = CameraNodeControlServer(this)
    private val udpBeacon = CameraNodeUdpBeacon { _telemetry.value }

    private var nsdManager: NsdManager? = null
    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null
    private var healthJob: Job? = null
    private var startedAtMs: Long = 0L
    private var lastAppliedThermalLevel: ThermalGuardLevel = ThermalGuardLevel.NORMAL

    init {
        scope.launch {
            refreshDeviceHealthOnce()
        }
    }

    fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    fun updateConfig(transform: (CameraNodeConfig) -> CameraNodeConfig) {
        val prev = _config.value
        val next = transform(prev)
        _config.value = next
        CameraNodePreferences.save(app, next)

        rtspServer.sessionName = next.nodeName
        rtspServer.requireAuth = next.requireAuth
        rtspServer.authUsername = next.username
        rtspServer.authPassword = next.pinCode
        controlServer.requireAuth = next.requireAuth
        controlServer.username = next.username
        controlServer.pinCode = next.pinCode

        _telemetry.value = _telemetry.value.copy(
            nodeId = next.nodeId,
            nodeName = next.nodeName,
            role = next.role,
            rtspPort = next.rtspPort,
            controlPort = next.controlPort,
            lensFacing = next.lensFacing,
            audioEnabled = next.audioEnabled,
            requiresAuth = next.requireAuth
        )

        if (next.role == DeviceNodeRole.MASTER_NVR && (_telemetry.value.isStreaming || _telemetry.value.isStarting)) {
            stopNodePublishing()
        } else if (_telemetry.value.isStreaming) {
            if (prev.rtspPort != next.rtspPort || prev.controlPort != next.controlPort) {
                nodeOpExecutor.execute {
                    stopNodePublishingBlocking()
                    startNodePublishingBlocking()
                }
            } else if (prev.lensFacing != next.lensFacing || prev.resolutionPreset != next.resolutionPreset) {
                val decision = evaluateCurrentThermal(next)
                nodeOpExecutor.execute {
                    streamer.reconfigureStream(
                        lensFacing = next.lensFacing,
                        width = decision.targetWidth,
                        height = decision.targetHeight,
                        fps = decision.targetFps,
                        bitrateKbps = decision.targetBitrateKbps
                    )
                }
            }
        }
    }

    fun attachPreviewSurface(surface: Surface?) {
        streamer.setPreviewSurface(surface)
    }

    /**
     * Non-blocking async start safe to call directly from UI click handlers or ForegroundService.
     */
    fun startNodePublishingAsync(onResult: ((Result<Unit>) -> Unit)? = null) {
        if (!hasCameraPermission()) {
            val msg = "Camera permission required to broadcast RTSP stream"
            _telemetry.value = _telemetry.value.copy(lastError = msg, isStarting = false, isStreaming = false)
            onResult?.invoke(Result.failure(SecurityException(msg)))
            return
        }
        if (_telemetry.value.isStreaming) {
            onResult?.invoke(Result.success(Unit))
            return
        }
        if (!startInFlight.compareAndSet(false, true)) {
            return
        }
        _telemetry.value = _telemetry.value.copy(isStarting = true, lastError = null)
        nodeOpExecutor.execute {
            try {
                val res = startNodePublishingBlocking()
                onResult?.invoke(res)
            } finally {
                startInFlight.set(false)
            }
        }
    }

    /**
     * Legacy compatibility entry point — dispatches asynchronously so callers never freeze the UI thread.
     */
    fun startNodePublishing(): Result<Unit> {
        if (!hasCameraPermission()) {
            val msg = "Camera permission required to broadcast RTSP stream"
            _telemetry.value = _telemetry.value.copy(lastError = msg, isStarting = false, isStreaming = false)
            return Result.failure(SecurityException(msg))
        }
        startNodePublishingAsync()
        return Result.success(Unit)
    }

    private fun startNodePublishingBlocking(): Result<Unit> {
        if (!hasCameraPermission()) {
            val msg = "Camera permission required to broadcast RTSP stream"
            _telemetry.value = _telemetry.value.copy(lastError = msg, isStarting = false, isStreaming = false)
            return Result.failure(SecurityException(msg))
        }
        val cfg = _config.value
        _telemetry.value = _telemetry.value.copy(isStarting = true, lastError = null)

        rtspServer.sessionName = cfg.nodeName
        rtspServer.requireAuth = cfg.requireAuth
        rtspServer.authUsername = cfg.username
        rtspServer.authPassword = cfg.pinCode

        controlServer.requireAuth = cfg.requireAuth
        controlServer.username = cfg.username
        controlServer.pinCode = cfg.pinCode

        val rtspRes = rtspServer.start(cfg.rtspPort)
        if (rtspRes.isFailure) {
            val err = rtspRes.exceptionOrNull()?.message ?: "Failed to bind RTSP port ${cfg.rtspPort}"
            _telemetry.value = _telemetry.value.copy(isStarting = false, isStreaming = false, lastError = err)
            return Result.failure(IllegalStateException(err))
        }

        val ctrlRes = controlServer.start(cfg.controlPort)
        val actualCtrlPort = ctrlRes.getOrDefault(cfg.controlPort)

        val decision = evaluateCurrentThermal(cfg)
        lastAppliedThermalLevel = decision.level

        val streamRes = streamer.start(
            lensFacing = cfg.lensFacing,
            width = decision.targetWidth,
            height = decision.targetHeight,
            fps = decision.targetFps,
            bitrateKbps = decision.targetBitrateKbps
        )
        if (streamRes.isFailure) {
            rtspServer.stop()
            controlServer.stop()
            val err = streamRes.exceptionOrNull()?.message ?: "Failed to open camera hardware"
            _telemetry.value = _telemetry.value.copy(isStarting = false, isStreaming = false, lastError = err)
            return streamRes
        }

        val boundRtspPort = rtspRes.getOrDefault(cfg.rtspPort)
        startedAtMs = System.currentTimeMillis()
        udpBeacon.start()
        registerMdnsService(cfg.nodeName, boundRtspPort)
        startHealthLoop()
        CameraNodePreferences.setWasStreaming(app, true)

        // Update telemetry BEFORE starting foreground service so service sees isStreaming=true and never double-starts
        _telemetry.value = _telemetry.value.copy(
            ipAddress = resolveBestLanIp(),
            rtspPort = boundRtspPort,
            controlPort = actualCtrlPort,
            isStreaming = true,
            isStarting = false,
            thermalLevel = decision.level,
            lowBatteryWarning = decision.lowBatteryWarning,
            lastError = null
        )
        CameraNodeService.start(app, skipAutoStart = true)
        return Result.success(Unit)
    }

    fun stopNodePublishing() {
        // Optimistically update UI state immediately so Stop feels instant and never freezes
        _telemetry.value = _telemetry.value.copy(
            isStreaming = false,
            isStarting = false,
            activeClients = 0,
            torchEnabled = false,
            sirenActive = false,
            uptimeSeconds = 0L
        )
        CameraNodePreferences.setWasStreaming(app, false)
        CameraNodeService.stop(app)
        nodeOpExecutor.execute {
            stopNodePublishingBlocking()
        }
    }

    private fun stopNodePublishingBlocking() {
        healthJob?.cancel()
        healthJob = null
        sirenController.stop()
        unregisterMdnsService()
        udpBeacon.stop()
        streamer.stop()
        rtspServer.stop()
        controlServer.stop()
        _telemetry.value = _telemetry.value.copy(
            isStreaming = false,
            isStarting = false,
            activeClients = 0,
            torchEnabled = false,
            sirenActive = false,
            uptimeSeconds = 0L
        )
    }

    override fun getTelemetry(): NodeTelemetrySnapshot {
        refreshDeviceHealthOnce()
        return _telemetry.value
    }

    override fun setTorch(enabled: Boolean?): Pair<Boolean, String> {
        val desired = enabled ?: !_telemetry.value.torchEnabled
        return streamer.setTorch(desired)
    }

    override fun switchLens(facing: NodeLensFacing?): Pair<Boolean, String> {
        val desired = facing ?: if (_config.value.lensFacing == NodeLensFacing.BACK) {
            NodeLensFacing.FRONT
        } else {
            NodeLensFacing.BACK
        }
        updateConfig { it.copy(lensFacing = desired) }
        return true to "Lens: ${desired.name}"
    }

    override fun setZoom(ratio: Float): Pair<Boolean, String> {
        return streamer.setZoom(ratio)
    }

    override fun setSiren(active: Boolean?): Pair<Boolean, String> {
        val desired = active ?: !sirenController.isActive
        sirenController.setActive(desired)
        return true to if (desired) "Siren ON" else "Siren OFF"
    }

    override fun setPreset(preset: NodeResolutionPreset): Pair<Boolean, String> {
        updateConfig { it.copy(resolutionPreset = preset) }
        return true to "Preset: ${preset.shortLabel}"
    }

    private fun startHealthLoop() {
        healthJob?.cancel()
        healthJob = scope.launch {
            while (isActive && rtspServer.isRunning) {
                refreshDeviceHealthOnce()
                val cfg = _config.value
                val decision = evaluateCurrentThermal(cfg)
                if (decision.level != lastAppliedThermalLevel && streamer.isStreaming) {
                    lastAppliedThermalLevel = decision.level
                    nodeOpExecutor.execute {
                        streamer.reconfigureStream(
                            lensFacing = cfg.lensFacing,
                            width = decision.targetWidth,
                            height = decision.targetHeight,
                            fps = decision.targetFps,
                            bitrateKbps = decision.targetBitrateKbps
                        )
                    }
                }
                delay(5_000L)
            }
        }
    }

    private fun evaluateCurrentThermal(cfg: CameraNodeConfig): ThermalDecision {
        val cur = _telemetry.value
        return NodeThermalGuard.evaluate(
            batteryTempC = cur.batteryTempC,
            batteryPercent = cur.batteryPercent,
            isCharging = cur.isCharging,
            basePreset = cfg.resolutionPreset,
            thermalGuardEnabled = cfg.thermalGuardEnabled
        )
    }

    private fun refreshDeviceHealthOnce() {
        val batteryIntent = runCatching {
            app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 100
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val isCharging = plugged != 0
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 280) ?: 280
        val tempC = (tempTenths / 10f).coerceIn(0f, 95f)

        val wifiRssi = runCatching {
            val wm = app.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            wm?.connectionInfo?.rssi ?: -55
        }.getOrDefault(-55)

        val cfg = _config.value
        val decision = NodeThermalGuard.evaluate(
            batteryTempC = tempC,
            batteryPercent = pct,
            isCharging = isCharging,
            basePreset = cfg.resolutionPreset,
            thermalGuardEnabled = cfg.thermalGuardEnabled
        )
        val cur = _telemetry.value
        val uptimeSec = if (cur.isStreaming && startedAtMs > 0L) {
            ((System.currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(0L)
        } else {
            0L
        }
        val lanIp = resolveBestLanIp()
        val next = cur.copy(
            ipAddress = lanIp,
            batteryPercent = pct,
            isCharging = isCharging,
            batteryTempC = tempC,
            wifiRssiDbm = wifiRssi,
            thermalLevel = decision.level,
            lowBatteryWarning = decision.lowBatteryWarning,
            uptimeSeconds = uptimeSec
        )
        if (next != cur) {
            _telemetry.value = next
        }
    }

    private fun registerMdnsService(serviceName: String, port: Int) {
        unregisterMdnsService()
        runCatching {
            val manager = app.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = manager
            val info = NsdServiceInfo().apply {
                this.serviceName = serviceName.take(32)
                this.serviceType = MDNS_SERVICE_TYPE
                this.port = port
                val cur = _telemetry.value
                setAttribute("nodeId", cur.nodeId)
                setAttribute("ctrlPort", cur.controlPort.toString())
                setAttribute("battery", cur.batteryPercent.toString())
                setAttribute("auth", if (cur.requiresAuth) "1" else "0")
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            }
            nsdRegistrationListener = listener
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun unregisterMdnsService() {
        runCatching {
            val listener = nsdRegistrationListener
            if (listener != null) {
                nsdManager?.unregisterService(listener)
            }
        }
        nsdRegistrationListener = null
    }

    private fun resolveBestLanIp(): String {
        val candidates = mutableListOf<String>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return "127.0.0.1"
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val ip = addr.hostAddress ?: continue
                        if (addr.isSiteLocalAddress) {
                            candidates.add(0, ip)
                        } else {
                            candidates.add(ip)
                        }
                    }
                }
            }
        }
        return candidates.firstOrNull() ?: "127.0.0.1"
    }

    companion object {
        const val MDNS_SERVICE_TYPE = "_omniview-node._tcp."

        @Volatile
        private var instance: CameraNodeRuntime? = null

        fun getInstance(context: Context): CameraNodeRuntime {
            val app = context.applicationContext as Application
            return instance ?: synchronized(this) {
                instance ?: CameraNodeRuntime(app).also { instance = it }
            }
        }

        fun getIfInitialized(): CameraNodeRuntime? = instance
    }
}
