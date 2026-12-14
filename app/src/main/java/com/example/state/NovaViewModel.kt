package com.example.state

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.ActivityKind
import com.example.model.DEFAULT_ACTIVITY_TOGGLES
import com.example.model.DEFAULT_APP_TOGGLES
import com.example.model.LandscapeMode
import com.example.model.MotionPreset
import com.example.model.MusicWaveMotion
import com.example.model.MusicWaveStyle
import com.example.model.NavManeuver
import com.example.model.NotifBehaviour
import com.example.model.NotifPreviewMode
import com.example.BuildConfig
import com.example.model.NovaData
import com.example.model.NovaSettings
import com.example.model.NovaSettingsRepository
import com.example.model.ReleaseEntry
import com.example.model.ReleaseItem
import com.example.model.ReleaseNotes
import com.example.model.Screen
import com.example.model.SoundMode
import com.example.model.novaDataStore
import com.example.overlay.AudioWaveEngine
import com.example.overlay.DeliveryTracker
import com.example.overlay.InstalledAppInfo
import com.example.overlay.InstalledAppsLoader
import com.example.overlay.LiveIslandEngine
import com.example.overlay.LyricsRepository
import com.example.overlay.NovaPermissions
import com.example.overlay.OverlayCoordinator
import com.example.overlay.RealMapLocationTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ActivityData(
    val rev: Int = 1,
    val done: String? = null,
    val tucked: Boolean = false,
    val settled: Boolean = false,
    val expiresAtSec: Double? = null,
    // Music
    val trackIndex: Int = 0,
    val pos: Float = 48f,
    val playing: Boolean = true,
    val outputIdx: Int = 0,
    val pausedStillSec: Float = 0f,
    val musicLikedDemo: Boolean = false,
    val musicShowLyrics: Boolean = false,
    // Notification
    val appId: String = "mail",
    val noteIdx: Int = 0,
    val count: Int = 1,
    val replying: Boolean = false,
    val draft: String = "",
    val sentText: String = "",
    // Sound
    val soundMode: SoundMode = SoundMode.SILENT,
    // Call / Video / Rec / Stopwatch
    val elapsed: Float = 0f,
    val muted: Boolean = false,
    val speaker: Boolean = false,
    val hold: Boolean = false,
    val camOn: Boolean = true,
    val swapVideo: Boolean = false,
    val running: Boolean = true,
    val laps: List<Float> = emptyList(),
    // Nav
    val navStep: Int = 0,
    val navDist: Float = 300f,
    val navVoice: Boolean = true,
    val navWarned: Boolean = false,
    val navLanes: Boolean = false,
    // Delivery
    val deliverySvc: String = "food",
    val deliveryStep: Int = 1,
    val deliveryProgress: Float = 0.45f,
    // Charging / Low battery
    val batteryLevel: Int = 64,
    val batterySaver: Boolean = false,
    val chargeSub: String? = null,
    val chargeWatt: String? = null,
    // Timer
    val timerLen: Float = 300f,
    val timerLeft: Float = 272f,
    // Bluetooth
    val btConnected: Boolean = true,
    val btName: String = "Halo Buds 2",
    val btLevel: Int = 82,
    // Alarm
    val alarmTime: String = "07:00",
    val alarmLabel: String = "Wake up",
    val alarmState: String = "ringing", // "ringing" | "snoozed"
    val alarmLeft: Float = 540f,
    // Download
    val dlName: String = "Delhi map",
    val dlMb: Int = 240,
    val dlProgress: Float = 0.18f,
    val paused: Boolean = false,
    // Hotspot
    val hsDevices: Int = 1,
    val hsMb: Float = 48f,
    val realHsOn: Boolean = true,
    val realHsCountKnown: Boolean = false,
    val realHsNoticeTitle: String? = null,
    val realHsNoticeSub: String? = null,
    val realHsCountSource: String? = null,
    // Network notices (Internet lost/back)
    val netTitle: String = "Internet back",
    val netSub: String = "Back online",
    val netIcon: String = "wifi",
    val netTone: String = "live",
    // Group 1 privacy & system indicators
    val sysOn: Boolean = true,
    val torchCanTurnOff: Boolean = true,
    val torchMaxLevel: Int = 0,
    val torchLevel: Int = 0,
    val wifiTitle: String = "Wi-Fi on",
    val wifiSub: String = "Connected",
    val wifiIcon: String = "wifi",
    // Workout
    val wkName: String = "Dumbbell row",
    val wkNext: String = "Close-grip push-up",
    val wkSet: Int = 1,
    val wkSets: Int = 3,
    val wkLen: Float = 45f,
    val wkLeft: Float = 27f,
    val wkRest: Boolean = false,
    // Rain
    val rainMins: Int = 15,
    val rainTick: Float = 0f,
    // Score
    val scoreA: Int = 1,
    val scoreB: Int = 2,
    val matchMin: Int = 63,
    val matchTick: Float = 0f,
    val goal: Boolean = false,
    // Real overlay feedback (never shows "Demonstration only")
    val doneSub: String? = null,
    val doneIsError: Boolean = false,
    // Real overlay notification (kept strictly in RAM)
    val realNotifKey: String? = null,
    val realAppName: String? = null,
    val realAppIcon: Bitmap? = null,
    val realAvatar: Bitmap? = null,
    val realMessagePhoto: Bitmap? = null,
    val realSender: String? = null,
    val realText: String? = null,
    val hasRemoteReply: Boolean = false,
    val realQuickReplies: List<String> = emptyList(),
    val hasContentIntent: Boolean = false,
    val realNotifRemoved: Boolean = false,
    val realNotifPackage: String? = null,
    // Real overlay calls & missed calls
    val realCallerName: String? = null,
    val realCallerInitials: String? = null,
    val realCallHasAnswer: Boolean = false,
    val realCallHasDecline: Boolean = false,
    val realCallHasHangup: Boolean = false,
    val realCallCanMute: Boolean = false,
    val realCallCanSpeaker: Boolean = false,
    val realCallCanHold: Boolean = false,
    val realCallCanCamera: Boolean = false,
    val realCallIsVideo: Boolean = false,
    val realCallInCallBound: Boolean = false,
    val realCallIsSelfManaged: Boolean = false,
    val realCallIsPhoneApp: Boolean = false,
    val realCallHasDuration: Boolean = false,
    val realCallStartWallMs: Long = 0L,
    val realCallStartElapsedMs: Long = 0L,
    val realCallActions: List<String> = emptyList(),
    val realMissedActions: List<String> = emptyList(),
    // Real overlay music (MediaSessionManager)
    val realTrackTitle: String? = null,
    val realTrackArtist: String? = null,
    val realTrackAlbum: String? = null,
    val realTrackDurationSec: Float = 0f,
    val realTrackArt: Bitmap? = null,
    val realTrackAccentArgb: Long? = null,
    val realTrackBgArgb: Long? = null,
    val realTrackBasePosSec: Float = 0f,
    val realTrackLastUpdateElapsedMs: Long = 0L,
    val realTrackSpeed: Float = 1f,
    val realCanPrev: Boolean = false,
    val realCanPlayPause: Boolean = false,
    val realCanNext: Boolean = false,
    val realCanSeek: Boolean = false,
    val realCanFavorite: Boolean = false,
    val realIsFavorited: Boolean = false,
    // Real overlay timer (Clock notification chronometer)
    val realTimerLabel: String? = null,
    val realTimerEndWallMs: Long = 0L,
    val realTimerHasDuration: Boolean = false,
    val realTimerActions: List<String> = emptyList(),
    // Real overlay stopwatch (Clock notification count-up chronometer)
    val realStopwatchStartWallMs: Long = 0L,
    val realStopwatchActions: List<String> = emptyList(),
    // Real overlay alarm (Clock / CATEGORY_ALARM notification)
    val realAlarmTime: String? = null,
    val realAlarmLabel: String? = null,
    val realAlarmActions: List<String> = emptyList(),
    // Real overlay download (progress notification)
    val realDlTitle: String? = null,
    val realDlSub: String? = null,
    val realDlIndeterminate: Boolean = false,
    val realDlHasPercent: Boolean = false,
    val realDlActions: List<String> = emptyList(),
    // Delivery (shared by both live notifications and demo sample data)
    val realDeliveryTitle: String? = null,
    val realDeliveryText: String? = null,
    val realDeliveryStep: Int? = null,
    val realDeliveryDelivered: Boolean = false,
    val realDeliveryEta: String? = null,
    val realDeliveryProgress: Float? = null,
    val realDeliveryHasRealProgress: Boolean = false,
    val realDeliveryRemoveAtElapsedMs: Long = 0L,
    val realDeliveryActions: List<String> = emptyList(),
    // Real overlay navigation (ongoing navigation notification)
    val realNavIcon: Bitmap? = null,
    val realNavTurnIconName: String = "navup",
    val realNavDistance: String? = null,
    val realNavDistanceMeters: Float? = null,
    val realNavRoad: String? = null,
    val realNavToward: String? = null,
    val realNavInstruction: String? = null,
    val realNavManeuver: NavManeuver? = null,
    val realNavArrival: String? = null,
    val realNavDistanceLeft: String? = null,
    val realNavHasExit: Boolean = false,
    val realNavHasVoice: Boolean = false,
    val realNavVoiceMuted: Boolean = false,
    val realNavActions: List<String> = emptyList(),
    // Real overlay live scores (ongoing sports notifications from allowed apps)
    val realScoreSport: String? = null,
    val realScoreCompetition: String? = null,
    val realScoreTeamA: String? = null,
    val realScoreTeamB: String? = null,
    val realScoreValA: String? = null,
    val realScoreValB: String? = null,
    val realScorePeriod: String? = null,
    val realScoreStatus: String? = null,
    val realScoreScorers: String? = null,
    val realScoreEventWord: String? = null,
    val realScoreEventDetail: String? = null,
    val realScoreEventUntilSec: Double = 0.0,
    val realScoreLogo: Bitmap? = null,
    // Real overlay rides & travel (Group 2: Taxi and ride, Flight, Train and bus)
    val realRideDriver: String? = null,
    val realRideCar: String? = null,
    val realRidePlate: String? = null,
    val realRideMinutes: Int? = null,
    val realRideArrived: Boolean = false,
    val realRideProgress: Float? = null,
    val realRideDestination: String? = null,
    val realRideHeadline: String? = null,
    val realRideDetail: String? = null,
    val realRideActions: List<String> = emptyList(),
    val realFlightNumber: String? = null,
    val realFlightGate: String? = null,
    val realFlightBoarding: String? = null,
    val realFlightDeparture: String? = null,
    val realFlightArrival: String? = null,
    val realFlightProgress: Float? = null,
    val realFlightActions: List<String> = emptyList(),
    val realTransitName: String? = null,
    val realTransitPlatform: String? = null,
    val realTransitDeparture: String? = null,
    val realTransitStatus: String? = null,
    val realTransitLate: Boolean = false,
    val realTransitProgress: Float? = null,
    val realTransitActions: List<String> = emptyList(),
    // Group 3: Accessories & sharing (Earbuds, File transfer, Casting, Car, Smartwatch)
    val earbudConnected: Boolean = true,
    val earbudName: String = "Halo Buds 2",
    val earbudBattery: Int? = null,
    val earbudLeftBattery: Int? = null,
    val earbudRightBattery: Int? = null,
    val earbudCaseBattery: Int? = null,
    val transferFileName: String? = null,
    val transferPeer: String? = null,
    val transferDirection: String? = null,
    val transferPercent: Int? = null,
    val transferIndeterminate: Boolean = false,
    val transferComplete: Boolean = false,
    val transferFailed: Boolean = false,
    val transferCancelLabel: String? = null,
    val transferActions: List<String> = emptyList(),
    val castDeviceName: String = "Living Room TV",
    val castSubtitle: String = "Screen casting",
    val castCanStop: Boolean = false,
    val carConnected: Boolean = true,
    val carName: String = "Android Auto",
    val carSubtitle: String = "Connected",
    val watchConnected: Boolean = true,
    val watchName: String = "Pixel Watch",
    val watchBattery: Int? = null
)

enum class IslandMode { HIDDEN, IDLE, COMPACT, MEDIUM, BANNER, EXPANDED, REST, GLANCE }

data class PreviewSpec(
    val mode: String, // "hidden", "idle", "compact", "medium", "split", "three", "expanded"
    val kind: ActivityKind = ActivityKind.MUSIC,
    val second: ActivityKind = ActivityKind.TIMER
)

data class IslandModel(
    val mode: IslandMode,
    val primary: ActivityKind? = null,
    val second: ActivityKind? = null,
    val third: ActivityKind? = null,
    val userOpened: Boolean = false
) {
    fun stageLabel(): String {
        val base = when (mode) {
            IslandMode.REST -> "Resting"
            IslandMode.HIDDEN -> "Hidden"
            IslandMode.IDLE -> "Idle"
            IslandMode.COMPACT -> when {
                third != null -> "Three activities"
                second != null -> "Two activities"
                else -> "Compact"
            }
            IslandMode.MEDIUM -> "Medium"
            IslandMode.BANNER -> "Banner"
            IslandMode.EXPANDED -> "Expanded"
            IslandMode.GLANCE -> "Glance"
        }
        return if (primary != null) "$base · ${primary.label}" else base
    }
}

data class RecentLogEntry(
    val kind: ActivityKind,
    val title: String,
    val whenText: String,
    val snapshot: ActivityData? = null
)

data class ToastState(
    val message: String,
    val actionLabel: String? = null,
    val action: (() -> Unit)? = null
)

data class PeekState(val kind: ActivityKind, val untilSec: Double)

data class TourState(val stepIndex: Int, val totalSteps: Int, val name: String)

enum class NavTransition { TAB, PUSH, POP }

