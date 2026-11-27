package com.example.node

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Surface
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * Pure, testable aspect-ratio & orientation transform parameters for Camera2 TextureView preview.
 * Prevents stretched/squashed or sideways camera preview on portrait & landscape Android devices.
 */
data class PreviewTransformParams(
    val rotationDegrees: Float,
    val scaleX: Float,
    val scaleY: Float
)

object CameraPreviewTransform {
    /**
     * Computes rotation and aspect-preserving scale factors to display a Camera2 buffer
     * ([bufferWidth] x [bufferHeight], typically landscape from sensor) cleanly inside a TextureView
     * of size ([viewWidth] x [viewHeight]) at the given [displayRotationDegrees] (0, 90, 180, 270)
     * and [sensorOrientation] (typically 90 for rear camera, 270 for front camera).
     *
     * Apply the returned transform via:
     *   matrix.postScale(scaleX, scaleY, cx, cy)
     *   matrix.postRotate(rotationDegrees, cx, cy)
     */
    fun computePreviewTransform(
        viewWidth: Int,
        viewHeight: Int,
        bufferWidth: Int,
        bufferHeight: Int,
        displayRotationDegrees: Int,
        sensorOrientation: Int,
        isFrontCamera: Boolean,
        centerCrop: Boolean = false
    ): PreviewTransformParams {
        if (viewWidth <= 0 || viewHeight <= 0 || bufferWidth <= 0 || bufferHeight <= 0) {
            return PreviewTransformParams(0f, 1f, 1f)
        }

        val normDisplay = ((displayRotationDegrees % 360) + 360) % 360
        val bufferSwapNeeded = (sensorOrientation == 90 || sensorOrientation == 270)
        val rotation = when (normDisplay) {
            90 -> 270f
            270 -> 90f
            180 -> 180f
            else -> 0f
        }

        val isDisplayLandscape = normDisplay == 90 || normDisplay == 270
        val uprightW: Float
        val uprightH: Float
        if (bufferSwapNeeded && !isDisplayLandscape) {
            // Portrait phone with 90/270 landscape sensor -> upright frame is taller than wide
            uprightW = minOf(bufferWidth, bufferHeight).toFloat()
            uprightH = maxOf(bufferWidth, bufferHeight).toFloat()
        } else if (bufferSwapNeeded && isDisplayLandscape) {
            // Landscape phone with 90/270 landscape sensor -> upright frame is wider than tall
            uprightW = maxOf(bufferWidth, bufferHeight).toFloat()
            uprightH = minOf(bufferWidth, bufferHeight).toFloat()
        } else {
            uprightW = bufferWidth.toFloat()
            uprightH = bufferHeight.toFloat()
        }

        val vw = viewWidth.toFloat()
        val vh = viewHeight.toFloat()
        val scale = if (centerCrop) {
            max(vw / uprightW, vh / uprightH)
        } else {
            minOf(vw / uprightW, vh / uprightH)
        }
        val scaledW = uprightW * scale
        val scaledH = uprightH * scale

        val sx: Float
        val sy: Float
        if (isDisplayLandscape) {
            // postScale runs BEFORE postRotate(90/270), so pre-rotation X becomes final Y and vice versa
            sx = scaledH / vw
            sy = scaledW / vh
        } else {
            sx = scaledW / vw
            sy = scaledH / vh
        }

        return PreviewTransformParams(
            rotationDegrees = rotation,
            scaleX = sx.coerceIn(0.15f, 4.0f),
            scaleY = sy.coerceIn(0.15f, 4.0f)
        )
    }

    fun computeCenterCropTransform(
        viewWidth: Int,
        viewHeight: Int,
        bufferWidth: Int,
        bufferHeight: Int,
        displayRotationDegrees: Int,
        sensorOrientation: Int,
        isFrontCamera: Boolean
    ): PreviewTransformParams = computePreviewTransform(
        viewWidth = viewWidth,
        viewHeight = viewHeight,
        bufferWidth = bufferWidth,
        bufferHeight = bufferHeight,
        displayRotationDegrees = displayRotationDegrees,
        sensorOrientation = sensorOrientation,
        isFrontCamera = isFrontCamera,
        centerCrop = true
    )
}

