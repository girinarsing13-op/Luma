package com.example.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.OutcomeReceiver
import android.os.SystemClock
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.InCallService
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

data class RealInCallSnapshot(
    val isBound: Boolean = false,
    val everBoundThisSession: Boolean = false,
    val callObjectExists: Boolean = false,
    val activeCallCount: Int = 0,
    val callStateName: String = "NONE",
    val callCapabilitiesHex: String = "0x0",
    val audioRoutesSummary: String = "none",
    val lastEventReason: String = "none",
    val hasOngoingCall: Boolean = false,
    val hasRingingCall: Boolean = false,
    val isVideoCall: Boolean = false,
    val isSelfManaged: Boolean = false,
    val callAppPackage: String? = null,
    val callerDisplayName: String? = null,
    val connectTimeMillis: Long = 0L,
    val isMuted: Boolean = false,
    val isSpeaker: Boolean = false,
    val isOnHold: Boolean = false,
    val canMute: Boolean = false,
    val canSpeaker: Boolean = false,
    val canHold: Boolean = false,
    val canEnd: Boolean = false,
    val canAnswer: Boolean = false,
    val hiddenButtonReasons: List<String> = emptyList(),
    val diagnosticSummary: String = "Idle — Android binds InCallService automatically during a call when MANAGE_ONGOING_CALLS is allowed."
)

/**
 * Non-UI companion InCallService bound by Android Telecom during calls when
 * MANAGE_ONGOING_CALLS is allowed (without making Nova Island the default Phone app).
 *
 * Provides real Mute, Speaker, Hold, and End state + controls for managed carrier calls
 * and Telecom self-managed VoIP calls (when the VoIP app registers with Telecom).
 * Logs ONLY non-PII diagnostic metadata (never phone numbers or caller names).
 */
