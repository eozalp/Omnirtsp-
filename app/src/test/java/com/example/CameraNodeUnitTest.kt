package com.example

import com.example.engine.CameraDiscoveryEngine
import com.example.node.CameraNodeConfig
import com.example.node.CameraNodeControlHandler
import com.example.node.CameraNodeControlServer
import com.example.node.DeviceNodeRole
import com.example.node.H264RtpPacketizer
import com.example.node.NodeLensFacing
import com.example.node.NodeResolutionPreset
import com.example.node.NodeTelemetrySnapshot
import com.example.node.NodeThermalGuard
import com.example.node.RemoteNodeClient
import com.example.node.RtspNodeServer
import com.example.node.ThermalGuardLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class CameraNodeUnitTest {

    @Test
    fun h264RtpPacketizer_extractsSpsPps_buildsSdp_andFragmentsLargeIdrViaFuA() {
        val packetizer = H264RtpPacketizer(ssrc = 0x12345678, payloadType = 96, maxRtpPayloadSize = 100)
        val sps = byteArrayOf(0x67, 0x42, 0xE0.toByte(), 0x1F, 0xDA.toByte(), 0x05)
        val pps = byteArrayOf(0x68, 0xCE.toByte(), 0x3C, 0x80.toByte())
        val configAnnexB = byteArrayOf(0, 0, 0, 1) + sps + byteArrayOf(0, 0, 0, 1) + pps

        val configPackets = packetizer.packetizeAnnexB(configAnnexB, 1000L)
        assertEquals(2, configPackets.size)
        assertNotNull(packetizer.latestSps)
        assertNotNull(packetizer.latestPps)

        val sdp = packetizer.buildSdp("TestNode", "192.168.1.40", 1280, 720, 20)
        assertTrue(sdp.contains("m=video 0 RTP/AVP 96"))
        assertTrue(sdp.contains("a=rtpmap:96 H264/90000"))
        assertTrue(sdp.contains("sprop-parameter-sets="))
        assertTrue(sdp.contains("profile-level-id=42E01F"))

        // Build a large 250-byte IDR NAL unit (type 5) that must be fragmented via FU-A
        val idrPayload = ByteArray(250) { idx -> if (idx == 0) 0x65.toByte() else (idx and 0x7F).toByte() }
        val idrAnnexB = byteArrayOf(0, 0, 0, 1) + idrPayload
        val idrPackets = packetizer.packetizeAnnexB(idrAnnexB, 50_000L)

        // Should inject SPS + PPS + 3 FU-A fragments (249 bytes / 98 bytes per fragment = 3)
        assertEquals(5, idrPackets.size)
        val firstFuA = idrPackets[2]
        val lastFuA = idrPackets.last()
        assertEquals(28, firstFuA[12].toInt() and 0x1F) // FU-A indicator
        assertTrue((firstFuA[13].toInt() and 0x80) != 0) // Start bit S=1
        assertEquals(0, firstFuA[13].toInt() and 0x40)    // End bit E=0
        assertTrue((lastFuA[13].toInt() and 0x40) != 0)  // End bit E=1
        assertTrue((lastFuA[1].toInt() and 0x80) != 0)   // RTP Marker bit M=1 on final fragment
    }

    @Test
    fun rtspNodeServer_fullTcpInterleavedHandshake_andRtpDelivery() {
        val keyFrameLatch = CountDownLatch(1)
        val server = RtspNodeServer(
            onKeyFrameRequested = { keyFrameLatch.countDown() }
        )
        val port = server.start(0).getOrThrow()
        try {
            // Seed SPS/PPS + IDR frame
            val sps = byteArrayOf(0, 0, 0, 1, 0x67, 0x42, 0xE0.toByte(), 0x1F)
            val pps = byteArrayOf(0, 0, 0, 1, 0x68, 0xCE.toByte(), 0x3C, 0x80.toByte())
            val idr = byteArrayOf(0, 0, 0, 1, 0x65, 0x11, 0x22, 0x33, 0x44)
            server.pushEncodedAnnexBFrame(sps + pps + idr, 10_000L, isKeyFrame = true)

            Socket("127.0.0.1", port).use { sock ->
                sock.soTimeout = 3_000
                val out = sock.getOutputStream()
                val inp = BufferedInputStream(sock.getInputStream())

                // 1. OPTIONS
                out.write("OPTIONS rtsp://127.0.0.1:$port/live RTSP/1.0\r\nCSeq: 1\r\n\r\n".toByteArray())
                out.flush()
                val optResp = readRtspHeaderBlock(inp)
                assertTrue(optResp.contains("RTSP/1.0 200 OK"))
                assertTrue(optResp.contains("OmniView-Node-RTSP/1.0"))

                // 2. DESCRIBE
                out.write("DESCRIBE rtsp://127.0.0.1:$port/live RTSP/1.0\r\nCSeq: 2\r\nAccept: application/sdp\r\n\r\n".toByteArray())
                out.flush()
                val descResp = readRtspHeaderBlock(inp)
                assertTrue(descResp.contains("RTSP/1.0 200 OK"))
                val contentLen = Regex("Content-Length:\\s*(\\d+)", RegexOption.IGNORE_CASE)
                    .find(descResp)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                assertTrue(contentLen > 20)
                val sdpBytes = ByteArray(contentLen)
                var read = 0
                while (read < contentLen) {
                    val n = inp.read(sdpBytes, read, contentLen - read)
                    if (n <= 0) break
                    read += n
                }
                val sdp = String(sdpBytes, StandardCharsets.UTF_8)
                assertTrue(sdp.contains("H264/90000"))

                // 3. SETUP TCP Interleaved
                out.write("SETUP rtsp://127.0.0.1:$port/live/trackID=0 RTSP/1.0\r\nCSeq: 3\r\nTransport: RTP/AVP/TCP;unicast;interleaved=0-1\r\n\r\n".toByteArray())
                out.flush()
                val setupResp = readRtspHeaderBlock(inp)
                assertTrue(setupResp.contains("RTSP/1.0 200 OK"))
                assertTrue(setupResp.contains("interleaved=0-1"))
                val sessionId = Regex("Session:\\s*([A-F0-9]+)", RegexOption.IGNORE_CASE)
                    .find(setupResp)?.groupValues?.getOrNull(1).orEmpty()
                assertTrue(sessionId.isNotBlank())

                // 4. PLAY -> should receive 200 OK followed by '$' TCP interleaved RTP packet
                out.write("PLAY rtsp://127.0.0.1:$port/live RTSP/1.0\r\nCSeq: 4\r\nSession: $sessionId\r\n\r\n".toByteArray())
                out.flush()
                val playResp = readRtspHeaderBlock(inp)
                assertTrue(playResp.contains("RTSP/1.0 200 OK"))

                val dollar = inp.read()
                val channel = inp.read()
                val hi = inp.read()
                val lo = inp.read()
                val rtpLen = ((hi and 0xFF) shl 8) or (lo and 0xFF)
                assertEquals('$'.code, dollar)
                assertEquals(0, channel)
                assertTrue(rtpLen >= 12)
                assertTrue(keyFrameLatch.await(1, TimeUnit.SECONDS))
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun rtspNodeServer_enforcesBasicAuthWhenEnabled() {
        val server = RtspNodeServer().apply {
            requireAuth = true
            authUsername = "omniview"
            authPassword = "654321"
        }
        val port = server.start(0).getOrThrow()
        try {
            Socket("127.0.0.1", port).use { sock ->
                sock.soTimeout = 3_000
                val out = sock.getOutputStream()
                val inp = BufferedInputStream(sock.getInputStream())

                // Unauthenticated DESCRIBE must fail with 401
                out.write("DESCRIBE rtsp://127.0.0.1:$port/live RTSP/1.0\r\nCSeq: 1\r\n\r\n".toByteArray())
                out.flush()
                val denied = readRtspHeaderBlock(inp)
                assertTrue(denied.contains("401 Unauthorized"))

                // Authenticated DESCRIBE must succeed with 200 OK
                val cred = Base64.getEncoder().encodeToString("omniview:654321".toByteArray())
                out.write("DESCRIBE rtsp://127.0.0.1:$port/live RTSP/1.0\r\nCSeq: 2\r\nAuthorization: Basic $cred\r\n\r\n".toByteArray())
                out.flush()
                val ok = readRtspHeaderBlock(inp)
                assertTrue(ok.contains("200 OK"))
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun cameraNodeControlServer_servesTelemetry_andEnforcesPinForRemoteActions() {
        var state = NodeTelemetrySnapshot(
            nodeId = "node-01",
            nodeName = "Garage Phone",
            role = DeviceNodeRole.CAMERA_NODE,
            ipAddress = "127.0.0.1",
            isStreaming = true,
            batteryPercent = 82,
            isCharging = true,
            batteryTempC = 33.5f,
            torchEnabled = false,
            sirenActive = false,
            lensFacing = NodeLensFacing.BACK,
            zoomRatio = 1.0f,
            requiresAuth = true
        )
        val ctrlServer = CameraNodeControlServer(object : CameraNodeControlHandler {
            override fun getTelemetry(): NodeTelemetrySnapshot = state
            override fun setTorch(enabled: Boolean?): Pair<Boolean, String> {
                state = state.copy(torchEnabled = enabled ?: !state.torchEnabled)
                return true to "Torch updated"
            }

            override fun switchLens(facing: NodeLensFacing?): Pair<Boolean, String> {
                val next = facing ?: if (state.lensFacing == NodeLensFacing.BACK) NodeLensFacing.FRONT else NodeLensFacing.BACK
                state = state.copy(lensFacing = next)
                return true to "Lens updated"
            }

            override fun setZoom(ratio: Float): Pair<Boolean, String> {
                state = state.copy(zoomRatio = ratio)
                return true to "Zoom updated"
            }

            override fun setSiren(active: Boolean?): Pair<Boolean, String> {
                state = state.copy(sirenActive = active ?: !state.sirenActive)
                return true to "Siren updated"
            }

            override fun setPreset(preset: NodeResolutionPreset): Pair<Boolean, String> {
                state = state.copy(width = preset.width, height = preset.height, fps = preset.fps)
                return true to "Preset updated"
            }
        }).apply {
            requireAuth = true
            pinCode = "246810"
        }

        val port = ctrlServer.start(0).getOrThrow()
        try {
            val status = RemoteNodeClient.fetchStatusSync("127.0.0.1", port)
            assertNotNull(status)
            assertEquals("Garage Phone", status?.nodeName)
            assertEquals(82, status?.batteryPercent)
            assertTrue(status?.isCharging == true)
            assertFalse(status?.torchEnabled == true)

            // Mutation without PIN must fail
            val denied = RemoteNodeClient.sendCommandSync(
                host = "127.0.0.1",
                endpointPath = "/api/node/torch",
                controlPort = port,
                pinCode = "wrong"
            )
            assertTrue(denied.isFailure)

            // Mutation with valid PIN succeeds and flips torch/lens/zoom/siren
            val torchRes = RemoteNodeClient.sendCommandSync("127.0.0.1", "/api/node/torch", controlPort = port, pinCode = "246810")
            assertTrue(torchRes.isSuccess)
            assertTrue(torchRes.getOrNull()?.torchEnabled == true)

            val lensRes = RemoteNodeClient.sendCommandSync("127.0.0.1", "/api/node/lens", controlPort = port, pinCode = "246810")
            assertEquals(NodeLensFacing.FRONT, lensRes.getOrNull()?.lensFacing)

            val zoomRes = RemoteNodeClient.sendCommandSync("127.0.0.1", "/api/node/zoom", """{"ratio":2.5}""", controlPort = port, pinCode = "246810")
            assertEquals(2.5f, zoomRes.getOrNull()?.zoomRatio ?: 0f, 0.05f)

            val sirenRes = RemoteNodeClient.sendCommandSync("127.0.0.1", "/api/node/siren", controlPort = port, pinCode = "246810")
            assertTrue(sirenRes.getOrNull()?.sirenActive == true)
        } finally {
            ctrlServer.stop()
        }
    }

    @Test
    fun nodeThermalGuard_stepsDownQualityProgressively_andDetectsLowBattery() {
        val cool = NodeThermalGuard.evaluate(34.0f, 85, true, NodeResolutionPreset.HD_1080P, true)
        assertEquals(ThermalGuardLevel.NORMAL, cool.level)
        assertEquals(1920, cool.targetWidth)
        assertFalse(cool.lowBatteryWarning)

        val warm = NodeThermalGuard.evaluate(41.5f, 60, true, NodeResolutionPreset.HD_1080P, true)
        assertEquals(ThermalGuardLevel.WARM_THROTTLED, warm.level)
        assertEquals(1280, warm.targetWidth)
        assertEquals(15, warm.targetFps)

        val hot = NodeThermalGuard.evaluate(45.0f, 18, false, NodeResolutionPreset.HD_1080P, true)
        assertEquals(ThermalGuardLevel.HOT_ECO_SAVING, hot.level)
        assertEquals(854, hot.targetWidth)
        assertEquals(10, hot.targetFps)
        assertTrue(hot.lowBatteryWarning)

        val critical = NodeThermalGuard.evaluate(49.5f, 15, false, NodeResolutionPreset.HD_1080P, true)
        assertEquals(ThermalGuardLevel.CRITICAL_PROTECT, critical.level)
        assertEquals(6, critical.targetFps)
        assertTrue(critical.lowBatteryWarning)
    }

    @Test
    fun discoveryEngine_recognizesOmniViewNodeRtspServerBanner() {
        val hint = CameraDiscoveryEngine.detectBrandHint("RTSP/1.0 200 OK\r\nServer: OmniView-Node-RTSP/1.0\r\n")
        assertNotNull(hint)
        assertEquals("OmniView Android Node", hint?.brand)
        assertEquals("/live", hint?.defaultPath)
        assertEquals(CameraNodeConfig.DEFAULT_CONTROL_PORT, hint?.defaultOnvifPort)
    }

    @Test
    fun cameraPreviewTransform_preservesAspectRatio_inPortraitAndLandscape() {
        // Portrait phone (display 0 deg) showing 1280x720 sensor (90 deg) in a 4:3 view (800x600)
        // Upright image is 720x1280 (aspect 0.5625). Fit-center scales height to 600 -> width = 337.5 -> scaleX = 337.5/800 = 0.421875, scaleY = 1.0
        val portraitFit = com.example.node.CameraPreviewTransform.computePreviewTransform(
            viewWidth = 800,
            viewHeight = 600,
            bufferWidth = 1280,
            bufferHeight = 720,
            displayRotationDegrees = 0,
            sensorOrientation = 90,
            isFrontCamera = false,
            centerCrop = false
        )
        assertEquals(0f, portraitFit.rotationDegrees, 0.01f)
        assertEquals(0.421875f, portraitFit.scaleX, 0.005f)
        assertEquals(1.0f, portraitFit.scaleY, 0.005f)
        // Final displayed aspect ratio = (800 * scaleX) / (600 * scaleY) must equal 720 / 1280 = 0.5625
        val portraitDisplayedAspect = (800f * portraitFit.scaleX) / (600f * portraitFit.scaleY)
        assertEquals(720f / 1280f, portraitDisplayedAspect, 0.005f)

        // Landscape phone (display 90 deg) showing 1280x720 sensor (90 deg) in a 16:9 view (1280x720)
        // postScale runs before postRotate(270), so final width = vh * scaleY, final height = vw * scaleX
        val landscapeFit = com.example.node.CameraPreviewTransform.computePreviewTransform(
            viewWidth = 1280,
            viewHeight = 720,
            bufferWidth = 1280,
            bufferHeight = 720,
            displayRotationDegrees = 90,
            sensorOrientation = 90,
            isFrontCamera = false,
            centerCrop = false
        )
        assertEquals(270f, landscapeFit.rotationDegrees, 0.01f)
        val landscapeFinalW = 720f * landscapeFit.scaleY
        val landscapeFinalH = 1280f * landscapeFit.scaleX
        assertEquals(1280f, landscapeFinalW, 1.0f)
        assertEquals(720f, landscapeFinalH, 1.0f)
        assertEquals(16f / 9f, landscapeFinalW / landscapeFinalH, 0.005f)
    }

    private fun readRtspHeaderBlock(inp: BufferedInputStream): String {
        val sb = StringBuilder()
        var prev3 = 0
        var prev2 = 0
        var prev1 = 0
        while (true) {
            val b = inp.read()
            if (b < 0) break
            sb.append(b.toChar())
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                break
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        return sb.toString()
    }
}