/**
 * Hardware-accelerated Android Camera2 -> MediaCodec (H.264/AVC Surface input) -> RtspNodeServer pipeline.
 *
 * Key reliability guarantees:
 * - ALL Camera2 & MediaCodec operations run off the Main Thread (zero ANR / zero UI freeze).
 * - `streaming` flag is set BEFORE starting `drainThread` so encoded frames drain immediately
 *   and never stall MediaCodec or the Camera2 HAL.
 * - Dynamically validates encoder resolution, preview surface size, and Camera2 AE FPS range
 *   against device hardware capabilities with automatic fallback.
 * - Clean, deadlock-free shutdown without blocking the UI thread.
 */
class AndroidCameraRtspStreamer(
    private val context: Context,
    private val rtspServer: RtspNodeServer,
    private val onStateChanged: (StreamingStateUpdate) -> Unit = {}
) {
    data class StreamingStateUpdate(
        val isStreaming: Boolean,
        val lensFacing: NodeLensFacing,
        val torchEnabled: Boolean,
        val zoomRatio: Float,
        val width: Int,
        val height: Int,
        val previewWidth: Int,
        val previewHeight: Int,
        val sensorOrientation: Int,
        val fps: Int,
        val bitrateKbps: Int,
        val framesEncoded: Long,
        val error: String? = null
    )

    private val cameraManager: CameraManager =
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    private val streaming = AtomicBoolean(false)
    private val sessionGen = AtomicLong(0L)
    private val framesEncoded = AtomicLong(0L)
    private val lock = Any()

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var drainThread: Thread? = null

    private var mediaCodec: MediaCodec? = null
    private var encoderInputSurface: Surface? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewRequestBuilder: CaptureRequest.Builder? = null
    private var currentCharacteristics: CameraCharacteristics? = null

    @Volatile private var previewSurface: Surface? = null
    @Volatile private var currentLens: NodeLensFacing = NodeLensFacing.BACK
    @Volatile private var currentWidth: Int = 1280
    @Volatile private var currentHeight: Int = 720
    @Volatile private var currentPreviewWidth: Int = 1280
    @Volatile private var currentPreviewHeight: Int = 720
    @Volatile private var currentSensorOrientation: Int = 90
    @Volatile private var currentFps: Int = 20
    @Volatile private var currentBitrateKbps: Int = 1500
    @Volatile private var torchEnabled: Boolean = false
    @Volatile private var zoomRatio: Float = 1.0f
    @Volatile private var lastError: String? = null

    val isStreaming: Boolean get() = streaming.get()

    fun setPreviewSurface(surface: Surface?) {
        val prev = previewSurface
        if (prev === surface) return
        previewSurface = surface
        if (streaming.get()) {
            val gen = sessionGen.get()
            cameraHandler?.post {
                if (gen == sessionGen.get() && streaming.get()) {
                    recreateCaptureSessionLocked(gen)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun start(
        lensFacing: NodeLensFacing,
        width: Int,
        height: Int,
        fps: Int,
        bitrateKbps: Int
    ): Result<Unit> = runCatching {
        stopInternal(emitAfterStop = false)

        val gen = sessionGen.incrementAndGet()
        currentLens = lensFacing
        currentFps = fps.coerceIn(5, 30)
        currentBitrateKbps = bitrateKbps.coerceIn(250, 5000)
        torchEnabled = false
        zoomRatio = 1.0f
        lastError = null
        framesEncoded.set(0L)

        // 1. Inspect selected camera hardware first so encoder & preview dimensions match real hardware capabilities
        val cameraId = selectCameraId(lensFacing)
            ?: throw IllegalStateException("No camera available on this device")
        val chars = cameraManager.getCameraCharacteristics(cameraId)
        currentCharacteristics = chars
        currentSensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90

        val encSize = chooseBestSupportedSize(chars, width, height)
        currentWidth = encSize.width
        currentHeight = encSize.height

        // Pick a lightweight preview size (<= 1280x720) with the SAME aspect ratio as the encoder stream
        val prevSize = chooseBestPreviewSize(chars, encSize)
        currentPreviewWidth = prevSize.width
        currentPreviewHeight = prevSize.height

        val thread = HandlerThread("OmniView-Camera2-Node").apply { start() }
        cameraThread = thread
        val handler = Handler(thread.looper)
        cameraHandler = handler

        // 2. CRITICAL: Mark streaming=true BEFORE launching drainThread so drainEncoderLoop
        //    never exits prematurely and MediaCodec output buffers are drained continuously!
        streaming.set(true)

        startEncoderWithFallback(gen)
        openCameraLocked(cameraId, gen, handler)
        emitState()
    }.onFailure { err ->
        Log.e(TAG, "Failed to start Camera2 RTSP streamer", err)
        lastError = err.message ?: err.javaClass.simpleName
        stopInternal(emitAfterStop = false)
        emitState()
    }

    fun reconfigureStream(
        lensFacing: NodeLensFacing = currentLens,
        width: Int = currentWidth,
        height: Int = currentHeight,
        fps: Int = currentFps,
        bitrateKbps: Int = currentBitrateKbps
    ) {
        if (!streaming.get()) {
            currentLens = lensFacing
            currentWidth = alignTo16(width)
            currentHeight = alignTo16(height)
            currentFps = fps.coerceIn(5, 30)
            currentBitrateKbps = bitrateKbps.coerceIn(250, 5000)
            return
        }
        val lensChanged = lensFacing != currentLens
        val encChanged = abs(width - currentWidth) > 32 ||
            abs(height - currentHeight) > 32 ||
            fps != currentFps ||
            bitrateKbps != currentBitrateKbps
        if (!lensChanged && !encChanged) return

        val preservedTorch = if (lensChanged) false else torchEnabled
        val preservedZoom = if (lensChanged) 1.0f else zoomRatio
        start(lensFacing, width, height, fps, bitrateKbps).onSuccess {
            if (preservedTorch) setTorch(true)
            if (preservedZoom > 1.01f) setZoom(preservedZoom)
        }
    }

    fun setTorch(enabled: Boolean): Pair<Boolean, String> {
        if (!streaming.get()) {
            torchEnabled = false
            return false to "Camera stream is not running"
        }
        val hasFlash = currentCharacteristics?.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        if (enabled && !hasFlash) {
            return false to "Selected lens has no flash LED"
        }
        torchEnabled = enabled
        cameraHandler?.post { applyRepeatingRequestLocked() }
        emitState()
        return true to if (enabled) "Torch ON" else "Torch OFF"
    }

    fun setZoom(ratio: Float): Pair<Boolean, String> {
        val clamped = ratio.coerceIn(1.0f, 5.0f)
        zoomRatio = clamped
        if (streaming.get()) {
            cameraHandler?.post { applyRepeatingRequestLocked() }
        }
        emitState()
        return true to String.format(Locale.US, "Zoom %.1fx", clamped)
    }

    fun requestKeyFrame() {
        runCatching {
            val codec = synchronized(lock) { mediaCodec } ?: return
            val params = Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            }
            codec.setParameters(params)
        }
    }

    fun stop() {
        stopInternal(emitAfterStop = true)
    }

    private fun stopInternal(emitAfterStop: Boolean) {
        sessionGen.incrementAndGet()
        streaming.set(false)

        val sessionToClose: CameraCaptureSession?
        val deviceToClose: CameraDevice?
        synchronized(lock) {
            sessionToClose = captureSession
            captureSession = null
            deviceToClose = cameraDevice
            cameraDevice = null
            previewRequestBuilder = null
        }

        // Close camera session & device OUTSIDE lock so HAL callbacks can never deadlock
        runCatching { sessionToClose?.abortCaptures() }
        runCatching { sessionToClose?.close() }
        runCatching { deviceToClose?.close() }

        // Signal drain loop to stop cleanly and wait briefly
        val dt = drainThread
        drainThread = null
        dt?.interrupt()
        runCatching { dt?.join(400) }

        val codecToClose: MediaCodec?
        val surfaceToRelease: Surface?
        synchronized(lock) {
            codecToClose = mediaCodec
            mediaCodec = null
            surfaceToRelease = encoderInputSurface
            encoderInputSurface = null
        }
        runCatching { codecToClose?.stop() }
        runCatching { codecToClose?.release() }
        runCatching { surfaceToRelease?.release() }

        val ct = cameraThread
        cameraThread = null
        cameraHandler = null
        runCatching { ct?.quitSafely() }

        torchEnabled = false
        if (emitAfterStop) {
            emitState()
        }
    }

    private fun startEncoderWithFallback(gen: Long) {
        val candidates = listOf(
            Triple(currentWidth, currentHeight, currentBitrateKbps),
            Triple(1280, 720, minOf(currentBitrateKbps, 1500)),
            Triple(640, 480, minOf(currentBitrateKbps, 900))
        ).distinctBy { "${it.first}x${it.second}" }

        var lastEx: Throwable? = null
        for ((w, h, kbps) in candidates) {
            var codec: MediaCodec? = null
            var inputSurface: Surface? = null
            try {
                val alignedW = alignTo16(w)
                val alignedH = alignTo16(h)
                codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, alignedW, alignedH).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, kbps * 1000)
                    setInteger(MediaFormat.KEY_FRAME_RATE, currentFps)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                    setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                }
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = codec.createInputSurface()
                codec.start()

                currentWidth = alignedW
                currentHeight = alignedH
                currentBitrateKbps = kbps

                synchronized(lock) {
                    mediaCodec = codec
                    encoderInputSurface = inputSurface
                }
                rtspServer.streamWidth = currentWidth
                rtspServer.streamHeight = currentHeight
                rtspServer.streamFps = currentFps

                val activeCodec = codec
                drainThread = Thread({ drainEncoderLoop(activeCodec, gen) }, "OmniView-H264-Drain").apply {
                    isDaemon = true
                    priority = Thread.NORM_PRIORITY + 1
                    start()
                }
                return
            } catch (e: Throwable) {
                Log.w(TAG, "H.264 encoder config failed for ${w}x${h}: ${e.message}")
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                runCatching { inputSurface?.release() }
                lastEx = e
            }
        }
        throw IllegalStateException("Hardware H.264 encoder unavailable: ${lastEx?.message ?: "unsupported size"}")
    }

    private fun drainEncoderLoop(codec: MediaCodec, gen: Long) {
        val bufferInfo = MediaCodec.BufferInfo()
        while (streaming.get() && gen == sessionGen.get() && !Thread.currentThread().isInterrupted) {
            try {
                val outIndex = codec.dequeueOutputBuffer(bufferInfo, 20_000L)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFormat = codec.outputFormat
                        val spsBuf = outFormat.getByteBuffer("csd-0")
                        val ppsBuf = outFormat.getByteBuffer("csd-1")
                        val sps = spsBuf?.let { extractRawFromCsd(it) }
                        val pps = ppsBuf?.let { extractRawFromCsd(it) }
                        rtspServer.packetizer.updateParameterSets(sps, pps)
                    }
                    outIndex >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIndex)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val data = ByteArray(bufferInfo.size)
                            outBuf.get(data)
                            val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            val isKeyFrame = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                            if (isConfig) {
                                rtspServer.packetizer.packetizeAnnexB(data, bufferInfo.presentationTimeUs)
                            } else {
                                rtspServer.pushEncodedAnnexBFrame(
                                    annexB = data,
                                    ptsUs = bufferInfo.presentationTimeUs,
                                    isKeyFrame = isKeyFrame
                                )
                                framesEncoded.incrementAndGet()
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                    }
                }
            } catch (_: InterruptedException) {
                break
            } catch (e: IllegalStateException) {
                // Expected during shutdown when codec is stopped/released
                if (!streaming.get() || gen != sessionGen.get()) break
                Log.w(TAG, "Encoder illegal state: ${e.message}")
                lastError = "Encoder reset: ${e.message}"
                emitState()
                break
            } catch (e: Exception) {
                if (!streaming.get() || gen != sessionGen.get()) break
                Log.w(TAG, "Encoder drain error: ${e.message}")
                lastError = e.message
                emitState()
                break
            }
        }
    }

    private fun extractRawFromCsd(buf: ByteBuffer): ByteArray? {
        val dup = buf.duplicate()
        val bytes = ByteArray(dup.remaining())
        dup.get(bytes)
        return rtspServer.packetizer.extractNalUnits(bytes).firstOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun openCameraLocked(cameraId: String, gen: Long, handler: Handler) {
        val openLatch = CountDownLatch(1)
        var openError: String? = null

        cameraManager.openCamera(
            cameraId,
            object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (!streaming.get() || gen != sessionGen.get()) {
                        runCatching { camera.close() }
                        openLatch.countDown()
                        return
                    }
                    synchronized(lock) {
                        cameraDevice = camera
                    }
                    openLatch.countDown()
                    recreateCaptureSessionLocked(gen)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    openError = "Camera disconnected by system"
                    lastError = openError
                    runCatching { camera.close() }
                    synchronized(lock) {
                        if (cameraDevice === camera) cameraDevice = null
                    }
                    openLatch.countDown()
                    if (gen == sessionGen.get()) {
                        streaming.set(false)
                        emitState()
                    }
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    openError = "Camera2 hardware error ($error)"
                    lastError = openError
                    runCatching { camera.close() }
                    synchronized(lock) {
                        if (cameraDevice === camera) cameraDevice = null
                    }
                    openLatch.countDown()
                    if (gen == sessionGen.get()) {
                        streaming.set(false)
                        emitState()
                    }
                }
            },
            handler
        )

        // Wait up to 4 seconds (off Main Thread) so open errors report cleanly to UI
        val opened = openLatch.await(4, TimeUnit.SECONDS)
        if (!opened && synchronized(lock) { cameraDevice } == null) {
            throw IllegalStateException("Camera open timed out — close other camera apps and retry")
        }
        if (openError != null) {
            throw IllegalStateException(openError)
        }
    }

    private fun recreateCaptureSessionLocked(gen: Long) {
        if (!streaming.get() || gen != sessionGen.get()) return
        val device = synchronized(lock) { cameraDevice } ?: return
        val encSurface = synchronized(lock) { encoderInputSurface }?.takeIf { it.isValid } ?: return
        val handler = cameraHandler ?: return

        val targets = mutableListOf(encSurface)
        previewSurface?.takeIf { it.isValid }?.let { targets.add(it) }

        val oldSession = synchronized(lock) {
            val s = captureSession
            captureSession = null
            s
        }
        runCatching { oldSession?.close() }

        runCatching {
            @Suppress("DEPRECATION")
            device.createCaptureSession(
                targets,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (!streaming.get() || gen != sessionGen.get()) {
                            runCatching { session.close() }
                            return
                        }
                        runCatching {
                            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
                            targets.forEach { target ->
                                if (target.isValid) builder.addTarget(target)
                            }
                            synchronized(lock) {
                                captureSession = session
                                previewRequestBuilder = builder
                            }
                            applyRepeatingRequestLocked()
                        }.onFailure { err ->
                            Log.w(TAG, "Capture request build failed: ${err.message}")
                            lastError = err.message
                            emitState()
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        if (gen != sessionGen.get()) return
                        // If dual-surface (encoder + preview) failed on a LEGACY camera, retry encoder-only!
                        if (targets.size > 1) {
                            Log.w(TAG, "Dual-surface session failed; falling back to encoder-only stream")
                            previewSurface = null
                            handler.post { recreateCaptureSessionLocked(gen) }
                        } else {
                            lastError = "Camera capture session configuration failed"
                            emitState()
                        }
                    }
                },
                handler
            )
        }.onFailure { err ->
            Log.w(TAG, "createCaptureSession failed: ${err.message}")
            lastError = err.message
            emitState()
        }
    }

    private fun applyRepeatingRequestLocked() {
        val session: CameraCaptureSession
        val builder: CaptureRequest.Builder
        val chars: CameraCharacteristics?
        synchronized(lock) {
            session = captureSession ?: return
            builder = previewRequestBuilder ?: return
            chars = currentCharacteristics
        }
        runCatching {
            builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            val afModes = chars?.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
            if (afModes != null && afModes.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)) {
                builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
            }
            chooseBestFpsRange(chars, currentFps)?.let { fpsRange ->
                builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
            }
            if (chars?.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) {
                builder.set(
                    CaptureRequest.FLASH_MODE,
                    if (torchEnabled) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val zoomRange = chars?.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                if (zoomRange != null) {
                    builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoomRatio.coerceIn(zoomRange.lower, zoomRange.upper))
                }
            } else {
                val activeArray = chars?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
                val maxDigital = chars?.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1.0f
                if (activeArray != null && maxDigital > 1.0f) {
                    val effectiveZoom = zoomRatio.coerceIn(1.0f, maxDigital)
                    val cropW = (activeArray.width() / effectiveZoom).toInt().coerceAtLeast(16)
                    val cropH = (activeArray.height() / effectiveZoom).toInt().coerceAtLeast(16)
                    val left = (activeArray.width() - cropW) / 2
                    val top = (activeArray.height() - cropH) / 2
                    builder.set(
                        CaptureRequest.SCALER_CROP_REGION,
                        Rect(left, top, left + cropW, top + cropH)
                    )
                }
            }
            session.setRepeatingRequest(builder.build(), null, cameraHandler)
        }.onFailure { err ->
            Log.w(TAG, "setRepeatingRequest failed: ${err.message}")
        }
    }

    private fun chooseBestFpsRange(chars: CameraCharacteristics?, desiredFps: Int): Range<Int>? {
        val ranges = chars?.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES) ?: return null
        if (ranges.isEmpty()) return null
        // Prefer a variable range whose upper bound is closest to desiredFps (or covers desiredFps cleanly)
        return ranges.minByOrNull { r ->
            val upperDiff = abs(r.upper - desiredFps) * 2
            val lowerPenalty = if (r.lower > desiredFps) 50 else 0
            // Slight preference for variable range (lower < upper) for better low-light exposure & lower heat
            val fixedPenalty = if (r.lower == r.upper) 3 else 0
            upperDiff + lowerPenalty + fixedPenalty
        }
    }

    private fun chooseBestSupportedSize(chars: CameraCharacteristics, reqW: Int, reqH: Int): Size {
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val supported = map?.getOutputSizes(MediaCodec::class.java)?.takeIf { it.isNotEmpty() }
            ?: map?.getOutputSizes(SurfaceTexture::class.java)
            ?: return Size(alignTo16(reqW), alignTo16(reqH))

        val targetPixels = reqW.toLong() * reqH.toLong()
        val targetAspect = reqW.toFloat() / reqH.toFloat()

        // Prefer <= requested size (capped at 1920x1080) with matching aspect ratio
        val bounded = supported.filter { it.width <= maxOf(reqW, 640) && it.height <= maxOf(reqH, 480) && it.width <= 1920 && it.height <= 1080 }
        val pool = bounded.ifEmpty { supported.filter { it.width <= 1920 && it.height <= 1080 }.ifEmpty { supported.toList() } }

        return pool.minByOrNull { sz ->
            val aspectPenalty = abs((sz.width.toFloat() / sz.height.toFloat()) - targetAspect) * 1_500_000.0
            val pixelDiff = abs(sz.width.toLong() * sz.height.toLong() - targetPixels).toDouble()
            aspectPenalty + pixelDiff
        } ?: Size(1280, 720)
    }

    private fun chooseBestPreviewSize(chars: CameraCharacteristics, encoderSize: Size): Size {
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(SurfaceTexture::class.java)?.takeIf { it.isNotEmpty() }
            ?: return encoderSize
        val targetAspect = encoderSize.width.toFloat() / encoderSize.height.toFloat()
        // Keep preview <= 1280x720 to save GPU & memory bandwidth
        val reasonable = sizes.filter { it.width <= 1280 && it.height <= 720 && it.width >= 320 }
        val pool = reasonable.ifEmpty { sizes.toList() }
        return pool.minByOrNull { sz ->
            val aspectDiff = abs((sz.width.toFloat() / sz.height.toFloat()) - targetAspect) * 2_000.0
            val widthDiff = abs(sz.width - minOf(encoderSize.width, 960)).toDouble()
            aspectDiff + widthDiff
        } ?: encoderSize
    }

    private fun selectCameraId(facing: NodeLensFacing): String? {
        val target = if (facing == NodeLensFacing.FRONT) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val ids = runCatching { cameraManager.cameraIdList }.getOrNull().orEmpty()
        for (id in ids) {
            val chars = runCatching { cameraManager.getCameraCharacteristics(id) }.getOrNull() ?: continue
            if (chars.get(CameraCharacteristics.LENS_FACING) == target) return id
        }
        return ids.firstOrNull()
    }

    private fun alignTo16(v: Int): Int = ((v + 8) / 16).coerceAtLeast(16) * 16

    private fun emitState() {
        onStateChanged(
            StreamingStateUpdate(
                isStreaming = streaming.get(),
                lensFacing = currentLens,
                torchEnabled = torchEnabled,
                zoomRatio = zoomRatio,
                width = currentWidth,
                height = currentHeight,
                previewWidth = currentPreviewWidth,
                previewHeight = currentPreviewHeight,
                sensorOrientation = currentSensorOrientation,
                fps = currentFps,
                bitrateKbps = currentBitrateKbps,
                framesEncoded = framesEncoded.get(),
                error = lastError
            )
        )
    }

    companion object {
        private const val TAG = "CameraRtspStreamer"
    }
}

