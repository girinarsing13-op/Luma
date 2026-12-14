package com.example.overlay

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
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
 * Optional Accessibility overlay service used ONLY to draw the Nova Island pill
 * above the status bar / camera cutout (TYPE_ACCESSIBILITY_OVERLAY).
 *
 * Strictly privacy-preserving:
 * - Declared with canRetrieveWindowContent="false"
 * - Not declared as isAccessibilityTool
 * - Requests no accessibility events and never reads or controls screen content.
 */
class NovaAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var settingsJob: Job? = null
    private var controller: OverlayWindowController? = null
    private var unlockReceiverRegistered = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) {
                LiveIslandEngine.onUserPresent(context)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        isConnected = true
        controller = OverlayWindowController(this, isAccessibilityOverlay = true)
        registerUnlockReceiver()

        settingsJob?.cancel()
        settingsJob = scope.launch {
            NovaSettingsRepository(novaDataStore).settingsFlow.collectLatest { settings ->
                // Pushes settings and ensures NovaOverlayService is stopped so never both are shown.
                OverlayCoordinator.pushSettings(this@NovaAccessibilityService, settings)
            }
        }
    }

    private fun registerUnlockReceiver() {
        if (unlockReceiverRegistered) return
        try {
            ContextCompat.registerReceiver(
                this,
                unlockReceiver,
                IntentFilter(Intent.ACTION_USER_PRESENT),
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

    fun attachOverlay(): Boolean {
        val ctrl = controller ?: OverlayWindowController(this, isAccessibilityOverlay = true).also {
            controller = it
        }
        return ctrl.attach()
    }

    fun detachOverlay() {
        controller?.detach()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally empty: Nova Island never reads or inspects screen content.
    }

    override fun onInterrupt() {
        // Intentionally empty.
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.onConfigurationChanged(newConfig)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        tearDown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        tearDown()
        scope.cancel()
        super.onDestroy()
    }

    private fun tearDown() {
        unregisterUnlockReceiver()
        settingsJob?.cancel()
        settingsJob = null
        controller?.detach()
        controller = null
        if (instance === this) {
            instance = null
        }
        isConnected = false
        OverlayCoordinator.reportOverlayState("accessibility", false, applicationContext)
        // If overlay permission is still granted and master switch is on, fall back cleanly to app-overlay
        OverlayCoordinator.sync(applicationContext)
    }

    companion object {
        @Volatile
        var instance: NovaAccessibilityService? = null
            private set

        @Volatile
        var isConnected: Boolean = false
            private set
    }
}
