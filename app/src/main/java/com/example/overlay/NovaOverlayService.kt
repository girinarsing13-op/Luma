package com.example.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.NovaSettingsRepository
import com.example.model.novaDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service (specialUse) that hosts the Nova Island overlay using
 * TYPE_APPLICATION_OVERLAY.
 *
 * On Android 15+, background starts relying on SYSTEM_ALERT_WINDOW require the
 * overlay window to be visible BEFORE calling startForeground().
 */
class NovaOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var settingsJob: Job? = null
    private var controller: OverlayWindowController? = null
    private var isForegroundStarted = false
    private var unlockReceiverRegistered = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) {
                LiveIslandEngine.onUserPresent(context)
            }
            if (intent.action == Intent.ACTION_USER_PRESENT || intent.action == Intent.ACTION_SCREEN_OFF) {
                HeadsUpSuppressionController.sync(context)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureQuietChannel()
        controller = OverlayWindowController(this, isAccessibilityOverlay = false)
        registerUnlockReceiver()
    }

    private fun registerUnlockReceiver() {
        if (unlockReceiverRegistered) return
        try {
            ContextCompat.registerReceiver(
                this,
                unlockReceiver,
                IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_SCREEN_OFF) },
                ContextCompat.RECEIVER_EXPORTED
            )
            unlockReceiverRegistered = true
        } catch (_: Throwable) {
        }
    }

    private fun unregisterUnlockReceiver() {
        if (!unlockReceiverRegistered) return
        try {
            unregisterReceiver(unlockReceiver)
        } catch (_: Throwable) {
        }
        unlockReceiverRegistered = false
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Never show both overlays when the optional Accessibility overlay is active.
        if (NovaAccessibilityService.isConnected) {
            stopAndCleanup()
            return START_NOT_STICKY
        }

        // Never crash if overlay permission was revoked.
        if (!NovaPermissions.isOverlayGranted(this)) {
            stopAndCleanup()
            return START_NOT_STICKY
        }

        // CRITICAL (Android 15+): Attach and show the TYPE_APPLICATION_OVERLAY window FIRST
        // before promoting to a foreground service.
        val ctrl = controller ?: OverlayWindowController(this, isAccessibilityOverlay = false).also {
            controller = it
        }
        val attached = ctrl.attach()
        if (!attached) {
            stopAndCleanup()
            return START_NOT_STICKY
        }

        if (!isForegroundStarted) {
            val fgOk = promoteToForeground()
            if (!fgOk) {
                stopAndCleanup()
                return START_NOT_STICKY
            }
            isForegroundStarted = true
        }

        OverlayCoordinator.reportOverlayState("app_overlay", true, this)
        LiveIslandEngine.startMonitoring(this)
        observeSettings()

        return START_STICKY
    }

    private fun observeSettings() {
        if (settingsJob?.isActive == true) return
        settingsJob = scope.launch {
            NovaSettingsRepository(novaDataStore).settingsFlow.collectLatest { settings ->
                LiveIslandEngine.updateSettings(settings, fromDataStore = true)
                val authoritative = LiveIslandEngine.state.value.settings
                if (!authoritative.enabled ||
                    NovaAccessibilityService.isConnected ||
                    !NovaPermissions.isOverlayGranted(this@NovaOverlayService)
                ) {
                    stopAndCleanup()
                }
            }
        }
    }

    private fun promoteToForeground(): Boolean {
        return try {
            val notification = buildQuietNotification()
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIF_ID, notification, fgsType)
            true
        } catch (_: Throwable) {
            // Gracefully handle ForegroundServiceStartNotAllowedException / SecurityException
            false
        }
    }

    private fun ensureQuietChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.overlay_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                    enableLights(false)
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_SECRET
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildQuietNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pending = PendingIntent.getActivity(this, 0, openIntent, piFlags)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.overlay_notif_title))
            .setContentText(getString(R.string.overlay_notif_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setContentIntent(pending)
            .build()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.onConfigurationChanged(newConfig)
    }

    private fun stopAndCleanup() {
        settingsJob?.cancel()
        settingsJob = null
        controller?.detach()
        if (isForegroundStarted) {
            try {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            } catch (_: Throwable) {
            }
            isForegroundStarted = false
        }
        if (OverlayCoordinator.activeMode.value == "app_overlay") {
            OverlayCoordinator.reportOverlayState("app_overlay", false, this)
        } else {
            HeadsUpSuppressionController.sync(this)
        }
        stopSelf()
    }

    override fun onDestroy() {
        unregisterUnlockReceiver()
        settingsJob?.cancel()
        settingsJob = null
        controller?.detach()
        controller = null
        isForegroundStarted = false
        if (OverlayCoordinator.activeMode.value == "app_overlay") {
            OverlayCoordinator.reportOverlayState("app_overlay", false, this)
        } else {
            HeadsUpSuppressionController.sync(this)
        }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.overlay.START"
        private const val CHANNEL_ID = "nova_island_service"
        private const val NOTIF_ID = 1001
    }
}
