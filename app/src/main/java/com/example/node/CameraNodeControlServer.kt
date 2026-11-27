package com.example.node

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

interface CameraNodeControlHandler {
    fun getTelemetry(): NodeTelemetrySnapshot
    fun setTorch(enabled: Boolean?): Pair<Boolean, String>
    fun switchLens(facing: NodeLensFacing?): Pair<Boolean, String>
    fun setZoom(ratio: Float): Pair<Boolean, String>
    fun setSiren(active: Boolean?): Pair<Boolean, String>
    fun setPreset(preset: NodeResolutionPreset): Pair<Boolean, String>
}

/**
 * Lightweight, zero-dependency HTTP/1.1 Control & Telemetry Server running alongside RtspNodeServer.
 * Allows Master NVR and Remote Web Hub to inspect battery/thermal health and control
 * Flashlight, Front/Back lens, Digital Zoom, Siren Alarm, and Quality presets remotely.
 */
class CameraNodeControlServer(
    private val handler: CameraNodeControlHandler
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptExecutor: ExecutorService? = null
    private var workerExecutor: ExecutorService? = null
    private val boundPortRef = AtomicInteger(0)

    @Volatile var requireAuth: Boolean = false
    @Volatile var pinCode: String = ""
    @Volatile var username: String = "omniview"

    val isRunning: Boolean get() = running.get()
    val boundPort: Int get() = boundPortRef.get()

    fun start(port: Int = CameraNodeConfig.DEFAULT_CONTROL_PORT): Result<Int> {
        if (running.get()) return Result.success(boundPort)
        return runCatching {
            val ss = ServerSocket(port).apply { reuseAddress = true }
            serverSocket = ss
            boundPortRef.set(ss.localPort)
            running.set(true)
            acceptExecutor = Executors.newSingleThreadExecutor { r ->
                Thread(r, "OmniView-NodeCtrl-Accept").apply { isDaemon = true }
            }
            workerExecutor = Executors.newCachedThreadPool { r ->
                Thread(r, "OmniView-NodeCtrl-Worker").apply { isDaemon = true }
            }
            acceptExecutor?.execute { acceptLoop(ss) }
            ss.localPort
        }
    }

    fun stop() {
        running.set(false)
        boundPortRef.set(0)
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { acceptExecutor?.shutdownNow() }
        runCatching { workerExecutor?.shutdownNow() }
        acceptExecutor = null
        workerExecutor = null
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (running.get() && !ss.isClosed) {
            try {
                val client = ss.accept()
                client.soTimeout = 5_000
                workerExecutor?.execute { handleClient(client) }
            } catch (_: Exception) {
                if (!running.get()) break
            }
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.use { s ->
                val reader = BufferedReader(InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.trim().split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase(Locale.US)
                val path = parts[1].substringBefore('?')

                val headers = mutableMapOf<String, String>()
                var contentLength = 0
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        val k = line.substring(0, idx).trim().lowercase(Locale.US)
                        val v = line.substring(idx + 1).trim()
                        headers[k] = v
                        if (k == "content-length") {
                            contentLength = v.toIntOrNull()?.coerceIn(0, 16_384) ?: 0
                        }
                    }
                }

                val bodyChars = if (contentLength > 0) {
                    val buf = CharArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = reader.read(buf, read, contentLength - read)
                        if (n <= 0) break
                        read += n
                    }
                    String(buf, 0, read)
                } else {
                    ""
                }

                if (method == "OPTIONS") {
                    writeHttpJson(s, 200, "OK", """{"ok":true}""")
                    return
                }

                // Always allow status read with basic info; require PIN/Basic auth for mutations when requireAuth is true
                val isMutation = method != "GET"
                if (requireAuth && isMutation && !isAuthorized(headers)) {
                    writeHttpJson(s, 401, "Unauthorized", """{"ok":false,"error":"Unauthorized"}""")
                    return
                }

                when {
                    method == "GET" && (path == "/api/node/status" || path == "/status") -> {
                        val t = handler.getTelemetry()
                        writeHttpJson(s, 200, "OK", serializeTelemetryJson(t))
                    }

                    method == "POST" && path == "/api/node/torch" -> {
                        val desired = extractJsonBoolean(bodyChars, "enabled")
                        val (ok, msg) = handler.setTorch(desired)
                        writeHttpJson(
                            s,
                            if (ok) 200 else 400,
                            if (ok) "OK" else "Bad Request",
                            serializeTelemetryJson(handler.getTelemetry(), ok = ok, message = msg)
                        )
                    }

                    method == "POST" && path == "/api/node/lens" -> {
                        val facingStr = extractJsonString(bodyChars, "facing")?.uppercase(Locale.US).orEmpty()
                        val desired = when (facingStr) {
                            "FRONT" -> NodeLensFacing.FRONT
                            "BACK" -> NodeLensFacing.BACK
                            else -> null
                        }
                        val (ok, msg) = handler.switchLens(desired)
                        writeHttpJson(
                            s,
                            if (ok) 200 else 400,
                            if (ok) "OK" else "Bad Request",
                            serializeTelemetryJson(handler.getTelemetry(), ok = ok, message = msg)
                        )
                    }

                    method == "POST" && path == "/api/node/zoom" -> {
                        val ratio = extractJsonDouble(bodyChars, "ratio")?.toFloat()?.coerceIn(1.0f, 5.0f) ?: 1.0f
                        val (ok, msg) = handler.setZoom(ratio)
                        writeHttpJson(
                            s,
                            if (ok) 200 else 400,
                            if (ok) "OK" else "Bad Request",
                            serializeTelemetryJson(handler.getTelemetry(), ok = ok, message = msg)
                        )
                    }

                    method == "POST" && path == "/api/node/siren" -> {
                        val active = extractJsonBoolean(bodyChars, "active")
                        val (ok, msg) = handler.setSiren(active)
                        writeHttpJson(
                            s,
                            if (ok) 200 else 400,
                            if (ok) "OK" else "Bad Request",
                            serializeTelemetryJson(handler.getTelemetry(), ok = ok, message = msg)
                        )
                    }

                    method == "POST" && path == "/api/node/quality" -> {
                        val presetName = extractJsonString(bodyChars, "preset").orEmpty()
                        val preset = runCatching { NodeResolutionPreset.valueOf(presetName) }.getOrNull()
                        if (preset == null) {
                            writeHttpJson(s, 400, "Bad Request", """{"ok":false,"error":"Invalid preset"}""")
                        } else {
                            val (ok, msg) = handler.setPreset(preset)
                            writeHttpJson(
                                s,
                                if (ok) 200 else 400,
                                if (ok) "OK" else "Bad Request",
                                serializeTelemetryJson(handler.getTelemetry(), ok = ok, message = msg)
                            )
                        }
                    }

                    else -> {
                        writeHttpJson(s, 404, "Not Found", """{"ok":false,"error":"Not found"}""")
                    }
                }
            }
        } catch (_: Exception) {
            // Ignore malformed client requests
        }
    }

    private fun isAuthorized(headers: Map<String, String>): Boolean {
        if (!requireAuth || pinCode.isBlank()) return true
        val pinHeader = headers["x-node-pin"]?.trim()
        if (!pinHeader.isNullOrBlank() && pinHeader == pinCode) return true
        val auth = headers["authorization"]?.trim().orEmpty()
        if (auth.startsWith("Basic ", ignoreCase = true)) {
            val decoded = runCatching {
                String(NodeBase64.decode(auth.substring(6).trim()), StandardCharsets.UTF_8)
            }.getOrNull()
            if (decoded == "$username:$pinCode" || decoded?.endsWith(":$pinCode") == true) {
                return true
            }
        }
        return false
    }

    private fun writeHttpJson(socket: Socket, code: Int, reason: String, json: String) {
        val body = json.toByteArray(StandardCharsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type, Authorization, X-Node-Pin\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(StandardCharsets.US_ASCII)
        val out = socket.getOutputStream()
        out.write(headers)
        out.write(body)
        out.flush()
    }

    companion object {
        private fun jsonStr(value: String): String {
            val escaped = buildString(value.length + 4) {
                for (ch in value) {
                    when (ch) {
                        '\\' -> append("\\\\")
                        '"' -> append("\\\"")
                        '\n' -> append("\\n")
                        '\r' -> append("\\r")
                        '\t' -> append("\\t")
                        else -> append(ch)
                    }
                }
            }
            return "\"$escaped\""
        }

        fun serializeTelemetryJson(
            t: NodeTelemetrySnapshot,
            ok: Boolean? = null,
            message: String? = null
        ): String = buildString {
            append("{")
            if (ok != null) append("\"ok\":").append(ok).append(",")
            if (message != null) append("\"message\":").append(jsonStr(message)).append(",")
            append("\"type\":\"omniview_camera_node\",")
            append("\"nodeId\":").append(jsonStr(t.nodeId)).append(",")
            append("\"nodeName\":").append(jsonStr(t.nodeName)).append(",")
            append("\"role\":").append(jsonStr(t.role.name)).append(",")
            append("\"ipAddress\":").append(jsonStr(t.ipAddress)).append(",")
            append("\"rtspPort\":").append(t.rtspPort).append(",")
            append("\"controlPort\":").append(t.controlPort).append(",")
            append("\"streamPath\":").append(jsonStr(t.streamPath)).append(",")
            append("\"rtspUrl\":").append(jsonStr(t.rtspUrl)).append(",")
            append("\"isStreaming\":").append(t.isStreaming).append(",")
            append("\"activeClients\":").append(t.activeClients).append(",")
            append("\"lensFacing\":").append(jsonStr(t.lensFacing.name)).append(",")
            append("\"torchEnabled\":").append(t.torchEnabled).append(",")
            append("\"sirenActive\":").append(t.sirenActive).append(",")
            append("\"zoomRatio\":").append(String.format(Locale.US, "%.2f", t.zoomRatio)).append(",")
            append("\"width\":").append(t.width).append(",")
            append("\"height\":").append(t.height).append(",")
            append("\"fps\":").append(t.fps).append(",")
            append("\"bitrateKbps\":").append(t.bitrateKbps).append(",")
            append("\"batteryPercent\":").append(t.batteryPercent).append(",")
            append("\"isCharging\":").append(t.isCharging).append(",")
            append("\"batteryTempC\":").append(String.format(Locale.US, "%.1f", t.batteryTempC)).append(",")
            append("\"wifiRssiDbm\":").append(t.wifiRssiDbm).append(",")
            append("\"thermalLevel\":").append(jsonStr(t.thermalLevel.name)).append(",")
            append("\"lowBatteryWarning\":").append(t.lowBatteryWarning).append(",")
            append("\"audioEnabled\":").append(t.audioEnabled).append(",")
            append("\"requiresAuth\":").append(t.requiresAuth).append(",")
            append("\"uptimeSeconds\":").append(t.uptimeSeconds)
            append("}")
        }

        fun extractJsonString(json: String, key: String): String? {
            val regex = Regex("\"${Regex.escape(key)}\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
            val raw = regex.find(json)?.groupValues?.getOrNull(1) ?: return null
            return raw.replace("\\\"", "\"").replace("\\\\", "\\")
        }

        fun extractJsonBoolean(json: String, key: String): Boolean? {
            val regex = Regex("\"${Regex.escape(key)}\"\\s*:\\s*(true|false)", RegexOption.IGNORE_CASE)
            return regex.find(json)?.groupValues?.getOrNull(1)?.lowercase(Locale.US)?.toBooleanStrictOrNull()
        }

        fun extractJsonDouble(json: String, key: String): Double? {
            val regex = Regex("\"${Regex.escape(key)}\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)")
            return regex.find(json)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        }

        fun extractJsonInt(json: String, key: String): Int? = extractJsonDouble(json, key)?.toInt()

        fun parseRemoteHealth(
            json: String,
            host: String,
            fallbackControlPort: Int = CameraNodeConfig.DEFAULT_CONTROL_PORT
        ): RemoteNodeHealth? {
            val type = extractJsonString(json, "type")
            val rtspPort = extractJsonInt(json, "rtspPort")
            if (type != "omniview_camera_node" && rtspPort == null) return null

            val lens = runCatching {
                NodeLensFacing.valueOf(extractJsonString(json, "lensFacing") ?: NodeLensFacing.BACK.name)
            }.getOrDefault(NodeLensFacing.BACK)
            val thermal = runCatching {
                ThermalGuardLevel.valueOf(extractJsonString(json, "thermalLevel") ?: ThermalGuardLevel.NORMAL.name)
            }.getOrDefault(ThermalGuardLevel.NORMAL)

            val resolvedRtspPort = rtspPort ?: CameraNodeConfig.DEFAULT_RTSP_PORT
            val path = extractJsonString(json, "streamPath")?.takeIf { it.isNotBlank() }
                ?: CameraNodeConfig.DEFAULT_STREAM_PATH
            val cleanPath = if (path.startsWith("/")) path else "/$path"

            return RemoteNodeHealth(
                host = host,
                controlPort = extractJsonInt(json, "controlPort") ?: fallbackControlPort,
                nodeId = extractJsonString(json, "nodeId").orEmpty(),
                nodeName = extractJsonString(json, "nodeName") ?: "OmniCam Node",
                rtspUrl = "rtsp://$host:$resolvedRtspPort$cleanPath",
                isStreaming = extractJsonBoolean(json, "isStreaming") ?: false,
                activeClients = extractJsonInt(json, "activeClients") ?: 0,
                lensFacing = lens,
                torchEnabled = extractJsonBoolean(json, "torchEnabled") ?: false,
                sirenActive = extractJsonBoolean(json, "sirenActive") ?: false,
                zoomRatio = extractJsonDouble(json, "zoomRatio")?.toFloat() ?: 1.0f,
                batteryPercent = extractJsonInt(json, "batteryPercent") ?: 100,
                isCharging = extractJsonBoolean(json, "isCharging") ?: false,
                batteryTempC = extractJsonDouble(json, "batteryTempC")?.toFloat() ?: 0f,
                wifiRssiDbm = extractJsonInt(json, "wifiRssiDbm") ?: 0,
                thermalLevel = thermal,
                lowBatteryWarning = extractJsonBoolean(json, "lowBatteryWarning") ?: false,
                requiresAuth = extractJsonBoolean(json, "requiresAuth") ?: false,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }
}

/**
 * UDP Broadcast Discovery Beacon (port 45554) so OmniView Master NVR immediately finds
 * Android Camera Nodes even on routers/hotspots that block mDNS multicast.
 */
class CameraNodeUdpBeacon(
    private val telemetryProvider: () -> NodeTelemetrySnapshot
) {
    private val running = AtomicBoolean(false)
    private var socket: DatagramSocket? = null
    private var thread: Thread? = null

    fun start(port: Int = BEACON_PORT) {
        if (running.get()) return
        running.set(true)
        thread = Thread({
            try {
                val ds = DatagramSocket(port).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 1_000
                }
                socket = ds
                val buf = ByteArray(1024)
                while (running.get() && !ds.isClosed) {
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        ds.receive(packet)
                        val msg = String(packet.data, 0, packet.length, StandardCharsets.UTF_8).trim()
                        if (msg.startsWith(DISCOVER_MAGIC)) {
                            val telemetry = telemetryProvider()
                            val payload = CameraNodeControlServer.serializeTelemetryJson(telemetry)
                                .toByteArray(StandardCharsets.UTF_8)
                            val reply = DatagramPacket(payload, payload.size, packet.address, packet.port)
                            ds.send(reply)
                        }
                    } catch (_: SocketTimeoutException) {
                        // Poll running flag
                    } catch (_: Exception) {
                        if (!running.get()) break
                    }
                }
            } catch (_: Exception) {
                // Port unavailable
            } finally {
                runCatching { socket?.close() }
                socket = null
            }
        }, "OmniView-NodeBeacon").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running.set(false)
        runCatching { socket?.close() }
        socket = null
        thread = null
    }

    companion object {
        const val BEACON_PORT = 45554
        const val DISCOVER_MAGIC = "OMNIVIEW_NODE_DISCOVER_V1"

        fun discoverNodesOnLan(
            localIpv4s: List<String>,
            beaconPort: Int = BEACON_PORT,
            timeoutMs: Long = 1_200L
        ): List<RemoteNodeHealth> {
            val found = LinkedHashMap<String, RemoteNodeHealth>()
            val probeBytes = DISCOVER_MAGIC.toByteArray(StandardCharsets.UTF_8)
            var sock: DatagramSocket? = null
            try {
                sock = DatagramSocket(0).apply {
                    broadcast = true
                    soTimeout = 250
                }
                fun sendProbes() {
                    runCatching {
                        sock.send(DatagramPacket(probeBytes, probeBytes.size, InetAddress.getByName("255.255.255.255"), beaconPort))
                    }
                    for (ip in localIpv4s) {
                        val parts = ip.split(".")
                        if (parts.size == 4) {
                            runCatching {
                                val bcast = InetAddress.getByName("${parts[0]}.${parts[1]}.${parts[2]}.255")
                                sock.send(DatagramPacket(probeBytes, probeBytes.size, bcast, beaconPort))
                            }
                        }
                    }
                }
                sendProbes()
                var secondSent = false
                val start = System.currentTimeMillis()
                val deadline = start + timeoutMs
                val buf = ByteArray(4096)
                while (System.currentTimeMillis() < deadline) {
                    if (!secondSent && System.currentTimeMillis() - start >= 350L) {
                        sendProbes()
                        secondSent = true
                    }
                    try {
                        val recv = DatagramPacket(buf, buf.size)
                        sock.receive(recv)
                        val senderIp = recv.address?.hostAddress ?: continue
                        val jsonStr = String(recv.data, 0, recv.length, StandardCharsets.UTF_8)
                        val parsed = CameraNodeControlServer.parseRemoteHealth(jsonStr, senderIp) ?: continue
                        found[senderIp] = parsed
                    } catch (_: SocketTimeoutException) {
                        // continue until deadline
                    }
                }
            } catch (_: Exception) {
                // Ignore network restriction
            } finally {
                runCatching { sock?.close() }
            }
            return found.values.toList()
        }
    }
}

/**
 * Pure-Kotlin HTTP Client used by Master NVR & Remote Web Hub to poll health and send remote commands
 * (Torch, Flip Lens, Zoom, Siren, Quality) to any OmniView Android Camera Node.
 */
object RemoteNodeClient {

    suspend fun fetchStatus(
        host: String,
        controlPort: Int = CameraNodeConfig.DEFAULT_CONTROL_PORT,
        timeoutMs: Int = 1_500
    ): RemoteNodeHealth? = withContext(Dispatchers.IO) {
        fetchStatusSync(host, controlPort, timeoutMs)
    }

    fun fetchStatusSync(
        host: String,
        controlPort: Int = CameraNodeConfig.DEFAULT_CONTROL_PORT,
        timeoutMs: Int = 1_500
    ): RemoteNodeHealth? {
        return runCatching {
            val url = URL("http://$host:$controlPort/api/node/status")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
            }
            try {
                if (conn.responseCode != 200) return null
                val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                CameraNodeControlServer.parseRemoteHealth(body, host, controlPort)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    suspend fun sendCommand(
        host: String,
        endpointPath: String,
        jsonPayload: String = "{}",
        controlPort: Int = CameraNodeConfig.DEFAULT_CONTROL_PORT,
        pinCode: String = "",
        timeoutMs: Int = 2_500
    ): Result<RemoteNodeHealth?> = withContext(Dispatchers.IO) {
        sendCommandSync(host, endpointPath, jsonPayload, controlPort, pinCode, timeoutMs)
    }

    fun sendCommandSync(
        host: String,
        endpointPath: String,
        jsonPayload: String = "{}",
        controlPort: Int = CameraNodeConfig.DEFAULT_CONTROL_PORT,
        pinCode: String = "",
        timeoutMs: Int = 2_500
    ): Result<RemoteNodeHealth?> = runCatching {
        val cleanPath = if (endpointPath.startsWith("/")) endpointPath else "/$endpointPath"
        val url = URL("http://$host:$controlPort$cleanPath")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (pinCode.isNotBlank()) {
                setRequestProperty("X-Node-Pin", pinCode)
            }
        }
        try {
            val bytes = jsonPayload.toByteArray(StandardCharsets.UTF_8)
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Node HTTP $code: $text")
            }
            CameraNodeControlServer.parseRemoteHealth(text, host, controlPort)
        } finally {
            conn.disconnect()
        }
    }
}
