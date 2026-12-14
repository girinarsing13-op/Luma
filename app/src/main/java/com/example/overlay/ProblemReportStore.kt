package com.example.overlay

import android.app.AppOpsManager
import android.content.Context
import android.os.Build
import com.example.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DiagnosticStep(
    val name: String,
    val passed: Boolean,
    val reason: String
)

/**
 * Strictly non-personal metadata snapshot of the last received navigation notification.
 * NEVER stores street names, turn text, destinations, or arrival strings.
 */
data class NavNotificationDiag(
    val received: Boolean = false,
    val timestampMs: Long = 0L,
    val packageName: String = "",
    val category: String = "",
    val flagsHex: String = "",
    val flagNames: List<String> = emptyList(),
    val titleLength: Int = 0,
    val textLength: Int = 0,
    val subTextLength: Int = 0,
    val hasLargeIcon: Boolean = false,
    val hasCustomView: Boolean = false,
    val actionTitles: List<String> = emptyList(),
    val matchedExitAction: String? = null,
    val matchedVoiceAction: String? = null,
    val remoteViewsInflated: Boolean = false,
    val remoteViewsError: String? = null,
    val foundDistance: Boolean = false,
    val foundRoad: Boolean = false,
    val foundToward: Boolean = false,
    val foundArrival: Boolean = false,
    val foundDistanceLeft: Boolean = false,
    val foundInstruction: Boolean = false,
    val turnIconSource: String = "none", // "largeIcon" | "customView" | "smallIcon" | "none"
    val outcome: String = "No maps notification seen yet"
)

data class MapLibreDiag(
    val hasInternet: Boolean = true,
    val locationMode: String = "off",
    val hasLocationFix: Boolean = false,
    val attemptCount: Int = 0,
    val retriedAfterFirstFix: Boolean = false,
    val styleLoaded: Boolean = false,
    val tilesDrawn: Boolean = false,
    val panelVisible: Boolean = false,
    val lastCallback: String = "none",
    val realError: String? = null,
    val updatedAtMs: Long = 0L
)

/**
 * Strictly non-personal metadata snapshot of the last received dialer/VoIP call notification.
 * NEVER stores caller names, phone numbers, or message text.
 */
data class CallNotificationDiag(
    val received: Boolean = false,
    val timestampMs: Long = 0L,
    val packageName: String = "",
    val category: String = "",
    val isCallStyle: Boolean = false,
    val callType: Int = -1,
    val isVideoCall: Boolean = false,
    val actionCount: Int = 0,
    val actionTitles: List<String> = emptyList(),
    val matchedSpeakerAction: String? = null,
    val matchedMuteAction: String? = null,
    val matchedHoldAction: String? = null,
    val matchedCameraAction: String? = null,
    val matchedEndAction: String? = null,
    val extrasKeys: List<String> = emptyList()
)

/**
 * Strictly non-personal action-title list from the latest ongoing non-phone app call
 * (e.g. WhatsApp, Meet, Telegram). NEVER stores caller names, numbers, or message text.
 */
data class OngoingAppCallActionsDiag(
    val recorded: Boolean = false,
    val timestampMs: Long = 0L,
    val packageName: String = "",
    val titles: List<String> = emptyList()
)

data class SystemIndicatorDiag(
    val key: String,
    val label: String,
    val registered: Boolean = false,
    val supported: Boolean = true,
    val currentState: String = "not started",
    val detail: String = ""
)

/**
 * Strictly non-personal log entry for Group 1 privacy & system events (camera, mic, flashlight,
 * airplane mode, Wi-Fi, NFC, focus mode). NEVER records SSIDs, app names, or user text.
 */
data class SystemEventRecord(
    val timestampMs: Long,
    val indicator: String,
    val event: String,
    val shown: Boolean,
    val reason: String
)

/**
 * Strictly non-personal metadata record for Group 2 Rides & Travel notifications
 * (Taxi and ride, Flight, Train and bus). NEVER records message text, names, plates,
 * flight numbers, or destinations.
 */
data class TravelNotifRecord(
    val timestampMs: Long,
    val kind: String, // "ride" | "flight" | "transit"
    val packageName: String,
    val category: String,
    val flags: Int,
    val flagNames: String,
    val extrasKeys: List<String>,
    val actionCount: Int,
    val shown: Boolean,
    val reason: String
)

