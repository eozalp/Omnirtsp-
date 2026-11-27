package com.example.node

import android.content.Context
import android.os.Build
import java.security.SecureRandom
import java.util.UUID

/**
 * Defines how this Android device participates in an OmniView Multi-Device RTSP Surveillance mesh.
 */
enum class DeviceNodeRole {
    /** Aggregates external IP/ONVIF cameras & Android Camera Nodes, records 24/7, and serves Remote Web Hub. */
    MASTER_NVR,

    /** Turns a spare Android phone into a dedicated 24/7 H.264 RTSP Camera Node with OLED Blackout & remote control. */
    CAMERA_NODE,

    /** Runs both Master NVR and local RTSP Camera Node simultaneously (e.g., 4 phones = 4 cameras + NVR). */
    HYBRID_MASTER_NODE
}

enum class NodeLensFacing {
    BACK,
    FRONT
}

enum class NodeResolutionPreset(
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrateKbps: Int,
    val shortLabel: String
) {
    HD_1080P(1920, 1080, 20, 2800, "1080p"),
    HD_720P(1280, 720, 20, 1500, "720p"),
    ECO_480P(854, 480, 15, 750, "480p Eco")
}

enum class ThermalGuardLevel {
    NORMAL,
    WARM_THROTTLED,
    HOT_ECO_SAVING,
    CRITICAL_PROTECT
}

data class CameraNodeConfig(
    val nodeId: String = "",
    val role: DeviceNodeRole = DeviceNodeRole.MASTER_NVR,
    val nodeName: String = defaultNodeName(),
    val rtspPort: Int = DEFAULT_RTSP_PORT,
    val controlPort: Int = DEFAULT_CONTROL_PORT,
    val streamPath: String = DEFAULT_STREAM_PATH,
    val username: String = "omniview",
    val pinCode: String = "",
    val requireAuth: Boolean = false,
    val lensFacing: NodeLensFacing = NodeLensFacing.BACK,
    val resolutionPreset: NodeResolutionPreset = NodeResolutionPreset.HD_720P,
    val audioEnabled: Boolean = false,
    val thermalGuardEnabled: Boolean = true,
    val autoBlackoutSeconds: Int = 20,
    val autoStartOnBoot: Boolean = false
) {
    companion object {
        const val DEFAULT_RTSP_PORT = 8554
        const val DEFAULT_CONTROL_PORT = 8555
        const val DEFAULT_STREAM_PATH = "/live"

        fun defaultNodeName(): String {
            val model = runCatching { Build.MODEL?.trim() }.getOrNull().orEmpty()
            return if (model.isNotBlank()) "OmniCam $model".take(28) else "OmniCam Node"
        }
    }
}

data class NodeTelemetrySnapshot(
    val nodeId: String = "",
    val nodeName: String = CameraNodeConfig.defaultNodeName(),
    val role: DeviceNodeRole = DeviceNodeRole.MASTER_NVR,
    val ipAddress: String = "127.0.0.1",
    val rtspPort: Int = CameraNodeConfig.DEFAULT_RTSP_PORT,
    val controlPort: Int = CameraNodeConfig.DEFAULT_CONTROL_PORT,
    val streamPath: String = CameraNodeConfig.DEFAULT_STREAM_PATH,
    val isStreaming: Boolean = false,
    val isStarting: Boolean = false,
    val activeClients: Int = 0,
    val lensFacing: NodeLensFacing = NodeLensFacing.BACK,
    val torchEnabled: Boolean = false,
    val sirenActive: Boolean = false,
    val zoomRatio: Float = 1.0f,
    val width: Int = 1280,
    val height: Int = 720,
    val previewWidth: Int = 1280,
    val previewHeight: Int = 720,
    val sensorOrientation: Int = 90,
    val fps: Int = 20,
    val bitrateKbps: Int = 1500,
    val encodedFramesCount: Long = 0L,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val batteryTempC: Float = 28.0f,
    val wifiRssiDbm: Int = -55,
    val thermalLevel: ThermalGuardLevel = ThermalGuardLevel.NORMAL,
    val lowBatteryWarning: Boolean = false,
    val audioEnabled: Boolean = false,
    val requiresAuth: Boolean = false,
    val uptimeSeconds: Long = 0L,
    val lastError: String? = null
) {
    val rtspUrl: String
        get() {
            val cleanPath = if (streamPath.startsWith("/")) streamPath else "/$streamPath"
            return "rtsp://$ipAddress:$rtspPort$cleanPath"
        }

    val loopbackRtspUrl: String
        get() {
            val cleanPath = if (streamPath.startsWith("/")) streamPath else "/$streamPath"
            return "rtsp://127.0.0.1:$rtspPort$cleanPath"
        }

    val controlBaseUrl: String
        get() = "http://$ipAddress:$controlPort"
}

