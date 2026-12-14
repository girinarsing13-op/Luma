package com.example.overlay

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.model.ActivityKind
import com.example.model.NovaSettings
import com.example.state.ActivityData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Monitors Group 1 privacy & system indicators using public Android APIs ONLY and ZERO new permissions:
 * 1. Camera in use: CameraManager.AvailabilityCallback (no CAMERA permission)
 * 2. Microphone in use: AudioManager.registerAudioRecordingCallback (no RECORD_AUDIO permission; never records)
 * 3. Flashlight: CameraManager.TorchCallback (+ setTorchMode only if flash hardware & access allow)
 * 4. Airplane mode: Intent.ACTION_AIRPLANE_MODE_CHANGED
 * 6. NFC: NfcAdapter.ACTION_ADAPTER_STATE_CHANGED (hidden/disabled if device has no NFC hardware)
 * 7. Focus mode: NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED (read-only; never modifies DND)
 *
 * (5. Wi-Fi is monitored in NetworkAndHotspotMonitor using WifiManager.WIFI_STATE_CHANGED_ACTION
 *  and ConnectivityManager.registerNetworkCallback(TRANSPORT_WIFI).)
 *
 * Rules:
 * - No repeated pop-ups for quick flicker (ignores changes/pop-ups within 2,000 ms of the last one).
 * - Camera & microphone dots stay while in use and disappear cleanly when stopped.
 * - Every event is logged to ProblemReportStore with zero personal text, even when not shown.
 */
object PrivacyAndSystemMonitor {
    private const val TAG = "NovaPrivSys"
    private const val FLICKER_WINDOW_MS = 2_000L
    private const val STARTUP_GRACE_MS = 1_400L
    private const val STOP_SETTLE_MS = 350L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var appContext: Context? = null
    private var started = false
    private var startedAtElapsedMs = 0L

    // Camera in use
    private var cameraManager: CameraManager? = null
    private var cameraCallbackRegistered = false
    private val inUseCameraIds = LinkedHashSet<String>()
    private var cameraActiveNow = false
    private var cameraDismissedThisSession = false
    private var cameraStopJob: Job? = null
    private var lastCameraPopupMs = 0L

    // Microphone in use
    private var audioManager: AudioManager? = null
    private var micCallbackRegistered = false
    private var micActiveNow = false
    private var micDismissedThisSession = false
    private var micStopJob: Job? = null
    private var lastMicPopupMs = 0L

    // Flashlight
    private var torchCallbackRegistered = false
    private val activeTorchCameraIds = LinkedHashSet<String>()
    private var torchActiveNow = false
    private var torchDismissedThisSession = false
    private var torchTurnOffUnsupported = false
    private var torchTurnOffError: String? = null
    private var lastTorchPopupMs = 0L

    // Airplane / NFC / Focus broadcast receiver
    private var receiverRegistered = false
    private var nfcSupported = false
    private var lastAirplaneOn: Boolean? = null
    private var lastAirplaneEventMs = 0L
    private var lastNfcOn: Boolean? = null
    private var lastNfcEventMs = 0L
    private var lastFocusOn: Boolean? = null
    private var lastFocusFilterName: String = "unknown"
    private var lastFocusEventMs = 0L

