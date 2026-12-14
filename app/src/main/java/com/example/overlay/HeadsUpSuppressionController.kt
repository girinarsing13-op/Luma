package com.example.overlay

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.UserHandle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class HeadsUpSuppressionState(
    val hasGrant: Boolean = false, // true when the Companion link exists
    val switchEnabled: Boolean = false,
    val islandRunning: Boolean = false,
    val listenerConnected: Boolean = false,
    val suppressedByNova: Boolean = false,
    val lastError: String? = null,
    val loweredCount: Int = 0,
    val needsReconnect: Boolean = false
) {
    fun systemValueLabel(): String = if (suppressedByNova) "pop-ups hidden for $loweredCount categories" else "normal"
}

/**
 * "Hide system pop-ups" (only island pop-ups), per app and per category.
 *
 * Instead of one global Android setting, Nova lowers the notification CATEGORY of the apps the person allowed from
 * "pops on screen" (importance HIGH) to "default" (sound stays, no pop-up). The notification still arrives, so the island
 * shows it. This needs the optional Companion link ([CompanionAccess]).
 *
 * Optionally, when "Also hide the call pop-up" is enabled, Nova also lowers incoming-call categories ONLY while the
 * phone is awake and unlocked, and puts them back immediately when the screen turns off or locks so Android's
 * lock-screen incoming call screen always works normally.
 *
 * Safety rules:
 * - Off by default. Never touches apps the person did not allow for message pop-ups.
 * - Call categories are only touched when the separate call toggle is on AND the phone is awake and unlocked.
 * - The original importance of every changed category is saved BEFORE it is changed.
 * - Everything is put back when: the switch turns off, the island stops, the app is closed from recents, the app crashes
 *   (best effort), or the person taps "Restore now". If Android cannot restore right away (listener not connected), the
 *   saved list is kept and restored the next time the listener connects.
 */
object HeadsUpSuppressionController {
    private const val TAG = "NovaHeadsUp"
    private const val PREFS_NAME = "nova_popup_hider"
    private const val CH_PREFIX = "ch|"
    private const val CALL_PREFIX = "cl|"
    private const val REMIND_CHANNEL = "nova_reconnect_reminder"
    private const val REMIND_EVERY_MS = 6 * 60 * 60 * 1000L
    private val CALL_NAME_HINT = Regex("incoming|ringing")

    private val _state = MutableStateFlow(HeadsUpSuppressionState())
    val state: StateFlow<HeadsUpSuppressionState> = _state.asStateFlow()

    @Volatile private var crashHooked = false

    @Synchronized
    fun sync(context: Context, overrideSwitchEnabled: Boolean? = null) {
        val appCtx = context.applicationContext
        val settings = LiveIslandEngine.state.value.settings
        val msgSwitchOn = overrideSwitchEnabled ?: settings.onlyIslandPopups
        val callSwitchOn = if (overrideSwitchEnabled == false) false else settings.hideCallPopup
        val associated = CompanionAccess.isAssociated(appCtx)
        val islandRunning = settings.enabled && OverlayCoordinator.isRealOverlayActive.value
        val listener = NovaNotificationListenerService.instance
        val listenerConnected = NovaNotificationListenerService.isConnected && listener != null

        val baseReady = associated && islandRunning && listenerConnected
        val lowerMessages = msgSwitchOn && baseReady
        val lowerCalls = callSwitchOn && baseReady && isUnlockedNow(appCtx)

        var err: String? = null
        if (lowerMessages || lowerCalls) {
            installCrashRestore(appCtx)
            err = applyAndTidy(appCtx, listener!!, settings, lowerMessages, lowerCalls)
        } else if (listenerConnected && savedCount(appCtx) > 0) {
            err = restoreAll(appCtx, listener!!)
        }

        val anySwitchOn = msgSwitchOn || callSwitchOn
        val needsReconnect = anySwitchOn && islandRunning && !associated
        if (needsReconnect) maybeRemind(appCtx)
        publish(appCtx, msgSwitchOn, associated, islandRunning, listenerConnected, err, needsReconnect)
    }

