package com.example.ui.viewmodel

import android.app.Application
import android.content.res.Configuration
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.model.CameraEntity
import com.example.data.model.CloudConfigEntity
import com.example.data.model.CloudProviderType
import com.example.data.model.MotionAlertEntity
import com.example.data.model.RecordedClipEntity
import com.example.data.model.RecordingMode
import com.example.data.model.RecordingScheduleEntity
import com.example.data.model.RtspTransport
import com.example.data.model.StreamQuality
import android.net.Uri
import android.provider.Settings
import com.example.data.model.LocalSaveDestination
import com.example.engine.AndroidRemoteHubBackend
import com.example.engine.CameraDiscoveryEngine
import com.example.engine.CloudStorageManager
import com.example.engine.DeviceStorageExporter
import com.example.engine.DiscoveredCamera
import com.example.engine.DiscoveredStorageEndpoint
import com.example.engine.DiscoveryScanState
import com.example.engine.ExtendedStorageConfig
import com.example.engine.HubAccessScope
import com.example.engine.HubConnectionProfile
import com.example.engine.MotionDetectionEngine
import com.example.engine.OnvifPtzClient
import com.example.engine.PtzCommandState
import com.example.engine.RecordingSchedulerEngine
import com.example.engine.RemoteHubPreferences
import com.example.engine.RemoteHubServer
import com.example.engine.RemoteHubState
import com.example.engine.RetentionStatus
import com.example.engine.RtspStreamManager
import com.example.engine.StorageConnectionTestResult
import com.example.engine.StorageRetentionEngine
import com.example.engine.SurveillanceRuntime
import com.example.i18n.AppLocaleManager
import com.example.service.FloatingCameraOverlayService
import com.example.service.FloatingOverlayStateHolder
import com.example.service.SurveillanceKeepAliveService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID

enum class CornerPosition {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT
}