class NovaInCallService : InCallService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val trackedCalls = LinkedHashSet<Call>()

    @Volatile
    private var latestEndpoint: CallEndpoint? = null

    @Volatile
    private var latestAvailableEndpoints: List<CallEndpoint> = emptyList()

    @Volatile
    private var latestMutedFromCallback: Boolean? = null

    @Volatile
    private var lastMuteCallbackElapsedMs: Long = 0L

    @Volatile
    private var lastMuteToggleElapsedMs: Long = 0L

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            publishSnapshot("stateChanged:${formatCallState(state)}")
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) {
            publishSnapshot("detailsChanged")
        }

        override fun onCallDestroyed(call: Call) {
            trackedCalls.remove(call)
            publishSnapshot("callDestroyed")
        }
    }

    override fun onBind(intent: Intent?): IBinder? {
        LumaLog.d(TAG, "NovaInCallService onBind")
        NovaInCallController.attachService(this)
        publishSnapshot("onBind")
        return super.onBind(intent)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        LumaLog.d(TAG, "NovaInCallService onUnbind")
        mainHandler.removeCallbacksAndMessages(null)
        clearTrackedCalls()
        NovaInCallController.detachService(this, applicationContext)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        LumaLog.d(TAG, "NovaInCallService onDestroy")
        mainHandler.removeCallbacksAndMessages(null)
        clearTrackedCalls()
        NovaInCallController.detachService(this, applicationContext)
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        trackedCalls.add(call)
        try {
            call.registerCallback(callCallback)
        } catch (_: Throwable) {
        }
        publishSnapshot("onCallAdded")
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        try {
            call.unregisterCallback(callCallback)
        } catch (_: Throwable) {
        }
        trackedCalls.remove(call)
        publishSnapshot("onCallRemoved")
    }

    @Deprecated("Deprecated in API 34; kept for API 24-33 compatibility")
    @Suppress("DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        if (audioState != null) {
            latestMutedFromCallback = audioState.isMuted
            lastMuteCallbackElapsedMs = SystemClock.elapsedRealtime()
        }
        publishSnapshot("onCallAudioStateChanged")
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        super.onCallEndpointChanged(callEndpoint)
        latestEndpoint = callEndpoint
        publishSnapshot("onCallEndpointChanged:${formatEndpointType(callEndpoint.endpointType)}")
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) {
        super.onAvailableCallEndpointsChanged(availableEndpoints)
        latestAvailableEndpoints = availableEndpoints
        publishSnapshot("onAvailableEndpoints:${availableEndpoints.size}")
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onMuteStateChanged(isMuted: Boolean) {
        super.onMuteStateChanged(isMuted)
        latestMutedFromCallback = isMuted
        lastMuteCallbackElapsedMs = SystemClock.elapsedRealtime()
        publishSnapshot("onMuteStateChanged:$isMuted")
    }

    internal fun currentPrimaryCall(): Call? {
        val list = activeCallsSnapshot()
        return list.firstOrNull { readCallState(it) == Call.STATE_ACTIVE }
            ?: list.firstOrNull { readCallState(it) == Call.STATE_HOLDING }
            ?: list.firstOrNull { readCallState(it) == Call.STATE_DIALING || readCallState(it) == Call.STATE_CONNECTING }
            ?: list.firstOrNull { readCallState(it) == Call.STATE_RINGING }
            ?: list.firstOrNull()
    }

    internal fun currentRingingCall(): Call? =
        activeCallsSnapshot().firstOrNull { readCallState(it) == Call.STATE_RINGING }

    internal fun currentOngoingCall(): Call? {
        val list = activeCallsSnapshot()
        return list.firstOrNull { readCallState(it) == Call.STATE_ACTIVE }
            ?: list.firstOrNull { readCallState(it) == Call.STATE_HOLDING }
            ?: list.firstOrNull { readCallState(it) == Call.STATE_DIALING || readCallState(it) == Call.STATE_CONNECTING }
    }

    internal fun toggleMuteInternal(): Boolean {
        val mutedNow = readIsMuted()
        return try {
            lastMuteToggleElapsedMs = SystemClock.elapsedRealtime()
            setMuted(!mutedNow)
            LumaLog.d(TAG, "toggleMute requested -> ${!mutedNow} (waiting for real Telecom audio state read-back)")
            // Do NOT flip UI optimistically: read the real Telecom audio state back after the call completes
            mainHandler.postDelayed({ publishSnapshot("muteReadBack") }, 160L)
            true
        } catch (t: Throwable) {
            LumaLog.w(TAG, "toggleMute failed: ${t.javaClass.simpleName}")
            false
        }
    }

    internal fun toggleSpeakerInternal(): Boolean {
        val speakerNow = readIsSpeaker()
        val wantSpeaker = !speakerNow

        // Classic route request first: it is the one phones honour for normal calls.
        // The newer endpoint request below is sent too (same target) and its errors are ignored.
        val routeOk = try {
            @Suppress("DEPRECATION")
            setAudioRoute(if (wantSpeaker) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE)
            true
        } catch (_: Throwable) { false }
        mainHandler.postDelayed({ publishSnapshot("speakerReadBack2") }, 600L)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val eps = latestAvailableEndpoints
            val target = if (wantSpeaker) {
                eps.firstOrNull { it.endpointType == CallEndpoint.TYPE_SPEAKER }
            } else {
                eps.firstOrNull { it.endpointType == CallEndpoint.TYPE_BLUETOOTH }
                    ?: eps.firstOrNull { it.endpointType == CallEndpoint.TYPE_WIRED_HEADSET }
                    ?: eps.firstOrNull { it.endpointType == CallEndpoint.TYPE_EARPIECE }
                    ?: eps.firstOrNull { it.endpointType != CallEndpoint.TYPE_SPEAKER }
            }
            if (target != null) {
                return try {
                    requestCallEndpointChange(
                        target,
                        mainExecutor,
                        object : OutcomeReceiver<Void, CallEndpointException> {
                            override fun onResult(result: Void?) {
                                LumaLog.d(TAG, "requestCallEndpointChange ok type=${target.endpointType}")
                                publishSnapshot("endpointChangeOk")
                            }

                            override fun onError(error: CallEndpointException) {
                                LumaLog.w(TAG, "requestCallEndpointChange err code=${error.code}")
                                publishSnapshot("endpointChangeErr:${error.code}")
                            }
                        }
                    )
                    mainHandler.postDelayed({ publishSnapshot("speakerReadBack") }, 200L)
                    true
                } catch (t: Throwable) {
                    LumaLog.w(TAG, "requestCallEndpointChange threw: ${t.javaClass.simpleName}")
                    routeOk
                }
            }
        }

        return try {
            @Suppress("DEPRECATION")
            val route = if (wantSpeaker) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE
            @Suppress("DEPRECATION")
            setAudioRoute(route)
            LumaLog.d(TAG, "setAudioRoute -> $route")
            mainHandler.postDelayed({ publishSnapshot("speakerReadBack") }, 200L)
            true
        } catch (t: Throwable) {
            LumaLog.w(TAG, "setAudioRoute failed: ${t.javaClass.simpleName}")
            false
        }
    }

    internal fun toggleHoldInternal(): Boolean {
        val call = currentOngoingCall() ?: return false
        val st = readCallState(call)
        return try {
            if (st == Call.STATE_HOLDING) {
                call.unhold()
                LumaLog.d(TAG, "call.unhold()")
            } else {
                call.hold()
                LumaLog.d(TAG, "call.hold()")
            }
            mainHandler.postDelayed({ publishSnapshot("holdReadBack") }, 220L)
            true
        } catch (t: Throwable) {
            LumaLog.w(TAG, "toggleHold failed: ${t.javaClass.simpleName}")
            false
        }
    }

    internal fun endCallInternal(): Boolean {
        val call = currentOngoingCall() ?: currentRingingCall() ?: currentPrimaryCall() ?: return false
        return try {
            if (readCallState(call) == Call.STATE_RINGING) {
                call.reject(false, null)
            } else {
                call.disconnect()
            }
            LumaLog.d(TAG, "call disconnect/reject sent")
            true
        } catch (t: Throwable) {
            LumaLog.w(TAG, "endCall failed: ${t.javaClass.simpleName}")
            false
        }
    }

    internal fun answerCallInternal(): Boolean {
        val call = currentRingingCall() ?: return false
        return try {
            call.answer(VideoProfile.STATE_AUDIO_ONLY)
            LumaLog.d(TAG, "call.answer() sent")
            true
        } catch (t: Throwable) {
            LumaLog.w(TAG, "answerCall failed: ${t.javaClass.simpleName}")
            false
        }
    }

    private fun activeCallsSnapshot(): List<Call> {
        val combined = LinkedHashSet<Call>(trackedCalls)
        try {
            calls?.let { combined.addAll(it) }
        } catch (_: Throwable) {
        }
        return combined.filter {
            val st = readCallState(it)
            st != Call.STATE_DISCONNECTED && st != Call.STATE_DISCONNECTING
        }
    }

    private fun readCallState(call: Call): Int {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                call.details.state
            } else {
                @Suppress("DEPRECATION")
                call.state
            }
        } catch (_: Throwable) {
            Call.STATE_NEW
        }
    }

    private fun readIsMuted(): Boolean {
        // Prefer the freshest real callback after any toggle, otherwise read directly from callAudioState
        val cb = latestMutedFromCallback
        if (cb != null && lastMuteCallbackElapsedMs >= lastMuteToggleElapsedMs) {
            return cb
        }
        val fromAudioState = try {
            @Suppress("DEPRECATION")
            callAudioState?.isMuted
        } catch (_: Throwable) {
            null
        }
        return fromAudioState ?: cb ?: false
    }

    private fun readIsSpeaker(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val ep = latestEndpoint ?: try {
                currentCallEndpoint
            } catch (_: Throwable) {
                null
            }
            if (ep != null) {
                return ep.endpointType == CallEndpoint.TYPE_SPEAKER
            }
        }
        return try {
            @Suppress("DEPRECATION")
            callAudioState?.route == CallAudioState.ROUTE_SPEAKER
        } catch (_: Throwable) {
            false
        }
    }

    private fun readCanSpeaker(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (latestAvailableEndpoints.isNotEmpty()) {
                return latestAvailableEndpoints.any { it.endpointType == CallEndpoint.TYPE_SPEAKER }
            }
            val curEp = try {
                currentCallEndpoint
            } catch (_: Throwable) {
                null
            }
            if (curEp != null && curEp.endpointType == CallEndpoint.TYPE_SPEAKER) {
                return true
            }
        }
        return try {
            @Suppress("DEPRECATION")
            val mask = callAudioState?.supportedRouteMask ?: 0
            (mask and CallAudioState.ROUTE_SPEAKER) != 0
        } catch (_: Throwable) {
            false
        }
    }

    private fun buildAudioRoutesSummary(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val curEp = latestEndpoint ?: try {
                currentCallEndpoint
            } catch (_: Throwable) {
                null
            }
            if (latestAvailableEndpoints.isNotEmpty() || curEp != null) {
                val avail = latestAvailableEndpoints.map { formatEndpointType(it.endpointType) }.distinct()
                val curLabel = curEp?.let { formatEndpointType(it.endpointType) } ?: "unknown"
                return "current=$curLabel, available=${avail.ifEmpty { listOf("pending") }}"
            }
        }
        return try {
            @Suppress("DEPRECATION")
            val state = callAudioState ?: return "none"
            @Suppress("DEPRECATION")
            val mask = state.supportedRouteMask
            @Suppress("DEPRECATION")
            val route = state.route
            val routes = buildList {
                if ((mask and CallAudioState.ROUTE_EARPIECE) != 0) add("EARPIECE")
                if ((mask and CallAudioState.ROUTE_BLUETOOTH) != 0) add("BLUETOOTH")
                if ((mask and CallAudioState.ROUTE_WIRED_HEADSET) != 0) add("WIRED")
                if ((mask and CallAudioState.ROUTE_SPEAKER) != 0) add("SPEAKER")
            }
            val curName = when (route) {
                CallAudioState.ROUTE_EARPIECE -> "EARPIECE"
                CallAudioState.ROUTE_BLUETOOTH -> "BLUETOOTH"
                CallAudioState.ROUTE_WIRED_HEADSET -> "WIRED"
                CallAudioState.ROUTE_SPEAKER -> "SPEAKER"
                else -> "0x${Integer.toHexString(route)}"
            }
            "current=$curName, supported=$routes"
        } catch (_: Throwable) {
            "unavailable"
        }
    }

    private fun formatEndpointType(type: Int): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return type.toString()
        return when (type) {
            CallEndpoint.TYPE_EARPIECE -> "EARPIECE"
            CallEndpoint.TYPE_BLUETOOTH -> "BLUETOOTH"
            CallEndpoint.TYPE_WIRED_HEADSET -> "WIRED"
            CallEndpoint.TYPE_SPEAKER -> "SPEAKER"
            CallEndpoint.TYPE_STREAMING -> "STREAMING"
            else -> "TYPE_$type"
        }
    }

    private fun formatCallState(state: Int): String = when (state) {
        Call.STATE_NEW -> "NEW"
        Call.STATE_DIALING -> "DIALING"
        Call.STATE_RINGING -> "RINGING"
        Call.STATE_HOLDING -> "HOLDING"
        Call.STATE_ACTIVE -> "ACTIVE"
        Call.STATE_DISCONNECTED -> "DISCONNECTED"
        Call.STATE_CONNECTING -> "CONNECTING"
        Call.STATE_DISCONNECTING -> "DISCONNECTING"
        Call.STATE_SELECT_PHONE_ACCOUNT -> "SELECT_ACCOUNT"
        Call.STATE_SIMULATED_RINGING -> "SIMULATED_RINGING"
        Call.STATE_AUDIO_PROCESSING -> "AUDIO_PROCESSING"
        else -> "STATE_$state"
    }

    private fun clearTrackedCalls() {
        for (c in trackedCalls.toList()) {
            try {
                c.unregisterCallback(callCallback)
            } catch (_: Throwable) {
            }
        }
        trackedCalls.clear()
        latestEndpoint = null
        latestAvailableEndpoints = emptyList()
        latestMutedFromCallback = null
        lastMuteCallbackElapsedMs = 0L
        lastMuteToggleElapsedMs = 0L
    }

    internal fun publishSnapshot(reason: String) {
        val list = activeCallsSnapshot()
        val ongoing = currentOngoingCall()
        val ringing = currentRingingCall()
        val primary = ongoing ?: ringing ?: list.firstOrNull()
        val details = primary?.details

        val selfManaged = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && details != null) {
            details.hasProperty(Call.Details.PROPERTY_SELF_MANAGED)
        } else {
            false
        }
        val isEmergency = details?.hasProperty(Call.Details.PROPERTY_EMERGENCY_CALLBACK_MODE) == true
        val isVideo = try {
            details?.videoState?.let { VideoProfile.isVideo(it) } == true
        } catch (_: Throwable) {
            false
        }
        val callPkg = try {
            details?.accountHandle?.componentName?.packageName
        } catch (_: Throwable) {
            null
        }
        val displayName = try {
            val contact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                details?.contactDisplayName?.takeIf { it.isNotBlank() }
            } else null
            contact ?: details?.callerDisplayName?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
        val connectTime = try {
            ongoing?.details?.connectTimeMillis ?: 0L
        } catch (_: Throwable) {
            0L
        }

        val primaryState = primary?.let { readCallState(it) } ?: -1
        val primaryStateName = if (primary != null) formatCallState(primaryState) else "NONE"
        val ongoingState = ongoing?.let { readCallState(it) } ?: Call.STATE_NEW
        val isOnHold = ongoingState == Call.STATE_HOLDING
        val isMuted = readIsMuted()
        val isSpeaker = readIsSpeaker()

        val hiddenReasons = ArrayList<String>(4)
        val caps = ongoing?.details?.callCapabilities ?: primary?.details?.callCapabilities ?: 0
        val capsHex = "0x${Integer.toHexString(caps)}"
        val routesSummary = buildAudioRoutesSummary()

        val hasAudioState = try {
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                (latestEndpoint != null || latestAvailableEndpoints.isNotEmpty() || latestMutedFromCallback != null ||
                    try { currentCallEndpoint != null } catch (_: Throwable) { false })) ||
                (@Suppress("DEPRECATION") callAudioState != null)
        } catch (_: Throwable) {
            false
        }

        val hasMuteCap = (caps and Call.Details.CAPABILITY_MUTE) != 0
        val canMute = if (ongoing == null) {
            false
        } else if (hasMuteCap) {
            true
        } else if (!selfManaged && hasAudioState && !isEmergency) {
            // Some carrier VoLTE calls omit CAPABILITY_MUTE while dialing even though Telecom setMuted() works
            true
        } else {
            hiddenReasons.add("Mute hidden: Call.Details lacks CAPABILITY_MUTE (caps=$capsHex, selfManaged=$selfManaged, pkg=${callPkg ?: "telecom"})")
            false
        }

        val canSpeaker = if (ongoing == null) {
            false
        } else if (readCanSpeaker()) {
            true
        } else {
            hiddenReasons.add("Speaker hidden: speaker audio route not reported by Telecom ($routesSummary, selfManaged=$selfManaged)")
            false
        }

        val supportsHoldCap = (caps and Call.Details.CAPABILITY_HOLD) != 0 ||
            (caps and Call.Details.CAPABILITY_SUPPORT_HOLD) != 0
        val canHold = if (ongoing == null) {
            false
        } else if (supportsHoldCap && (ongoingState == Call.STATE_ACTIVE || ongoingState == Call.STATE_HOLDING)) {
            true
        } else {
            val detailWhy = if (!supportsHoldCap) "Call.Details lacks CAPABILITY_HOLD (caps=$capsHex)" else "call state=${formatCallState(ongoingState)}"
            hiddenReasons.add("Hold hidden: $detailWhy (selfManaged=$selfManaged, pkg=${callPkg ?: "telecom"})")
            false
        }

        val canEnd = ongoing != null || ringing != null
        val canAnswer = ringing != null

        val callKindDesc = when {
            primary == null -> "Bound (no active calls)"
            selfManaged -> "Bound · self-managed call (${callPkg ?: "VoIP"})"
            else -> "Bound · normal carrier call (${callPkg ?: "Telecom"})"
        }
        val btnSummary = if (ongoing != null) {
            "Mute=$canMute, Speaker=$canSpeaker, Hold=$canHold, End=$canEnd"
        } else if (ringing != null) {
            "Ringing · Answer=$canAnswer, Decline=$canEnd"
        } else {
            "Waiting for call"
        }
        val diag = buildString {
            append(callKindDesc)
            append(" · ")
            append(btnSummary)
            if (hiddenReasons.isNotEmpty()) {
                append(" · ")
                append(hiddenReasons.joinToString("; "))
            }
        }

        LumaLog.d(
            TAG,
            "snapshot[$reason] bound=true calls=${list.size} state=$primaryStateName video=$isVideo ongoing=${ongoing != null} ringing=${ringing != null} " +
                "selfManaged=$selfManaged pkg=${callPkg ?: "none"} caps=$capsHex routes=[$routesSummary] " +
                "muted=$isMuted spk=$isSpeaker hold=$isOnHold can=[mute=$canMute,spk=$canSpeaker,hold=$canHold,end=$canEnd] " +
                if (hiddenReasons.isNotEmpty()) "hidden=${hiddenReasons.joinToString(" | ")}" else ""
        )

        val snap = RealInCallSnapshot(
            isBound = true,
            everBoundThisSession = true,
            callObjectExists = primary != null,
            activeCallCount = list.size,
            callStateName = primaryStateName,
            callCapabilitiesHex = capsHex,
            audioRoutesSummary = routesSummary,
            lastEventReason = reason,
            hasOngoingCall = ongoing != null,
            hasRingingCall = ringing != null,
            isVideoCall = isVideo,
            isSelfManaged = selfManaged,
            callAppPackage = callPkg,
            callerDisplayName = displayName,
            connectTimeMillis = connectTime,
            isMuted = isMuted,
            isSpeaker = isSpeaker,
            isOnHold = isOnHold,
            canMute = canMute,
            canSpeaker = canSpeaker,
            canHold = canHold,
            canEnd = canEnd,
            canAnswer = canAnswer,
            hiddenButtonReasons = hiddenReasons,
            diagnosticSummary = diag
        )
        NovaInCallController.updateSnapshot(applicationContext, snap)
    }

    companion object {
        private const val TAG = "NovaCallCtrl"
    }
}

