package com.example.overlay

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.model.NovaSettings
import com.example.model.NovaSettingsRepository
import com.example.model.novaDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Coordinates the two overlay modes (Accessibility overlay vs Foreground Service app-overlay).
 * Guarantees NEVER showing both windows at the same time, and cleanly stops all services
 * when the master switch is off or permissions are revoked.
 */
object OverlayCoordinator {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _isRealOverlayActive = MutableStateFlow(false)
    val isRealOverlayActive: StateFlow<Boolean> = _isRealOverlayActive.asStateFlow()

    private val _activeMode = MutableStateFlow("none") // "accessibility" | "app_overlay" | "none"
    val activeMode: StateFlow<String> = _activeMode.asStateFlow()

    @Volatile
    private var suppressedAfterBoot: Boolean = false

    @Volatile
    private var lastAppContext: Context? = null

    fun suppressAfterBoot(context: Context) {
        val appCtx = context.applicationContext
        lastAppContext = appCtx
        suppressedAfterBoot = true
        NovaAccessibilityService.instance?.detachOverlay()
        stopForegroundOverlayService(appCtx)
        LiveIslandEngine.stopMonitoring()
        reportOverlayState("none", false, appCtx)
    }

    fun clearBootSuppression() {
        suppressedAfterBoot = false
    }

    fun reportOverlayState(mode: String, active: Boolean, context: Context? = null) {
        if (context != null) lastAppContext = context.applicationContext
        _activeMode.value = if (active) mode else "none"
        _isRealOverlayActive.value = active
        val ctx = lastAppContext
        if (ctx != null) {
            if (active) {
                HeadsUpSuppressionController.sync(ctx)
            } else {
                HeadsUpSuppressionController.restoreIfSuppressed(ctx)
            }
        }
    }

    fun pushSettings(context: Context, settings: NovaSettings) {
        lastAppContext = context.applicationContext
        LiveIslandEngine.updateSettings(settings)
        sync(context, settingsOverride = settings)
        HeadsUpSuppressionController.sync(context)
    }

    fun sync(context: Context, settingsOverride: NovaSettings? = null) {
        val appCtx = context.applicationContext
        lastAppContext = appCtx
        if (settingsOverride != null) {
            applySync(appCtx, settingsOverride)
        } else {
            scope.launch {
                val settings = try {
                    NovaSettingsRepository(appCtx.novaDataStore).settingsFlow.first()
                } catch (_: Throwable) {
                    LiveIslandEngine.state.value.settings
                }
                LiveIslandEngine.updateSettings(settings, fromDataStore = true)
                applySync(appCtx, LiveIslandEngine.state.value.settings)
            }
        }
    }

    private fun applySync(context: Context, settings: NovaSettings) {
        val accessSvc = NovaAccessibilityService.instance
        if (!settings.enabled || suppressedAfterBoot) {
            // Master switch off (or suppressed after boot with bootStart=false): remove window and stop service completely
            accessSvc?.detachOverlay()
            stopForegroundOverlayService(context)
            LiveIslandEngine.stopMonitoring()
            reportOverlayState("none", false)
            return
        }

        // Priority 1: Accessibility overlay if service is connected (never show both)
        if (accessSvc != null && NovaAccessibilityService.isConnected) {
            stopForegroundOverlayService(context)
            LiveIslandEngine.startMonitoring(context)
            val ok = accessSvc.attachOverlay()
            reportOverlayState("accessibility", ok)
            return
        }

        // Priority 2: Foreground service with TYPE_APPLICATION_OVERLAY if overlay permission is granted
        if (NovaPermissions.isOverlayGranted(context)) {
            LiveIslandEngine.startMonitoring(context)
            startForegroundOverlayService(context)
            return
        }

        // Neither permission granted: cleanly ensure stopped without crashing
        stopForegroundOverlayService(context)
        LiveIslandEngine.stopMonitoring()
        reportOverlayState("none", false)
    }

    fun startForegroundOverlayService(context: Context) {
        val intent = Intent(context, NovaOverlayService::class.java).apply {
            action = NovaOverlayService.ACTION_START
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (_: Throwable) {
            try {
                context.startService(intent)
            } catch (_: Throwable) {
                // Gracefully avoid crashing if background start is restricted by OEM/OS
                reportOverlayState("none", false)
            }
        }
    }

    fun stopForegroundOverlayService(context: Context) {
        try {
            context.stopService(Intent(context, NovaOverlayService::class.java))
        } catch (_: Throwable) {
        }
        if (_activeMode.value == "app_overlay") {
            reportOverlayState("none", false)
        }
    }
}