data class FloatingWindowState(
    val cameraId: String,
    val widthDp: Float = 200f,
    val offsetX: Float? = null,
    val offsetY: Float? = null,
    val cornerSnap: CornerPosition? = CornerPosition.TOP_RIGHT,
    val zIndex: Float = 1f,
    val rotationDegrees: Float = 0f
)

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val runtime = SurveillanceRuntime.getInstance(application)
    private val database = runtime.database
    val streamManager = runtime.streamManager
    val onvifPtzClient = OnvifPtzClient(application)
    val cameraDiscoveryEngine = CameraDiscoveryEngine(application, onvifPtzClient)
    val cloudStorageManager = runtime.cloudStorageManager
    val storageRetentionEngine = runtime.storageRetentionEngine
    val recordingSchedulerEngine = runtime.recordingSchedulerEngine
    val motionDetectionEngine = runtime.motionDetectionEngine

    val cameras: StateFlow<List<CameraEntity>> = combine(
        database.cameraDao().getAllCameras(),
        FloatingOverlayStateHolder.liveRotations
    ) { list, liveRotations ->
        list.map { cam ->
            val liveRot = liveRotations[cam.id]
            if (liveRot != null && liveRot != cam.rotationDegrees) {
                cam.copy(rotationDegrees = liveRot)
            } else {
                cam
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val alerts: StateFlow<List<MotionAlertEntity>> = database.motionAlertDao().getAllAlerts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unreadAlertCount: StateFlow<Int> = database.motionAlertDao().getUnreadCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val schedules: StateFlow<List<RecordingScheduleEntity>> = database.scheduleDao().getAllSchedules()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val clips: StateFlow<List<RecordedClipEntity>> = database.recordedClipDao().getAllClips()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cloudConfig: StateFlow<CloudConfigEntity> = database.cloudConfigDao().getCloudConfig()
        .map { it ?: CloudConfigEntity() }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            CloudConfigEntity()
        )

    private val _gridColumns = MutableStateFlow(2)
    val gridColumns: StateFlow<Int> = _gridColumns.asStateFlow()

    private val _feedSizeScales = MutableStateFlow<Map<String, Float>>(emptyMap())
    val feedSizeScales: StateFlow<Map<String, Float>> = _feedSizeScales.asStateFlow()

    private val _selectedFullscreenCamera = MutableStateFlow<CameraEntity?>(null)
    val selectedFullscreenCamera: StateFlow<CameraEntity?> = _selectedFullscreenCamera.asStateFlow()

    private val _openFullscreenWithPtz = MutableStateFlow(false)
    val openFullscreenWithPtz: StateFlow<Boolean> = _openFullscreenWithPtz.asStateFlow()

    val ptzStatus: StateFlow<PtzCommandState> = onvifPtzClient.status
    val discoveryState: StateFlow<DiscoveryScanState> = cameraDiscoveryEngine.state
    val retentionStatus: StateFlow<RetentionStatus> = storageRetentionEngine.status
    val selectedLanguageTag: StateFlow<String> = AppLocaleManager.selectedLanguageTag

    // Multi-camera floating windows & global audio state (synced across live grid, fullscreen, & overlays)
    val floatingWindows: StateFlow<List<FloatingWindowState>> = FloatingOverlayStateHolder.floatingWindows
    val isSystemOverlayActive: StateFlow<Boolean> = FloatingOverlayStateHolder.isSystemOverlayActive
    val isGlobalMuted: StateFlow<Boolean> = FloatingOverlayStateHolder.isGlobalMuted

    // Hidden by default: show only clean video & camera name unless user requests technical details
    val showTechnicalDetails: StateFlow<Boolean> = FloatingOverlayStateHolder.showTechnicalDetails

    private val isHardwareTv = (application.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
        Configuration.UI_MODE_TYPE_TELEVISION

    private val _isTvMode = MutableStateFlow(isHardwareTv)
    val isTvMode: StateFlow<Boolean> = _isTvMode.asStateFlow()

    private val _activeScreen = MutableStateFlow("live")
    val activeScreen: StateFlow<String> = _activeScreen.asStateFlow()

    private val _localExportStatus = MutableStateFlow<String?>(null)
    val localExportStatus: StateFlow<String?> = _localExportStatus.asStateFlow()

    private val _isShuttingDown = MutableStateFlow(false)
    val isShuttingDown: StateFlow<Boolean> = _isShuttingDown.asStateFlow()

    private val _isTimelineFullscreen = MutableStateFlow(false)
    val isTimelineFullscreen: StateFlow<Boolean> = _isTimelineFullscreen.asStateFlow()

    val extendedStorageConfig: StateFlow<ExtendedStorageConfig> = cloudStorageManager.extendedConfig
    val discoveredStorageEndpoints: StateFlow<List<DiscoveredStorageEndpoint>> = cloudStorageManager.discoveredEndpoints
    val isScanningStorage: StateFlow<Boolean> = cloudStorageManager.isScanningStorage
    val detailedStorageTestResult: StateFlow<StorageConnectionTestResult?> = cloudStorageManager.detailedConnectionResult

    private val _hubOneTimeGeneratedPassword = MutableStateFlow<String?>(null)
    val hubOneTimeGeneratedPassword: StateFlow<String?> = _hubOneTimeGeneratedPassword.asStateFlow()

    private val _hubOneTimeApiKey = MutableStateFlow<String?>(null)
    val hubOneTimeApiKey: StateFlow<String?> = _hubOneTimeApiKey.asStateFlow()

    private val _hubSelfTestResult = MutableStateFlow<String?>(null)
    val hubSelfTestResult: StateFlow<String?> = _hubSelfTestResult.asStateFlow()

    val cameraNodeRuntime = com.example.node.CameraNodeRuntime.getInstance(application)
    val nodeConfig: StateFlow<com.example.node.CameraNodeConfig> = cameraNodeRuntime.config
    val nodeTelemetry: StateFlow<com.example.node.NodeTelemetrySnapshot> = cameraNodeRuntime.telemetry

    private val _remoteNodesHealth = MutableStateFlow<Map<String, com.example.node.RemoteNodeHealth>>(emptyMap())
    val remoteNodesHealth: StateFlow<Map<String, com.example.node.RemoteNodeHealth>> = _remoteNodesHealth.asStateFlow()

    val remoteHubServer = RemoteHubServer(
        backend = AndroidRemoteHubBackend(
            context = application,
            streamManager = streamManager,
            onvifPtzClient = onvifPtzClient,
            recordingSchedulerEngine = recordingSchedulerEngine,
            motionDetectionEngine = motionDetectionEngine,
            camerasProvider = { cameras.value },
            clipsProvider = { clips.value },
            alertsProvider = { alerts.value },
            ptzActionDispatcher = { cam, action, pan, tilt, zoom, presetToken ->
                executeRemoteHubPtzSync(cam, action, pan, tilt, zoom, presetToken)
            },
            nodeHealthProvider = { camId -> _remoteNodesHealth.value[camId] },
            nodeCommandDispatcher = { cam, cmd, value ->
                executeRemoteNodeCommandSync(cam, cmd, value)
            }
        )
    )
    val hubServerState: StateFlow<RemoteHubState> = remoteHubServer.state

    private val rotationPersistJobs = mutableMapOf<String, Job>()

    init {
        AppLocaleManager.init(application)
        FloatingOverlayStateHolder.initAudioSettings(application)
        initRemoteHubServer(application)
        observeCamerasSync()
        observeFloatingRotationPersistence()
        observeKeepAliveService()
        observeRecordingErrors()
        startRemoteNodesHealthPoller()
        if (nodeConfig.value.role == com.example.node.DeviceNodeRole.CAMERA_NODE) {
            _activeScreen.value = "node"
        } else {
            viewModelScope.launch {
                delay(1_500L)
                val existing = withContext(Dispatchers.IO) { database.cameraDao().getEnabledCameras() }
                if (existing.isEmpty()) {
                    cameraDiscoveryEngine.scanLocalNetwork(existing)
                }
            }
        }
    }

    private fun observeRecordingErrors() {
        viewModelScope.launch {
            recordingSchedulerEngine.recordingDiagnostics.collect { event ->
                val app = getApplication<Application>()
                val resId = when (event.type) {
                    RecordingSchedulerEngine.FailureType.LOW_STORAGE -> R.string.recording_low_storage_error
                    RecordingSchedulerEngine.FailureType.ENCODER_ERROR -> R.string.recording_encoder_error
                    RecordingSchedulerEngine.FailureType.SAF_PERMISSION_REVOKED -> R.string.recording_saf_permission_warning
                    RecordingSchedulerEngine.FailureType.STREAM_DISCONNECTED,
                    RecordingSchedulerEngine.FailureType.STORAGE_IO_ERROR -> R.string.recording_no_frames_error
                }
                _localExportStatus.value = AppLocaleManager.getString(
                    app,
                    resId,
                    event.cameraName
                )
            }
        }
    }

    private fun observeCamerasSync() {
        viewModelScope.launch {
            cameras.collect { list ->
                FloatingOverlayStateHolder.updateCameras(list)
                cameraDiscoveryEngine.markExistingCameras(list)
            }
        }
    }

    private fun initRemoteHubServer(app: Application) {
        val cfg = RemoteHubPreferences.load(app)
        if (!cfg.firstBootGeneratedPassword.isNullOrBlank()) {
            _hubOneTimeGeneratedPassword.value = cfg.firstBootGeneratedPassword
        }
        remoteHubServer.configure(
            enabled = cfg.enabled,
            port = cfg.port,
            username = cfg.username,
            passwordSaltHex = cfg.passwordSaltHex,
            passwordHashHex = cfg.passwordHashHex,
            passwordIterations = cfg.passwordIterations,
            apiKeyEnabled = cfg.apiKeyEnabled,
            apiKeySha256Hex = cfg.apiKeySha256Hex,
            allowRemoteControl = cfg.allowRemoteControl,
            accessScope = cfg.accessScope,
            connectionProfile = cfg.connectionProfile,
            externalUrl = cfg.externalUrl
        )
    }

    private fun observeKeepAliveService() {
        viewModelScope.launch {
            hubServerState.collect { hubState ->
                runtime.setHubActive(hubState.isEnabled)
            }
        }
    }

    private fun observeFloatingRotationPersistence() {
        viewModelScope.launch {
            FloatingOverlayStateHolder.rotationEvents.collect { (cameraId, degrees) ->
                rotationPersistJobs[cameraId]?.cancel()
                rotationPersistJobs[cameraId] = launch(Dispatchers.IO) {
                    delay(120)
                    database.cameraDao().updateRotation(cameraId, degrees)
                }
            }
        }
    }

    fun setGridColumns(cols: Int) {
        _gridColumns.value = cols
    }

    fun updateFeedSizeScale(cameraId: String, scale: Float) {
        val clamped = scale.coerceIn(0.7f, 1.8f)
        _feedSizeScales.value = _feedSizeScales.value.toMutableMap().apply {
            this[cameraId] = clamped
        }
    }

    fun resetFeedSizeScale(cameraId: String) {
        _feedSizeScales.value = _feedSizeScales.value.toMutableMap().apply {
            remove(cameraId)
        }
    }

    fun selectFullscreenCamera(camera: CameraEntity?, openPtz: Boolean = false) {
        FloatingOverlayStateHolder.setFullscreenCameraId(camera?.id)
        if (camera != null && FloatingOverlayStateHolder.floatingWindows.value.any { it.cameraId == camera.id }) {
            closeFloatingCamera(camera.id)
        }
        _openFullscreenWithPtz.value = openPtz && camera != null
        _selectedFullscreenCamera.value = camera
    }

    fun probeCameraPtz(camera: CameraEntity, forceRefresh: Boolean = true) {
        viewModelScope.launch {
            val state = onvifPtzClient.probeCamera(camera, forceRefresh = forceRefresh)
            persistDiscoveredPtzMetadata(camera, state)
        }
    }

    fun selectCameraPtzProfile(camera: CameraEntity, profileToken: String) {
        viewModelScope.launch {
            onvifPtzClient.clearCache(camera.id)
            val updated = camera.copy(ptzProfileToken = profileToken.trim())
            database.cameraDao().insertCamera(updated)
            val state = onvifPtzClient.probeCamera(updated, forceRefresh = true)
            persistDiscoveredPtzMetadata(updated, state)
        }
    }

    fun startCameraPtzMove(
        camera: CameraEntity,
        panVelocity: Float,
        tiltVelocity: Float,
        zoomVelocity: Float,
        actionLabel: String
    ) {
        viewModelScope.launch {
            onvifPtzClient.continuousMove(
                camera = camera,
                panVelocity = panVelocity,
                tiltVelocity = tiltVelocity,
                zoomVelocity = zoomVelocity,
                actionLabel = actionLabel
            )
            persistDiscoveredPtzMetadata(camera, onvifPtzClient.status.value)
        }
    }

    private suspend fun persistDiscoveredPtzMetadata(camera: CameraEntity, state: PtzCommandState) {
        if (state.cameraId != camera.id || state.lastError != null) return
        val newPort = state.resolvedOnvifPort ?: camera.onvifPort
        val newToken = state.profileToken.ifBlank { camera.ptzProfileToken }
        if (newPort != camera.onvifPort || (newToken.isNotBlank() && newToken != camera.ptzProfileToken)) {
            database.cameraDao().insertCamera(
                camera.copy(
                    onvifPort = newPort,
                    ptzProfileToken = newToken
                )
            )
        }
    }

    fun stopCameraPtz(camera: CameraEntity) {
        viewModelScope.launch {
            onvifPtzClient.stop(camera)
        }
    }

    fun gotoCameraPtzHome(camera: CameraEntity) {
        viewModelScope.launch {
            onvifPtzClient.gotoHome(camera)
            persistDiscoveredPtzMetadata(camera, onvifPtzClient.status.value)
        }
    }

    fun gotoCameraPtzPreset(camera: CameraEntity, presetToken: String) {
        viewModelScope.launch {
            onvifPtzClient.gotoPreset(camera, presetToken)
            persistDiscoveredPtzMetadata(camera, onvifPtzClient.status.value)
        }
    }

    fun updateCameraOnvifPort(camera: CameraEntity, onvifPort: Int) {
        viewModelScope.launch {
            onvifPtzClient.clearCache(camera.id)
            val updated = camera.copy(onvifPort = onvifPort.coerceIn(1, 65535))
            database.cameraDao().insertCamera(updated)
            val state = onvifPtzClient.probeCamera(updated, forceRefresh = true)
            persistDiscoveredPtzMetadata(updated, state)
        }
    }

    fun executeRemoteHubPtzSync(
        camera: CameraEntity,
        action: String,
        pan: Float,
        tilt: Float,
        zoom: Float,
        presetToken: String
    ): Pair<Boolean, String> {
        return runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(12_000L) {
                when (action.lowercase()) {
                    "probe" -> {
                        val st = onvifPtzClient.probeCamera(camera, forceRefresh = true)
                        persistDiscoveredPtzMetadata(camera, st)
                        if (st.lastError == null && st.isQueried) {
                            true to st.diagnosticSummary.ifBlank { st.activeAction }
                        } else {
                            false to (st.lastError ?: "ONVIF probe failed for ${camera.name}")
                        }
                    }
                    "move" -> {
                        val res = onvifPtzClient.continuousMove(
                            camera = camera,
                            panVelocity = pan,
                            tiltVelocity = tilt,
                            zoomVelocity = zoom,
                            actionLabel = "Remote PTZ"
                        )
                        val st = onvifPtzClient.status.value
                        persistDiscoveredPtzMetadata(camera, st)
                        res.fold(
                            onSuccess = { true to st.activeAction },
                            onFailure = { err -> false to (err.message ?: st.lastError ?: "PTZ move failed") }
                        )
                    }
                    "home" -> {
                        val res = onvifPtzClient.gotoHome(camera)
                        val st = onvifPtzClient.status.value
                        persistDiscoveredPtzMetadata(camera, st)
                        res.fold(
                            onSuccess = { true to st.activeAction },
                            onFailure = { err -> false to (err.message ?: st.lastError ?: "PTZ home failed") }
                        )
                    }
                    "preset" -> {
                        if (presetToken.isBlank()) {
                            false to "Preset token is required"
                        } else {
                            val res = onvifPtzClient.gotoPreset(camera, presetToken)
                            val st = onvifPtzClient.status.value
                            persistDiscoveredPtzMetadata(camera, st)
                            res.fold(
                                onSuccess = { true to st.activeAction },
                                onFailure = { err -> false to (err.message ?: st.lastError ?: "Preset move failed") }
                            )
                        }
                    }
                    else -> {
                        val res = onvifPtzClient.stop(camera)
                        val st = onvifPtzClient.status.value
                        res.fold(
                            onSuccess = { true to st.activeAction },
                            onFailure = { err -> false to (err.message ?: st.lastError ?: "PTZ stop failed") }
                        )
                    }
                }
            } ?: (false to "ONVIF request timed out (12s) for ${camera.name}")
        }
    }

    fun scanForNetworkCameras() {
        viewModelScope.launch {
            val current = database.cameraDao().getEnabledCameras()
            cameraDiscoveryEngine.scanLocalNetwork(current)
        }
    }

    suspend fun fetchOnvifRtspUrl(
        rtspOrIp: String,
        onvifPort: Int,
        username: String,
        password: String
    ): Result<String> {
        val host = if (rtspOrIp.contains("://")) {
            OnvifPtzClient.extractHost(rtspOrIp)
        } else {
            rtspOrIp.trim().takeIf { it.isNotBlank() }
        } ?: return Result.failure(IllegalArgumentException("Enter camera IP or RTSP URL first"))
        return onvifPtzClient.fetchRtspStreamUri(
            host = host,
            onvifPort = onvifPort,
            username = username,
            password = password
        )
    }

    fun connectDiscoveredCamera(
        discovered: DiscoveredCamera,
        customName: String? = null,
        username: String = "",
        password: String = "",
        rtspUrlOverride: String? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val safeIpKey = discovered.ipAddress.replace(".", "_").replace(":", "_")
            val entity = CameraEntity(
                id = "cam_${safeIpKey}_${UUID.randomUUID().toString().take(8)}",
                name = customName?.takeIf { it.isNotBlank() } ?: discovered.name,
                rtspUrl = rtspUrlOverride?.takeIf { it.isNotBlank() } ?: discovered.suggestedRtspUrl,
                username = username.trim(),
                password = password.trim(),
                transport = RtspTransport.TCP,
                quality = StreamQuality.MAIN_HD,
                onvifPort = discovered.onvifPort,
                location = AppLocaleManager.getString(getApplication(), R.string.cam_network_location, discovered.ipAddress)
            )
            database.cameraDao().insertCamera(entity)
        }
    }

    fun toggleTechnicalDetails() {
        FloatingOverlayStateHolder.setTechnicalDetails(!showTechnicalDetails.value)
    }

    fun toggleFloatingCamera(camera: CameraEntity, defaultWidthDp: Float = 190f) {
        val targetWidth = if (_isTvMode.value) 260f else defaultWidthDp
        FloatingOverlayStateHolder.toggleFloatingCamera(camera.id, targetWidth)
        syncSystemOverlayIfPermitted()
    }

    fun openFloatingCamera(camera: CameraEntity, defaultWidthDp: Float = 190f) {
        val targetWidth = if (_isTvMode.value) 260f else defaultWidthDp
        FloatingOverlayStateHolder.openFloatingCamera(camera.id, targetWidth)
        syncSystemOverlayIfPermitted()
    }

    fun floatAllCameras(defaultWidthDp: Float = 180f) {
        val allIds = cameras.value.map { it.id }
        if (allIds.isEmpty()) return
        val targetWidth = if (_isTvMode.value) 260f else defaultWidthDp
        FloatingOverlayStateHolder.floatAllCameras(allIds, targetWidth)
        syncSystemOverlayIfPermitted()
    }

    fun closeFloatingCamera(cameraId: String) {
        FloatingOverlayStateHolder.closeFloatingCamera(cameraId)
        if (FloatingOverlayStateHolder.floatingWindows.value.isEmpty()) {
            FloatingCameraOverlayService.stop(getApplication())
        }
    }

    fun closeAllFloatingWindows() {
        FloatingOverlayStateHolder.closeAll()
        FloatingCameraOverlayService.stop(getApplication())
    }

    fun bringFloatingToFront(cameraId: String) {
        FloatingOverlayStateHolder.bringToFront(cameraId)
    }

    fun updateFloatingPosition(cameraId: String, offsetX: Float, offsetY: Float) {
        FloatingOverlayStateHolder.updatePosition(cameraId, offsetX, offsetY)
    }

    fun snapFloatingToCorner(cameraId: String, corner: CornerPosition) {
        FloatingOverlayStateHolder.snapToCorner(cameraId, corner)
    }

    fun resizeFloatingWindow(
        cameraId: String,
        widthDp: Float,
        offsetX: Float? = null,
        offsetY: Float? = null
    ) {
        FloatingOverlayStateHolder.resizeWindow(cameraId, widthDp, offsetX, offsetY)
    }

    fun setCameraRotation(cameraId: String, degrees: Float) {
        FloatingOverlayStateHolder.setRotation(cameraId, degrees)
    }

    fun startSystemOverlayOverApps(): Boolean {
        val app = getApplication<Application>()
        if (!Settings.canDrawOverlays(app)) return false
        if (FloatingOverlayStateHolder.floatingWindows.value.isEmpty()) {
            val allIds = cameras.value.map { it.id }
            if (allIds.isNotEmpty()) {
                val targetWidth = if (_isTvMode.value) 260f else 180f
                FloatingOverlayStateHolder.floatAllCameras(allIds, targetWidth)
            }
        }
        if (FloatingOverlayStateHolder.floatingWindows.value.isNotEmpty()) {
            FloatingCameraOverlayService.startOrSync(app)
            return true
        }
        return false
    }

    fun stopSystemOverlayOverApps() {
        FloatingCameraOverlayService.stop(getApplication())
    }

    private fun syncSystemOverlayIfPermitted() {
        val app = getApplication<Application>()
        if (Settings.canDrawOverlays(app) && FloatingOverlayStateHolder.floatingWindows.value.isNotEmpty()) {
            FloatingCameraOverlayService.startOrSync(app)
        }
    }

    fun toggleTvMode() {
        _isTvMode.value = !_isTvMode.value
    }

    fun setAppLanguage(tag: String) {
        val app = getApplication<Application>()
        AppLocaleManager.setLanguage(app, tag)
        val displayLabel = when (AppLocaleManager.normalizeTag(tag)) {
            AppLocaleManager.LANG_TURKISH -> AppLocaleManager.getString(app, R.string.language_turkish)
            AppLocaleManager.LANG_ENGLISH -> AppLocaleManager.getString(app, R.string.language_english)
            else -> AppLocaleManager.getString(app, R.string.language_system)
        }
        _localExportStatus.value = AppLocaleManager.getString(app, R.string.language_changed_status, displayLabel)
        if (FloatingOverlayStateHolder.isSystemOverlayActive.value) {
            FloatingCameraOverlayService.startOrSync(app)
        }
    }

    fun navigateTo(screen: String) {
        if (screen != "recordings") {
            _isTimelineFullscreen.value = false
        }
        _activeScreen.value = screen
    }

    fun setTimelineFullscreen(fullscreen: Boolean) {
        _isTimelineFullscreen.value = fullscreen
    }

    fun captureCameraSnapshot(camera: CameraEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val bmp = streamManager.captureFrameForBackgroundWorker(
                camera = camera,
                maxSide = 1280,
                alignTo = 2,
                waitHeadlessFirstFrameMs = 800L
            )
            if (bmp == null) {
                _localExportStatus.value = AppLocaleManager.getString(
                    app,
                    R.string.snapshot_failed_status,
                    camera.name
                )
                return@launch
            }
            val savedFile = try {
                motionDetectionEngine.saveManualSnapshot(camera, bmp, exportToGallery = true)
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
            _localExportStatus.value = if (savedFile != null) {
                AppLocaleManager.getString(app, R.string.snapshot_saved_status, savedFile.name)
            } else {
                AppLocaleManager.getString(app, R.string.snapshot_failed_status, camera.name)
            }
        }
    }

    fun startManualRecording(camera: CameraEntity) {
        recordingSchedulerEngine.startManualRecording(camera)
    }

    fun stopRecording(cameraId: String) {
        recordingSchedulerEngine.stopRecording(cameraId)
    }

    fun addOrUpdateCamera(camera: CameraEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            database.cameraDao().insertCamera(camera)
        }
    }

    fun shutdownAppCompletely(onComplete: () -> Unit) {
        if (_isShuttingDown.value) return
        _isShuttingDown.value = true
        viewModelScope.launch {
            val app = getApplication<Application>()
            runCatching { FloatingOverlayStateHolder.closeAll() }
            runCatching { FloatingCameraOverlayService.stop(app) }
            runCatching { SurveillanceKeepAliveService.stop(app) }
            runCatching { cameraNodeRuntime.stopNodePublishing() }
            runCatching { remoteHubServer.stop() }
            try {
                withContext(Dispatchers.IO) {
                    runtime.shutdownCompletely(timeoutMs = 6_000L)
                }
            } catch (_: Throwable) {}
            onComplete()
        }
    }

    fun deleteCamera(camera: CameraEntity) {
        viewModelScope.launch {
            recordingSchedulerEngine.stopRecording(camera.id)
            FloatingOverlayStateHolder.closeFloatingCamera(camera.id)
            if (FloatingOverlayStateHolder.floatingWindows.value.isEmpty()) {
                FloatingCameraOverlayService.stop(getApplication())
            }
            if (_selectedFullscreenCamera.value?.id == camera.id) {
                _selectedFullscreenCamera.value = null
            }
            streamManager.releasePlayer(camera.id)
            database.cameraDao().deleteCamera(camera)
        }
    }

    fun markAlertRead(alertId: String) {
        viewModelScope.launch {
            database.motionAlertDao().markAsRead(alertId)
        }
    }

    fun markAllAlertsRead() {
        viewModelScope.launch {
            database.motionAlertDao().markAllAsRead()
        }
    }

    fun clearAllAlerts() {
        viewModelScope.launch {
            database.motionAlertDao().clearAllAlerts()
        }
    }

    fun saveSchedule(schedule: RecordingScheduleEntity) {
        viewModelScope.launch {
            database.scheduleDao().insertSchedule(schedule)
        }
    }

    fun toggleSchedule(id: String, isEnabled: Boolean) {
        viewModelScope.launch {
            database.scheduleDao().setScheduleEnabled(id, isEnabled)
        }
    }

    fun deleteSchedule(id: String) {
        viewModelScope.launch {
            database.scheduleDao().deleteScheduleById(id)
        }
    }

    fun saveCloudConfig(config: CloudConfigEntity) {
        viewModelScope.launch {
            database.cloudConfigDao().insertOrUpdateConfig(config)
        }
    }

    fun updateRetentionPolicy(enabled: Boolean, days: Int, hours: Int, minutes: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val clampedDays = days.coerceIn(0, 3650)
            val clampedHours = hours.coerceIn(0, 23)
            val clampedMinutes = minutes.coerceIn(0, 59)
            val current = database.cloudConfigDao().getCloudConfigSync() ?: CloudConfigEntity()
            val updated = current.copy(
                retentionEnabled = enabled,
                retentionDays = clampedDays,
                retentionHours = clampedHours,
                retentionMinutes = clampedMinutes
            )
            database.cloudConfigDao().insertOrUpdateConfig(updated)
            val pruned = storageRetentionEngine.enforceRetention()
            val windowText = formatLocalizedRetention(updated)
            _localExportStatus.value = if (!enabled || updated.totalRetentionMillis() == 0L) {
                AppLocaleManager.getString(app, R.string.status_retention_off)
            } else if (pruned > 0) {
                AppLocaleManager.getString(app, R.string.status_retention_updated_pruned, windowText, pruned)
            } else {
                AppLocaleManager.getString(app, R.string.status_retention_updated, windowText)
            }
        }
    }

    fun pruneExpiredStorageNow() {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val pruned = storageRetentionEngine.enforceRetention()
            val config = database.cloudConfigDao().getCloudConfigSync() ?: CloudConfigEntity()
            val label = formatLocalizedRetention(config)
            _localExportStatus.value = if (pruned > 0) {
                AppLocaleManager.getString(app, R.string.status_pruned_count, pruned, label)
            } else {
                AppLocaleManager.getString(app, R.string.status_all_within_limit, label)
            }
        }
    }

    fun toggleGlobalMute() {
        val app = getApplication<Application>()
        val nowMuted = FloatingOverlayStateHolder.toggleGlobalMuted(app)
        _localExportStatus.value = AppLocaleManager.getString(
            app,
            if (nowMuted) R.string.sound_muted_status else R.string.sound_unmuted_status
        )
    }

    fun setGlobalMuted(muted: Boolean) {
        val app = getApplication<Application>()
        FloatingOverlayStateHolder.setGlobalMuted(app, muted)
    }

    fun updateChunkDuration(hours: Int, minutes: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val totalMins = (hours.coerceIn(0, 24) * 60 + minutes.coerceIn(0, 59)).coerceIn(1, 24 * 60)
            val normalizedHours = totalMins / 60
            val normalizedMinutes = totalMins % 60
            val current = database.cloudConfigDao().getCloudConfigSync() ?: CloudConfigEntity()
            val updated = current.copy(
                chunkDurationHours = normalizedHours,
                chunkDurationMinutes = normalizedMinutes
            )
            database.cloudConfigDao().insertOrUpdateConfig(updated)
            val label = formatLocalizedChunkWindow(updated)
            _localExportStatus.value = AppLocaleManager.getString(app, R.string.status_chunk_updated, label)
        }
    }

    fun setKeepAppAlive(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val current = database.cloudConfigDao().getCloudConfigSync() ?: CloudConfigEntity()
            database.cloudConfigDao().insertOrUpdateConfig(current.copy(keepAppAlive = enabled))
            if (enabled) {
                SurveillanceKeepAliveService.start(app)
                _localExportStatus.value = AppLocaleManager.getString(app, R.string.status_keepalive_enabled)
            } else {
                SurveillanceKeepAliveService.stop(app)
                _localExportStatus.value = AppLocaleManager.getString(app, R.string.status_keepalive_disabled)
            }
        }
    }

    fun isBatteryOptimizationIgnored(): Boolean {
        return SurveillanceKeepAliveService.isBatteryOptimizationIgnored(getApplication())
    }

    fun openBatteryOptimizationSettings() {
        val app = getApplication<Application>()
        try {
            app.startActivity(SurveillanceKeepAliveService.createBatteryOptimizationSettingsIntent(app))
        } catch (_: Exception) {}
    }

    private fun formatLocalizedChunkWindow(config: CloudConfigEntity): String {
        val app = getApplication<Application>()
        val totalMins = (config.totalChunkMillis() / 60_000L).toInt()
        val h = totalMins / 60
        val m = totalMins % 60
        val hourU = AppLocaleManager.getString(app, R.string.retention_unit_hour_short)
        val minU = AppLocaleManager.getString(app, R.string.retention_unit_min_short)
        return buildList {
            if (h > 0) add("$h$hourU")
            if (m > 0 || h == 0) add("$m$minU")
        }.joinToString(" ")
    }

    private fun formatLocalizedRetention(config: CloudConfigEntity): String {
        val app = getApplication<Application>()
        if (!config.retentionEnabled) return AppLocaleManager.getString(app, R.string.retention_unlimited_label)
        val d = config.retentionDays.coerceAtLeast(0)
        val h = config.retentionHours.coerceAtLeast(0)
        val m = config.retentionMinutes.coerceAtLeast(0)
        if (d == 0 && h == 0 && m == 0) return AppLocaleManager.getString(app, R.string.retention_unlimited_label)
        val dayU = AppLocaleManager.getString(app, R.string.retention_unit_day_short)
        val hourU = AppLocaleManager.getString(app, R.string.retention_unit_hour_short)
        val minU = AppLocaleManager.getString(app, R.string.retention_unit_min_short)
        return buildList {
            if (d > 0) add("$d$dayU")
            if (h > 0) add("$h$hourU")
            if (m > 0) add("$m$minU")
        }.joinToString(" ")
    }

    fun selectSafFolder(treeUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val selection = DeviceStorageExporter.persistTreePermission(app, treeUri)
            val current = database.cloudConfigDao().getCloudConfigSync() ?: CloudConfigEntity()
            database.cloudConfigDao().insertOrUpdateConfig(
                current.copy(
                    localSaveDestination = LocalSaveDestination.CUSTOM_SAF_FOLDER,
                    safFolderUri = selection.uriString,
                    safFolderDisplayName = selection.displayName,
                    autoSaveToDeviceFolder = true
                )
            )
            _localExportStatus.value = if (selection.isRemoteProvider) {
                AppLocaleManager.getString(app, R.string.status_remote_folder_selected, selection.displayName)
            } else {
                AppLocaleManager.getString(app, R.string.status_local_folder_selected, selection.displayName)
            }
        }
    }

    fun clearSafFolder() {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val current = database.cloudConfigDao().getCloudConfigSync() ?: CloudConfigEntity()
            database.cloudConfigDao().insertOrUpdateConfig(
                current.copy(
                    localSaveDestination = LocalSaveDestination.PUBLIC_MOVIES,
                    safFolderUri = "",
                    safFolderDisplayName = ""
                )
            )
            _localExportStatus.value = AppLocaleManager.getString(app, R.string.status_reset_save_location)
        }
    }

    fun setLocalSaveDestination(destination: LocalSaveDestination) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = database.cloudConfigDao().getCloudConfigSync() ?: CloudConfigEntity()
            database.cloudConfigDao().insertOrUpdateConfig(
                current.copy(localSaveDestination = destination)
            )
        }
    }

    fun setAutoSaveToDeviceFolder(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = database.cloudConfigDao().getCloudConfigSync() ?: CloudConfigEntity()
            database.cloudConfigDao().insertOrUpdateConfig(
                current.copy(autoSaveToDeviceFolder = enabled)
            )
        }
    }

    fun exportClipToConfiguredFolder(clip: RecordedClipEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val sourceFile = File(clip.filePath)
            val config = database.cloudConfigDao().getCloudConfigSync() ?: CloudConfigEntity()

            _localExportStatus.value = AppLocaleManager.getString(app, R.string.status_saving_clip, clip.cameraName)
            val result = if (config.localSaveDestination == LocalSaveDestination.CUSTOM_SAF_FOLDER &&
                config.safFolderUri.isNotBlank()
            ) {
                DeviceStorageExporter.exportClipToSafTree(app, sourceFile, config.safFolderUri)
            } else {
                DeviceStorageExporter.exportClipToPublicMovies(app, sourceFile)
            }

            result.onSuccess { uri ->
                database.recordedClipDao().updateLocalExportUri(clip.id, uri.toString())
                val destName = if (config.localSaveDestination == LocalSaveDestination.CUSTOM_SAF_FOLDER &&
                    config.safFolderDisplayName.isNotBlank()
                ) config.safFolderDisplayName else "Movies/OmniView"
                _localExportStatus.value = AppLocaleManager.getString(app, R.string.status_saved_to_folder, destName)
            }.onFailure { err ->
                val detail = err.localizedMessage ?: AppLocaleManager.getString(app, R.string.status_check_folder_access)
                _localExportStatus.value = AppLocaleManager.getString(app, R.string.status_save_failed, detail)
            }
        }
    }

    fun exportClipToCustomUri(clip: RecordedClipEntity, targetUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val sourceFile = File(clip.filePath)
            _localExportStatus.value = AppLocaleManager.getString(app, R.string.status_saving_clip, clip.cameraName)
            DeviceStorageExporter.saveClipToUri(app, sourceFile, targetUri)
                .onSuccess { uri ->
                    database.recordedClipDao().updateLocalExportUri(clip.id, uri.toString())
                    _localExportStatus.value = AppLocaleManager.getString(app, R.string.status_clip_saved_custom)
                }
                .onFailure { err ->
                    val detail = err.localizedMessage ?: AppLocaleManager.getString(app, R.string.status_unable_write_file)
                    _localExportStatus.value = AppLocaleManager.getString(app, R.string.status_save_failed, detail)
                }
        }
    }

    fun clearLocalExportStatus() {
        _localExportStatus.value = null
    }

    fun testCloudConnection(
        config: CloudConfigEntity,
        extendedConfig: ExtendedStorageConfig = cloudStorageManager.extendedConfig.value
    ) {
        cloudStorageManager.testCloudConnection(config, extendedConfig)
    }

    fun scanNetworkStorage() {
        cloudStorageManager.scanNetworkStorage()
    }

    fun saveExtendedStorageConfig(config: ExtendedStorageConfig) {
        cloudStorageManager.saveExtendedConfig(config)
    }

    fun uploadClipToCloud(clip: RecordedClipEntity) {
        cloudStorageManager.uploadClipToCloud(clip, forced = true)
    }

    fun toggleHubServer(enabled: Boolean) {
        val app = getApplication<Application>()
        val cur = hubServerState.value
        val cfg = RemoteHubPreferences.HubConfig(
            enabled = enabled,
            port = cur.port,
            username = cur.username,
            passwordSaltHex = cur.passwordSaltHex,
            passwordHashHex = cur.passwordHashHex,
            passwordIterations = cur.passwordIterations,
            apiKeyEnabled = cur.apiKeyEnabled,
            apiKeySha256Hex = cur.apiKeySha256Hex,
            allowRemoteControl = cur.allowRemoteControl,
            accessScope = cur.accessScope,
            connectionProfile = cur.connectionProfile,
            externalUrl = cur.externalUrl
        )
        RemoteHubPreferences.save(app, cfg)
        remoteHubServer.configure(
            enabled = cfg.enabled,
            port = cfg.port,
            username = cfg.username,
            passwordSaltHex = cfg.passwordSaltHex,
            passwordHashHex = cfg.passwordHashHex,
            passwordIterations = cfg.passwordIterations,
            apiKeyEnabled = cfg.apiKeyEnabled,
            apiKeySha256Hex = cfg.apiKeySha256Hex,
            allowRemoteControl = cfg.allowRemoteControl,
            accessScope = cfg.accessScope,
            connectionProfile = cfg.connectionProfile,
            externalUrl = cfg.externalUrl
        )
        val after = hubServerState.value
        _localExportStatus.value = when {
            after.lastError != null -> AppLocaleManager.getString(app, R.string.hub_error_prefix, after.lastError)
            enabled -> AppLocaleManager.getString(app, R.string.hub_started_status, after.port)
            else -> AppLocaleManager.getString(app, R.string.hub_stopped_status)
        }
    }

    fun updateHubSecurityAndConnection(
        port: Int,
        username: String,
        newPassword: String,
        allowRemoteControl: Boolean,
        accessScope: HubAccessScope,
        connectionProfile: HubConnectionProfile,
        externalUrl: String
    ) {
        viewModelScope.launch(Dispatchers.Default) {
            val app = getApplication<Application>()
            val cur = hubServerState.value
            val safePort = RemoteHubServer.normalizePort(port)
            val safeUser = username.trim().ifBlank { "admin" }
            val trimmedPass = newPassword.trim()

            val (nextSalt, nextHash, nextIters) = if (trimmedPass.isNotEmpty()) {
                val (s, h) = RemoteHubServer.hashPassword(trimmedPass, RemoteHubServer.DEFAULT_PBKDF2_ITERATIONS)
                Triple(s, h, RemoteHubServer.DEFAULT_PBKDF2_ITERATIONS)
            } else {
                Triple(cur.passwordSaltHex, cur.passwordHashHex, cur.passwordIterations)
            }

            val cfg = RemoteHubPreferences.HubConfig(
                enabled = cur.isEnabled,
                port = safePort,
                username = safeUser,
                passwordSaltHex = nextSalt,
                passwordHashHex = nextHash,
                passwordIterations = nextIters,
                apiKeyEnabled = cur.apiKeyEnabled,
                apiKeySha256Hex = cur.apiKeySha256Hex,
                allowRemoteControl = allowRemoteControl,
                accessScope = accessScope,
                connectionProfile = connectionProfile,
                externalUrl = externalUrl.trim()
            )
            RemoteHubPreferences.save(app, cfg)
            remoteHubServer.configure(
                enabled = cfg.enabled,
                port = cfg.port,
                username = cfg.username,
                passwordSaltHex = cfg.passwordSaltHex,
                passwordHashHex = cfg.passwordHashHex,
                passwordIterations = cfg.passwordIterations,
                apiKeyEnabled = cfg.apiKeyEnabled,
                apiKeySha256Hex = cfg.apiKeySha256Hex,
                allowRemoteControl = cfg.allowRemoteControl,
                accessScope = cfg.accessScope,
                connectionProfile = cfg.connectionProfile,
                externalUrl = cfg.externalUrl
            )
            if (trimmedPass.isNotEmpty()) {
                _hubOneTimeGeneratedPassword.value = null
            }
            val after = hubServerState.value
            _localExportStatus.value = if (after.lastError != null) {
                AppLocaleManager.getString(app, R.string.hub_error_prefix, after.lastError)
            } else {
                AppLocaleManager.getString(app, R.string.hub_settings_saved, after.port)
            }
        }
    }

    fun setRemoteHubControlEnabled(allow: Boolean) {
        val cur = hubServerState.value
        updateHubSecurityAndConnection(
            port = cur.port,
            username = cur.username,
            newPassword = "",
            allowRemoteControl = allow,
            accessScope = cur.accessScope,
            connectionProfile = cur.connectionProfile,
            externalUrl = cur.externalUrl
        )
    }

    fun setHubApiKeyEnabled(enabled: Boolean) {
        val app = getApplication<Application>()
        val cur = hubServerState.value
        var nextHash = cur.apiKeySha256Hex
        if (enabled && nextHash.isBlank()) {
            val rawKey = RemoteHubServer.generateApiKey()
            nextHash = RemoteHubServer.sha256Hex(rawKey)
            _hubOneTimeApiKey.value = rawKey
        } else if (!enabled) {
            _hubOneTimeApiKey.value = null
        }
        val cfg = RemoteHubPreferences.HubConfig(
            enabled = cur.isEnabled,
            port = cur.port,
            username = cur.username,
            passwordSaltHex = cur.passwordSaltHex,
            passwordHashHex = cur.passwordHashHex,
            passwordIterations = cur.passwordIterations,
            apiKeyEnabled = enabled,
            apiKeySha256Hex = nextHash,
            allowRemoteControl = cur.allowRemoteControl,
            accessScope = cur.accessScope,
            connectionProfile = cur.connectionProfile,
            externalUrl = cur.externalUrl
        )
        RemoteHubPreferences.save(app, cfg)
        remoteHubServer.configure(
            enabled = cfg.enabled,
            port = cfg.port,
            username = cfg.username,
            passwordSaltHex = cfg.passwordSaltHex,
            passwordHashHex = cfg.passwordHashHex,
            passwordIterations = cfg.passwordIterations,
            apiKeyEnabled = cfg.apiKeyEnabled,
            apiKeySha256Hex = cfg.apiKeySha256Hex,
            allowRemoteControl = cfg.allowRemoteControl,
            accessScope = cfg.accessScope,
            connectionProfile = cfg.connectionProfile,
            externalUrl = cfg.externalUrl
        )
    }

    fun regenerateHubApiKey() {
        val app = getApplication<Application>()
        val cur = hubServerState.value
        val rawKey = RemoteHubServer.generateApiKey()
        val hash = RemoteHubServer.sha256Hex(rawKey)
        _hubOneTimeApiKey.value = rawKey
        val cfg = RemoteHubPreferences.HubConfig(
            enabled = cur.isEnabled,
            port = cur.port,
            username = cur.username,
            passwordSaltHex = cur.passwordSaltHex,
            passwordHashHex = cur.passwordHashHex,
            passwordIterations = cur.passwordIterations,
            apiKeyEnabled = true,
            apiKeySha256Hex = hash,
            allowRemoteControl = cur.allowRemoteControl,
            accessScope = cur.accessScope,
            connectionProfile = cur.connectionProfile,
            externalUrl = cur.externalUrl
        )
        RemoteHubPreferences.save(app, cfg)
        remoteHubServer.configure(
            enabled = cfg.enabled,
            port = cfg.port,
            username = cfg.username,
            passwordSaltHex = cfg.passwordSaltHex,
            passwordHashHex = cfg.passwordHashHex,
            passwordIterations = cfg.passwordIterations,
            apiKeyEnabled = true,
            apiKeySha256Hex = hash,
            allowRemoteControl = cfg.allowRemoteControl,
            accessScope = cfg.accessScope,
            connectionProfile = cfg.connectionProfile,
            externalUrl = cfg.externalUrl
        )
        _localExportStatus.value = AppLocaleManager.getString(app, R.string.hub_apikey_rotated_status)
    }

    fun revokeAllHubSessions() {
        val app = getApplication<Application>()
        remoteHubServer.revokeAllSessions()
        _localExportStatus.value = AppLocaleManager.getString(app, R.string.hub_sessions_revoked_status)
    }

    fun dismissOneTimeHubSecrets() {
        _hubOneTimeGeneratedPassword.value = null
        _hubOneTimeApiKey.value = null
    }

    fun testHubLocalReachability() {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val cur = hubServerState.value
            if (!cur.isRunning) {
                _hubSelfTestResult.value = AppLocaleManager.getString(app, R.string.hub_selftest_offline)
                return@launch
            }
            val start = System.currentTimeMillis()
            val resultText = try {
                val url = java.net.URL("http://127.0.0.1:${cur.port}/health")
                val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 3000
                    readTimeout = 3000
                    requestMethod = "GET"
                }
                val code = conn.responseCode
                conn.disconnect()
                val latency = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                if (code == 200) {
                    AppLocaleManager.getString(app, R.string.hub_selftest_ok, cur.port, latency)
                } else {
                    AppLocaleManager.getString(app, R.string.hub_selftest_fail, "HTTP $code")
                }
            } catch (e: Exception) {
                AppLocaleManager.getString(
                    app,
                    R.string.hub_selftest_fail,
                    e.localizedMessage ?: e.javaClass.simpleName
                )
            }
            _hubSelfTestResult.value = resultText
        }
    }

    fun refreshHubNetworkEndpoints() {
        remoteHubServer.refreshNetworkAndHealth()
    }

    fun deleteClip(id: String) {
        viewModelScope.launch {
            database.recordedClipDao().deleteClipById(id)
        }
    }

    // ==================== MULTI-DEVICE ANDROID CAMERA NODE CONTROLS ====================

    fun setDeviceNodeRole(role: com.example.node.DeviceNodeRole) {
        cameraNodeRuntime.updateConfig { it.copy(role = role) }
        when (role) {
            com.example.node.DeviceNodeRole.CAMERA_NODE -> {
                // Free hardware video decoders & floating overlays so spare phones dedicate codecs to H.264 encoding
                closeAllFloatingWindows()
                streamManager.releaseActivePlayers()
                _activeScreen.value = "node"
            }
            com.example.node.DeviceNodeRole.MASTER_NVR -> {
                cameraNodeRuntime.stopNodePublishing()
                if (_activeScreen.value == "node") {
                    _activeScreen.value = "live"
                }
            }
            com.example.node.DeviceNodeRole.HYBRID_MASTER_NODE -> {
                // Keep user on current screen so they can start broadcasting and monitor NVR together
            }
        }
    }

    fun startLocalCameraNode() {
        cameraNodeRuntime.startNodePublishingAsync { result ->
            result.onFailure { err ->
                _localExportStatus.value = err.message
            }
        }
    }

    fun stopLocalCameraNode() {
        cameraNodeRuntime.stopNodePublishing()
    }

    fun updateLocalNodeConfig(transform: (com.example.node.CameraNodeConfig) -> com.example.node.CameraNodeConfig) {
        cameraNodeRuntime.updateConfig(transform)
    }

    fun toggleLocalNodeTorch() {
        val (_, msg) = cameraNodeRuntime.setTorch(null)
        _localExportStatus.value = msg
    }

    fun switchLocalNodeLens() {
        val (_, msg) = cameraNodeRuntime.switchLens(null)
        _localExportStatus.value = msg
    }

    fun toggleLocalNodeSiren() {
        val (_, msg) = cameraNodeRuntime.setSiren(null)
        _localExportStatus.value = msg
    }

    fun setLocalNodeZoom(ratio: Float) {
        cameraNodeRuntime.setZoom(ratio)
    }

    fun setLocalNodePreset(preset: com.example.node.NodeResolutionPreset) {
        cameraNodeRuntime.setPreset(preset)
    }

    fun regenerateNodePin() {
        val newPin = com.example.node.CameraNodePreferences.generateSixDigitPin()
        cameraNodeRuntime.updateConfig { it.copy(pinCode = newPin) }
    }

    /**
     * In Hybrid mode, adds this phone's own embedded RTSP server (`rtsp://127.0.0.1:<port>/live`)
     * directly into the Master NVR camera grid so 4 phones = 4 cameras + NVR!
     */
    fun addThisDeviceCameraToNvrGrid() {
        val app = getApplication<Application>()
        val cfg = nodeConfig.value
        val loopbackUrl = "rtsp://127.0.0.1:${cfg.rtspPort}${cfg.streamPath}"
        viewModelScope.launch {
            val existing = cameras.value.firstOrNull {
                it.rtspUrl.equals(loopbackUrl, ignoreCase = true) ||
                    it.id == "local_node_${cfg.nodeId}"
            }
            if (existing != null) {
                _localExportStatus.value = AppLocaleManager.getString(app, R.string.node_already_in_grid)
                _activeScreen.value = "live"
                return@launch
            }
            val cam = CameraEntity(
                id = "local_node_${cfg.nodeId}",
                name = cfg.nodeName.ifBlank { "This Device Cam" },
                rtspUrl = loopbackUrl,
                username = if (cfg.requireAuth) cfg.username else "",
                password = if (cfg.requireAuth) cfg.pinCode else "",
                transport = RtspTransport.TCP,
                quality = StreamQuality.MAIN_HD,
                isMotionDetectionEnabled = true,
                location = AppLocaleManager.getString(app, R.string.node_local_location_label),
                onvifPort = cfg.controlPort
            )
            database.cameraDao().insertCamera(cam)
            _localExportStatus.value = AppLocaleManager.getString(app, R.string.node_added_to_grid, cam.name)
            _activeScreen.value = "live"
        }
    }

    fun sendRemoteNodeCommand(camera: CameraEntity, command: String, value: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            val (ok, msg) = executeRemoteNodeCommandSync(camera, command, value)
            _localExportStatus.value = if (ok) "${camera.name}: $msg" else "${camera.name}: $msg"
        }
    }

    private fun executeRemoteNodeCommandSync(
        camera: CameraEntity,
        command: String,
        value: String
    ): Pair<Boolean, String> {
        val host = OnvifPtzClient.extractHost(camera.rtspUrl) ?: return false to "Invalid camera host"
        // If pointing at this device itself (loopback or local LAN IP), dispatch directly to CameraNodeRuntime
        val localTel = nodeTelemetry.value
        val isLocalSelf = host == "127.0.0.1" || host == "localhost" ||
            (localTel.isStreaming && host == localTel.ipAddress)
        if (isLocalSelf) {
            val res = when (command.lowercase()) {
                "torch" -> cameraNodeRuntime.setTorch(null)
                "lens" -> cameraNodeRuntime.switchLens(null)
                "siren" -> cameraNodeRuntime.setSiren(null)
                "zoom" -> cameraNodeRuntime.setZoom(value.toFloatOrNull() ?: 1.0f)
                else -> false to "Unknown command: $command"
            }
            refreshSingleNodeHealthSync(camera)
            return res
        }

        val controlPort = _remoteNodesHealth.value[camera.id]?.controlPort
            ?: if (camera.onvifPort in 1024..65535 && camera.onvifPort != 2020 && camera.onvifPort != 8000) {
                camera.onvifPort
            } else {
                com.example.node.CameraNodeConfig.DEFAULT_CONTROL_PORT
            }
        val endpoint = when (command.lowercase()) {
            "torch" -> "/api/node/torch"
            "lens" -> "/api/node/lens"
            "siren" -> "/api/node/siren"
            "zoom" -> "/api/node/zoom"
            else -> return false to "Unknown node command: $command"
        }
        val jsonPayload = if (command.equals("zoom", ignoreCase = true)) {
            val ratio = (value.toFloatOrNull() ?: 1.0f).coerceIn(1.0f, 5.0f)
            String.format(java.util.Locale.US, """{"ratio":%.2f}""", ratio)
        } else {
            "{}"
        }
        val result = com.example.node.RemoteNodeClient.sendCommandSync(
            host = host,
            endpointPath = endpoint,
            jsonPayload = jsonPayload,
            controlPort = controlPort,
            pinCode = camera.password
        )
        return result.fold(
            onSuccess = { updated ->
                if (updated != null) {
                    _remoteNodesHealth.value = _remoteNodesHealth.value + (camera.id to updated)
                }
                true to "OK ($command)"
            },
            onFailure = { err ->
                false to (err.message ?: "Node unreachable")
            }
        )
    }

    private fun startRemoteNodesHealthPoller() {
        viewModelScope.launch(Dispatchers.IO) {
            while (true) {
                val list = cameras.value
                if (list.isNotEmpty()) {
                    val updated = _remoteNodesHealth.value.toMutableMap()
                    val validIds = list.map { it.id }.toSet()
                    updated.keys.retainAll(validIds)
                    for (cam in list) {
                        val health = fetchNodeHealthForCameraSync(cam)
                        if (health != null) {
                            updated[cam.id] = health
                        }
                    }
                    _remoteNodesHealth.value = updated
                }
                delay(12_000L)
            }
        }
    }

    private fun refreshSingleNodeHealthSync(cam: CameraEntity) {
        val health = fetchNodeHealthForCameraSync(cam) ?: return
        _remoteNodesHealth.value = _remoteNodesHealth.value + (cam.id to health)
    }

    private fun fetchNodeHealthForCameraSync(cam: CameraEntity): com.example.node.RemoteNodeHealth? {
        val host = OnvifPtzClient.extractHost(cam.rtspUrl) ?: return null
        val localTel = nodeTelemetry.value
        if (host == "127.0.0.1" || host == "localhost" || (localTel.isStreaming && host == localTel.ipAddress)) {
            if (!localTel.isStreaming) return null
            return com.example.node.RemoteNodeHealth(
                host = host,
                controlPort = localTel.controlPort,
                nodeId = localTel.nodeId,
                nodeName = localTel.nodeName,
                rtspUrl = localTel.rtspUrl,
                isStreaming = localTel.isStreaming,
                activeClients = localTel.activeClients,
                lensFacing = localTel.lensFacing,
                torchEnabled = localTel.torchEnabled,
                sirenActive = localTel.sirenActive,
                zoomRatio = localTel.zoomRatio,
                batteryPercent = localTel.batteryPercent,
                isCharging = localTel.isCharging,
                batteryTempC = localTel.batteryTempC,
                wifiRssiDbm = localTel.wifiRssiDbm,
                thermalLevel = localTel.thermalLevel,
                lowBatteryWarning = localTel.lowBatteryWarning,
                requiresAuth = localTel.requiresAuth
            )
        }
        val candidatePort = if (cam.onvifPort in 1024..65535 && cam.onvifPort != 2020 && cam.onvifPort != 8000) {
            cam.onvifPort
        } else {
            com.example.node.CameraNodeConfig.DEFAULT_CONTROL_PORT
        }
        return com.example.node.RemoteNodeClient.fetchStatusSync(host, candidatePort, timeoutMs = 800)
    }

    override fun onCleared() {
        super.onCleared()
        remoteHubServer.release()
    }
}