object NovaInCallController {
    private const val TAG = "NovaCallCtrl"

    private val _snapshot = MutableStateFlow(RealInCallSnapshot())
    val snapshot: StateFlow<RealInCallSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var serviceRef: WeakReference<NovaInCallService>? = null

    fun attachService(service: NovaInCallService) {
        serviceRef = WeakReference(service)
    }

    fun detachService(service: NovaInCallService, appCtx: Context) {
        if (serviceRef?.get() === service) {
            serviceRef = null
        }
        val prevEverBound = _snapshot.value.everBoundThisSession
        val prevDiag = if (prevEverBound) {
            "Unbound after call ended (was bound earlier in this session)."
        } else {
            "Idle — Android binds InCallService automatically during a call when MANAGE_ONGOING_CALLS is allowed."
        }
        val cleared = RealInCallSnapshot(
            isBound = false,
            everBoundThisSession = prevEverBound,
            diagnosticSummary = prevDiag
        )
        _snapshot.value = cleared
        LiveIslandEngine.syncOngoingCallFromInCallService(appCtx, cleared)
    }

    fun updateSnapshot(appCtx: Context, snap: RealInCallSnapshot) {
        _snapshot.value = snap
        LiveIslandEngine.syncOngoingCallFromInCallService(appCtx, snap)
    }