    /** Called when the island stops, the switch turns off, or the listener is about to go away. */
    @Synchronized
    fun restoreIfSuppressed(context: Context) {
        val appCtx = context.applicationContext
        val listener = NovaNotificationListenerService.instance
        val connected = NovaNotificationListenerService.isConnected && listener != null
        var err: String? = null
        if (connected && savedCount(appCtx) > 0) err = restoreAll(appCtx, listener!!)
        val settings = LiveIslandEngine.state.value.settings
        publish(
            appCtx,
            settings.onlyIslandPopups,
            CompanionAccess.isAssociated(appCtx),
            settings.enabled && OverlayCoordinator.isRealOverlayActive.value,
            connected,
            err,
            false
        )
    }

    // ---- internals ----

    private fun isUnlockedNow(ctx: Context): Boolean {
        val pm = ctx.getSystemService(PowerManager::class.java) ?: return false
        val km = ctx.getSystemService(KeyguardManager::class.java) ?: return false
        return pm.isInteractive && !km.isKeyguardLocked
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun savedMsgKeys(ctx: Context): List<String> = prefs(ctx).all.keys.filter { it.startsWith(CH_PREFIX) }

    private fun savedCallKeys(ctx: Context): List<String> = prefs(ctx).all.keys.filter { it.startsWith(CALL_PREFIX) }

    private fun savedKeys(ctx: Context): List<String> =
        prefs(ctx).all.keys.filter { it.startsWith(CH_PREFIX) || it.startsWith(CALL_PREFIX) }

    private fun savedCount(ctx: Context): Int = savedKeys(ctx).size

    private fun publish(
        ctx: Context, switchOn: Boolean, associated: Boolean, islandRunning: Boolean,
        listenerConnected: Boolean, err: String?, needsReconnect: Boolean
    ) {
        val n = savedCount(ctx)
        _state.value = HeadsUpSuppressionState(
            hasGrant = associated,
            switchEnabled = switchOn,
            islandRunning = islandRunning,
            listenerConnected = listenerConnected,
            suppressedByNova = n > 0,
            lastError = err,
            loweredCount = n,
            needsReconnect = needsReconnect
        )
    }

    private fun applyAndTidy(
        ctx: Context,
        l: NovaNotificationListenerService,
        s: com.example.model.NovaSettings,
        lowerMessages: Boolean,
        lowerCalls: Boolean
    ): String? {
        if (Build.VERSION.SDK_INT < 26) return null
        var err: String? = null
        val user = Process.myUserHandle()

        // 1) Normal app notification categories (CH_PREFIX)
        if (!lowerMessages) {
            for (key in savedMsgKeys(ctx)) {
                restoreOne(ctx, l, key)?.let { err = it }
            }
        } else {
            // Put back categories of apps the person no longer allows
            for (key in savedMsgKeys(ctx)) {
                val (pkg, _) = parseKey(key) ?: continue
                if (!s.isPackageAllowed(pkg)) {
                    restoreOne(ctx, l, key)?.let { err = it }
                }
            }
            // Lower categories that still pop on screen (never call categories here, never Nova itself)
            for (c in ChannelPopupTracker.channels.value) {
                if (!s.isPackageAllowed(c.packageName) || c.isCallChannel || !c.canPopOnScreen) continue
                if (c.packageName == ctx.packageName) continue
                val key = CH_PREFIX + c.packageName + "|" + c.channelId
                lowerChannel(ctx, l, user, key, c.packageName, c.channelId)?.let { err = it }
            }
        }

        // 2) Incoming-call categories (CALL_PREFIX) — ONLY while awake and unlocked
        if (!lowerCalls) {
            for (key in savedCallKeys(ctx)) {
                restoreOne(ctx, l, key)?.let { err = it }
            }
        } else {
            for (c in ChannelPopupTracker.channels.value) {
                if (!c.isCallChannel || !c.canPopOnScreen) continue
                if (c.packageName == ctx.packageName) continue
                val hintText = "${c.channelId} ${c.channelName}".lowercase()
                if (!CALL_NAME_HINT.containsMatchIn(hintText)) continue
                val key = CALL_PREFIX + c.packageName + "|" + c.channelId
                lowerChannel(ctx, l, user, key, c.packageName, c.channelId)?.let { err = it }
            }
        }

        return err
    }

    private fun lowerChannel(
        ctx: Context,
        l: NovaNotificationListenerService,
        user: UserHandle,
        key: String,
        pkg: String,
        channelId: String
    ): String? {
        if (Build.VERSION.SDK_INT < 26) return null
        val p = prefs(ctx)
        if (p.contains(key)) return null
        return try {
            val real = l.getNotificationChannels(pkg, user)?.firstOrNull { it.id == channelId } ?: return null
            if (real.importance < NotificationManager.IMPORTANCE_HIGH) return null
            // save the original FIRST
            p.edit().putInt(key, real.importance).commit()
            real.importance = NotificationManager.IMPORTANCE_DEFAULT
            l.updateNotificationChannel(pkg, user, real)
            null
        } catch (e: SecurityException) {
            p.edit().remove(key).commit()
            LumaLog.w(TAG, "updateNotificationChannel refused: ${e.message}")
            "Android refused. The Companion link is missing or was removed."
        } catch (t: Throwable) {
            p.edit().remove(key).commit()
            val msg = t.message ?: t.javaClass.simpleName
            LumaLog.w(TAG, "lower failed: $msg")
            msg
        }
    }

    private fun restoreAll(ctx: Context, l: NovaNotificationListenerService): String? {
        var err: String? = null
        for (key in savedKeys(ctx)) {
            restoreOne(ctx, l, key)?.let { err = it }
        }
        return err
    }

    /** Returns an error text, or null when restored (the saved entry is only removed after success). */
    private fun restoreOne(ctx: Context, l: NovaNotificationListenerService, key: String): String? {
        if (Build.VERSION.SDK_INT < 26) return null
        val p = prefs(ctx)
        val (pkg, id) = parseKey(key) ?: run { p.edit().remove(key).commit(); return null }
        val original = p.getInt(key, NotificationManager.IMPORTANCE_HIGH)
        return try {
            val real = l.getNotificationChannels(pkg, Process.myUserHandle())?.firstOrNull { it.id == id }
            if (real != null && real.importance != original) {
                real.importance = original
                l.updateNotificationChannel(pkg, Process.myUserHandle(), real)
            }
            // channel gone (app removed) or restored: forget it
            p.edit().remove(key).commit()
            null
        } catch (e: SecurityException) {
            "Could not restore $pkg. Reconnect the Companion link, or set it back in Android settings."
        } catch (t: Throwable) {
            t.message ?: t.javaClass.simpleName
        }
    }

    private fun parseKey(key: String): Pair<String, String>? {
        val rest = when {
            key.startsWith(CH_PREFIX) -> key.removePrefix(CH_PREFIX)
            key.startsWith(CALL_PREFIX) -> key.removePrefix(CALL_PREFIX)
            else -> return null
        }
        val i = rest.indexOf('|')
        if (i <= 0 || i == rest.length - 1) return null
        return rest.substring(0, i) to rest.substring(i + 1)
    }

    /** Best effort: if Nova crashes, try to put everything back before the process dies. */
    private fun installCrashRestore(ctx: Context) {
        if (crashHooked) return
        crashHooked = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { restoreIfSuppressed(ctx) } catch (_: Throwable) {}
            previous?.uncaughtException(t, e)
        }
    }

    /** Pop-up style reminder (a normal notification from Nova) when the switch is on but the link is gone. */
    private fun maybeRemind(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        if (now - p.getLong("reminded_ms", 0L) < REMIND_EVERY_MS) return
        p.edit().putLong("reminded_ms", now).apply()
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(REMIND_CHANNEL, "Reconnect reminders", NotificationManager.IMPORTANCE_DEFAULT)
            )
            val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: return
            val pi = PendingIntent.getActivity(ctx, 7701, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val icon = ctx.applicationInfo.icon.takeIf { it != 0 } ?: android.R.drawable.ic_dialog_info
            val n = Notification.Builder(ctx, REMIND_CHANNEL)
                .setSmallIcon(icon)
                .setContentTitle("Reconnect LUMA")
                .setContentText("\"Hide system pop-ups\" is on but the Wi-Fi link is gone. Tap to set it up again.")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            nm.notify(7701, n)
        } catch (_: Throwable) {
        }
    }
}
