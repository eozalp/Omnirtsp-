package com.example.engine

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import com.example.data.model.CameraEntity
import com.example.data.model.MotionAlertEntity
import com.example.data.model.RecordedClipEntity
import com.example.data.model.StreamTelemetry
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
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

enum class EndpointKind {
    TAILSCALE,
    WIREGUARD,
    ZEROTIER,
    VPN_TUNNEL,
    WIFI_LAN,
    HOTSPOT_USB,
    EXTERNAL_TUNNEL,
    OTHER
}

enum class HubAccessScope {
    ALL_INTERFACES,
    VPN_ONLY,
    LAN_AND_VPN
}

enum class HubConnectionProfile {
    AUTO_BEST,
    TAILSCALE,
    WIREGUARD_VPN,
    LOCAL_LAN,
    HOTSPOT_TETHER,
    REVERSE_PROXY_TUNNEL
}

enum class PasswordStrength {
    WEAK,
    FAIR,
    STRONG
}

data class NetworkEndpoint(
    val interfaceName: String,
    val ipAddress: String,
    val kind: EndpointKind,
    val url: String
)

data class RemoteHubState(
    val isEnabled: Boolean = false,
    val isRunning: Boolean = false,
    val port: Int = RemoteHubServer.DEFAULT_PORT,
    val username: String = "admin",
    val passwordSaltHex: String = "",
    val passwordHashHex: String = "",
    val passwordIterations: Int = RemoteHubServer.DEFAULT_PBKDF2_ITERATIONS,
    val apiKeyEnabled: Boolean = false,
    val apiKeySha256Hex: String = "",
    val allowRemoteControl: Boolean = true,
    val accessScope: HubAccessScope = HubAccessScope.ALL_INTERFACES,
    val connectionProfile: HubConnectionProfile = HubConnectionProfile.AUTO_BEST,
    val externalUrl: String = "",
    val endpoints: List<NetworkEndpoint> = emptyList(),
    val activeConnections: Int = 0,
    val activeSessionCount: Int = 0,
    val lastRequestSummary: String = "",
    val lastError: String? = null,
    val batteryPercent: Int = 100,
    val isPluggedIn: Boolean = false,
    val freeStorageMb: Long = 0L
) {
    val tailscaleEndpoint: NetworkEndpoint?
        get() = endpoints.firstOrNull { it.kind == EndpointKind.TAILSCALE }

    val vpnEndpoints: List<NetworkEndpoint>
        get() = endpoints.filter {
            it.kind == EndpointKind.TAILSCALE ||
                it.kind == EndpointKind.WIREGUARD ||
                it.kind == EndpointKind.ZEROTIER ||
                it.kind == EndpointKind.VPN_TUNNEL
        }

    val primaryLanEndpoint: NetworkEndpoint?
        get() = endpoints.firstOrNull { it.kind == EndpointKind.WIFI_LAN }

    val externalEndpoint: NetworkEndpoint?
        get() = endpoints.firstOrNull { it.kind == EndpointKind.EXTERNAL_TUNNEL }

    val bestAccessUrl: String?
        get() = externalEndpoint?.url
            ?: tailscaleEndpoint?.url
            ?: vpnEndpoints.firstOrNull()?.url
            ?: primaryLanEndpoint?.url
            ?: endpoints.firstOrNull()?.url
}

data class HttpByteRange(
    val start: Long,
    val end: Long,
    val totalLength: Long
) {
    val contentLength: Long get() = (end - start + 1L).coerceAtLeast(0L)
}

data class HubCameraSnapshot(
    val id: String,
    val name: String,
    val location: String,
    val onvifPort: Int,
    val rotationDegrees: Float,
    val isMotionDetectionEnabled: Boolean,
    val isLive: Boolean,
    val isReconnecting: Boolean,
    val fps: Int,
    val bitrateKbps: Int,
    val resolution: String,
    val codec: String,
    val isRecording: Boolean,
    val isAndroidNode: Boolean = false,
    val nodeBatteryPercent: Int = -1,
    val nodeTempC: Float = 0f,
    val nodeIsCharging: Boolean = false,
    val nodeTorchEnabled: Boolean = false,
    val nodeSirenActive: Boolean = false,
    val nodeLensFacing: String = "BACK"
)

data class HubClipSnapshot(
    val id: String,
    val cameraId: String,
    val cameraName: String,
    val timestamp: Long,
    val durationSeconds: Int,
    val fileSizeMb: Float,
    val triggerType: String,
    val filePath: String
)

data class HubAlertSnapshot(
    val id: String,
    val cameraId: String,
    val cameraName: String,
    val timestamp: Long,
    val severity: String,
    val motionLevel: Int,
    val description: String,
    val isRead: Boolean
)

data class HubSystemHealth(
    val deviceName: String = "OmniView Hub",
    val batteryPercent: Int = 100,
    val isPluggedIn: Boolean = false,
    val freeStorageMb: Long = 0L,
    val batteryTempC: Float = 0f,
    val totalStorageMb: Long = 0L,
    val ramUsedPercent: Int = 0,
    val uptimeSeconds: Long = 0L,
    val thermalStatus: String = "NORMAL"
)

interface RemoteHubBackend {
    fun getSystemHealth(): HubSystemHealth
    fun getCameras(): List<HubCameraSnapshot>
    fun getClips(cameraId: String? = null): List<HubClipSnapshot>
    fun getClipFile(clipId: String): File?
    fun getAlerts(limit: Int = 50): List<HubAlertSnapshot>
    fun captureCameraJpeg(cameraId: String): ByteArray?
    fun captureCameraJpeg(cameraId: String, maxSide: Int): ByteArray? = captureCameraJpeg(cameraId)
    fun performPtz(
        cameraId: String,
        action: String,
        pan: Float,
        tilt: Float,
        zoom: Float,
        presetToken: String
    ): Pair<Boolean, String>

    fun startRecording(cameraId: String): Boolean
    fun stopRecording(cameraId: String): Boolean
    fun triggerSnapshot(cameraId: String): Boolean
    fun performNodeCommand(cameraId: String, command: String, value: String = ""): Pair<Boolean, String> =
        false to "Not an Android Camera Node"
}

/**
 * Lightweight, zero-dependency HTTP/1.1 Surveillance Hub Server.
 * Supports multi-transport remote links (Tailscale, WireGuard, ZeroTier, Wi-Fi LAN, Hotspot/USB,
 * Cloudflare/Caddy reverse proxy URLs), access scope filtering, PBKDF2-HMAC-SHA256 username/password auth,
 * adaptive snapshot + dedicated MJPEG theater streaming, and byte-range MP4 timeline playback.
 */