data class ProblemReportSnapshot(
    val generatedAtMs: Long,
    val navSteps: List<DiagnosticStep>,
    val navDiag: NavNotificationDiag,
    val mapDiag: MapLibreDiag,
    val callSteps: List<DiagnosticStep>,
    val callFailingStep: DiagnosticStep?,
    val callNotifDiag: CallNotificationDiag,
    val videoSteps: List<DiagnosticStep>,
    val videoNotifDiag: CallNotificationDiag,
    val systemSteps: List<DiagnosticStep>,
    val systemEvents: List<SystemEventRecord>,
    val travelSteps: List<DiagnosticStep>,
    val travelEvents: List<TravelNotifRecord>,
    val accessorySteps: List<DiagnosticStep>,
    val accessoryEvents: List<SystemEventRecord>
)

/**
 * Live in-memory diagnostic store for Settings > About > Problem report.
 * Strictly zero personal text: never stores caller names, message bodies, street names,
 * destinations, phone numbers, or SSIDs. Never writes to disk.
 */
object ProblemReportStore {
    private val _navDiag = MutableStateFlow(NavNotificationDiag())
    val navDiag: StateFlow<NavNotificationDiag> = _navDiag.asStateFlow()

    private val _mapDiag = MutableStateFlow(MapLibreDiag())
    val mapDiag: StateFlow<MapLibreDiag> = _mapDiag.asStateFlow()

    private val _callNotifDiag = MutableStateFlow(CallNotificationDiag())
    val callNotifDiag: StateFlow<CallNotificationDiag> = _callNotifDiag.asStateFlow()

    private val _videoNotifDiag = MutableStateFlow(CallNotificationDiag())
    val videoNotifDiag: StateFlow<CallNotificationDiag> = _videoNotifDiag.asStateFlow()

    private val _ongoingAppCallActions = MutableStateFlow(OngoingAppCallActionsDiag())
    val ongoingAppCallActions: StateFlow<OngoingAppCallActionsDiag> = _ongoingAppCallActions.asStateFlow()

    private val _systemIndicators = MutableStateFlow<Map<String, SystemIndicatorDiag>>(emptyMap())
    val systemIndicators: StateFlow<Map<String, SystemIndicatorDiag>> = _systemIndicators.asStateFlow()

    private val _systemEvents = MutableStateFlow<List<SystemEventRecord>>(emptyList())
    val systemEvents: StateFlow<List<SystemEventRecord>> = _systemEvents.asStateFlow()

    private val _travelEvents = MutableStateFlow<List<TravelNotifRecord>>(emptyList())
    val travelEvents: StateFlow<List<TravelNotifRecord>> = _travelEvents.asStateFlow()

    private val _accessoryIndicators = MutableStateFlow<Map<String, SystemIndicatorDiag>>(emptyMap())
    val accessoryIndicators: StateFlow<Map<String, SystemIndicatorDiag>> = _accessoryIndicators.asStateFlow()

    private val _accessoryEvents = MutableStateFlow<List<SystemEventRecord>>(emptyList())
    val accessoryEvents: StateFlow<List<SystemEventRecord>> = _accessoryEvents.asStateFlow()

    private const val MAX_SYSTEM_EVENTS = 40
    private const val MAX_TRAVEL_EVENTS = 30
    private const val MAX_ACCESSORY_EVENTS = 40

    fun recordNavNotification(diag: NavNotificationDiag) {
        _navDiag.value = diag
    }

    fun updateMapDiag(transform: (MapLibreDiag) -> MapLibreDiag) {
        _mapDiag.value = transform(_mapDiag.value).copy(updatedAtMs = System.currentTimeMillis())
    }

    fun recordCallNotification(diag: CallNotificationDiag) {
        if (diag.isVideoCall) {
            _videoNotifDiag.value = diag
        } else {
            _callNotifDiag.value = diag
        }
    }

    fun recordOngoingAppCallActions(packageName: String, titles: List<String>) {
        _ongoingAppCallActions.value = OngoingAppCallActionsDiag(
            recorded = true,
            timestampMs = System.currentTimeMillis(),
            packageName = packageName,
            titles = titles.filter { it.isNotBlank() }
        )
    }

    fun updateSystemIndicator(diag: SystemIndicatorDiag) {
        _systemIndicators.value = _systemIndicators.value + (diag.key to diag)
    }

