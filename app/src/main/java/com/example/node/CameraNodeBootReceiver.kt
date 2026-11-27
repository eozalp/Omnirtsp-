package com.example.node

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.engine.RecordingSchedulerEngine
import com.example.engine.RemoteHubPreferences
import com.example.service.SurveillanceKeepAliveService

/**
 * Restores 24/7 surveillance automatically after a power outage or device reboot:
 * - Resumes Camera Node RTSP broadcasting if Auto-Start on Boot is enabled and role is CAMERA_NODE / HYBRID.
 * - Resumes Master NVR Keep-Alive & persisted recordings if Hub or manual recordings were active.
 */
class CameraNodeBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val cfg = CameraNodePreferences.load(context)
        if (cfg.autoStartOnBoot && cfg.role != DeviceNodeRole.MASTER_NVR) {
            CameraNodeService.start(context)
        }

        val persistedRecCount = runCatching {
            RecordingSchedulerEngine.getPersistedManualCameraIds(context).size
        }.getOrDefault(0)
        val hubEnabled = runCatching { RemoteHubPreferences.load(context).enabled }.getOrDefault(false)
        if (persistedRecCount > 0 || hubEnabled) {
            SurveillanceKeepAliveService.start(context, persistedRecCount)
        }
    }
}