    fun hasNfcHardware(context: Context): Boolean {
        val ctx = context.applicationContext
        return try {
            NfcAdapter.getDefaultAdapter(ctx) != null ||
                ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC)
        } catch (_: Throwable) {
            false
        }
    }

    fun hasCameraFlashFeature(context: Context): Boolean {
        return try {
            context.applicationContext.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)
        } catch (_: Throwable) {
            false
        }
    }

    private val cameraAvailabilityCallback = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(cameraId: String) {
            scope.launch {
                val wasEmpty = inUseCameraIds.isEmpty()
                inUseCameraIds.add(cameraId)
                cameraStopJob?.cancel()
                cameraStopJob = null

                val nowMs = SystemClock.elapsedRealtime()
                if (wasEmpty) {
                    cameraActiveNow = true
                    cameraDismissedThisSession = false
                }
                updateCameraIndicatorDiag()

                val st = LiveIslandEngine.state.value
                val enabled = st.settings.enabled && st.settings.isActivityEnabled("camera")
                if (!enabled) {
                    ProblemReportStore.recordSystemEvent(
                        indicator = "camera",
                        event = "cameraId=$cameraId unavailable (inUse=${inUseCameraIds.size})",
                        shown = false,
                        reason = if (!st.settings.enabled) "LUMA off" else "Camera in use switch off"
                    )
                    return@launch
                }
                if (cameraDismissedThisSession) {
                    ProblemReportStore.recordSystemEvent(
                        indicator = "camera",
                        event = "cameraId=$cameraId unavailable (inUse=${inUseCameraIds.size})",
                        shown = false,
                        reason = "Hidden by user for current camera session"
                    )
                    return@launch
                }

                val inStartup = inStartupGrace()
                val withinFlicker = (nowMs - lastCameraPopupMs) < FLICKER_WINDOW_MS
                val shouldPeek = wasEmpty && !inStartup && !withinFlicker
                if (shouldPeek) lastCameraPopupMs = nowMs

                LiveIslandEngine.upsertActivity(
                    kind = ActivityKind.CAMERA,
                    sourceKey = "system:camera",
                    data = ActivityData(sysOn = true),
                    triggerPeek = shouldPeek,
                    quiet = !shouldPeek
                )
                ProblemReportStore.recordSystemEvent(
                    indicator = "camera",
                    event = "cameraId=$cameraId unavailable (inUse=${inUseCameraIds.size})",
                    shown = true,
                    reason = when {
                        shouldPeek -> "Green dot pill + pop-up shown"
                        inStartup -> "Green dot pill shown quietly (startup)"
                        withinFlicker -> "Green dot pill kept; pop-up suppressed (<2s flicker)"
                        else -> "Green dot pill updated (camera already active)"
                    }
                )
            }
        }

        override fun onCameraAvailable(cameraId: String) {
            scope.launch {
                val removed = inUseCameraIds.remove(cameraId)
                updateCameraIndicatorDiag()
                if (!removed) {
                    // Initial registration fires onCameraAvailable for every idle camera; avoid spamming log during startup
                    if (!inStartupGrace()) {
                        ProblemReportStore.recordSystemEvent(
                            indicator = "camera",
                            event = "cameraId=$cameraId available (idle)",
                            shown = false,
                            reason = "Camera was not tracked as active"
                        )
                    }
                    return@launch
                }
                if (inUseCameraIds.isNotEmpty()) {
                    ProblemReportStore.recordSystemEvent(
                        indicator = "camera",
                        event = "cameraId=$cameraId available (remaining=${inUseCameraIds.size})",
                        shown = true,
                        reason = "Another camera still in use; keeping green dot"
                    )
                    return@launch
                }

                cameraStopJob?.cancel()
                cameraStopJob = scope.launch {
                    delay(STOP_SETTLE_MS)
                    if (inUseCameraIds.isEmpty()) {
                        cameraActiveNow = false
                        cameraDismissedThisSession = false
                        LiveIslandEngine.removeBySource(ActivityKind.CAMERA, "system:camera")
                        updateCameraIndicatorDiag()
                        ProblemReportStore.recordSystemEvent(
                            indicator = "camera",
                            event = "all cameras available",
                            shown = false,
                            reason = "Camera stopped — removed green dot pill"
                        )
                    }
                }
            }
        }
    }

    private val audioRecordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
            scope.launch {
                handleRecordingConfigs(configs.orEmpty(), initialSeed = false)
            }
        }
    }

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            scope.launch {
                val ctx = appContext
                if (enabled) {
                    val wasEmpty = activeTorchCameraIds.isEmpty()
                    activeTorchCameraIds.add(cameraId)
                    torchActiveNow = true
                    if (wasEmpty) {
                        torchDismissedThisSession = false
                    }
                    val canTurnOff = ctx != null && canTurnOffTorch(ctx, cameraId)
                    updateTorchIndicatorDiag(ctx)

                    val st = LiveIslandEngine.state.value
                    val switchOn = st.settings.enabled && st.settings.isActivityEnabled("flash")
                    if (!switchOn) {
                        ProblemReportStore.recordSystemEvent(
                            indicator = "flash",
                            event = "cameraId=$cameraId torch=ON",
                            shown = false,
                            reason = if (!st.settings.enabled) "LUMA off" else "Flashlight switch off"
                        )
                        return@launch
                    }
                    if (torchDismissedThisSession) {
                        ProblemReportStore.recordSystemEvent(
                            indicator = "flash",
                            event = "cameraId=$cameraId torch=ON",
                            shown = false,
                            reason = "Hidden by user for current flashlight session"
                        )
                        return@launch
                    }

                    val nowMs = SystemClock.elapsedRealtime()
                    val inStartup = inStartupGrace()
                    val withinFlicker = (nowMs - lastTorchPopupMs) < FLICKER_WINDOW_MS
                    val shouldPeek = wasEmpty && !inStartup && !withinFlicker
                    if (shouldPeek) lastTorchPopupMs = nowMs

                    LiveIslandEngine.upsertActivity(
                        kind = ActivityKind.TORCH,
                        sourceKey = "system:torch",
                        data = torchData(ctx, cameraId, canTurnOff),
                        triggerPeek = shouldPeek,
                        quiet = !shouldPeek
                    )
                    ProblemReportStore.recordSystemEvent(
                        indicator = "flash",
                        event = "cameraId=$cameraId torch=ON (canTurnOff=$canTurnOff)",
                        shown = true,
                        reason = when {
                            shouldPeek -> "Flashlight pill + pop-up shown"
                            inStartup -> "Flashlight pill shown quietly (startup)"
                            withinFlicker -> "Flashlight pill shown; pop-up suppressed (<2s flicker)"
                            else -> "Flashlight pill updated"
                        }
                    )
                } else {
                    val wasActive = activeTorchCameraIds.remove(cameraId)
                    if (activeTorchCameraIds.isEmpty()) {
                        torchActiveNow = false
                        torchDismissedThisSession = false
                        val curDone = LiveIslandEngine.state.value.activities[ActivityKind.TORCH]?.done
                        if (curDone == null) {
                            LiveIslandEngine.removeBySource(ActivityKind.TORCH, "system:torch")
                        }
                    }
                    updateTorchIndicatorDiag(ctx)
                    if (wasActive) {
                        ProblemReportStore.recordSystemEvent(
                            indicator = "flash",
                            event = "cameraId=$cameraId torch=OFF",
                            shown = false,
                            reason = "Flashlight turned off — pill removed"
                        )
                    }
                }
            }
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            scope.launch {
                val removed = activeTorchCameraIds.remove(cameraId)
                if (activeTorchCameraIds.isEmpty()) {
                    torchActiveNow = false
                    torchDismissedThisSession = false
                    LiveIslandEngine.removeBySource(ActivityKind.TORCH, "system:torch")
                }
                updateTorchIndicatorDiag(appContext)
                if (removed) {
                    ProblemReportStore.recordSystemEvent(
                        indicator = "flash",
                        event = "cameraId=$cameraId torch unavailable",
                        shown = false,
                        reason = "Torch unavailable (camera busy) — pill removed"
                    )
                }
            }
        }
    }

    private val systemBroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val sticky = isInitialStickyBroadcast
            when (intent.action) {
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                    val on = if (intent.hasExtra("state")) {
                        intent.getBooleanExtra("state", false)
                    } else {
                        readAirplaneModeOn(context)
                    }
                    scope.launch { handleAirplaneChanged(on, sticky) }
                }
                NfcAdapter.ACTION_ADAPTER_STATE_CHANGED -> {
                    val nfcState = intent.getIntExtra(NfcAdapter.EXTRA_ADAPTER_STATE, -1)
                    scope.launch { handleNfcStateChanged(nfcState, sticky) }
                }
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> {
                    scope.launch { handleFocusChanged(context, sticky) }
                }
            }
        }
    }

    fun start(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (started) return
        started = true
        startedAtElapsedMs = SystemClock.elapsedRealtime()

        // 1 & 3. CameraManager callbacks (Availability + Torch) — zero CAMERA permission required
        val cm = try {
            ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        } catch (_: Throwable) {
            null
        }
        cameraManager = cm
        if (cm != null) {
            try {
                cm.registerAvailabilityCallback(cameraAvailabilityCallback, mainHandler)
                cameraCallbackRegistered = true
            } catch (t: Throwable) {
                cameraCallbackRegistered = false
                LumaLog.w(TAG, "registerAvailabilityCallback failed: ${t.javaClass.simpleName}")
            }
            try {
                cm.registerTorchCallback(torchCallback, mainHandler)
                torchCallbackRegistered = true
            } catch (t: Throwable) {
                torchCallbackRegistered = false
                LumaLog.w(TAG, "registerTorchCallback failed: ${t.javaClass.simpleName}")
            }
        }
        updateCameraIndicatorDiag()
        updateTorchIndicatorDiag(ctx)

        // 2. AudioManager AudioRecordingCallback — zero RECORD_AUDIO permission required; never records
        val am = try {
            ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        } catch (_: Throwable) {
            null
        }
        audioManager = am
        if (am != null) {
            try {
                am.registerAudioRecordingCallback(audioRecordingCallback, mainHandler)
                micCallbackRegistered = true
                val initialConfigs = try {
                    am.activeRecordingConfigurations
                } catch (_: Throwable) {
                    emptyList()
                }
                handleRecordingConfigs(initialConfigs, initialSeed = true)
            } catch (t: Throwable) {
                micCallbackRegistered = false
                LumaLog.w(TAG, "registerAudioRecordingCallback failed: ${t.javaClass.simpleName}")
            }
        }
        updateMicIndicatorDiag()

        // 4, 6, 7. Airplane mode, NFC (if hardware present), Focus mode (DND)
        nfcSupported = hasNfcHardware(ctx)
        lastAirplaneOn = readAirplaneModeOn(ctx)
        lastNfcOn = if (nfcSupported) readNfcEnabled(ctx) else null
        val initFocus = readFocusState(ctx)
        lastFocusOn = initFocus?.first
        lastFocusFilterName = initFocus?.second ?: "unknown"

        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
                addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
                if (nfcSupported) {
                    addAction(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED)
                }
            }
            try {
                ContextCompat.registerReceiver(ctx, systemBroadcastReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
                receiverRegistered = true
            } catch (t: Throwable) {
                receiverRegistered = false
                LumaLog.w(TAG, "registerReceiver(system) failed: ${t.javaClass.simpleName}")
            }
        }

        updateAirplaneIndicatorDiag()
        updateNfcIndicatorDiag()
        updateFocusIndicatorDiag()
    }

    fun stop() {
        started = false
        cameraStopJob?.cancel()
        cameraStopJob = null
        micStopJob?.cancel()
        micStopJob = null

        val cm = cameraManager
        if (cm != null) {
            if (cameraCallbackRegistered) {
                try {
                    cm.unregisterAvailabilityCallback(cameraAvailabilityCallback)
                } catch (_: Throwable) {
                }
                cameraCallbackRegistered = false
            }
            if (torchCallbackRegistered) {
                try {
                    cm.unregisterTorchCallback(torchCallback)
                } catch (_: Throwable) {
                }
                torchCallbackRegistered = false
            }
        }

        val am = audioManager
        if (am != null && micCallbackRegistered) {
            try {
                am.unregisterAudioRecordingCallback(audioRecordingCallback)
            } catch (_: Throwable) {
            }
            micCallbackRegistered = false
        }

        val ctx = appContext
        if (receiverRegistered && ctx != null) {
            try {
                ctx.unregisterReceiver(systemBroadcastReceiver)
            } catch (_: Throwable) {
            }
            receiverRegistered = false
        }

        inUseCameraIds.clear()
        activeTorchCameraIds.clear()
        cameraActiveNow = false
        cameraDismissedThisSession = false
        micActiveNow = false
        micDismissedThisSession = false
        torchActiveNow = false
        torchDismissedThisSession = false
        lastAirplaneOn = null
        lastNfcOn = null
        lastFocusOn = null
    }

    fun onUserDismissed(kind: ActivityKind) {
        when (kind) {
            ActivityKind.CAMERA -> cameraDismissedThisSession = true
            ActivityKind.MIC -> micDismissedThisSession = true
            ActivityKind.TORCH -> torchDismissedThisSession = true
            else -> Unit
        }
    }

    fun onSettingsUpdated(settings: NovaSettings) {
        if (!started || !settings.enabled) return
        val ctx = appContext ?: return
        if (cameraActiveNow && !cameraDismissedThisSession && settings.isActivityEnabled("camera")) {
            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.CAMERA,
                sourceKey = "system:camera",
                data = ActivityData(sysOn = true),
                triggerPeek = false,
                quiet = true
            )
        }
        if (micActiveNow && !micDismissedThisSession && settings.isActivityEnabled("mic")) {
            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.MIC,
                sourceKey = "system:mic",
                data = ActivityData(sysOn = true),
                triggerPeek = false,
                quiet = true
            )
        }
        if (torchActiveNow && !torchDismissedThisSession && settings.isActivityEnabled("flash")) {
            val camId = activeTorchCameraIds.firstOrNull()
            val canTurnOff = camId != null && canTurnOffTorch(ctx, camId)
            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.TORCH,
                sourceKey = "system:torch",
                data = torchData(ctx, camId, canTurnOff),
                triggerPeek = false,
                quiet = true
            )
        }
    }

    /**
     * Calls CameraManager.setTorchMode(cameraId, false) ONLY if this phone has camera flash hardware
     * and the OS allows Nova to turn the torch off. If the OS refuses, records the real error and
     * hides the turn-off button immediately.
     */
    fun turnOffTorch(context: Context): Boolean {
        val ctx = context.applicationContext
        val cm = cameraManager ?: (ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager)
        val cameraId = activeTorchCameraIds.firstOrNull()
        if (cm == null || cameraId == null || !hasCameraFlashFeature(ctx) || torchTurnOffUnsupported) {
            val reason = when {
                !hasCameraFlashFeature(ctx) -> "Device lacks FEATURE_CAMERA_FLASH"
                cameraId == null -> "No active torch cameraId tracked"
                torchTurnOffUnsupported -> torchTurnOffError ?: "setTorchMode unsupported"
                else -> "CameraManager unavailable"
            }
            ProblemReportStore.recordSystemEvent(
                indicator = "flash",
                event = "turnOffTorch tapped",
                shown = false,
                reason = "Cannot turn off: $reason"
            )
            updateTorchButtonHidden()
            return false
        }
        return try {
            cm.setTorchMode(cameraId, false)
            ProblemReportStore.recordSystemEvent(
                indicator = "flash",
                event = "setTorchMode($cameraId, false)",
                shown = true,
                reason = "Torch turned off via CameraManager.setTorchMode"
            )
            true
        } catch (t: Throwable) {
            val err = "${t.javaClass.simpleName}: ${t.message ?: "denied"}"
            torchTurnOffUnsupported = true
            torchTurnOffError = err
            updateTorchIndicatorDiag(ctx)
            updateTorchButtonHidden()
            ProblemReportStore.recordSystemEvent(
                indicator = "flash",
                event = "setTorchMode($cameraId, false) failed",
                shown = false,
                reason = "Hiding turn-off button ($err)"
            )
            false
        }
    }

    /** Torch brightness steps (Android 13+ only). 0 or 1 means the phone has no adjustable torch. */
    private fun torchMaxStrength(context: Context, cameraId: String): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return 0
        val cm = cameraManager ?: (context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager) ?: return 0
        return try {
            cm.getCameraCharacteristics(cameraId).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 0
        } catch (_: Throwable) {
            0
        }
    }

    private fun torchData(ctx: Context?, cameraId: String?, canTurnOff: Boolean): ActivityData {
        val max = if (ctx != null && cameraId != null) torchMaxStrength(ctx, cameraId) else 0
        var level = 0
        if (max > 1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && cameraId != null) {
            level = try {
                (cameraManager ?: (ctx?.getSystemService(Context.CAMERA_SERVICE) as? CameraManager))
                    ?.getTorchStrengthLevel(cameraId) ?: max
            } catch (_: Throwable) {
                max
            }
        }
        return ActivityData(sysOn = true, torchCanTurnOff = canTurnOff, torchMaxLevel = max, torchLevel = level)
    }

    /** Sets torch brightness from a 0..1 slider position. Returns the level that was applied, or 0 if refused. */
    fun setTorchStrength(context: Context, fraction: Float): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return 0
        val ctx = context.applicationContext
        val cm = cameraManager ?: (ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager) ?: return 0
        val cameraId = activeTorchCameraIds.firstOrNull() ?: return 0
        val max = torchMaxStrength(ctx, cameraId)
        if (max <= 1) return 0
        val level = (1 + (fraction.coerceIn(0f, 1f) * (max - 1)).toInt()).coerceIn(1, max)
        return try {
            cm.turnOnTorchWithStrengthLevel(cameraId, level)
            level
        } catch (t: Throwable) {
            ProblemReportStore.recordSystemEvent(
                indicator = "flash",
                event = "turnOnTorchWithStrengthLevel($cameraId, $level) failed",
                shown = false,
                reason = "${t.javaClass.simpleName}: ${t.message ?: "denied"}"
            )
            0
        }
    }

    private fun updateTorchButtonHidden() {
        val cur = LiveIslandEngine.state.value.activities[ActivityKind.TORCH] ?: return
        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.TORCH,
            sourceKey = "system:torch",
            data = cur.copy(torchCanTurnOff = false),
            triggerPeek = false,
            quiet = true
        )
    }

    private fun canTurnOffTorch(context: Context, cameraId: String): Boolean {
        if (torchTurnOffUnsupported) return false
        if (!hasCameraFlashFeature(context)) return false
        val cm = cameraManager ?: return false
        return try {
            cm.getCameraCharacteristics(cameraId).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } catch (_: Throwable) {
            false
        }
    }

    private fun handleRecordingConfigs(configs: List<AudioRecordingConfiguration>, initialSeed: Boolean) {
        val total = configs.size
        val unsilenced = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            configs.count { !it.isClientSilenced }
        } else {
            total
        }
        val nowActive = unsilenced > 0

        if (nowActive) {
            val wasActive = micActiveNow
            micStopJob?.cancel()
            micStopJob = null
            micActiveNow = true
            if (!wasActive) micDismissedThisSession = false
            updateMicIndicatorDiag(total, unsilenced)

            val st = LiveIslandEngine.state.value
            val enabled = st.settings.enabled && st.settings.isActivityEnabled("mic")
            if (!enabled) {
                ProblemReportStore.recordSystemEvent(
                    indicator = "mic",
                    event = "recording active (total=$total, unsilenced=$unsilenced)",
                    shown = false,
                    reason = if (!st.settings.enabled) "LUMA off" else "Microphone in use switch off"
                )
                return
            }
            if (micDismissedThisSession) {
                ProblemReportStore.recordSystemEvent(
                    indicator = "mic",
                    event = "recording active (total=$total, unsilenced=$unsilenced)",
                    shown = false,
                    reason = "Hidden by user for current recording session"
                )
                return
            }

            val nowMs = SystemClock.elapsedRealtime()
            val withinFlicker = (nowMs - lastMicPopupMs) < FLICKER_WINDOW_MS
            val shouldPeek = !wasActive && !initialSeed && !inStartupGrace() && !withinFlicker
            if (shouldPeek) lastMicPopupMs = nowMs

            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.MIC,
                sourceKey = "system:mic",
                data = ActivityData(sysOn = true),
                triggerPeek = shouldPeek,
                quiet = !shouldPeek
            )
            ProblemReportStore.recordSystemEvent(
                indicator = "mic",
                event = "recording active (total=$total, unsilenced=$unsilenced)",
                shown = true,
                reason = when {
                    shouldPeek -> "Orange dot pill + pop-up shown"
                    initialSeed || inStartupGrace() -> "Orange dot pill shown quietly (startup)"
                    withinFlicker -> "Orange dot pill kept; pop-up suppressed (<2s flicker)"
                    else -> "Orange dot pill kept active"
                }
            )
        } else {
            if (!micActiveNow) {
                updateMicIndicatorDiag(total, unsilenced)
                return
            }
            micStopJob?.cancel()
            micStopJob = scope.launch {
                delay(STOP_SETTLE_MS)
                val latest = try {
                    audioManager?.activeRecordingConfigurations.orEmpty()
                } catch (_: Throwable) {
                    emptyList()
                }
                val stillActive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    latest.any { !it.isClientSilenced }
                } else {
                    latest.isNotEmpty()
                }
                if (!stillActive) {
                    micActiveNow = false
                    micDismissedThisSession = false
                    LiveIslandEngine.removeBySource(ActivityKind.MIC, "system:mic")
                    updateMicIndicatorDiag(latest.size, 0)
                    ProblemReportStore.recordSystemEvent(
                        indicator = "mic",
                        event = "recording stopped (total=${latest.size}, unsilenced=0)",
                        shown = false,
                        reason = "Microphone stopped — removed orange dot pill"
                    )
                }
            }
        }
    }

    private fun handleAirplaneChanged(on: Boolean, isSticky: Boolean) {
        val prev = lastAirplaneOn
        lastAirplaneOn = on
        updateAirplaneIndicatorDiag()

        val label = if (on) "ON" else "OFF"
        if (isSticky || prev == null || prev == on) {
            ProblemReportStore.recordSystemEvent(
                indicator = "airplane",
                event = "airplane=$label",
                shown = false,
                reason = if (isSticky || prev == null) "Initial/sticky state seeded" else "Unchanged state"
            )
            return
        }
        val nowMs = SystemClock.elapsedRealtime()
        val dt = nowMs - lastAirplaneEventMs
        if (lastAirplaneEventMs > 0L && dt < FLICKER_WINDOW_MS) {
            ProblemReportStore.recordSystemEvent(
                indicator = "airplane",
                event = "airplane=$label",
                shown = false,
                reason = "Ignored: flicker within 2s (${dt}ms)"
            )
            return
        }
        val st = LiveIslandEngine.state.value
        if (!st.settings.enabled || !st.settings.isActivityEnabled("airplane")) {
            ProblemReportStore.recordSystemEvent(
                indicator = "airplane",
                event = "airplane=$label",
                shown = false,
                reason = if (!st.settings.enabled) "LUMA off" else "Airplane mode switch off"
            )
            return
        }
        lastAirplaneEventMs = nowMs
        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.AIRPLANE,
            sourceKey = "system:airplane",
            data = ActivityData(sysOn = on),
            triggerPeek = true
        )
        ProblemReportStore.recordSystemEvent(
            indicator = "airplane",
            event = "airplane=$label",
            shown = true,
            reason = "Short pop-up shown"
        )
    }

    private fun handleNfcStateChanged(nfcState: Int, isSticky: Boolean) {
        val mappedOn: Boolean? = when (nfcState) {
            NfcAdapter.STATE_ON -> true
            NfcAdapter.STATE_OFF -> false
            else -> null
        }
        val stateName = when (nfcState) {
            NfcAdapter.STATE_ON -> "STATE_ON"
            NfcAdapter.STATE_OFF -> "STATE_OFF"
            NfcAdapter.STATE_TURNING_ON -> "STATE_TURNING_ON"
            NfcAdapter.STATE_TURNING_OFF -> "STATE_TURNING_OFF"
            else -> "STATE_$nfcState"
        }
        if (mappedOn == null) {
            ProblemReportStore.recordSystemEvent(
                indicator = "nfc",
                event = stateName,
                shown = false,
                reason = "Transitional state ignored"
            )
            return
        }
        val prev = lastNfcOn
        lastNfcOn = mappedOn
        updateNfcIndicatorDiag()

        if (isSticky || prev == null || prev == mappedOn) {
            ProblemReportStore.recordSystemEvent(
                indicator = "nfc",
                event = stateName,
                shown = false,
                reason = if (isSticky || prev == null) "Initial/sticky state seeded" else "Unchanged state"
            )
            return
        }
        val nowMs = SystemClock.elapsedRealtime()
        val dt = nowMs - lastNfcEventMs
        if (lastNfcEventMs > 0L && dt < FLICKER_WINDOW_MS) {
            ProblemReportStore.recordSystemEvent(
                indicator = "nfc",
                event = stateName,
                shown = false,
                reason = "Ignored: flicker within 2s (${dt}ms)"
            )
            return
        }
        val st = LiveIslandEngine.state.value
        if (!st.settings.enabled || !st.settings.isActivityEnabled("nfc")) {
            ProblemReportStore.recordSystemEvent(
                indicator = "nfc",
                event = stateName,
                shown = false,
                reason = if (!st.settings.enabled) "LUMA off" else "NFC switch off"
            )
            return
        }
        lastNfcEventMs = nowMs
        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.NFC,
            sourceKey = "system:nfc",
            data = ActivityData(sysOn = mappedOn),
            triggerPeek = true
        )
        ProblemReportStore.recordSystemEvent(
            indicator = "nfc",
            event = stateName,
            shown = true,
            reason = "Short pop-up shown"
        )
    }

    private fun handleFocusChanged(context: Context, isSticky: Boolean) {
        val current = readFocusState(context)
        if (current == null) {
            ProblemReportStore.recordSystemEvent(
                indicator = "focus",
                event = "filter=UNKNOWN",
                shown = false,
                reason = "NotificationManager returned unknown interruption filter"
            )
            return
        }
        val (nowOn, filterName) = current
        val prev = lastFocusOn
        lastFocusOn = nowOn
        lastFocusFilterName = filterName
        updateFocusIndicatorDiag()

        val label = if (nowOn) "ON ($filterName)" else "OFF ($filterName)"
        if (isSticky || prev == null || prev == nowOn) {
            ProblemReportStore.recordSystemEvent(
                indicator = "focus",
                event = "DND=$label",
                shown = false,
                reason = if (isSticky || prev == null) "Initial state seeded" else "DND on/off unchanged"
            )
            return
        }
        val nowMs = SystemClock.elapsedRealtime()
        val dt = nowMs - lastFocusEventMs
        if (lastFocusEventMs > 0L && dt < FLICKER_WINDOW_MS) {
            ProblemReportStore.recordSystemEvent(
                indicator = "focus",
                event = "DND=$label",
                shown = false,
                reason = "Ignored: flicker within 2s (${dt}ms)"
            )
            return
        }
        val st = LiveIslandEngine.state.value
        if (!st.settings.enabled || !st.settings.isActivityEnabled("focus")) {
            ProblemReportStore.recordSystemEvent(
                indicator = "focus",
                event = "DND=$label",
                shown = false,
                reason = if (!st.settings.enabled) "LUMA off" else "Focus mode switch off"
            )
            return
        }
        lastFocusEventMs = nowMs
        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.FOCUS,
            sourceKey = "system:focus",
            data = ActivityData(sysOn = nowOn),
            triggerPeek = true
        )
        ProblemReportStore.recordSystemEvent(
            indicator = "focus",
            event = "DND=$label",
            shown = true,
            reason = "Short pop-up shown (read-only; DND never modified)"
        )
    }

    private fun inStartupGrace(): Boolean =
        (SystemClock.elapsedRealtime() - startedAtElapsedMs) < STARTUP_GRACE_MS

    private fun readAirplaneModeOn(context: Context): Boolean = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    } catch (_: Throwable) {
        false
    }

    private fun readNfcEnabled(context: Context): Boolean? = try {
        NfcAdapter.getDefaultAdapter(context.applicationContext)?.isEnabled
    } catch (_: Throwable) {
        null
    }

    private fun readFocusState(context: Context): Pair<Boolean, String>? = try {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        when (nm?.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_ALL -> false to "ALL"
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> true to "PRIORITY"
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> true to "ALARMS"
            NotificationManager.INTERRUPTION_FILTER_NONE -> true to "NONE"
            else -> null
        }
    } catch (_: Throwable) {
        null
    }

    private fun updateCameraIndicatorDiag() {
        ProblemReportStore.updateSystemIndicator(
            SystemIndicatorDiag(
                key = "camera",
                label = "Camera in use",
                registered = cameraCallbackRegistered,
                supported = cameraManager != null,
                currentState = if (cameraActiveNow) "IN_USE (${inUseCameraIds.size} camera)" else "idle",
                detail = "CameraManager.AvailabilityCallback, no CAMERA permission"
            )
        )
    }

    private fun updateMicIndicatorDiag(total: Int = 0, unsilenced: Int = 0) {
        ProblemReportStore.updateSystemIndicator(
            SystemIndicatorDiag(
                key = "mic",
                label = "Microphone in use",
                registered = micCallbackRegistered,
                supported = audioManager != null,
                currentState = if (micActiveNow) "RECORDING ($unsilenced/$total)" else "idle",
                detail = "AudioManager.AudioRecordingCallback, no mic permission"
            )
        )
    }

    private fun updateTorchIndicatorDiag(context: Context?) {
        val hasFlash = context?.let { hasCameraFlashFeature(it) } ?: false
        val turnOffInfo = when {
            !hasFlash -> "no flash feature — turn-off hidden"
            torchTurnOffUnsupported -> "setTorchMode failed (${torchTurnOffError ?: "denied"}) — turn-off hidden"
            else -> "setTorchMode ready"
        }
        ProblemReportStore.updateSystemIndicator(
            SystemIndicatorDiag(
                key = "flash",
                label = "Flashlight",
                registered = torchCallbackRegistered,
                supported = hasFlash || torchCallbackRegistered,
                currentState = if (torchActiveNow) "ON" else "off",
                detail = "CameraManager.TorchCallback; $turnOffInfo"
            )
        )
    }

    private fun updateAirplaneIndicatorDiag() {
        ProblemReportStore.updateSystemIndicator(
            SystemIndicatorDiag(
                key = "airplane",
                label = "Airplane mode",
                registered = receiverRegistered,
                supported = true,
                currentState = when (lastAirplaneOn) {
                    true -> "ON"
                    false -> "off"
                    null -> "unknown"
                },
                detail = "ACTION_AIRPLANE_MODE_CHANGED, 2s anti-flicker"
            )
        )
    }

    private fun updateNfcIndicatorDiag() {
        ProblemReportStore.updateSystemIndicator(
            SystemIndicatorDiag(
                key = "nfc",
                label = "NFC",
                registered = receiverRegistered && nfcSupported,
                supported = nfcSupported,
                currentState = when {
                    !nfcSupported -> "no NFC hardware"
                    lastNfcOn == true -> "ON"
                    lastNfcOn == false -> "off"
                    else -> "unknown"
                },
                detail = if (nfcSupported) "NfcAdapter.ACTION_ADAPTER_STATE_CHANGED, 2s anti-flicker" else "No NFC hardware on this phone — hidden"
            )
        )
    }

    private fun updateFocusIndicatorDiag() {
        ProblemReportStore.updateSystemIndicator(
            SystemIndicatorDiag(
                key = "focus",
                label = "Focus mode",
                registered = receiverRegistered,
                supported = true,
                currentState = when (lastFocusOn) {
                    true -> "ON ($lastFocusFilterName)"
                    false -> "off ($lastFocusFilterName)"
                    null -> "unknown"
                },
                detail = "ACTION_INTERRUPTION_FILTER_CHANGED, read-only, 2s anti-flicker"
            )
        )
    }
}
