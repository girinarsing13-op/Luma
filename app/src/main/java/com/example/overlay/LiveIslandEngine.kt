package com.example.overlay

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.NotificationManager
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.example.model.ActivityKind
import com.example.model.LandscapeMode
import com.example.model.MusicWaveMotion
import com.example.model.NotifBehaviour
import com.example.model.NovaSettings
import com.example.model.SoundMode
import com.example.state.ActivityData
import com.example.state.IslandMode
import com.example.state.IslandModel
import com.example.state.PeekState
import com.example.state.hasMediumView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class LiveOverlayState(
    val settings: NovaSettings = NovaSettings(),
    val activities: Map<ActivityKind, ActivityData> = emptyMap(),
    val sourceKeys: Map<ActivityKind, String> = emptyMap(),
    val focus: ActivityKind? = null,
    val openKind: ActivityKind? = null,
    val navRoutePinned: Boolean = false,
    val peek: PeekState? = null,
    val isLandscape: Boolean = false,
    val isDeviceLocked: Boolean = false,
    val isScreenOff: Boolean = false,
    val suppressForInAppDemo: Boolean = false,
    val forceIdleForPositioning: Boolean = false,
    val slideDir: Int = 0
) {
    fun priorityOf(kind: ActivityKind): Int {
        val d = activities[kind]
        return if (kind == ActivityKind.ALARM && d?.alarmState == "snoozed") 35 else kind.basePriority
    }

    fun activeList(): List<ActivityKind> = activities.keys
        .filter { settings.isActivityEnabled(it.actKey) }
        .sortedByDescending { priorityOf(it) }

    fun urgentKind(list: List<ActivityKind>): ActivityKind? = list.find { id ->
        val a = activities[id]
        a != null && !a.tucked && a.done == null &&
            (id == ActivityKind.INCOMING || (id == ActivityKind.ALARM && a.alarmState == "ringing"))
    }

    fun primaryKind(list: List<ActivityKind>): ActivityKind? {
        if (list.isEmpty()) return null
        val top = list.first()
        val f = focus
        if (f != null && list.contains(f) && (priorityOf(top) < 90 || activities[top]?.tucked == true)) {
            return f
        }
        return top
    }

    fun islandModel(): IslandModel {
        if (!settings.enabled || suppressForInAppDemo) {
            return IslandModel(IslandMode.HIDDEN)
        }
        val list = activeList()
        if (isLandscape) {
            if (openKind != null && list.contains(openKind)) {
                return IslandModel(IslandMode.EXPANDED, primary = openKind, userOpened = true)
            }
            if (settings.landAlerts) {
                val id = urgentKind(list) ?: peek?.kind?.takeIf { list.contains(it) && it.landscapeGlance }
                if (id != null) return IslandModel(IslandMode.GLANCE, primary = id)
            }
            // Running activities (music, call, maps, timer) also show in the sideways vertical pill
            if (settings.land != LandscapeMode.HIDE) {
                val live = primaryKind(list)?.takeIf {
                    it == ActivityKind.ONGOING || it == ActivityKind.VIDEOCALL ||
                        it == ActivityKind.NAV || it == ActivityKind.MUSIC || it == ActivityKind.TIMER
                }
                if (live != null) return IslandModel(IslandMode.COMPACT, primary = live)
            }
            return IslandModel(if (settings.land == LandscapeMode.HIDE) IslandMode.HIDDEN else IslandMode.REST)
        }
        val ringing = urgentKind(list)
        if (ringing != null) {
            val d = activities[ringing]
            if (d != null) {
                return IslandModel(if (hasMediumView(ringing, d)) IslandMode.MEDIUM else IslandMode.BANNER, primary = ringing)
            }
        }
        if (navRoutePinned && list.contains(ActivityKind.NAV)) {
            return IslandModel(IslandMode.EXPANDED, primary = ActivityKind.NAV, userOpened = true)
        }
        if (openKind != null && list.contains(openKind)) {
            return IslandModel(IslandMode.EXPANDED, primary = openKind, userOpened = true)
        }
        val pk = peek
        if (pk != null && list.contains(pk.kind)) {
            val d = activities[pk.kind]
            if (d != null) {
                val small = pk.kind.slim ||
                    (pk.kind.settle && d.settled) ||
                    (pk.kind == ActivityKind.NOTIF && d.done == null && settings.behaviour == NotifBehaviour.COMPACT) ||
                    // Quick status changes only nudge the pill a little; tap or pull down for details
                    (d.done == null && pk.kind in QUICK_STATUS_KINDS)
                val mode = when {
                    small -> IslandMode.COMPACT
                    d.done != null || hasMediumView(pk.kind, d) -> IslandMode.MEDIUM
                    else -> IslandMode.BANNER
                }
                return IslandModel(mode, primary = pk.kind)
            }
        }
        val id = primaryKind(list)
            ?: return IslandModel(
                if (settings.showIdle || forceIdleForPositioning) IslandMode.IDLE else IslandMode.HIDDEN
            )
        val others = list.filter { it != id && !it.slim }
        val most = settings.maxLive
        return IslandModel(
            mode = IslandMode.COMPACT,
            primary = id,
            second = if (most > 1) others.getOrNull(0) else null,
            third = if (most > 2 && !id.slim) others.getOrNull(1) else null
        )
    }
}

private val QUICK_STATUS_KINDS = setOf(
    ActivityKind.AIRPLANE, ActivityKind.WIFI, ActivityKind.NFC, ActivityKind.FOCUS,
    ActivityKind.NETWORK, ActivityKind.HOTSPOT, ActivityKind.CAMERA, ActivityKind.MIC,
    ActivityKind.TORCH, ActivityKind.SCREENREC, ActivityKind.VOICEREC,
    ActivityKind.BLUETOOTH, ActivityKind.HEADPHONES, ActivityKind.EARBUDS,
    ActivityKind.DOWNLOAD, ActivityKind.CASTING
)

/**
 * Shared real-activity engine for the system overlay island over other apps.
 * Never shows sample names, numbers, routes, or deliveries.
 *
 * Stage 3 Part A device events:
 * - Charging & Low battery (<= 15%) from battery broadcasts
 * - Ring / Vibrate / Silent from AudioManager.RINGER_MODE_CHANGED_ACTION
 * - Do Not Disturb from NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED
 * - Unlock animation (ACTION_USER_PRESENT) & lock-screen padlock (ACTION_SCREEN_ON, Accessibility overlay only)
 * - Wired headphones (AudioManager.ACTION_HEADSET_PLUG)
 * - Bluetooth connect / disconnect (ACTION_ACL_CONNECTED / ACTION_ACL_DISCONNECTED, gated by BLUETOOTH_CONNECT)
 */
object LiveIslandEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(LiveOverlayState())
    val state: StateFlow<LiveOverlayState> = _state.asStateFlow()

    private var appContext: Context? = null
    private var receiversRegistered = false

    // Battery / charging tracking
    private var wasPlugged = false
    private var dismissedThisPlugSession = false
    private var lowBatAlerted = false

    // Sound / DND change tracking (prevents false flashes from initial sticky values)
    private var lastRingerMode: Int? = null
    private var lastDndOn: Boolean? = null

    // Wired headset tracking
    private var lastWiredHeadsetState: Int? = null

    // Bluetooth duplicate suppression
    private var lastBtSignature: String? = null
    private var lastBtEventSec: Double = 0.0

    // Unlock deduplication (plays strictly once per unlock)
    private var lastUnlockElapsedMs: Long = 0L

    // Multi-event rotation within a single Live Score activity slot (never stacks duplicate score slots)
    private data class LiveScoreSlotEntry(
        val key: String,
        val data: ActivityData,
        val handles: RealGenericHandles
    )
    private val liveScoreEntries = LinkedHashMap<String, LiveScoreSlotEntry>()
    private var liveScoreRotIndex: Int = 0
    private var lastLiveScoreRotSec: Double = 0.0

    private var lastTouchedSec = nowSec()
    private var timerJob: Job? = null

    // Toggle holdoff (1.5 s) so polled/echoed system state never flips a button the user just tapped
    private const val TOGGLE_HOLDOFF_MS = 1500L
    private var callMuteHoldUntilMs: Long = 0L
    private var callSpeakerHoldUntilMs: Long = 0L
    private var callHoldHoldUntilMs: Long = 0L
    private var torchLevelHoldUntilMs: Long = 0L
    private var torchOffHoldUntilMs: Long = 0L
    private var lastDirectSettingsPushMs: Long = 0L

    private fun nowSec(): Double = SystemClock.elapsedRealtime() / 1000.0

    private fun htmlFlashDurationSec(kind: ActivityKind): Double = when (kind) {
        ActivityKind.TIMERDONE -> 9.0
        ActivityKind.LOWBAT -> 6.0
        ActivityKind.MISSED -> 7.0
        ActivityKind.SOUND -> 2.4
        ActivityKind.FACEID -> 2.1
        ActivityKind.LOCK -> 1.8
        ActivityKind.BLUETOOTH -> 2.4
        ActivityKind.EARBUDS, ActivityKind.WATCH -> 3.0
        ActivityKind.NETWORK -> 3.0
        ActivityKind.AIRPLANE, ActivityKind.WIFI, ActivityKind.NFC, ActivityKind.FOCUS -> 3.0
        else -> 4.0
    }

    fun startMonitoring(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        updateLockState(ctx)

        // Seed current ringer & DND state so initial sticky broadcasts do not flash falsely
        if (lastRingerMode == null) {
            lastRingerMode = try {
                (ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.ringerMode
            } catch (_: Throwable) {
                null
            }
        }
        if (lastDndOn == null) {
            lastDndOn = readDndEnabled(ctx)
        }

        if (!receiversRegistered) {
            val filter = IntentFilter().apply {
                // Battery & power
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                // Screen & keyguard (ACTION_USER_PRESENT is registered directly on the running overlay service)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                // Sound mode (Focus mode / DND is handled by PrivacyAndSystemMonitor)
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
                // Wired headphones
                addAction(AudioManager.ACTION_HEADSET_PLUG)
                // Bluetooth ACL connect / disconnect
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            }
            try {
                ContextCompat.registerReceiver(ctx, systemReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
                receiversRegistered = true
            } catch (_: Throwable) {
            }
        }

        // Read current sticky battery state without triggering a fake plug-in peek if already charging
        try {
            val sticky = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (sticky != null) {
                handleBatteryIntent(ctx, sticky, initialRead = true)
            }
        } catch (_: Throwable) {
        }

        // Optional READ_PHONE_STATE tracker (only activates if user granted READ_PHONE_STATE)
        TelephonyStateTracker.start(ctx) { callState ->
            NovaNotificationListenerService.instance?.onTelephonyCallStateChanged(callState)
        }

        // Public Wi-Fi / Connectivity callbacks + Hotspot monitor
        NetworkAndHotspotMonitor.start(ctx)

        // Group 1 privacy & system indicators (Camera, Mic, Flashlight, Airplane, NFC, Focus)
        PrivacyAndSystemMonitor.start(ctx)

        // Group 3 accessories & sharing (Earbuds, Casting, Car, Smartwatch)
        AccessoriesAndSharingMonitor.start(ctx)

        // Sync active notifications & media sessions if NotificationListenerService is connected
        NovaNotificationListenerService.instance?.onSettingsOrEngineUpdated()
    }

    fun stopMonitoring() {
        timerJob?.cancel()
        timerJob = null
        AudioWaveEngine.stop()
        TelephonyStateTracker.stop()
        NetworkAndHotspotMonitor.stop()
        PrivacyAndSystemMonitor.stop()
        AccessoriesAndSharingMonitor.stop()
        val ctx = appContext
        if (receiversRegistered && ctx != null) {
            try {
                ctx.unregisterReceiver(systemReceiver)
            } catch (_: Throwable) {
            }
            receiversRegistered = false
        }
        if (ctx != null) {
            HeadsUpSuppressionController.restoreIfSuppressed(ctx)
        }
        wasPlugged = false
        dismissedThisPlugSession = false
        lowBatAlerted = false
        lastRingerMode = null
        lastDndOn = null
        lastWiredHeadsetState = null
        lastBtSignature = null
        RealActionStore.clearAllNotificationBacked()
        _state.update {
            it.copy(
                activities = emptyMap(),
                sourceKeys = emptyMap(),
                openKind = null,
                navRoutePinned = false,
                peek = null,
                focus = null
            )
        }
    }

    fun clearNotificationBackedActivities() {
        val toClear = setOf(
            ActivityKind.NOTIF,
            ActivityKind.INCOMING,
            ActivityKind.ONGOING,
            ActivityKind.VIDEOCALL,
            ActivityKind.MISSED,
            ActivityKind.MUSIC,
            ActivityKind.TIMER,
            ActivityKind.TIMERDONE,
            ActivityKind.STOPWATCH,
            ActivityKind.ALARM,
            ActivityKind.DOWNLOAD,
            ActivityKind.DELIVERY,
            ActivityKind.RIDE,
            ActivityKind.FLIGHT,
            ActivityKind.TRANSIT,
            ActivityKind.TRANSFER,
            ActivityKind.NAV,
            ActivityKind.SCORE
        )
        _state.update { cur ->
            val nextActs = cur.activities - toClear
            cur.copy(
                activities = nextActs,
                sourceKeys = cur.sourceKeys - toClear,
                openKind = cur.openKind?.takeIf { nextActs.containsKey(it) },
                navRoutePinned = cur.navRoutePinned && nextActs.containsKey(ActivityKind.NAV),
                peek = cur.peek?.takeIf { nextActs.containsKey(it.kind) },
                focus = cur.focus?.takeIf { nextActs.containsKey(it) }
            )
        }
        syncAudioWaveEngine()
        ensureTimerLoop()
    }

    fun updateSettings(settings: NovaSettings, fromDataStore: Boolean = false) {
        val nowMs = SystemClock.elapsedRealtime()
        if (fromDataStore && (nowMs - lastDirectSettingsPushMs) < TOGGLE_HOLDOFF_MS) {
            // Ignore lagging DataStore echoes right after a user tap so switches never flip back
            return
        }
        if (!fromDataStore) {
            lastDirectSettingsPushMs = nowMs
        }
        if (settings == _state.value.settings) {
            return
        }
        val ctx = appContext
        val btAllowed = ctx == null || NovaPermissions.isNearbyDevicesGranted(ctx)
        _state.update { cur ->
            val filteredActs = cur.activities.filterKeys { kind ->
                settings.isActivityEnabled(kind.actKey) &&
                    ((kind != ActivityKind.BLUETOOTH && kind != ActivityKind.EARBUDS && kind != ActivityKind.WATCH) || btAllowed) &&
                    (kind != ActivityKind.NOTIF || (!settings.dnd && settings.behaviour != NotifBehaviour.SILENT))
            }
            val filteredKeys = cur.sourceKeys.filterKeys { filteredActs.containsKey(it) }
            val openK = cur.openKind?.takeIf { filteredActs.containsKey(it) }
            val peekS = cur.peek?.takeIf { filteredActs.containsKey(it.kind) }
            val focusK = cur.focus?.takeIf { filteredActs.containsKey(it) }
            cur.copy(
                settings = settings,
                activities = filteredActs,
                sourceKeys = filteredKeys,
                openKind = openK,
                navRoutePinned = cur.navRoutePinned && filteredActs.containsKey(ActivityKind.NAV),
                peek = peekS,
                focus = focusK
            )
        }
        // Immediately remove active delivery cards from apps switched off in Delivery apps
        if (DeliveryTracker.activeOrderCount() > 0) {
            val remainingDelivery = DeliveryTracker.pruneForSettings(settings, nowMs)
            if (remainingDelivery == null) {
                RealActionStore.delivery = null
                removeBySource(ActivityKind.DELIVERY)
            } else {
                RealActionStore.delivery = remainingDelivery.handles
                upsertActivity(
                    kind = ActivityKind.DELIVERY,
                    sourceKey = "delivery:${remainingDelivery.sbnKey}",
                    data = remainingDelivery.toActivityData(),
                    triggerPeek = false,
                    quiet = true
                )
            }
        }
        // If charging was re-enabled while plugged in and not dismissed, refresh from sticky battery intent
        if (settings.enabled && settings.isActivityEnabled("charging") && receiversRegistered && ctx != null) {
            try {
                val sticky = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                if (sticky != null) handleBatteryIntent(ctx, sticky, initialRead = true)
            } catch (_: Throwable) {
            }
        }
        if (settings.enabled && ctx != null) {
            TelephonyStateTracker.start(ctx) { callState ->
                NovaNotificationListenerService.instance?.onTelephonyCallStateChanged(callState)
            }
            NovaNotificationListenerService.instance?.onSettingsOrEngineUpdated()
        }
        if (ctx != null) {
            HeadsUpSuppressionController.sync(ctx)
        }
        PrivacyAndSystemMonitor.onSettingsUpdated(settings)
        AccessoriesAndSharingMonitor.onSettingsUpdated(settings)
        LyricsRepository.clearIfDisabled(settings.lyricsEnabled)
        syncAudioWaveEngine()
        ensureTimerLoop()
    }

    fun setLandscape(landscape: Boolean) {
        if (_state.value.isLandscape == landscape) return
        _state.update { cur ->
            val drop = setOf(ActivityKind.SOUND, ActivityKind.FACEID, ActivityKind.LOCK)
            val remaining = cur.activities - drop
            cur.copy(
                isLandscape = landscape,
                activities = remaining,
                sourceKeys = cur.sourceKeys - drop,
                openKind = null,
                navRoutePinned = false,
                peek = null,
                focus = cur.focus?.takeIf { remaining.containsKey(it) }
            )
        }
    }

    fun setInAppState(suppressForDemo: Boolean, forceIdleForPositioning: Boolean) {
        val cur = _state.value
        if (cur.suppressForInAppDemo == suppressForDemo && cur.forceIdleForPositioning == forceIdleForPositioning) return
        _state.update {
            it.copy(
                suppressForInAppDemo = suppressForDemo,
                forceIdleForPositioning = forceIdleForPositioning,
                openKind = if (suppressForDemo) null else it.openKind
            )
        }
    }

    // ---- Shared live activity upsert / remove ----

    fun upsertActivity(
        kind: ActivityKind,
        sourceKey: String,
        data: ActivityData,
        triggerPeek: Boolean = true,
        quiet: Boolean = false
    ) {
        val st = _state.value
        val s = st.settings
        if (!s.enabled || !s.isActivityEnabled(kind.actKey)) return

        val nowMs = SystemClock.elapsedRealtime()
        if (kind == ActivityKind.TORCH && data.sysOn && nowMs < torchOffHoldUntilMs) {
            // Ignore stale torch=ON echo right after the user turned the flashlight off
            return
        }
        val existing = st.activities[kind]
        val incomingData = when {
            (kind == ActivityKind.ONGOING || kind == ActivityKind.VIDEOCALL) && existing != null -> data.copy(
                muted = if (nowMs < callMuteHoldUntilMs) existing.muted else data.muted,
                speaker = if (nowMs < callSpeakerHoldUntilMs) existing.speaker else data.speaker,
                hold = if (nowMs < callHoldHoldUntilMs) existing.hold else data.hold
            )
            kind == ActivityKind.TORCH && existing != null && nowMs < torchLevelHoldUntilMs ->
                data.copy(torchLevel = existing.torchLevel)
            else -> data
        }
        if (!triggerPeek && existing != null && st.sourceKeys[kind] == sourceKey &&
            existing.copy(rev = incomingData.rev, musicShowLyrics = incomingData.musicShowLyrics) == incomingData
        ) {
            // Content unchanged — skip redundant state emission
            return
        }

        val now = nowSec()
        val linger: (Double) -> Double = { sec -> if (st.isLandscape) max(6.0, sec) else sec }
        var shouldAlertHaptic = false

        _state.update { cur ->
            val transientsToDrop = setOf(ActivityKind.SOUND, ActivityKind.FACEID, ActivityKind.LOCK) - kind
            val nextActs = (cur.activities - transientsToDrop).toMutableMap()
            val nextKeys = (cur.sourceKeys - transientsToDrop).toMutableMap()
            val old = nextActs[kind]
            val merged = if (kind == ActivityKind.MUSIC && old != null) {
                incomingData.copy(rev = old.rev + 1, musicShowLyrics = old.musicShowLyrics)
            } else {
                incomingData.copy(rev = (old?.rev ?: 0) + 1)
            }
            nextActs[kind] = merged
            nextKeys[kind] = sourceKey

            var nextOpen = cur.openKind?.takeIf { nextActs.containsKey(it) }
            var nextPeek = cur.peek?.takeIf { nextActs.containsKey(it.kind) }
            var nextFocus = cur.focus?.takeIf { nextActs.containsKey(it) }

            if (triggerPeek) {
                val blockedByHigherOpen = nextOpen != null && nextOpen != kind && cur.priorityOf(nextOpen) > kind.basePriority
                val blockedByHigherPeek = nextPeek != null && nextPeek.kind != kind && cur.priorityOf(nextPeek.kind) > kind.basePriority
                when {
                    kind.peek -> {
                        if (blockedByHigherOpen || blockedByHigherPeek) {
                            // Respect priority: lower-priority transient pop-up must not interrupt a higher-priority alert
                            nextActs.remove(kind)
                            nextKeys.remove(kind)
                        } else if (!cur.isLandscape || (s.landAlerts && kind.landscapeGlance)) {
                            nextOpen = null
                            nextPeek = PeekState(kind, now + linger(htmlFlashDurationSec(kind)))
                            nextFocus = null
                            shouldAlertHaptic = kind != ActivityKind.LOCK && kind != ActivityKind.FACEID
                        } else {
                            // Transient-only event while sideways & not a landscape glance: do not leave stuck
                            nextActs.remove(kind)
                            nextKeys.remove(kind)
                        }
                    }
                    else -> {
                        if (!cur.isLandscape && s.autoExpand && !quiet && nextOpen == null && !blockedByHigherPeek) {
                            nextPeek = PeekState(kind, now + 3.0)
                            nextFocus = kind
                            shouldAlertHaptic = kind == ActivityKind.INCOMING || kind == ActivityKind.ALARM ||
                                kind == ActivityKind.TIMERDONE || kind == ActivityKind.LOWBAT || kind == ActivityKind.MISSED
                        } else if (nextFocus == null) {
                            nextFocus = kind
                        }
                    }
                }
            }

            val replacePinned = kind == ActivityKind.INCOMING ||
                (kind == ActivityKind.ALARM && merged.alarmState == "ringing")
            val nextPinned = if (replacePinned) false else cur.navRoutePinned && nextActs.containsKey(ActivityKind.NAV)

            cur.copy(
                activities = nextActs,
                sourceKeys = nextKeys,
                openKind = nextOpen,
                navRoutePinned = nextPinned,
                peek = nextPeek,
                focus = nextFocus
            )
        }
        if (shouldAlertHaptic) {
            IslandMotionAndHaptics.trigger(appContext, s, IslandHapticEvent.ALERT)
        }
        syncAudioWaveEngine()
        ensureTimerLoop()
    }

    fun upsertLiveScoreMatch(
        sbnKey: String,
        data: ActivityData,
        handles: RealGenericHandles,
        triggerPeek: Boolean,
        quiet: Boolean
    ) {
        val isNewKey = !liveScoreEntries.containsKey(sbnKey)
        liveScoreEntries[sbnKey] = LiveScoreSlotEntry(sbnKey, data, handles)
        if (isNewKey || triggerPeek) {
            val keys = liveScoreEntries.keys.toList()
            val idx = keys.indexOf(sbnKey)
            if (idx >= 0) {
                liveScoreRotIndex = idx
                lastLiveScoreRotSec = nowSec()
            }
        }
        publishActiveLiveScoreSlot(triggerPeek = triggerPeek, quiet = quiet)
    }

    fun removeLiveScoreMatch(sbnKey: String) {
        if (liveScoreEntries.remove(sbnKey) == null) return
        if (liveScoreEntries.isEmpty()) {
            liveScoreRotIndex = 0
            RealActionStore.liveScore = null
            removeBySource(ActivityKind.SCORE)
        } else {
            liveScoreRotIndex = liveScoreRotIndex % liveScoreEntries.size
            lastLiveScoreRotSec = nowSec()
            publishActiveLiveScoreSlot(triggerPeek = false, quiet = true)
        }
    }

    fun clearLiveScoreMatches() {
        liveScoreEntries.clear()
        liveScoreRotIndex = 0
        RealActionStore.liveScore = null
        removeBySource(ActivityKind.SCORE)
    }

    private fun publishActiveLiveScoreSlot(triggerPeek: Boolean, quiet: Boolean) {
        if (liveScoreEntries.isEmpty()) return
        val entries = liveScoreEntries.values.toList()
        val idx = liveScoreRotIndex.coerceIn(0, entries.lastIndex)
        val entry = entries[idx]
        RealActionStore.liveScore = entry.handles
        val decorated = if (entries.size > 1) {
            val counter = "${idx + 1}/${entries.size}"
            val comp = entry.data.realScoreCompetition?.takeIf { it.isNotBlank() }
            entry.data.copy(
                realScoreCompetition = if (comp != null) "$comp · $counter" else "Match $counter"
            )
        } else {
            entry.data
        }
        upsertActivity(
            kind = ActivityKind.SCORE,
            sourceKey = "score:${entry.key}",
            data = decorated,
            triggerPeek = triggerPeek,
            quiet = quiet
        )
    }

    fun removeBySource(kind: ActivityKind, sourceKey: String? = null) {
        _state.update { cur ->
            if (!cur.activities.containsKey(kind)) return@update cur
            if (sourceKey != null && cur.sourceKeys[kind] != sourceKey) return@update cur
            cur.copy(
                activities = cur.activities - kind,
                sourceKeys = cur.sourceKeys - kind,
                openKind = if (cur.openKind == kind) null else cur.openKind,
                navRoutePinned = if (kind == ActivityKind.NAV) false else cur.navRoutePinned,
                focus = if (cur.focus == kind) null else cur.focus,
                peek = if (cur.peek?.kind == kind) null else cur.peek
            )
        }
        syncAudioWaveEngine()
        ensureTimerLoop()
    }

    fun completeRealDownload(sourceKey: String, data: ActivityData) {
        val st = _state.value
        val s = st.settings
        if (!s.enabled || !s.isActivityEnabled("download")) return
        val now = nowSec()
        val doneData = data.copy(
            dlProgress = 1f,
            realDlIndeterminate = false,
            realDlHasPercent = true,
            done = "Download complete",
            doneSub = data.realDlTitle?.takeIf { it.isNotBlank() } ?: "",
            doneIsError = false
        )
        _state.update { cur ->
            val nextActs = cur.activities + (ActivityKind.DOWNLOAD to doneData)
            val nextKeys = cur.sourceKeys + (ActivityKind.DOWNLOAD to sourceKey)
            cur.copy(
                activities = nextActs,
                sourceKeys = nextKeys,
                openKind = if (cur.openKind == ActivityKind.DOWNLOAD) null else cur.openKind,
                peek = if (!cur.isLandscape) PeekState(ActivityKind.DOWNLOAD, now + 2.2) else cur.peek,
                focus = if (cur.focus == ActivityKind.DOWNLOAD) null else cur.focus
            )
        }
        ensureTimerLoop()
    }

    fun upsertRealNotification(
        sourceKey: String,
        data: ActivityData,
        triggerPeek: Boolean
    ) {
        val st = _state.value
        val s = st.settings
        if (!s.enabled || !s.isActivityEnabled("notifications") || s.dnd || s.behaviour == NotifBehaviour.SILENT) {
            return
        }

        val now = nowSec()
        val durSec = s.duration.toDouble().coerceIn(3.0, 12.0)
        val linger = if (st.isLandscape) max(6.0, durSec) else durSec

        _state.update { cur ->
            val transientsToDrop = setOf(ActivityKind.SOUND, ActivityKind.FACEID, ActivityKind.LOCK)
            val nextActs = (cur.activities - transientsToDrop).toMutableMap()
            val nextKeys = (cur.sourceKeys - transientsToDrop).toMutableMap()
            val old = nextActs[ActivityKind.NOTIF]
            val sameOpenNotif = cur.openKind == ActivityKind.NOTIF && cur.sourceKeys[ActivityKind.NOTIF] == sourceKey
            val keepReplyUi = sameOpenNotif && (old?.replying == true || !old?.sentText.isNullOrEmpty())
            val merged = data.copy(
                rev = (old?.rev ?: 0) + 1,
                replying = if (keepReplyUi) (old?.replying == true) else data.replying,
                draft = if (keepReplyUi) (old?.draft.orEmpty()) else data.draft,
                sentText = if (keepReplyUi) (old?.sentText.orEmpty()) else data.sentText
            )
            nextActs[ActivityKind.NOTIF] = merged
            nextKeys[ActivityKind.NOTIF] = sourceKey

            var nextOpen = cur.openKind?.takeIf { nextActs.containsKey(it) }
            var nextPeek = cur.peek?.takeIf { nextActs.containsKey(it.kind) }
            var nextFocus = cur.focus?.takeIf { nextActs.containsKey(it) }

            if (triggerPeek) {
                if (!cur.isLandscape || s.landAlerts) {
                    // Don't interrupt if user is actively typing or viewing their just-sent reply on this same notification
                    if (keepReplyUi) {
                        // Keep open while typing or showing the sent reply bubble
                    } else {
                        nextOpen = null
                        val existingUntil = if (nextPeek?.kind == ActivityKind.NOTIF) nextPeek.untilSec else 0.0
                        nextPeek = PeekState(ActivityKind.NOTIF, max(existingUntil, now + linger))
                        nextFocus = null
                    }
                } else {
                    nextActs.remove(ActivityKind.NOTIF)
                    nextKeys.remove(ActivityKind.NOTIF)
                }
            } else {
                // Silent/in-place update: never shorten or drop an active pop-up; if it is not peeking or open yet, start full duration
                val alreadyActive = nextOpen == ActivityKind.NOTIF || nextPeek?.kind == ActivityKind.NOTIF
                if (!alreadyActive && (!cur.isLandscape || s.landAlerts)) {
                    nextPeek = PeekState(ActivityKind.NOTIF, now + linger)
                }
            }

            cur.copy(
                activities = nextActs,
                sourceKeys = nextKeys,
                openKind = nextOpen,
                peek = nextPeek,
                focus = nextFocus
            )
        }
        if (triggerPeek) {
            IslandMotionAndHaptics.trigger(appContext, s, IslandHapticEvent.ALERT)
        }
        ensureTimerLoop()
    }

    /**
     * Called when Android removes the underlying message notification while Nova Island is still
     * showing the pop-up or expanded card (e.g., Snapchat replacing/cancelling after ~1s).
     * Keeps the banner visible for the full HTML duration and disables buttons that no longer work.
     */
    fun markRealNotificationRemoved(sourceKey: String) {
        _state.update { cur ->
            val d = cur.activities[ActivityKind.NOTIF] ?: return@update cur
            if (cur.sourceKeys[ActivityKind.NOTIF] != sourceKey) return@update cur
            if (d.realNotifRemoved) return@update cur
            cur.copy(
                activities = cur.activities + (
                    ActivityKind.NOTIF to d.copy(
                        realNotifRemoved = true,
                        replying = false,
                        draft = ""
                    )
                )
            )
        }
    }

    // ---- Gestures & actions on the real island ----

    /**
     * Apple interaction rule: tapping the compact island (either left or right side)
     * opens the activity's app at the right place when an app destination exists,
     * and falls back cleanly to expanding for system/local activities without an app intent.
     * Press-and-hold always expands.
     */
    fun onCompactTap(kind: ActivityKind?) {
        if (kind == null || kind.slim || kind == ActivityKind.FACEID) return
        // Default: a tap expands the island. Opening the app on tap is an option (Settings > Customize).
        if (!_state.value.settings.tapOpensApp) {
            open(kind)
            return
        }
        val ctx = appContext
        val intent = when (kind) {
            ActivityKind.MUSIC -> RealActionStore.activeMediaController?.sessionActivity
            ActivityKind.NOTIF -> RealActionStore.notif?.contentIntent
            ActivityKind.INCOMING -> RealActionStore.incomingCall?.contentIntent
            ActivityKind.ONGOING -> RealActionStore.ongoingCall?.contentIntent
            ActivityKind.VIDEOCALL -> RealActionStore.videoCall?.contentIntent
            ActivityKind.MISSED -> RealActionStore.missedCall?.contentIntent
            ActivityKind.TIMER, ActivityKind.TIMERDONE -> RealActionStore.timer?.contentIntent
            ActivityKind.STOPWATCH -> RealActionStore.stopwatch?.contentIntent
            ActivityKind.ALARM -> RealActionStore.alarm?.contentIntent
            ActivityKind.DOWNLOAD -> RealActionStore.download?.contentIntent
            ActivityKind.DELIVERY -> RealActionStore.delivery?.contentIntent
            ActivityKind.RIDE -> RealActionStore.ride?.contentIntent
            ActivityKind.FLIGHT -> RealActionStore.flight?.contentIntent
            ActivityKind.TRANSIT -> RealActionStore.transit?.contentIntent
            ActivityKind.TRANSFER -> RealActionStore.transfer?.contentIntent
            ActivityKind.NAV -> RealActionStore.navigation?.contentIntent
            ActivityKind.SCORE -> RealActionStore.liveScore?.contentIntent
            ActivityKind.HOTSPOT -> RealActionStore.hotspotContentIntent
            else -> null
        }
        if (ctx != null && intent != null && PendingIntentHelper.sendActivityIntent(ctx, intent)) {
            IslandMotionAndHaptics.trigger(ctx, _state.value.settings, IslandHapticEvent.ACTION)
            collapse()
            return
        }
        open(kind)
    }

    fun open(kind: ActivityKind?) {
        if (kind == null || kind.slim || kind == ActivityKind.FACEID) return
        val cur = _state.value
        val d = cur.activities[kind] ?: return

        // Non-CallStyle calls without guaranteed action buttons: tapping opens the call app directly
        if (kind == ActivityKind.INCOMING && !d.realCallHasAnswer && !d.realCallHasDecline && d.hasContentIntent) {
            val ctx = appContext
            if (ctx != null && PendingIntentHelper.sendActivityIntent(ctx, RealActionStore.incomingCall?.contentIntent)) {
                collapse()
                return
            }
        }
        val hasAnyOngoingControl = d.realCallHasHangup || d.realCallCanMute || d.realCallCanSpeaker || d.realCallCanHold || d.realCallActions.isNotEmpty()
        if (kind == ActivityKind.ONGOING && !hasAnyOngoingControl && d.hasContentIntent) {
            val ctx = appContext
            if (ctx != null && PendingIntentHelper.sendActivityIntent(ctx, RealActionStore.ongoingCall?.contentIntent)) {
                collapse()
                return
            }
        }

        lastTouchedSec = nowSec()
        IslandMotionAndHaptics.trigger(appContext, cur.settings, IslandHapticEvent.EXPAND)
        _state.update { st ->
            if (!st.activities.containsKey(kind)) st
            else {
                val updatedActs = if ((kind == ActivityKind.INCOMING || kind == ActivityKind.ALARM) && d.tucked) {
                    st.activities + (kind to d.copy(tucked = false))
                } else st.activities
                st.copy(activities = updatedActs, openKind = kind, focus = kind, peek = null, slideDir = 0)
            }
        }
        ensureTimerLoop()
    }

    fun pinNavRoute() {
        val cur = _state.value
        if (!cur.activities.containsKey(ActivityKind.NAV)) return
        lastTouchedSec = nowSec()
        IslandMotionAndHaptics.trigger(appContext, cur.settings, IslandHapticEvent.EXPAND)
        _state.update { st ->
            if (!st.activities.containsKey(ActivityKind.NAV)) st
            else st.copy(
                navRoutePinned = true,
                openKind = ActivityKind.NAV,
                focus = ActivityKind.NAV,
                peek = null,
                slideDir = 0
            )
        }
        ensureTimerLoop()
    }

    fun unpinNavRoute() {
        val cur = _state.value
        if (!cur.navRoutePinned) return
        IslandMotionAndHaptics.trigger(appContext, cur.settings, IslandHapticEvent.COLLAPSE)
        _state.update { st ->
            st.copy(
                navRoutePinned = false,
                openKind = null,
                peek = null
            )
        }
        ensureTimerLoop()
    }

    fun collapse() {
        if (_state.value.navRoutePinned) return
        val hadOpen = _state.value.openKind != null || _state.value.peek != null
        _state.update { cur ->
            if (cur.openKind == null && cur.peek == null) cur
            else {
                val dropKind = cur.peek?.kind?.takeIf { it.peek || cur.activities[it]?.done != null }
                    ?: cur.openKind?.takeIf { it.peek || cur.activities[it]?.done != null }
                var nextActs = if (dropKind != null) cur.activities - dropKind else cur.activities
                val nextKeys = if (dropKind != null) cur.sourceKeys - dropKind else cur.sourceKeys
                // Clear inline reply state so window restores FLAG_NOT_FOCUSABLE
                val notif = nextActs[ActivityKind.NOTIF]
                if (notif != null && (notif.replying || notif.draft.isNotEmpty())) {
                    nextActs = nextActs + (ActivityKind.NOTIF to notif.copy(replying = false, draft = ""))
                }
                cur.copy(
                    activities = nextActs,
                    sourceKeys = nextKeys,
                    openKind = null,
                    peek = null,
                    focus = cur.focus?.takeIf { nextActs.containsKey(it) }
                )
            }
        }
        if (hadOpen) {
            IslandMotionAndHaptics.trigger(appContext, _state.value.settings, IslandHapticEvent.COLLAPSE)
        }
        ensureTimerLoop()
    }

    fun onSwipeUp() {
        val st = _state.value
        if (st.navRoutePinned) return
        val m = st.islandModel()
        // Incoming calls & Alarms: swipe up ONLY tucks them away to compact, never dismisses or silences
        if ((m.primary == ActivityKind.INCOMING || m.primary == ActivityKind.ALARM) &&
            (m.mode == IslandMode.MEDIUM || m.mode == IslandMode.EXPANDED || m.mode == IslandMode.BANNER)
        ) {
            val target = m.primary
            _state.update { cur ->
                val curData = cur.activities[target] ?: return@update cur
                cur.copy(
                    activities = cur.activities + (target to curData.copy(tucked = true)),
                    openKind = null,
                    peek = null
                )
            }
            return
        }
        if (m.mode == IslandMode.EXPANDED || m.mode == IslandMode.MEDIUM || m.mode == IslandMode.BANNER) {
            collapse()
            return
        }
        val id = m.primary ?: return
        if (id.dismissible) {
            if (id == ActivityKind.CHARGING) {
                dismissedThisPlugSession = true
            } else if (id == ActivityKind.LOWBAT) {
                lowBatAlerted = true
            } else if (id == ActivityKind.CAMERA || id == ActivityKind.MIC || id == ActivityKind.TORCH) {
                PrivacyAndSystemMonitor.onUserDismissed(id)
            } else if (id == ActivityKind.CAR || id == ActivityKind.CASTING) {
                AccessoriesAndSharingMonitor.onUserDismissed(id)
            }
            dismiss(id)
        }
    }

    fun updateReplyDraft(draft: String) {
        lastTouchedSec = nowSec()
        _state.update { cur ->
            val d = cur.activities[ActivityKind.NOTIF] ?: return@update cur
            cur.copy(activities = cur.activities + (ActivityKind.NOTIF to d.copy(draft = draft)))
        }
    }

    fun seekRealMusic(fraction: Float) {
        lastTouchedSec = nowSec()
        val cur = _state.value.activities[ActivityKind.MUSIC] ?: return
        if (!cur.realCanSeek || cur.realTrackDurationSec <= 0f) return
        val controller = RealActionStore.activeMediaController ?: return
        val clamped = fraction.coerceIn(0f, 1f)
        val targetMs = (clamped * cur.realTrackDurationSec * 1000f).toLong()
        try {
            controller.transportControls.seekTo(targetMs)
            val nowMs = SystemClock.elapsedRealtime()
            _state.update { st ->
                val m = st.activities[ActivityKind.MUSIC] ?: return@update st
                val newPos = targetMs / 1000f
                st.copy(
                    activities = st.activities + (
                        ActivityKind.MUSIC to m.copy(
                            pos = newPos,
                            realTrackBasePosSec = newPos,
                            realTrackLastUpdateElapsedMs = nowMs
                        )
                    )
                )
            }
        } catch (_: Throwable) {
        }
    }

    private fun openSystemToggle(ctx: android.content.Context?, kind: ActivityKind) {
        if (ctx == null) return
        val sdk = android.os.Build.VERSION.SDK_INT
        val action = when (kind) {
            ActivityKind.WIFI, ActivityKind.NETWORK ->
                if (sdk >= 29) android.provider.Settings.Panel.ACTION_INTERNET_CONNECTIVITY else android.provider.Settings.ACTION_WIFI_SETTINGS
            ActivityKind.BLUETOOTH, ActivityKind.EARBUDS -> android.provider.Settings.ACTION_BLUETOOTH_SETTINGS
            ActivityKind.NFC -> if (sdk >= 29) android.provider.Settings.Panel.ACTION_NFC else android.provider.Settings.ACTION_NFC_SETTINGS
            ActivityKind.FOCUS -> "android.settings.ZEN_MODE_SETTINGS"
            ActivityKind.AIRPLANE -> android.provider.Settings.ACTION_AIRPLANE_MODE_SETTINGS
            else -> android.provider.Settings.ACTION_SETTINGS
        }
        val intent = android.content.Intent(action).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { ctx.startActivity(intent) }.isFailure) {
            runCatching {
                ctx.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_SETTINGS)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    fun handleRealAction(kind: ActivityKind, action: String, arg: String = "") {
        lastTouchedSec = nowSec()
        val ctx = appContext
        if (action != "torchlevel") IslandMotionAndHaptics.trigger(ctx, _state.value.settings, IslandHapticEvent.ACTION)

        // Android does not let an app flip Wi-Fi / NFC / Focus itself, so the button opens the real system toggle.
        if (action == "opensettings") {
            openSystemToggle(ctx, kind)
            collapse()
            return
        }

        when (kind) {
            ActivityKind.NOTIF -> handleRealNotifAction(ctx, action, arg)
            ActivityKind.INCOMING -> handleRealIncomingCallAction(ctx, action)
            ActivityKind.ONGOING -> handleRealOngoingCallAction(ctx, action, arg)
            ActivityKind.VIDEOCALL -> handleRealVideoCallAction(ctx, action)
            ActivityKind.MISSED -> handleRealMissedCallAction(ctx, action, arg)
            ActivityKind.MUSIC -> handleRealMusicAction(ctx, action)
            ActivityKind.TIMER, ActivityKind.TIMERDONE -> handleRealTimerAction(ctx, kind, action, arg)
            ActivityKind.STOPWATCH -> handleRealGenericAction(ctx, kind, RealActionStore.stopwatch, action, arg)
            ActivityKind.ALARM -> handleRealGenericAction(ctx, kind, RealActionStore.alarm, action, arg)
            ActivityKind.DOWNLOAD -> handleRealGenericAction(ctx, kind, RealActionStore.download, action, arg)
            ActivityKind.DELIVERY -> handleRealGenericAction(ctx, kind, RealActionStore.delivery, action, arg)
            ActivityKind.RIDE -> handleRealGenericAction(ctx, kind, RealActionStore.ride, action, arg)
            ActivityKind.FLIGHT -> handleRealGenericAction(ctx, kind, RealActionStore.flight, action, arg)
            ActivityKind.TRANSIT -> handleRealGenericAction(ctx, kind, RealActionStore.transit, action, arg)
            ActivityKind.TRANSFER -> handleRealGenericAction(ctx, kind, RealActionStore.transfer, action, arg)
            ActivityKind.CASTING -> when (action) {
                "caststop" -> {
                    if (AccessoriesAndSharingMonitor.stopCasting()) {
                        val until = nowSec() + 1.6
                        _state.update { cur ->
                            val d = cur.activities[ActivityKind.CASTING] ?: return@update cur
                            cur.copy(
                                activities = cur.activities + (
                                    ActivityKind.CASTING to d.copy(
                                        done = "Casting stopped",
                                        doneSub = "",
                                        rev = d.rev + 1
                                    )
                                ),
                                openKind = null,
                                peek = PeekState(ActivityKind.CASTING, until)
                            )
                        }
                        ensureTimerLoop()
                    }
                }
                "dismiss" -> {
                    AccessoriesAndSharingMonitor.onUserDismissed(ActivityKind.CASTING)
                    dismiss(ActivityKind.CASTING)
                }
                else -> collapse()
            }
            ActivityKind.CAR -> when (action) {
                "dismiss" -> {
                    AccessoriesAndSharingMonitor.onUserDismissed(ActivityKind.CAR)
                    dismiss(ActivityKind.CAR)
                }
                else -> collapse()
            }
            ActivityKind.NAV -> handleRealNavAction(ctx, action, arg)
            ActivityKind.SCORE -> when (action) {
                "openapp" -> {
                    val pi = RealActionStore.liveScore?.contentIntent
                    if (ctx != null && pi != null) {
                        PendingIntentHelper.sendActivityIntent(ctx, pi)
                    }
                    collapse()
                }
                "unfollow", "dismiss" -> {
                    RealActionStore.liveScore = null
                    dismiss(ActivityKind.SCORE)
                }
                else -> collapse()
            }
            ActivityKind.HOTSPOT -> when (action) {
                "hssettings" -> {
                    if (ctx != null) NetworkAndHotspotMonitor.openHotspotSettings(ctx)
                    collapse()
                }
                "dismiss" -> {
                    NetworkAndHotspotMonitor.onHotspotDismissedByUser()
                    dismiss(ActivityKind.HOTSPOT)
                }
                else -> collapse()
            }
            ActivityKind.TORCH -> when (action) {
                "torchlevel" -> {
                    val f = arg.toFloatOrNull()
                    if (ctx != null && f != null) {
                        val applied = PrivacyAndSystemMonitor.setTorchStrength(ctx, f)
                        if (applied > 0) {
                            torchLevelHoldUntilMs = SystemClock.elapsedRealtime() + TOGGLE_HOLDOFF_MS
                            _state.update { cur ->
                                val d = cur.activities[ActivityKind.TORCH] ?: return@update cur
                                cur.copy(activities = cur.activities + (ActivityKind.TORCH to d.copy(torchLevel = applied)))
                            }
                        }
                    }
                }
                "torchoff" -> {
                    if (ctx != null && PrivacyAndSystemMonitor.turnOffTorch(ctx)) {
                        torchOffHoldUntilMs = SystemClock.elapsedRealtime() + TOGGLE_HOLDOFF_MS
                        val until = nowSec() + 1.6
                        _state.update { cur ->
                            val d = cur.activities[ActivityKind.TORCH] ?: return@update cur
                            cur.copy(
                                activities = cur.activities + (
                                    ActivityKind.TORCH to d.copy(
                                        sysOn = false,
                                        done = "Flashlight off",
                                        doneSub = "",
                                        rev = d.rev + 1
                                    )
                                ),
                                openKind = null,
                                peek = PeekState(ActivityKind.TORCH, until)
                            )
                        }
                        ensureTimerLoop()
                    }
                }
                "dismiss" -> {
                    PrivacyAndSystemMonitor.onUserDismissed(ActivityKind.TORCH)
                    dismiss(ActivityKind.TORCH)
                }
                else -> collapse()
            }
            ActivityKind.CAMERA, ActivityKind.MIC -> when (action) {
                "dismiss" -> {
                    PrivacyAndSystemMonitor.onUserDismissed(kind)
                    dismiss(kind)
                }
                else -> collapse()
            }
            else -> when (action) {
                "dismiss" -> {
                    if (kind == ActivityKind.CHARGING) dismissedThisPlugSession = true
                    if (kind == ActivityKind.LOWBAT) lowBatAlerted = true
                    dismiss(kind)
                }
                else -> collapse()
            }
        }
    }

    private fun handleRealNotifAction(ctx: Context?, action: String, arg: String) {
        val handles = RealActionStore.notif
        val curNotif = _state.value.activities[ActivityKind.NOTIF]
        val isRemoved = curNotif?.realNotifRemoved == true || handles == null
        when (action) {
            "writereply" -> {
                if (isRemoved) return
                _state.update { cur ->
                    val d = cur.activities[ActivityKind.NOTIF] ?: return@update cur
                    if (!d.hasRemoteReply || d.realNotifRemoved) return@update cur
                    cur.copy(
                        activities = cur.activities + (ActivityKind.NOTIF to d.copy(replying = true)),
                        openKind = ActivityKind.NOTIF,
                        peek = null
                    )
                }
            }
            "cancelreply" -> {
                _state.update { cur ->
                    val d = cur.activities[ActivityKind.NOTIF] ?: return@update cur
                    cur.copy(activities = cur.activities + (ActivityKind.NOTIF to d.copy(replying = false, draft = "")))
                }
            }
            "reply" -> {
                if (isRemoved) return
                sendReplyAndFeedback(ctx, handles, arg)
            }
            "send" -> {
                if (isRemoved) return
                val text = _state.value.activities[ActivityKind.NOTIF]?.draft?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    sendReplyAndFeedback(ctx, handles, text)
                }
            }
            "openapp" -> {
                if (isRemoved || handles?.contentIntent == null) return
                if (ctx != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.contentIntent)
                }
                collapse()
            }
            "dismiss" -> {
                if (handles != null) RealActionStore.removeNotif(handles.sbnKey)
                dismiss(ActivityKind.NOTIF)
            }
            else -> collapse()
        }
    }

    private fun sendReplyAndFeedback(ctx: Context?, handles: RealNotifHandles?, text: String) {
        val ok = if (ctx != null && handles != null) {
            PendingIntentHelper.sendRemoteReply(ctx, handles.replyIntent, handles.remoteInput, text)
        } else {
            false
        }
        if (ok) {
            // Keep the message card open and show the sent reply as a bubble inside it
            _state.update { cur ->
                val d = cur.activities[ActivityKind.NOTIF] ?: return@update cur
                cur.copy(
                    activities = cur.activities + (
                        ActivityKind.NOTIF to d.copy(
                            replying = false,
                            draft = "",
                            sentText = text,
                            done = null,
                            doneSub = null,
                            doneIsError = false,
                            rev = d.rev + 1
                        )
                    )
                )
            }
            ensureTimerLoop()
            return
        }
        val until = nowSec() + 2.2
        _state.update { cur ->
            val d = cur.activities[ActivityKind.NOTIF] ?: return@update cur
            cur.copy(
                activities = cur.activities + (
                    ActivityKind.NOTIF to d.copy(
                        replying = false,
                        draft = "",
                        done = "Failed to send",
                        doneSub = "Could not send reply",
                        doneIsError = true,
                        rev = d.rev + 1
                    )
                ),
                openKind = null,
                peek = PeekState(ActivityKind.NOTIF, until)
            )
        }
        ensureTimerLoop()
    }

    private fun handleRealIncomingCallAction(ctx: Context?, action: String) {
        val handles = RealActionStore.incomingCall
        when (action) {
            "accept" -> {
                val ok = if (ctx != null && handles?.answerIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.answerIntent)
                } else if (NovaInCallController.answerCall()) {
                    true
                } else if (ctx != null) {
                    TelephonyStateTracker.fallbackAcceptRingingCall(ctx)
                } else false
                if (ok) collapse()
            }
            "decline" -> {
                val ok = if (ctx != null && handles?.declineIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.declineIntent)
                } else if (NovaInCallController.endCall()) {
                    true
                } else if (ctx != null) {
                    TelephonyStateTracker.fallbackEndCall(ctx)
                } else false
                if (ok) collapse()
            }
            "openapp" -> {
                val opened = if (ctx != null && handles?.contentIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.contentIntent)
                } else if (ctx != null) {
                    NovaInCallController.openInCallScreen(ctx)
                } else false
                if (opened) collapse()
            }
            else -> collapse()
        }
    }

    private fun handleRealOngoingCallAction(ctx: Context?, action: String, arg: String = "") {
        val handles = RealActionStore.ongoingCall
        when (action) {
            "call_notif_action" -> {
                val idx = arg.toIntOrNull()
                val act = if (idx != null) handles?.actions?.getOrNull(idx) else null
                if (ctx != null && act != null) {
                    val sent = PendingIntentHelper.sendActivityIntent(ctx, act.intent)
                    if (sent) {
                        val lower = act.title.lowercase()
                        val isEnd = lower.contains("hang up") || lower.contains("hangup") ||
                            lower == "end" || lower.contains("end call") ||
                            lower.contains("decline") || lower.contains("disconnect") ||
                            lower == "leave" || lower.contains("leave call")
                        if (isEnd) collapse()
                    }
                }
            }
            "mute" -> {
                val inCall = NovaInCallController.snapshot.value
                val ok = if (inCall.isBound && inCall.canMute) {
                    NovaInCallController.toggleMute()
                } else if (ctx != null && handles?.muteIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.muteIntent)
                } else if (ctx != null) audioToggleMute(ctx) else false
                if (ok) {
                    lastTouchedSec = nowSec()
                    callMuteHoldUntilMs = SystemClock.elapsedRealtime() + TOGGLE_HOLDOFF_MS
                    _state.update { st ->
                        val d = st.activities[ActivityKind.ONGOING] ?: return@update st
                        st.copy(activities = st.activities + (ActivityKind.ONGOING to d.copy(muted = !d.muted)))
                    }
                }
            }
            "spk" -> {
                val inCall = NovaInCallController.snapshot.value
                val ok = if (inCall.isBound && inCall.canSpeaker) {
                    NovaInCallController.toggleSpeaker()
                } else if (ctx != null && handles?.speakerIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.speakerIntent)
                } else if (ctx != null) audioToggleSpeaker(ctx) else false
                if (ok) {
                    lastTouchedSec = nowSec()
                    callSpeakerHoldUntilMs = SystemClock.elapsedRealtime() + TOGGLE_HOLDOFF_MS
                    _state.update { st ->
                        val d = st.activities[ActivityKind.ONGOING] ?: return@update st
                        st.copy(activities = st.activities + (ActivityKind.ONGOING to d.copy(speaker = !d.speaker)))
                    }
                }
            }
            "hold" -> {
                val inCall = NovaInCallController.snapshot.value
                val ok = if (inCall.isBound && inCall.canHold) {
                    NovaInCallController.toggleHold()
                } else if (ctx != null && handles?.holdIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.holdIntent)
                } else false
                if (ok) {
                    lastTouchedSec = nowSec()
                    callHoldHoldUntilMs = SystemClock.elapsedRealtime() + TOGGLE_HOLDOFF_MS
                    _state.update { st ->
                        val d = st.activities[ActivityKind.ONGOING] ?: return@update st
                        st.copy(activities = st.activities + (ActivityKind.ONGOING to d.copy(hold = !d.hold)))
                    }
                }
            }
            "end" -> {
                val inCall = NovaInCallController.snapshot.value
                val ok = if (inCall.isBound && inCall.canEnd && NovaInCallController.endCall()) {
                    true
                } else if (ctx != null && handles?.hangUpIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.hangUpIntent)
                } else if (ctx != null) {
                    TelephonyStateTracker.fallbackEndCall(ctx)
                } else false
                if (ok) collapse()
            }
            "cam" -> {
                // Any video-calling app (WhatsApp, Meet, ...): use its own camera action if it has one,
                // otherwise open the call screen of that app so the person can switch the camera on.
                val opened = if (ctx != null && handles?.cameraIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.cameraIntent)
                } else if (ctx != null && handles?.contentIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.contentIntent)
                } else false
                if (opened) collapse()
            }
            "openapp" -> {
                val opened = if (ctx != null && handles?.contentIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.contentIntent)
                } else if (ctx != null) {
                    NovaInCallController.openInCallScreen(ctx)
                } else false
                if (opened) collapse()
            }
            else -> collapse()
        }
    }

    /** Keeps the speaker/mute highlight in step with the phone's real audio state, respecting the 1.5 s post-tap holdoff. */
    @Suppress("DEPRECATION")
    fun syncCallAudio(ctx: Context) {
        val am = try { ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager } catch (_: Throwable) { null } ?: return
        val spk = try { am.isSpeakerphoneOn } catch (_: Throwable) { return }
        val mute = try { am.isMicrophoneMute } catch (_: Throwable) { return }
        val nowMs = SystemClock.elapsedRealtime()
        val allowSpk = nowMs >= callSpeakerHoldUntilMs
        val allowMute = nowMs >= callMuteHoldUntilMs
        if (!allowSpk && !allowMute) return
        _state.update { st ->
            var nextActs = st.activities
            var changed = false
            for (kind in listOf(ActivityKind.ONGOING, ActivityKind.VIDEOCALL)) {
                val d = nextActs[kind] ?: continue
                if (d.realCallInCallBound) continue
                val newSpk = if (allowSpk) spk else d.speaker
                val newMute = if (allowMute) mute else d.muted
                if (newSpk != d.speaker || newMute != d.muted) {
                    nextActs = nextActs + (kind to d.copy(speaker = newSpk, muted = newMute))
                    changed = true
                }
            }
            if (!changed) st else st.copy(activities = nextActs)
        }
    }

    // Best-effort audio controls for calls Android's phone system does not manage (WhatsApp etc.).
    // Uses only the normal AudioManager; some phones/apps may ignore it.
    @Suppress("DEPRECATION")
    private fun audioToggleSpeaker(ctx: Context): Boolean = try {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.isSpeakerphoneOn = !am.isSpeakerphoneOn
        true
    } catch (_: Throwable) { false }

    private fun audioToggleMute(ctx: Context): Boolean = try {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.isMicrophoneMute = !am.isMicrophoneMute
        true
    } catch (_: Throwable) { false }

    private fun handleRealVideoCallAction(ctx: Context?, action: String) {
        val handles = RealActionStore.videoCall
        val inCall = NovaInCallController.snapshot.value
        when (action) {
            "spk" -> {
                val ok = if (ctx != null && handles?.speakerIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.speakerIntent)
                } else if (inCall.isBound && inCall.canSpeaker) {
                    NovaInCallController.toggleSpeaker()
                } else if (ctx != null) audioToggleSpeaker(ctx) else false
                if (ok) {
                    lastTouchedSec = nowSec()
                    callSpeakerHoldUntilMs = SystemClock.elapsedRealtime() + TOGGLE_HOLDOFF_MS
                    _state.update { st ->
                        val d = st.activities[ActivityKind.VIDEOCALL] ?: return@update st
                        st.copy(activities = st.activities + (ActivityKind.VIDEOCALL to d.copy(speaker = !d.speaker)))
                    }
                }
            }
            "mute" -> {
                val ok = if (ctx != null && handles?.muteIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.muteIntent)
                } else if (inCall.isBound && inCall.canMute) {
                    NovaInCallController.toggleMute()
                } else if (ctx != null) audioToggleMute(ctx) else false
                if (ok) {
                    lastTouchedSec = nowSec()
                    callMuteHoldUntilMs = SystemClock.elapsedRealtime() + TOGGLE_HOLDOFF_MS
                    _state.update { st ->
                        val d = st.activities[ActivityKind.VIDEOCALL] ?: return@update st
                        st.copy(activities = st.activities + (ActivityKind.VIDEOCALL to d.copy(muted = !d.muted)))
                    }
                }
            }
            "cam" -> {
                val ok = if (ctx != null && handles?.cameraIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.cameraIntent)
                } else false
                if (ok) lastTouchedSec = nowSec()
            }
            "end", "endvideo" -> {
                val ok = if (ctx != null && handles?.hangUpIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.hangUpIntent)
                } else if (inCall.isBound && inCall.canEnd && NovaInCallController.endCall()) {
                    true
                } else false
                if (ok) collapse()
            }
            "openapp", "return" -> {
                val opened = if (ctx != null && handles?.contentIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.contentIntent)
                } else if (ctx != null) {
                    NovaInCallController.openInCallScreen(ctx)
                } else false
                if (opened) collapse()
            }
            else -> collapse()
        }
    }

    /**
     * Merges live NovaInCallService state (Mute, Speaker, Hold, End, duration) into the active
     * ongoing call (or video call) slot on the island. If no notification has created ONGOING yet
     * while Telecom has an active call, creates it cleanly so real call buttons are immediately usable.
     */
    fun syncOngoingCallFromInCallService(context: Context, snap: RealInCallSnapshot) {
        if (appContext == null) appContext = context.applicationContext
        val cur = _state.value
        val existingVideo = cur.activities[ActivityKind.VIDEOCALL]
        val existing = cur.activities[ActivityKind.ONGOING]
        val existingSource = cur.sourceKeys[ActivityKind.ONGOING]

        if (!snap.isBound || !snap.hasOngoingCall) {
            if (existing != null) {
                if (existingSource == "incall:active") {
                    removeBySource(ActivityKind.ONGOING)
                } else {
                    val handles = RealActionStore.ongoingCall
                    val notifCanMute = handles?.muteIntent != null
                    val notifCanSpeaker = handles?.speakerIntent != null
                    val notifCanHold = handles?.holdIntent != null
                    _state.update { st ->
                        val d = st.activities[ActivityKind.ONGOING] ?: return@update st
                        st.copy(
                            activities = st.activities + (
                                ActivityKind.ONGOING to d.copy(
                                    realCallCanMute = notifCanMute,
                                    realCallCanSpeaker = notifCanSpeaker,
                                    realCallCanHold = notifCanHold,
                                    realCallInCallBound = false,
                                    realCallIsSelfManaged = false,
                                    hold = if (notifCanHold) d.hold else false
                                )
                            )
                        )
                    }
                }
            }
            if (existingVideo != null) {
                val vHandles = RealActionStore.videoCall
                if (cur.sourceKeys[ActivityKind.VIDEOCALL] == "incall:video") {
                    removeBySource(ActivityKind.VIDEOCALL)
                } else {
                    _state.update { st ->
                        val d = st.activities[ActivityKind.VIDEOCALL] ?: return@update st
                        st.copy(
                            activities = st.activities + (
                                ActivityKind.VIDEOCALL to d.copy(
                                    realCallCanMute = vHandles?.muteIntent != null,
                                    realCallCanSpeaker = vHandles?.speakerIntent != null,
                                    realCallInCallBound = false
                                )
                            )
                        )
                    }
                }
            }
            return
        }

        // If an active real video call is shown, sync its real audio state cleanly
        if (existingVideo != null || (existing == null && snap.isVideoCall && cur.settings.isActivityEnabled("videocall"))) {
            if (existingVideo != null) {
                val vHandles = RealActionStore.videoCall
                val startWall = if (existingVideo.realCallStartWallMs > 0L) existingVideo.realCallStartWallMs else snap.connectTimeMillis
                val hasDur = existingVideo.realCallHasDuration || startWall > 0L
                val newElapsed = if (startWall > 0L) ((System.currentTimeMillis() - startWall) / 1000f).coerceAtLeast(0f) else existingVideo.elapsed
                val nowMs = SystemClock.elapsedRealtime()
                _state.update { st ->
                    val d = st.activities[ActivityKind.VIDEOCALL] ?: return@update st
                    st.copy(
                        activities = st.activities + (
                            ActivityKind.VIDEOCALL to d.copy(
                                elapsed = newElapsed,
                                muted = if (nowMs < callMuteHoldUntilMs) d.muted else snap.isMuted,
                                speaker = if (nowMs < callSpeakerHoldUntilMs) d.speaker else snap.isSpeaker,
                                realCallerName = d.realCallerName ?: snap.callerDisplayName,
                                realCallHasHangup = snap.canEnd || vHandles?.hangUpIntent != null,
                                realCallCanMute = snap.canMute || vHandles?.muteIntent != null,
                                realCallCanSpeaker = snap.canSpeaker || vHandles?.speakerIntent != null,
                                realCallInCallBound = true,
                                realCallIsSelfManaged = snap.isSelfManaged,
                                realCallHasDuration = hasDur,
                                realCallStartWallMs = startWall
                            )
                        )
                    )
                }
                ensureTimerLoop()
                return
            }
        }

        if (!cur.settings.isActivityEnabled("ongoing")) return

        val handles = RealActionStore.ongoingCall
        val canMute = snap.canMute || handles?.muteIntent != null
        val canSpeaker = snap.canSpeaker || handles?.speakerIntent != null
        val canHold = snap.canHold || handles?.holdIntent != null
        val canEnd = snap.canEnd || handles?.hangUpIntent != null

        if (existing != null) {
            val startWall = if (existing.realCallStartWallMs > 0L) existing.realCallStartWallMs else snap.connectTimeMillis
            val hasDur = existing.realCallHasDuration || startWall > 0L
            val newElapsed = when {
                startWall > 0L -> ((System.currentTimeMillis() - startWall) / 1000f).coerceAtLeast(0f)
                else -> existing.elapsed
            }
            val nowMs = SystemClock.elapsedRealtime()
            _state.update { st ->
                val d = st.activities[ActivityKind.ONGOING] ?: return@update st
                st.copy(
                    activities = st.activities + (
                        ActivityKind.ONGOING to d.copy(
                            elapsed = newElapsed,
                            muted = if (nowMs < callMuteHoldUntilMs) d.muted else snap.isMuted,
                            speaker = if (nowMs < callSpeakerHoldUntilMs) d.speaker else snap.isSpeaker,
                            hold = if (nowMs < callHoldHoldUntilMs) d.hold else snap.isOnHold,
                            realCallerName = d.realCallerName ?: snap.callerDisplayName,
                            realCallHasHangup = canEnd,
                            realCallCanMute = canMute,
                            realCallCanSpeaker = canSpeaker,
                            realCallCanHold = canHold,
                            realCallInCallBound = true,
                            realCallIsSelfManaged = snap.isSelfManaged,
                            realCallHasDuration = hasDur,
                            realCallStartWallMs = startWall
                        )
                    )
                )
            }
            ensureTimerLoop()
        } else {
            val startWall = snap.connectTimeMillis
            val hasDur = startWall > 0L
            val initialElapsed = if (hasDur) {
                ((System.currentTimeMillis() - startWall) / 1000f).coerceAtLeast(0f)
            } else -1f
            val appName = snap.callAppPackage?.let { InstalledAppsLoader.getAppLabel(context, it) } ?: "Phone"
            val appIcon = snap.callAppPackage?.let { InstalledAppsLoader.getAppIconBitmap(context, it) }
            upsertActivity(
                kind = ActivityKind.ONGOING,
                sourceKey = "incall:active",
                data = ActivityData(
                    elapsed = initialElapsed,
                    muted = snap.isMuted,
                    speaker = snap.isSpeaker,
                    hold = snap.isOnHold,
                    realAppName = appName,
                    realAppIcon = appIcon,
                    realCallerName = snap.callerDisplayName,
                    realCallerInitials = snap.callerDisplayName?.trim()?.take(1)?.uppercase(),
                    realCallHasHangup = canEnd,
                    realCallCanMute = canMute,
                    realCallCanSpeaker = canSpeaker,
                    realCallCanHold = canHold,
                    realCallInCallBound = true,
                    realCallIsSelfManaged = snap.isSelfManaged,
                    realCallHasDuration = hasDur,
                    realCallStartWallMs = startWall,
                    hasContentIntent = false
                ),
                triggerPeek = false,
                quiet = true
            )
        }
    }

    private fun handleRealMissedCallAction(ctx: Context?, action: String, arg: String) {
        val handles = RealActionStore.missedCall
        when (action) {
            "missed_action" -> {
                val idx = arg.toIntOrNull()
                val pi = if (idx != null) handles?.actions?.getOrNull(idx)?.intent else null
                if (ctx != null && pi != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, pi)
                }
                dismiss(ActivityKind.MISSED)
            }
            "openapp" -> {
                if (ctx != null && handles?.contentIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.contentIntent)
                }
                dismiss(ActivityKind.MISSED)
            }
            "dismiss" -> {
                RealActionStore.missedCall = null
                dismiss(ActivityKind.MISSED)
            }
            else -> collapse()
        }
    }

    fun toggleMusicLyrics() {
        lastTouchedSec = nowSec()
        val cur = _state.value
        val d = cur.activities[ActivityKind.MUSIC] ?: return
        val nextShow = !d.musicShowLyrics
        _state.update { st ->
            val m = st.activities[ActivityKind.MUSIC] ?: return@update st
            st.copy(
                activities = st.activities + (ActivityKind.MUSIC to m.copy(musicShowLyrics = nextShow))
            )
        }
        if (nextShow && cur.settings.lyricsEnabled) {
            LyricsRepository.onTrackChanged(
                enabled = true,
                title = d.realTrackTitle,
                artist = d.realTrackArtist,
                album = d.realTrackAlbum,
                durationSec = d.realTrackDurationSec
            )
        }
    }

    private fun handleRealMusicAction(ctx: Context?, action: String) {
        val controller = RealActionStore.activeMediaController
        val d = _state.value.activities[ActivityKind.MUSIC]
        try {
            when (action) {
                "prev" -> if (d?.realCanPrev == true) controller?.transportControls?.skipToPrevious()
                "next" -> if (d?.realCanNext == true) controller?.transportControls?.skipToNext()
                "play" -> if (d?.realCanPlayPause == true && controller != null) {
                    if (d.playing) controller.transportControls.pause()
                    else controller.transportControls.play()
                }
                "like" -> {
                    val favKey = RealActionStore.activeFavoriteActionKey
                    if (d?.realCanFavorite == true && favKey != null && controller != null) {
                        controller.transportControls.sendCustomAction(favKey, RealActionStore.activeFavoriteActionExtras)
                        _state.update { st ->
                            val m = st.activities[ActivityKind.MUSIC] ?: return@update st
                            st.copy(activities = st.activities + (ActivityKind.MUSIC to m.copy(realIsFavorited = !m.realIsFavorited)))
                        }
                    }
                }
                "volume" -> {
                    val am = ctx?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
                }
                "togglelyrics" -> toggleMusicLyrics()
                "openapp" -> {
                    if (ctx != null && controller?.sessionActivity != null) {
                        PendingIntentHelper.sendActivityIntent(ctx, controller.sessionActivity)
                    }
                    collapse()
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun syncAudioWaveEngine() {
        val ctx = appContext ?: return
        val cur = _state.value
        val shouldRun = cur.settings.enabled &&
            cur.settings.musicWaveMotion == MusicWaveMotion.AUDIO_REACTIVE &&
            cur.activities[ActivityKind.MUSIC]?.playing == true
        AudioWaveEngine.sync(ctx, shouldRun)
    }

    private fun handleRealTimerAction(ctx: Context?, kind: ActivityKind, action: String, arg: String) {
        val handles = RealActionStore.timer
        when (action) {
            "timer_action" -> {
                val idx = arg.toIntOrNull()
                val pi = if (idx != null) handles?.actions?.getOrNull(idx)?.intent else null
                if (ctx != null && pi != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, pi)
                }
                if (kind == ActivityKind.TIMERDONE) {
                    dismiss(ActivityKind.TIMERDONE)
                }
            }
            "openapp" -> {
                if (ctx != null && handles?.contentIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.contentIntent)
                }
                collapse()
            }
            "dismiss" -> {
                if (kind == ActivityKind.TIMERDONE) {
                    dismiss(ActivityKind.TIMERDONE)
                } else {
                    collapse()
                }
            }
            else -> collapse()
        }
    }

    private fun handleRealGenericAction(
        ctx: Context?,
        kind: ActivityKind,
        handles: RealGenericHandles?,
        action: String,
        arg: String
    ) {
        when (action) {
            "act" -> {
                val idx = arg.toIntOrNull()
                val pi = if (idx != null) handles?.actions?.getOrNull(idx)?.intent else null
                if (ctx != null && pi != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, pi)
                }
            }
            "exit" -> {
                val pi = handles?.exitActionIntent
                if (ctx != null && pi != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, pi)
                }
            }
            "voice" -> {
                val pi = handles?.voiceActionIntent
                if (ctx != null && pi != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, pi)
                }
            }
            "openapp" -> {
                if (ctx != null && handles?.contentIntent != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, handles.contentIntent)
                }
                collapse()
            }
            else -> {
                // Never silence or dismiss an alarm by ourselves
                if (kind != ActivityKind.ALARM) collapse()
            }
        }
    }

    private fun handleRealNavAction(ctx: Context?, action: String, arg: String) {
        val handles = RealActionStore.navigation
        when (action) {
            "pin_route" -> pinNavRoute()
            "unpin_route" -> unpinNavRoute()
            "openmaps", "openapp" -> {
                if (ctx != null) {
                    val opened = handles?.contentIntent?.let { PendingIntentHelper.sendActivityIntent(ctx, it) } == true
                    if (!opened) {
                        val pkg = handles?.packageName
                        if (!pkg.isNullOrBlank()) {
                            runCatching {
                                val launch = ctx.packageManager.getLaunchIntentForPackage(pkg)
                                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                if (launch != null) ctx.startActivity(launch)
                            }
                        }
                    }
                }
                collapse()
            }
            "vol_down" -> {
                val am = ctx?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            }
            "vol_up" -> {
                val am = ctx?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            }
            "share_eta" -> {
                val arrival = _state.value.activities[ActivityKind.NAV]?.realNavArrival?.trim()?.takeIf { it.isNotBlank() }
                if (ctx != null && arrival != null) {
                    runCatching {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, arrival)
                        }
                        val chooser = Intent.createChooser(sendIntent, null)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        ctx.startActivity(chooser)
                    }
                }
            }
            "exit" -> {
                val pi = handles?.exitActionIntent
                if (ctx != null && pi != null) {
                    PendingIntentHelper.sendActivityIntent(ctx, pi)
                }
                if (_state.value.navRoutePinned) unpinNavRoute() else collapse()
            }
            else -> handleRealGenericAction(ctx, ActivityKind.NAV, handles, action, arg)
        }
    }

    fun cycle(dir: Int) {
        val st = _state.value
        val list = st.activeList()
        if (list.size < 2) return
        val m = st.islandModel()
        val cur = m.primary ?: list.first()
        val next = list[(list.indexOf(cur) + dir + list.size) % list.size]
        lastTouchedSec = nowSec()
        IslandMotionAndHaptics.trigger(appContext, st.settings, IslandHapticEvent.SWITCH)
        val keepOpen = m.mode == IslandMode.EXPANDED || m.mode == IslandMode.MEDIUM || m.mode == IslandMode.BANNER
        _state.update {
            it.copy(
                openKind = if (keepOpen) next else null,
                peek = null,
                focus = next,
                slideDir = dir
            )
        }
        ensureTimerLoop()
    }

    fun focusCircle(kind: ActivityKind, slideDir: Int) {
        lastTouchedSec = nowSec()
        IslandMotionAndHaptics.trigger(appContext, _state.value.settings, IslandHapticEvent.SWITCH)
        _state.update { cur ->
            if (!cur.activities.containsKey(kind)) cur
            else cur.copy(focus = kind, openKind = null, peek = null, slideDir = slideDir)
        }
    }

    fun dismiss(kind: ActivityKind) {
        removeBySource(kind, sourceKey = null)
    }

    // ---- Broadcast receivers ----

    private fun updateLockState(context: Context): Boolean {
        val locked = try {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.isKeyguardLocked == true
        } catch (_: Throwable) {
            false
        }
        if (_state.value.isDeviceLocked != locked) {
            _state.update { cur ->
                val collapseForPrivacy = locked && cur.settings.lockHide
                cur.copy(
                    isDeviceLocked = locked,
                    openKind = if (collapseForPrivacy) null else cur.openKind
                )
            }
        }
        return locked
    }

    private fun readDndEnabled(context: Context): Boolean? {
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return null
            val f = nm.currentInterruptionFilter
            f == NotificationManager.INTERRUPTION_FILTER_PRIORITY ||
                f == NotificationManager.INTERRUPTION_FILTER_NONE ||
                f == NotificationManager.INTERRUPTION_FILTER_ALARMS
        } catch (_: Throwable) {
            null
        }
    }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> handleBatteryIntent(context, intent, initialRead = false)
                Intent.ACTION_POWER_CONNECTED -> {
                    dismissedThisPlugSession = false
                    lowBatAlerted = false
                    dismiss(ActivityKind.LOWBAT)
                    try {
                        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                        if (sticky != null) handleBatteryIntent(context, sticky, initialRead = false, forcePlugged = true)
                    } catch (_: Throwable) {
                    }
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    wasPlugged = false
                    dismissedThisPlugSession = false
                    dismiss(ActivityKind.CHARGING)
                    // Check if battery is already <= 15% right when unplugged
                    try {
                        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                        if (sticky != null) handleBatteryIntent(context, sticky, initialRead = false)
                    } catch (_: Throwable) {
                    }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    _state.update { it.copy(isScreenOff = true) }
                    updateLockState(context)
                    dismiss(ActivityKind.LOCK)
                    dismiss(ActivityKind.FACEID)
                }
                Intent.ACTION_SCREEN_ON -> {
                    // Standard app overlays (TYPE_APPLICATION_OVERLAY) cannot draw over Keyguard on modern Android;
                    // keep lock state accurate without faking a lock-screen overlay or using Accessibility.
                    _state.update { it.copy(isScreenOff = false) }
                    updateLockState(context)
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    handleRingerModeChanged(context, intent, isInitialStickyBroadcast)
                }
                AudioManager.ACTION_HEADSET_PLUG -> {
                    handleHeadsetPlug(intent, isInitialStickyBroadcast)
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    handleBluetoothAcl(context, intent, connected = true)
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    handleBluetoothAcl(context, intent, connected = false)
                }
            }
        }
    }

    private fun handleBatteryIntent(
        context: Context,
        intent: Intent,
        initialRead: Boolean,
        forcePlugged: Boolean = false
    ) {
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isPlugged = forcePlugged || plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING
        val rawLevel = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (rawLevel >= 0) ((rawLevel * 100f) / scale).roundToInt().coerceIn(0, 100) else return

        val s = _state.value.settings
        if (!isPlugged) {
            wasPlugged = false
            dismissedThisPlugSession = false
            if (_state.value.activities.containsKey(ActivityKind.CHARGING)) {
                dismiss(ActivityKind.CHARGING)
            }
            // Low battery at 15% or below
            if (pct > 15) {
                lowBatAlerted = false
                if (_state.value.activities.containsKey(ActivityKind.LOWBAT)) {
                    dismiss(ActivityKind.LOWBAT)
                }
            } else if (s.enabled && s.isActivityEnabled("battery")) {
                val saverOn = try {
                    (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
                } catch (_: Throwable) {
                    false
                }
                val alreadyShowing = _state.value.activities.containsKey(ActivityKind.LOWBAT)
                if (!lowBatAlerted) {
                    lowBatAlerted = true
                    upsertActivity(
                        kind = ActivityKind.LOWBAT,
                        sourceKey = "system:lowbat",
                        data = ActivityData(batteryLevel = pct, batterySaver = saverOn),
                        triggerPeek = true
                    )
                } else if (alreadyShowing) {
                    // Update existing LOWBAT entry in place without re-peeking
                    upsertActivity(
                        kind = ActivityKind.LOWBAT,
                        sourceKey = "system:lowbat",
                        data = ActivityData(batteryLevel = pct, batterySaver = saverOn),
                        triggerPeek = false
                    )
                }
            }
            return
        }

        // Plugged in -> clear low battery alert & state
        lowBatAlerted = false
        if (_state.value.activities.containsKey(ActivityKind.LOWBAT)) {
            dismiss(ActivityKind.LOWBAT)
        }

        val justPluggedIn = !wasPlugged
        wasPlugged = true
        if (justPluggedIn) {
            dismissedThisPlugSession = false
        }

        if (!s.enabled || !s.isActivityEnabled("charging") || dismissedThisPlugSession) {
            return
        }

        val realSubtitle = buildRealChargingSubtitle(context, pct, plugged)
        val realWatt = readRealWattage(context, intent)

        val shouldPeek = justPluggedIn && !initialRead && s.autoExpand && !_state.value.isLandscape && _state.value.openKind == null
        upsertActivity(
            kind = ActivityKind.CHARGING,
            sourceKey = "system:charging",
            data = ActivityData(
                batteryLevel = pct,
                chargeSub = realSubtitle,
                chargeWatt = realWatt
            ),
            triggerPeek = shouldPeek,
            quiet = !shouldPeek
        )
    }

    fun onUserPresent(context: Context) {
        val nowMs = SystemClock.elapsedRealtime()
        if (nowMs - lastUnlockElapsedMs < 800L) return
        lastUnlockElapsedMs = nowMs

        updateLockState(context)
        dismiss(ActivityKind.LOCK)
        val st = _state.value
        if (st.settings.enabled && st.settings.isActivityEnabled("unlock") && !st.isLandscape) {
            upsertActivity(
                kind = ActivityKind.FACEID,
                sourceKey = "system:unlock",
                data = ActivityData(),
                triggerPeek = true
            )
        }
    }

    private fun handleRingerModeChanged(context: Context, intent: Intent, isInitialSticky: Boolean) {
        val mode = intent.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1).let { extra ->
            if (extra >= 0) extra else try {
                (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.ringerMode ?: -1
            } catch (_: Throwable) {
                -1
            }
        }
        if (mode < 0) return
        if (isInitialSticky) {
            lastRingerMode = mode
            return
        }
        if (mode == lastRingerMode) return
        lastRingerMode = mode

        val soundMode = when (mode) {
            AudioManager.RINGER_MODE_SILENT -> SoundMode.SILENT
            AudioManager.RINGER_MODE_VIBRATE -> SoundMode.VIBRATE
            AudioManager.RINGER_MODE_NORMAL -> SoundMode.RING
            else -> return
        }
        upsertActivity(
            kind = ActivityKind.SOUND,
            sourceKey = "system:sound",
            data = ActivityData(soundMode = soundMode),
            triggerPeek = true
        )
    }

    private fun handleInterruptionFilterChanged(context: Context) {
        val nowDnd = readDndEnabled(context) ?: return
        val prev = lastDndOn
        lastDndOn = nowDnd
        if (prev == null || prev == nowDnd) return

        if (nowDnd) {
            upsertActivity(
                kind = ActivityKind.SOUND,
                sourceKey = "system:sound",
                data = ActivityData(soundMode = SoundMode.DND),
                triggerPeek = true
            )
        } else {
            val curSound = _state.value.activities[ActivityKind.SOUND]
            if (curSound?.soundMode == SoundMode.DND) {
                dismiss(ActivityKind.SOUND)
            }
        }
    }

    private fun handleHeadsetPlug(intent: Intent, isInitialSticky: Boolean) {
        val plugState = intent.getIntExtra("state", -1)
        if (plugState != 0 && plugState != 1) return
        val prev = lastWiredHeadsetState
        lastWiredHeadsetState = plugState
        if (isInitialSticky) return

        if (plugState == 1 && prev != 1) {
            upsertActivity(
                kind = ActivityKind.HEADPHONES,
                sourceKey = "system:headphones",
                data = ActivityData(),
                triggerPeek = true
            )
        } else if (plugState == 0) {
            removeBySource(ActivityKind.HEADPHONES, "system:headphones")
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleBluetoothAcl(context: Context, intent: Intent, connected: Boolean) {
        val s = _state.value.settings
        if (!s.enabled || !s.isActivityEnabled("bluetooth")) return
        if (!NovaPermissions.isNearbyDevicesGranted(context)) return

        val device = try {
            IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } catch (_: Throwable) {
            null
        } ?: return

        // Avoid duplicating events already owned by Group 3 Earbud battery, Car, or Smartwatch
        if (AccessoriesAndSharingMonitor.shouldSuppressGenericBluetooth(context, device)) return

        val name = try {
            val alias = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) device.alias else null
            (alias?.takeIf { it.isNotBlank() } ?: device.name)?.trim()
        } catch (_: SecurityException) {
            return
        } catch (_: Throwable) {
            null
        }
        // Rule: show only real data; if Android does not give a device name, do not invent one
        if (name.isNullOrBlank()) return

        val addr = try {
            device.address ?: name
        } catch (_: Throwable) {
            name
        }
        val sig = "$addr:$connected"
        val now = nowSec()
        if (sig == lastBtSignature && (now - lastBtEventSec) < 1.5) return
        lastBtSignature = sig
        lastBtEventSec = now

        upsertActivity(
            kind = ActivityKind.BLUETOOTH,
            sourceKey = "bt:$addr",
            data = ActivityData(
                btConnected = connected,
                btName = name,
                btLevel = -1, // No official public Android API gives BT device battery
                settled = false
            ),
            triggerPeek = true
        )
    }

    private fun buildRealChargingSubtitle(context: Context, pct: Int, plugged: Int): String {
        if (pct >= 100) return "Fully charged"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                val remMs = bm?.computeChargeTimeRemaining() ?: -1L
                if (remMs > 0L) {
                    val mins = (remMs / 60_000L).toInt().coerceAtLeast(1)
                    return if (mins >= 60) {
                        val h = mins / 60
                        val m = mins % 60
                        if (m == 0) "$h hr to full" else "$h hr $m min to full"
                    } else {
                        "$mins min to full"
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC power"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> ""
        }
    }

    private fun readRealWattage(context: Context, batteryIntent: Intent): String? {
        return try {
            val voltageMv = batteryIntent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
            if (voltageMv <= 0) return null
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return null
            val currentUa = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            if (currentUa == Int.MIN_VALUE || currentUa == 0) return null
            val absUa = abs(currentUa.toLong())
            if (absUa < 50_000L || absUa > 30_000_000L) return null
            val watts = ((voltageMv.toDouble() / 1000.0) * (absUa.toDouble() / 1_000_000.0)).roundToInt()
            if (watts in 1..240) "$watts W" else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun needsTimerLoop(st: LiveOverlayState): Boolean =
        st.peek != null ||
            (st.openKind != null && st.settings.autoCollapse > 0 && st.openKind != ActivityKind.INCOMING && st.openKind != ActivityKind.ALARM) ||
            st.activities.containsKey(ActivityKind.MUSIC) ||
            st.activities[ActivityKind.SCORE]?.realScoreEventWord != null ||
            liveScoreEntries.size > 1 ||
            st.activities[ActivityKind.ONGOING]?.realCallHasDuration == true ||
            st.activities[ActivityKind.VIDEOCALL]?.realCallHasDuration == true ||
            (st.activities[ActivityKind.TIMER]?.running == true && (st.activities[ActivityKind.TIMER]?.realTimerEndWallMs ?: 0L) > 0L) ||
            (st.activities[ActivityKind.STOPWATCH]?.running == true && (st.activities[ActivityKind.STOPWATCH]?.realStopwatchStartWallMs ?: 0L) > 0L) ||
            (st.activities[ActivityKind.DELIVERY]?.realDeliveryRemoveAtElapsedMs ?: 0L) > 0L

    private fun ensureTimerLoop() {
        val st = _state.value
        if (!needsTimerLoop(st)) {
            timerJob?.cancel()
            timerJob = null
            return
        }
        if (timerJob?.isActive == true) return
        timerJob = scope.launch {
            var prevTickSec = nowSec()
            while (true) {
                val curBefore = _state.value
                val swRunning = curBefore.activities[ActivityKind.STOPWATCH]?.let {
                    it.running && it.realStopwatchStartWallMs > 0L
                } == true
                val swExpanded = swRunning && curBefore.openKind == ActivityKind.STOPWATCH
                val musicOpen = curBefore.openKind == ActivityKind.MUSIC &&
                    curBefore.activities[ActivityKind.MUSIC]?.playing == true
                val stepMs = when {
                    curBefore.isScreenOff -> 1000L
                    swExpanded -> 60L
                    curBefore.peek != null -> 150L
                    swRunning -> 250L
                    musicOpen -> 250L
                    else -> 1000L
                }
                delay(stepMs)
                val cur = _state.value
                val t = nowSec()
                val dt = (t - prevTickSec).coerceIn(0.05, 1.0).toFloat()
                prevTickSec = t

                var nextActs = cur.activities
                var nextKeys = cur.sourceKeys
                var nextPeek = cur.peek
                var nextOpen = cur.openKind
                var nextFocus = cur.focus
                var changed = false

                // 1. Live Music position + 60-second paused removal
                val music = nextActs[ActivityKind.MUSIC]
                if (music != null) {
                    if (music.playing) {
                        if (music.realTrackLastUpdateElapsedMs > 0L) {
                            val elapsedSec = ((SystemClock.elapsedRealtime() - music.realTrackLastUpdateElapsedMs) * music.realTrackSpeed) / 1000f
                            val rawPos = (music.realTrackBasePosSec + elapsedSec).coerceAtLeast(0f)
                            val newPos = if (music.realTrackDurationSec > 0f) rawPos.coerceAtMost(music.realTrackDurationSec) else rawPos
                            if (abs(newPos - music.pos) >= 0.2f || music.pausedStillSec != 0f) {
                                nextActs = nextActs + (ActivityKind.MUSIC to music.copy(pos = newPos, pausedStillSec = 0f))
                                changed = true
                            }
                        }
                    } else {
                        val nextPaused = music.pausedStillSec + dt
                        if (nextPaused >= 60f) {
                            // Remove after 60 seconds paused
                            nextActs = nextActs - ActivityKind.MUSIC
                            nextKeys = nextKeys - ActivityKind.MUSIC
                            if (nextOpen == ActivityKind.MUSIC) nextOpen = null
                            if (nextFocus == ActivityKind.MUSIC) nextFocus = null
                            if (nextPeek?.kind == ActivityKind.MUSIC) nextPeek = null
                            RealActionStore.activeMediaController = null
                            AudioWaveEngine.stop()
                            changed = true
                        } else {
                            nextActs = nextActs + (ActivityKind.MUSIC to music.copy(pausedStillSec = nextPaused))
                            changed = true
                        }
                    }
                }

                // 1b. Live Score event alert expiration & multi-match 8s rotation within the single SCORE slot
                val score = nextActs[ActivityKind.SCORE]
                if (score != null && score.realScoreEventWord != null && score.realScoreEventUntilSec > 0.0 && t >= score.realScoreEventUntilSec) {
                    nextActs = nextActs + (
                        ActivityKind.SCORE to score.copy(
                            realScoreEventWord = null,
                            realScoreEventDetail = null,
                            realScoreEventUntilSec = 0.0
                        )
                    )
                    changed = true
                } else if (liveScoreEntries.size > 1 && score?.realScoreEventWord == null && t - lastLiveScoreRotSec >= 8.0) {
                    liveScoreRotIndex = (liveScoreRotIndex + 1) % liveScoreEntries.size
                    lastLiveScoreRotSec = t
                    val entries = liveScoreEntries.values.toList()
                    val entry = entries[liveScoreRotIndex]
                    RealActionStore.liveScore = entry.handles
                    val counter = "${liveScoreRotIndex + 1}/${entries.size}"
                    val comp = entry.data.realScoreCompetition?.takeIf { it.isNotBlank() }
                    nextActs = nextActs + (
                        ActivityKind.SCORE to entry.data.copy(
                            realScoreCompetition = if (comp != null) "$comp · $counter" else "Match $counter"
                        )
                    )
                    nextKeys = nextKeys + (ActivityKind.SCORE to "score:${entry.key}")
                    changed = true
                }

                // 1c. Real Delivery "Delivered" 5-second auto-removal (falls back to next active order if tracked)
                val delivery = nextActs[ActivityKind.DELIVERY]
                if (delivery != null &&
                    delivery.realDeliveryRemoveAtElapsedMs > 0L &&
                    SystemClock.elapsedRealtime() >= delivery.realDeliveryRemoveAtElapsedMs
                ) {
                    val nextPrimary = DeliveryTracker.pruneExpiredDelivered(SystemClock.elapsedRealtime())
                    if (nextPrimary != null) {
                        RealActionStore.delivery = nextPrimary.handles
                        nextActs = nextActs + (ActivityKind.DELIVERY to nextPrimary.toActivityData())
                        nextKeys = nextKeys + (ActivityKind.DELIVERY to "delivery:${nextPrimary.sbnKey}")
                    } else {
                        RealActionStore.delivery = null
                        nextActs = nextActs - ActivityKind.DELIVERY
                        nextKeys = nextKeys - ActivityKind.DELIVERY
                        if (nextOpen == ActivityKind.DELIVERY) nextOpen = null
                        if (nextFocus == ActivityKind.DELIVERY) nextFocus = null
                        if (nextPeek?.kind == ActivityKind.DELIVERY) nextPeek = null
                    }
                    changed = true
                }

                // 2. Real Ongoing Call & Video Call duration tick
                val ongoing = nextActs[ActivityKind.ONGOING]
                if (ongoing != null && ongoing.realCallHasDuration) {
                    val newElapsed = when {
                        ongoing.realCallStartWallMs > 0L -> ((System.currentTimeMillis() - ongoing.realCallStartWallMs) / 1000f).coerceAtLeast(0f)
                        ongoing.realCallStartElapsedMs > 0L -> ((SystemClock.elapsedRealtime() - ongoing.realCallStartElapsedMs) / 1000f).coerceAtLeast(0f)
                        else -> ongoing.elapsed
                    }
                    if (abs(newElapsed - ongoing.elapsed) >= 0.5f) {
                        nextActs = nextActs + (ActivityKind.ONGOING to ongoing.copy(elapsed = newElapsed))
                        changed = true
                    }
                }
                val vcall = nextActs[ActivityKind.VIDEOCALL]
                if (vcall != null && vcall.realCallHasDuration) {
                    val newElapsed = when {
                        vcall.realCallStartWallMs > 0L -> ((System.currentTimeMillis() - vcall.realCallStartWallMs) / 1000f).coerceAtLeast(0f)
                        vcall.realCallStartElapsedMs > 0L -> ((SystemClock.elapsedRealtime() - vcall.realCallStartElapsedMs) / 1000f).coerceAtLeast(0f)
                        else -> vcall.elapsed
                    }
                    if (abs(newElapsed - vcall.elapsed) >= 0.5f) {
                        nextActs = nextActs + (ActivityKind.VIDEOCALL to vcall.copy(elapsed = newElapsed))
                        changed = true
                    }
                }

                // 2b. Real Clock Timer countdown tick (every second from real chronometer target wall time)
                val realTimer = nextActs[ActivityKind.TIMER]
                if (realTimer != null && realTimer.running && realTimer.realTimerEndWallMs > 0L) {
                    val remSec = ((realTimer.realTimerEndWallMs - System.currentTimeMillis()) / 1000f).coerceAtLeast(0f)
                    val prevSecCeil = kotlin.math.ceil(realTimer.timerLeft).toInt()
                    val newSecCeil = kotlin.math.ceil(remSec).toInt()
                    if (remSec <= 0f) {
                        // Timer genuinely reached 0 while its notification is still active -> show completion animation
                        nextActs = nextActs - ActivityKind.TIMER
                        nextKeys = nextKeys - ActivityKind.TIMER
                        if (nextOpen == ActivityKind.TIMER) nextOpen = null
                        if (nextFocus == ActivityKind.TIMER) nextFocus = null
                        if (nextPeek?.kind == ActivityKind.TIMER) nextPeek = null
                        val doneData = ActivityData(
                            timerLen = realTimer.timerLen,
                            realTimerLabel = realTimer.realTimerLabel,
                            realTimerHasDuration = realTimer.realTimerHasDuration,
                            realTimerActions = realTimer.realTimerActions,
                            hasContentIntent = realTimer.hasContentIntent
                        )
                        nextActs = nextActs + (ActivityKind.TIMERDONE to doneData)
                        nextKeys = nextKeys + (ActivityKind.TIMERDONE to (cur.sourceKeys[ActivityKind.TIMER] ?: "timer:done"))
                        if (!cur.isLandscape || cur.settings.landAlerts) {
                            nextOpen = null
                            nextPeek = PeekState(ActivityKind.TIMERDONE, t + if (cur.isLandscape) max(6.0, 9.0) else 9.0)
                            nextFocus = null
                        }
                        changed = true
                    } else if (newSecCeil != prevSecCeil || abs(remSec - realTimer.timerLeft) >= 0.35f) {
                        nextActs = nextActs + (ActivityKind.TIMER to realTimer.copy(timerLeft = remSec))
                        changed = true
                    }
                }

                // 2c. Real Clock Stopwatch count-up tick (from real chronometer start wall time)
                val realSw = nextActs[ActivityKind.STOPWATCH]
                if (realSw != null && realSw.running && realSw.realStopwatchStartWallMs > 0L) {
                    val newElapsed = ((System.currentTimeMillis() - realSw.realStopwatchStartWallMs) / 1000f).coerceAtLeast(0f)
                    val threshold = if (nextOpen == ActivityKind.STOPWATCH) 0.04f else 0.45f
                    if (abs(newElapsed - realSw.elapsed) >= threshold) {
                        nextActs = nextActs + (ActivityKind.STOPWATCH to realSw.copy(elapsed = newElapsed))
                        changed = true
                    }
                }

                // 3. Peek & settle expiration
                val pk = nextPeek
                if (pk != null && t >= pk.untilSec) {
                    val a = nextActs[pk.kind]
                    if (pk.kind.settle && a != null && !a.settled && !cur.isLandscape) {
                        // HTML settle rule (Bluetooth): 2.4s medium -> 2.2s compact -> dismiss
                        nextActs = nextActs + (pk.kind to a.copy(settled = true, rev = a.rev + 1))
                        nextPeek = PeekState(pk.kind, t + 2.2)
                    } else {
                        nextPeek = null
                        val transientHotspotOff = pk.kind == ActivityKind.HOTSPOT && a?.realHsOn == false
                        if (pk.kind.peek || a?.done != null || transientHotspotOff) {
                            nextActs = nextActs - pk.kind
                            nextKeys = nextKeys - pk.kind
                            if (nextFocus == pk.kind) nextFocus = null
                        }
                    }
                    changed = true
                }

                // 4. Auto-collapse expanded card (never auto-collapse pinned route window, ringing call/alarm, active reply, or open lyrics)
                val isTypingReply = nextOpen == ActivityKind.NOTIF && nextActs[ActivityKind.NOTIF]?.replying == true
                val isReadingLyrics = nextOpen == ActivityKind.MUSIC && nextActs[ActivityKind.MUSIC]?.musicShowLyrics == true
                val exemptAutoCollapse = cur.navRoutePinned || nextOpen == ActivityKind.INCOMING || nextOpen == ActivityKind.ALARM
                if (nextOpen != null && !isTypingReply && !isReadingLyrics && !exemptAutoCollapse && cur.settings.autoCollapse > 0 && t - lastTouchedSec > cur.settings.autoCollapse) {
                    val collapsedKind = nextOpen
                    nextOpen = null
                    if (collapsedKind.peek || nextActs[collapsedKind]?.done != null) {
                        nextActs = nextActs - collapsedKind
                        nextKeys = nextKeys - collapsedKind
                        if (nextFocus == collapsedKind) nextFocus = null
                    }
                    changed = true
                }

                if (changed) {
                    _state.update {
                        it.copy(
                            activities = nextActs,
                            sourceKeys = nextKeys,
                            peek = nextPeek,
                            openKind = nextOpen,
                            focus = nextFocus
                        )
                    }
                }
                if (!needsTimerLoop(_state.value)) {
                    break
                }
            }
        }
    }
}