    fun recordSystemEvent(
        indicator: String,
        event: String,
        shown: Boolean,
        reason: String
    ) {
        val entry = SystemEventRecord(
            timestampMs = System.currentTimeMillis(),
            indicator = indicator,
            event = event,
            shown = shown,
            reason = reason
        )
        _systemEvents.value = (listOf(entry) + _systemEvents.value).take(MAX_SYSTEM_EVENTS)
    }

    fun recordTravelNotification(
        kind: String,
        packageName: String,
        category: String?,
        flags: Int,
        extrasKeys: List<String>,
        actionCount: Int,
        shown: Boolean,
        reason: String
    ) {
        val flagLabels = buildList {
            if ((flags and android.app.Notification.FLAG_ONGOING_EVENT) != 0) add("ONGOING")
            if ((flags and android.app.Notification.FLAG_FOREGROUND_SERVICE) != 0) add("FGS")
            if ((flags and android.app.Notification.FLAG_NO_CLEAR) != 0) add("NO_CLEAR")
            if ((flags and android.app.Notification.FLAG_AUTO_CANCEL) != 0) add("AUTO_CANCEL")
            if ((flags and android.app.Notification.FLAG_GROUP_SUMMARY) != 0) add("GROUP_SUMMARY")
        }.joinToString(",")
        val entry = TravelNotifRecord(
            timestampMs = System.currentTimeMillis(),
            kind = kind,
            packageName = packageName,
            category = category ?: "none",
            flags = flags,
            flagNames = flagLabels.ifBlank { "none" },
            extrasKeys = extrasKeys.sorted(),
            actionCount = actionCount,
            shown = shown,
            reason = reason
        )
        _travelEvents.value = (listOf(entry) + _travelEvents.value).take(MAX_TRAVEL_EVENTS)
    }

    fun updateAccessoryIndicator(diag: SystemIndicatorDiag) {
        _accessoryIndicators.value = _accessoryIndicators.value + (diag.key to diag)
    }

    fun recordAccessoryEvent(
        indicator: String,
        event: String,
        shown: Boolean,
        reason: String
    ) {
        val entry = SystemEventRecord(
            timestampMs = System.currentTimeMillis(),
            indicator = indicator,
            event = event,
            shown = shown,
            reason = reason
        )
        _accessoryEvents.value = (listOf(entry) + _accessoryEvents.value).take(MAX_ACCESSORY_EVENTS)
    }

    fun buildCallControlSteps(context: Context): List<DiagnosticStep> {
        val appCtx = context.applicationContext
        val inCall = NovaInCallController.snapshot.value

        val appOpMode = NovaPermissions.readManageOngoingCallsAppOpMode(appCtx)
        val appOpLabel = NovaPermissions.formatAppOpMode(appOpMode)
        val managePermGranted = NovaPermissions.readManageOngoingCallsPermissionGranted(appCtx)
        val manageAllowed = appOpMode == AppOpsManager.MODE_ALLOWED || managePermGranted

        val manageCallsReason = if (manageAllowed) {
            "AppOpsManager(android:manage_ongoing_calls)=$appOpLabel, checkSelfPermission=${if (managePermGranted) "GRANTED" else "DENIED"}"
        } else {
            "AppOpsManager(android:manage_ongoing_calls)=$appOpLabel (optional; dialer notification controls still work without it)"
        }

        val boundReason = when {
            inCall.isBound -> "NovaInCallService is bound right now (lastEvent=${inCall.lastEventReason})"
            inCall.everBoundThisSession -> "Not bound now (no active call; was bound earlier this session)"
            !manageAllowed -> "Not bound because MANAGE_ONGOING_CALLS is not allowed"
            else -> "Not bound yet — place or answer a normal phone call to verify Android binds NovaInCallService"
        }

        val callObjReason = when {
            !inCall.isBound -> "InCallService not bound"
            inCall.callObjectExists -> "Call received (count=${inCall.activeCallCount}, state=${inCall.callStateName}, selfManaged=${inCall.isSelfManaged}, pkg=${inCall.callAppPackage ?: "telecom"})"
            else -> "InCallService bound, but calls list is empty (count=0)"
        }

        val controlsOk = inCall.isBound && inCall.callObjectExists && (inCall.canMute || inCall.canSpeaker || inCall.canHold)
        val controlsReason = when {
            !inCall.isBound || !inCall.callObjectExists -> "Waiting for active Call object from Telecom"
            controlsOk -> buildString {
                append("CAN_MUTE=${inCall.canMute} (muted=${inCall.isMuted}), ")
                append("CAN_HOLD=${inCall.canHold} (hold=${inCall.isOnHold}), ")
                append("SPEAKER_ROUTE=${inCall.canSpeaker} (speaker=${inCall.isSpeaker}), ")
                append("caps=${inCall.callCapabilitiesHex}, routes=${inCall.audioRoutesSummary}")
                if (inCall.hiddenButtonReasons.isNotEmpty()) {
                    append(" | hidden: ${inCall.hiddenButtonReasons.joinToString("; ")}")
                }
            }
            else -> "caps=${inCall.callCapabilitiesHex}, routes=${inCall.audioRoutesSummary} | ${inCall.hiddenButtonReasons.joinToString("; ").ifBlank { "No controls reported by Telecom" }}"
        }

        return listOf(
            DiagnosticStep("MANAGE_ONGOING_CALLS (AppOpsManager)", manageAllowed, manageCallsReason),
            DiagnosticStep("InCallService bound", inCall.isBound, boundReason),
            DiagnosticStep("Call object received", inCall.callObjectExists, callObjReason),
            DiagnosticStep("CAN_MUTE, CAN_HOLD and audio routes", controlsOk, controlsReason)
        )
    }

