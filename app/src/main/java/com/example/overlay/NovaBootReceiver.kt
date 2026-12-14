package com.example.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.model.NovaSettingsRepository
import com.example.model.novaDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Restores Nova Island after device restart ONLY when "Start after restart" is enabled,
 * the master switch is on, and the required permission is still granted.
 */
class NovaBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            try {
                val settings = NovaSettingsRepository(appCtx.novaDataStore).settingsFlow.first()
                if (!settings.bootStart || !settings.enabled) {
                    OverlayCoordinator.suppressAfterBoot(appCtx)
                    return@launch
                }
                OverlayCoordinator.clearBootSuppression()
                LiveIslandEngine.updateSettings(settings)
                when {
                    NovaAccessibilityService.isConnected -> {
                        OverlayCoordinator.sync(appCtx, settings)
                    }
                    NovaPermissions.isOverlayGranted(appCtx) -> {
                        LiveIslandEngine.startMonitoring(appCtx)
                        OverlayCoordinator.startForegroundOverlayService(appCtx)
                    }
                }
            } catch (_: Throwable) {
                // Never crash on boot if system restricts background starts or permissions changed
            } finally {
                pendingResult.finish()
            }
        }
    }
}