/**
 * Generates a high-attention synthetic deterrent security siren directly through the Android speaker.
 * Automatically stops after [MAX_SIREN_DURATION_MS] for safety.
 */
class NodeSirenController(
    private val onStateChanged: (Boolean) -> Unit = {}
) {
    private val active = AtomicBoolean(false)
    private var thread: Thread? = null

    val isActive: Boolean get() = active.get()

    fun setActive(enabled: Boolean): Boolean {
        if (enabled) start() else stop()
        return active.get()
    }

    fun start() {
        if (!active.compareAndSet(false, true)) return
        onStateChanged(true)
        thread = Thread({
            var track: AudioTrack? = null
            try {
                val sampleRate = 16000
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)

                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                track.play()

                val chunkSamples = sampleRate / 10 // 100ms chunks
                val pcm = ShortArray(chunkSamples)
                var phase = 0.0
                val startTime = System.currentTimeMillis()

                while (active.get() && (System.currentTimeMillis() - startTime) < MAX_SIREN_DURATION_MS) {
                    val elapsedSec = (System.currentTimeMillis() - startTime) / 1000.0
                    // Classic sweeping security siren between 780 Hz and 1480 Hz
                    val sweep = (sin(2.0 * PI * 1.4 * elapsedSec) + 1.0) * 0.5
                    val freq = 780.0 + sweep * 700.0
                    val phaseInc = 2.0 * PI * freq / sampleRate
                    for (i in pcm.indices) {
                        pcm[i] = (sin(phase) * 26000.0).toInt().toShort()
                        phase += phaseInc
                        if (phase > 2.0 * PI) phase -= 2.0 * PI
                    }
                    track.write(pcm, 0, pcm.size)
                }
            } catch (_: Exception) {
                // Audio device unavailable in headless/test environment
            } finally {
                runCatching { track?.stop() }
                runCatching { track?.release() }
                if (active.compareAndSet(true, false)) {
                    onStateChanged(false)
                }
            }
        }, "OmniView-NodeSiren").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        val wasActive = active.getAndSet(false)
        thread?.interrupt()
        thread = null
        if (wasActive) {
            onStateChanged(false)
        }
    }

    companion object {
        private const val MAX_SIREN_DURATION_MS = 30_000L
    }
}
