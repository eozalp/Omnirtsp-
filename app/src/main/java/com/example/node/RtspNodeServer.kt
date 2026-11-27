package com.example.node

import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * RFC 6184 compliant H.264 Annex-B -> RTP packetizer.
 * Supports Single NAL Unit packets and Fragmentation Unit A (FU-A) packets,
 * caches SPS/PPS for RFC 4566 SDP generation, and computes 90 kHz RTP timestamps.
 */
class H264RtpPacketizer(
    private val ssrc: Int = SecureRandom().nextInt(),
    private val payloadType: Int = 96,
    private val maxRtpPayloadSize: Int = 1380
) {
    private val sequenceNumber = AtomicInteger(1)

    @Volatile
    var latestSps: ByteArray? = null
        private set

    @Volatile
    var latestPps: ByteArray? = null
        private set

    fun updateParameterSets(sps: ByteArray?, pps: ByteArray?) {
        if (sps != null && sps.isNotEmpty()) latestSps = sps.copyOf()
        if (pps != null && pps.isNotEmpty()) latestPps = pps.copyOf()
    }

    /**
     * Splits an Annex-B encoded byte array (0x000001 or 0x00000001 start codes) into raw NAL units.
     */
    fun extractNalUnits(annexB: ByteArray): List<ByteArray> {
        val result = mutableListOf<ByteArray>()
        val len = annexB.size
        var i = 0

        fun startCodeLenAt(pos: Int): Int {
            if (pos + 3 < len && annexB[pos] == 0.toByte() && annexB[pos + 1] == 0.toByte() &&
                annexB[pos + 2] == 0.toByte() && annexB[pos + 3] == 1.toByte()
            ) return 4
            if (pos + 2 < len && annexB[pos] == 0.toByte() && annexB[pos + 1] == 0.toByte() &&
                annexB[pos + 2] == 1.toByte()
            ) return 3
            return 0
        }

        // Find first start code
        var nalStart = -1
        while (i < len) {
            val scLen = startCodeLenAt(i)
            if (scLen > 0) {
                if (nalStart >= 0 && i > nalStart) {
                    result.add(annexB.copyOfRange(nalStart, i))
                }
                i += scLen
                nalStart = i
            } else {
                i++
            }
        }
        if (nalStart >= 0 && nalStart < len) {
            result.add(annexB.copyOfRange(nalStart, len))
        } else if (nalStart < 0 && len > 0) {
            // Raw single NAL without start code
            result.add(annexB.copyOf())
        }
        return result
    }

    /**
     * Converts an encoded H.264 Annex-B access unit into one or more ready-to-send RTP packets.
     */
    fun packetizeAnnexB(annexB: ByteArray, ptsUs: Long): List<ByteArray> {
        val rawNals = extractNalUnits(annexB).filter { it.isNotEmpty() }
        if (rawNals.isEmpty()) return emptyList()

        // Capture SPS/PPS whenever present
        var hasIdr = false
        var hasSpsInUnit = false
        var hasPpsInUnit = false
        for (nal in rawNals) {
            when (nal[0].toInt() and 0x1F) {
                7 -> {
                    latestSps = nal.copyOf()
                    hasSpsInUnit = true
                }
                8 -> {
                    latestPps = nal.copyOf()
                    hasPpsInUnit = true
                }
                5 -> hasIdr = true
            }
        }

        val orderedNals = mutableListOf<ByteArray>()
        if (hasIdr) {
            val sps = latestSps
            val pps = latestPps
            if (!hasSpsInUnit && sps != null) orderedNals.add(sps)
            if (!hasPpsInUnit && pps != null) orderedNals.add(pps)
        }
        orderedNals.addAll(rawNals)

        val rtpTimestamp = ((ptsUs * 90L) / 1000L) and 0xFFFFFFFFL
        val packets = mutableListOf<ByteArray>()

        orderedNals.forEachIndexed { index, nal ->
            val isLastNalInAccessUnit = index == orderedNals.lastIndex
            if (nal.size <= maxRtpPayloadSize) {
                packets.add(buildRtpPacket(nal, rtpTimestamp, marker = isLastNalInAccessUnit))
            } else {
                // RFC 6184 FU-A fragmentation
                val nalHeader = nal[0].toInt() and 0xFF
                val nri = nalHeader and 0xE0
                val nalType = nalHeader and 0x1F
                val fuIndicator = (nri or 28).toByte() // FU-A type = 28

                var offset = 1 // skip original NAL header byte
                val maxFragData = (maxRtpPayloadSize - 2).coerceAtLeast(64)
                while (offset < nal.size) {
                    val remaining = nal.size - offset
                    val chunkLen = minOf(maxFragData, remaining)
                    val isStart = offset == 1
                    val isEnd = (offset + chunkLen) >= nal.size

                    var fuHeader = nalType
                    if (isStart) fuHeader = fuHeader or 0x80
                    if (isEnd) fuHeader = fuHeader or 0x40

                    val payload = ByteArray(2 + chunkLen)
                    payload[0] = fuIndicator
                    payload[1] = fuHeader.toByte()
                    System.arraycopy(nal, offset, payload, 2, chunkLen)

                    packets.add(
                        buildRtpPacket(
                            payload = payload,
                            rtpTimestamp = rtpTimestamp,
                            marker = isLastNalInAccessUnit && isEnd
                        )
                    )
                    offset += chunkLen
                }
            }
        }
        return packets
    }

    fun buildSdp(
        sessionName: String,
        serverIp: String,
        width: Int,
        height: Int,
        fps: Int
    ): String {
        val sps = latestSps
        val pps = latestPps
        val profileLevelId = if (sps != null && sps.size >= 4) {
            String.format(
                Locale.US,
                "%02X%02X%02X",
                sps[1].toInt() and 0xFF,
                sps[2].toInt() and 0xFF,
                sps[3].toInt() and 0xFF
            )
        } else {
            "42E01F"
        }

        val fmtp = buildString {
            append("a=fmtp:$payloadType packetization-mode=1;profile-level-id=$profileLevelId")
            if (sps != null && pps != null) {
                val spsB64 = NodeBase64.encode(sps)
                val ppsB64 = NodeBase64.encode(pps)
                append(";sprop-parameter-sets=$spsB64,$ppsB64")
            }
        }

        return buildString {
            append("v=0\r\n")
            append("o=- 1 1 IN IP4 $serverIp\r\n")
            append("s=$sessionName\r\n")
            append("c=IN IP4 0.0.0.0\r\n")
            append("t=0 0\r\n")
            append("a=control:*\r\n")
            append("m=video 0 RTP/AVP $payloadType\r\n")
            append("a=rtpmap:$payloadType H264/90000\r\n")
            append(fmtp).append("\r\n")
            append("a=framerate:$fps\r\n")
            append("a=framesize:$payloadType $width-$height\r\n")
            append("a=control:trackID=0\r\n")
        }
    }

    private fun buildRtpPacket(
        payload: ByteArray,
        rtpTimestamp: Long,
        marker: Boolean
    ): ByteArray {
        val seq = sequenceNumber.getAndIncrement() and 0xFFFF
        val out = ByteArray(12 + payload.size)
        out[0] = 0x80.toByte() // Version 2, no padding, no extension, 0 CSRC
        out[1] = ((if (marker) 0x80 else 0x00) or (payloadType and 0x7F)).toByte()
        out[2] = ((seq ushr 8) and 0xFF).toByte()
        out[3] = (seq and 0xFF).toByte()
        out[4] = ((rtpTimestamp ushr 24) and 0xFF).toByte()
        out[5] = ((rtpTimestamp ushr 16) and 0xFF).toByte()
        out[6] = ((rtpTimestamp ushr 8) and 0xFF).toByte()
        out[7] = (rtpTimestamp and 0xFF).toByte()
        out[8] = ((ssrc ushr 24) and 0xFF).toByte()
        out[9] = ((ssrc ushr 16) and 0xFF).toByte()
        out[10] = ((ssrc ushr 8) and 0xFF).toByte()
        out[11] = (ssrc and 0xFF).toByte()
        System.arraycopy(payload, 0, out, 12, payload.size)
        return out
    }
}

