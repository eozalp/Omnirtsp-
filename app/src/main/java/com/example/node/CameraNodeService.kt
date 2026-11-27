package com.example.node

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.i18n.AppLocaleManager
import java.util.Locale

/**
 * Foreground Service keeping the Android Camera Node RTSP server, hardware encoder,
 * remote control HTTP API, and Wi-Fi lock alive 24/7 even when the screen is off or blackened.
 */
class CameraNodeService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleManager.wrapContext(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        acquireLocks()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            CameraNodeRuntime.getIfInitialized()?.stopNodePublishing()
            releaseLocks()
            runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
            stopSelf()
            return START_NOT_STICKY
        }

        acquireLocks()
        val fgStarted = startForegroundNotificationSafely()
        if (!fgStarted) {
            // Android 14+ restricted foreground service start from background; stop gracefully without crashing
            stopSelf()
            return START_NOT_STICKY
        }

        // Only auto-start when launched by BootReceiver or OS restart (never double-start during interactive start)
        val skipAutoStart = intent?.getBooleanExtra(EXTRA_SKIP_AUTO_START, false) == true
        val runtime = CameraNodeRuntime.getInstance(applicationContext)
        val snap = runtime.telemetry.value
        if (!skipAutoStart && !snap.isStreaming && !snap.isStarting && runtime.hasCameraPermission()) {
            runtime.startNodePublishingAsync()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releaseLocks()
        super.onDestroy()
    }

    private fun acquireLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OmniView::CameraNodeWake").apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) wakeLock?.acquire()
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "OmniView::CameraNodeWifi").apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) wifiLock?.acquire()
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
    }

    private fun startForegroundNotificationSafely(): Boolean {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                AppLocaleManager.getString(this, R.string.node_service_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }

        val openIntent = PendingIntent.getActivity(
            this,
            31,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            32,
            Intent(this, CameraNodeService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val t = CameraNodeRuntime.getIfInitialized()?.telemetry?.value
        val subtitle = if (t != null) {
            "${t.rtspUrl} • ${t.batteryPercent}% • ${String.format(Locale.US, "%.1f°C", t.batteryTempC)}"
        } else {
            AppLocaleManager.getString(this, R.string.node_service_notif_text)
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_omniview)
            .setContentTitle(AppLocaleManager.getString(this, R.string.node_service_notif_title))
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openIntent)
            .addAction(0, AppLocaleManager.getString(this, R.string.node_stop_broadcast), stopIntent)
            .build()

        val hasCameraPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasCameraPerm) {
            val primaryOk = runCatching {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            }.onFailure { err ->
                Log.w(TAG, "Camera+MediaPlayback foreground start failed, falling back: ${err.message}")
            }.isSuccess
            if (primaryOk) return true
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return runCatching {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            }.onFailure { err ->
                Log.w(TAG, "MediaPlayback foreground start failed: ${err.message}")
            }.isSuccess
        }

        return runCatching {
            startForeground(NOTIFICATION_ID, notification)
        }.isSuccess
    }

    companion object {
        private const val TAG = "CameraNodeService"
        private const val CHANNEL_ID = "omniview_camera_node_channel"
        private const val NOTIFICATION_ID = 4409
        const val ACTION_START = "com.example.action.START_CAMERA_NODE"
        const val ACTION_STOP = "com.example.action.STOP_CAMERA_NODE"
        const val EXTRA_SKIP_AUTO_START = "skip_auto_start"

        fun start(context: Context, skipAutoStart: Boolean = false) {
            runCatching {
                val intent = Intent(context, CameraNodeService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_SKIP_AUTO_START, skipAutoStart)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, CameraNodeService::class.java))
            }
        }
    }
}
