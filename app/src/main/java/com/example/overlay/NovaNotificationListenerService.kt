package com.example.overlay

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.os.BundleCompat
import com.example.model.ActivityKind
import com.example.model.NotifBehaviour
import com.example.state.ActivityData
import kotlin.math.max

/**
 * NotificationListenerService for Stage 3 Part B:
 * - Messages (with free-form RemoteInput replies and contentIntent)
 * - Incoming & Ongoing calls (CATEGORY_CALL / CallStyle + optional telephony state)
 * - Missed calls (CATEGORY_MISSED_CALL with notification-provided actions only)
 * - Bridges MediaSessionManager via this listener component for real Music playback
 *
 * Strictly in-memory: never persists notification or message content to disk.
 */
class NovaNotificationListenerService : NotificationListenerService() {

    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        @Volatile
        var instance: NovaNotificationListenerService? = null
            private set
    }

    private val notifSignatures = HashMap<String, String>()
    private var activeCallKey: String? = null
    private var activeCallKind: ActivityKind? = null
    private var activeCallStartWallMs: Long = 0L
    private var activeCallStartElapsedMs: Long = 0L

    // Real Clock Timer tracking (strictly in RAM)
    private var activeTimerKey: String? = null
    private var activeTimerPkg: String? = null
    private var activeTimerEndWallMs: Long = 0L
    private var activeTimerTotalLenSec: Float = 0f
    private var activeTimerPausedLeftSec: Float = -1f
    private var activeTimerRunning: Boolean = false
    private var activeTimerFinishedKey: String? = null
    private var lastTimerReachedZeroElapsedMs: Long = 0L

    // Real Part C tracking (strictly in RAM)
    private var activeStopwatchKey: String? = null
    private var activeStopwatchStartWallMs: Long = 0L
    private var activeStopwatchPausedSec: Float = -1f
    private var activeStopwatchRunning: Boolean = false

    private var activeAlarmKey: String? = null

    private var activeDownloadKey: String? = null
    private var activeDownloadPkg: String? = null
    private var activeDownloadTitle: String? = null
    private var activeDownloadLastFrac: Float = 0f
    private var activeDownloadIndeterminate: Boolean = false
    private var activeDownloadCompletedKey: String? = null
    private var lastDownloadHighProgressPkg: String? = null
    private var lastDownloadHighProgressElapsedMs: Long = 0L

    private var activeDeliveryKey: String? = null
    private var activeRideKey: String? = null
    private var activeFlightKey: String? = null
    private var activeTransitKey: String? = null
    private var activeTransferKey: String? = null
    private var activeNavKey: String? = null
    private var activeHotspotNotifKey: String? = null
    private var activeScoreKey: String? = null
    private val activeScoreKeys = LinkedHashSet<String>()
    private val seenScoreEventSigs = LinkedHashSet<String>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        instance = this
        MediaSessionTracker.start(this)
        rebuildFromActiveNotifications(initialConnect = true)
        HeadsUpSuppressionController.sync(this)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected = false
        if (instance === this) instance = null
        HeadsUpSuppressionController.restoreIfSuppressed(this)
        notifSignatures.clear()
        activeCallKey = null
        activeCallKind = null
        activeCallStartWallMs = 0L
        activeCallStartElapsedMs = 0L
        clearTimerTrackingOnly()
        clearPartCTrackingOnly()
        activeHotspotNotifKey = null
        activeScoreKey = null
        seenScoreEventSigs.clear()
        NetworkAndHotspotMonitor.onNotificationListenerDisconnected()
        MediaSessionTracker.stop()
        RealActionStore.clearAllNotificationBacked()
        LiveIslandEngine.clearNotificationBackedActivities()
        try {
            requestRebind(ComponentName(this, NovaNotificationListenerService::class.java))
        } catch (_: Throwable) {
        }
    }

    override fun onDestroy() {
        isConnected = false
        if (instance === this) instance = null
        HeadsUpSuppressionController.restoreIfSuppressed(this)
        MediaSessionTracker.stop()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        handlePosted(sbn, isRebuild = false)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            handleRemoved(sbn, -1)
        }
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification?,
        rankingMap: RankingMap?,
        reason: Int
    ) {
        if (sbn == null) return
        handleRemoved(sbn, reason)
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) {
        super.onNotificationRankingUpdate(rankingMap)
        refreshObservedChannels(rankingMap)
    }

    fun refreshObservedChannels(rankingMap: RankingMap? = null) {
        if (!isConnected) return
        val active = try { activeNotifications } catch (_: Throwable) { null }
        val map = rankingMap ?: try { currentRanking } catch (_: Throwable) { null }
        ChannelPopupTracker.refreshFromSystem(
            context = this,
            activeNotifications = active,
            rankingMap = map,
            tryReadSystemChannels = { pkg ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    try {
                        getNotificationChannels(pkg, Process.myUserHandle())
                    } catch (_: Throwable) {
                        null
                    }
                } else null
            }
        )
    }

    fun onSettingsOrEngineUpdated() {
        if (!isConnected) return
        MediaSessionTracker.refresh()
        rebuildFromActiveNotifications(initialConnect = true)
    }

    fun onTelephonyCallStateChanged(callState: Int) {
        if (!isConnected) return
        when (callState) {
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (activeCallStartElapsedMs == 0L) {
                    activeCallStartElapsedMs = SystemClock.elapsedRealtime()
                }
                rebuildFromActiveNotifications(initialConnect = false)
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                // If telephony returned to IDLE, ensure any ended call notification is rechecked/cleared
                val currentActive = try { activeNotifications } catch (_: Throwable) { null }
                val stillHasCall = currentActive?.any {
                    isCallNotification(it.notification) &&
                        LiveIslandEngine.state.value.settings.isPackageAllowed(it.packageName)
                } == true
                if (!stillHasCall) {
                    clearCallActivities()
                } else {
                    rebuildFromActiveNotifications(initialConnect = false)
                }
            }
            TelephonyManager.CALL_STATE_RINGING -> {
                rebuildFromActiveNotifications(initialConnect = false)
            }
        }
    }

    private fun rebuildFromActiveNotifications(initialConnect: Boolean) {
        val list = try {
            activeNotifications?.toList().orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        refreshObservedChannels()

        // First clear stale notification-backed items that are no longer active or no longer allowed
        val settings = LiveIslandEngine.state.value.settings
        val activeKeys = list.map { it.key }.toSet()

        if (activeCallKey != null && !activeKeys.contains(activeCallKey)) {
            clearCallActivities()
        }

        val currentNotif = RealActionStore.notif
        val currentNotifKey = currentNotif?.sbnKey
        val activeNotifData = LiveIslandEngine.state.value.activities[ActivityKind.NOTIF]
        val activeNotifPkg = currentNotif?.packageName ?: activeNotifData?.realNotifPackage
        if (currentNotifKey != null) {
            if (!settings.isActivityEnabled("notifications") ||
                (activeNotifPkg != null && !settings.isPackageAllowed(activeNotifPkg))
            ) {
                RealActionStore.removeNotif(currentNotifKey)
                LiveIslandEngine.removeBySource(ActivityKind.NOTIF, "notif:$currentNotifKey")
            } else if (!activeKeys.contains(currentNotifKey)) {
                // App removed/replaced the notification while our banner is still visible ->
                // keep the pop-up for its full duration and disable dead buttons.
                RealActionStore.removeNotif(currentNotifKey)
                LiveIslandEngine.markRealNotificationRemoved("notif:$currentNotifKey")
            }
        }

        val currentMissedKey = RealActionStore.missedCall?.sbnKey
        if (currentMissedKey != null && (!activeKeys.contains(currentMissedKey) || !settings.isActivityEnabled("missed"))) {
            RealActionStore.missedCall = null
            LiveIslandEngine.removeBySource(ActivityKind.MISSED, "missed:$currentMissedKey")
        }

        val currentTimerKey = activeTimerKey
        if (currentTimerKey != null && (!activeKeys.contains(currentTimerKey) || !settings.isActivityEnabled("timer"))) {
            clearTimerActivities()
        }
        val finishedTimerKey = activeTimerFinishedKey
        if (finishedTimerKey != null && (!activeKeys.contains(finishedTimerKey) || !settings.isActivityEnabled("timer"))) {
            activeTimerFinishedKey = null
            LiveIslandEngine.removeBySource(ActivityKind.TIMERDONE)
        }
        if (activeStopwatchKey != null && (!activeKeys.contains(activeStopwatchKey) || !settings.isActivityEnabled("stopwatch"))) {
            clearStopwatchActivity()
        }
        if (activeAlarmKey != null && (!activeKeys.contains(activeAlarmKey) || !settings.isActivityEnabled("alarm"))) {
            clearAlarmActivity()
        }
        if (activeDownloadKey != null && (!activeKeys.contains(activeDownloadKey) || !settings.isActivityEnabled("download"))) {
            clearDownloadActivity()
        }
        if (DeliveryTracker.activeOrderCount() > 0) {
            if (!settings.isActivityEnabled("delivery")) {
                clearDeliveryActivity()
            } else {
                DeliveryTracker.retainOnlyKeys(activeKeys, SystemClock.elapsedRealtime())
                val remaining = DeliveryTracker.pruneForSettings(settings, SystemClock.elapsedRealtime())
                publishDeliveryPrimary(remaining, isRebuild = true, isNew = false)
            }
        }
        if (activeRideKey != null && (!activeKeys.contains(activeRideKey) || !settings.isActivityEnabled("ride"))) {
            clearRideActivity()
        }
        if (activeFlightKey != null && (!activeKeys.contains(activeFlightKey) || !settings.isActivityEnabled("flight"))) {
            clearFlightActivity()
        }
        if (activeTransitKey != null && (!activeKeys.contains(activeTransitKey) || !settings.isActivityEnabled("transit"))) {
            clearTransitActivity()
        }
        if (activeTransferKey != null && (!activeKeys.contains(activeTransferKey) || !settings.isActivityEnabled("transfer"))) {
            clearTransferActivity()
        }
        if (activeNavKey != null && (!activeKeys.contains(activeNavKey) || !settings.isActivityEnabled("navigation"))) {
            clearNavigationActivity()
        }
        if (activeScoreKey != null && !settings.isActivityEnabled("sports")) {
            clearLiveScoreActivity()
        } else if (activeScoreKeys.isNotEmpty()) {
            val stale = activeScoreKeys.filter { !activeKeys.contains(it) }
            stale.forEach { k ->
                activeScoreKeys.remove(k)
                LiveIslandEngine.removeLiveScoreMatch(k)
            }
            if (activeScoreKeys.isEmpty()) activeScoreKey = null
        }

        // Rebuild calls, timers, and Part C ongoing activities (do not flash historical messages on initial connect)
        var foundCall = false
        var foundTimer = false
        var foundStopwatch = false
        var foundAlarm = false
        var foundDownload = false
        var foundRide = false
        var foundFlight = false
        var foundTransit = false
        var foundTransfer = false
        var foundDelivery = false
        var foundNav = false
        var foundHotspot = false
        var foundScore = false
        for (sbn in list) {
            if (sbn.packageName == packageName) continue
            InstalledAppsLoader.recordSeenPackage(sbn.packageName)
            if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue

            val n = sbn.notification ?: continue
            if (settings.enabled && settings.isActivityEnabled("hotspot")) {
                val parsedHs = NetworkAndHotspotMonitor.parseHotspotNotification(sbn, n)
                if (parsedHs != null) {
                    foundHotspot = true
                    activeHotspotNotifKey = sbn.key
                    NetworkAndHotspotMonitor.onSystemHotspotNotification(
                        sbnKey = sbn.key,
                        parsed = parsedHs,
                        contentIntent = n.contentIntent,
                        isRebuild = initialConnect
                    )
                    continue
                }
            }
            if (!settings.isPackageAllowed(sbn.packageName)) {
                if (tryHandleDeliveryNotification(sbn, n, isRebuild = initialConnect)) {
                    foundDelivery = DeliveryTracker.activeOrderCount() > 0
                }
                continue
            }
            if (isMediaNotification(sbn, n)) continue
            if (isCallNotification(n)) {
                foundCall = true
                handleCallNotification(sbn, isRebuild = initialConnect)
                continue
            }
            when (n.category) {
                Notification.CATEGORY_MISSED_CALL -> {
                    if (!initialConnect) {
                        handleMissedCallNotification(sbn)
                    }
                }
                else -> {
                    when {
                        tryHandleTimerNotification(sbn, n, isRebuild = initialConnect) -> foundTimer = true
                        tryHandleStopwatchNotification(sbn, n, isRebuild = initialConnect) -> foundStopwatch = true
                        tryHandleAlarmNotification(sbn, n, isRebuild = initialConnect) -> foundAlarm = true
                        tryHandleNavigationNotification(sbn, n, isRebuild = initialConnect) -> foundNav = true
                        tryHandleDownloadNotification(sbn, n, isRebuild = initialConnect) -> foundDownload = true
                        tryHandleRideNotification(sbn, n, isRebuild = initialConnect) -> foundRide = true
                        tryHandleFlightNotification(sbn, n, isRebuild = initialConnect) -> foundFlight = true
                        tryHandleTransitNotification(sbn, n, isRebuild = initialConnect) -> foundTransit = true
                        tryHandleTransferNotification(sbn, n, isRebuild = initialConnect) -> foundTransfer = true
                        tryHandleDeliveryNotification(sbn, n, isRebuild = initialConnect) -> {
                            if (DeliveryTracker.activeOrderCount() > 0) foundDelivery = true
                        }
                        tryHandleLiveScoreNotification(sbn, n, isRebuild = initialConnect) -> foundScore = true
                    }
                }
            }
        }
        if (!foundCall) clearCallActivities()
        if (!foundTimer && activeTimerFinishedKey == null) clearTimerActivities()
        if (!foundStopwatch) clearStopwatchActivity()
        if (!foundAlarm) clearAlarmActivity()
        if (!foundDownload && activeDownloadCompletedKey == null) clearDownloadActivity()
        if (!foundRide) clearRideActivity()
        if (!foundFlight) clearFlightActivity()
        if (!foundTransit) clearTransitActivity()
        if (!foundTransfer) clearTransferActivity()
        if (!foundDelivery) clearDeliveryActivity()
        if (!foundNav) clearNavigationActivity()
        if (!foundScore) clearLiveScoreActivity()
        if (!foundHotspot && activeHotspotNotifKey != null) {
            val prevKey = activeHotspotNotifKey!!
            activeHotspotNotifKey = null
            NetworkAndHotspotMonitor.onSystemHotspotNotificationRemoved(prevKey)
        }
    }

    private fun handlePosted(sbn: StatusBarNotification, isRebuild: Boolean) {
        if (sbn.packageName == packageName) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Ignored: LUMA's own notification")
            return
        }
        InstalledAppsLoader.recordSeenPackage(sbn.packageName)

        val n = sbn.notification ?: run {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Ignored: null notification object")
            return
        }
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
            val dropReason = shouldDropGroupSummary(sbn, n)
            if (dropReason != null) {
                if (!isRebuild) NotificationReportStore.recordPosted(sbn, dropReason)
                return
            }
        }

        // Record channel importance via RankingMap so "Stop double pop-ups" lists apps after Nova sees them
        val rankMap = try { currentRanking } catch (_: Throwable) { null }
        ChannelPopupTracker.recordNotification(this, sbn, rankMap)

        val settings = LiveIslandEngine.state.value.settings
        if (!settings.enabled) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Ignored: LUMA master switch is off")
            return
        }
        // System hotspot notifications come from android / SystemUI / tethering stack (not in user's launcher app list)
        if (settings.isActivityEnabled("hotspot")) {
            val parsedHs = NetworkAndHotspotMonitor.parseHotspotNotification(sbn, n)
            if (parsedHs != null) {
                activeHotspotNotifKey = sbn.key
                NetworkAndHotspotMonitor.onSystemHotspotNotification(
                    sbnKey = sbn.key,
                    parsed = parsedHs,
                    contentIntent = n.contentIntent,
                    isRebuild = isRebuild
                )
                if (!isRebuild) {
                    NotificationReportStore.recordPosted(
                        sbn,
                        "Handled: system hotspot notification (devices=${parsedHs.deviceCount ?: "unknown"})"
                    )
                }
                return
            }
        }
        if (!settings.isPackageAllowed(sbn.packageName)) {
            if (n.category != Notification.CATEGORY_PROMO && tryHandleDeliveryNotification(sbn, n, isRebuild)) {
                return
            }
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Ignored: app not allowed in App selection")
            return
        }
        if (n.category == Notification.CATEGORY_PROMO) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Ignored: promotional notification (CATEGORY_PROMO)")
            return
        }

        // Avoid duplicate display for media players handled by MediaSessionManager
        if (isMediaNotification(sbn, n)) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Handled: media notification (delegated to MediaSession)")
            MediaSessionTracker.refresh()
            return
        }

        if (isCallNotification(n)) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Handled: call (${n.category ?: "CallStyle"})")
            handleCallNotification(sbn, isRebuild)
            return
        }
        if (n.category == Notification.CATEGORY_MISSED_CALL) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Handled: missed call (CATEGORY_MISSED_CALL)")
            handleMissedCallNotification(sbn)
            return
        }

        // Part C handlers BEFORE filtering ongoing events
        if (tryHandleTimerNotification(sbn, n, isRebuild)) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Handled: timer")
            return
        }
        if (tryHandleStopwatchNotification(sbn, n, isRebuild)) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Handled: stopwatch")
            return
        }
        if (tryHandleAlarmNotification(sbn, n, isRebuild)) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Handled: alarm")
            return
        }
        if (tryHandleNavigationNotification(sbn, n, isRebuild)) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Handled: navigation")
            return
        }
        if (tryHandleTransferNotification(sbn, n, isRebuild)) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Handled: file transfer")
            return
        }
        if (tryHandleDownloadNotification(sbn, n, isRebuild)) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Handled: download")
            return
        }
        if (tryHandleRideNotification(sbn, n, isRebuild)) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Handled: taxi and ride")
            return
        }
        if (tryHandleFlightNotification(sbn, n, isRebuild)) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Handled: flight")
            return
        }
        if (tryHandleTransitNotification(sbn, n, isRebuild)) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Handled: train and bus")
            return
        }
        if (tryHandleDeliveryNotification(sbn, n, isRebuild)) {
            return
        }
        if (tryHandleLiveScoreNotification(sbn, n, isRebuild)) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Handled: live score")
            return
        }

        // Skip other ongoing / foreground-service / non-message notifications for Messages.
        // Note: We intentionally do NOT filter by channel importance (IMPORTANCE_MIN / IMPORTANCE_LOW /
        // IMPORTANCE_DEFAULT / IMPORTANCE_HIGH) so message banners appear regardless of importance.
        val isOngoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        if (isOngoing) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Ignored: ongoing or foreground-service notification")
            return
        }
        if (n.category == Notification.CATEGORY_ALARM ||
            n.category == Notification.CATEGORY_STOPWATCH ||
            n.category == Notification.CATEGORY_NAVIGATION ||
            n.category == Notification.CATEGORY_PROGRESS ||
            n.category == Notification.CATEGORY_SERVICE ||
            n.category == Notification.CATEGORY_SYSTEM
        ) {
            if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Ignored: category ${n.category} did not match activity handler")
            return
        }

        handleMessageNotification(sbn, n)
    }

    private fun handleRemoved(sbn: StatusBarNotification, reason: Int) {
        NotificationReportStore.recordRemoved(sbn, reason)
        val key = sbn.key
        notifSignatures.remove(key)

        if (activeHotspotNotifKey == key) {
            activeHotspotNotifKey = null
            NetworkAndHotspotMonitor.onSystemHotspotNotificationRemoved(key)
        }
        if (activeCallKey == key) {
            clearCallActivities()
        }
        if (activeTimerKey == key) {
            val nowWall = System.currentTimeMillis()
            val justHitZero = activeTimerRunning &&
                activeTimerEndWallMs > 0L &&
                (activeTimerEndWallMs - nowWall) <= 2_000L
            if (justHitZero) {
                // Countdown reached 0 right as the countdown notification was replaced or finished
                lastTimerReachedZeroElapsedMs = SystemClock.elapsedRealtime()
                val prevTimer = LiveIslandEngine.state.value.activities[ActivityKind.TIMER]
                activeTimerKey = null
                activeTimerRunning = false
                if (prevTimer != null && !LiveIslandEngine.state.value.activities.containsKey(ActivityKind.TIMERDONE)) {
                    LiveIslandEngine.removeBySource(ActivityKind.TIMER, "timer:$key")
                    LiveIslandEngine.upsertActivity(
                        kind = ActivityKind.TIMERDONE,
                        sourceKey = "timer:done:$key",
                        data = ActivityData(
                            timerLen = prevTimer.timerLen,
                            realTimerLabel = prevTimer.realTimerLabel,
                            realTimerHasDuration = prevTimer.realTimerHasDuration,
                            realTimerActions = emptyList(),
                            hasContentIntent = prevTimer.hasContentIntent
                        ),
                        triggerPeek = true
                    )
                }
            } else {
                // Cancelled before reaching 0 -> remove cleanly without completion animation
                clearTimerActivities()
            }
        }
        if (activeTimerFinishedKey == key) {
            activeTimerFinishedKey = null
            if (RealActionStore.timer?.sbnKey == key) RealActionStore.timer = null
            LiveIslandEngine.removeBySource(ActivityKind.TIMERDONE)
        }
        if (activeStopwatchKey == key) {
            clearStopwatchActivity()
        }
        if (activeAlarmKey == key) {
            clearAlarmActivity()
        }
        if (activeDownloadKey == key) {
            // Remember briefly if it had already reached ~100% right before replacement by a "Download complete" notice;
            // otherwise removed early means cancelled -> remove immediately with NO completion animation!
            if (!activeDownloadIndeterminate && activeDownloadLastFrac >= 0.98f) {
                lastDownloadHighProgressPkg = activeDownloadPkg
                lastDownloadHighProgressElapsedMs = SystemClock.elapsedRealtime()
            }
            clearDownloadActivity()
        }
        if (activeDownloadCompletedKey == key) {
            activeDownloadCompletedKey = null
            if (RealActionStore.download?.sbnKey == key) RealActionStore.download = null
            LiveIslandEngine.removeBySource(ActivityKind.DOWNLOAD, "dl:$key")
        }
        if (DeliveryTracker.hasActiveOrder(key) || activeDeliveryKey == key) {
            val nextPrimary = DeliveryTracker.removeOrder(key, SystemClock.elapsedRealtime())
            publishDeliveryPrimary(nextPrimary, isRebuild = false, isNew = false)
        }
        if (activeRideKey == key) {
            clearRideActivity()
        }
        if (activeFlightKey == key) {
            clearFlightActivity()
        }
        if (activeTransitKey == key) {
            clearTransitActivity()
        }
        if (activeTransferKey == key) {
            clearTransferActivity()
        }
        if (activeNavKey == key) {
            clearNavigationActivity()
        }
        if (activeScoreKeys.remove(key) || activeScoreKey == key) {
            if (activeScoreKey == key) activeScoreKey = activeScoreKeys.lastOrNull()
            LiveIslandEngine.removeLiveScoreMatch(key)
        }
        if (RealActionStore.notif?.sbnKey == key) {
            // Do NOT yank the message banner immediately (fixes Snapchat & others removing/replacing after ~1s).
            // Clear stale action handles and mark buttons disabled while the banner stays for its full HTML duration.
            RealActionStore.removeNotif(key)
            LiveIslandEngine.markRealNotificationRemoved("notif:$key")
        }
        if (RealActionStore.missedCall?.sbnKey == key) {
            RealActionStore.missedCall = null
            LiveIslandEngine.removeBySource(ActivityKind.MISSED, "missed:$key")
        }
    }

    // ---- 2. MESSAGES ----

    private fun handleMessageNotification(sbn: StatusBarNotification, n: Notification) {
        val settings = LiveIslandEngine.state.value.settings
        if (!settings.isActivityEnabled("notifications")) {
            NotificationReportStore.recordPosted(sbn, "Ignored: Notifications activity switch is off")
            return
        }
        if (settings.dnd || settings.behaviour == NotifBehaviour.SILENT) {
            NotificationReportStore.recordPosted(sbn, "Ignored: DND or Silent notification mode")
            return
        }

        val extras = n.extras
        val appName = InstalledAppsLoader.getAppLabel(this, sbn.packageName)
        val appIcon = InstalledAppsLoader.getAppIconBitmap(this, sbn.packageName)

        var sender = ""
        var body = ""
        var msgStamp = if (n.`when` > 0L) n.`when` else sbn.postTime
        var latestCompatPerson: androidx.core.app.Person? = null

        val messagingStyle = try {
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        } catch (_: Throwable) {
            null
        }
        if (messagingStyle != null && messagingStyle.messages.isNotEmpty()) {
            val latest = messagingStyle.messages.last()
            latestCompatPerson = latest.person
            val convTitle = messagingStyle.conversationTitle?.toString()?.trim().orEmpty()
            val personName = latest.person?.name?.toString()?.trim().orEmpty()
            val isGroup = messagingStyle.isGroupConversation ||
                (convTitle.isNotEmpty() && personName.isNotEmpty() && convTitle != personName)
            sender = when {
                isGroup && convTitle.isNotEmpty() && personName.isNotEmpty() && convTitle != personName ->
                    "$personName · $convTitle"
                personName.isNotEmpty() -> personName
                convTitle.isNotEmpty() -> convTitle
                else -> extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            }
            body = latest.text?.toString()?.trim().orEmpty()
            if (latest.timestamp > 0L) msgStamp = latest.timestamp
        } else {
            val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                .ifBlank { extras?.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.trim().orEmpty() }
            val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
            val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            val textLine = extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.lastOrNull { !it.isNullOrBlank() }?.toString()?.trim().orEmpty()
            val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
            val summaryText = extras?.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()?.trim().orEmpty()
            val infoText = extras?.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString()?.trim().orEmpty()
            val ticker = n.tickerText?.toString()?.trim().orEmpty()
            sender = title
            body = when {
                bigText.isNotEmpty() -> bigText
                text.isNotEmpty() -> text
                textLine.isNotEmpty() -> textLine
                subText.isNotEmpty() -> subText
                summaryText.isNotEmpty() -> summaryText
                infoText.isNotEmpty() -> infoText
                ticker.isNotEmpty() -> ticker
                else -> ""
            }
            if (sender.isBlank() || body.isBlank()) {
                val rvTexts = extractMessageRemoteViewTexts(n)
                if (sender.isBlank() && rvTexts.isNotEmpty()) sender = rvTexts[0]
                if (body.isBlank() && rvTexts.size >= 2) body = rvTexts[1]
                else if (body.isBlank() && rvTexts.isNotEmpty() && rvTexts[0] != sender) body = rvTexts[0]
            }
        }

        val photoRes = NotificationMediaLoader.loadAttachedPhoto(
            context = this,
            n = n,
            messagingStyle = messagingStyle,
            sourcePkg = sbn.packageName
        )
        val avatarRes = NotificationMediaLoader.loadSenderOrCallerAvatar(
            context = this,
            n = n,
            sourcePkg = sbn.packageName,
            compatPerson = latestCompatPerson,
            messagingStyle = messagingStyle,
            messageDataFallback = photoRes.bitmap
        )

        NotificationMediaLoader.logMediaMetadata(
            kind = "msg",
            pkg = sbn.packageName,
            n = n,
            hasName = sender.isNotBlank(),
            hasText = body.isNotBlank(),
            avatarRes = avatarRes,
            photoRes = photoRes
        )

        if (sender.isBlank() && body.isBlank() && photoRes.bitmap == null) {
            NotificationReportStore.recordPosted(sbn, "Ignored: empty sender, text, and photo")
            return
        }

        // Inspect actions for a free-form RemoteInput.
        // Show ONLY the two fixed chips ("Okay", "I'm busy, will reply later") + Reply button when supported.
        val (replyIntent, remoteInput) = findFreeFormReplyAction(n)
        val hasRemoteReply = replyIntent != null && remoteInput != null
        val quickReplies: List<String> = if (hasRemoteReply) {
            listOf("Okay", "I'm busy, will reply later")
        } else {
            emptyList()
        }

        // Include timestamp so repeated identical messages still trigger banners regardless of channel importance
        val sig = "$sender\u0000$body\u0000${photoRes.bitmap != null}\u0000$msgStamp"
        val prevSig = notifSignatures[sbn.key]
        val isSilentUpdate = prevSig == sig
        notifSignatures[sbn.key] = sig

        val sameDisplayed = RealActionStore.notif?.sbnKey == sbn.key
        val existingState = LiveIslandEngine.state.value
        val existingData = existingState.activities[ActivityKind.NOTIF]
        val isPeekingSamePkg = existingState.peek?.kind == ActivityKind.NOTIF &&
            existingData?.realNotifPackage == sbn.packageName
        val isGroupSummary = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val looksGenericSummary = isGroupSummary ||
            body.matches(Regex("""^\d+\s+(?:new\s+)?(?:messages?|notifications?|snaps?|chats?)$""", RegexOption.IGNORE_CASE))
        // Prevent Snapchat / chat apps from wiping a real peeking message with a generic follow-up summary
        if (isPeekingSamePkg && !sameDisplayed && existingData != null &&
            (!existingData.realSender.isNullOrBlank() || !existingData.realText.isNullOrBlank()) &&
            (looksGenericSummary || (body.isBlank() && !existingData.realText.isNullOrBlank()))
        ) {
            NotificationReportStore.recordPosted(sbn, "Ignored: generic follow-up while real message pop-up is active")
            return
        }

        val samePackageReplacement = existingData != null && existingData.realNotifPackage == sbn.packageName &&
            (existingData.realSender == sender || sender.isBlank())
        val existingCount = if (sameDisplayed && existingData != null) existingData.count else 1

        // Preserve an already-loaded avatar/photo if a rapid follow-up update from the same sender drops its icon
        val resolvedAvatar = avatarRes.bitmap ?: if (sameDisplayed || samePackageReplacement) existingData?.realAvatar else null
        val resolvedPhoto = photoRes.bitmap ?: if (sameDisplayed) existingData?.realMessagePhoto else null

        RealActionStore.putNotif(
            RealNotifHandles(
                sbnKey = sbn.key,
                packageName = sbn.packageName,
                contentIntent = n.contentIntent,
                replyIntent = replyIntent,
                remoteInput = remoteInput,
                clearable = sbn.isClearable
            )
        )

        val data = ActivityData(
            count = existingCount,
            replying = if (sameDisplayed) (existingData?.replying == true) else false,
            draft = if (sameDisplayed) (existingData?.draft ?: "") else "",
            realNotifKey = sbn.key,
            realNotifPackage = sbn.packageName,
            realNotifRemoved = false,
            realAppName = appName,
            realAppIcon = appIcon,
            realAvatar = resolvedAvatar,
            realMessagePhoto = resolvedPhoto,
            realSender = sender.takeIf { it.isNotBlank() } ?: existingData?.takeIf { samePackageReplacement }?.realSender,
            realText = body.takeIf { it.isNotBlank() } ?: existingData?.takeIf { samePackageReplacement }?.realText,
            hasRemoteReply = hasRemoteReply,
            realQuickReplies = quickReplies,
            hasContentIntent = n.contentIntent != null
        )

        NotificationReportStore.recordPosted(
            sbn,
            if (isSilentUpdate) "Handled: message (in-place update)" else "Handled: message (banner)"
        )

        LiveIslandEngine.upsertRealNotification(
            sourceKey = "notif:${sbn.key}",
            data = data,
            triggerPeek = !isSilentUpdate
        )
    }

    private fun shouldDropGroupSummary(sbn: StatusBarNotification, n: Notification): String? {
        val active = try { activeNotifications } catch (_: Throwable) { null }
        val hasChildSibling = active?.any { other ->
            other.key != sbn.key &&
                other.packageName == sbn.packageName &&
                (other.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 &&
                (other.groupKey == sbn.groupKey || (n.group != null && other.notification.group == n.group))
        } == true
        if (hasChildSibling) {
            return "Ignored: group summary (active sibling notification exists)"
        }
        val extras = n.extras
        val hasText = !extras?.getCharSequence(Notification.EXTRA_TITLE).isNullOrBlank() ||
            !extras?.getCharSequence(Notification.EXTRA_TEXT).isNullOrBlank() ||
            !extras?.getCharSequence(Notification.EXTRA_BIG_TEXT).isNullOrBlank() ||
            extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.any { !it.isNullOrBlank() } == true ||
            !n.tickerText.isNullOrBlank()
        if (!hasText) {
            return "Ignored: empty group summary (FLAG_GROUP_SUMMARY)"
        }
        return null
    }

    private fun extractMessageRemoteViewTexts(n: Notification): List<String> {
        val out = ArrayList<String>(4)
        try {
            @Suppress("DEPRECATION")
            val rvs = listOfNotNull(n.bigContentView, n.contentView)
            for (rv in rvs) {
                val root = rv.apply(this, android.widget.FrameLayout(this))
                collectRemoteTextViews(root, out)
                if (out.size >= 2) break
            }
        } catch (_: Throwable) {
        }
        return out.distinct().take(3)
    }

    private fun collectRemoteTextViews(v: android.view.View, out: MutableList<String>) {
        if (out.size >= 4) return
        if (v is android.widget.TextView) {
            val t = v.text?.toString()?.trim().orEmpty()
            if (t.isNotEmpty() && t.length <= 160 && !t.matches(Regex("""^\d{1,2}:\d{2}(?:\s?[APap][Mm])?$"""))) {
                out.add(t)
            }
        } else if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) {
                collectRemoteTextViews(v.getChildAt(i), out)
            }
        }
    }

    private fun findFreeFormReplyAction(n: Notification): Pair<PendingIntent?, RemoteInput?> {
        val actions = n.actions ?: return null to null
        for (action in actions) {
            val inputs = action.remoteInputs ?: continue
            for (ri in inputs) {
                if (ri != null && ri.allowFreeFormInput && action.actionIntent != null) {
                    return action.actionIntent to ri
                }
            }
        }
        return null to null
    }

    // ---- 3. CALLS (INCOMING & ONGOING) ----

    private fun handleCallNotification(sbn: StatusBarNotification, isRebuild: Boolean) {
        val settings = LiveIslandEngine.state.value.settings
        val n = sbn.notification ?: return
        val extras = n.extras

        val callType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            extras?.getInt(Notification.EXTRA_CALL_TYPE, -1) ?: -1
        } else -1

        val answerIntent: PendingIntent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && extras != null) {
            BundleCompat.getParcelable(extras, Notification.EXTRA_ANSWER_INTENT, PendingIntent::class.java)
        } else null
        val declineIntent: PendingIntent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && extras != null) {
            BundleCompat.getParcelable(extras, Notification.EXTRA_DECLINE_INTENT, PendingIntent::class.java)
        } else null
        val hangUpIntent: PendingIntent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && extras != null) {
            BundleCompat.getParcelable(extras, Notification.EXTRA_HANG_UP_INTENT, PendingIntent::class.java)
        } else null

        val isCallStyle = callType != -1 || answerIntent != null || declineIntent != null || hangUpIntent != null
        val telephonyState = TelephonyStateTracker.callState.value
        val showChrono = extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) == true

        val isIncoming = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (callType == Notification.CallStyle.CALL_TYPE_INCOMING ||
                    callType == Notification.CallStyle.CALL_TYPE_SCREENING) -> true
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                callType == Notification.CallStyle.CALL_TYPE_ONGOING -> false
            answerIntent != null -> true
            hangUpIntent != null -> false
            telephonyState == TelephonyManager.CALL_STATE_RINGING -> true
            telephonyState == TelephonyManager.CALL_STATE_OFFHOOK -> false
            n.fullScreenIntent != null && !showChrono -> true
            else -> false
        }

        // Caller person & name strictly from real data (EXTRA_CALL_PERSON, otherwise EXTRA_TITLE; never invented)
        val callPerson: Person? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && extras != null) {
            try {
                BundleCompat.getParcelable(extras, Notification.EXTRA_CALL_PERSON, Person::class.java)
            } catch (_: Throwable) {
                null
            }
        } else null
        val personName: String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            callPerson?.name?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        } else null

        val callerName: String? = personName
            ?: extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: extras?.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.trim()?.takeIf { it.isNotEmpty() }

        val appName = InstalledAppsLoader.getAppLabel(this, sbn.packageName)
        val appIcon = InstalledAppsLoader.getAppIconBitmap(this, sbn.packageName)
        val avatarRes = NotificationMediaLoader.loadSenderOrCallerAvatar(
            context = this,
            n = n,
            sourcePkg = sbn.packageName,
            frameworkPerson = callPerson
        )
        NotificationMediaLoader.logMediaMetadata(
            kind = if (isIncoming) "call_in" else "call_on",
            pkg = sbn.packageName,
            n = n,
            hasName = !callerName.isNullOrBlank(),
            hasText = !extras?.getCharSequence(Notification.EXTRA_TEXT).isNullOrBlank(),
            avatarRes = avatarRes
        )

        val initials = callerName?.let { computeInitials(it) }
        val isTelephonyCall = telephonyState != TelephonyManager.CALL_STATE_IDLE

        val isVideoExtra = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            extras?.getBoolean(Notification.EXTRA_CALL_IS_VIDEO, false) == true
        } else false

        // Inspect ALL dialer / VoIP notification actions so controls show even without the Shizuku grant
        var notifMuteIntent: PendingIntent? = null
        var notifSpeakerIntent: PendingIntent? = null
        var notifHoldIntent: PendingIntent? = null
        var notifCameraIntent: PendingIntent? = null
        var notifEndIntent: PendingIntent? = null
        var matchedMuteTitle: String? = null
        var matchedSpeakerTitle: String? = null
        var matchedHoldTitle: String? = null
        var matchedCameraTitle: String? = null
        var matchedEndTitle: String? = if (hangUpIntent != null) "EXTRA_HANG_UP_INTENT" else null
        var notifMuteStateHint: Boolean? = null
        var notifSpeakerStateHint: Boolean? = null
        var notifHoldStateHint: Boolean? = null
        var notifCameraOnHint: Boolean? = null

        val notifActions = n.actions
        val rawActionTitles = ArrayList<String>()
        val orderedCallActions = ArrayList<RealGenericAction>()
        if (notifActions != null) {
            for (act in notifActions) {
                val rawTitle = act.title?.toString()?.trim().orEmpty()
                if (rawTitle.isNotEmpty()) rawActionTitles.add(rawTitle)
                val label = rawTitle.lowercase()
                val pi = act.actionIntent ?: continue
                orderedCallActions.add(RealGenericAction(rawTitle.ifBlank { "Action" }, pi))
                when {
                    notifEndIntent == null && (
                        label.contains("hang up") || label.contains("hangup") ||
                            label == "end" || label.contains("end call") ||
                            label.contains("disconnect") || label == "leave" || label.contains("leave call")
                        ) -> {
                        notifEndIntent = pi
                        if (matchedEndTitle == null) matchedEndTitle = rawTitle
                    }
                    notifMuteIntent == null && (
                        label == "mute" || label == "unmute" ||
                            label.contains("mute") || label.contains("mic")
                        ) -> {
                        notifMuteIntent = pi
                        matchedMuteTitle = rawTitle
                        notifMuteStateHint = label.contains("unmute") || label.contains("mic on") || label.contains("muted")
                    }
                    notifSpeakerIntent == null && (
                        label.contains("speaker") || label.contains("loudspeaker") ||
                            label.contains("earpiece") || label.contains("audio") || label.contains("bluetooth")
                        ) -> {
                        notifSpeakerIntent = pi
                        matchedSpeakerTitle = rawTitle
                        notifSpeakerStateHint = label.contains("earpiece") || label.contains("speaker off") || label.contains("speaker on")
                    }
                    notifHoldIntent == null && (
                        label == "hold" || label == "unhold" || label == "resume" ||
                            label.contains("hold") || label.contains("resume")
                        ) -> {
                        notifHoldIntent = pi
                        matchedHoldTitle = rawTitle
                        notifHoldStateHint = label.contains("unhold") || label.contains("resume")
                    }
                    notifCameraIntent == null && (
                        label.contains("camera") || label.contains("video off") ||
                            label.contains("video on") || label.contains("pause video") ||
                            label.contains("turn off video") || label.contains("turn on video")
                        ) -> {
                        notifCameraIntent = pi
                        matchedCameraTitle = rawTitle
                        notifCameraOnHint = !(label.contains("camera on") || label.contains("video on") || label.contains("resume video"))
                    }
                }
            }
        }

        val inCall = NovaInCallController.snapshot.value
        val combinedMetaText = listOfNotNull(
            extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        ).joinToString(" ").lowercase()
        val isVideoCall = !isIncoming && (
            isVideoExtra ||
                (inCall.isBound && inCall.hasOngoingCall && inCall.isVideoCall) ||
                notifCameraIntent != null ||
                combinedMetaText.contains("video call") ||
                combinedMetaText.contains("video chat")
            )

        val resolvedHangUpIntent = hangUpIntent ?: notifEndIntent
        if (orderedCallActions.isEmpty() && resolvedHangUpIntent != null) {
            orderedCallActions.add(RealGenericAction("End", resolvedHangUpIntent))
        }
        val extrasKeys = try { extras?.keySet()?.sorted().orEmpty() } catch (_: Throwable) { emptyList() }
        ProblemReportStore.recordCallNotification(
            CallNotificationDiag(
                received = true,
                timestampMs = System.currentTimeMillis(),
                packageName = sbn.packageName,
                category = n.category ?: "none",
                isCallStyle = isCallStyle,
                callType = callType,
                isVideoCall = isVideoCall,
                actionCount = notifActions?.size ?: 0,
                actionTitles = rawActionTitles,
                matchedSpeakerAction = matchedSpeakerTitle,
                matchedMuteAction = matchedMuteTitle,
                matchedHoldAction = matchedHoldTitle,
                matchedCameraAction = matchedCameraTitle,
                matchedEndAction = matchedEndTitle,
                extrasKeys = extrasKeys
            )
        )

        val handles = RealCallHandles(
            sbnKey = sbn.key,
            packageName = sbn.packageName,
            contentIntent = n.contentIntent,
            answerIntent = answerIntent,
            declineIntent = declineIntent,
            hangUpIntent = resolvedHangUpIntent,
            isCallStyle = isCallStyle,
            muteIntent = notifMuteIntent,
            speakerIntent = notifSpeakerIntent,
            holdIntent = notifHoldIntent,
            cameraIntent = notifCameraIntent,
            actions = orderedCallActions.toList()
        )

        if (isIncoming) {
            if (!settings.isActivityEnabled("incoming")) {
                LiveIslandEngine.removeBySource(ActivityKind.INCOMING)
                return
            }
            activeCallKey = sbn.key
            activeCallKind = ActivityKind.INCOMING
            activeCallStartWallMs = 0L
            activeCallStartElapsedMs = 0L

            RealActionStore.incomingCall = handles
            RealActionStore.ongoingCall = null
            RealActionStore.videoCall = null
            LiveIslandEngine.removeBySource(ActivityKind.ONGOING)
            LiveIslandEngine.removeBySource(ActivityKind.VIDEOCALL)

            val prevIncoming = LiveIslandEngine.state.value.activities[ActivityKind.INCOMING]
            val sameKey = LiveIslandEngine.state.value.sourceKeys[ActivityKind.INCOMING] == "call:${sbn.key}"

            val canAnswer = answerIntent != null ||
                (inCall.isBound && inCall.canAnswer) ||
                (isTelephonyCall && TelephonyStateTracker.canUseFallbackAnswer(this))
            val canDecline = declineIntent != null ||
                (inCall.isBound && inCall.canEnd) ||
                (isTelephonyCall && TelephonyStateTracker.canUseFallbackEnd(this))

            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.INCOMING,
                sourceKey = "call:${sbn.key}",
                data = ActivityData(
                    tucked = if (sameKey) (prevIncoming?.tucked == true) else false,
                    realAppName = appName,
                    realAppIcon = appIcon,
                    realAvatar = avatarRes.bitmap,
                    realCallerName = callerName ?: inCall.callerDisplayName,
                    realCallerInitials = initials,
                    realCallHasAnswer = canAnswer,
                    realCallHasDecline = canDecline,
                    realCallInCallBound = inCall.isBound,
                    hasContentIntent = n.contentIntent != null
                ),
                triggerPeek = false
            )
        } else if (isVideoCall) {
            if (!settings.isActivityEnabled("videocall")) {
                LiveIslandEngine.removeBySource(ActivityKind.VIDEOCALL)
                return
            }
            val wasIncoming = activeCallKind == ActivityKind.INCOMING
            activeCallKey = sbn.key
            activeCallKind = ActivityKind.VIDEOCALL

            val nowWall = System.currentTimeMillis()
            val notifWhen = n.`when`
            val validChrono = showChrono && notifWhen > 0L && notifWhen <= nowWall + 5_000L
            if (validChrono) {
                activeCallStartWallMs = notifWhen
            } else if (inCall.isBound && inCall.hasOngoingCall && inCall.connectTimeMillis > 0L && activeCallStartWallMs == 0L) {
                activeCallStartWallMs = inCall.connectTimeMillis
            } else if (wasIncoming && activeCallStartElapsedMs == 0L) {
                activeCallStartElapsedMs = SystemClock.elapsedRealtime()
            }

            val hasRealDuration = activeCallStartWallMs > 0L || activeCallStartElapsedMs > 0L
            val initialElapsed = when {
                activeCallStartWallMs > 0L -> ((nowWall - activeCallStartWallMs) / 1000f).coerceAtLeast(0f)
                activeCallStartElapsedMs > 0L -> ((SystemClock.elapsedRealtime() - activeCallStartElapsedMs) / 1000f).coerceAtLeast(0f)
                else -> -1f
            }

            RealActionStore.videoCall = handles
            RealActionStore.ongoingCall = null
            RealActionStore.incomingCall = null
            LiveIslandEngine.removeBySource(ActivityKind.INCOMING)
            LiveIslandEngine.removeBySource(ActivityKind.ONGOING)

            val useInCall = inCall.isBound && inCall.hasOngoingCall
            val canSpeaker = notifSpeakerIntent != null || (useInCall && inCall.canSpeaker) || !useInCall
            val canMute = notifMuteIntent != null || (useInCall && inCall.canMute) || !useInCall
            val canCamera = notifCameraIntent != null
            val canHangup = resolvedHangUpIntent != null || (useInCall && inCall.canEnd)

            // Stay compact (triggerPeek=false, quiet=true) so Nova never expands over the app's own PiP window
            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.VIDEOCALL,
                sourceKey = "vcall:${sbn.key}",
                data = ActivityData(
                    elapsed = initialElapsed,
                    muted = if (useInCall) inCall.isMuted else (notifMuteStateHint == true),
                    speaker = if (useInCall) inCall.isSpeaker else (notifSpeakerStateHint == true),
                    camOn = notifCameraOnHint ?: true,
                    realAppName = appName,
                    realAppIcon = appIcon,
                    realAvatar = avatarRes.bitmap,
                    realCallerName = callerName ?: inCall.callerDisplayName,
                    realCallerInitials = initials,
                    realCallHasHangup = canHangup,
                    realCallCanMute = canMute,
                    realCallCanSpeaker = canSpeaker,
                    realCallCanCamera = canCamera,
                    realCallIsVideo = true,
                    realCallInCallBound = useInCall,
                    realCallIsSelfManaged = useInCall && inCall.isSelfManaged,
                    realCallHasDuration = hasRealDuration,
                    realCallStartWallMs = activeCallStartWallMs,
                    realCallStartElapsedMs = activeCallStartElapsedMs,
                    hasContentIntent = n.contentIntent != null
                ),
                triggerPeek = false,
                quiet = true
            )
        } else {
            if (!settings.isActivityEnabled("ongoing")) {
                LiveIslandEngine.removeBySource(ActivityKind.ONGOING)
                return
            }
            val wasIncoming = activeCallKind == ActivityKind.INCOMING
            activeCallKey = sbn.key
            activeCallKind = ActivityKind.ONGOING

            // Real duration ONLY from notification chronometer, Telecom connectTimeMillis, or the exact moment answering was detected
            val nowWall = System.currentTimeMillis()
            val notifWhen = n.`when`
            val validChrono = showChrono && notifWhen > 0L && notifWhen <= nowWall + 5_000L
            if (validChrono) {
                activeCallStartWallMs = notifWhen
            } else if (inCall.isBound && inCall.hasOngoingCall && inCall.connectTimeMillis > 0L && activeCallStartWallMs == 0L) {
                activeCallStartWallMs = inCall.connectTimeMillis
            } else if (wasIncoming && activeCallStartElapsedMs == 0L) {
                activeCallStartElapsedMs = SystemClock.elapsedRealtime()
            }

            val hasRealDuration = activeCallStartWallMs > 0L || activeCallStartElapsedMs > 0L
            val initialElapsed = when {
                activeCallStartWallMs > 0L -> ((nowWall - activeCallStartWallMs) / 1000f).coerceAtLeast(0f)
                activeCallStartElapsedMs > 0L -> ((SystemClock.elapsedRealtime() - activeCallStartElapsedMs) / 1000f).coerceAtLeast(0f)
                else -> -1f
            }

            RealActionStore.ongoingCall = handles
            RealActionStore.incomingCall = null
            RealActionStore.videoCall = null
            LiveIslandEngine.removeBySource(ActivityKind.INCOMING)
            LiveIslandEngine.removeBySource(ActivityKind.VIDEOCALL)

            val useInCall = inCall.isBound && inCall.hasOngoingCall
            val canMute = (useInCall && inCall.canMute) || notifMuteIntent != null || !useInCall
            val canSpeaker = (useInCall && inCall.canSpeaker) || notifSpeakerIntent != null || !useInCall
            val canHold = (useInCall && inCall.canHold) || notifHoldIntent != null
            val canHangup = (useInCall && inCall.canEnd) ||
                resolvedHangUpIntent != null ||
                (isTelephonyCall && TelephonyStateTracker.canUseFallbackEnd(this))

            if (!useInCall) {
                NovaInCallController.recordNotificationOnlyCallDiagnostic(
                    pkg = sbn.packageName,
                    manageCallsGranted = NovaPermissions.isManageOngoingCallsGranted(this),
                    hasMuteNotifAction = notifMuteIntent != null,
                    hasSpeakerNotifAction = notifSpeakerIntent != null,
                    actionCount = notifActions?.size ?: 0
                )
                if (!isTelephonyCall) {
                    ProblemReportStore.recordOngoingAppCallActions(sbn.packageName, rawActionTitles)
                }
            }

            // Without the phone-call service, read the real state from Android's audio system (not a guess)
            val audioMgr = try { getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager } catch (_: Throwable) { null }
            @Suppress("DEPRECATION")
            val resolvedMuted = if (useInCall) inCall.isMuted else (notifMuteStateHint ?: (audioMgr?.isMicrophoneMute == true))
            @Suppress("DEPRECATION")
            val resolvedSpeaker = if (useInCall) inCall.isSpeaker else (notifSpeakerStateHint ?: (audioMgr?.isSpeakerphoneOn == true))
            val resolvedHold = if (useInCall) inCall.isOnHold else (notifHoldStateHint == true)

            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.ONGOING,
                sourceKey = "call:${sbn.key}",
                data = ActivityData(
                    elapsed = initialElapsed,
                    muted = resolvedMuted,
                    speaker = resolvedSpeaker,
                    hold = resolvedHold,
                    realAppName = appName,
                    realAppIcon = appIcon,
                    realAvatar = avatarRes.bitmap,
                    realCallerName = callerName ?: inCall.callerDisplayName,
                    realCallerInitials = initials,
                    realCallHasHangup = canHangup,
                    realCallCanMute = canMute,
                    realCallCanSpeaker = canSpeaker,
                    realCallCanHold = canHold,
                    realCallInCallBound = useInCall,
                    realCallIsPhoneApp = isTelephonyCall,
                    realCallIsSelfManaged = useInCall && inCall.isSelfManaged,
                    realCallHasDuration = hasRealDuration,
                    realCallStartWallMs = activeCallStartWallMs,
                    realCallStartElapsedMs = activeCallStartElapsedMs,
                    realCallActions = orderedCallActions.map { it.title },
                    hasContentIntent = n.contentIntent != null
                ),
                triggerPeek = !isRebuild && wasIncoming,
                quiet = isRebuild || !wasIncoming
            )
        }
    }

    private fun clearCallActivities() {
        activeCallKey = null
        activeCallKind = null
        activeCallStartWallMs = 0L
        activeCallStartElapsedMs = 0L
        RealActionStore.incomingCall = null
        RealActionStore.ongoingCall = null
        RealActionStore.videoCall = null
        val inCall = NovaInCallController.snapshot.value
        if (!inCall.isBound || !inCall.hasRingingCall) {
            LiveIslandEngine.removeBySource(ActivityKind.INCOMING)
        }
        if (!inCall.isBound || !inCall.hasOngoingCall) {
            LiveIslandEngine.removeBySource(ActivityKind.ONGOING)
            LiveIslandEngine.removeBySource(ActivityKind.VIDEOCALL)
        }
    }

    // ---- MISSED CALLS ----

    private fun handleMissedCallNotification(sbn: StatusBarNotification) {
        val settings = LiveIslandEngine.state.value.settings
        if (!settings.isActivityEnabled("missed")) return
        val n = sbn.notification ?: return
        val extras = n.extras

        val callPerson: Person? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && extras != null) {
            try {
                BundleCompat.getParcelable(extras, Notification.EXTRA_CALL_PERSON, Person::class.java)
            } catch (_: Throwable) {
                null
            }
        } else null
        val personName: String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            callPerson?.name?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        } else null

        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val callerName: String? = when {
            !personName.isNullOrBlank() -> personName
            text.isNotEmpty() && title.lowercase().contains("missed") -> text
            title.isNotEmpty() -> title
            text.isNotEmpty() -> text
            else -> null
        }
        val appName = InstalledAppsLoader.getAppLabel(this, sbn.packageName)
        val appIcon = InstalledAppsLoader.getAppIconBitmap(this, sbn.packageName)
        val avatarRes = NotificationMediaLoader.loadSenderOrCallerAvatar(
            context = this,
            n = n,
            sourcePkg = sbn.packageName,
            frameworkPerson = callPerson
        )
        NotificationMediaLoader.logMediaMetadata(
            kind = "missed",
            pkg = sbn.packageName,
            n = n,
            hasName = !callerName.isNullOrBlank(),
            hasText = text.isNotBlank(),
            avatarRes = avatarRes
        )

        val initials = callerName?.let { computeInitials(it) }

        // Include ONLY real actions provided by the notification
        val realActions = n.actions
            ?.mapNotNull { act ->
                val label = act.title?.toString()?.trim()
                val pi = act.actionIntent
                if (!label.isNullOrEmpty() && pi != null) RealMissedCallAction(label, pi) else null
            }
            ?.take(2)
            .orEmpty()

        RealActionStore.missedCall = RealMissedCallHandles(
            sbnKey = sbn.key,
            packageName = sbn.packageName,
            contentIntent = n.contentIntent,
            actions = realActions,
            clearable = sbn.isClearable
        )

        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.MISSED,
            sourceKey = "missed:${sbn.key}",
            data = ActivityData(
                realAppName = appName,
                realAppIcon = appIcon,
                realAvatar = avatarRes.bitmap,
                realCallerName = callerName,
                realCallerInitials = initials,
                realMissedActions = realActions.map { it.title },
                hasContentIntent = n.contentIntent != null
            ),
            triggerPeek = true
        )
    }

    // ---- 4. REAL CLOCK TIMER (PRIORITY 4) ----

    private fun tryHandleTimerNotification(
        sbn: StatusBarNotification,
        n: Notification,
        isRebuild: Boolean
    ): Boolean {
        val extras = n.extras
        val showChrono = extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) == true
        val isCountDown = extras?.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false) == true
        val isClockPkg = InstalledAppsLoader.isClockPackage(this, sbn.packageName)
        val isTrackedKey = sbn.key == activeTimerKey || sbn.key == activeTimerFinishedKey
        val isOngoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0

        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val recentlyReachedZero = activeTimerPkg == sbn.packageName &&
            ((activeTimerEndWallMs > 0L && abs(nowWall - activeTimerEndWallMs) <= 4_500L) ||
                (lastTimerReachedZeroElapsedMs > 0L && (nowElapsed - lastTimerReachedZeroElapsedMs) <= 5_000L))

        val isFiringTimerNotif = isClockPkg &&
            (n.category == Notification.CATEGORY_ALARM || n.fullScreenIntent != null) &&
            (isCountDown || isTrackedKey || recentlyReachedZero)

        // Never misclassify a tracked stopwatch, stopwatch category, count-up chronometer, or non-timer alarm as a timer
        if (sbn.key == activeStopwatchKey ||
            sbn.key == activeAlarmKey ||
            n.category == Notification.CATEGORY_STOPWATCH ||
            (showChrono && !isCountDown && !isTrackedKey) ||
            (n.category == Notification.CATEGORY_ALARM && !isFiringTimerNotif)
        ) {
            return false
        }
        if (isClockPkg && !isTrackedKey && !isFiringTimerNotif) {
            if (looksLikeStopwatchNotification(n) || looksLikeAlarmOrUpcomingNotification(n)) {
                return false
            }
        }

        val isCandidate = isTrackedKey ||
            (showChrono && isCountDown) ||
            isFiringTimerNotif ||
            (isClockPkg && (isOngoing || isCountDown))

        if (!isCandidate) return false

        val settings = LiveIslandEngine.state.value.settings
        if (!settings.isActivityEnabled("timer")) {
            clearTimerActivities()
            return true
        }

        val realActions = n.actions
            ?.mapNotNull { act ->
                val label = act.title?.toString()?.trim()
                val pi = act.actionIntent
                if (!label.isNullOrEmpty() && pi != null) RealTimerAction(label, pi) else null
            }
            ?.take(3)
            .orEmpty()

        val handles = RealTimerHandles(
            sbnKey = sbn.key,
            packageName = sbn.packageName,
            contentIntent = n.contentIntent,
            actions = realActions,
            clearable = sbn.isClearable
        )

        // Case 1: Running countdown with real chronometer data (showChronometer + chronometerCountDown + when)
        if (showChrono && isCountDown && n.`when` > 0L) {
            val remSec = (n.`when` - nowWall) / 1000f
            if (remSec <= 0f) {
                // Chronometer passed 0:00 -> timer really finished (e.g. Google Clock negative count-up)
                logTimerMetadata(sbn, n, showChrono, isCountDown, "finished_chronometer_zero")
                val knownLen = activeTimerTotalLenSec
                activeTimerKey = null
                activeTimerRunning = false
                activeTimerFinishedKey = sbn.key
                activeTimerPkg = sbn.packageName
                lastTimerReachedZeroElapsedMs = nowElapsed
                RealActionStore.timer = handles
                LiveIslandEngine.removeBySource(ActivityKind.TIMER)
                LiveIslandEngine.upsertActivity(
                    kind = ActivityKind.TIMERDONE,
                    sourceKey = "timer:done:${sbn.key}",
                    data = ActivityData(
                        timerLen = if (knownLen > 0f) knownLen else 0f,
                        realTimerHasDuration = knownLen > 0f,
                        realTimerActions = realActions.map { it.title },
                        hasContentIntent = n.contentIntent != null
                    ),
                    triggerPeek = true
                )
                return true
            }

            // Running countdown > 0s (handles start, resume, and added time like +1 min)
            val isNewTimer = activeTimerKey != sbn.key
            val prevTotal = if (isNewTimer) 0f else activeTimerTotalLenSec
            val totalLen = max(prevTotal, remSec)
            activeTimerKey = sbn.key
            activeTimerPkg = sbn.packageName
            activeTimerEndWallMs = n.`when`
            activeTimerTotalLenSec = totalLen
            activeTimerPausedLeftSec = -1f
            activeTimerRunning = true
            activeTimerFinishedKey = null
            RealActionStore.timer = handles

            LiveIslandEngine.removeBySource(ActivityKind.TIMERDONE)
            logTimerMetadata(sbn, n, showChrono, isCountDown, if (isNewTimer) "running_new" else "running_update")

            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.TIMER,
                sourceKey = "timer:${sbn.key}",
                data = ActivityData(
                    timerLen = totalLen,
                    timerLeft = remSec,
                    running = true,
                    realTimerEndWallMs = n.`when`,
                    realTimerHasDuration = totalLen > 0f,
                    realTimerActions = realActions.map { it.title },
                    hasContentIntent = n.contentIntent != null
                ),
                triggerPeek = !isRebuild && isNewTimer,
                quiet = isRebuild || !isNewTimer
            )
            return true
        }

        // Case 2: Explicit firing timer notification right as timer finished
        if (isFiringTimerNotif && (recentlyReachedZero || isTrackedKey)) {
            logTimerMetadata(sbn, n, showChrono, isCountDown, "finished_firing_notification")
            val knownLen = activeTimerTotalLenSec
            activeTimerKey = null
            activeTimerRunning = false
            activeTimerFinishedKey = sbn.key
            activeTimerPkg = sbn.packageName
            lastTimerReachedZeroElapsedMs = nowElapsed
            RealActionStore.timer = handles
            LiveIslandEngine.removeBySource(ActivityKind.TIMER)
            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.TIMERDONE,
                sourceKey = "timer:done:${sbn.key}",
                data = ActivityData(
                    timerLen = if (knownLen > 0f) knownLen else 0f,
                    realTimerHasDuration = knownLen > 0f,
                    realTimerActions = realActions.map { it.title },
                    hasContentIntent = n.contentIntent != null
                ),
                triggerPeek = true
            )
            return true
        }

        // Case 3: Paused timer (no ticking chronometer) -> use parsed real remaining time from notification
        // or the exact frozen remaining seconds from the tracked running timer key. Never invent a value.
        val parsedSec = parseRealClockDurationSeconds(extras)
        val frozenSec = when {
            parsedSec != null && parsedSec >= 0f -> parsedSec
            sbn.key == activeTimerKey && activeTimerRunning && activeTimerEndWallMs > 0L ->
                ((activeTimerEndWallMs - nowWall) / 1000f).coerceAtLeast(0f)
            sbn.key == activeTimerKey && activeTimerPausedLeftSec >= 0f -> activeTimerPausedLeftSec
            else -> null
        }

        if (frozenSec != null) {
            val totalLen = max(activeTimerTotalLenSec, frozenSec)
            activeTimerKey = sbn.key
            activeTimerPkg = sbn.packageName
            activeTimerEndWallMs = 0L
            activeTimerTotalLenSec = totalLen
            activeTimerPausedLeftSec = frozenSec
            activeTimerRunning = false
            RealActionStore.timer = handles
            logTimerMetadata(sbn, n, showChrono, isCountDown, "paused")

            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.TIMER,
                sourceKey = "timer:${sbn.key}",
                data = ActivityData(
                    timerLen = if (totalLen > 0f) totalLen else frozenSec.coerceAtLeast(1f),
                    timerLeft = frozenSec,
                    running = false,
                    realTimerEndWallMs = 0L,
                    realTimerHasDuration = totalLen > 0f,
                    realTimerActions = realActions.map { it.title },
                    hasContentIntent = n.contentIntent != null
                ),
                triggerPeek = false,
                quiet = true
            )
            return true
        }

        // Clock app provided no readable time: show NO invented value and emit metadata-only debug log
        logTimerMetadata(sbn, n, showChrono, isCountDown, "ignored_no_readable_time")
        return isOngoing
    }

    private fun parseRealClockDurationSeconds(extras: android.os.Bundle?): Float? {
        if (extras == null) return null
        val fields = listOf(
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        )
        val hmsRegex = Regex("""\b(\d{1,2}):([0-5]\d):([0-5]\d)\b""")
        val msRegex = Regex("""\b(\d{1,3}):([0-5]\d)\b""")
        for (raw in fields) {
            if (raw.isNullOrBlank()) continue
            hmsRegex.find(raw)?.let { m ->
                val h = m.groupValues[1].toIntOrNull() ?: return@let
                val min = m.groupValues[2].toIntOrNull() ?: return@let
                val sec = m.groupValues[3].toIntOrNull() ?: return@let
                return (h * 3600 + min * 60 + sec).toFloat()
            }
            msRegex.find(raw)?.let { m ->
                val min = m.groupValues[1].toIntOrNull() ?: return@let
                val sec = m.groupValues[2].toIntOrNull() ?: return@let
                return (min * 60 + sec).toFloat()
            }
        }
        return null
    }

    private fun logTimerMetadata(
        sbn: StatusBarNotification,
        n: Notification,
        showChrono: Boolean,
        isCountDown: Boolean,
        result: String
    ) {
        val extrasKeys = try {
            n.extras?.keySet()?.sorted()?.joinToString(",") ?: ""
        } catch (_: Throwable) {
            ""
        }
        val actionCount = n.actions?.size ?: 0
        LumaLog.d(
            "NovaTimer",
            "pkg=${sbn.packageName} category=${n.category} flags=0x${Integer.toHexString(n.flags)} " +
                "showChrono=$showChrono countDown=$isCountDown hasWhen=${n.`when` > 0L} " +
                "extrasKeys=[$extrasKeys] actionCount=$actionCount result=$result"
        )
    }

    private fun clearTimerTrackingOnly() {
        activeTimerKey = null
        activeTimerPkg = null
        activeTimerEndWallMs = 0L
        activeTimerTotalLenSec = 0f
        activeTimerPausedLeftSec = -1f
        activeTimerRunning = false
        activeTimerFinishedKey = null
    }

    private fun clearTimerActivities() {
        clearTimerTrackingOnly()
        RealActionStore.timer = null
        LiveIslandEngine.removeBySource(ActivityKind.TIMER)
        LiveIslandEngine.removeBySource(ActivityKind.TIMERDONE)
    }

    // ---- 5. STOPWATCH (STAGE 3 PART C) ----

    private fun tryHandleStopwatchNotification(
        sbn: StatusBarNotification,
        n: Notification,
        isRebuild: Boolean
    ): Boolean {
        val extras = n.extras
        val showChrono = extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) == true
        val isCountDown = extras?.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false) == true
        if (isCountDown || sbn.key == activeTimerKey || sbn.key == activeTimerFinishedKey) return false

        val isClockPkg = InstalledAppsLoader.isClockPackage(this, sbn.packageName)
        val isOngoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val isTracked = sbn.key == activeStopwatchKey

        val isCandidate = isTracked ||
            n.category == Notification.CATEGORY_STOPWATCH ||
            (isClockPkg && showChrono) ||
            (isClockPkg && isOngoing && looksLikeStopwatchNotification(n))

        if (!isCandidate) return false

        val settings = LiveIslandEngine.state.value.settings
        if (!settings.isActivityEnabled("stopwatch")) {
            clearStopwatchActivity()
            return true
        }

        val actions = extractGenericActions(n, limit = 3)
        val handles = RealGenericHandles(
            sbnKey = sbn.key,
            packageName = sbn.packageName,
            contentIntent = n.contentIntent,
            actions = actions,
            clearable = sbn.isClearable
        )
        val nowWall = System.currentTimeMillis()
        val isNew = activeStopwatchKey != sbn.key

        // Running count-up chronometer
        if (showChrono && n.`when` > 0L && n.`when` <= nowWall + 5_000L) {
            val elapsedSec = ((nowWall - n.`when`) / 1000f).coerceAtLeast(0f)
            activeStopwatchKey = sbn.key
            activeStopwatchStartWallMs = n.`when`
            activeStopwatchPausedSec = -1f
            activeStopwatchRunning = true
            RealActionStore.stopwatch = handles
            logPartCMetadata("stopwatch", sbn, n, if (isNew) "running_new" else "running_update")

            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.STOPWATCH,
                sourceKey = "stopwatch:${sbn.key}",
                data = ActivityData(
                    elapsed = elapsedSec,
                    running = true,
                    realStopwatchStartWallMs = n.`when`,
                    realStopwatchActions = actions.map { it.title },
                    hasContentIntent = n.contentIntent != null
                ),
                triggerPeek = !isRebuild && isNew,
                quiet = isRebuild || !isNew
            )
            return true
        }

        // Stopped / paused / reset stopwatch -> parse real elapsed time or freeze tracked elapsed (never invent!)
        val parsedSec = parseRealStopwatchSeconds(extras)
        val frozenSec = when {
            parsedSec != null && parsedSec >= 0f -> parsedSec
            isTracked && activeStopwatchRunning && activeStopwatchStartWallMs > 0L ->
                ((nowWall - activeStopwatchStartWallMs) / 1000f).coerceAtLeast(0f)
            isTracked && activeStopwatchPausedSec >= 0f -> activeStopwatchPausedSec
            else -> null
        }

        if (frozenSec != null) {
            activeStopwatchKey = sbn.key
            activeStopwatchStartWallMs = 0L
            activeStopwatchPausedSec = frozenSec
            activeStopwatchRunning = false
            RealActionStore.stopwatch = handles
            logPartCMetadata("stopwatch", sbn, n, if (frozenSec <= 0.05f) "reset_or_zero" else "stopped")

            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.STOPWATCH,
                sourceKey = "stopwatch:${sbn.key}",
                data = ActivityData(
                    elapsed = frozenSec,
                    running = false,
                    realStopwatchStartWallMs = 0L,
                    realStopwatchActions = actions.map { it.title },
                    hasContentIntent = n.contentIntent != null
                ),
                triggerPeek = false,
                quiet = true
            )
            return true
        }

        logPartCMetadata("stopwatch", sbn, n, "ignored_no_readable_time")
        return isOngoing
    }

    // ---- 6. ALARM (STAGE 3 PART C) ----

    private fun tryHandleAlarmNotification(
        sbn: StatusBarNotification,
        n: Notification,
        isRebuild: Boolean
    ): Boolean {
        if (sbn.key == activeTimerKey || sbn.key == activeTimerFinishedKey || sbn.key == activeStopwatchKey) {
            return false
        }
        val isClockPkg = InstalledAppsLoader.isClockPackage(this, sbn.packageName)
        val isAlarmCat = n.category == Notification.CATEGORY_ALARM
        val isTracked = sbn.key == activeAlarmKey
        val hasFullScreen = n.fullScreenIntent != null
        val isInsistent = (n.flags and Notification.FLAG_INSISTENT) != 0

        val isCandidate = isTracked || isAlarmCat || (isClockPkg && (hasFullScreen || isInsistent || looksLikeAlarmOrUpcomingNotification(n)))
        if (!isCandidate) return false

        val extras = n.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val sub = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val actionTitles = n.actions?.mapNotNull { it.title?.toString()?.trim()?.lowercase() }.orEmpty()
        val combined = "$title $text $sub".lowercase()

        // Strictly reject upcoming-alarm notices (NOT a ringing alarm!)
        val isUpcoming = !isInsistent && !hasFullScreen && (
            combined.contains("upcoming") ||
                combined.contains("next alarm") ||
                combined.contains("alarm in ") ||
                combined.contains("alarm set") ||
                combined.contains("scheduled") ||
                actionTitles.any { it.contains("dismiss now") || it.contains("skip") }
            )
        if (isUpcoming) {
            if (isTracked) clearAlarmActivity()
            logPartCMetadata("alarm", sbn, n, "ignored_upcoming_alarm")
            return true
        }

        val isSnoozed = !isInsistent && !hasFullScreen && (
            combined.contains("snoozed") ||
                combined.contains("snoozing")
            )
        val hasRingingActions = actionTitles.any {
            it.contains("snooze") || it.contains("stop") || it.contains("dismiss")
        }
        val isRinging = hasFullScreen || isInsistent || (isAlarmCat && hasRingingActions && !isSnoozed)

        if (!isRinging && !isSnoozed) {
            logPartCMetadata("alarm", sbn, n, "ignored_not_ringing")
            return true
        }

        val settings = LiveIslandEngine.state.value.settings
        if (!settings.isActivityEnabled("alarm")) {
            clearAlarmActivity()
            return true
        }

        val actions = extractGenericActions(n, limit = 2)
        val handles = RealGenericHandles(
            sbnKey = sbn.key,
            packageName = sbn.packageName,
            contentIntent = n.contentIntent,
            actions = actions,
            clearable = false
        )

        val timeRegex = Regex("""\b(\d{1,2}:\d{2}(?:\s?[AaPp][Mm])?)\b""")
        val extractedTime = timeRegex.find(title)?.groupValues?.get(1)
            ?: timeRegex.find(text)?.groupValues?.get(1)
            ?: timeRegex.find(sub)?.groupValues?.get(1)

        val alarmLabel = when {
            title.isNotBlank() && title != extractedTime -> title
            text.isNotBlank() && text != extractedTime -> text
            else -> null
        }

        val prev = LiveIslandEngine.state.value.activities[ActivityKind.ALARM]
        val sameKey = activeAlarmKey == sbn.key
        activeAlarmKey = sbn.key
        RealActionStore.alarm = handles
        logPartCMetadata("alarm", sbn, n, if (isRinging) "ringing" else "snoozed")

        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.ALARM,
            sourceKey = "alarm:${sbn.key}",
            data = ActivityData(
                alarmState = if (isRinging) "ringing" else "snoozed",
                tucked = if (sameKey) (prev?.tucked == true) else false,
                realAlarmTime = extractedTime,
                realAlarmLabel = alarmLabel,
                realAlarmActions = actions.map { it.title },
                hasContentIntent = n.contentIntent != null
            ),
            triggerPeek = false,
            quiet = isRebuild || sameKey
        )
        return true
    }

    // ---- 7. NAVIGATION (STAGE 3 PART C) ----

    private fun tryHandleNavigationNotification(
        sbn: StatusBarNotification,
        n: Notification,
        isRebuild: Boolean
    ): Boolean {
        val isOngoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val isNavCat = n.category == Notification.CATEGORY_NAVIGATION
        val isMapPkg = InstalledAppsLoader.isMapPackage(this, sbn.packageName)
        val isTracked = sbn.key == activeNavKey

        val isCandidate = isTracked || isNavCat || (isOngoing && isMapPkg)
        if (!isCandidate) return false

        // Don't hijack download progress bars inside a maps app (e.g. offline map downloads)
        val extras = n.extras
        val hasProgress = hasProgressBar(extras)
        if (!isNavCat && hasProgress && isRealDownloadNotification(sbn, n)) {
            return false
        }

        val actions = extractGenericActions(n, limit = 4)
        val actionTitles = actions.map { it.title }
        val parsed = NavigationNotificationParser.parse(this, sbn, n, actionTitles)

        val exitAction = actions.firstOrNull { a ->
            val l = a.title.lowercase()
            l.contains("exit") || l.contains("stop") || l.contains("end") || l.contains("cancel")
        }
        val voiceAction = actions.firstOrNull { a ->
            val l = a.title.lowercase()
            l.contains("mute") || l.contains("unmute") || l.contains("voice") ||
                l.contains("sound") || l.contains("audio") || l.contains("guidance") || l.contains("alert")
        }

        val flagNames = buildList {
            if ((n.flags and Notification.FLAG_ONGOING_EVENT) != 0) add("ONGOING")
            if ((n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) add("FG_SVC")
            if ((n.flags and Notification.FLAG_NO_CLEAR) != 0) add("NO_CLEAR")
            if ((n.flags and Notification.FLAG_LOCAL_ONLY) != 0) add("LOCAL_ONLY")
            if ((n.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0) add("ALERT_ONCE")
        }

        fun recordNavDiag(outcome: String) {
            ProblemReportStore.recordNavNotification(
                NavNotificationDiag(
                    received = true,
                    timestampMs = System.currentTimeMillis(),
                    packageName = sbn.packageName,
                    category = n.category ?: "none",
                    flagsHex = "0x${Integer.toHexString(n.flags)}",
                    flagNames = flagNames,
                    titleLength = parsed.titleLength,
                    textLength = parsed.textLength,
                    subTextLength = parsed.subTextLength,
                    hasLargeIcon = parsed.hasLargeIcon,
                    hasCustomView = parsed.hasCustomView,
                    actionTitles = actionTitles,
                    matchedExitAction = exitAction?.title,
                    matchedVoiceAction = voiceAction?.title,
                    remoteViewsInflated = parsed.usedRemoteViews,
                    remoteViewsError = parsed.remoteViewsError,
                    foundDistance = !parsed.distance.isNullOrBlank(),
                    foundRoad = !parsed.road.isNullOrBlank(),
                    foundToward = !parsed.toward.isNullOrBlank(),
                    foundArrival = !parsed.arrival.isNullOrBlank(),
                    foundDistanceLeft = !parsed.distanceLeft.isNullOrBlank(),
                    foundInstruction = !parsed.instruction.isNullOrBlank(),
                    turnIconSource = parsed.turnIconSource,
                    outcome = outcome
                )
            )
        }

        val settings = LiveIslandEngine.state.value.settings
        if (!settings.isActivityEnabled("navigation")) {
            recordNavDiag("Ignored: Navigation activity switch is off")
            clearNavigationActivity()
            return true
        }

        if (!parsed.hasReadableData) {
            recordNavDiag("Ignored: no readable text in extras or RemoteViews")
            logPartCMetadata("navigation", sbn, n, "ignored_no_readable_data")
            return false
        }

        val isNew = activeNavKey != sbn.key
        activeNavKey = sbn.key
        if (isNew) {
            RealMapLocationTracker.clearMapFailureIfNeeded()
            RealMapLocationTracker.tryRefreshLastKnownOnNavStart(this)
        }
        RealActionStore.navigation = RealGenericHandles(
            sbnKey = sbn.key,
            packageName = sbn.packageName,
            contentIntent = n.contentIntent,
            actions = actions,
            exitActionIntent = exitAction?.intent,
            voiceActionIntent = voiceAction?.intent,
            clearable = sbn.isClearable
        )
        val navDiag = (if (isNew) "active_new" else "active_update") +
            "_dist=${parsed.distance != null}_road=${parsed.road != null}" +
            "_toward=${parsed.toward != null}_inst=${parsed.instruction != null}" +
            "_eta=${parsed.arrival != null}_left=${parsed.distanceLeft != null}_rv=${parsed.usedRemoteViews}"
        logPartCMetadata("navigation", sbn, n, navDiag)
        recordNavDiag("Shown on Live Capsule ($navDiag)")

        val voiceMutedHint = voiceAction?.title?.lowercase()?.let { l ->
            l.contains("unmute") || l.contains("sound on") || l.contains("voice on") || l.contains("muted")
        } ?: false

        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.NAV,
            sourceKey = "nav:${sbn.key}",
            data = ActivityData(
                navLanes = false, // never invent lane guidance
                realAppName = InstalledAppsLoader.getAppLabel(this, sbn.packageName),
                realNotifPackage = sbn.packageName,
                realNavIcon = parsed.iconBitmap,
                realNavTurnIconName = parsed.turnIconName,
                realNavManeuver = parsed.maneuver,
                realNavDistanceMeters = parsed.distanceMeters,
                realNavDistance = parsed.distance,
                realNavRoad = parsed.road,
                realNavToward = parsed.toward,
                realNavInstruction = parsed.instruction,
                realNavArrival = parsed.arrival,
                realNavDistanceLeft = parsed.distanceLeft,
                realNavHasExit = exitAction != null,
                realNavHasVoice = voiceAction != null,
                realNavVoiceMuted = voiceMutedHint,
                realNavActions = actionTitles,
                hasContentIntent = n.contentIntent != null
            ),
            triggerPeek = !isRebuild && isNew,
            quiet = isRebuild || !isNew
        )
        return true
    }

    // ---- 8. DOWNLOADS (STAGE 3 PART C) ----

    private fun tryHandleDownloadNotification(
        sbn: StatusBarNotification,
        n: Notification,
        isRebuild: Boolean
    ): Boolean {
        val extras = n.extras
        val hasProg = hasProgressBar(extras)
        val isTracked = sbn.key == activeDownloadKey
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val sub = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val combined = "$title $text $sub".lowercase()

        val reportsCompletion = combined.contains("download complete") ||
            combined.contains("downloaded") ||
            combined.contains("finished downloading") ||
            combined.contains("download finished")

        val recentHighForPkg = lastDownloadHighProgressPkg == sbn.packageName &&
            (SystemClock.elapsedRealtime() - lastDownloadHighProgressElapsedMs) <= 6_000L

        // Case A: Explicit completion notification (same key or same package right after reaching end)
        if (!hasProg && reportsCompletion && (isTracked || recentHighForPkg || InstalledAppsLoader.isBrowserOrDownloadPackage(this, sbn.packageName))) {
            val settings = LiveIslandEngine.state.value.settings
            if (!settings.isActivityEnabled("download")) {
                clearDownloadActivity()
                return true
            }
            if (isRebuild) return false
            val finalTitle = title.ifBlank { activeDownloadTitle ?: InstalledAppsLoader.getAppLabel(this, sbn.packageName) }
            activeDownloadKey = null
            activeDownloadCompletedKey = sbn.key
            lastDownloadHighProgressPkg = null
            RealActionStore.download = RealGenericHandles(
                sbnKey = sbn.key,
                packageName = sbn.packageName,
                contentIntent = n.contentIntent,
                actions = emptyList(),
                clearable = sbn.isClearable
            )
            logPartCMetadata("download", sbn, n, "completed_by_report")
            LiveIslandEngine.completeRealDownload(
                sourceKey = "dl:${sbn.key}",
                data = ActivityData(
                    realDlTitle = finalTitle,
                    hasContentIntent = n.contentIntent != null
                )
            )
            return true
        }

        if (!hasProg) return false

        // Must really be a download (NOT every progress bar!)
        if (!isTracked && !isRealDownloadNotification(sbn, n)) {
            return false
        }

        val settings = LiveIslandEngine.state.value.settings
        if (!settings.isActivityEnabled("download")) {
            clearDownloadActivity()
            return true
        }

        val progress = extras?.getInt(Notification.EXTRA_PROGRESS, 0) ?: 0
        val progressMax = extras?.getInt(Notification.EXTRA_PROGRESS_MAX, 0) ?: 0
        val indeterminate = extras?.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false) == true || progressMax <= 0
        val frac = if (!indeterminate && progressMax > 0) {
            (progress.toFloat() / progressMax.toFloat()).coerceIn(0f, 1f)
        } else 0f

        val displayTitle = title.ifBlank { InstalledAppsLoader.getAppLabel(this, sbn.packageName) }
        val displaySub = text.ifBlank { sub }.takeIf { it.isNotBlank() && it != displayTitle }

        // Reached 100% on a determinate download -> trigger completion animation ONCE
        if (!indeterminate && progressMax > 0 && progress >= progressMax) {
            if (activeDownloadCompletedKey == sbn.key) return true
            activeDownloadKey = null
            activeDownloadCompletedKey = sbn.key
            lastDownloadHighProgressPkg = null
            RealActionStore.download = RealGenericHandles(
                sbnKey = sbn.key,
                packageName = sbn.packageName,
                contentIntent = n.contentIntent,
                actions = emptyList(),
                clearable = sbn.isClearable
            )
            logPartCMetadata("download", sbn, n, "completed_reached_max")
            if (!isRebuild) {
                LiveIslandEngine.completeRealDownload(
                    sourceKey = "dl:${sbn.key}",
                    data = ActivityData(
                        realDlTitle = displayTitle,
                        realDlSub = displaySub,
                        hasContentIntent = n.contentIntent != null
                    )
                )
            }
            return true
        }

        val actions = extractGenericActions(n, limit = 2)
        val isNew = activeDownloadKey != sbn.key
        activeDownloadKey = sbn.key
        activeDownloadPkg = sbn.packageName
        activeDownloadTitle = displayTitle
        activeDownloadLastFrac = frac
        activeDownloadIndeterminate = indeterminate
        activeDownloadCompletedKey = null

        RealActionStore.download = RealGenericHandles(
            sbnKey = sbn.key,
            packageName = sbn.packageName,
            contentIntent = n.contentIntent,
            actions = actions,
            clearable = sbn.isClearable
        )
        logPartCMetadata("download", sbn, n, if (indeterminate) "indeterminate" else "progress_${(frac * 100).toInt()}pct")

        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.DOWNLOAD,
            sourceKey = "dl:${sbn.key}",
            data = ActivityData(
                dlProgress = frac,
                paused = combined.contains("paused"),
                realDlTitle = displayTitle,
                realDlSub = displaySub,
                realDlIndeterminate = indeterminate,
                realDlHasPercent = !indeterminate && progressMax > 0,
                realDlActions = actions.map { it.title },
                hasContentIntent = n.contentIntent != null
            ),
            triggerPeek = !isRebuild && isNew,
            quiet = isRebuild || !isNew
        )
        return true
    }

    // ---- 9. DELIVERY (STAGE 3 PART C) ----

    private fun tryHandleDeliveryNotification(
        sbn: StatusBarNotification,
        n: Notification,
        isRebuild: Boolean
    ): Boolean {
        val settings = LiveIslandEngine.state.value.settings
        val appName = InstalledAppsLoader.getAppLabel(this, sbn.packageName)

        // Even if PackageManager cannot see the app, remember known delivery apps seen from notifications
        if (DeliveryTracker.isKnownDeliveryApp(sbn.packageName, appName)) {
            DeliveryTracker.recordDetectedApp(sbn.packageName, appName)
        }

        val isOngoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val extras = n.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val sub = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val body = when {
            text.isNotBlank() -> text
            bigText.isNotBlank() -> bigText
            sub.isNotBlank() -> sub
            else -> ""
        }

        val isChatOrMessage = n.category == Notification.CATEGORY_MESSAGE ||
            n.category == Notification.CATEGORY_EMAIL ||
            extras?.getParcelableArray(Notification.EXTRA_MESSAGES) != null

        val progress = extras?.getInt(Notification.EXTRA_PROGRESS, 0) ?: 0
        val progressMax = extras?.getInt(Notification.EXTRA_PROGRESS_MAX, 0) ?: 0
        val indeterminate = extras?.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false) == true
        val realProgress: Float? = if (!indeterminate && progressMax > 0) {
            (progress.toFloat() / progressMax.toFloat()).coerceIn(0f, 1f)
        } else null

        val actions = extractGenericActions(n, limit = 2)
        val input = DeliveryNotificationInput(
            sbnKey = sbn.key,
            packageName = sbn.packageName,
            appLabel = appName,
            title = title,
            body = body,
            subText = sub,
            isOngoing = isOngoing,
            isChatOrMessage = isChatOrMessage,
            isPackageAllowed = settings.isPackageAllowed(sbn.packageName),
            realProgress = realProgress,
            actionTitles = actions.map { it.title },
            hasContentIntent = n.contentIntent != null
        )

        when (val decision = DeliveryTracker.evaluateNotification(input, settings)) {
            is DeliveryDecision.RejectDisabled -> {
                val next = DeliveryTracker.removeOrdersForPackage(sbn.packageName, SystemClock.elapsedRealtime())
                publishDeliveryPrimary(next, isRebuild = isRebuild, isNew = false)
                if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Ignored: disabled in Delivery apps")
                return true
            }
            is DeliveryDecision.RejectPromo -> {
                if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Ignored: delivery promotion or offer")
                return true
            }
            is DeliveryDecision.Suggest -> {
                DeliveryTracker.recordSuggestedApp(decision.packageName, decision.appLabel, settings)
                return false
            }
            is DeliveryDecision.Ignore -> {
                return false
            }
            is DeliveryDecision.Accept -> {
                val parsed = decision.parsed
                // If an ongoing delivery arrived from an allowed app not yet in the Delivery apps list, suggest it (never auto-add)
                if (!DeliveryTracker.isInDeliveryAppsList(sbn.packageName, appName, settings)) {
                    DeliveryTracker.recordSuggestedApp(sbn.packageName, appName, settings)
                }
                val appIcon = InstalledAppsLoader.getAppIconBitmap(this, sbn.packageName)
                val handles = RealGenericHandles(
                    sbnKey = sbn.key,
                    packageName = sbn.packageName,
                    contentIntent = n.contentIntent,
                    actions = actions,
                    clearable = sbn.isClearable
                )
                val nowMs = SystemClock.elapsedRealtime()
                val (primary, isNew) = DeliveryTracker.upsertOrder(
                    parsed = parsed,
                    appIcon = appIcon,
                    handles = handles,
                    nowElapsedMs = nowMs
                )
                logPartCMetadata("delivery", sbn, n, if (isNew) "active_new" else "active_update")
                if (!isRebuild) NotificationReportStore.recordPosted(sbn, "Handled: delivery")
                publishDeliveryPrimary(primary, isRebuild = isRebuild, isNew = isNew || parsed.isDelivered)
                return true
            }
        }
    }

    private fun publishDeliveryPrimary(
        primary: TrackedDeliveryOrder?,
        isRebuild: Boolean,
        isNew: Boolean
    ) {
        if (primary == null) {
            clearDeliveryActivity()
            return
        }
        activeDeliveryKey = primary.sbnKey
        RealActionStore.delivery = primary.handles
        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.DELIVERY,
            sourceKey = "delivery:${primary.sbnKey}",
            data = primary.toActivityData(),
            triggerPeek = !isRebuild && isNew,
            quiet = isRebuild || !isNew
        )
    }

    // ---- LIVE SPORTS SCORES ----

    private fun tryHandleLiveScoreNotification(sbn: StatusBarNotification, n: Notification, isRebuild: Boolean): Boolean {
        val settings = LiveIslandEngine.state.value.settings
        if (!settings.isActivityEnabled("sports")) return false
        val parsed = LiveScoreNotificationParser.parse(this, sbn, n) ?: return false

        val appName = InstalledAppsLoader.getAppLabel(this, sbn.packageName)
        val appIcon = InstalledAppsLoader.getAppIconBitmap(this, sbn.packageName)
        val isNew = !activeScoreKeys.contains(sbn.key)
        activeScoreKeys.add(sbn.key)
        activeScoreKey = sbn.key

        val nowSec = SystemClock.elapsedRealtime() / 1000.0
        val existing = LiveIslandEngine.state.value.activities[ActivityKind.SCORE]
        var eventWord: String? = existing?.realScoreEventWord?.takeIf { (existing.realScoreEventUntilSec) > nowSec }
        var eventDetail: String? = if (eventWord != null) existing?.realScoreEventDetail else null
        var eventUntil: Double = if (eventWord != null) (existing?.realScoreEventUntilSec ?: 0.0) else 0.0
        var hasNewEvent = false

        val sig = parsed.eventSignature
        if (parsed.eventWord != null && sig != null && !isRebuild) {
            if (seenScoreEventSigs.add(sig)) {
                if (seenScoreEventSigs.size > 50) {
                    val it = seenScoreEventSigs.iterator()
                    if (it.hasNext()) { it.next(); it.remove() }
                }
                eventWord = parsed.eventWord
                eventDetail = parsed.eventDetail
                eventUntil = nowSec + 3.2
                hasNewEvent = true
            }
        }

        val handles = RealGenericHandles(
            sbnKey = sbn.key,
            packageName = sbn.packageName,
            contentIntent = n.contentIntent,
            actions = extractGenericActions(n, limit = 2),
            clearable = sbn.isClearable
        )

        LiveIslandEngine.upsertLiveScoreMatch(
            sbnKey = sbn.key,
            data = ActivityData(
                realAppName = appName,
                realAppIcon = appIcon,
                realScoreSport = parsed.sport,
                realScoreCompetition = parsed.competition,
                realScoreTeamA = parsed.teamA,
                realScoreTeamB = parsed.teamB,
                realScoreValA = parsed.scoreA,
                realScoreValB = parsed.scoreB,
                realScorePeriod = parsed.oversOrPeriod,
                realScoreStatus = parsed.statusLine,
                realScoreScorers = parsed.scorers,
                realScoreEventWord = eventWord,
                realScoreEventDetail = eventDetail,
                realScoreEventUntilSec = eventUntil,
                realScoreLogo = parsed.logoBitmap,
                hasContentIntent = n.contentIntent != null
            ),
            handles = handles,
            triggerPeek = !isRebuild && (isNew || hasNewEvent),
            quiet = isRebuild || (!isNew && !hasNewEvent)
        )
        return true
    }

    // ---- GROUP 2: RIDES & TRAVEL (TAXI AND RIDE, FLIGHT, TRAIN AND BUS) ----

    private fun tryHandleRideNotification(
        sbn: StatusBarNotification,
        n: Notification,
        isRebuild: Boolean
    ): Boolean {
        val appName = InstalledAppsLoader.getAppLabel(this, sbn.packageName)
        val isTracked = activeRideKey == sbn.key
        val outcome = TravelNotificationParser.parseRide(this, sbn, n, appName, isTracked)
        if (outcome is TravelParseOutcome.NotApplicable) return false

        val extrasKeys = TravelNotificationParser.extractExtrasKeys(n)
        val actionCount = n.actions?.size ?: 0
        val settings = LiveIslandEngine.state.value.settings
        if (!settings.isActivityEnabled("ride")) {
            clearRideActivity()
            if (!isRebuild) {
                ProblemReportStore.recordTravelNotification(
                    kind = "ride",
                    packageName = sbn.packageName,
                    category = n.category,
                    flags = n.flags,
                    extrasKeys = extrasKeys,
                    actionCount = actionCount,
                    shown = false,
                    reason = "activity switch OFF under Activities"
                )
            }
            return true
        }

        when (outcome) {
            is TravelParseOutcome.Unreadable -> {
                if (isTracked) clearRideActivity()
                if (!isRebuild) {
                    ProblemReportStore.recordTravelNotification(
                        kind = "ride",
                        packageName = sbn.packageName,
                        category = n.category,
                        flags = n.flags,
                        extrasKeys = extrasKeys,
                        actionCount = actionCount,
                        shown = false,
                        reason = "unreadable: ${outcome.reason}"
                    )
                }
                return true
            }
            is TravelParseOutcome.Parsed -> {
                val parsed = outcome.data
                val appIcon = InstalledAppsLoader.getAppIconBitmap(this, sbn.packageName)
                val actions = extractGenericActions(n, limit = 2)
                val isNew = activeRideKey != sbn.key
                activeRideKey = sbn.key
                RealActionStore.ride = RealGenericHandles(
                    sbnKey = sbn.key,
                    packageName = sbn.packageName,
                    contentIntent = n.contentIntent,
                    actions = actions,
                    clearable = sbn.isClearable
                )
                if (!isRebuild) {
                    ProblemReportStore.recordTravelNotification(
                        kind = "ride",
                        packageName = sbn.packageName,
                        category = n.category,
                        flags = n.flags,
                        extrasKeys = extrasKeys,
                        actionCount = actionCount,
                        shown = true,
                        reason = "shown (fields: ${parsed.presentFields.joinToString(", ")})"
                    )
                }
                LiveIslandEngine.upsertActivity(
                    kind = ActivityKind.RIDE,
                    sourceKey = "ride:${sbn.key}",
                    data = ActivityData(
                        realAppName = appName,
                        realAppIcon = appIcon,
                        realRideDriver = parsed.driverName,
                        realRideCar = parsed.carModel,
                        realRidePlate = parsed.plate,
                        realRideMinutes = parsed.pickupMinutes,
                        realRideArrived = parsed.arrived,
                        realRideProgress = parsed.progress,
                        realRideDestination = parsed.destination,
                        realRideHeadline = parsed.headline,
                        realRideDetail = parsed.detail,
                        realRideActions = actions.map { it.title },
                        hasContentIntent = n.contentIntent != null
                    ),
                    triggerPeek = !isRebuild && (isNew || parsed.arrived),
                    quiet = isRebuild || (!isNew && !parsed.arrived)
                )
                return true
            }
            TravelParseOutcome.NotApplicable -> return false
        }
    }

    private fun tryHandleFlightNotification(
        sbn: StatusBarNotification,
        n: Notification,
        isRebuild: Boolean
    ): Boolean {
        val appName = InstalledAppsLoader.getAppLabel(this, sbn.packageName)
        val isTracked = activeFlightKey == sbn.key
        val outcome = TravelNotificationParser.parseFlight(this, sbn, n, appName, isTracked)
        if (outcome is TravelParseOutcome.NotApplicable) return false

        val extrasKeys = TravelNotificationParser.extractExtrasKeys(n)
        val actionCount = n.actions?.size ?: 0
        val settings = LiveIslandEngine.state.value.settings
        if (!settings.isActivityEnabled("flight")) {
            clearFlightActivity()
            if (!isRebuild) {
                ProblemReportStore.recordTravelNotification(
                    kind = "flight",
                    packageName = sbn.packageName,
                    category = n.category,
                    flags = n.flags,
                    extrasKeys = extrasKeys,
                    actionCount = actionCount,
                    shown = false,
                    reason = "activity switch OFF under Activities"
                )
            }
            return true
        }

        when (outcome) {
            is TravelParseOutcome.Unreadable -> {
                if (isTracked) clearFlightActivity()
                if (!isRebuild) {
                    ProblemReportStore.recordTravelNotification(
                        kind = "flight",
                        packageName = sbn.packageName,
                        category = n.category,
                        flags = n.flags,
                        extrasKeys = extrasKeys,
                        actionCount = actionCount,
                        shown = false,
                        reason = "unreadable: ${outcome.reason}"
                    )
                }
                return true
            }
            is TravelParseOutcome.Parsed -> {
                val parsed = outcome.data
                val appIcon = InstalledAppsLoader.getAppIconBitmap(this, sbn.packageName)
                val actions = extractGenericActions(n, limit = 2)
                val isNew = activeFlightKey != sbn.key
                activeFlightKey = sbn.key
                RealActionStore.flight = RealGenericHandles(
                    sbnKey = sbn.key,
                    packageName = sbn.packageName,
                    contentIntent = n.contentIntent,
                    actions = actions,
                    clearable = sbn.isClearable
                )
                if (!isRebuild) {
                    ProblemReportStore.recordTravelNotification(
                        kind = "flight",
                        packageName = sbn.packageName,
                        category = n.category,
                        flags = n.flags,
                        extrasKeys = extrasKeys,
                        actionCount = actionCount,
                        shown = true,
                        reason = "shown (fields: ${parsed.presentFields.joinToString(", ")})"
                    )
                }
                LiveIslandEngine.upsertActivity(
                    kind = ActivityKind.FLIGHT,
                    sourceKey = "flight:${sbn.key}",
                    data = ActivityData(
                        realAppName = appName,
                        realAppIcon = appIcon,
                        realFlightNumber = parsed.flightNumber,
                        realFlightGate = parsed.gate,
                        realFlightBoarding = parsed.boarding,
                        realFlightDeparture = parsed.departureTime,
                        realFlightArrival = parsed.arrivalTime,
                        realFlightProgress = parsed.progress,
                        realFlightActions = actions.map { it.title },
                        hasContentIntent = n.contentIntent != null
                    ),
                    triggerPeek = !isRebuild && isNew,
                    quiet = isRebuild || !isNew
                )
                return true
            }
            TravelParseOutcome.NotApplicable -> return false
        }
    }

    private fun tryHandleTransitNotification(
        sbn: StatusBarNotification,
        n: Notification,
        isRebuild: Boolean
    ): Boolean {
        val appName = InstalledAppsLoader.getAppLabel(this, sbn.packageName)
        val isTracked = activeTransitKey == sbn.key
        val outcome = TravelNotificationParser.parseTransit(this, sbn, n, appName, isTracked)
        if (outcome is TravelParseOutcome.NotApplicable) return false

        val extrasKeys = TravelNotificationParser.extractExtrasKeys(n)
        val actionCount = n.actions?.size ?: 0
        val settings = LiveIslandEngine.state.value.settings
        if (!settings.isActivityEnabled("transit")) {
            clearTransitActivity()
            if (!isRebuild) {
                ProblemReportStore.recordTravelNotification(
                    kind = "transit",
                    packageName = sbn.packageName,
                    category = n.category,
                    flags = n.flags,
                    extrasKeys = extrasKeys,
                    actionCount = actionCount,
                    shown = false,
                    reason = "activity switch OFF under Activities"
                )
            }
            return true
        }

        when (outcome) {
            is TravelParseOutcome.Unreadable -> {
                if (isTracked) clearTransitActivity()
                if (!isRebuild) {
                    ProblemReportStore.recordTravelNotification(
                        kind = "transit",
                        packageName = sbn.packageName,
                        category = n.category,
                        flags = n.flags,
                        extrasKeys = extrasKeys,
                        actionCount = actionCount,
                        shown = false,
                        reason = "unreadable: ${outcome.reason}"
                    )
                }
                return true
            }
            is TravelParseOutcome.Parsed -> {
                val parsed = outcome.data
                val appIcon = InstalledAppsLoader.getAppIconBitmap(this, sbn.packageName)
                val actions = extractGenericActions(n, limit = 2)
                val isNew = activeTransitKey != sbn.key
                activeTransitKey = sbn.key
                RealActionStore.transit = RealGenericHandles(
                    sbnKey = sbn.key,
                    packageName = sbn.packageName,
                    contentIntent = n.contentIntent,
                    actions = actions,
                    clearable = sbn.isClearable
                )
                if (!isRebuild) {
                    ProblemReportStore.recordTravelNotification(
                        kind = "transit",
                        packageName = sbn.packageName,
                        category = n.category,
                        flags = n.flags,
                        extrasKeys = extrasKeys,
                        actionCount = actionCount,
                        shown = true,
                        reason = "shown (fields: ${parsed.presentFields.joinToString(", ")})"
                    )
                }
                LiveIslandEngine.upsertActivity(
                    kind = ActivityKind.TRANSIT,
                    sourceKey = "transit:${sbn.key}",
                    data = ActivityData(
                        realAppName = appName,
                        realAppIcon = appIcon,
                        realTransitName = parsed.name,
                        realTransitPlatform = parsed.platform,
                        realTransitDeparture = parsed.departureTime,
                        realTransitStatus = parsed.status,
                        realTransitLate = parsed.isLate,
                        realTransitProgress = parsed.progress,
                        realTransitActions = actions.map { it.title },
                        hasContentIntent = n.contentIntent != null
                    ),
                    triggerPeek = !isRebuild && isNew,
                    quiet = isRebuild || !isNew
                )
                return true
            }
            TravelParseOutcome.NotApplicable -> return false
        }
    }

    // ---- Part C Helpers & Metadata-Only Debug Log ----

    private fun extractGenericActions(n: Notification, limit: Int): List<RealGenericAction> =
        n.actions
            ?.mapNotNull { act ->
                val label = act.title?.toString()?.trim()
                val pi = act.actionIntent
                if (!label.isNullOrEmpty() && pi != null) RealGenericAction(label, pi) else null
            }
            ?.take(limit)
            .orEmpty()

    private fun hasProgressBar(extras: android.os.Bundle?): Boolean {
        if (extras == null) return false
        val hasMax = extras.containsKey(Notification.EXTRA_PROGRESS_MAX)
        val maxVal = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val indet = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        return (hasMax && maxVal > 0) || indet
    }

    private fun isRealDownloadNotification(sbn: StatusBarNotification, n: Notification): Boolean {
        val pkg = sbn.packageName
        if (pkg == "com.android.providers.downloads" || pkg == "com.android.providers.downloads.ui") {
            return true
        }
        val extras = n.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.lowercase().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.lowercase().orEmpty()
        val sub = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.lowercase().orEmpty()
        val channel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) n.channelId?.lowercase().orEmpty() else ""
        val combined = "$title $text $sub $channel"

        val exclude = listOf(
            "upload", "backing up", "backup", "syncing", "scanning", "extracting",
            "compressing", "exporting", "casting", "playing", "recording", "workout"
        )
        if (exclude.any { combined.contains(it) }) return false

        if (InstalledAppsLoader.isBrowserOrDownloadPackage(this, pkg)) return true

        val downloadSignals = listOf("download", "downloading", "saving file", "fetching", "mb/s", "kb/s")
        return downloadSignals.any { combined.contains(it) }
    }

    private fun looksLikeStopwatchNotification(n: Notification): Boolean {
        val extras = n.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.lowercase().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.lowercase().orEmpty()
        val actionTitles = n.actions?.mapNotNull { it.title?.toString()?.lowercase() }.orEmpty()
        val combined = "$title $text"
        if (combined.contains("timer")) return false
        return combined.contains("stopwatch") || actionTitles.any { it == "lap" || it.contains("lap") }
    }

    private fun looksLikeAlarmOrUpcomingNotification(n: Notification): Boolean {
        val extras = n.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.lowercase().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.lowercase().orEmpty()
        val actionTitles = n.actions?.mapNotNull { it.title?.toString()?.lowercase() }.orEmpty()
        val combined = "$title $text"
        return combined.contains("alarm") ||
            combined.contains("upcoming") ||
            combined.contains("snooz") ||
            actionTitles.any { it.contains("snooze") || it.contains("dismiss now") }
    }

    private fun parseRealStopwatchSeconds(extras: android.os.Bundle?): Float? {
        if (extras == null) return null
        val fields = listOf(
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        )
        val hmsRegex = Regex("""\b(\d{1,2}):([0-5]\d):([0-5]\d)(?:\.(\d{1,2}))?\b""")
        val msRegex = Regex("""\b(\d{1,3}):([0-5]\d)(?:\.(\d{1,2}))?\b""")
        for (raw in fields) {
            if (raw.isNullOrBlank()) continue
            hmsRegex.find(raw)?.let { m ->
                val h = m.groupValues[1].toIntOrNull() ?: return@let
                val min = m.groupValues[2].toIntOrNull() ?: return@let
                val sec = m.groupValues[3].toIntOrNull() ?: return@let
                val cs = m.groupValues[4].padEnd(2, '0').take(2).toIntOrNull() ?: 0
                return h * 3600f + min * 60f + sec + cs / 100f
            }
            msRegex.find(raw)?.let { m ->
                val min = m.groupValues[1].toIntOrNull() ?: return@let
                val sec = m.groupValues[2].toIntOrNull() ?: return@let
                val cs = m.groupValues[3].padEnd(2, '0').take(2).toIntOrNull() ?: 0
                return min * 60f + sec + cs / 100f
            }
        }
        return null
    }

    private fun extractNotificationBitmap(n: Notification): android.graphics.Bitmap? {
        return try {
            val large = n.getLargeIcon()?.loadDrawable(this)
            if (large != null) {
                InstalledAppsLoader.drawableToBitmap(large, 96)?.let { return it }
            }
            val small = n.smallIcon?.loadDrawable(this)
            if (small != null) {
                InstalledAppsLoader.drawableToBitmap(small, 96)?.let { return it }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Metadata-only debug log (strictly NO message text, NO title/body strings, NO action label strings).
     */
    private fun logPartCMetadata(
        kindHint: String,
        sbn: StatusBarNotification,
        n: Notification,
        result: String
    ) {
        val extrasKeys = try {
            n.extras?.keySet()?.sorted()?.joinToString(",") ?: ""
        } catch (_: Throwable) {
            ""
        }
        val actionTitlesCount = n.actions?.count { !it.title.isNullOrBlank() } ?: 0
        val hasCustomViews = @Suppress("DEPRECATION") (n.contentView != null || n.bigContentView != null)
        LumaLog.d(
            "NovaPartC",
            "kind=$kindHint pkg=${sbn.packageName} category=${n.category} " +
                "flags=0x${Integer.toHexString(n.flags)} extrasKeys=[$extrasKeys] " +
                "actionTitlesCount=$actionTitlesCount customViews=$hasCustomViews result=$result"
        )
    }

    private fun clearPartCTrackingOnly() {
        activeStopwatchKey = null
        activeStopwatchStartWallMs = 0L
        activeStopwatchPausedSec = -1f
        activeStopwatchRunning = false
        activeAlarmKey = null
        activeDownloadKey = null
        activeDownloadPkg = null
        activeDownloadTitle = null
        activeDownloadLastFrac = 0f
        activeDownloadIndeterminate = false
        activeDownloadCompletedKey = null
        lastDownloadHighProgressPkg = null
        lastDownloadHighProgressElapsedMs = 0L
        activeDeliveryKey = null
        DeliveryTracker.clearAll()
        activeRideKey = null
        activeFlightKey = null
        activeTransitKey = null
        activeTransferKey = null
        activeNavKey = null
        activeScoreKey = null
    }

    private fun tryHandleTransferNotification(
        sbn: StatusBarNotification,
        n: Notification,
        isRebuild: Boolean
    ): Boolean {
        val isTracked = activeTransferKey == sbn.key
        if (!isTracked && !TransferNotificationParser.isCandidate(sbn, n)) return false

        val settings = LiveIslandEngine.state.value.settings
        val extrasKeys = TravelNotificationParser.extractExtrasKeys(n)
        val rawActions = n.actions.orEmpty()
        if (!settings.enabled || !settings.isActivityEnabled("transfer")) {
            ProblemReportStore.recordAccessoryEvent(
                indicator = "transfer",
                event = "pkg=${sbn.packageName} cat=${n.category ?: "none"} actions=${rawActions.size} keys=${extrasKeys.size}",
                shown = false,
                reason = if (!settings.enabled) "LUMA off" else "File transfer switch off"
            )
            return true
        }

        val parsed = TransferNotificationParser.parse(sbn, n)
        if (parsed == null) {
            ProblemReportStore.recordAccessoryEvent(
                indicator = "transfer",
                event = "pkg=${sbn.packageName} cat=${n.category ?: "none"} flags=0x${n.flags.toString(16)} actions=${rawActions.size} keys=${extrasKeys.size}",
                shown = false,
                reason = "No readable transfer fields — showing nothing"
            )
            return false
        }

        val appName = InstalledAppsLoader.getAppLabel(this, sbn.packageName)
        val appIcon = InstalledAppsLoader.getAppIconBitmap(this, sbn.packageName)
        val actionList = rawActions.mapNotNull { act ->
            val title = act.title?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val pi = act.actionIntent ?: return@mapNotNull null
            RealGenericAction(title = title, intent = pi)
        }
        val cancelLabel = parsed.cancelActionIndex?.let { idx ->
            rawActions.getOrNull(idx)?.title?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        }
        val orderedActions = if (parsed.cancelActionIndex != null) {
            val cancelAct = rawActions.getOrNull(parsed.cancelActionIndex)?.let { a ->
                val t = a.title?.toString()?.trim()
                val pi = a.actionIntent
                if (!t.isNullOrEmpty() && pi != null) RealGenericAction(t, pi) else null
            }
            if (cancelAct != null) listOf(cancelAct) + actionList.filter { it.title != cancelAct.title } else actionList
        } else {
            actionList
        }

        activeTransferKey = sbn.key
        RealActionStore.transfer = RealGenericHandles(
            sbnKey = sbn.key,
            packageName = sbn.packageName,
            contentIntent = n.contentIntent,
            actions = orderedActions,
            clearable = sbn.isClearable
        )

        val isComplete = parsed.state == TransferNotificationParser.TransferState.COMPLETE
        val isFailed = parsed.state == TransferNotificationParser.TransferState.FAILED
        val isNewOrStatusChange = !isTracked || isComplete || isFailed

        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.TRANSFER,
            sourceKey = "transfer:${sbn.key}",
            data = ActivityData(
                realAppName = appName,
                realAppIcon = appIcon,
                hasContentIntent = n.contentIntent != null,
                transferFileName = parsed.fileName,
                transferPeer = parsed.peerName,
                transferDirection = parsed.directionLabel,
                transferPercent = parsed.percent,
                transferIndeterminate = parsed.indeterminate,
                transferComplete = isComplete,
                transferFailed = isFailed,
                transferCancelLabel = cancelLabel,
                transferActions = orderedActions.map { it.title }
            ),
            triggerPeek = !isRebuild && isNewOrStatusChange,
            quiet = isRebuild || !isNewOrStatusChange
        )

        ProblemReportStore.recordAccessoryEvent(
            indicator = "transfer",
            event = "pkg=${sbn.packageName} state=${parsed.state.name} pct=${parsed.percent ?: "none"} actions=${orderedActions.size}",
            shown = true,
            reason = "File transfer ${parsed.state.name.lowercase()} shown"
        )
        return true
    }

    private fun clearStopwatchActivity() {
        activeStopwatchKey = null
        activeStopwatchStartWallMs = 0L
        activeStopwatchPausedSec = -1f
        activeStopwatchRunning = false
        RealActionStore.stopwatch = null
        LiveIslandEngine.removeBySource(ActivityKind.STOPWATCH)
    }

    private fun clearAlarmActivity() {
        activeAlarmKey = null
        RealActionStore.alarm = null
        LiveIslandEngine.removeBySource(ActivityKind.ALARM)
    }

    private fun clearDownloadActivity() {
        activeDownloadKey = null
        activeDownloadPkg = null
        activeDownloadTitle = null
        activeDownloadLastFrac = 0f
        activeDownloadIndeterminate = false
        RealActionStore.download = null
        LiveIslandEngine.removeBySource(ActivityKind.DOWNLOAD)
    }

    private fun clearDeliveryActivity() {
        activeDeliveryKey = null
        DeliveryTracker.clearAll()
        RealActionStore.delivery = null
        LiveIslandEngine.removeBySource(ActivityKind.DELIVERY)
    }

    private fun clearRideActivity() {
        activeRideKey = null
        RealActionStore.ride = null
        LiveIslandEngine.removeBySource(ActivityKind.RIDE)
    }

    private fun clearFlightActivity() {
        activeFlightKey = null
        RealActionStore.flight = null
        LiveIslandEngine.removeBySource(ActivityKind.FLIGHT)
    }

    private fun clearTransitActivity() {
        activeTransitKey = null
        RealActionStore.transit = null
        LiveIslandEngine.removeBySource(ActivityKind.TRANSIT)
    }

    private fun clearTransferActivity() {
        activeTransferKey = null
        RealActionStore.transfer = null
        LiveIslandEngine.removeBySource(ActivityKind.TRANSFER)
    }

    private fun clearNavigationActivity() {
        activeNavKey = null
        RealActionStore.navigation = null
        LiveIslandEngine.removeBySource(ActivityKind.NAV)
    }

    private fun clearLiveScoreActivity() {
        activeScoreKey = null
        activeScoreKeys.clear()
        LiveIslandEngine.clearLiveScoreMatches()
    }

    // ---- Helpers ----

    private fun isCallNotification(n: Notification): Boolean {
        if (n.category == Notification.CATEGORY_CALL) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val extras = n.extras ?: return false
            if (extras.containsKey(Notification.EXTRA_CALL_TYPE) ||
                extras.containsKey(Notification.EXTRA_ANSWER_INTENT) ||
                extras.containsKey(Notification.EXTRA_DECLINE_INTENT) ||
                extras.containsKey(Notification.EXTRA_HANG_UP_INTENT)
            ) {
                return true
            }
        }
        return false
    }

    private fun isMediaNotification(sbn: StatusBarNotification, n: Notification): Boolean {
        if (n.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true) return true
        val template = n.extras?.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        if (template.contains("MediaStyle", ignoreCase = true)) return true
        if (MediaSessionTracker.isMediaSessionPackage(sbn.packageName)) {
            val isOngoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
                (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
            if (isOngoing || n.category == Notification.CATEGORY_TRANSPORT) return true
        }
        return false
    }

    private fun computeInitials(name: String): String {
        val cleaned = name.trim()
        val words = cleaned.split(Regex("\\s+")).filter { w -> w.any { it.isLetter() } }
        return when {
            words.size >= 2 -> "${words[0].first { it.isLetter() }.uppercaseChar()}${words[1].first { it.isLetter() }.uppercaseChar()}"
            words.size == 1 -> words[0].first { it.isLetter() }.uppercaseChar().toString()
            else -> ""
        }
    }

    private fun abs(v: Long): Long = if (v < 0L) -v else v
}