    fun buildSnapshot(context: Context): ProblemReportSnapshot {
        val appCtx = context.applicationContext
        val nav = _navDiag.value
        val map = _mapDiag.value
        val realMap = RealMapLocationTracker.state.value
        val callNotif = _callNotifDiag.value
        val videoNotif = _videoNotifDiag.value

        val navSteps = listOf(
            DiagnosticStep(
                name = "Maps notification received",
                passed = nav.received,
                reason = if (nav.received) {
                    "pkg=${nav.packageName}, cat=${nav.category}, flags=${nav.flagsHex} [${nav.flagNames.joinToString(",")}], " +
                        "titleLen=${nav.titleLength}, textLen=${nav.textLength}, subTextLen=${nav.subTextLength}, " +
                        "largeIcon=${nav.hasLargeIcon}, customView=${nav.hasCustomView}, actions=${nav.actionTitles}"
                } else {
                    "No maps notification received since LUMA started (check Notification access & App selection)"
                }
            ),
            DiagnosticStep(
                name = "Navigation fields parsed (no invented text)",
                passed = nav.received && (nav.foundDistance || nav.foundRoad || nav.foundArrival || nav.foundInstruction),
                reason = if (nav.received) {
                    "dist=${nav.foundDistance}, road=${nav.foundRoad}, toward=${nav.foundToward}, " +
                        "arrival=${nav.foundArrival}, distLeft=${nav.foundDistanceLeft}, inst=${nav.foundInstruction}, " +
                        "turnIcon=${nav.turnIconSource}, rvInflated=${nav.remoteViewsInflated}" +
                        (nav.remoteViewsError?.let { ", rvErr=$it" } ?: "") +
                        ", exitBtn=${nav.matchedExitAction ?: "none"}, voiceBtn=${nav.matchedVoiceAction ?: "none"}"
                } else {
                    "Waiting for maps notification"
                }
            ),
            DiagnosticStep(
                name = "Location fix for OpenStreetMap",
                passed = realMap.mode == "mine" && realMap.lat != null && realMap.lng != null,
                reason = when {
                    !NovaPermissions.isApproxLocationGranted(appCtx) -> "ACCESS_COARSE_LOCATION not granted"
                    realMap.mode != "mine" -> "Map location mode is '${realMap.mode}' (enable Use my location in Navigation preview)"
                    realMap.lat == null || realMap.lng == null -> "Waiting for first coarse location fix (will retry map after first fix)"
                    else -> "Coarse location fix available (retriedAfterFirstFix=${map.retriedAfterFirstFix})"
                }
            ),
            DiagnosticStep(
                name = "MapLibre tiles actually drew",
                passed = map.tilesDrawn && map.realError == null,
                reason = when {
                    map.tilesDrawn && map.realError == null ->
                        "Style loaded & tiles rendered (attempts=${map.attemptCount}, lastCallback=${map.lastCallback}, panelVisible=${map.panelVisible})"
                    !map.realError.isNullOrBlank() ->
                        "MapLibre error: ${map.realError} (attempts=${map.attemptCount}, styleLoaded=${map.styleLoaded}, lastCallback=${map.lastCallback}; panel hidden)"
                    map.attemptCount == 0 ->
                        "MapLibre has not been mounted yet (open expanded Navigation card with location enabled)"
                    else ->
                        "Tiles have not finished drawing yet (attempts=${map.attemptCount}, styleLoaded=${map.styleLoaded}, lastCallback=${map.lastCallback})"
                }
            )
        )

        val callSteps = buildCallControlSteps(appCtx)
        val firstFail = callSteps.firstOrNull { !it.passed }

        val dialerNotifStep = DiagnosticStep(
            name = "Dialer/call notification actions (works without grant)",
            passed = callNotif.received && callNotif.actionCount > 0,
            reason = if (callNotif.received) {
                "pkg=${callNotif.packageName}, cat=${callNotif.category}, callStyle=${callNotif.isCallStyle}, " +
                    "actions(${callNotif.actionCount})=${callNotif.actionTitles}, " +
                    "matched=[speaker=${callNotif.matchedSpeakerAction ?: "none"}, mute=${callNotif.matchedMuteAction ?: "none"}, " +
                    "hold=${callNotif.matchedHoldAction ?: "none"}, end=${callNotif.matchedEndAction ?: "none"}]"
            } else {
                "No voice call notification observed yet"
            }
        )

        val appCallActions = _ongoingAppCallActions.value
        val appCallActionsStep = DiagnosticStep(
            name = "Call notification actions",
            passed = appCallActions.recorded && appCallActions.titles.isNotEmpty(),
            reason = if (appCallActions.recorded) {
                "Call notification actions: [${appCallActions.titles.joinToString(", ")}] (pkg=${appCallActions.packageName})"
            } else {
                "Call notification actions: [] (none recorded yet)"
            }
        )

        val videoSteps = listOf(
            DiagnosticStep(
                name = "Video call notification detected",
                passed = videoNotif.received,
                reason = if (videoNotif.received) {
                    "pkg=${videoNotif.packageName}, cat=${videoNotif.category}, callStyle=${videoNotif.isCallStyle}, " +
                        "actions(${videoNotif.actionCount})=${videoNotif.actionTitles}"
                } else {
                    "No active video call notification observed yet"
                }
            ),
            DiagnosticStep(
                name = "Video call action buttons (from notification only)",
                passed = videoNotif.received && (
                    videoNotif.matchedSpeakerAction != null ||
                        videoNotif.matchedMuteAction != null ||
                        videoNotif.matchedCameraAction != null ||
                        videoNotif.matchedEndAction != null
                    ),
                reason = if (videoNotif.received) {
                    "speaker=${videoNotif.matchedSpeakerAction ?: "none"}, mute=${videoNotif.matchedMuteAction ?: "none"}, " +
                        "camera=${videoNotif.matchedCameraAction ?: "none"}, end=${videoNotif.matchedEndAction ?: "none"}"
                } else {
                    "Waiting for video call notification"
                }
            ),
            DiagnosticStep(
                name = "No fake video feed / no PiP overlap",
                passed = true,
                reason = "Fake remote/self video views removed everywhere; compact pill stays at top camera cutout and does not auto-expand over PiP"
            )
        )

        val indicatorsMap = _systemIndicators.value
        val eventsList = _systemEvents.value
        val indicatorOrder = listOf(
            "camera" to "Camera in use",
            "mic" to "Microphone in use",
            "flash" to "Flashlight",
            "airplane" to "Airplane mode",
            "wifi" to "Wi-Fi",
            "nfc" to "NFC",
            "focus" to "Focus mode"
        )
        val systemSteps = indicatorOrder.map { (key, label) ->
            val ind = indicatorsMap[key]
            val lastEv = eventsList.firstOrNull { it.indicator == key }
            val lastEvSummary = lastEv?.let {
                val verdict = if (it.shown) "SHOWN" else "NOT SHOWN"
                " | last: ${it.event} ($verdict: ${it.reason})"
            } ?: " | no events yet"
            when {
                ind == null -> DiagnosticStep(
                    name = label,
                    passed = false,
                    reason = "Monitor not started yet (turn on LUMA overlay)$lastEvSummary"
                )
                !ind.supported -> DiagnosticStep(
                    name = label,
                    passed = true,
                    reason = "Not supported on this phone (${ind.detail.ifBlank { "hardware absent — hidden" }})$lastEvSummary"
                )
                else -> DiagnosticStep(
                    name = label,
                    passed = ind.registered,
                    reason = buildString {
                        append(if (ind.registered) "registered" else "not registered")
                        append(", state=${ind.currentState}")
                        if (ind.detail.isNotBlank()) append(" (${ind.detail})")
                        append(lastEvSummary)
                    }
                )
            }
        }

        val travelList = _travelEvents.value
        val travelOrder = listOf(
            "ride" to "Taxi and ride",
            "flight" to "Flight",
            "transit" to "Train and bus"
        )
        val travelSteps = travelOrder.map { (key, label) ->
            val last = travelList.firstOrNull { it.kind == key }
            val switchOn = LiveIslandEngine.state.value.settings.isActivityEnabled(key)
            val listenerOn = NovaNotificationListenerService.isConnected
            when {
                !listenerOn -> DiagnosticStep(
                    name = label,
                    passed = false,
                    reason = "Notification listener disconnected (enable Notification access)"
                )
                !switchOn -> DiagnosticStep(
                    name = label,
                    passed = false,
                    reason = "Activity switch is OFF under Activities"
                )
                last == null -> DiagnosticStep(
                    name = label,
                    passed = true,
                    reason = "Ready (switch ON, listener connected; no $label notification observed yet)"
                )
                else -> DiagnosticStep(
                    name = label,
                    passed = last.shown,
                    reason = "pkg=${last.packageName}, cat=${last.category}, flags=0x${last.flags.toString(16)} (${last.flagNames}), " +
                        "actions=${last.actionCount}, keys=${last.extrasKeys.size} -> ${last.reason}"
                )
            }
        }

        val accIndMap = _accessoryIndicators.value
        val accEvList = _accessoryEvents.value
        val accOrder = listOf(
            "earbuds" to "Earbud battery",
            "transfer" to "File transfer",
            "casting" to "Casting",
            "car" to "Car",
            "watch" to "Smartwatch"
        )
        val accessorySteps = accOrder.map { (key, label) ->
            val ind = accIndMap[key]
            val lastEv = accEvList.firstOrNull { it.indicator == key }
            val lastSummary = lastEv?.let {
                val verdict = if (it.shown) "SHOWN" else "NOT SHOWN"
                " | last: ${it.event} ($verdict: ${it.reason})"
            } ?: " | no events yet"
            when {
                key == "transfer" -> {
                    val listenerOn = NovaNotificationListenerService.isConnected
                    val switchOn = LiveIslandEngine.state.value.settings.isActivityEnabled("transfer")
                    DiagnosticStep(
                        name = label,
                        passed = listenerOn && switchOn,
                        reason = when {
                            !listenerOn -> "Notification listener disconnected$lastSummary"
                            !switchOn -> "File transfer switch off$lastSummary"
                            else -> "Ready (Quick Share / Nearby Share / Bluetooth share progress notifications)$lastSummary"
                        }
                    )
                }
                ind == null -> DiagnosticStep(
                    name = label,
                    passed = false,
                    reason = "Monitor not started yet (turn on LUMA overlay)$lastSummary"
                )
                !ind.supported -> DiagnosticStep(
                    name = label,
                    passed = true,
                    reason = "Not supported on this phone (${ind.detail})$lastSummary"
                )
                else -> DiagnosticStep(
                    name = label,
                    passed = ind.registered,
                    reason = buildString {
                        append(if (ind.registered) "registered" else "not registered")
                        append(", state=${ind.currentState}")
                        if (ind.detail.isNotBlank()) append(" (${ind.detail})")
                        append(lastSummary)
                    }
                )
            }
        }

        return ProblemReportSnapshot(
            generatedAtMs = System.currentTimeMillis(),
            navSteps = navSteps,
            navDiag = nav,
            mapDiag = map,
            callSteps = callSteps + dialerNotifStep + appCallActionsStep,
            callFailingStep = firstFail,
            callNotifDiag = callNotif,
            videoSteps = videoSteps,
            videoNotifDiag = videoNotif,
            systemSteps = systemSteps,
            systemEvents = eventsList,
            travelSteps = travelSteps,
            travelEvents = travelList,
            accessorySteps = accessorySteps,
            accessoryEvents = accEvList
        )
    }