data class RemoteNodeHealth(
    val host: String,
    val controlPort: Int = CameraNodeConfig.DEFAULT_CONTROL_PORT,
    val nodeId: String = "",
    val nodeName: String = "",
    val rtspUrl: String = "",
    val isStreaming: Boolean = false,
    val activeClients: Int = 0,
    val lensFacing: NodeLensFacing = NodeLensFacing.BACK,
    val torchEnabled: Boolean = false,
    val sirenActive: Boolean = false,
    val zoomRatio: Float = 1.0f,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val batteryTempC: Float = 0f,
    val wifiRssiDbm: Int = 0,
    val thermalLevel: ThermalGuardLevel = ThermalGuardLevel.NORMAL,
    val lowBatteryWarning: Boolean = false,
    val requiresAuth: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class ThermalDecision(
    val level: ThermalGuardLevel,
    val targetWidth: Int,
    val targetHeight: Int,
    val targetFps: Int,
    val targetBitrateKbps: Int,
    val lowBatteryWarning: Boolean
)

/**
 * Pure, testable thermal & battery protection policy for spare Android phones running 24/7.
 * Automatically steps down resolution/FPS/bitrate when device temperature rises and restores when cool.
 */
object NodeThermalGuard {
    const val TEMP_WARM_C = 40.0f
    const val TEMP_HOT_C = 44.0f
    const val TEMP_CRITICAL_C = 48.0f
    const val LOW_BATTERY_PERCENT = 20

    fun evaluate(
        batteryTempC: Float,
        batteryPercent: Int,
        isCharging: Boolean,
        basePreset: NodeResolutionPreset,
        thermalGuardEnabled: Boolean
    ): ThermalDecision {
        val lowBattery = !isCharging && batteryPercent in 1..LOW_BATTERY_PERCENT
        if (!thermalGuardEnabled || batteryTempC <= 0f) {
            return ThermalDecision(
                level = ThermalGuardLevel.NORMAL,
                targetWidth = basePreset.width,
                targetHeight = basePreset.height,
                targetFps = basePreset.fps,
                targetBitrateKbps = basePreset.bitrateKbps,
                lowBatteryWarning = lowBattery
            )
        }

        return when {
            batteryTempC >= TEMP_CRITICAL_C -> ThermalDecision(
                level = ThermalGuardLevel.CRITICAL_PROTECT,
                targetWidth = minOf(basePreset.width, NodeResolutionPreset.ECO_480P.width),
                targetHeight = minOf(basePreset.height, NodeResolutionPreset.ECO_480P.height),
                targetFps = minOf(basePreset.fps, 6),
                targetBitrateKbps = minOf(basePreset.bitrateKbps, 350),
                lowBatteryWarning = lowBattery
            )
            batteryTempC >= TEMP_HOT_C -> ThermalDecision(
                level = ThermalGuardLevel.HOT_ECO_SAVING,
                targetWidth = minOf(basePreset.width, NodeResolutionPreset.ECO_480P.width),
                targetHeight = minOf(basePreset.height, NodeResolutionPreset.ECO_480P.height),
                targetFps = minOf(basePreset.fps, 10),
                targetBitrateKbps = minOf(basePreset.bitrateKbps, 550),
                lowBatteryWarning = lowBattery
            )
            batteryTempC >= TEMP_WARM_C -> ThermalDecision(
                level = ThermalGuardLevel.WARM_THROTTLED,
                targetWidth = minOf(basePreset.width, NodeResolutionPreset.HD_720P.width),
                targetHeight = minOf(basePreset.height, NodeResolutionPreset.HD_720P.height),
                targetFps = minOf(basePreset.fps, 15),
                targetBitrateKbps = minOf(basePreset.bitrateKbps, 1000),
                lowBatteryWarning = lowBattery
            )
            else -> ThermalDecision(
                level = ThermalGuardLevel.NORMAL,
                targetWidth = basePreset.width,
                targetHeight = basePreset.height,
                targetFps = basePreset.fps,
                targetBitrateKbps = basePreset.bitrateKbps,
                lowBatteryWarning = lowBattery
            )
        }
    }
}

object CameraNodePreferences {
    private const val PREFS_NAME = "omniview_camera_node_prefs"
    private const val KEY_NODE_ID = "node_id"
    private const val KEY_ROLE = "device_role"
    private const val KEY_NODE_NAME = "node_name"
    private const val KEY_RTSP_PORT = "rtsp_port"
    private const val KEY_CONTROL_PORT = "control_port"
    private const val KEY_USERNAME = "username"
    private const val KEY_PIN = "pin_code"
    private const val KEY_REQUIRE_AUTH = "require_auth"
    private const val KEY_LENS = "lens_facing"
    private const val KEY_PRESET = "resolution_preset"
    private const val KEY_AUDIO = "audio_enabled"
    private const val KEY_THERMAL_GUARD = "thermal_guard_enabled"
    private const val KEY_BLACKOUT_SEC = "auto_blackout_seconds"
    private const val KEY_AUTO_BOOT = "auto_start_on_boot"
    private const val KEY_WAS_STREAMING = "was_streaming"

    fun generateSixDigitPin(): String {
        val random = SecureRandom()
        return (100000 + random.nextInt(900000)).toString()
    }

    fun load(context: Context): CameraNodeConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val nodeId = prefs.getString(KEY_NODE_ID, null)?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString().take(8).also {
                prefs.edit().putString(KEY_NODE_ID, it).apply()
            }
        val pin = prefs.getString(KEY_PIN, null)?.takeIf { it.length >= 4 }
            ?: generateSixDigitPin().also {
                prefs.edit().putString(KEY_PIN, it).apply()
            }

        val role = runCatching {
            DeviceNodeRole.valueOf(prefs.getString(KEY_ROLE, DeviceNodeRole.MASTER_NVR.name)!!)
        }.getOrDefault(DeviceNodeRole.MASTER_NVR)

        val lens = runCatching {
            NodeLensFacing.valueOf(prefs.getString(KEY_LENS, NodeLensFacing.BACK.name)!!)
        }.getOrDefault(NodeLensFacing.BACK)

        val preset = runCatching {
            NodeResolutionPreset.valueOf(prefs.getString(KEY_PRESET, NodeResolutionPreset.HD_720P.name)!!)
        }.getOrDefault(NodeResolutionPreset.HD_720P)

        return CameraNodeConfig(
            nodeId = nodeId,
            role = role,
            nodeName = prefs.getString(KEY_NODE_NAME, null)?.takeIf { it.isNotBlank() }
                ?: CameraNodeConfig.defaultNodeName(),
            rtspPort = prefs.getInt(KEY_RTSP_PORT, CameraNodeConfig.DEFAULT_RTSP_PORT).coerceIn(1024, 65534),
            controlPort = prefs.getInt(KEY_CONTROL_PORT, CameraNodeConfig.DEFAULT_CONTROL_PORT).coerceIn(1024, 65535),
            streamPath = CameraNodeConfig.DEFAULT_STREAM_PATH,
            username = prefs.getString(KEY_USERNAME, "omniview")?.ifBlank { "omniview" } ?: "omniview",
            pinCode = pin,
            requireAuth = prefs.getBoolean(KEY_REQUIRE_AUTH, false),
            lensFacing = lens,
            resolutionPreset = preset,
            audioEnabled = prefs.getBoolean(KEY_AUDIO, false),
            thermalGuardEnabled = prefs.getBoolean(KEY_THERMAL_GUARD, true),
            autoBlackoutSeconds = prefs.getInt(KEY_BLACKOUT_SEC, 20).coerceIn(0, 300),
            autoStartOnBoot = prefs.getBoolean(KEY_AUTO_BOOT, false)
        )
    }

    fun save(context: Context, config: CameraNodeConfig) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_NODE_ID, config.nodeId.ifBlank { UUID.randomUUID().toString().take(8) })
            .putString(KEY_ROLE, config.role.name)
            .putString(KEY_NODE_NAME, config.nodeName.trim().ifBlank { CameraNodeConfig.defaultNodeName() })
            .putInt(KEY_RTSP_PORT, config.rtspPort.coerceIn(1024, 65534))
            .putInt(KEY_CONTROL_PORT, config.controlPort.coerceIn(1024, 65535))
            .putString(KEY_USERNAME, config.username.trim().ifBlank { "omniview" })
            .putString(KEY_PIN, config.pinCode.ifBlank { generateSixDigitPin() })
            .putBoolean(KEY_REQUIRE_AUTH, config.requireAuth)
            .putString(KEY_LENS, config.lensFacing.name)
            .putString(KEY_PRESET, config.resolutionPreset.name)
            .putBoolean(KEY_AUDIO, config.audioEnabled)
            .putBoolean(KEY_THERMAL_GUARD, config.thermalGuardEnabled)
            .putInt(KEY_BLACKOUT_SEC, config.autoBlackoutSeconds.coerceIn(0, 300))
            .putBoolean(KEY_AUTO_BOOT, config.autoStartOnBoot)
            .apply()
    }

    fun setWasStreaming(context: Context, streaming: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_WAS_STREAMING, streaming)
            .apply()
    }

    fun wasStreaming(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_WAS_STREAMING, false)
}