/**
 * Lightweight, zero-dependency RFC 2326 RTSP Server publishing H.264 RTP frames
 * over TCP Interleaved (preferred by ExoPlayer/Media3 & OmniView NVR) and UDP Unicast.
 */
class RtspNodeServer(
    private val onClientCountChanged: (Int) -> Unit = {},
    private val onKeyFrameRequested: () -> Unit = {}
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptExecutor: ExecutorService? = null
    private var clientExecutor: ExecutorService? = null

    val packetizer = H264RtpPacketizer()
    private val sessions = CopyOnWriteArrayList<RtspClientSession>()
    private val activePortRef = AtomicInteger(0)

    @Volatile var sessionName: String = "OmniView Camera Node"
    @Volatile var streamWidth: Int = 1280
    @Volatile var streamHeight: Int = 720
    @Volatile var streamFps: Int = 20
    @Volatile var requireAuth: Boolean = false
    @Volatile var authUsername: String = "omniview"
    @Volatile var authPassword: String = ""

    // Cache last keyframe RTP packets so new clients receive a decodable frame immediately on PLAY
    private val keyFrameCacheLock = Any()
    private var cachedKeyFrameRtpPackets: List<ByteArray> = emptyList()

    val isRunning: Boolean get() = running.get()
    val boundPort: Int get() = activePortRef.get()
    val activeClientCount: Int get() = sessions.count { it.isPlaying.get() }

    private class RtspClientSession(
        val sessionId: String,
        val socket: Socket,
        val outputStream: OutputStream
    ) {
        val isPlaying = AtomicBoolean(false)
        val isClosed = AtomicBoolean(false)
        val writeLock = Any()
        @Volatile var useTcpInterleaved: Boolean = true
        @Volatile var interleavedRtpChannel: Int = 0
        @Volatile var udpAddress: InetAddress? = null
        @Volatile var udpClientRtpPort: Int = 0
        @Volatile var udpSocket: DatagramSocket? = null
        @Volatile var needsKeyFrame: Boolean = true

        fun sendRtpPacket(rtpPacket: ByteArray): Boolean {
            if (isClosed.get()) return false
            return try {
                if (useTcpInterleaved) {
                    val len = rtpPacket.size
                    val header = byteArrayOf(
                        '$'.code.toByte(),
                        interleavedRtpChannel.toByte(),
                        ((len ushr 8) and 0xFF).toByte(),
                        (len and 0xFF).toByte()
                    )
                    synchronized(writeLock) {
                        outputStream.write(header)
                        outputStream.write(rtpPacket)
                    }
                } else {
                    val addr = udpAddress ?: return false
                    val port = udpClientRtpPort
                    if (port <= 0) return false
                    val ds = udpSocket ?: DatagramSocket().also { udpSocket = it }
                    ds.send(DatagramPacket(rtpPacket, rtpPacket.size, addr, port))
                }
                true
            } catch (_: Exception) {
                close()
                false
            }
        }

        fun flushTcp() {
            if (useTcpInterleaved && !isClosed.get()) {
                runCatching {
                    synchronized(writeLock) {
                        outputStream.flush()
                    }
                }
            }
        }

        fun close() {
            if (isClosed.compareAndSet(false, true)) {
                isPlaying.set(false)
                runCatching { udpSocket?.close() }
                runCatching { socket.close() }
            }
        }
    }

    fun start(port: Int = CameraNodeConfig.DEFAULT_RTSP_PORT): Result<Int> {
        if (running.get()) return Result.success(boundPort)
        return runCatching {
            val ss = ServerSocket(port).apply {
                reuseAddress = true
            }
            serverSocket = ss
            activePortRef.set(ss.localPort)
            running.set(true)

            acceptExecutor = Executors.newSingleThreadExecutor { r ->
                Thread(r, "OmniView-RTSP-Accept").apply { isDaemon = true }
            }
            clientExecutor = Executors.newCachedThreadPool { r ->
                Thread(r, "OmniView-RTSP-Client").apply { isDaemon = true }
            }

            acceptExecutor?.execute { acceptLoop(ss) }
            ss.localPort
        }
    }

    fun stop() {
        running.set(false)
        activePortRef.set(0)
        runCatching { serverSocket?.close() }
        serverSocket = null
        sessions.forEach { it.close() }
        sessions.clear()
        onClientCountChanged(0)
        runCatching { acceptExecutor?.shutdownNow() }
        runCatching { clientExecutor?.shutdownNow() }
        acceptExecutor = null
        clientExecutor = null
    }

    fun pushEncodedAnnexBFrame(annexB: ByteArray, ptsUs: Long, isKeyFrame: Boolean) {
        if (!running.get() || annexB.isEmpty()) return
        val rtpPackets = packetizer.packetizeAnnexB(annexB, ptsUs)
        if (rtpPackets.isEmpty()) return

        if (isKeyFrame) {
            synchronized(keyFrameCacheLock) {
                cachedKeyFrameRtpPackets = rtpPackets
            }
        }

        if (sessions.isEmpty()) return
        var removedAny = false
        for (session in sessions) {
            if (!session.isPlaying.get() || session.isClosed.get()) continue
            if (session.needsKeyFrame) {
                if (!isKeyFrame) continue
                session.needsKeyFrame = false
            }
            var ok = true
            for (pkt in rtpPackets) {
                if (!session.sendRtpPacket(pkt)) {
                    ok = false
                    break
                }
            }
            if (ok) {
                session.flushTcp()
            } else {
                sessions.remove(session)
                removedAny = true
            }
        }
        if (removedAny) {
            onClientCountChanged(activeClientCount)
        }
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (running.get() && !ss.isClosed) {
            try {
                val clientSocket = ss.accept()
                clientSocket.tcpNoDelay = true
                clientSocket.soTimeout = 90_000
                clientExecutor?.execute { handleClient(clientSocket) }
            } catch (_: Exception) {
                if (!running.get()) break
            }
        }
    }

    private fun handleClient(socket: Socket) {
        val sessionId = String.format(Locale.US, "%08X", SecureRandom().nextInt())
        val out = socket.getOutputStream()
        val session = RtspClientSession(sessionId, socket, out)
        sessions.add(session)

        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII))
            while (running.get() && !session.isClosed.get() && !socket.isClosed) {
                val requestLine = reader.readLine() ?: break
                if (requestLine.isBlank()) continue
                // Ignore interleaved RTCP client packets if client sends binary '$' frames
                if (requestLine.startsWith("$")) continue

                val parts = requestLine.trim().split(" ")
                if (parts.size < 3) continue
                val method = parts[0].uppercase(Locale.US)
                val uri = parts[1]

                val headers = ConcurrentHashMap<String, String>()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val k = line.substring(0, colon).trim().lowercase(Locale.US)
                        val v = line.substring(colon + 1).trim()
                        headers[k] = v
                    }
                }

                val cseq = headers["cseq"] ?: "1"

                if (requireAuth && method != "OPTIONS" && !isAuthorized(headers["authorization"])) {
                    sendRtspResponse(
                        session = session,
                        status = "401 Unauthorized",
                        cseq = cseq,
                        extraHeaders = mapOf(
                            "WWW-Authenticate" to "Basic realm=\"OmniView Camera Node\""
                        )
                    )
                    continue
                }

                when (method) {
                    "OPTIONS" -> {
                        sendRtspResponse(
                            session = session,
                            status = "200 OK",
                            cseq = cseq,
                            extraHeaders = mapOf(
                                "Public" to "OPTIONS, DESCRIBE, SETUP, PLAY, GET_PARAMETER, TEARDOWN"
                            )
                        )
                    }

                    "DESCRIBE" -> {
                        val serverIp = socket.localAddress?.hostAddress ?: "127.0.0.1"
                        val sdp = packetizer.buildSdp(
                            sessionName = sessionName,
                            serverIp = serverIp,
                            width = streamWidth,
                            height = streamHeight,
                            fps = streamFps
                        )
                        val contentBase = if (uri.endsWith("/")) uri else "$uri/"
                        sendRtspResponse(
                            session = session,
                            status = "200 OK",
                            cseq = cseq,
                            extraHeaders = mapOf(
                                "Content-Base" to contentBase,
                                "Content-Type" to "application/sdp"
                            ),
                            body = sdp
                        )
                    }

                    "SETUP" -> {
                        val transportReq = headers["transport"].orEmpty()
                        val transportResp = if (transportReq.contains("TCP", ignoreCase = true) ||
                            transportReq.contains("interleaved", ignoreCase = true)
                        ) {
                            session.useTcpInterleaved = true
                            val interleavedMatch = Regex("interleaved=(\\d+)-(\\d+)").find(transportReq)
                            val rtpCh = interleavedMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                            val rtcpCh = interleavedMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: (rtpCh + 1)
                            session.interleavedRtpChannel = rtpCh
                            "RTP/AVP/TCP;unicast;interleaved=$rtpCh-$rtcpCh"
                        } else {
                            session.useTcpInterleaved = false
                            val portsMatch = Regex("client_port=(\\d+)(?:-(\\d+))?").find(transportReq)
                            val clientRtp = portsMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 50000
                            val clientRtcp = portsMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: (clientRtp + 1)
                            session.udpAddress = socket.inetAddress
                            session.udpClientRtpPort = clientRtp
                            val ds = DatagramSocket().also { session.udpSocket = it }
                            val serverPort = ds.localPort
                            "RTP/AVP;unicast;client_port=$clientRtp-$clientRtcp;server_port=$serverPort-${serverPort + 1}"
                        }
                        sendRtspResponse(
                            session = session,
                            status = "200 OK",
                            cseq = cseq,
                            extraHeaders = mapOf(
                                "Transport" to transportResp,
                                "Session" to "${session.sessionId};timeout=60"
                            )
                        )
                    }

                    "PLAY" -> {
                        sendRtspResponse(
                            session = session,
                            status = "200 OK",
                            cseq = cseq,
                            extraHeaders = mapOf(
                                "Session" to session.sessionId,
                                "Range" to "npt=0.000-",
                                "RTP-Info" to "url=$uri/trackID=0;seq=1;rtptime=0"
                            )
                        )
                        session.needsKeyFrame = true
                        session.isPlaying.set(true)
                        onClientCountChanged(activeClientCount)
                        onKeyFrameRequested()

                        // Immediately burst cached keyframe if available so new clients render instantly
                        val cached = synchronized(keyFrameCacheLock) { cachedKeyFrameRtpPackets }
                        if (cached.isNotEmpty()) {
                            var ok = true
                            for (pkt in cached) {
                                if (!session.sendRtpPacket(pkt)) {
                                    ok = false
                                    break
                                }
                            }
                            if (ok) {
                                session.flushTcp()
                                session.needsKeyFrame = false
                            }
                        }
                    }

                    "GET_PARAMETER", "SET_PARAMETER" -> {
                        sendRtspResponse(
                            session = session,
                            status = "200 OK",
                            cseq = cseq,
                            extraHeaders = mapOf("Session" to session.sessionId)
                        )
                    }

                    "TEARDOWN" -> {
                        sendRtspResponse(
                            session = session,
                            status = "200 OK",
                            cseq = cseq,
                            extraHeaders = mapOf("Session" to session.sessionId)
                        )
                        break
                    }

                    else -> {
                        sendRtspResponse(
                            session = session,
                            status = "405 Method Not Allowed",
                            cseq = cseq
                        )
                    }
                }
            }
        } catch (_: Exception) {
            // Client disconnected or timed out
        } finally {
            session.close()
            sessions.remove(session)
            onClientCountChanged(activeClientCount)
        }
    }

    private fun isAuthorized(authHeader: String?): Boolean {
        if (!requireAuth || authPassword.isBlank()) return true
        if (authHeader.isNullOrBlank() || !authHeader.startsWith("Basic ", ignoreCase = true)) {
            return false
        }
        return runCatching {
            val decoded = String(
                NodeBase64.decode(authHeader.substring(6).trim()),
                StandardCharsets.UTF_8
            )
            decoded == "$authUsername:$authPassword"
        }.getOrDefault(false)
    }

    private fun sendRtspResponse(
        session: RtspClientSession,
        status: String,
        cseq: String,
        extraHeaders: Map<String, String> = emptyMap(),
        body: String? = null
    ) {
        val bodyBytes = body?.toByteArray(StandardCharsets.UTF_8)
        val sb = StringBuilder()
        sb.append("RTSP/1.0 ").append(status).append("\r\n")
        sb.append("CSeq: ").append(cseq).append("\r\n")
        sb.append("Server: OmniView-Node-RTSP/1.0\r\n")
        extraHeaders.forEach { (k, v) ->
            sb.append(k).append(": ").append(v).append("\r\n")
        }
        if (bodyBytes != null) {
            sb.append("Content-Length: ").append(bodyBytes.size).append("\r\n")
        }
        sb.append("\r\n")
        val headerBytes = sb.toString().toByteArray(StandardCharsets.US_ASCII)
        synchronized(session.writeLock) {
            session.outputStream.write(headerBytes)
            if (bodyBytes != null) {
                session.outputStream.write(bodyBytes)
            }
            session.outputStream.flush()
        }
    }
}

/**
 * Pure-Kotlin RFC 4648 Base64 codec (works identically on Android API 24+ and plain JVM tests,
 * avoiding java.util.Base64 which requires API 26+).
 */
internal object NodeBase64 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val DECODE_TABLE = IntArray(128) { -1 }.apply {
        for (i in ALPHABET.indices) this[ALPHABET[i].code] = i
    }

    fun encode(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val out = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(ALPHABET[(triple ushr 18) and 0x3F])
            out.append(ALPHABET[(triple ushr 12) and 0x3F])
            out.append(if (hasB1) ALPHABET[(triple ushr 6) and 0x3F] else '=')
            out.append(if (hasB2) ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    fun decode(input: String): ByteArray {
        val clean = input.filter { !it.isWhitespace() }
        if (clean.isEmpty()) return ByteArray(0)
        val out = ByteArrayOutputStream((clean.length * 3) / 4)
        var buffer = 0
        var bits = 0
        for (ch in clean) {
            if (ch == '=') break
            val code = ch.code
            val value = if (code in 0..127) DECODE_TABLE[code] else -1
            if (value < 0) continue
            buffer = (buffer shl 6) or value
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buffer ushr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }
}