    fun toggleMute(): Boolean = serviceRef?.get()?.toggleMuteInternal() == true

    fun toggleSpeaker(): Boolean = serviceRef?.get()?.toggleSpeakerInternal() == true

    fun toggleHold(): Boolean = serviceRef?.get()?.toggleHoldInternal() == true

    fun endCall(): Boolean = serviceRef?.get()?.endCallInternal() == true

    fun answerCall(): Boolean = serviceRef?.get()?.answerCallInternal() == true

    @SuppressLint("MissingPermission")
    fun openInCallScreen(context: Context): Boolean {
        return try {
            val tm = context.applicationContext.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                ?: return false
            tm.showInCallScreen(false)
            true
        } catch (t: Throwable) {
            LumaLog.w(TAG, "showInCallScreen failed: ${t.javaClass.simpleName}")
            false
        }
    }

    fun recordNotificationOnlyCallDiagnostic(
        pkg: String,
        manageCallsGranted: Boolean,
        hasMuteNotifAction: Boolean,
        hasSpeakerNotifAction: Boolean,
        actionCount: Int
    ) {
        val cur = _snapshot.value
        if (cur.isBound && cur.hasOngoingCall) return
        val whyNotBound = if (!manageCallsGranted) {
            "MANAGE_ONGOING_CALLS is not granted"
        } else {
            "Android Telecom did not bind NovaInCallService for $pkg (common for VoIP apps that do not expose Telecom self-managed calls)"
        }
        val hidden = buildList {
            if (!hasMuteNotifAction) add("Mute hidden ($whyNotBound; no Mute notification action)")
            if (!hasSpeakerNotifAction) add("Speaker hidden ($whyNotBound; no Speaker notification action)")
            add("Hold hidden ($whyNotBound)")
        }
        val msg = "Notification-only call ($pkg, actions=$actionCount): ${hidden.joinToString("; ")}"
        LumaLog.d(TAG, msg)
        _snapshot.value = cur.copy(
            hiddenButtonReasons = hidden,
            diagnosticSummary = msg
        )
    }
}