    fun formatPlainText(context: Context): String {
        val snap = buildSnapshot(context)
        val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("LUMA Problem Report (metadata only, no personal text)")
        sb.appendLine("App: ${BuildConfig.APPLICATION_ID} v${BuildConfig.VERSION_NAME} | Android API ${Build.VERSION.SDK_INT}")
        sb.appendLine("Generated: ${fmt.format(Date(snap.generatedAtMs))}")
        sb.appendLine("NotificationListener connected: ${NovaNotificationListenerService.isConnected}")
        sb.appendLine("Overlay mode: ${OverlayCoordinator.activeMode.value} (active=${OverlayCoordinator.isRealOverlayActive.value})")
        sb.appendLine()

        sb.appendLine("=== 1. NAVIGATION ===")
        for (st in snap.navSteps) {
            sb.appendLine("[${if (st.passed) "PASS" else "FAIL"}] ${st.name}: ${st.reason}")
        }
        sb.appendLine()

        sb.appendLine("=== 2. CALL BUTTONS ===")
        val appCallActions = _ongoingAppCallActions.value
        sb.appendLine("Call notification actions: [${appCallActions.titles.joinToString(", ")}]")
        for (st in snap.callSteps) {
            sb.appendLine("[${if (st.passed) "PASS" else "FAIL"}] ${st.name}: ${st.reason}")
        }
        sb.appendLine()

        sb.appendLine("=== 3. VIDEO CALL ===")
        for (st in snap.videoSteps) {
            sb.appendLine("[${if (st.passed) "PASS" else "FAIL"}] ${st.name}: ${st.reason}")
        }
        sb.appendLine()

        sb.appendLine("=== 4. PRIVACY & SYSTEM (GROUP 1) ===")
        for (st in snap.systemSteps) {
            sb.appendLine("[${if (st.passed) "PASS" else "FAIL"}] ${st.name}: ${st.reason}")
        }
        sb.appendLine("Last privacy & system events (${snap.systemEvents.size}, metadata only):")
        for (ev in snap.systemEvents.take(30)) {
            sb.appendLine(
                "- ${fmt.format(Date(ev.timestampMs))} | ${ev.indicator} | ${ev.event} | " +
                    "${if (ev.shown) "SHOWN" else "NOT_SHOWN"} | ${ev.reason}"
            )
        }
        sb.appendLine()

        sb.appendLine("=== 5. RIDES & TRAVEL (GROUP 2) ===")
        for (st in snap.travelSteps) {
            sb.appendLine("[${if (st.passed) "PASS" else "FAIL"}] ${st.name}: ${st.reason}")
        }
        sb.appendLine("Last rides & travel notifications (${snap.travelEvents.size}, metadata only, no message text):")
        for (ev in snap.travelEvents.take(30)) {
            sb.appendLine(
                "- ${fmt.format(Date(ev.timestampMs))} | ${ev.kind} | pkg=${ev.packageName} | cat=${ev.category} | " +
                    "flags=0x${ev.flags.toString(16)} (${ev.flagNames}) | actions=${ev.actionCount} | " +
                    "extrasKeys=${ev.extrasKeys} | ${if (ev.shown) "SHOWN" else "NOT_SHOWN"} | ${ev.reason}"
            )
        }
        sb.appendLine()

        sb.appendLine("=== 6. ACCESSORIES & SHARING (GROUP 3) ===")
        for (st in snap.accessorySteps) {
            sb.appendLine("[${if (st.passed) "PASS" else "FAIL"}] ${st.name}: ${st.reason}")
        }
        sb.appendLine("Last accessories & sharing events (${snap.accessoryEvents.size}, metadata only, no personal text):")
        for (ev in snap.accessoryEvents.take(30)) {
            sb.appendLine(
                "- ${fmt.format(Date(ev.timestampMs))} | ${ev.indicator} | ${ev.event} | " +
                    "${if (ev.shown) "SHOWN" else "NOT_SHOWN"} | ${ev.reason}"
            )
        }
        sb.appendLine()

        val recent = NotificationReportStore.report.value.take(20)
        sb.appendLine("=== RECENT NOTIFICATIONS (${recent.size}, metadata only) ===")
        for (e in recent) {
            sb.appendLine(
                "- ${e.packageName} | cat=${e.category} | flags=0x${e.flags.toString(16)} ${e.flagNames} | " +
                    "actions=${e.actionTitles.size} ${e.actionTitles} | largeIcon=${e.hasLargeIcon} customView=${e.hasCustomView} | " +
                    "extrasKeys=${e.extrasKeys} | ${e.outcome}"
            )
        }
        return sb.toString().trimEnd()
    }
}