class RemoteHubServer(
    private val backend: RemoteHubBackend
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var acceptJob: Job? = null
    private var serverSocket: ServerSocket? = null

    private val activeClientCount = AtomicInteger(0)
    private val activeMjpegCount = AtomicInteger(0)
    @Volatile
    private var startedAtMs: Long = System.currentTimeMillis()
    private val sessions = ConcurrentHashMap<String, Long>()
    private val mediaTokens = ConcurrentHashMap<String, MediaTokenEntry>()
    private val sessionToMediaToken = ConcurrentHashMap<String, String>()
    private val failedAttemptsByIp = ConcurrentHashMap<String, FailedAuthBucket>()

    private data class MediaTokenEntry(
        val sessionId: String,
        val expiresAtMs: Long
    )

    private data class FailedAuthBucket(
        val count: Int,
        val windowStartMs: Long,
        val blockedUntilMs: Long = 0L
    )

    private val _state = MutableStateFlow(RemoteHubState())
    val state: StateFlow<RemoteHubState> = _state.asStateFlow()

    val listeningPort: Int
        get() = serverSocket?.localPort ?: _state.value.port

    fun configure(
        enabled: Boolean,
        port: Int,
        username: String,
        passwordSaltHex: String,
        passwordHashHex: String,
        passwordIterations: Int = DEFAULT_PBKDF2_ITERATIONS,
        apiKeyEnabled: Boolean = false,
        apiKeySha256Hex: String = "",
        allowRemoteControl: Boolean = true,
        accessScope: HubAccessScope = HubAccessScope.ALL_INTERFACES,
        connectionProfile: HubConnectionProfile = HubConnectionProfile.AUTO_BEST,
        externalUrl: String = ""
    ) {
        val safePort = normalizePort(port)
        val safeUser = username.trim().ifBlank { "admin" }
        val health = safeHealth()
        val endpoints = buildAllEndpoints(safePort, externalUrl)
        val prev = _state.value
        val wasRunning = prev.isRunning
        val portChanged = prev.port != safePort
        val authChanged = prev.username != safeUser ||
            prev.passwordSaltHex != passwordSaltHex ||
            prev.passwordHashHex != passwordHashHex ||
            prev.apiKeySha256Hex != apiKeySha256Hex ||
            prev.apiKeyEnabled != apiKeyEnabled

        if (portChanged || authChanged) {
            sessions.clear()
            mediaTokens.clear()
            sessionToMediaToken.clear()
        }

        _state.value = prev.copy(
            isEnabled = enabled,
            port = safePort,
            username = safeUser,
            passwordSaltHex = passwordSaltHex,
            passwordHashHex = passwordHashHex,
            passwordIterations = passwordIterations.coerceAtLeast(1000),
            apiKeyEnabled = apiKeyEnabled,
            apiKeySha256Hex = apiKeySha256Hex,
            allowRemoteControl = allowRemoteControl,
            accessScope = accessScope,
            connectionProfile = connectionProfile,
            externalUrl = externalUrl.trim(),
            endpoints = endpoints,
            activeSessionCount = countActiveSessions(),
            batteryPercent = health.batteryPercent,
            isPluggedIn = health.isPluggedIn,
            freeStorageMb = health.freeStorageMb,
            lastError = null
        )

        if (enabled) {
            if (!wasRunning || portChanged) {
                restartServerSocket(safePort)
            }
        } else {
            stopServerSocket()
        }
    }

    fun startWithPassword(
        port: Int = _state.value.port,
        username: String = "admin",
        password: String,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
        allowRemoteControl: Boolean = _state.value.allowRemoteControl,
        accessScope: HubAccessScope = _state.value.accessScope,
        connectionProfile: HubConnectionProfile = _state.value.connectionProfile,
        externalUrl: String = _state.value.externalUrl
    ) {
        val (saltHex, hashHex) = hashPassword(password, iterations)
        configure(
            enabled = true,
            port = port,
            username = username,
            passwordSaltHex = saltHex,
            passwordHashHex = hashHex,
            passwordIterations = iterations,
            apiKeyEnabled = _state.value.apiKeyEnabled,
            apiKeySha256Hex = _state.value.apiKeySha256Hex,
            allowRemoteControl = allowRemoteControl,
            accessScope = accessScope,
            connectionProfile = connectionProfile,
            externalUrl = externalUrl
        )
    }

    fun stop() {
        _state.value = _state.value.copy(isEnabled = false)
        stopServerSocket()
    }

    fun revokeAllSessions() {
        sessions.clear()
        mediaTokens.clear()
        sessionToMediaToken.clear()
        _state.value = _state.value.copy(activeSessionCount = 0)
    }

    fun refreshNetworkAndHealth() {
        val cur = _state.value
        val activePort = serverSocket?.localPort?.takeIf { it > 0 } ?: cur.port
        val health = safeHealth()
        _state.value = cur.copy(
            endpoints = buildAllEndpoints(activePort, cur.externalUrl),
            activeSessionCount = countActiveSessions(),
            batteryPercent = health.batteryPercent,
            isPluggedIn = health.isPluggedIn,
            freeStorageMb = health.freeStorageMb
        )
    }

    private fun countActiveSessions(): Int {
        val now = System.currentTimeMillis()
        sessions.entries.removeIf { it.value <= now }
        mediaTokens.entries.removeIf { entry ->
            val expired = entry.value.expiresAtMs <= now
            val orphanedSession = !entry.value.sessionId.startsWith("direct:") &&
                !sessions.containsKey(entry.value.sessionId)
            expired || orphanedSession
        }
        sessionToMediaToken.entries.removeIf { !mediaTokens.containsKey(it.value) }
        return sessions.size
    }

    private fun issueMediaTokenForSession(sessionId: String, expiresAtMs: Long): String {
        val existing = sessionToMediaToken[sessionId]
        val existingEntry = existing?.let { mediaTokens[it] }
        if (existing != null && existingEntry != null && existingEntry.expiresAtMs > System.currentTimeMillis()) {
            return existing
        }
        val token = generateSessionId()
        mediaTokens[token] = MediaTokenEntry(sessionId = sessionId, expiresAtMs = expiresAtMs)
        sessionToMediaToken[sessionId] = token
        return token
    }

    private fun safeHealth(): HubSystemHealth {
        return try {
            backend.getSystemHealth()
        } catch (_: Exception) {
            HubSystemHealth()
        }
    }

    @Synchronized
    private fun restartServerSocket(requestedPort: Int) {
        stopServerSocketInternal()
        try {
            val socket = ServerSocket().apply {
                reuseAddress = true
                bind(java.net.InetSocketAddress(InetAddress.getByName("0.0.0.0"), requestedPort), 32)
            }
            serverSocket = socket
            startedAtMs = System.currentTimeMillis()
            val boundPort = socket.localPort
            val health = safeHealth()
            _state.value = _state.value.copy(
                isRunning = true,
                port = boundPort,
                endpoints = buildAllEndpoints(boundPort, _state.value.externalUrl),
                batteryPercent = health.batteryPercent,
                isPluggedIn = health.isPluggedIn,
                freeStorageMb = health.freeStorageMb,
                lastError = null
            )

            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        launch(Dispatchers.IO) {
                            handleClientSocket(client)
                        }
                    } catch (e: Exception) {
                        if (!socket.isClosed && isActive) {
                            _state.value = _state.value.copy(lastError = e.message ?: "Accept error")
                            delay(250)
                        } else {
                            break
                        }
                    }
                }
            }
        } catch (e: Exception) {
            _state.value = _state.value.copy(
                isRunning = false,
                lastError = e.message ?: "Failed to bind port $requestedPort"
            )
        }
    }

    @Synchronized
    private fun stopServerSocket() {
        stopServerSocketInternal()
        sessions.clear()
        mediaTokens.clear()
        sessionToMediaToken.clear()
        _state.value = _state.value.copy(
            isRunning = false,
            activeConnections = 0,
            activeSessionCount = 0
        )
    }

    private fun stopServerSocketInternal() {
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {}
        serverSocket = null
    }

    private fun handleClientSocket(client: Socket) {
        val currentActive = activeClientCount.incrementAndGet()
        _state.value = _state.value.copy(activeConnections = currentActive)
        try {
            client.soTimeout = 15_000
            client.tcpNoDelay = true
            val input = BufferedInputStream(client.getInputStream(), 16 * 1024)
            val output = client.getOutputStream()
            val remoteIp = client.inetAddress?.hostAddress ?: "unknown"
            val localIp = client.localAddress?.hostAddress ?: ""

            val request = readHttpRequest(input) ?: return
            val path = request.pathOnly
            val query = parseQueryParams(request.rawQuery)

            // Access Scope check (Tailscale / VPN-only / LAN+VPN / All)
            val currentScope = _state.value.accessScope
            if (!isClientAllowedByScope(remoteIp, localIp, currentScope, _state.value.endpoints)) {
                _state.value = _state.value.copy(
                    lastRequestSummary = "Blocked ($currentScope): $remoteIp"
                )
                sendTextResponse(
                    output = output,
                    statusCode = 403,
                    statusText = "Forbidden",
                    body = """{"error":"Blocked by Hub Access Scope (${currentScope.name})"}""",
                    contentType = "application/json; charset=utf-8"
                )
                return
            }

            if (path != "/health" && !path.endsWith("/mjpeg") && !path.endsWith("/frame.jpg")) {
                _state.value = _state.value.copy(
                    lastRequestSummary = "$remoteIp • ${request.method} $path"
                )
            }

            if (request.method.equals("OPTIONS", ignoreCase = true)) {
                sendTextResponse(output, 204, "No Content", "", "text/plain")
                return
            }

            if (path == "/health") {
                val json = """{"status":"ok","service":"omniview-hub","port":$listeningPort,"scope":${jsonStr(currentScope.name)}}"""
                sendTextResponse(output, 200, "OK", json, "application/json; charset=utf-8")
                return
            }

            if (path == "/api/login" && request.method.equals("POST", ignoreCase = true)) {
                handleLogin(remoteIp, request, output)
                return
            }

            if (path == "/api/logout" && request.method.equals("POST", ignoreCase = true)) {
                extractSessionCookie(request.headers["cookie"])?.let { sid ->
                    sessions.remove(sid)
                    sessionToMediaToken.remove(sid)?.let { mediaTokens.remove(it) }
                }
                _state.value = _state.value.copy(activeSessionCount = countActiveSessions())
                val json = """{"ok":true}"""
                sendTextResponse(
                    output = output,
                    statusCode = 200,
                    statusText = "OK",
                    body = json,
                    contentType = "application/json; charset=utf-8",
                    extraHeaders = listOf("Set-Cookie: $SESSION_COOKIE_NAME=; Path=/; Max-Age=0; HttpOnly; SameSite=Strict")
                )
                return
            }

            val isAuthenticated = isRequestAuthenticated(request, query)

            if (path == "/" || path == "/index.html") {
                val mediaToken = if (isAuthenticated) {
                    val sid = extractSessionCookie(request.headers["cookie"])?.takeIf { sessions.containsKey(it) }
                    val now = System.currentTimeMillis()
                    if (sid != null) {
                        issueMediaTokenForSession(sid, sessions[sid] ?: (now + SESSION_TTL_MS))
                    } else {
                        val directSid = "direct:${generateSessionId()}"
                        issueMediaTokenForSession(directSid, now + SESSION_TTL_MS)
                    }
                } else {
                    ""
                }
                val html = buildWebConsoleHtml(
                    isAuthenticated = isAuthenticated,
                    usernameHint = _state.value.username,
                    mediaToken = mediaToken
                )
                sendTextResponse(
                    output = output,
                    statusCode = 200,
                    statusText = "OK",
                    body = html,
                    contentType = "text/html; charset=utf-8",
                    extraHeaders = listOf(
                        "X-Frame-Options: DENY",
                        "Referrer-Policy: no-referrer",
                        "Content-Security-Policy: default-src 'self'; img-src 'self' data: blob:; media-src 'self' blob:; style-src 'self' 'unsafe-inline'; script-src 'self' 'unsafe-inline'; frame-ancestors 'none'"
                    )
                )
                return
            }

            if (!isAuthenticated) {
                recordFailedAttempt(remoteIp)
                val err = """{"error":"Unauthorized"}"""
                sendTextResponse(
                    output = output,
                    statusCode = 401,
                    statusText = "Unauthorized",
                    body = err,
                    contentType = "application/json; charset=utf-8",
                    extraHeaders = listOf("""WWW-Authenticate: Basic realm="OmniView Hub"""")
                )
                return
            }

            routeAuthenticatedApi(
                method = request.method.uppercase(Locale.US),
                path = path,
                query = query,
                request = request,
                client = client,
                output = output
            )
        } catch (_: Exception) {
            // Client disconnected or timeout
        } finally {
            try {
                client.close()
            } catch (_: Exception) {}
            val remaining = activeClientCount.decrementAndGet().coerceAtLeast(0)
            _state.value = _state.value.copy(activeConnections = remaining)
        }
    }

    private fun handleLogin(remoteIp: String, request: ParsedHttpRequest, output: OutputStream) {
        val now = System.currentTimeMillis()
        val bucket = failedAttemptsByIp[remoteIp]
        if (bucket != null && bucket.blockedUntilMs > now) {
            val retrySecs = ((bucket.blockedUntilMs - now) / 1000L).coerceAtLeast(1L)
            val err = """{"error":${jsonStr("Too many failed attempts. Try again in ${retrySecs}s.")}}"""
            sendTextResponse(
                output = output,
                statusCode = 429,
                statusText = "Too Many Requests",
                body = err,
                contentType = "application/json; charset=utf-8",
                extraHeaders = listOf("Retry-After: $retrySecs")
            )
            return
        }

        val bodyStr = request.body.toString(StandardCharsets.UTF_8).trim()
        val submittedUser: String
        val submittedPass: String
        if (bodyStr.startsWith("{")) {
            submittedUser = extractJsonString(bodyStr, "username").orEmpty().trim()
            submittedPass = extractJsonString(bodyStr, "password").orEmpty()
        } else {
            val form = parseQueryParams(bodyStr)
            submittedUser = form["username"].orEmpty().trim()
            submittedPass = form["password"].orEmpty()
        }

        val st = _state.value
        val valid = verifyHubCredentials(submittedUser, submittedPass, st)
        if (valid) {
            failedAttemptsByIp.remove(remoteIp)
            val sessionId = generateSessionId()
            sessions[sessionId] = now + SESSION_TTL_MS
            _state.value = _state.value.copy(activeSessionCount = countActiveSessions())
            val resp = """{"ok":true,"username":${jsonStr(st.username)}}"""
            sendTextResponse(
                output = output,
                statusCode = 200,
                statusText = "OK",
                body = resp,
                contentType = "application/json; charset=utf-8",
                extraHeaders = listOf("Set-Cookie: $SESSION_COOKIE_NAME=$sessionId; Path=/; HttpOnly; SameSite=Strict")
            )
        } else {
            recordFailedAttempt(remoteIp)
            val resp = """{"ok":false,"error":"Invalid username or password"}"""
            sendTextResponse(output, 401, "Unauthorized", resp, "application/json; charset=utf-8")
        }
    }

    private fun verifyHubCredentials(
        submittedUser: String,
        submittedPass: String,
        st: RemoteHubState
    ): Boolean {
        if (st.passwordSaltHex.isBlank() || st.passwordHashHex.isBlank()) return false
        if (submittedUser.isBlank() || submittedPass.isEmpty()) return false
        if (!constantTimeEquals(submittedUser, st.username)) return false
        return verifyPassword(
            password = submittedPass,
            saltHex = st.passwordSaltHex,
            hashHex = st.passwordHashHex,
            iterations = st.passwordIterations
        )
    }

    private fun recordFailedAttempt(remoteIp: String) {
        val now = System.currentTimeMillis()
        val existing = failedAttemptsByIp[remoteIp]
        if (existing == null || now - existing.windowStartMs > 60_000L) {
            failedAttemptsByIp[remoteIp] = FailedAuthBucket(count = 1, windowStartMs = now)
        } else {
            val nextCount = existing.count + 1
            val blockedUntil = if (nextCount >= 8) now + 30_000L else existing.blockedUntilMs
            failedAttemptsByIp[remoteIp] = existing.copy(count = nextCount, blockedUntilMs = blockedUntil)
        }
    }

    private fun isRequestAuthenticated(
        request: ParsedHttpRequest,
        query: Map<String, String>
    ): Boolean {
        val st = _state.value

        // 1. HttpOnly Session Cookie
        val cookieToken = extractSessionCookie(request.headers["cookie"])
        if (!cookieToken.isNullOrBlank()) {
            val expiresAt = sessions[cookieToken]
            if (expiresAt != null) {
                if (expiresAt > System.currentTimeMillis()) {
                    return true
                } else {
                    sessions.remove(cookieToken)
                }
            }
        }

        // 2. HTTP Basic Auth (Username + PBKDF2-verified Password)
        val authHeader = request.headers["authorization"].orEmpty()
        if (authHeader.startsWith("Basic ", ignoreCase = true)) {
            val b64 = authHeader.substring(6).trim()
            val decoded = runCatching {
                decodeBase64Bytes(b64)?.toString(StandardCharsets.UTF_8)
            }.getOrNull()
            if (decoded != null && decoded.contains(":")) {
                val u = decoded.substringBefore(":")
                val p = decoded.substringAfter(":")
                if (verifyHubCredentials(u, p, st)) return true
            }
        }

        // 3. Optional revocable API Key (stored strictly as SHA-256 hash)
        if (st.apiKeyEnabled && st.apiKeySha256Hex.isNotBlank()) {
            val bearer = if (authHeader.startsWith("Bearer ", ignoreCase = true)) {
                authHeader.substring(7).trim()
            } else {
                ""
            }
            if (bearer.isNotEmpty() && verifyApiKey(bearer, st.apiKeySha256Hex)) return true

            val headerKey = (request.headers["x-hub-token"] ?: request.headers["x-hub-api-key"]).orEmpty().trim()
            if (headerKey.isNotEmpty() && verifyApiKey(headerKey, st.apiKeySha256Hex)) return true

            val queryKey = query["apiKey"].orEmpty().trim()
            if (queryKey.isNotEmpty() && verifyApiKey(queryKey, st.apiKeySha256Hex)) return true
        }

        // 4. Scoped Media Token (?mt=...) ONLY for read-only media element GET/HEAD routes
        val isMediaMethod = request.method.equals("GET", ignoreCase = true) ||
            request.method.equals("HEAD", ignoreCase = true)
        if (isMediaMethod && isMediaStreamPath(request.pathOnly)) {
            val mt = query["mt"].orEmpty().trim()
            if (mt.isNotEmpty()) {
                val entry = mediaTokens[mt]
                if (entry != null) {
                    val now = System.currentTimeMillis()
                    val sessionValid = entry.sessionId.startsWith("direct:") ||
                        (sessions[entry.sessionId]?.let { it > now } == true)
                    if (entry.expiresAtMs > now && sessionValid) {
                        return true
                    } else {
                        mediaTokens.remove(mt)
                    }
                }
            }
        }

        return false
    }

    private fun routeAuthenticatedApi(
        method: String,
        path: String,
        query: Map<String, String>,
        request: ParsedHttpRequest,
        client: Socket,
        output: OutputStream
    ) {
        when {
            path == "/api/status" && method == "GET" -> {
                val health = safeHealth()
                val activePort = listeningPort
                val endpoints = buildAllEndpoints(activePort, _state.value.externalUrl)
                _state.value = _state.value.copy(
                    endpoints = endpoints,
                    activeSessionCount = countActiveSessions(),
                    batteryPercent = health.batteryPercent,
                    isPluggedIn = health.isPluggedIn,
                    freeStorageMb = health.freeStorageMb
                )
                val cameras = backend.getCameras()
                val uptimeSec = health.uptimeSeconds.takeIf { it > 0L }
                    ?: ((System.currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(0L)
                val thermal = health.thermalStatus.ifBlank { computeThermalStatus(health.batteryTempC) }
                val endpointsJson = endpoints.joinToString(",", "[", "]") { ep ->
                    """{"interface":${jsonStr(ep.interfaceName)},"ip":${jsonStr(ep.ipAddress)},"kind":${jsonStr(ep.kind.name)},"url":${jsonStr(ep.url)}}"""
                }
                val json = """{"deviceName":${jsonStr(health.deviceName)},"username":${jsonStr(_state.value.username)},"batteryPercent":${health.batteryPercent},"batteryTempC":${String.format(Locale.US, "%.1f", health.batteryTempC)},"thermalStatus":${jsonStr(thermal)},"isPluggedIn":${health.isPluggedIn},"freeStorageMb":${health.freeStorageMb},"totalStorageMb":${health.totalStorageMb},"ramUsedPercent":${health.ramUsedPercent},"uptimeSeconds":$uptimeSec,"port":$activePort,"scope":${jsonStr(_state.value.accessScope.name)},"allowRemoteControl":${_state.value.allowRemoteControl},"activeConnections":${activeClientCount.get()},"activeSessions":${_state.value.activeSessionCount},"cameraCount":${cameras.size},"recordingCount":${cameras.count { it.isRecording }},"endpoints":$endpointsJson}"""
                sendTextResponse(output, 200, "OK", json, "application/json; charset=utf-8")
            }

            path == "/api/cameras" && method == "GET" -> {
                val cameras = backend.getCameras()
                val camsJson = cameras.joinToString(",", "[", "]") { cam ->
                    """{"id":${jsonStr(cam.id)},"name":${jsonStr(cam.name)},"location":${jsonStr(cam.location)},"onvifPort":${cam.onvifPort},"rotationDegrees":${cam.rotationDegrees},"isMotionDetectionEnabled":${cam.isMotionDetectionEnabled},"isLive":${cam.isLive},"isReconnecting":${cam.isReconnecting},"fps":${cam.fps},"bitrateKbps":${cam.bitrateKbps},"resolution":${jsonStr(cam.resolution)},"codec":${jsonStr(cam.codec)},"isRecording":${cam.isRecording},"isAndroidNode":${cam.isAndroidNode},"nodeBatteryPercent":${cam.nodeBatteryPercent},"nodeTempC":${String.format(Locale.US, "%.1f", cam.nodeTempC)},"nodeIsCharging":${cam.nodeIsCharging},"nodeTorchEnabled":${cam.nodeTorchEnabled},"nodeSirenActive":${cam.nodeSirenActive},"nodeLensFacing":${jsonStr(cam.nodeLensFacing)}}"""
                }
                sendTextResponse(output, 200, "OK", """{"cameras":$camsJson}""", "application/json; charset=utf-8")
            }

            path.startsWith("/api/cameras/") && path.endsWith("/frame.jpg") && method == "GET" -> {
                val cameraId = path.removePrefix("/api/cameras/").removeSuffix("/frame.jpg").trim('/')
                val requestedWidth = normalizeRequestedWidth(query["w"], defaultWidth = 960)
                val jpeg = backend.captureCameraJpeg(cameraId, requestedWidth)
                if (jpeg == null || jpeg.isEmpty()) {
                    sendTextResponse(output, 404, "Not Found", """{"error":"Camera frame unavailable"}""", "application/json")
                    return
                }
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: image/jpeg\r\n")
                    append("Content-Length: ${jpeg.size}\r\n")
                    append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
                    append("Connection: close\r\n\r\n")
                }
                output.write(headers.toByteArray(StandardCharsets.US_ASCII))
                output.write(jpeg)
                output.flush()
            }

            path.startsWith("/api/cameras/") && path.endsWith("/mjpeg") && method == "GET" -> {
                val cameraId = path.removePrefix("/api/cameras/").removeSuffix("/mjpeg").trim('/')
                val requestedWidth = normalizeRequestedWidth(query["w"], defaultWidth = 720)
                val requestedFps = query["fps"]?.toIntOrNull()?.coerceIn(1, 8) ?: 5
                streamMjpegLoop(cameraId, requestedWidth, requestedFps, client, output)
            }

            path.startsWith("/api/cameras/") && path.endsWith("/ptz") && method == "POST" -> {
                if (!_state.value.allowRemoteControl) {
                    sendTextResponse(output, 403, "Forbidden", """{"error":"Remote control disabled on hub"}""", "application/json")
                    return
                }
                val cameraId = path.removePrefix("/api/cameras/").removeSuffix("/ptz").trim('/')
                val rawBody = request.body.toString(StandardCharsets.UTF_8)
                val action = extractJsonString(rawBody, "action") ?: "stop"
                val pan = extractJsonDouble(rawBody, "pan")?.toFloat() ?: 0f
                val tilt = extractJsonDouble(rawBody, "tilt")?.toFloat() ?: 0f
                val zoom = extractJsonDouble(rawBody, "zoom")?.toFloat() ?: 0f
                val presetToken = extractJsonString(rawBody, "presetToken").orEmpty()
                val (ok, msg) = backend.performPtz(cameraId, action, pan, tilt, zoom, presetToken)
                val body = """{"ok":$ok,"message":${jsonStr(msg)}}"""
                sendTextResponse(output, if (ok) 200 else 400, if (ok) "OK" else "Bad Request", body, "application/json; charset=utf-8")
            }

            path.startsWith("/api/cameras/") && path.endsWith("/record/start") && method == "POST" -> {
                if (!_state.value.allowRemoteControl) {
                    sendTextResponse(output, 403, "Forbidden", """{"error":"Remote control disabled on hub"}""", "application/json")
                    return
                }
                val cameraId = path.removePrefix("/api/cameras/").removeSuffix("/record/start").trim('/')
                val started = backend.startRecording(cameraId)
                val body = """{"ok":$started,"isRecording":$started}"""
                sendTextResponse(output, if (started) 200 else 404, if (started) "OK" else "Not Found", body, "application/json; charset=utf-8")
            }

            path.startsWith("/api/cameras/") && path.endsWith("/record/stop") && method == "POST" -> {
                if (!_state.value.allowRemoteControl) {
                    sendTextResponse(output, 403, "Forbidden", """{"error":"Remote control disabled on hub"}""", "application/json")
                    return
                }
                val cameraId = path.removePrefix("/api/cameras/").removeSuffix("/record/stop").trim('/')
                val stopped = backend.stopRecording(cameraId)
                val body = """{"ok":$stopped,"isRecording":false}"""
                sendTextResponse(output, if (stopped) 200 else 404, if (stopped) "OK" else "Not Found", body, "application/json; charset=utf-8")
            }

            path.startsWith("/api/cameras/") && path.endsWith("/snapshot") && method == "POST" -> {
                if (!_state.value.allowRemoteControl) {
                    sendTextResponse(output, 403, "Forbidden", """{"error":"Remote control disabled on hub"}""", "application/json")
                    return
                }
                val cameraId = path.removePrefix("/api/cameras/").removeSuffix("/snapshot").trim('/')
                val triggered = backend.triggerSnapshot(cameraId)
                val body = """{"ok":$triggered}"""
                sendTextResponse(output, if (triggered) 200 else 404, if (triggered) "OK" else "Not Found", body, "application/json; charset=utf-8")
            }

            path.startsWith("/api/cameras/") && path.endsWith("/node") && method == "POST" -> {
                if (!_state.value.allowRemoteControl) {
                    sendTextResponse(output, 403, "Forbidden", """{"error":"Remote control disabled on hub"}""", "application/json")
                    return
                }
                val cameraId = path.removePrefix("/api/cameras/").removeSuffix("/node").trim('/')
                val rawBody = request.body.toString(StandardCharsets.UTF_8)
                val cmd = extractJsonString(rawBody, "command").orEmpty()
                val value = extractJsonString(rawBody, "value").orEmpty()
                val (ok, msg) = backend.performNodeCommand(cameraId, cmd, value)
                val body = """{"ok":$ok,"message":${jsonStr(msg)}}"""
                sendTextResponse(output, if (ok) 200 else 400, if (ok) "OK" else "Bad Request", body, "application/json; charset=utf-8")
            }

            path == "/api/clips" && method == "GET" -> {
                val cameraFilter = query["cameraId"]?.takeIf { it.isNotBlank() }
                val clips = backend.getClips(cameraFilter)
                val clipsJson = clips.joinToString(",", "[", "]") { clip ->
                    val fileBytes = runCatching { File(clip.filePath).length() }.getOrDefault(0L)
                    """{"id":${jsonStr(clip.id)},"cameraId":${jsonStr(clip.cameraId)},"cameraName":${jsonStr(clip.cameraName)},"timestamp":${clip.timestamp},"durationSeconds":${clip.durationSeconds},"fileSizeMb":${clip.fileSizeMb},"fileBytes":$fileBytes,"triggerType":${jsonStr(clip.triggerType)},"streamUrl":${jsonStr("/api/clips/${clip.id}/stream")}}"""
                }
                sendTextResponse(output, 200, "OK", """{"clips":$clipsJson}""", "application/json; charset=utf-8")
            }

            path.startsWith("/api/clips/") && path.endsWith("/stream") && (method == "GET" || method == "HEAD") -> {
                val clipId = path.removePrefix("/api/clips/").removeSuffix("/stream").trim('/')
                val file = backend.getClipFile(clipId)
                if (file == null || !file.exists() || file.length() <= 0L) {
                    sendTextResponse(output, 404, "Not Found", """{"error":"Clip file not found"}""", "application/json")
                    return
                }
                val asDownload = query["download"] == "1"
                streamFileWithRangeSupport(
                    file = file,
                    rangeHeader = request.headers["range"],
                    headOnly = method == "HEAD",
                    asDownload = asDownload,
                    client = client,
                    output = output
                )
            }

            path == "/api/alerts" && method == "GET" -> {
                val alerts = backend.getAlerts(50)
                val alertsJson = alerts.joinToString(",", "[", "]") { a ->
                    """{"id":${jsonStr(a.id)},"cameraId":${jsonStr(a.cameraId)},"cameraName":${jsonStr(a.cameraName)},"timestamp":${a.timestamp},"severity":${jsonStr(a.severity)},"motionLevel":${a.motionLevel},"description":${jsonStr(a.description)},"isRead":${a.isRead}}"""
                }
                sendTextResponse(output, 200, "OK", """{"alerts":$alertsJson}""", "application/json; charset=utf-8")
            }

            else -> {
                sendTextResponse(output, 404, "Not Found", "{\"error\":\"Route not found\"}", "application/json; charset=utf-8")
            }
        }
    }

    private fun streamMjpegLoop(
        cameraId: String,
        maxSide: Int,
        targetFps: Int,
        client: Socket,
        output: OutputStream
    ) {
        if (activeMjpegCount.incrementAndGet() > MAX_CONCURRENT_MJPEG_STREAMS) {
            activeMjpegCount.decrementAndGet()
            sendTextResponse(
                output = output,
                statusCode = 503,
                statusText = "Service Unavailable",
                body = """{"error":"Too many active MJPEG streams on hub. Switch to Eco Snapshot mode."}""",
                contentType = "application/json; charset=utf-8"
            )
            return
        }
        try {
            client.soTimeout = 30_000
            val boundary = "omniviewframe"
            val header = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: multipart/x-mixed-replace; boundary=$boundary\r\n")
                append("Cache-Control: no-store, no-cache, must-revalidate, pre-check=0, post-check=0, max-age=0\r\n")
                append("Pragma: no-cache\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(header.toByteArray(StandardCharsets.US_ASCII))
            output.flush()

            val frameIntervalMs = (1_000L / targetFps.coerceIn(1, 8)).coerceIn(125L, 1_000L)
            var lastSentRef: ByteArray? = null
            var lastSentAtMs = 0L

            while (!client.isClosed && _state.value.isRunning) {
                val tickStart = System.currentTimeMillis()
                val jpeg = backend.captureCameraJpeg(cameraId, maxSide)
                val now = System.currentTimeMillis()
                // Skip resending the exact same cached ByteArray instance unless 1.5s keepalive elapsed
                if (jpeg != null && jpeg.isNotEmpty() && (jpeg !== lastSentRef || (now - lastSentAtMs) >= 1_500L)) {
                    val partHeader = "--$boundary\r\nContent-Type: image/jpeg\r\nContent-Length: ${jpeg.size}\r\n\r\n"
                    output.write(partHeader.toByteArray(StandardCharsets.US_ASCII))
                    output.write(jpeg)
                    output.write("\r\n".toByteArray(StandardCharsets.US_ASCII))
                    output.flush()
                    lastSentRef = jpeg
                    lastSentAtMs = now
                }
                val elapsed = System.currentTimeMillis() - tickStart
                val sleepMs = (frameIntervalMs - elapsed).coerceAtLeast(35L)
                Thread.sleep(sleepMs)
            }
        } finally {
            activeMjpegCount.decrementAndGet()
        }
    }

    private fun streamFileWithRangeSupport(
        file: File,
        rangeHeader: String?,
        headOnly: Boolean,
        asDownload: Boolean,
        client: Socket,
        output: OutputStream
    ) {
        client.soTimeout = 60_000
        val totalLen = file.length()
        val dispHeader = if (asDownload) {
            "Content-Disposition: attachment; filename=\"${file.name.replace("\"", "")}\"\r\n"
        } else {
            "Content-Disposition: inline; filename=\"${file.name.replace("\"", "")}\"\r\n"
        }

        if (rangeHeader != null && rangeHeader.startsWith("bytes=", ignoreCase = true)) {
            val parsedRange = parseHttpRange(rangeHeader, totalLen)
            if (parsedRange == null) {
                val hdr = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$totalLen\r\nConnection: close\r\n\r\n"
                output.write(hdr.toByteArray(StandardCharsets.US_ASCII))
                output.flush()
                return
            }
            val hdr = buildString {
                append("HTTP/1.1 206 Partial Content\r\n")
                append("Content-Type: video/mp4\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Content-Range: bytes ${parsedRange.start}-${parsedRange.end}/$totalLen\r\n")
                append("Content-Length: ${parsedRange.contentLength}\r\n")
                append(dispHeader)
                append("Cache-Control: private, max-age=60\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(hdr.toByteArray(StandardCharsets.US_ASCII))
            if (!headOnly) {
                RandomAccessFile(file, "r").use { raf ->
                    raf.seek(parsedRange.start)
                    val buffer = ByteArray(32 * 1024)
                    var remaining = parsedRange.contentLength
                    while (remaining > 0L) {
                        val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                        val read = raf.read(buffer, 0, toRead)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        remaining -= read
                    }
                }
            }
            output.flush()
        } else {
            val hdr = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: video/mp4\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Content-Length: $totalLen\r\n")
                append(dispHeader)
                append("Cache-Control: private, max-age=60\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(hdr.toByteArray(StandardCharsets.US_ASCII))
            if (!headOnly) {
                file.inputStream().use { input ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                }
            }
            output.flush()
        }
    }

    private data class ParsedHttpRequest(
        val method: String,
        val pathOnly: String,
        val rawQuery: String,
        val headers: Map<String, String>,
        val body: ByteArray
    )

    private fun readHttpRequest(input: BufferedInputStream): ParsedHttpRequest? {
        val headerBytes = ByteArrayOutputStream()
        var matched = 0
        while (headerBytes.size() < 32 * 1024) {
            val b = input.read()
            if (b == -1) return null
            headerBytes.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                matched == 1 && b == '\n'.code -> 2
                matched == 3 && b == '\n'.code -> 4
                b == '\n'.code && headerBytes.size() >= 2 -> {
                    val arr = headerBytes.toByteArray()
                    if (arr[arr.size - 2] == '\n'.code.toByte()) 4 else 0
                }
                else -> 0
            }
            if (matched == 4) break
        }
        val headerBlock = headerBytes.toString(StandardCharsets.US_ASCII.name())
        val lines = headerBlock.split("\r\n", "\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null

        val requestParts = lines[0].split(" ")
        if (requestParts.size < 2) return null
        val method = requestParts[0].trim()
        val rawTarget = requestParts[1].trim()
        val qIdx = rawTarget.indexOf('?')
        val pathOnly = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
        val rawQuery = if (qIdx >= 0) rawTarget.substring(qIdx + 1) else ""

        val headers = LinkedHashMap<String, String>()
        for (i in 1 until lines.size) {
            val line = lines[i]
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim().lowercase(Locale.US)
                val value = line.substring(colon + 1).trim()
                headers[key] = value
            }
        }

        val contentLength = (headers["content-length"]?.toIntOrNull() ?: 0).coerceIn(0, 256 * 1024)
        val body = if (contentLength > 0) readExactBytes(input, contentLength) else ByteArray(0)
        return ParsedHttpRequest(method, pathOnly, rawQuery, headers, body)
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(out, offset, count - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == count) out else out.copyOf(offset)
    }

    private fun extractSessionCookie(cookieHeader: String?): String? {
        if (cookieHeader.isNullOrBlank()) return null
        return cookieHeader.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("$SESSION_COOKIE_NAME=") }
            ?.substringAfter("$SESSION_COOKIE_NAME=")
            ?.trim()
    }

    private fun sendTextResponse(
        output: OutputStream,
        statusCode: Int,
        statusText: String,
        body: String,
        contentType: String,
        extraHeaders: List<String> = emptyList()
    ) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $statusCode $statusText\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            extraHeaders.forEach { append("$it\r\n") }
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(StandardCharsets.US_ASCII))
        if (bytes.isNotEmpty()) {
            output.write(bytes)
        }
        output.flush()
    }

    fun release() {
        stop()
    }

    companion object {
        const val DEFAULT_PORT = 8088
        const val DEFAULT_PBKDF2_ITERATIONS = 100_000
        const val MAX_CONCURRENT_MJPEG_STREAMS = 6
        private const val SESSION_COOKIE_NAME = "omniview_hub_session"
        private const val SESSION_TTL_MS = 12L * 60L * 60L * 1000L
        private const val PASS_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#\$%"
        private const val HEX_CHARS = "0123456789abcdef"
        private val secureRandom = SecureRandom()

        fun normalizePort(port: Int): Int {
            return if (port == 0) 0 else port.coerceIn(1024, 65535)
        }

        fun normalizeRequestedWidth(raw: String?, defaultWidth: Int = 960): Int {
            val parsed = raw?.toIntOrNull() ?: return defaultWidth
            return when {
                parsed <= 480 -> 480
                parsed <= 720 -> 720
                else -> 960
            }
        }

        fun computeThermalStatus(tempC: Float): String {
            return when {
                tempC >= 45.0f -> "HOT"
                tempC >= 40.0f -> "WARM"
                else -> "NORMAL"
            }
        }

        fun generateStrongPassword(length: Int = 14): String {
            return buildString(length) {
                repeat(length) {
                    append(PASS_ALPHABET[secureRandom.nextInt(PASS_ALPHABET.length)])
                }
            }
        }

        fun generateApiKey(length: Int = 28): String {
            val alpha = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
            return "ovhub_" + buildString(length) {
                repeat(length) { append(alpha[secureRandom.nextInt(alpha.length)]) }
            }
        }

        fun evaluatePasswordStrength(password: String): PasswordStrength {
            if (password.length < 8) return PasswordStrength.WEAK
            var score = 0
            if (password.length >= 12) score += 2 else score += 1
            if (password.any { it.isLowerCase() }) score += 1
            if (password.any { it.isUpperCase() }) score += 1
            if (password.any { it.isDigit() }) score += 1
            if (password.any { !it.isLetterOrDigit() }) score += 1
            return when {
                score >= 5 -> PasswordStrength.STRONG
                score >= 3 -> PasswordStrength.FAIR
                else -> PasswordStrength.WEAK
            }
        }

        /**
         * RFC 2898 PBKDF2-HMAC-SHA256 implemented cleanly over Mac("HmacSHA256")
         * for identical behavior on Android API 24–36 and bare JVM tests.
         */
        fun pbkdf2HmacSha256(
            password: CharArray,
            salt: ByteArray,
            iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
            keyLengthBytes: Int = 32
        ): ByteArray {
            val passBytes = String(password).toByteArray(StandardCharsets.UTF_8)
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(passBytes, "HmacSHA256"))
            val hLen = 32
            val blocks = (keyLengthBytes + hLen - 1) / hLen
            val output = ByteArray(blocks * hLen)
            val blockInput = ByteArray(salt.size + 4)
            System.arraycopy(salt, 0, blockInput, 0, salt.size)

            for (blockIndex in 1..blocks) {
                blockInput[salt.size] = ((blockIndex ushr 24) and 0xFF).toByte()
                blockInput[salt.size + 1] = ((blockIndex ushr 16) and 0xFF).toByte()
                blockInput[salt.size + 2] = ((blockIndex ushr 8) and 0xFF).toByte()
                blockInput[salt.size + 3] = (blockIndex and 0xFF).toByte()

                var u = mac.doFinal(blockInput)
                val t = u.copyOf()
                for (i in 2..iterations) {
                    u = mac.doFinal(u)
                    for (j in t.indices) {
                        t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
                    }
                }
                System.arraycopy(t, 0, output, (blockIndex - 1) * hLen, hLen)
            }
            return output.copyOf(keyLengthBytes)
        }

        fun hashPassword(
            password: String,
            iterations: Int = DEFAULT_PBKDF2_ITERATIONS
        ): Pair<String, String> {
            val salt = ByteArray(16)
            secureRandom.nextBytes(salt)
            val derived = pbkdf2HmacSha256(password.toCharArray(), salt, iterations.coerceAtLeast(1000))
            return bytesToHex(salt) to bytesToHex(derived)
        }

        fun verifyPassword(
            password: String,
            saltHex: String,
            hashHex: String,
            iterations: Int = DEFAULT_PBKDF2_ITERATIONS
        ): Boolean {
            if (saltHex.isBlank() || hashHex.isBlank()) return false
            val salt = hexToBytes(saltHex) ?: return false
            val expectedHash = hexToBytes(hashHex) ?: return false
            val computed = pbkdf2HmacSha256(password.toCharArray(), salt, iterations.coerceAtLeast(1000))
            return MessageDigest.isEqual(computed, expectedHash)
        }

        fun sha256Hex(raw: String): String {
            val md = MessageDigest.getInstance("SHA-256")
            return bytesToHex(md.digest(raw.toByteArray(StandardCharsets.UTF_8)))
        }

        fun verifyApiKey(candidate: String, expectedSha256Hex: String): Boolean {
            if (candidate.isBlank() || expectedSha256Hex.isBlank()) return false
            val candidateHash = sha256Hex(candidate.trim())
            return constantTimeEquals(candidateHash, expectedSha256Hex.lowercase(Locale.US))
        }

        private fun bytesToHex(bytes: ByteArray): String {
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                val i = b.toInt() and 0xFF
                sb.append(HEX_CHARS[i ushr 4])
                sb.append(HEX_CHARS[i and 0x0F])
            }
            return sb.toString()
        }

        private fun hexToBytes(hex: String): ByteArray? {
            if (hex.length % 2 != 0) return null
            val out = ByteArray(hex.length / 2)
            for (i in out.indices) {
                val hi = Character.digit(hex[i * 2], 16)
                val lo = Character.digit(hex[i * 2 + 1], 16)
                if (hi < 0 || lo < 0) return null
                out[i] = ((hi shl 4) or lo).toByte()
            }
            return out
        }

        private fun generateSessionId(): String {
            val bytes = ByteArray(24)
            secureRandom.nextBytes(bytes)
            return bytesToHex(bytes)
        }

        fun constantTimeEquals(a: String, b: String): Boolean {
            val bytesA = a.toByteArray(StandardCharsets.UTF_8)
            val bytesB = b.toByteArray(StandardCharsets.UTF_8)
            return MessageDigest.isEqual(bytesA, bytesB)
        }

        fun jsonStr(value: String): String {
            val sb = StringBuilder(value.length + 4)
            sb.append('"')
            for (ch in value) {
                when (ch) {
                    '\\' -> sb.append("\\\\")
                    '"' -> sb.append("\\\"")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> if (ch.code < 0x20) {
                        sb.append("\\u%04x".format(ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
            sb.append('"')
            return sb.toString()
        }

        fun extractJsonString(json: String, field: String): String? {
            val regex = Regex("\"${Regex.escape(field)}\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
            val raw = regex.find(json)?.groupValues?.getOrNull(1) ?: return null
            return raw
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\t", "\t")
        }

        fun extractJsonDouble(json: String, field: String): Double? {
            val regex = Regex("\"${Regex.escape(field)}\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)")
            return regex.find(json)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        }

        fun isTailscaleIpv4(ipAddress: String): Boolean {
            val parts = ipAddress.trim().split(".")
            if (parts.size != 4) return false
            val b0 = parts[0].toIntOrNull() ?: return false
            val b1 = parts[1].toIntOrNull() ?: return false
            val b2 = parts[2].toIntOrNull() ?: return false
            val b3 = parts[3].toIntOrNull() ?: return false
            if (b2 !in 0..255 || b3 !in 0..255) return false
            return b0 == 100 && b1 in 64..127
        }

        fun isPrivateLanIpv4(ipAddress: String): Boolean {
            val parts = ipAddress.trim().split(".")
            if (parts.size != 4) return false
            val b0 = parts[0].toIntOrNull() ?: return false
            val b1 = parts[1].toIntOrNull() ?: return false
            val b2 = parts[2].toIntOrNull() ?: return false
            val b3 = parts[3].toIntOrNull() ?: return false
            if (b2 !in 0..255 || b3 !in 0..255) return false
            return b0 == 10 ||
                (b0 == 192 && b1 == 168) ||
                (b0 == 172 && b1 in 16..31) ||
                (b0 == 169 && b1 == 254)
        }

        fun isLoopbackAddress(ip: String): Boolean {
            val clean = ip.trim().substringBefore("%")
            return clean == "127.0.0.1" ||
                clean == "::1" ||
                clean == "0:0:0:0:0:0:0:1" ||
                clean.startsWith("127.")
        }

        fun isClientAllowedByScope(
            remoteIp: String,
            localIp: String,
            scope: HubAccessScope,
            endpoints: List<NetworkEndpoint>
        ): Boolean {
            if (scope == HubAccessScope.ALL_INTERFACES) return true
            if (isLoopbackAddress(remoteIp)) return true

            val localEpKind = endpoints.firstOrNull { it.ipAddress == localIp }?.kind
            val isRemoteVpn = isTailscaleIpv4(remoteIp) ||
                localEpKind == EndpointKind.TAILSCALE ||
                localEpKind == EndpointKind.WIREGUARD ||
                localEpKind == EndpointKind.ZEROTIER ||
                localEpKind == EndpointKind.VPN_TUNNEL

            return when (scope) {
                HubAccessScope.ALL_INTERFACES -> true
                HubAccessScope.VPN_ONLY -> isRemoteVpn
                HubAccessScope.LAN_AND_VPN -> isRemoteVpn ||
                    isPrivateLanIpv4(remoteIp) ||
                    localEpKind == EndpointKind.WIFI_LAN ||
                    localEpKind == EndpointKind.HOTSPOT_USB
            }
        }

        fun classifyNetworkInterface(interfaceName: String, ipAddress: String): EndpointKind {
            val iface = interfaceName.lowercase(Locale.US)
            return when {
                isTailscaleIpv4(ipAddress) || iface.startsWith("tailscale") -> EndpointKind.TAILSCALE
                iface.startsWith("wg") -> EndpointKind.WIREGUARD
                iface.startsWith("zt") -> EndpointKind.ZEROTIER
                iface.startsWith("tun") || iface.startsWith("tap") || iface.startsWith("utun") ||
                    iface.startsWith("ppp") || iface.startsWith("ipsec") -> EndpointKind.VPN_TUNNEL
                iface.startsWith("ap") || iface.startsWith("swlan") || iface.startsWith("rndis") ||
                    iface.startsWith("usb") -> EndpointKind.HOTSPOT_USB
                iface.startsWith("rmnet") || iface.startsWith("ccmni") || iface.startsWith("wwan") ||
                    iface.startsWith("pdp") -> EndpointKind.OTHER
                iface.startsWith("wlan") || iface.startsWith("eth") || iface.startsWith("en") ||
                    isPrivateLanIpv4(ipAddress) -> EndpointKind.WIFI_LAN
                else -> EndpointKind.OTHER
            }
        }

        fun buildAllEndpoints(port: Int, externalUrl: String): List<NetworkEndpoint> {
            val list = mutableListOf<NetworkEndpoint>()
            val cleanExt = externalUrl.trim().trimEnd('/')
            if (cleanExt.startsWith("http://") || cleanExt.startsWith("https://")) {
                list.add(
                    NetworkEndpoint(
                        interfaceName = "tunnel",
                        ipAddress = cleanExt.substringAfter("://").substringBefore("/").substringBefore(":"),
                        kind = EndpointKind.EXTERNAL_TUNNEL,
                        url = cleanExt
                    )
                )
            }
            list.addAll(discoverNetworkEndpoints(port))
            return list
        }

        fun discoverNetworkEndpoints(port: Int): List<NetworkEndpoint> {
            val discovered = mutableListOf<NetworkEndpoint>()
            try {
                val ifaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
                for (iface in ifaces) {
                    if (!iface.isUp || iface.isLoopback) continue
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val ip = addr.hostAddress ?: continue
                            val kind = classifyNetworkInterface(iface.name.orEmpty(), ip)
                            discovered.add(
                                NetworkEndpoint(
                                    interfaceName = iface.name.orEmpty(),
                                    ipAddress = ip,
                                    kind = kind,
                                    url = "http://$ip:$port"
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {}
            return discovered
                .distinctBy { it.ipAddress }
                .sortedWith(compareBy<NetworkEndpoint> { it.kind.ordinal }.thenBy { it.ipAddress })
        }

        fun parseQueryParams(rawQuery: String): Map<String, String> {
            if (rawQuery.isBlank()) return emptyMap()
            val result = LinkedHashMap<String, String>()
            for (pair in rawQuery.split("&")) {
                if (pair.isBlank()) continue
                val eq = pair.indexOf('=')
                val key = if (eq >= 0) pair.substring(0, eq) else pair
                val value = if (eq >= 0) pair.substring(eq + 1) else ""
                try {
                    result[URLDecoder.decode(key, "UTF-8")] = URLDecoder.decode(value, "UTF-8")
                } catch (_: Exception) {
                    result[key] = value
                }
            }
            return result
        }

        fun parseHttpRange(rangeHeader: String, totalLength: Long): HttpByteRange? {
            if (totalLength <= 0L) return null
            val raw = rangeHeader.trim()
            if (!raw.startsWith("bytes=", ignoreCase = true)) return null
            val spec = raw.substring(6).substringBefore(",").trim()
            val dash = spec.indexOf('-')
            if (dash < 0) return null
            val startStr = spec.substring(0, dash).trim()
            val endStr = spec.substring(dash + 1).trim()

            return if (startStr.isEmpty()) {
                val suffixLen = endStr.toLongOrNull() ?: return null
                if (suffixLen <= 0L) return null
                val start = (totalLength - suffixLen).coerceAtLeast(0L)
                HttpByteRange(start = start, end = totalLength - 1L, totalLength = totalLength)
            } else {
                val start = startStr.toLongOrNull() ?: return null
                if (start < 0L || start >= totalLength) return null
                val requestedEnd = if (endStr.isEmpty()) {
                    totalLength - 1L
                } else {
                    endStr.toLongOrNull() ?: return null
                }
                val end = requestedEnd.coerceAtMost(totalLength - 1L)
                if (end < start) return null
                HttpByteRange(start = start, end = end, totalLength = totalLength)
            }
        }

        fun isMediaStreamPath(path: String): Boolean {
            return (path.startsWith("/api/clips/") && path.endsWith("/stream")) ||
                (path.startsWith("/api/cameras/") && (path.endsWith("/frame.jpg") || path.endsWith("/mjpeg")))
        }

        private fun decodeBase64Bytes(input: String): ByteArray? {
            val clean = input.trim().filterNot { it.isWhitespace() }
            if (clean.isEmpty()) return ByteArray(0)
            val out = ByteArrayOutputStream((clean.length * 3) / 4 + 3)
            var buffer = 0
            var bitsCollected = 0
            for (ch in clean) {
                if (ch == '=') break
                val val6 = when (ch) {
                    in 'A'..'Z' -> ch.code - 'A'.code
                    in 'a'..'z' -> ch.code - 'a'.code + 26
                    in '0'..'9' -> ch.code - '0'.code + 52
                    '+', '-' -> 62
                    '/', '_' -> 63
                    else -> return null
                }
                buffer = (buffer shl 6) or val6
                bitsCollected += 6
                if (bitsCollected >= 8) {
                    bitsCollected -= 8
                    out.write((buffer shr bitsCollected) and 0xFF)
                }
            }
            return out.toByteArray()
        }

        fun buildWebConsoleHtml(
            isAuthenticated: Boolean,
            usernameHint: String = "admin",
            mediaToken: String = ""
        ): String {
            return RemoteHubDashboardHtml.build(
                isAuthenticated = isAuthenticated,
                usernameHint = usernameHint,
                mediaToken = mediaToken
            )
        }
    }
}

/**
 * SharedPreferences persistence for Remote Hub settings.
 * Stores ONLY PBKDF2-HMAC-SHA256 salt+hash and SHA-256 hashed API key — never plaintext passwords.
 */
object RemoteHubPreferences {
    private const val PREFS_NAME = "omniview_hub_prefs"
    private const val KEY_ENABLED = "hub_enabled"
    private const val KEY_PORT = "hub_port"
    private const val KEY_USERNAME = "hub_username"
    private const val KEY_SALT = "hub_password_salt_hex"
    private const val KEY_HASH = "hub_password_hash_hex"
    private const val KEY_ITERS = "hub_password_iters"
    private const val KEY_API_KEY_ENABLED = "hub_api_key_enabled"
    private const val KEY_API_KEY_HASH = "hub_api_key_sha256"
    private const val KEY_ALLOW_CONTROL = "hub_allow_remote_control"
    private const val KEY_SCOPE = "hub_access_scope"
    private const val KEY_PROFILE = "hub_connection_profile"
    private const val KEY_EXTERNAL_URL = "hub_external_url"
    private const val KEY_LEGACY_TOKEN = "hub_access_token"

    data class HubConfig(
        val enabled: Boolean,
        val port: Int,
        val username: String,
        val passwordSaltHex: String,
        val passwordHashHex: String,
        val passwordIterations: Int,
        val apiKeyEnabled: Boolean,
        val apiKeySha256Hex: String,
        val allowRemoteControl: Boolean,
        val accessScope: HubAccessScope,
        val connectionProfile: HubConnectionProfile,
        val externalUrl: String,
        val firstBootGeneratedPassword: String? = null
    )

    fun load(context: Context): HubConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val username = prefs.getString(KEY_USERNAME, null)?.trim()?.ifBlank { "admin" } ?: "admin"
        var saltHex = prefs.getString(KEY_SALT, null).orEmpty()
        var hashHex = prefs.getString(KEY_HASH, null).orEmpty()
        var iters = prefs.getInt(KEY_ITERS, RemoteHubServer.DEFAULT_PBKDF2_ITERATIONS)
            .coerceAtLeast(10_000)
        var generatedOnFirstBoot: String? = null

        if (saltHex.isBlank() || hashHex.isBlank()) {
            // Migrate legacy token if present, otherwise generate a fresh strong setup password once
            val legacy = prefs.getString(KEY_LEGACY_TOKEN, null).orEmpty().trim()
            val initialPass = legacy.ifBlank { RemoteHubServer.generateStrongPassword(12) }
            val (s, h) = RemoteHubServer.hashPassword(initialPass, RemoteHubServer.DEFAULT_PBKDF2_ITERATIONS)
            saltHex = s
            hashHex = h
            iters = RemoteHubServer.DEFAULT_PBKDF2_ITERATIONS
            generatedOnFirstBoot = initialPass
            prefs.edit()
                .putString(KEY_USERNAME, username)
                .putString(KEY_SALT, saltHex)
                .putString(KEY_HASH, hashHex)
                .putInt(KEY_ITERS, iters)
                .remove(KEY_LEGACY_TOKEN)
                .apply()
        }

        val scope = runCatching {
            HubAccessScope.valueOf(prefs.getString(KEY_SCOPE, HubAccessScope.ALL_INTERFACES.name).orEmpty())
        }.getOrDefault(HubAccessScope.ALL_INTERFACES)

        val profile = runCatching {
            HubConnectionProfile.valueOf(
                prefs.getString(KEY_PROFILE, HubConnectionProfile.AUTO_BEST.name).orEmpty()
            )
        }.getOrDefault(HubConnectionProfile.AUTO_BEST)

        return HubConfig(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            port = RemoteHubServer.normalizePort(prefs.getInt(KEY_PORT, RemoteHubServer.DEFAULT_PORT)),
            username = username,
            passwordSaltHex = saltHex,
            passwordHashHex = hashHex,
            passwordIterations = iters,
            apiKeyEnabled = prefs.getBoolean(KEY_API_KEY_ENABLED, false),
            apiKeySha256Hex = prefs.getString(KEY_API_KEY_HASH, "").orEmpty(),
            allowRemoteControl = prefs.getBoolean(KEY_ALLOW_CONTROL, true),
            accessScope = scope,
            connectionProfile = profile,
            externalUrl = prefs.getString(KEY_EXTERNAL_URL, "").orEmpty(),
            firstBootGeneratedPassword = generatedOnFirstBoot
        )
    }

    fun save(context: Context, config: HubConfig) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, config.enabled)
            .putInt(KEY_PORT, RemoteHubServer.normalizePort(config.port))
            .putString(KEY_USERNAME, config.username.trim().ifBlank { "admin" })
            .putString(KEY_SALT, config.passwordSaltHex)
            .putString(KEY_HASH, config.passwordHashHex)
            .putInt(KEY_ITERS, config.passwordIterations.coerceAtLeast(10_000))
            .putBoolean(KEY_API_KEY_ENABLED, config.apiKeyEnabled)
            .putString(KEY_API_KEY_HASH, config.apiKeySha256Hex)
            .putBoolean(KEY_ALLOW_CONTROL, config.allowRemoteControl)
            .putString(KEY_SCOPE, config.accessScope.name)
            .putString(KEY_PROFILE, config.connectionProfile.name)
            .putString(KEY_EXTERNAL_URL, config.externalUrl.trim())
            .remove(KEY_LEGACY_TOKEN)
            .apply()
    }
}

/**
 * Bridges live Android surveillance engines (ExoPlayer frame capture, headless ImageReader / MP4 retriever fallback,
 * ONVIF PTZ, Recording, Battery/Storage telemetry) to [RemoteHubServer].
 */
class AndroidRemoteHubBackend(
    private val context: Context,
    private val streamManager: RtspStreamManager,
    private val onvifPtzClient: OnvifPtzClient,
    private val recordingSchedulerEngine: RecordingSchedulerEngine,
    private val motionDetectionEngine: MotionDetectionEngine,
    private val camerasProvider: () -> List<CameraEntity>,
    private val clipsProvider: () -> List<RecordedClipEntity>,
    private val alertsProvider: () -> List<MotionAlertEntity>,
    private val ptzActionDispatcher: (CameraEntity, String, Float, Float, Float, String) -> Pair<Boolean, String>,
    private val nodeHealthProvider: (String) -> com.example.node.RemoteNodeHealth? = { null },
    private val nodeCommandDispatcher: (CameraEntity, String, String) -> Pair<Boolean, String> = { _, _, _ -> false to "Not supported" }
) : RemoteHubBackend {

    private data class CachedJpegFrame(
        val bytes: ByteArray,
        val capturedAtMs: Long
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val frameCache = ConcurrentHashMap<String, CachedJpegFrame>()
    private val captureLocks = ConcurrentHashMap<String, Any>()
    private val lastMp4FallbackAttemptMs = ConcurrentHashMap<String, Long>()
    @Volatile
    private var cachedHealth: Pair<Long, HubSystemHealth>? = null

    override fun getSystemHealth(): HubSystemHealth {
        val now = System.currentTimeMillis()
        val cached = cachedHealth
        if (cached != null && (now - cached.first) < HEALTH_CACHE_TTL_MS) {
            return cached.second
        }

        var batteryPct = 100
        var batteryTempC = 0f
        var plugged = false
        try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (intent != null) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                if (level >= 0 && scale > 0) {
                    batteryPct = (level * 100) / scale
                }
                val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
                if (tempTenths > 0) {
                    batteryTempC = tempTenths / 10f
                }
                val pluggedExtra = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                plugged = pluggedExtra != 0
            }
        } catch (_: Exception) {}

        var freeMb = 0L
        var totalMb = 0L
        try {
            val stat = StatFs(context.filesDir.absolutePath)
            freeMb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024L * 1024L)
            totalMb = (stat.blockCountLong * stat.blockSizeLong) / (1024L * 1024L)
        } catch (_: Exception) {}

        var ramUsedPct = 0
        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                val mi = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                if (mi.totalMem > 0L) {
                    ramUsedPct = (((mi.totalMem - mi.availMem) * 100L) / mi.totalMem).toInt().coerceIn(0, 100)
                }
            }
        } catch (_: Exception) {}

        val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "OmniView Android Hub"
        val result = HubSystemHealth(
            deviceName = model,
            batteryPercent = batteryPct.coerceIn(0, 100),
            isPluggedIn = plugged,
            freeStorageMb = freeMb,
            batteryTempC = batteryTempC,
            totalStorageMb = totalMb,
            ramUsedPercent = ramUsedPct,
            thermalStatus = RemoteHubServer.computeThermalStatus(batteryTempC)
        )
        cachedHealth = now to result
        return result
    }

    override fun getCameras(): List<HubCameraSnapshot> {
        val recordingIds = recordingSchedulerEngine.currentlyRecordingCameras.value
        return camerasProvider().map { cam ->
            val t: StreamTelemetry = streamManager.getTelemetryFlow(cam.id).value
            val nh = nodeHealthProvider(cam.id)
            HubCameraSnapshot(
                id = cam.id,
                name = cam.name,
                location = cam.location,
                onvifPort = cam.onvifPort,
                rotationDegrees = cam.rotationDegrees,
                isMotionDetectionEnabled = cam.isMotionDetectionEnabled,
                isLive = t.isLive,
                isReconnecting = t.isReconnecting,
                fps = t.fps,
                bitrateKbps = t.bitrateKbps,
                resolution = t.resolution,
                codec = t.codec,
                isRecording = recordingIds.contains(cam.id) || t.isRecording,
                isAndroidNode = nh != null,
                nodeBatteryPercent = nh?.batteryPercent ?: -1,
                nodeTempC = nh?.batteryTempC ?: 0f,
                nodeIsCharging = nh?.isCharging ?: false,
                nodeTorchEnabled = nh?.torchEnabled ?: false,
                nodeSirenActive = nh?.sirenActive ?: false,
                nodeLensFacing = nh?.lensFacing?.name ?: "BACK"
            )
        }
    }

    override fun getClips(cameraId: String?): List<HubClipSnapshot> {
        return clipsProvider()
            .filter { cameraId.isNullOrBlank() || it.cameraId == cameraId }
            .map { clip ->
                HubClipSnapshot(
                    id = clip.id,
                    cameraId = clip.cameraId,
                    cameraName = clip.cameraName,
                    timestamp = clip.timestamp,
                    durationSeconds = clip.durationSeconds,
                    fileSizeMb = clip.fileSizeMb,
                    triggerType = clip.triggerType.name,
                    filePath = clip.filePath
                )
            }
    }

    override fun getClipFile(clipId: String): File? {
        val clip = clipsProvider().firstOrNull { it.id == clipId } ?: return null
        val file = File(clip.filePath)
        return file.takeIf { StorageTimelineEngine.isPlayableClipFile(it) }
    }

    override fun getAlerts(limit: Int): List<HubAlertSnapshot> {
        return alertsProvider().take(limit).map { a ->
            HubAlertSnapshot(
                id = a.id,
                cameraId = a.cameraId,
                cameraName = a.cameraName,
                timestamp = a.timestamp,
                severity = a.severity.name,
                motionLevel = a.motionLevel,
                description = a.description,
                isRead = a.isRead
            )
        }
    }

    override fun captureCameraJpeg(cameraId: String): ByteArray? = captureCameraJpeg(cameraId, maxSide = 960)

    override fun captureCameraJpeg(cameraId: String, maxSide: Int): ByteArray? {
        val bucketWidth = when {
            maxSide <= 480 -> 480
            maxSide <= 720 -> 720
            else -> 960
        }
        val cacheKey = "$cameraId:$bucketWidth"
        val now = System.currentTimeMillis()
        val cached = frameCache[cacheKey]
        if (cached != null && (now - cached.capturedAtMs) < FRAME_CACHE_TTL_MS) {
            return cached.bytes
        }

        val lock = captureLocks.getOrPut(cacheKey) { Any() }
        synchronized(lock) {
            val recheckNow = System.currentTimeMillis()
            val recheckCached = frameCache[cacheKey]
            if (recheckCached != null && (recheckNow - recheckCached.capturedAtMs) < FRAME_CACHE_TTL_MS) {
                return recheckCached.bytes
            }

            val cam = camerasProvider().firstOrNull { it.id == cameraId } ?: return null
            val liveBmp = streamManager.captureFrameForBackgroundWorker(
                camera = cam,
                maxSide = bucketWidth,
                alignTo = 2,
                waitHeadlessFirstFrameMs = 250L
            )

            liveBmp?.let { bmp ->
                val quality = if (bucketWidth <= 480) 70 else 78
                val baos = ByteArrayOutputStream(32 * 1024)
                bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                bmp.recycle()
                val bytes = baos.toByteArray()
                if (bytes.isNotEmpty()) {
                    frameCache[cacheKey] = CachedJpegFrame(bytes, System.currentTimeMillis())
                    return bytes
                }
            }

            // Throttled secondary fallback: never hammer MediaMetadataRetriever on every 160ms MJPEG tick
            val lastFallback = lastMp4FallbackAttemptMs[cameraId] ?: 0L
            if (recheckNow - lastFallback >= MP4_FALLBACK_COOLDOWN_MS) {
                lastMp4FallbackAttemptMs[cameraId] = recheckNow
                extractLatestClipFrameJpeg(cameraId)?.let { clipJpeg ->
                    frameCache[cacheKey] = CachedJpegFrame(clipJpeg, System.currentTimeMillis())
                    return clipJpeg
                }
            }

            return frameCache[cacheKey]?.bytes
        }
    }

    private fun extractLatestClipFrameJpeg(cameraId: String): ByteArray? {
        val candidates = clipsProvider()
            .filter { it.cameraId == cameraId }
            .sortedByDescending { it.timestamp }
            .take(2)
        for (clip in candidates) {
            val file = File(clip.filePath)
            if (!StorageTimelineEngine.isPlayableClipFile(file)) continue
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (frame != null) {
                    val baos = ByteArrayOutputStream(32 * 1024)
                    frame.compress(Bitmap.CompressFormat.JPEG, 72, baos)
                    frame.recycle()
                    val bytes = baos.toByteArray()
                    if (bytes.isNotEmpty()) return bytes
                }
            } catch (_: Exception) {
            } finally {
                runCatching { retriever.release() }
            }
        }
        return null
    }

    companion object {
        private const val HEALTH_CACHE_TTL_MS = 2_500L
        private const val FRAME_CACHE_TTL_MS = 150L
        private const val MP4_FALLBACK_COOLDOWN_MS = 12_000L
    }

    override fun performPtz(
        cameraId: String,
        action: String,
        pan: Float,
        tilt: Float,
        zoom: Float,
        presetToken: String
    ): Pair<Boolean, String> {
        val cam = camerasProvider().firstOrNull { it.id == cameraId }
            ?: return false to "Camera not found"
        return ptzActionDispatcher(cam, action, pan, tilt, zoom, presetToken)
    }

    override fun startRecording(cameraId: String): Boolean {
        val cam = camerasProvider().firstOrNull { it.id == cameraId } ?: return false
        recordingSchedulerEngine.startManualRecording(cam)
        return true
    }

    override fun stopRecording(cameraId: String): Boolean {
        if (camerasProvider().none { it.id == cameraId }) return false
        recordingSchedulerEngine.stopRecording(cameraId)
        return true
    }

    override fun triggerSnapshot(cameraId: String): Boolean {
        val cam = camerasProvider().firstOrNull { it.id == cameraId } ?: return false
        val bmp = streamManager.captureFrameForBackgroundWorker(
            camera = cam,
            maxSide = 1280,
            alignTo = 2,
            waitHeadlessFirstFrameMs = 800L
        ) ?: return false
        return try {
            motionDetectionEngine.saveManualSnapshot(cam, bmp, exportToGallery = true) != null
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    override fun performNodeCommand(cameraId: String, command: String, value: String): Pair<Boolean, String> {
        val cam = camerasProvider().firstOrNull { it.id == cameraId }
            ?: return false to "Camera not found"
        return nodeCommandDispatcher(cam, command, value)
    }
}
