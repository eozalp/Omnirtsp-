package com.example.node

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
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
import android.view.Surface
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.sin

/**
 * Hardware-accelerated Android Camera2 -> MediaCodec (H.264/AVC Surface input) -> RtspNodeServer pipeline.
 * Supports zero-drop live Torch toggling, digital zoom, Front/Back lens switching, thermal resolution/FPS
 * scaling, and optional simultaneous local preview Surface.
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
        val fps: Int,
        val bitrateKbps: Int,
        val framesEncoded: Long,
        val error: String? = null
    )

    private val cameraManager: CameraManager =
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    private val streaming = AtomicBoolean(false)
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
    @Volatile private var currentFps: Int = 20
    @Volatile private var currentBitrateKbps: Int = 1500
    @Volatile private var torchEnabled: Boolean = false
    @Volatile private var zoomRatio: Float = 1.0f
    @Volatile private var lastError: String? = null

    val isStreaming: Boolean get() = streaming.get()

    fun setPreviewSurface(surface: Surface?) {
        val changed = previewSurface !== surface
        previewSurface = surface
        if (changed && streaming.get()) {
            cameraHandler?.post {
                recreateCaptureSessionLocked()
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
        stop()
        currentLens = lensFacing
        currentWidth = alignTo16(width)
        currentHeight = alignTo16(height)
        currentFps = fps.coerceIn(5, 30)
        currentBitrateKbps = bitrateKbps.coerceIn(250, 6000)
        torchEnabled = false
        zoomRatio = 1.0f
        lastError = null
        framesEncoded.set(0L)

        val thread = HandlerThread("OmniView-Camera2-Node").apply { start() }
        cameraThread = thread
        cameraHandler = Handler(thread.looper)

        startEncoderLocked()
        openCameraLocked()
        streaming.set(true)
        emitState()
    }.onFailure { err ->
        lastError = err.message ?: err.javaClass.simpleName
        stop()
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
            currentBitrateKbps = bitrateKbps.coerceIn(250, 6000)
            return
        }
        val lensChanged = lensFacing != currentLens
        val encChanged = alignTo16(width) != currentWidth ||
            alignTo16(height) != currentHeight ||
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
        return true to "Zoom ${String.format("%.1fx", clamped)}"
    }

    fun requestKeyFrame() {
        runCatching {
            val codec = mediaCodec ?: return
            val params = Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            }
            codec.setParameters(params)
        }
    }

    fun stop() {
        streaming.set(false)
        synchronized(lock) {
            runCatching { captureSession?.stopRepeating() }
            runCatching { captureSession?.close() }
            captureSession = null

            runCatching { cameraDevice?.close() }
            cameraDevice = null

            previewRequestBuilder = null
        }

        drainThread?.interrupt()
        runCatching { drainThread?.join(500) }
        drainThread = null

        synchronized(lock) {
            runCatching { mediaCodec?.stop() }
            runCatching { mediaCodec?.release() }
            mediaCodec = null

            runCatching { encoderInputSurface?.release() }
            encoderInputSurface = null
        }

        runCatching { cameraThread?.quitSafely() }
        cameraThread = null
        cameraHandler = null
        torchEnabled = false
        emitState()
    }

    private fun startEncoderLocked() {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, currentWidth, currentHeight).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, currentBitrateKbps * 1000)
            setInteger(MediaFormat.KEY_FRAME_RATE, currentFps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setInteger(MediaFormat.KEY_LATENCY, 0)
            }
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = codec.createInputSurface()
        codec.start()

        synchronized(lock) {
            mediaCodec = codec
            encoderInputSurface = inputSurface
        }
        rtspServer.streamWidth = currentWidth
        rtspServer.streamHeight = currentHeight
        rtspServer.streamFps = currentFps

        drainThread = Thread({ drainEncoderLoop(codec) }, "OmniView-H264-Drain").apply {
            isDaemon = true
            start()
        }
    }

    private fun drainEncoderLoop(codec: MediaCodec) {
        val bufferInfo = MediaCodec.BufferInfo()
        while (streaming.get() && !Thread.currentThread().isInterrupted) {
            try {
                val outIndex = codec.dequeueOutputBuffer(bufferInfo, 25_000L)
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
                                // Extract SPS/PPS into packetizer cache
                                rtspServer.packetizer.packetizeAnnexB(data, bufferInfo.presentationTimeUs)
                            } else {
                                rtspServer.pushEncodedAnnexBFrame(
                                    annexB = data,
                                    ptsUs = bufferInfo.presentationTimeUs,
                                    isKeyFrame = isKeyFrame
                                )
                                val count = framesEncoded.incrementAndGet()
                                if (count == 1L || count % 60L == 0L) {
                                    emitState()
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                    }
                }
            } catch (_: InterruptedException) {
                break
            } catch (e: Exception) {
                if (!streaming.get()) break
                Log.w(TAG, "Encoder drain error: ${e.message}")
                lastError = e.message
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
    private fun openCameraLocked() {
        val cameraId = selectCameraId(currentLens)
            ?: throw IllegalStateException("No camera available on this device")
        currentCharacteristics = cameraManager.getCameraCharacteristics(cameraId)
        val handler = cameraHandler ?: return

        cameraManager.openCamera(
            cameraId,
            object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    synchronized(lock) {
                        if (!streaming.get()) {
                            runCatching { camera.close() }
                            return
                        }
                        cameraDevice = camera
                    }
                    recreateCaptureSessionLocked()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    lastError = "Camera disconnected by system"
                    runCatching { camera.close() }
                    emitState()
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    lastError = "Camera2 hardware error ($error)"
                    runCatching { camera.close() }
                    emitState()
                }
            },
            handler
        )
    }

    private fun recreateCaptureSessionLocked() {
        val device = synchronized(lock) { cameraDevice } ?: return
        val encSurface = synchronized(lock) { encoderInputSurface } ?: return
        val handler = cameraHandler ?: return

        val targets = mutableListOf(encSurface)
        previewSurface?.takeIf { it.isValid }?.let { targets.add(it) }

        runCatching {
            synchronized(lock) {
                runCatching { captureSession?.close() }
                captureSession = null
            }

            @Suppress("DEPRECATION")
            device.createCaptureSession(
                targets,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        synchronized(lock) {
                            if (!streaming.get()) {
                                runCatching { session.close() }
                                return
                            }
                            captureSession = session
                            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
                            targets.forEach { builder.addTarget(it) }
                            previewRequestBuilder = builder
                        }
                        applyRepeatingRequestLocked()
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        lastError = "Camera capture session configuration failed"
                        emitState()
                    }
                },
                handler
            )
        }.onFailure { err ->
            lastError = err.message
            emitState()
        }
    }

    private fun applyRepeatingRequestLocked() {
        synchronized(lock) {
            val session = captureSession ?: return
            val builder = previewRequestBuilder ?: return
            val chars = currentCharacteristics
            runCatching {
                builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(currentFps.coerceAtLeast(5), currentFps))
                builder.set(
                    CaptureRequest.FLASH_MODE,
                    if (torchEnabled) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val zoomRange = chars?.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
                    val maxZ = zoomRange?.upper ?: 4.0f
                    val minZ = zoomRange?.lower ?: 1.0f
                    builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoomRatio.coerceIn(minZ, maxZ))
                } else {
                    val activeArray = chars?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
                    val maxDigital = chars?.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1.0f
                    if (activeArray != null && maxDigital > 1.0f) {
                        val effectiveZoom = zoomRatio.coerceIn(1.0f, maxDigital)
                        val cropW = (activeArray.width() / effectiveZoom).toInt()
                        val cropH = (activeArray.height() / effectiveZoom).toInt()
                        val left = (activeArray.width() - cropW) / 2
                        val top = (activeArray.height() - cropH) / 2
                        builder.set(
                            CaptureRequest.SCALER_CROP_REGION,
                            Rect(left, top, left + cropW, top + cropH)
                        )
                    }
                }
                session.setRepeatingRequest(builder.build(), null, cameraHandler)
            }
        }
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