enum class DemoOrientation(val key: String, val label: String) {
    PORTRAIT("portrait", "Portrait"),
    LAND_L("land_l", "Land L"),
    LAND_R("land_r", "Land R")
}

enum class BackdropKind(val key: String, val label: String) {
    NOVA("nova", "Default"),
    HOME("home", "Home screen"),
    READ("read", "Reading"),
    LOCK("lock", "Locked")
}

sealed interface ActiveSheet {
    data class Permission(val permId: String) : ActiveSheet
    data object AccessibilityDisclosure : ActiveSheet
    data object RestrictedSettings : ActiveSheet
    data object BatteryGuide : ActiveSheet
    data object Troubleshooting : ActiveSheet
    data object ResetConfirm : ActiveSheet
    data class Info(val key: String) : ActiveSheet
    data object RealMapOptIn : ActiveSheet
}

data class NovaUiState(
    val settings: NovaSettings = NovaSettings(),
    val settingsLoaded: Boolean = false,
    val screen: Screen = Screen.SPLASH,
    val transition: NavTransition = NavTransition.TAB,
    val obStep: Int = 0,
    val obPicked: Boolean = false,
    val activities: Map<ActivityKind, ActivityData> = emptyMap(),
    val sampleStore: Map<ActivityKind, ActivityData> = emptyMap(),
    val focus: ActivityKind? = null,
    val openKind: ActivityKind? = null,
    val navRoutePinned: Boolean = false,
    val peek: PeekState? = null,
    val preview: PreviewSpec? = PreviewSpec("hidden"),
    val inVideoCall: Boolean = false,
    val backdrop: BackdropKind = BackdropKind.NOVA,
    val isLandscape: Boolean = false,
    val demoOrientation: DemoOrientation = DemoOrientation.PORTRAIT,
    val activeSheet: ActiveSheet? = null,
    val toast: ToastState? = null,
    val tour: TourState? = null,
    val appFilter: String = "all",
    val appQuery: String = "",
    val recentLog: List<RecentLogEntry> = listOf(
        RecentLogEntry(ActivityKind.MUSIC, "Low Tide · Mara Vell", "Earlier, sample"),
        RecentLogEntry(ActivityKind.NOTIF, "Letterbox · Anika Rao", "Earlier, sample"),
        RecentLogEntry(ActivityKind.TIMER, "Timer · 5 minutes", "Earlier, sample")
    ),
    val permStatus: Map<String, Boolean> = mapOf(
        "overlay" to false,
        "access" to false,
        "notif" to false,
        "battery" to false,
        "post" to false,
        "nearby" to false,
        "phone" to false,
        "answer" to false
    ),
    val realMapState: String = "off", // "off", "sample", "mine"
    val slideDir: Int = 0, // -1 left, 0 none, 1 right
    val tickCounter: Long = 0L,
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val storyFirstRun: Boolean = false,
    val whatsNewPopup: ReleaseEntry? = null,
    val highlightAnchor: String? = null
) {
    val locked: Boolean get() = backdrop == BackdropKind.LOCK

    fun isPermGranted(id: String): Boolean =
        if (id == "media") permStatus["notif"] == true else permStatus[id] == true

    fun priorityOf(kind: ActivityKind): Int {
        val d = activities[kind]
        return if (kind == ActivityKind.ALARM && d?.alarmState == "snoozed") 35 else kind.basePriority
    }

    fun activeList(): List<ActivityKind> = activities.keys
        .filter { settings.isActivityEnabled(it.actKey) && !(inVideoCall && it == ActivityKind.VIDEOCALL) }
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

    fun dataFor(kind: ActivityKind): ActivityData =
        if (preview != null) sampleStore[kind] ?: freshData(kind)
        else activities[kind] ?: freshData(kind)

    fun islandModel(): IslandModel {
        val list = activeList()
        if (isLandscape) {
            val pv = preview
            if (pv != null) {
                return when (pv.mode) {
                    "hidden" -> IslandModel(IslandMode.HIDDEN)
                    "idle", "compact" -> IslandModel(if (settings.land == LandscapeMode.HIDE) IslandMode.HIDDEN else IslandMode.REST)
                    "medium" -> IslandModel(IslandMode.GLANCE, primary = pv.kind)
                    else -> IslandModel(IslandMode.EXPANDED, primary = pv.kind, userOpened = true)
                }
            }
            if (!settings.enabled) return IslandModel(IslandMode.HIDDEN)
            if (openKind != null && list.contains(openKind)) {
                return IslandModel(IslandMode.EXPANDED, primary = openKind, userOpened = true)
            }
            if (settings.landAlerts) {
                val id = urgentKind(list) ?: peek?.kind?.takeIf { list.contains(it) }
                if (id != null) return IslandModel(IslandMode.GLANCE, primary = id)
            }
            return IslandModel(if (settings.land == LandscapeMode.HIDE) IslandMode.HIDDEN else IslandMode.REST)
        }
        val pv = preview
        if (pv != null) {
            return when (pv.mode) {
                "hidden" -> IslandModel(IslandMode.HIDDEN)
                "idle" -> IslandModel(IslandMode.IDLE)
                "compact" -> IslandModel(IslandMode.COMPACT, primary = pv.kind)
                "split" -> IslandModel(IslandMode.COMPACT, primary = pv.kind, second = pv.second)
                "three" -> IslandModel(IslandMode.COMPACT, primary = ActivityKind.NAV, second = ActivityKind.TIMER, third = ActivityKind.CHARGING)
                "medium" -> IslandModel(if (hasMediumView(pv.kind, dataFor(pv.kind))) IslandMode.MEDIUM else IslandMode.BANNER, primary = pv.kind)
                else -> IslandModel(IslandMode.EXPANDED, primary = pv.kind)
            }
        }
        if (!settings.enabled) return IslandModel(IslandMode.HIDDEN)
        val ringing = urgentKind(list)
        if (ringing != null) {
            val d = dataFor(ringing)
            return IslandModel(if (hasMediumView(ringing, d)) IslandMode.MEDIUM else IslandMode.BANNER, primary = ringing)
        }
        if (navRoutePinned && list.contains(ActivityKind.NAV)) {
            return IslandModel(IslandMode.EXPANDED, primary = ActivityKind.NAV, userOpened = true)
        }
        if (openKind != null && list.contains(openKind)) {
            return IslandModel(IslandMode.EXPANDED, primary = openKind, userOpened = true)
        }
        val pk = peek
        if (pk != null && list.contains(pk.kind)) {
            val d = dataFor(pk.kind)
            val small = pk.kind.slim || (pk.kind.settle && d.settled)
            val mode = when {
                small -> IslandMode.COMPACT
                d.done != null || hasMediumView(pk.kind, d) -> IslandMode.MEDIUM
                else -> IslandMode.BANNER
            }
            return IslandModel(mode, primary = pk.kind)
        }
        val id = primaryKind(list)
            ?: return IslandModel(if (settings.showIdle) IslandMode.IDLE else IslandMode.HIDDEN)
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

fun hasMediumView(kind: ActivityKind, d: ActivityData): Boolean {
    if (d.done != null) return true
    if (kind == ActivityKind.NAV && d.navLanes) return false
    return when (kind) {
        ActivityKind.MUSIC, ActivityKind.INCOMING, ActivityKind.ONGOING,
        ActivityKind.TIMER, ActivityKind.STOPWATCH, ActivityKind.BLUETOOTH,
        ActivityKind.NAV, ActivityKind.DELIVERY, ActivityKind.HEADPHONES,
        ActivityKind.RIDE, ActivityKind.FLIGHT, ActivityKind.TRANSIT,
        ActivityKind.EARBUDS, ActivityKind.TRANSFER, ActivityKind.CASTING,
        ActivityKind.CAR, ActivityKind.WATCH,
        ActivityKind.NETWORK,
        ActivityKind.CAMERA, ActivityKind.MIC, ActivityKind.TORCH,
        ActivityKind.AIRPLANE, ActivityKind.WIFI, ActivityKind.NFC, ActivityKind.FOCUS,
        ActivityKind.SCREENREC, ActivityKind.VOICEREC, ActivityKind.ALARM,
        ActivityKind.DOWNLOAD, ActivityKind.HOTSPOT, ActivityKind.WORKOUT,
        ActivityKind.RAIN, ActivityKind.SCORE -> true
        else -> false
    }
}

fun freshData(kind: ActivityKind): ActivityData = when (kind) {
    ActivityKind.MUSIC -> ActivityData(trackIndex = 0, pos = 48f, playing = true, outputIdx = 0)
    ActivityKind.NOTIF -> ActivityData(appId = "mail", noteIdx = 0, count = 1)
    ActivityKind.MISSED -> ActivityData()
    ActivityKind.SOUND -> ActivityData(soundMode = SoundMode.SILENT)
    ActivityKind.FACEID -> ActivityData()
    ActivityKind.LOCK -> ActivityData()
    ActivityKind.INCOMING -> ActivityData()
    ActivityKind.ONGOING -> ActivityData(elapsed = 0f, muted = false, speaker = false, hold = false)
    ActivityKind.VIDEOCALL -> ActivityData(elapsed = 3f, muted = false, camOn = true, speaker = true, swapVideo = false)
    ActivityKind.NAV -> ActivityData(
        navStep = 0,
        navDist = 250f,
        navVoice = true,
        realNavArrival = "Arriving at 2:07 pm"
    )
    ActivityKind.RIDE -> ActivityData(
        realRideDriver = "Aarav",
        realRideCar = "White Swift Dzire",
        realRideMinutes = 4,
        realRideArrived = false,
        realRideProgress = 0.58f,
        realRideDestination = "Central Station"
    )
    ActivityKind.FLIGHT -> ActivityData(
        realFlightNumber = "6E 204",
        realFlightGate = "A12",
        realFlightBoarding = "Boarding now",
        realFlightDeparture = "14:45",
        realFlightArrival = "17:20"
    )
    ActivityKind.TRANSIT -> ActivityData(
        realTransitName = "12951 Rajdhani Exp",
        realTransitPlatform = "4",
        realTransitDeparture = "08:15",
        realTransitStatus = "On time",
        realTransitLate = false,
        realTransitProgress = 0.42f
    )
    ActivityKind.DELIVERY -> buildDemoDeliveryData(step = 2, progress = 0.25f)
    ActivityKind.CHARGING -> ActivityData(batteryLevel = 64, elapsed = 0f)
    ActivityKind.LOWBAT -> ActivityData(batteryLevel = 15, batterySaver = false)
    ActivityKind.TIMER -> ActivityData(timerLen = 300f, timerLeft = 272f, running = true)
    ActivityKind.TIMERDONE -> ActivityData(timerLen = 60f)
    ActivityKind.STOPWATCH -> ActivityData(elapsed = 0f, running = true, laps = emptyList())
    ActivityKind.BLUETOOTH -> ActivityData(btConnected = true, btName = "Halo Buds 2", btLevel = 82)
    ActivityKind.EARBUDS -> ActivityData(
        earbudConnected = true,
        earbudName = "Halo Buds 2",
        earbudBattery = 84,
        earbudLeftBattery = 85,
        earbudRightBattery = 82,
        earbudCaseBattery = 70
    )
    ActivityKind.TRANSFER -> ActivityData(
        transferFileName = "Trip_Video.mp4",
        transferPeer = "Maya",
        transferDirection = "Sending",
        transferPercent = 62,
        transferCancelLabel = "Cancel"
    )
    ActivityKind.CASTING -> ActivityData(
        castDeviceName = "Living Room TV",
        castSubtitle = "Screen casting",
        castCanStop = true
    )
    ActivityKind.CAR -> ActivityData(
        carConnected = true,
        carName = "Android Auto",
        carSubtitle = "Connected"
    )
    ActivityKind.WATCH -> ActivityData(
        watchConnected = true,
        watchName = "Pixel Watch",
        watchBattery = 78
    )
    ActivityKind.HEADPHONES -> ActivityData()
    ActivityKind.NETWORK -> ActivityData(netTitle = "Internet back", netSub = "Back online", netIcon = "wifi", netTone = "live")
    ActivityKind.CAMERA -> ActivityData()
    ActivityKind.MIC -> ActivityData()
    ActivityKind.TORCH -> ActivityData(torchCanTurnOff = true)
    ActivityKind.AIRPLANE -> ActivityData(sysOn = true)
    ActivityKind.WIFI -> ActivityData(sysOn = true, wifiTitle = "Wi-Fi on", wifiSub = "Connected", wifiIcon = "wifi")
    ActivityKind.NFC -> ActivityData(sysOn = true)
    ActivityKind.FOCUS -> ActivityData(sysOn = true)
    ActivityKind.SCREENREC -> ActivityData(elapsed = 0f)
    ActivityKind.VOICEREC -> ActivityData(elapsed = 0f, running = true)
    ActivityKind.ALARM -> ActivityData(alarmTime = "07:00", alarmLabel = "Wake up", alarmState = "ringing", alarmLeft = 540f)
    ActivityKind.DOWNLOAD -> ActivityData(dlName = "Delhi map", dlMb = 240, dlProgress = 0.18f, paused = false)
    ActivityKind.HOTSPOT -> ActivityData(hsDevices = 1, hsMb = 48f)
    ActivityKind.WORKOUT -> ActivityData(wkName = "Dumbbell row", wkNext = "Close-grip push-up", wkSet = 1, wkSets = 3, wkLen = 45f, wkLeft = 27f, wkRest = false)
    ActivityKind.RAIN -> ActivityData(rainMins = 15)
    ActivityKind.SCORE -> ActivityData(scoreA = 1, scoreB = 2, matchMin = 63)
}

fun buildDemoDeliveryData(
    svcKey: String = "food",
    step: Int = 2,
    progress: Float = 0.25f,
    delivered: Boolean = false
): ActivityData {
    val svc = NovaData.serviceByKey(svcKey)
    val clampedStep = step.coerceIn(0, 3)
    val clampedProg = progress.coerceIn(0f, 1f)
    val etaMin = NovaData.deliveryEtaMin(svcKey, clampedStep, clampedProg)
    val etaStr = if (etaMin >= 60) "${(etaMin / 60f).toInt()} hr" else "$etaMin mins"
    return ActivityData(
        deliverySvc = svcKey,
        deliveryStep = clampedStep,
        deliveryProgress = clampedProg,
        realAppName = svc.name,
        realDeliveryTitle = if (delivered) "Delivered" else svc.steps[clampedStep],
        realDeliveryText = svc.kind,
        realDeliveryStep = clampedStep + 1,
        realDeliveryDelivered = delivered,
        realDeliveryEta = if (delivered) null else etaStr,
        realDeliveryProgress = if (delivered) 1f else ((clampedStep + 1) / 4f),
        realDeliveryHasRealProgress = false,
        realDeliveryActions = emptyList(),
        hasContentIntent = false
    )
}

class NovaViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = NovaSettingsRepository(application.novaDataStore)

    private val _ui = MutableStateFlow(NovaUiState())
    val ui: StateFlow<NovaUiState> = _ui.asStateFlow()

    private val history = ArrayDeque<Screen>()
    private var lastTouchedSec = nowSec()
    private var soundCycleIdx = 0
    private var netDemoCycleIdx = 0
    private var airplaneDemoOn = false
    private var wifiDemoCycleIdx = 0
    private var nfcDemoOn = false
    private var focusDemoOn = false

    private var toastJob: Job? = null
    private var splashJob: Job? = null
    private var obCycleJob: Job? = null
    private var seqJob: Job? = null
    private var tourJob: Job? = null
    private var highlightJob: Job? = null
    private var pendingActivityAfterPerm: String? = null
    // Single conflated writer so rapid switch taps never write out of order to DataStore
    private val settingsSaveChannel = kotlinx.coroutines.channels.Channel<NovaSettings>(
        kotlinx.coroutines.channels.Channel.CONFLATED
    )

    init {
        refreshPermissionStatuses()
        refreshInstalledApps()
        viewModelScope.launch {
            for (toSave in settingsSaveChannel) {
                try {
                    repo.save(toSave)
                } catch (_: Throwable) {
                }
            }
        }
        viewModelScope.launch {
            val initial = repo.settingsFlow.first()
            _ui.update { it.copy(settings = initial, settingsLoaded = true) }
            OverlayCoordinator.pushSettings(getApplication(), initial)
            scheduleSplashAutoAdvance()
        }
        startClockLoop()
    }

    private fun nowSec(): Double = SystemClock.elapsedRealtime() / 1000.0

    fun refreshInstalledApps() {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val list = withContext(Dispatchers.IO) {
                InstalledAppsLoader.loadInstalledApps(ctx)
            }
            _ui.update { it.copy(installedApps = list) }
        }
    }

    fun refreshPermissionStatuses() {
        val ctx = getApplication<Application>()
        val realStatuses = NovaPermissions.readAllStatuses(ctx)
        _ui.update { st -> st.copy(permStatus = realStatuses) }

        val pending = pendingActivityAfterPerm
        if (pending != null && NOTIF_PERMISSION_ACTIVITIES.contains(pending)) {
            if (realStatuses["notif"] == true) {
                pendingActivityAfterPerm = null
                updateSettings { it.copy(act = it.act + (pending to true)) }
            }
        }
        if (_ui.value.settingsLoaded) {
            OverlayCoordinator.sync(ctx, settingsOverride = _ui.value.settings)
        } else {
            OverlayCoordinator.sync(ctx)
        }
    }

    fun syncRealOverlayInAppState(isAppForeground: Boolean) {
        if (!isAppForeground) {
            LiveIslandEngine.setInAppState(
                suppressForDemo = false,
                forceIdleForPositioning = false
            )
            return
        }
        val st = _ui.value
        val isRealActive = OverlayCoordinator.isRealOverlayActive.value
        val isPositionAlign = isRealActive &&
            st.screen == Screen.POSITION &&
            !st.inVideoCall &&
            st.backdrop == BackdropKind.NOVA
        // Demo buttons play on the in-app mockup only and never touch or suppress the real overlay.
        // Only full-screen takeovers (Splash, Onboarding, Sample Backdrop, Sample Video Call) hide it.
        val hasFullscreenDemoOverlay = st.screen == Screen.SPLASH ||
            st.screen == Screen.STORY ||
            st.screen == Screen.ONBOARDING ||
            st.inVideoCall ||
            st.backdrop != BackdropKind.NOVA
        LiveIslandEngine.setInAppState(
            suppressForDemo = hasFullscreenDemoOverlay,
            forceIdleForPositioning = isPositionAlign
        )
    }

    fun setDemoOrientation(orientation: DemoOrientation) {
        val landscape = orientation != DemoOrientation.PORTRAIT
        if (_ui.value.demoOrientation == orientation && _ui.value.isLandscape == landscape) return
        _ui.update { st ->
            st.copy(
                demoOrientation = orientation,
                isLandscape = landscape,
                openKind = if (landscape) null else st.openKind,
                navRoutePinned = if (landscape) false else st.navRoutePinned,
                peek = if (landscape) null else st.peek,
                activities = if (landscape) {
                    st.activities - setOf(ActivityKind.SOUND, ActivityKind.FACEID, ActivityKind.LOCK)
                } else {
                    st.activities
                }
            )
        }
    }

    fun rotateDemo90() {
        val next = when (_ui.value.demoOrientation) {
            DemoOrientation.PORTRAIT -> DemoOrientation.LAND_L
            DemoOrientation.LAND_L -> DemoOrientation.LAND_R
            DemoOrientation.LAND_R -> DemoOrientation.PORTRAIT
        }
        setDemoOrientation(next)
    }

    fun setLandscape(landscape: Boolean) {
        val target = if (!landscape) {
            DemoOrientation.PORTRAIT
        } else if (_ui.value.demoOrientation != DemoOrientation.PORTRAIT) {
            _ui.value.demoOrientation
        } else {
            DemoOrientation.LAND_L
        }
        setDemoOrientation(target)
    }

    private fun scheduleSplashAutoAdvance() {
        splashJob?.cancel()
        splashJob = viewModelScope.launch {
            delay(2600L)
            if (_ui.value.screen == Screen.SPLASH) {
                finishSplash()
            }
        }
    }

    fun finishSplash() {
        splashJob?.cancel()
        val s = _ui.value.settings
        when {
            !s.storySeen -> {
                _ui.update { it.copy(storyFirstRun = true) }
                go(Screen.STORY)
            }
            !s.onboarded -> go(Screen.ONBOARDING)
            else -> go(Screen.HOME)
        }
    }

    fun completeStory() {
        val st = _ui.value
        if (st.storyFirstRun) {
            updateSettings { it.copy(storySeen = true) }
            _ui.update { it.copy(storyFirstRun = false) }
            val dest = if (st.settings.onboarded) Screen.HOME else Screen.ONBOARDING
            go(dest)
        } else {
            goBack()
        }
    }

    fun openStoryFromAbout() {
        _ui.update { it.copy(storyFirstRun = false) }
        go(Screen.STORY)
    }

    fun maybeTriggerWhatsNewOnHome() {
        val st = _ui.value
        if (!st.settingsLoaded) return
        if (st.screen != Screen.HOME) return
        if (!st.settings.storySeen || !st.settings.onboarded) return
        if (st.activeSheet != null || st.whatsNewPopup != null) return

        val curCode = BuildConfig.VERSION_CODE
        val seen = st.settings.lastSeenVersionCode
        if (seen < 0) {
            // Fresh install: quietly record current version so the update pop-up never appears on first install
            updateSettings { it.copy(lastSeenVersionCode = curCode) }
        } else if (seen in 1 until curCode) {
            val entry = ReleaseNotes.entryForVersionCode(curCode) ?: ReleaseNotes.LATEST
            _ui.update { it.copy(whatsNewPopup = entry) }
        }
    }

    fun dismissWhatsNewPopup() {
        val entry = _ui.value.whatsNewPopup
        _ui.update { it.copy(whatsNewPopup = null) }
        if (entry != null && !entry.isSamplePreview) {
            updateSettings { it.copy(lastSeenVersionCode = BuildConfig.VERSION_CODE) }
        }
    }

    fun previewWhatsNewPopupDebug() {
        if (!BuildConfig.DEBUG) return
        _ui.update { it.copy(whatsNewPopup = ReleaseNotes.DEBUG_SAMPLE) }
    }

    fun openReleaseNoteItem(item: ReleaseItem) {
        val entry = _ui.value.whatsNewPopup
        if (entry != null) {
            _ui.update { it.copy(whatsNewPopup = null) }
            if (!entry.isSamplePreview) {
                updateSettings { it.copy(lastSeenVersionCode = BuildConfig.VERSION_CODE) }
            }
        }
        val dest = item.destination ?: return
        go(dest)
        val anchor = item.anchorKey
        if (!anchor.isNullOrBlank()) {
            triggerHighlightAnchor(anchor)
        }
    }

    fun triggerHighlightAnchor(anchorKey: String) {
        highlightJob?.cancel()
        _ui.update { it.copy(highlightAnchor = anchorKey) }
        highlightJob = viewModelScope.launch {
            delay(2200L)
            _ui.update { cur ->
                if (cur.highlightAnchor == anchorKey) cur.copy(highlightAnchor = null) else cur
            }
        }
    }

    fun go(target: Screen, isBack: Boolean = false) {
        val cur = _ui.value.screen
        if (target == cur) return
        stopSequence()
        obCycleJob?.cancel()
        val from = cur
        val leavingFirstRunStory = from == Screen.STORY && _ui.value.storyFirstRun
        if (!isBack && from != Screen.SPLASH && from != Screen.ONBOARDING && !leavingFirstRunStory) {
            history.addLast(from)
        }
        if (target.isMainTab()) history.clear()

        val trans = when {
            isBack -> NavTransition.POP
            target.isMainTab() || target == Screen.SPLASH || target == Screen.ONBOARDING ||
                (target == Screen.STORY && _ui.value.storyFirstRun) -> NavTransition.TAB
            else -> NavTransition.PUSH
        }

        val nextPreview: PreviewSpec? = when (target) {
            Screen.SPLASH, Screen.STORY -> PreviewSpec("hidden")
            Screen.APPEARANCE -> PreviewSpec("compact", ActivityKind.MUSIC)
            Screen.CUSTOMIZE -> PreviewSpec("expanded", ActivityKind.MUSIC)
            Screen.POSITION -> PreviewSpec("idle", ActivityKind.MUSIC)
            Screen.MOTION -> PreviewSpec("compact", ActivityKind.MUSIC)
            Screen.ONBOARDING -> obPreviewFor(_ui.value.obStep)
            else -> null
        }

        _ui.update { st ->
            st.copy(
                screen = target,
                transition = trans,
                preview = nextPreview,
                openKind = null,
                navRoutePinned = false,
                inVideoCall = false,
                backdrop = BackdropKind.NOVA,
                activeSheet = null
            )
        }

        if (target == Screen.ONBOARDING) {
            startOnboardingCycle(_ui.value.obStep)
        } else if (target == Screen.SPLASH) {
            scheduleSplashAutoAdvance()
        } else if (target == Screen.APPS || target == Screen.DELIVERY_APPS) {
            refreshInstalledApps()
        } else if (target == Screen.HOME) {
            maybeTriggerWhatsNewOnHome()
        }
    }

    fun goBack(): Boolean {
        val st = _ui.value
        if (st.whatsNewPopup != null) {
            dismissWhatsNewPopup()
            return true
        }
        if (st.activeSheet != null) {
            closeSheet()
            return true
        }
        if (st.inVideoCall) {
            leaveVideoCall(ended = false)
            return true
        }
        if (st.backdrop != BackdropKind.NOVA) {
            setBackdrop(BackdropKind.NOVA)
            return true
        }
        if (st.openKind != null) {
            collapseIsland()
            return true
        }
        if (st.screen == Screen.STORY && st.storyFirstRun) {
            return false
        }
        if (st.screen == Screen.ONBOARDING && st.obStep > 0) {
            obBack()
            return true
        }
        if (st.screen.isMainTab() || st.screen == Screen.SPLASH || st.screen == Screen.ONBOARDING) {
            return false
        }
        val prev = if (history.isNotEmpty()) history.removeLast() else st.screen.parentTab() ?: Screen.HOME
        go(prev, isBack = true)
        return true
    }

    fun updateSettings(transform: (NovaSettings) -> NovaSettings) {
        val prev = _ui.value.settings
        val updated = transform(prev)
        if (updated == prev) return
        _ui.update { st ->
            var acts = st.activities
            // Remove disabled activities
            acts = acts.filterKeys { updated.isActivityEnabled(it.actKey) }
            if (updated.dnd) acts = acts - ActivityKind.NOTIF
            st.copy(settings = updated, activities = acts)
        }
        OverlayCoordinator.pushSettings(getApplication(), updated)
        settingsSaveChannel.trySend(updated)
    }

    fun onToggleActivity(actKey: String, enabled: Boolean) {
        if (enabled) {
            if (actKey == "bluetooth" && !_ui.value.isPermGranted("nearby")) {
                pendingActivityAfterPerm = "bluetooth"
                openSheet(ActiveSheet.Permission("nearby"))
                return
            }
            if (NOTIF_PERMISSION_ACTIVITIES.contains(actKey) && !_ui.value.isPermGranted("notif")) {
                pendingActivityAfterPerm = actKey
                openSheet(ActiveSheet.Permission("notif"))
                return
            }
        }
        updateSettings { it.copy(act = it.act + (actKey to enabled)) }
    }

    fun onNearbyPermissionResult(granted: Boolean) {
        refreshPermissionStatuses()
        val pending = pendingActivityAfterPerm
        pendingActivityAfterPerm = null
        if (granted) {
            if (pending == "bluetooth") {
                updateSettings { it.copy(act = it.act + ("bluetooth" to true)) }
            }
        } else if (pending == "bluetooth") {
            updateSettings { it.copy(act = it.act + ("bluetooth" to false)) }
            showToast("Bluetooth stays off without Nearby devices permission")
        }
    }

    fun onPhonePermissionResult(granted: Boolean) {
        refreshPermissionStatuses()
        if (!granted) {
            showToast("Phone call state stays optional")
        }
    }

    fun onAnswerPermissionResult(granted: Boolean) {
        refreshPermissionStatuses()
        if (!granted) {
            showToast("Answer and end calls stays optional")
        }
    }

    fun onApproxLocationPermissionResult(granted: Boolean) {
        closeSheet()
        if (granted) {
            val started = RealMapLocationTracker.startMine(getApplication())
            if (started) {
                _ui.update { it.copy(realMapState = "mine") }
                showToast("Using approximate location while the app is in use")
                if (_ui.value.activities.containsKey(ActivityKind.NAV) || startActivity(ActivityKind.NAV, quiet = true)) {
                    openIsland(ActivityKind.NAV)
                }
            } else {
                _ui.update { it.copy(realMapState = "off") }
                showToast("Location is unavailable on this device")
            }
        } else {
            RealMapLocationTracker.stop()
            _ui.update { it.copy(realMapState = "off") }
            showToast("Location was not granted · map stays off")
        }
    }

    fun clearPendingActivityPerm() {
        pendingActivityAfterPerm = null
    }

    companion object {
        val NOTIF_PERMISSION_ACTIVITIES = setOf(
            "notifications",
            "music",
            "incoming",
            "ongoing",
            "missed",
            "timer",
            "stopwatch",
            "alarm",
            "download",
            "delivery",
            "ride",
            "flight",
            "transit",
            "transfer",
            "navigation",
            "sports"
        )
    }

    fun updateSliderWithAutoPreview(key: String, transform: (NovaSettings) -> NovaSettings) {
        updateSettings(transform)
        val screen = _ui.value.screen
        if (screen == Screen.APPEARANCE || screen == Screen.POSITION) {
            val autoMode = when (key) {
                "idleW" -> "idle"
                "compactW" -> "compact"
                "popupW", "expandedPad", "textK" -> "expanded"
                else -> null
            }
            if (autoMode != null && _ui.value.preview?.mode != autoMode) {
                setPreviewMode(autoMode)
            }
        }
    }

    fun setPreviewMode(mode: String) {
        _ui.update { st ->
            if (mode == "live") {
                st.copy(preview = null)
            } else {
                val curKind = st.preview?.kind?.takeIf { mode in listOf("expanded", "medium", "compact") }
                    ?: ActivityKind.MUSIC
                st.copy(preview = PreviewSpec(mode, curKind))
            }
        }
    }

    fun setPreviewActivity(kind: ActivityKind) {
        _ui.update { st ->
            val mode = st.preview?.mode?.takeIf { it in listOf("compact", "medium", "expanded") } ?: "expanded"
            st.copy(preview = PreviewSpec(mode, kind))
        }
    }

    fun moveActivityOrder(actKey: String, delta: Int) {
        val allKeys = NovaData.ACTIVITY_ITEMS.map { it.actKey }
        val current = _ui.value.settings.activityOrder
            .filter { it in allKeys }
            .let { existing -> existing + allKeys.filter { it !in existing } }
            .toMutableList()
        val idx = current.indexOf(actKey)
        if (idx < 0) return
        val target = (idx + delta).coerceIn(0, current.lastIndex)
        if (target == idx) return
        val item = current.removeAt(idx)
        current.add(target, item)
        updateSettings { it.copy(activityOrder = current) }
    }

    fun togglePreviewMusicLyrics() {
        setPreviewActivity(ActivityKind.MUSIC)
        setPreviewMode("expanded")
        updateActivityData(ActivityKind.MUSIC) { it.copy(musicShowLyrics = !it.musicShowLyrics, rev = it.rev + 1) }
    }

    fun resetActivityCustomization(actKey: String) {
        val d = NovaSettings()
        updateSettings { s ->
            var next = s.copy(act = s.act + (actKey to (d.act[actKey] ?: true)))
            if (actKey == "music") {
                next = next.copy(
                    musicWaveStyle = d.musicWaveStyle,
                    musicWaveMotion = d.musicWaveMotion,
                    musicCdSize = d.musicCdSize,
                    musicCdHolePct = d.musicCdHolePct,
                    musicCdOffX = d.musicCdOffX,
                    musicCdOffY = d.musicCdOffY,
                    musicCdSpin = d.musicCdSpin,
                    musicCdSpinSec = d.musicCdSpinSec,
                    musicBgTint = d.musicBgTint,
                    musicBarColor = d.musicBarColor,
                    musicPlayBtnStyle = d.musicPlayBtnStyle,
                    musicShowFavorite = d.musicShowFavorite,
                    musicShowVolume = d.musicShowVolume,
                    compactShowEq = d.compactShowEq,
                    compactShowCdSpin = d.compactShowCdSpin,
                    lyricsEnabled = d.lyricsEnabled,
                    lyricsMotionBlur = d.lyricsMotionBlur,
                    lyricsBlurStrength = d.lyricsBlurStrength,
                    lyricsTransition = d.lyricsTransition,
                    lyricsAlignCenter = d.lyricsAlignCenter,
                    lyricsHaptic = d.lyricsHaptic,
                    musicDoubleTapLyrics = d.musicDoubleTapLyrics,
                    pullDownOpenMusic = d.pullDownOpenMusic
                )
            }
            next
        }
        showToast("Activity reset to defaults")
    }

    fun resetAllCustomization() {
        val d = NovaSettings()
        updateSettings { s ->
            s.copy(
                compactW = d.compactW,
                popupW = d.popupW,
                expandedPad = d.expandedPad,
                expandedInset = d.expandedInset,
                radius = d.radius,
                bg = d.bg,
                opacity = d.opacity,
                border = d.border,
                islandGlow = d.islandGlow,
                iconK = d.iconK,
                textK = d.textK,
                musicWaveStyle = d.musicWaveStyle,
                musicWaveMotion = d.musicWaveMotion,
                musicCdSize = d.musicCdSize,
                musicCdHolePct = d.musicCdHolePct,
                musicCdOffX = d.musicCdOffX,
                musicCdOffY = d.musicCdOffY,
                musicCdSpin = d.musicCdSpin,
                musicCdSpinSec = d.musicCdSpinSec,
                musicBgTint = d.musicBgTint,
                musicBarColor = d.musicBarColor,
                musicPlayBtnStyle = d.musicPlayBtnStyle,
                musicShowFavorite = d.musicShowFavorite,
                musicShowVolume = d.musicShowVolume,
                compactShowEq = d.compactShowEq,
                compactShowCdSpin = d.compactShowCdSpin,
                lyricsEnabled = d.lyricsEnabled,
                lyricsMotionBlur = d.lyricsMotionBlur,
                lyricsBlurStrength = d.lyricsBlurStrength,
                lyricsTransition = d.lyricsTransition,
                lyricsAlignCenter = d.lyricsAlignCenter,
                lyricsHaptic = d.lyricsHaptic,
                musicDoubleTapLyrics = d.musicDoubleTapLyrics,
                pullDownOpenMusic = d.pullDownOpenMusic,
                tapOpensApp = d.tapOpensApp,
                accentArgb = d.accentArgb,
                accentOverrideAll = d.accentOverrideAll,
                behaviour = d.behaviour,
                preview = d.preview,
                duration = d.duration,
                hideCodes = d.hideCodes,
                lockHide = d.lockHide,
                land = d.land,
                landAlerts = d.landAlerts,
                landAlong = d.landAlong,
                landInset = d.landInset,
                landLength = d.landLength,
                activityOrder = emptyList()
            )
        }
        LyricsRepository.clearIfDisabled(false)
        AudioWaveEngine.stop()
        showToast("Customizations reset")
    }

    fun onRecordAudioPermissionResult(granted: Boolean) {
        if (granted) {
            updateSettings { it.copy(musicWaveMotion = MusicWaveMotion.AUDIO_REACTIVE) }
            showToast("Audio-reactive wave enabled")
        } else {
            updateSettings {
                if (it.musicWaveMotion == MusicWaveMotion.AUDIO_REACTIVE) {
                    it.copy(musicWaveMotion = MusicWaveMotion.SIMPLE)
                } else it
            }
            showToast("Microphone permission not granted · using simple wave")
        }
    }

    fun selectMotionPreset(preset: MotionPreset) {
        updateSettings { it.copy(style = preset) }
        playMorphSequence()
    }

    fun playMorphSequence() {
        stopSequence()
        val speedFactor = (_ui.value.settings.speed / 100f).coerceAtLeast(0.7f)
        val stepMs = (1150f / speedFactor).toLong()
        val steps = listOf(
            PreviewSpec("idle"),
            PreviewSpec("compact", ActivityKind.MUSIC),
            PreviewSpec("medium", ActivityKind.MUSIC),
            PreviewSpec("expanded", ActivityKind.MUSIC),
            PreviewSpec("compact", ActivityKind.MUSIC),
            PreviewSpec("split", ActivityKind.MUSIC, ActivityKind.TIMER),
            PreviewSpec("three"),
            PreviewSpec("medium", ActivityKind.INCOMING),
            PreviewSpec("expanded", ActivityKind.CHARGING),
            PreviewSpec("compact", ActivityKind.MUSIC)
        )
        seqJob = viewModelScope.launch {
            for (spec in steps) {
                _ui.update { it.copy(preview = spec) }
                delay(stepMs)
            }
        }
    }

    fun stopSequence() {
        seqJob?.cancel()
        seqJob = null
    }

    // ---- Onboarding ----
    private fun obPreviewFor(step: Int): PreviewSpec = when {
        step == 1 -> PreviewSpec("compact", ActivityKind.MUSIC)
        step == 3 -> PreviewSpec("compact", ActivityKind.NOTIF)
        step >= 4 -> PreviewSpec("hidden")
        else -> PreviewSpec("idle")
    }

    private fun startOnboardingCycle(step: Int) {
        obCycleJob?.cancel()
        if (step != 1) return
        val cycle = listOf(ActivityKind.MUSIC, ActivityKind.NOTIF, ActivityKind.INCOMING, ActivityKind.CHARGING, ActivityKind.TIMER)
        obCycleJob = viewModelScope.launch {
            var i = 0
            while (true) {
                delay(1800L)
                if (_ui.value.obPicked || _ui.value.screen != Screen.ONBOARDING || _ui.value.obStep != 1) break
                i++
                val kind = cycle[(i / 2) % cycle.size]
                val mode = if (i % 2 == 1) "expanded" else "compact"
                _ui.update { it.copy(preview = PreviewSpec(mode, kind)) }
            }
        }
    }

    fun obNext() {
        val next = (_ui.value.obStep + 1).coerceAtMost(6)
        _ui.update { it.copy(obStep = next, obPicked = false, activeSheet = null, preview = obPreviewFor(next)) }
        startOnboardingCycle(next)
    }

    fun obBack() {
        val prev = (_ui.value.obStep - 1).coerceAtLeast(0)
        _ui.update { it.copy(obStep = prev, obPicked = false, activeSheet = null, preview = obPreviewFor(prev)) }
        startOnboardingCycle(prev)
    }

    fun obSkip() {
        updateSettings { it.copy(onboarded = true) }
        go(Screen.HOME)
    }

    fun obPick(kind: ActivityKind) {
        obCycleJob?.cancel()
        _ui.update { st ->
            val mode = if (st.preview?.kind == kind && st.preview.mode == "compact") "expanded" else "compact"
            st.copy(obPicked = true, preview = PreviewSpec(mode, kind))
        }
    }

    fun obDone() {
        updateSettings { it.copy(onboarded = true, enabled = true) }
        _ui.update { it.copy(obStep = 0) }
        go(Screen.HOME)
        viewModelScope.launch {
            delay(650L)
            if (_ui.value.screen == Screen.HOME) startActivity(ActivityKind.MUSIC)
        }
    }

    fun replayIntro() {
        _ui.update { it.copy(obStep = 0, obPicked = false) }
        go(Screen.ONBOARDING)
    }

    // ---- Activity lifecycle ----
    fun runDemo(demoId: String) {
        stopTour(clear = false)
        runDemoInternal(demoId)
    }

    private fun runDemoInternal(demoId: String) {
        when (demoId) {
            "sound" -> {
                val modes = listOf(SoundMode.SILENT, SoundMode.RING, SoundMode.VIBRATE, SoundMode.DND)
                val ok = startActivity(ActivityKind.SOUND) { it.copy(soundMode = modes[soundCycleIdx % modes.size]) }
                if (ok) soundCycleIdx++
            }
            "mail" -> startActivity(ActivityKind.NOTIF) { it.copy(appId = "mail") }
            "chat" -> startActivity(ActivityKind.NOTIF) { it.copy(appId = "pigeon") }
            "btoff" -> startActivity(ActivityKind.BLUETOOTH) { it.copy(btConnected = false) }
            "timershort" -> startActivity(ActivityKind.TIMER, quiet = true) { it.copy(timerLen = 60f, timerLeft = 5f) }
            "dlshort" -> startActivity(ActivityKind.DOWNLOAD) { it.copy(dlProgress = 0.86f) }
            "timer" -> startActivity(ActivityKind.TIMER) { it.copy(timerLen = 300f, timerLeft = 300f) }
            "stopwatch" -> startActivity(ActivityKind.STOPWATCH) { it.copy(elapsed = 0f, laps = emptyList()) }
            "delivery", "food", "grocery", "parcel" -> startActivity(ActivityKind.DELIVERY) {
                buildDemoDeliveryData(svcKey = "food", step = 2, progress = 0.25f)
            }
            "ongoing" -> startActivity(ActivityKind.ONGOING, quiet = true)
            "videocall" -> {
                val ok = startActivity(ActivityKind.VIDEOCALL, quiet = true)
                if (ok && _ui.value.tour == null) openIsland(ActivityKind.VIDEOCALL)
            }
            "nav" -> {
                val ok = startActivity(ActivityKind.NAV, quiet = true) {
                    it.copy(
                        navStep = 0,
                        navDist = 250f,
                        realNavManeuver = null,
                        realNavRoad = null,
                        realNavInstruction = null,
                        realNavArrival = "Arriving at 2:07 pm"
                    )
                }
                if (ok && _ui.value.tour == null) openIsland(ActivityKind.NAV)
            }
            "nav_uturn" -> {
                val ok = startActivity(ActivityKind.NAV, quiet = true) {
                    it.copy(
                        navStep = 2,
                        navDist = 180f,
                        realNavManeuver = NavManeuver.U_TURN,
                        realNavRoad = "Harbour View Rd",
                        realNavInstruction = "Make a U-turn",
                        realNavArrival = "Arriving at 2:12 pm"
                    )
                }
                if (ok && _ui.value.tour == null) openIsland(ActivityKind.NAV)
            }
            "network" -> {
                val samples = listOf(
                    Triple("Internet lost", "No internet connection", "nointernet" to "crit"),
                    Triple("Internet back", "Back online via Wi-Fi", "wifi" to "live")
                )
                val pick = samples[netDemoCycleIdx % samples.size]
                val ok = startActivity(ActivityKind.NETWORK) {
                    it.copy(
                        netTitle = pick.first,
                        netSub = pick.second,
                        netIcon = pick.third.first,
                        netTone = pick.third.second
                    )
                }
                if (ok) netDemoCycleIdx++
            }
            "airplane" -> {
                val nextOn = !airplaneDemoOn
                val ok = startActivity(ActivityKind.AIRPLANE) { it.copy(sysOn = nextOn) }
                if (ok) airplaneDemoOn = nextOn
            }
            "wifi" -> {
                val samples = listOf(
                    Triple("Wi-Fi connected", "Connected", "wifi" to true),
                    Triple("Wi-Fi disconnected", "Not connected", "wifioff" to false),
                    Triple("Wi-Fi on", "Looking for networks", "wifi" to true),
                    Triple("Wi-Fi off", "Turned off", "wifioff" to false)
                )
                val pick = samples[wifiDemoCycleIdx % samples.size]
                val ok = startActivity(ActivityKind.WIFI) {
                    it.copy(
                        sysOn = pick.third.second,
                        wifiTitle = pick.first,
                        wifiSub = pick.second,
                        wifiIcon = pick.third.first
                    )
                }
                if (ok) wifiDemoCycleIdx++
            }
            "nfc" -> {
                val nextOn = !nfcDemoOn
                val ok = startActivity(ActivityKind.NFC) { it.copy(sysOn = nextOn) }
                if (ok) nfcDemoOn = nextOn
            }
            "focus" -> {
                val nextOn = !focusDemoOn
                val ok = startActivity(ActivityKind.FOCUS) { it.copy(sysOn = nextOn) }
                if (ok) focusDemoOn = nextOn
            }
            else -> startActivity(NovaData.demoKind(demoId))
        }
    }

    fun runStack(stackKey: String) {
        stopTour(clear = false)
        val preset = NovaData.STACKS.find { it.key == stackKey } ?: return
        clearAll(silent = true)
        viewModelScope.launch {
            preset.items.forEachIndexed { idx, (kind, opts) ->
                if (idx > 0) delay(if (stackKey == "musicmsg") 1300L else 520L)
                val quiet = opts["quiet"] == true
                startActivity(kind, quiet = quiet) { d ->
                    var next = d
                    (opts["t"] as? Float)?.let { next = next.copy(elapsed = it) }
                    (opts["app"] as? String)?.let { next = next.copy(appId = it) }
                    next
                }
            }
        }
    }

    fun startActivity(
        kind: ActivityKind,
        quiet: Boolean = false,
        customize: (ActivityData) -> ActivityData = { it }
    ): Boolean {
        val st = _ui.value
        val s = st.settings
        if (!s.enabled) {
            showToast("LUMA is turned off", "Turn on") {
                updateSettings { it.copy(enabled = true) }
                startActivity(kind, quiet, customize)
            }
            return false
        }
        if (!s.isActivityEnabled(kind.actKey)) {
            showToast("${kind.label} is turned off in Activities", "Turn on") {
                updateSettings { it.copy(act = it.act + (kind.actKey to true)) }
                startActivity(kind, quiet, customize)
            }
            return false
        }
        val old = st.activities[kind]
        if (kind == ActivityKind.NOTIF && old?.replying == true) {
            showToast("Another message arrived. Send or cancel your reply first.")
            return false
        }
        var d = customize(freshData(kind)).copy(rev = (old?.rev ?: 0) + 1)
        if (kind == ActivityKind.NOTIF) {
            val app = NovaData.appById(d.appId)
            if (!s.isAppAllowed(d.appId)) {
                showToast("${app.name} is blocked in your app list", "Allow") {
                    updateSettings { it.copy(apps = it.apps + (d.appId to true)) }
                    startActivity(kind, quiet, customize)
                }
                return false
            }
            if (old != null && old.appId == d.appId) {
                d = d.copy(count = old.count + 1)
            }
        }

        val t = nowSec()
        val linger: (Double) -> Double = { sec -> if (st.isLandscape) maxOf(6.0, sec) else sec }
        val flashFor = when (kind) {
            ActivityKind.TIMERDONE -> 9.0
            ActivityKind.LOWBAT -> 6.0
            ActivityKind.MISSED -> 7.0
            ActivityKind.SOUND -> 2.4
            ActivityKind.NETWORK,
            ActivityKind.AIRPLANE,
            ActivityKind.WIFI,
            ActivityKind.NFC,
            ActivityKind.FOCUS -> 3.0
            ActivityKind.FACEID -> 2.1
            ActivityKind.LOCK -> 1.8
            ActivityKind.BLUETOOTH -> 2.4
            else -> 4.0
        }

        val acts = st.activities.toMutableMap()
        // Drop transients except keep
        listOf(ActivityKind.SOUND, ActivityKind.FACEID, ActivityKind.LOCK).forEach {
            if (it != kind) acts.remove(it)
        }
        var openK = st.openKind
        var pinnedNav = st.navRoutePinned
        var peekS = st.peek
        var focusK: ActivityKind? = null

        if (kind == ActivityKind.INCOMING) {
            openK = null; pinnedNav = false; peekS = null; acts.remove(ActivityKind.ONGOING)
        }
        if (kind == ActivityKind.ALARM && st.activities[openK]?.replying != true) {
            openK = null; pinnedNav = false; peekS = null
        }
        if (kind == ActivityKind.ONGOING) acts.remove(ActivityKind.INCOMING)
        if (kind == ActivityKind.TIMER) acts.remove(ActivityKind.TIMERDONE)

        val typing = openK != null && openK != kind && st.activities[openK]?.replying == true

        if (typing && kind != ActivityKind.INCOMING && kind != ActivityKind.ALARM) {
            if (!(kind == ActivityKind.SOUND || kind == ActivityKind.FACEID || kind == ActivityKind.LOCK)) {
                acts[kind] = d
            }
            showToast("${kind.label} arrived. Your reply stays open.")
        } else if (kind == ActivityKind.NOTIF) {
            if (s.dnd) {
                showToast("Do not disturb is on, so nothing was shown")
            } else if (s.behaviour == NotifBehaviour.SILENT) {
                showToast("Silent mode: logged in recent activity only")
            } else {
                if (openK != ActivityKind.INCOMING) {
                    openK = null
                    if (s.behaviour == NotifBehaviour.BANNER || st.isLandscape) {
                        peekS = PeekState(kind, t + linger(s.duration.toDouble()))
                    } else {
                        peekS = null
                        focusK = kind
                        d = d.copy(expiresAtSec = t + s.duration.toDouble())
                    }
                }
                acts[kind] = d
            }
        } else if (kind.peek) {
            openK = null
            peekS = PeekState(kind, t + linger(flashFor))
            acts[kind] = d
        } else if (kind != ActivityKind.INCOMING && kind != ActivityKind.ALARM) {
            acts[kind] = d
            if (st.isLandscape) {
                openK = null
                peekS = PeekState(kind, t + linger(if (quiet) 3.5 else 4.0))
                focusK = kind
            } else {
                openK = null
                peekS = if (s.autoExpand && !quiet) PeekState(kind, t + linger(3.0)) else null
                if (peekS == null) focusK = kind
            }
        } else {
            acts[kind] = d
        }

        val newLog = buildRecentLog(st.recentLog, kind, d)
        _ui.update {
            it.copy(
                preview = null,
                activities = acts,
                openKind = openK,
                navRoutePinned = pinnedNav && acts.containsKey(ActivityKind.NAV),
                peek = peekS,
                focus = focusK,
                recentLog = newLog,
                slideDir = 0
            )
        }
        return true
    }

    private fun buildRecentLog(current: List<RecentLogEntry>, kind: ActivityKind, d: ActivityData): List<RecentLogEntry> {
        if (kind == ActivityKind.LOCK) return current
        val title = when (kind) {
            ActivityKind.MUSIC -> "${NovaData.TRACKS[d.trackIndex].title} · ${NovaData.TRACKS[d.trackIndex].artist}"
            ActivityKind.NOTIF -> {
                val app = NovaData.appById(d.appId)
                val notes = NovaData.NOTES[d.appId].orEmpty()
                val note = notes.getOrNull(d.noteIdx % notes.size.coerceAtLeast(1))
                "${app.name} · ${note?.from ?: "Message"}"
            }
            ActivityKind.INCOMING, ActivityKind.ONGOING, ActivityKind.VIDEOCALL, ActivityKind.MISSED ->
                "${kind.label} · ${NovaData.CALLER_NAME}"
            ActivityKind.BLUETOOTH -> "${d.btName} ${if (d.btConnected) "connected" else "disconnected"}"
            ActivityKind.SOUND -> "${kind.label} · ${d.soundMode.label}"
            ActivityKind.NAV -> "Navigation · ${NovaData.DEST}"
            ActivityKind.RIDE -> if (d.realRideArrived) "Taxi and ride · Arrived" else "Taxi and ride · ${d.realRideMinutes ?: 4} min"
            ActivityKind.FLIGHT -> "Flight · ${d.realFlightNumber ?: "6E 204"}"
            ActivityKind.TRANSIT -> "Train and bus · ${d.realTransitName ?: "Express"}"
            ActivityKind.EARBUDS -> "${d.earbudName} · ${d.earbudBattery?.let { "$it%" } ?: if (d.earbudConnected) "Connected" else "Disconnected"}"
            ActivityKind.TRANSFER -> "File transfer · ${d.transferFileName ?: d.transferDirection ?: "Sharing"}"
            ActivityKind.CASTING -> "Casting · ${d.castDeviceName}"
            ActivityKind.CAR -> "Car · ${d.carName}"
            ActivityKind.WATCH -> "Smartwatch · ${d.watchName}"
            ActivityKind.DELIVERY -> {
                val app = d.realAppName ?: "Delivery"
                val status = if (d.realDeliveryDelivered) "Delivered" else (d.realDeliveryTitle ?: "")
                if (status.isNotBlank()) "$app · $status" else app
            }
            ActivityKind.ALARM -> "Alarm · ${d.alarmTime}"
            ActivityKind.DOWNLOAD -> "Download · ${d.dlName}"
            ActivityKind.HOTSPOT -> "Hotspot on"
            ActivityKind.NETWORK -> d.netTitle
            ActivityKind.CAMERA -> "Camera in use"
            ActivityKind.MIC -> "Microphone in use"
            ActivityKind.TORCH -> "Flashlight on"
            ActivityKind.AIRPLANE -> if (d.sysOn) "Airplane mode on" else "Airplane mode off"
            ActivityKind.WIFI -> d.wifiTitle
            ActivityKind.NFC -> if (d.sysOn) "NFC on" else "NFC off"
            ActivityKind.FOCUS -> if (d.sysOn) "Focus on" else "Focus off"
            ActivityKind.WORKOUT -> "Workout · ${d.wkName}"
            ActivityKind.RAIN -> "Rain in ${d.rainMins} min"
            ActivityKind.SCORE -> "${NovaData.TEAMS[0].name} ${d.scoreA}, ${NovaData.TEAMS[1].name} ${d.scoreB}"
            else -> kind.label
        }
        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
        val entry = RecentLogEntry(kind, title, "$timeFmt, sample", d)
        return (listOf(entry) + current.filter { it.title != title }).take(5)
    }

    fun replayLog(index: Int) {
        val entry = _ui.value.recentLog.getOrNull(index) ?: return
        val snap = entry.snapshot
        startActivity(entry.kind) { base ->
            if (snap == null) base
            else snap.copy(
                done = null,
                expiresAtSec = null,
                count = if (snap.count > 0) 1 else snap.count,
                timerLeft = if (entry.kind == ActivityKind.TIMER && snap.timerLeft < 1f) snap.timerLen else snap.timerLeft
            )
        }
    }

    fun dismissActivity(kind: ActivityKind) {
        _ui.update { st ->
            st.copy(
                activities = st.activities - kind,
                openKind = if (st.openKind == kind) null else st.openKind,
                navRoutePinned = if (kind == ActivityKind.NAV) false else st.navRoutePinned,
                focus = if (st.focus == kind) null else st.focus,
                peek = if (st.peek?.kind == kind) null else st.peek
            )
        }
    }

    fun clearAll(silent: Boolean = false) {
        stopTour(clear = false)
        _ui.update {
            it.copy(
                activities = emptyMap(),
                openKind = null,
                navRoutePinned = false,
                peek = null,
                focus = null,
                preview = null,
                inVideoCall = false
            )
        }
        if (!silent) showToast("Live Capsule cleared")
    }

    // ---- Island gestures & actions ----
    fun openIsland(kind: ActivityKind?) {
        if (kind == null || kind.slim || kind == ActivityKind.FACEID) return
        lastTouchedSec = nowSec()
        val st = _ui.value
        if (st.preview != null) {
            _ui.update { it.copy(preview = PreviewSpec("expanded", kind)) }
            return
        }
        _ui.update { cur ->
            val acts = cur.activities.toMutableMap()
            listOf(ActivityKind.SOUND, ActivityKind.FACEID, ActivityKind.LOCK).forEach {
                if (it != kind) acts.remove(it)
            }
            acts[kind]?.let { a ->
                acts[kind] = a.copy(tucked = false, navLanes = false, rev = if (a.navLanes) a.rev + 1 else a.rev)
            }
            cur.copy(activities = acts, openKind = kind, focus = kind, peek = null, slideDir = 0)
        }
    }

    fun collapseIsland() {
        val st = _ui.value
        if (st.navRoutePinned) return
        val m = st.islandModel()
        if (st.preview != null) {
            val k = m.primary ?: ActivityKind.MUSIC
            _ui.update { it.copy(preview = PreviewSpec("compact", k)) }
            return
        }
        _ui.update { cur ->
            val acts = cur.activities.toMutableMap()
            fun tuck(id: ActivityKind?) {
                if (id == ActivityKind.INCOMING || id == ActivityKind.ALARM) {
                    acts[id]?.let { acts[id] = it.copy(tucked = true) }
                }
            }
            tuck(m.primary)
            cur.peek?.let { pk ->
                acts[pk.kind]?.let { a -> if (a.navLanes) acts[pk.kind] = a.copy(navLanes = false, rev = a.rev + 1) }
                if (pk.kind.peek) acts.remove(pk.kind)
            }
            cur.openKind?.let { ok ->
                if (ok.peek) acts.remove(ok)
            }
            cur.copy(activities = acts, openKind = null, peek = null)
        }
    }

    fun focusCircle(kind: ActivityKind, slideDir: Int) {
        val st = _ui.value
        if (st.preview != null) return
        lastTouchedSec = nowSec()
        val m = st.islandModel()
        _ui.update { cur ->
            val acts = cur.activities.toMutableMap()
            if (m.primary == ActivityKind.INCOMING || m.primary == ActivityKind.ALARM) {
                acts[m.primary]?.let { acts[m.primary] = it.copy(tucked = true) }
            }
            cur.copy(activities = acts, focus = kind, openKind = null, peek = null, slideDir = slideDir)
        }
    }

    fun cycleActivity(dir: Int) {
        val st = _ui.value
        val list = st.activeList()
        if (list.size < 2) return
        val m = st.islandModel()
        val cur = m.primary ?: list.first()
        val next = list[(list.indexOf(cur) + dir + list.size) % list.size]
        lastTouchedSec = nowSec()
        val asking = (m.mode == IslandMode.MEDIUM || m.mode == IslandMode.BANNER) &&
            st.urgentKind(listOf(cur).filter { st.activities.containsKey(it) }) != null
        _ui.update { s ->
            val acts = s.activities.toMutableMap()
            if (cur == ActivityKind.INCOMING || cur == ActivityKind.ALARM) {
                acts[cur]?.let { acts[cur] = it.copy(tucked = true) }
            }
            val keepOpen = (m.mode == IslandMode.EXPANDED || m.mode == IslandMode.MEDIUM || m.mode == IslandMode.BANNER) && !asking
            s.copy(
                activities = acts,
                openKind = if (keepOpen) next else null,
                peek = null,
                focus = next,
                slideDir = dir
            )
        }
    }

    fun onDoubleTapIsland() {
        val st = _ui.value
        if (st.navRoutePinned) return
        val m = st.islandModel()
        if (m.mode == IslandMode.EXPANDED && m.primary == ActivityKind.MUSIC && st.settings.musicDoubleTapLyrics) {
            updateActivityData(ActivityKind.MUSIC) { it.copy(musicShowLyrics = !it.musicShowLyrics, rev = it.rev + 1) }
            return
        }
        if (st.preview != null || m.primary == null) {
            showToast("Double tap pauses music and timers")
            return
        }
        val kind = m.primary
        val d = st.activities[kind] ?: return
        lastTouchedSec = nowSec()
        when (kind) {
            ActivityKind.MUSIC -> updateActivityData(kind) { it.copy(playing = !it.playing, rev = it.rev + 1) }
            ActivityKind.TIMER, ActivityKind.STOPWATCH, ActivityKind.VOICEREC ->
                updateActivityData(kind) { it.copy(running = !it.running, rev = it.rev + 1) }
            ActivityKind.WORKOUT, ActivityKind.DOWNLOAD ->
                updateActivityData(kind) { it.copy(paused = !it.paused, rev = it.rev + 1) }
            ActivityKind.ONGOING, ActivityKind.VIDEOCALL -> {
                val nowMuted = !d.muted
                updateActivityData(kind) { it.copy(muted = nowMuted, rev = it.rev + 1) }
                showToast(if (nowMuted) "Microphone muted (sample)" else "Microphone on (sample)")
            }
            else -> openIsland(kind)
        }
    }

    fun onSwipeUpIsland() {
        if (_ui.value.navRoutePinned) return
        val m = _ui.value.islandModel()
        if (m.mode == IslandMode.EXPANDED || m.mode == IslandMode.MEDIUM || m.mode == IslandMode.BANNER) {
            collapseIsland()
            return
        }
        val id = m.primary ?: return
        if (id.dismissible) {
            dismissActivity(id)
            showToast("${id.label} dismissed")
        } else {
            showToast("${id.label} stays until it ends")
        }
    }

    fun onIdleTap() {
        showToast("Idle. Send an event to wake the Live Capsule.", "Demos") { go(Screen.DEMOS) }
    }

    fun onIdleLongPress() {
        showToast("Nothing is live. Send an event to try it.", "Demos") { go(Screen.DEMOS) }
    }

    fun updateActivityData(kind: ActivityKind, transform: (ActivityData) -> ActivityData) {
        _ui.update { st ->
            if (st.preview != null) {
                val cur = st.sampleStore[kind] ?: freshData(kind)
                st.copy(sampleStore = st.sampleStore + (kind to transform(cur)))
            } else {
                val cur = st.activities[kind] ?: return@update st
                st.copy(activities = st.activities + (kind to transform(cur)))
            }
        }
    }

    fun seekMusic(fraction: Float) {
        lastTouchedSec = nowSec()
        updateActivityData(ActivityKind.MUSIC) { d ->
            val len = NovaData.TRACKS[d.trackIndex].len
            d.copy(pos = (fraction.coerceIn(0f, 1f)) * len)
        }
    }

    fun updateReplyDraft(kind: ActivityKind, text: String) {
        lastTouchedSec = nowSec()
        updateActivityData(kind) { it.copy(draft = text.take(120)) }
    }

    fun islandAction(action: String, value: String = "") {
        val st = _ui.value
        val m = st.islandModel()
        val id = m.primary ?: return
        val d = st.dataFor(id)
        lastTouchedSec = nowSec()

        fun flashDone(text: String) {
            updateActivityData(id) { it.copy(done = text, rev = it.rev + 1) }
            viewModelScope.launch {
                delay(1400L)
                if (_ui.value.preview != null) {
                    updateActivityData(id) { it.copy(done = null, rev = it.rev + 1) }
                } else {
                    dismissActivity(id)
                }
            }
        }

        when (action) {
            "play" -> updateActivityData(id) { it.copy(playing = !it.playing, rev = it.rev + 1) }
            "next" -> updateActivityData(id) {
                it.copy(trackIndex = (it.trackIndex + 1) % NovaData.TRACKS.size, pos = 0f, rev = it.rev + 1)
            }
            "prev" -> updateActivityData(id) {
                if (it.pos > 4f) it.copy(pos = 0f, rev = it.rev + 1)
                else it.copy(trackIndex = (it.trackIndex + NovaData.TRACKS.size - 1) % NovaData.TRACKS.size, pos = 0f, rev = it.rev + 1)
            }
            "like" -> updateActivityData(id) { it.copy(musicLikedDemo = !it.musicLikedDemo, rev = it.rev + 1) }
            "togglelyrics" -> updateActivityData(id) { it.copy(musicShowLyrics = !it.musicShowLyrics, rev = it.rev + 1) }
            "volume" -> {
                try {
                    val am = getApplication<Application>().getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
                    am?.adjustStreamVolume(
                        android.media.AudioManager.STREAM_MUSIC,
                        android.media.AudioManager.ADJUST_SAME,
                        android.media.AudioManager.FLAG_SHOW_UI
                    )
                } catch (_: Throwable) {
                    showToast("Volume panel")
                }
            }
            "output" -> updateActivityData(id) { it.copy(outputIdx = (it.outputIdx + 1) % NovaData.AUDIO_OUTPUTS.size, rev = it.rev + 1) }
            "accept" -> {
                if (st.preview != null) {
                    _ui.update { it.copy(preview = it.preview?.copy(kind = ActivityKind.ONGOING)) }
                } else {
                    if (!st.settings.isActivityEnabled("ongoing")) {
                        dismissActivity(ActivityKind.INCOMING)
                        showToast("Call answered. Ongoing calls are turned off.")
                    } else {
                        _ui.update { cur ->
                            val acts = cur.activities.toMutableMap()
                            acts.remove(ActivityKind.INCOMING)
                            acts[ActivityKind.ONGOING] = freshData(ActivityKind.ONGOING)
                            cur.copy(
                                activities = acts,
                                openKind = null,
                                peek = null,
                                focus = ActivityKind.ONGOING,
                                recentLog = buildRecentLog(cur.recentLog, ActivityKind.ONGOING, freshData(ActivityKind.ONGOING))
                            )
                        }
                    }
                }
            }
            "decline" -> flashDone("Call declined")
            "end" -> flashDone("Call ended")
            "mute" -> updateActivityData(id) { it.copy(muted = !it.muted, rev = it.rev + 1) }
            "spk" -> updateActivityData(id) { it.copy(speaker = !it.speaker, rev = it.rev + 1) }
            "hold" -> updateActivityData(id) { it.copy(hold = !it.hold, rev = it.rev + 1) }
            "reply" -> flashDone("Sample reply sent: “$value”")
            "writereply" -> {
                updateActivityData(id) { it.copy(replying = true, rev = it.rev + 1) }
                if (st.preview == null) {
                    _ui.update { it.copy(openKind = id, focus = id, peek = null) }
                }
            }
            "cancelreply" -> updateActivityData(id) { it.copy(replying = false, rev = it.rev + 1) }
            "send" -> {
                val txt = d.draft.trim()
                if (txt.isEmpty()) {
                    showToast("Type a reply first")
                } else if (id == ActivityKind.NOTIF) {
                    updateActivityData(id) {
                        it.copy(replying = false, draft = "", sentText = txt, done = null, rev = it.rev + 1)
                    }
                } else {
                    updateActivityData(id) { it.copy(replying = false, draft = "", rev = it.rev + 1) }
                    flashDone("Sample reply sent: “$txt”")
                }
            }
            "collapse" -> collapseIsland()
            "callback" -> {
                if (st.preview != null) {
                    showToast("This preview has no call behind it")
                } else {
                    dismissActivity(ActivityKind.MISSED)
                    if (startActivity(ActivityKind.ONGOING, quiet = true)) openIsland(ActivityKind.ONGOING)
                }
            }
            "dismiss" -> dismissActivity(id)
            "openapp" -> {
                collapseIsland()
                showToast("Opens ${NovaData.appById(d.appId).name} when live")
            }
            "unplug" -> {
                dismissActivity(id)
                showToast("Charger unplugged (sample)")
            }
            "saver" -> updateActivityData(id) { it.copy(batterySaver = !it.batterySaver, rev = it.rev + 1) }
            "toggle" -> updateActivityData(id) { it.copy(running = !it.running, rev = it.rev + 1) }
            "add" -> updateActivityData(id) {
                val left = it.timerLeft + 60f
                it.copy(timerLeft = left, timerLen = maxOf(it.timerLen, left), rev = it.rev + 1)
            }
            "cancel" -> dismissActivity(id)
            "repeat" -> {
                val len = d.timerLen
                dismissActivity(ActivityKind.TIMERDONE)
                startActivity(ActivityKind.TIMER, quiet = true) { it.copy(timerLen = len, timerLeft = len) }
                openIsland(ActivityKind.TIMER)
            }
            "lap" -> if (d.running) {
                updateActivityData(id) { it.copy(laps = listOf(it.elapsed) + it.laps, rev = it.rev + 1) }
            }
            "reset" -> updateActivityData(id) { it.copy(elapsed = 0f, laps = emptyList(), running = false, rev = it.rev + 1) }
            "reconnect" -> {
                updateActivityData(id) { it.copy(btConnected = !it.btConnected, settled = false, rev = it.rev + 1) }
                _ui.update { cur ->
                    cur.copy(peek = cur.peek?.copy(untilSec = nowSec() + 4.0))
                }
            }
            "cam" -> updateActivityData(id) { it.copy(camOn = !it.camOn, rev = it.rev + 1) }
            "step" -> {
                val idx = (value.toIntOrNull() ?: 0).coerceIn(0, 3)
                updateActivityData(id) {
                    buildDemoDeliveryData(svcKey = it.deliverySvc, step = idx, progress = 0f).copy(rev = it.rev + 1)
                }
                _ui.update { cur -> cur.copy(peek = cur.peek?.copy(untilSec = nowSec() + 4.0)) }
            }
            "endvideo" -> flashDone("Video call ended")
            "return" -> {
                collapseIsland()
                showToast("Opens the video call app when live")
            }
            "realmap" -> {
                collapseIsland()
                openSheet(ActiveSheet.RealMapOptIn)
            }
            "pin_route" -> {
                if (id == ActivityKind.NAV) {
                    _ui.update { cur ->
                        cur.copy(
                            navRoutePinned = true,
                            openKind = ActivityKind.NAV,
                            focus = ActivityKind.NAV,
                            peek = null
                        )
                    }
                }
            }
            "unpin_route" -> {
                _ui.update { cur ->
                    cur.copy(navRoutePinned = false, openKind = null, peek = null)
                }
            }
            "openmaps" -> {
                collapseIsland()
                showToast("Opens your navigation app when live")
            }
            "vol_down" -> {
                try {
                    val am = getApplication<Application>().getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
                    am?.adjustStreamVolume(
                        android.media.AudioManager.STREAM_MUSIC,
                        android.media.AudioManager.ADJUST_LOWER,
                        android.media.AudioManager.FLAG_SHOW_UI
                    )
                } catch (_: Throwable) {
                }
            }
            "vol_up" -> {
                try {
                    val am = getApplication<Application>().getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
                    am?.adjustStreamVolume(
                        android.media.AudioManager.STREAM_MUSIC,
                        android.media.AudioManager.ADJUST_RAISE,
                        android.media.AudioManager.FLAG_SHOW_UI
                    )
                } catch (_: Throwable) {
                }
            }
            "share_eta" -> {
                val arrivalText = d.realNavArrival?.trim()?.takeIf { it.isNotBlank() }
                if (arrivalText != null) {
                    runCatching {
                        val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, arrivalText)
                        }
                        val chooser = android.content.Intent.createChooser(sendIntent, null)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        getApplication<Application>().startActivity(chooser)
                    }
                }
            }
            "voice" -> {
                val nextVoice = !d.navVoice
                updateActivityData(id) { it.copy(navVoice = nextVoice, rev = it.rev + 1) }
                showToast(if (nextVoice) "Voice guidance on (sample)" else "Voice guidance muted (sample)")
            }
            "exit" -> {
                _ui.update { it.copy(navRoutePinned = false) }
                flashDone("Navigation ended")
            }
            "stoprec" -> flashDone(if (id == ActivityKind.SCREENREC) "Screen recording stopped" else "Voice recording saved (sample)")
            // Extra activity actions
            "snooze" -> {
                updateActivityData(ActivityKind.ALARM) {
                    it.copy(alarmState = "snoozed", alarmLeft = 540f, tucked = false, rev = it.rev + 1)
                }
                _ui.update { it.copy(openKind = null, peek = null, focus = null) }
            }
            "alarmoff" -> flashDone("Alarm off")
            "dlpause" -> updateActivityData(ActivityKind.DOWNLOAD) { it.copy(paused = !it.paused, rev = it.rev + 1) }
            "dlcancel" -> flashDone("Download cancelled")
            "hsoff" -> flashDone("Hotspot turned off")
            "torchoff" -> flashDone("Flashlight off")
            "caststop" -> flashDone("Casting stopped")
            "transfercancel" -> flashDone("Transfer cancelled")
            "ridetoggle" -> updateActivityData(ActivityKind.RIDE) {
                val nextArrived = !it.realRideArrived
                it.copy(
                    realRideArrived = nextArrived,
                    realRideMinutes = if (nextArrived) null else 4,
                    realRideProgress = if (nextArrived) 1f else 0.58f,
                    rev = it.rev + 1
                )
            }
            "wkpause" -> updateActivityData(ActivityKind.WORKOUT) { it.copy(paused = !it.paused, rev = it.rev + 1) }
            "wkend" -> flashDone("Workout ended")
            "wkagain" -> updateActivityData(ActivityKind.WORKOUT) {
                it.copy(wkRest = false, wkLeft = 45f, wkLen = 45f, rev = it.rev + 1)
            }
            "unfollow" -> flashDone("Stopped following")
        }
    }

    // ---- Video Call full screen ----
    fun showVideoCall() {
        if (!_ui.value.activities.containsKey(ActivityKind.VIDEOCALL)) return
        stopSequence()
        _ui.update {
            it.copy(
                inVideoCall = true,
                openKind = null,
                peek = null,
                preview = null,
                backdrop = BackdropKind.NOVA,
                activeSheet = null
            )
        }
    }

    fun leaveVideoCall(ended: Boolean = false) {
        val st = _ui.value
        if (!st.inVideoCall) return
        val hasCall = st.activities.containsKey(ActivityKind.VIDEOCALL)
        _ui.update { cur ->
            cur.copy(
                inVideoCall = false,
                focus = if (!ended && hasCall) ActivityKind.VIDEOCALL else cur.focus,
                peek = if (!ended && hasCall && cur.settings.autoExpand) PeekState(ActivityKind.VIDEOCALL, nowSec() + 4.5) else cur.peek
            )
        }
    }

    fun videoCallControl(action: String) {
        when (action) {
            "end" -> {
                dismissActivity(ActivityKind.VIDEOCALL)
                leaveVideoCall(ended = true)
                showToast("Video call ended (sample)")
            }
            "mute" -> updateActivityData(ActivityKind.VIDEOCALL) { it.copy(muted = !it.muted, rev = it.rev + 1) }
            "cam" -> updateActivityData(ActivityKind.VIDEOCALL) { it.copy(camOn = !it.camOn, rev = it.rev + 1) }
            "spk" -> updateActivityData(ActivityKind.VIDEOCALL) { it.copy(speaker = !it.speaker, rev = it.rev + 1) }
            "swap" -> updateActivityData(ActivityKind.VIDEOCALL) { it.copy(swapVideo = !it.swapVideo, rev = it.rev + 1) }
        }
    }

    // ---- Backdrops ----
    fun setBackdrop(kind: BackdropKind) {
        val wasLocked = _ui.value.locked
        _ui.update {
            it.copy(
                backdrop = kind,
                inVideoCall = if (kind != BackdropKind.NOVA) false else it.inVideoCall
            )
        }
        val nowLocked = kind == BackdropKind.LOCK
        if (nowLocked && !wasLocked) {
            if (_ui.value.settings.enabled && _ui.value.settings.isActivityEnabled("unlock")) {
                startActivity(ActivityKind.LOCK)
            }
        } else if (!nowLocked && _ui.value.activities.containsKey(ActivityKind.LOCK)) {
            dismissActivity(ActivityKind.LOCK)
        }
    }

    fun unlockFromSampleLockScreen() {
        val played = startActivity(ActivityKind.FACEID)
        viewModelScope.launch {
            if (played) delay(1700L)
            if (_ui.value.backdrop == BackdropKind.LOCK) {
                setBackdrop(BackdropKind.HOME)
            }
        }
    }

    fun previewOnLockedScreen() {
        go(Screen.LIVE)
        viewModelScope.launch {
            delay(480L)
            setBackdrop(BackdropKind.LOCK)
            delay(1300L)
            if (_ui.value.locked) {
                startActivity(ActivityKind.NOTIF) { it.copy(appId = "pigeon") }
            }
        }
    }

    // ---- Guided tour ----
    fun toggleTour() {
        if (_ui.value.tour != null) stopTour(clear = true) else startTour()
    }

    private fun startTour() {
        stopTour(clear = false)
        clearAll(silent = true)
        val list = NovaData.DEMOS.take(NovaData.MAIN_DEMOS_COUNT)
        tourJob = viewModelScope.launch {
            list.forEachIndexed { i, demo ->
                _ui.update {
                    it.copy(
                        tour = TourState(i, list.size, demo.title),
                        activities = emptyMap(),
                        openKind = null,
                        peek = null
                    )
                }
                runDemoInternal(demo.id)
                delay(1500L)
                val k = NovaData.demoKind(demo.id)
                if (_ui.value.activities.containsKey(k)) {
                    openIsland(k)
                }
                delay(2900L)
            }
            stopTour(clear = true)
            showToast("Tour finished")
        }
    }

    fun stopTour(clear: Boolean) {
        tourJob?.cancel()
        tourJob = null
        _ui.update { it.copy(tour = null) }
        if (clear) clearAll(silent = true)
    }

    // ---- Sheets, App list, Reset, RealMap ----
    fun openSheet(sheet: ActiveSheet) {
        _ui.update { it.copy(activeSheet = sheet) }
    }

    fun closeSheet() {
        _ui.update { it.copy(activeSheet = null) }
    }

    fun setAppFilter(filter: String) {
        _ui.update { it.copy(appFilter = filter) }
    }

    fun setAppQuery(query: String) {
        _ui.update { it.copy(appQuery = query) }
    }

    fun setPackageAllowed(packageName: String, allow: Boolean) {
        updateSettings { s ->
            val next = if (allow) s.allowedPackages + packageName else s.allowedPackages - packageName
            s.copy(allowedPackages = next)
        }
    }

    fun scanDeliveryApps() {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val list = withContext(Dispatchers.IO) {
                InstalledAppsLoader.loadInstalledApps(ctx)
            }
            _ui.update { it.copy(installedApps = list) }
            val s = _ui.value.settings
            val foundCount = list.count { DeliveryTracker.isInDeliveryAppsList(it.packageName, it.label, s) }
            showToast(if (foundCount == 1) "Found 1 delivery app" else "Found $foundCount delivery apps")
        }
    }

    fun setDeliveryAppEnabled(packageName: String, enabled: Boolean) {
        updateSettings { s ->
            val nextDisabled = if (enabled) {
                s.deliveryDisabledPackages - packageName
            } else {
                s.deliveryDisabledPackages + packageName
            }
            s.copy(deliveryDisabledPackages = nextDisabled)
        }
    }

    fun addSuggestedDeliveryApp(packageName: String, label: String) {
        DeliveryTracker.removeSuggestedApp(packageName)
        DeliveryTracker.recordDetectedApp(packageName, label)
        updateSettings { s ->
            s.copy(
                deliveryAddedPackages = s.deliveryAddedPackages + packageName,
                deliveryDisabledPackages = s.deliveryDisabledPackages - packageName,
                deliveryIgnoredPackages = s.deliveryIgnoredPackages - packageName
            )
        }
        showToast("Added $label to Delivery apps")
    }

    fun ignoreSuggestedDeliveryApp(packageName: String) {
        DeliveryTracker.removeSuggestedApp(packageName)
        updateSettings { s ->
            s.copy(
                deliveryIgnoredPackages = s.deliveryIgnoredPackages + packageName,
                deliveryAddedPackages = s.deliveryAddedPackages - packageName
            )
        }
    }

    fun setAllAppsAllowed(allow: Boolean) {
        val installed = _ui.value.installedApps
        if (installed.isNotEmpty()) {
            updateSettings { s ->
                val next = if (allow) {
                    s.allowedPackages + installed.map { it.packageName }
                } else {
                    emptySet()
                }
                s.copy(allowedPackages = next)
            }
        } else {
            updateSettings { s -> s.copy(apps = s.apps.mapValues { allow }) }
        }
        showToast(if (allow) "All apps allowed" else "All apps blocked")
    }

    fun resetAppearance() {
        val d = NovaSettings()
        updateSettings {
            it.copy(
                idleW = d.idleW, height = d.height, compactW = d.compactW, popupW = d.popupW,
                expandedPad = d.expandedPad, expandedInset = d.expandedInset, offX = d.offX, offY = d.offY, cam = d.cam,
                radius = d.radius, bg = d.bg, opacity = d.opacity, border = d.border, islandGlow = d.islandGlow,
                iconK = d.iconK, textK = d.textK
            )
        }
        showToast("Appearance reset")
    }

    fun resetPosition() {
        val d = NovaSettings()
        updateSettings {
            it.copy(
                cam = d.cam, offX = d.offX, offY = d.offY, idleW = d.idleW,
                height = d.height, radius = d.radius, popupW = d.popupW, reflow = d.reflow,
                landAlong = d.landAlong, landInset = d.landInset, landLength = d.landLength
            )
        }
        showToast("Position and size reset")
    }

    fun snapToCamera() {
        updateSettings { it.copy(offX = 0, offY = NovaSettings().offY) }
        showToast("Live Capsule snapped to the camera")
    }

    fun resetAllSettings() {
        val cur = _ui.value.settings
        val d = NovaSettings(
            onboarded = true,
            storySeen = cur.storySeen,
            lastSeenVersionCode = cur.lastSeenVersionCode
        )
        updateSettings { d }
        stopTour(clear = true)
        _ui.update {
            it.copy(
                recentLog = emptyList(),
                appFilter = "all",
                appQuery = "",
                activeSheet = null
            )
        }
        showToast("Settings restored")
    }

    fun setRealMapMode(mode: String) {
        closeSheet()
        when (mode) {
            "off" -> {
                RealMapLocationTracker.stop()
                _ui.update { it.copy(realMapState = "off") }
                showToast("Map turned off and location forgotten")
            }
            "mine" -> {
                onApproxLocationPermissionResult(NovaPermissions.isApproxLocationGranted(getApplication()))
            }
            "sample" -> {
                RealMapLocationTracker.startSample()
                _ui.update { it.copy(realMapState = "sample") }
                showToast("Showing India Gate map · directions stay sample data")
                if (_ui.value.activities.containsKey(ActivityKind.NAV) || startActivity(ActivityKind.NAV, quiet = true)) {
                    openIsland(ActivityKind.NAV)
                }
            }
        }
    }

    fun showToast(message: String, actionLabel: String? = null, action: (() -> Unit)? = null) {
        toastJob?.cancel()
        _ui.update { it.copy(toast = ToastState(message, actionLabel, action)) }
        toastJob = viewModelScope.launch {
            delay(if (actionLabel != null) 5000L else 2600L)
            _ui.update { it.copy(toast = null) }
        }
    }

    fun dismissToast() {
        toastJob?.cancel()
        _ui.update { it.copy(toast = null) }
    }

    // ---- Live 20fps activity clock loop ----
    private fun startClockLoop() {
        viewModelScope.launch {
            var prev = nowSec()
            while (true) {
                delay(50L)
                val now = nowSec()
                val dt = (now - prev).toFloat().coerceIn(0.001f, 0.1f)
                prev = now
                tickActivities(dt, now)
            }
        }
    }

    private fun tickActivities(dt: Float, t: Double) {
        val st = _ui.value
        val s = st.settings
        val acts = st.activities.toMutableMap()
        val samples = st.sampleStore.toMutableMap()
        var openK = st.openKind
        var peekS = st.peek
        var focusK = st.focus
        var changedAny = false
        val toDismiss = mutableListOf<ActivityKind>()
        var timerFinishedLen: Float? = null

        fun stepData(kind: ActivityKind, d: ActivityData, isLive: Boolean): ActivityData? {
            if (d.done != null) return d
            var cur = d
            when (kind) {
                ActivityKind.MUSIC -> {
                    if (isLive) {
                        val still = if (cur.playing || openK == kind) 0f else cur.pausedStillSec + dt
                        if (still > 60f) {
                            toDismiss.add(kind)
                            return null
                        }
                        cur = cur.copy(pausedStillSec = still)
                    }
                    if (cur.playing) {
                        val nextPos = cur.pos + dt
                        val len = NovaData.TRACKS[cur.trackIndex].len
                        cur = if (nextPos >= len) {
                            cur.copy(trackIndex = (cur.trackIndex + 1) % NovaData.TRACKS.size, pos = 0f, rev = cur.rev + 1)
                        } else {
                            cur.copy(pos = nextPos)
                        }
                    }
                }
                ActivityKind.ONGOING, ActivityKind.SCREENREC, ActivityKind.VIDEOCALL -> {
                    cur = cur.copy(elapsed = cur.elapsed + dt)
                }
                ActivityKind.VOICEREC, ActivityKind.STOPWATCH -> {
                    if (cur.running) cur = cur.copy(elapsed = cur.elapsed + dt)
                }
                ActivityKind.NAV -> {
                    val dist = cur.navDist - dt * 14f
                    val turn = NovaData.ROUTE.getOrNull(cur.navStep + 1)
                    if (!cur.navWarned && dist <= 90f && dist > 0f && turn != null && turn.actionIcon != "flag") {
                        cur = cur.copy(navWarned = true)
                        if (isLive && s.autoExpand && openK == null && peekS == null && !st.isLandscape) {
                            cur = cur.copy(navLanes = true, rev = cur.rev + 1)
                            peekS = PeekState(kind, t + 5.0)
                        }
                    }
                    if (dist <= 0f) {
                        if (cur.navStep < NovaData.ROUTE.lastIndex) {
                            val nextStep = cur.navStep + 1
                            cur = cur.copy(
                                navStep = nextStep,
                                navDist = NovaData.ROUTE[nextStep].len,
                                navWarned = false,
                                navLanes = false,
                                rev = cur.rev + 1
                            )
                            if (peekS?.kind == kind) peekS = null
                        } else if (isLive) {
                            cur = cur.copy(navDist = 0f, done = "You’ve arrived", rev = cur.rev + 1)
                            peekS = PeekState(kind, t + 2.5)
                            scheduleDismissAfter(kind, cur.rev, 2600L)
                        } else {
                            cur = cur.copy(navStep = 0, navDist = NovaData.ROUTE[0].len, navWarned = false, navLanes = false, rev = cur.rev + 1)
                        }
                    } else {
                        cur = cur.copy(navDist = dist)
                    }
                }
                ActivityKind.DELIVERY -> {
                    if (cur.realDeliveryDelivered) {
                        // Hold "Delivered" for 5 seconds before removal
                        val nextElapsed = cur.elapsed + dt
                        if (isLive && nextElapsed >= 5f) {
                            toDismiss.add(kind)
                            return null
                        } else if (!isLive && nextElapsed >= 5f) {
                            cur = buildDemoDeliveryData(svcKey = cur.deliverySvc, step = 1, progress = 0.25f)
                                .copy(rev = cur.rev + 1)
                        } else {
                            cur = cur.copy(elapsed = nextElapsed)
                        }
                    } else {
                        val p = cur.deliveryProgress + dt / 9f
                        if (p >= 1f) {
                            if (cur.deliveryStep < 3) {
                                cur = buildDemoDeliveryData(
                                    svcKey = cur.deliverySvc,
                                    step = cur.deliveryStep + 1,
                                    progress = 0f
                                ).copy(rev = cur.rev + 1)
                                if (isLive && s.autoExpand && openK == null) {
                                    peekS = PeekState(kind, t + if (st.isLandscape) 6.0 else 3.5)
                                }
                            } else {
                                cur = buildDemoDeliveryData(
                                    svcKey = cur.deliverySvc,
                                    step = 3,
                                    progress = 1f,
                                    delivered = true
                                ).copy(elapsed = 0f, rev = cur.rev + 1)
                                if (isLive) {
                                    peekS = PeekState(kind, t + 5.0)
                                }
                            }
                        } else {
                            cur = buildDemoDeliveryData(
                                svcKey = cur.deliverySvc,
                                step = cur.deliveryStep,
                                progress = p
                            ).copy(rev = cur.rev)
                        }
                    }
                }
                ActivityKind.CHARGING -> {
                    val et = cur.elapsed + dt
                    cur = if (et > 3.5f && cur.batteryLevel < 100) {
                        cur.copy(elapsed = 0f, batteryLevel = cur.batteryLevel + 1)
                    } else {
                        cur.copy(elapsed = et)
                    }
                }
                ActivityKind.TIMER -> {
                    if (cur.running) {
                        val left = cur.timerLeft - dt
                        if (left <= 0f) {
                            if (isLive) {
                                toDismiss.add(kind)
                                timerFinishedLen = cur.timerLen
                                return null
                            } else {
                                cur = cur.copy(timerLeft = cur.timerLen)
                            }
                        } else {
                            cur = cur.copy(timerLeft = left)
                        }
                    }
                }
                ActivityKind.ALARM -> {
                    if (cur.alarmState == "snoozed") {
                        val left = cur.alarmLeft - dt
                        cur = if (left <= 0f) {
                            openK = null; peekS = null
                            cur.copy(alarmState = "ringing", alarmLeft = 0f, tucked = false, rev = cur.rev + 1)
                        } else {
                            cur.copy(alarmLeft = left)
                        }
                    }
                }
                ActivityKind.DOWNLOAD -> {
                    if (!cur.paused) {
                        val p = cur.dlProgress + dt / 24f
                        cur = if (p >= 1f) {
                            if (isLive) {
                                if (openK == null && !st.isLandscape) peekS = PeekState(kind, t + 2.6)
                                val doneD = cur.copy(dlProgress = 1f, done = "Download complete", rev = cur.rev + 1)
                                scheduleDismissAfter(kind, doneD.rev, 2700L)
                                doneD
                            } else {
                                cur.copy(dlProgress = 0.18f)
                            }
                        } else {
                            cur.copy(dlProgress = p)
                        }
                    }
                }
                ActivityKind.HOTSPOT -> {
                    cur = cur.copy(hsMb = cur.hsMb + dt * 0.6f)
                }
                ActivityKind.WORKOUT -> {
                    if (!cur.paused) {
                        val left = cur.wkLeft - dt
                        cur = if (left <= 0f) {
                            if (!cur.wkRest && cur.wkSet == cur.wkSets) {
                                if (isLive) {
                                    if (openK == null && !st.isLandscape) peekS = PeekState(kind, t + 2.6)
                                    val doneD = cur.copy(wkLeft = 0f, done = "Workout complete", rev = cur.rev + 1)
                                    scheduleDismissAfter(kind, doneD.rev, 2700L)
                                    doneD
                                } else {
                                    cur.copy(wkSet = 1, wkLeft = 45f, wkLen = 45f, rev = cur.rev + 1)
                                }
                            } else if (!cur.wkRest) {
                                if (isLive && s.autoExpand && openK == null && !st.isLandscape) {
                                    peekS = PeekState(kind, t + 3.5)
                                }
                                cur.copy(wkRest = true, wkLeft = 30f, wkLen = 30f, rev = cur.rev + 1)
                            } else {
                                cur.copy(wkRest = false, wkSet = (cur.wkSet % cur.wkSets) + 1, wkLeft = 45f, wkLen = 45f, rev = cur.rev + 1)
                            }
                        } else {
                            cur.copy(wkLeft = left)
                        }
                    }
                }
                ActivityKind.RAIN -> {
                    val rt = cur.rainTick + dt
                    if (rt >= 8f) {
                        val mins = cur.rainMins - 1
                        cur = if (mins <= 0) {
                            if (isLive) {
                                if (openK == null && !st.isLandscape) peekS = PeekState(kind, t + 2.6)
                                val doneD = cur.copy(rainMins = 0, rainTick = 0f, done = "Rain starting now", rev = cur.rev + 1)
                                scheduleDismissAfter(kind, doneD.rev, 2700L)
                                doneD
                            } else {
                                cur.copy(rainMins = 15, rainTick = 0f)
                            }
                        } else {
                            cur.copy(rainMins = mins, rainTick = 0f)
                        }
                    } else {
                        cur = cur.copy(rainTick = rt)
                    }
                }
                ActivityKind.SCORE -> {
                    val mt = cur.matchTick + dt
                    if (mt >= 4f) {
                        val m = cur.matchMin + 1
                        var sa = cur.scoreA
                        var goal = false
                        var rev = cur.rev
                        if (cur.goal) rev++
                        if (m == 67) {
                            sa++
                            goal = true
                            rev++
                            if (isLive && s.autoExpand && openK == null && !st.isLandscape) {
                                peekS = PeekState(kind, t + 3.8)
                            }
                        }
                        cur = if (m >= 90) {
                            if (isLive) {
                                if (openK == null && !st.isLandscape) peekS = PeekState(kind, t + 2.6)
                                val doneD = cur.copy(matchMin = 90, matchTick = 0f, scoreA = sa, done = "Full time $sa : ${cur.scoreB}", rev = rev + 1)
                                scheduleDismissAfter(kind, doneD.rev, 2700L)
                                doneD
                            } else {
                                cur.copy(matchMin = 63, matchTick = 0f, scoreA = 1, goal = false)
                            }
                        } else {
                            cur.copy(matchMin = m, matchTick = 0f, scoreA = sa, goal = goal, rev = rev)
                        }
                    } else {
                        cur = cur.copy(matchTick = mt)
                    }
                }
                else -> {}
            }
            return cur
        }

        st.activities.forEach { (k, d) ->
            val next = stepData(k, d, isLive = true)
            if (next != null && next != d) {
                acts[k] = next
                changedAny = true
            }
        }
        toDismiss.forEach { k ->
            acts.remove(k)
            if (openK == k) openK = null
            if (focusK == k) focusK = null
            if (peekS?.kind == k) peekS = null
            changedAny = true
        }

        // Tick preview samples if previewing
        val pv = st.preview
        if (pv != null) {
            val m = st.islandModel()
            listOfNotNull(m.primary, m.second).forEach { k ->
                val cur = samples[k] ?: freshData(k)
                val next = stepData(k, cur, isLive = false)
                if (next != null && next != cur) {
                    samples[k] = next
                    changedAny = true
                }
            }
        }

        if (openK != null && acts[openK]?.replying == true) {
            lastTouchedSec = t
        }

        // Peek expiration
        val curPeek = peekS
        if (curPeek != null && t > curPeek.untilSec) {
            val id = curPeek.kind
            val a = acts[id]
            if (id.settle && a != null && !a.settled) {
                acts[id] = a.copy(settled = true)
                peekS = PeekState(id, t + 2.2)
            } else {
                peekS = null
                if (a != null && a.navLanes) acts[id] = a.copy(navLanes = false, rev = a.rev + 1)
                if (id.peek) acts.remove(id)
            }
            changedAny = true
        }

        // Compact notif expiration
        val n = acts[ActivityKind.NOTIF]
        if (n?.expiresAtSec != null && t > n.expiresAtSec && openK != ActivityKind.NOTIF) {
            acts.remove(ActivityKind.NOTIF)
            if (focusK == ActivityKind.NOTIF) focusK = null
            changedAny = true
        }

        // Auto-collapse expanded island (never auto-collapse pinned route window, ringing call, or alarm)
        val curOpen = openK
        if (curOpen != null && !st.navRoutePinned && s.autoCollapse > 0 && t - lastTouchedSec > s.autoCollapse &&
            curOpen != ActivityKind.INCOMING && curOpen != ActivityKind.ALARM
        ) {
            if (curOpen.peek) acts.remove(curOpen)
            openK = null
            changedAny = true
        }

        if (changedAny) {
            _ui.update { cur ->
                cur.copy(
                    activities = acts,
                    sampleStore = samples,
                    openKind = openK,
                    peek = peekS,
                    focus = focusK,
                    tickCounter = cur.tickCounter + 1
                )
            }
        }

        if (timerFinishedLen != null) {
            startActivity(ActivityKind.TIMERDONE) { it.copy(timerLen = timerFinishedLen!!) }
        }
    }

    private fun scheduleDismissAfter(kind: ActivityKind, expectedRev: Int, ms: Long) {
        viewModelScope.launch {
            delay(ms)
            if (_ui.value.activities[kind]?.rev == expectedRev) {
                dismissActivity(kind)
            }
        }
    }
}
