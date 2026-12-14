package com.example.overlay

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.StatusBarNotification
import androidx.core.content.ContextCompat
import com.example.model.ActivityKind
import com.example.state.ActivityData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Monitors real Wi-Fi, internet connectivity, and personal hotspot state using:
 * - Public WifiManager.WIFI_STATE_CHANGED_ACTION (Wi-Fi on/off — never asks for location or SSID)
 * - Public ConnectivityManager.registerNetworkCallback (TRANSPORT_WIFI connected/disconnected)
 * - Public ConnectivityManager.registerDefaultNetworkCallback (NET_CAPABILITY_VALIDATED internet lost/back)
 * - Hotspot on/off:
 *     Android's TetheringManager.TetheringEventCallback is @SystemApi (not in the public SDK),
 *     so we combine the undocumented broadcast "android.net.wifi.WIFI_AP_STATE_CHANGED" with
 *     Android's own ongoing system hotspot notification (observed via NovaNotificationListenerService).
 * - Connected hotspot devices count:
 *     Parsed from Android's ongoing system hotspot notification when present; if unavailable on a
 *     given phone, Nova shows hotspot on/off cleanly without inventing a count.
 *
 * Debounce & hysteresis prevent repeated notices on flickering networks or dual-source updates.
 */
object NetworkAndHotspotMonitor {
    private const val TAG = "NovaNet"

    // Undocumented Android broadcast for Wi-Fi hotspot state (TetheringManager is @SystemApi, not public SDK)
    const val ACTION_WIFI_AP_STATE_CHANGED = "android.net.wifi.WIFI_AP_STATE_CHANGED"
    private const val EXTRA_WIFI_AP_STATE = "wifi_state"
    private const val WIFI_AP_STATE_DISABLED = 11
    private const val WIFI_AP_STATE_ENABLED = 13

    private const val STARTUP_GRACE_MS = 1_800L
    private const val WIFI_FLICKER_WINDOW_MS = 2_000L
    private const val WIFI_TOGGLE_DEBOUNCE_MS = 700L
    private const val WIFI_CONN_DEBOUNCE_MS = 1_100L
    private const val INTERNET_LOST_DEBOUNCE_MS = 2_500L
    private const val INTERNET_BACK_DEBOUNCE_MS = 1_500L
    private const val HOTSPOT_DEBOUNCE_MS = 850L
    private const val HOTSPOT_COUNT_DEBOUNCE_MS = 900L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var appContext: Context? = null
    private var started = false
    private var startedAtElapsedMs = 0L

    private var wifiReceiverRegistered = false
    private var connectivityManager: ConnectivityManager? = null
    private var wifiCallbackRegistered = false
    private var defaultCallbackRegistered = false

    // Wi-Fi toggle state
    private var lastAnnouncedWifiEnabled: Boolean? = null
    private var pendingWifiEnabled: Boolean? = null
    private var wifiToggleJob: Job? = null
    private var lastWifiPopupElapsedMs: Long = 0L

    // Wi-Fi connection state
    private val activeWifiNetworks = LinkedHashSet<Network>()
    private var lastAnnouncedWifiConnected: Boolean? = null
    private var wifiConnJob: Job? = null

    // Validated internet state
    private var lastAnnouncedInternet: Boolean? = null
    private var currentRawInternet: Boolean = false
    private var internetJob: Job? = null

    // Hotspot unified state (broadcast + system notification)
    private var broadcastHotspotOn: Boolean? = null
    private var notifHotspotKey: String? = null
    private var notifHotspotOn: Boolean = false
    private var notifHotspotCount: Int? = null
    private var lastAnnouncedHotspotOn: Boolean? = null
    private var lastAnnouncedHotspotCount: Int? = null
    private var dismissedHotspotSession: Boolean = false
    private var hotspotStateJob: Job? = null
    private var hotspotCountJob: Job? = null

    private val wifiAndApReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiManager.WIFI_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN)
                    if (isInitialStickyBroadcast) {
                        if (state == WifiManager.WIFI_STATE_ENABLED) lastAnnouncedWifiEnabled = true
                        else if (state == WifiManager.WIFI_STATE_DISABLED) lastAnnouncedWifiEnabled = false
                        return
                    }
                    when (state) {
                        WifiManager.WIFI_STATE_ENABLED -> scheduleWifiEnabledChange(true)
                        WifiManager.WIFI_STATE_DISABLED -> scheduleWifiEnabledChange(false)
                    }
                }
                ACTION_WIFI_AP_STATE_CHANGED -> {
                    val apState = intent.getIntExtra(EXTRA_WIFI_AP_STATE, -1)
                    if (isInitialStickyBroadcast) {
                        if (apState == WIFI_AP_STATE_ENABLED) {
                            broadcastHotspotOn = true
                            seedInitialHotspotOn()
                        } else if (apState == WIFI_AP_STATE_DISABLED) {
                            broadcastHotspotOn = false
                        }
                        return
                    }
                    when (apState) {
                        WIFI_AP_STATE_ENABLED -> {
                            LumaLog.d(TAG, "WIFI_AP_STATE_CHANGED -> ENABLED (non-public broadcast)")
                            broadcastHotspotOn = true
                            scheduleHotspotStateEvaluation()
                        }
                        WIFI_AP_STATE_DISABLED -> {
                            LumaLog.d(TAG, "WIFI_AP_STATE_CHANGED -> DISABLED (non-public broadcast)")
                            broadcastHotspotOn = false
                            scheduleHotspotStateEvaluation()
                        }
                    }
                }
            }
        }
    }

    private val wifiNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scope.launch {
                activeWifiNetworks.add(network)
                scheduleWifiConnectedEvaluation()
            }
        }

        override fun onLost(network: Network) {
            scope.launch {
                activeWifiNetworks.remove(network)
                scheduleWifiConnectedEvaluation()
            }
        }
    }

    private val defaultNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scope.launch {
                val caps = try {
                    connectivityManager?.getNetworkCapabilities(network)
                } catch (_: Throwable) {
                    null
                }
                handleDefaultCapabilities(caps)
            }
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            scope.launch {
                handleDefaultCapabilities(networkCapabilities)
            }
        }

        override fun onLost(network: Network) {
            scope.launch {
                val active = try {
                    connectivityManager?.activeNetwork
                } catch (_: Throwable) {
                    null
                }
                if (active == null || active == network) {
                    handleDefaultCapabilities(null)
                } else {
                    val caps = try {
                        connectivityManager?.getNetworkCapabilities(active)
                    } catch (_: Throwable) {
                        null
                    }
                    handleDefaultCapabilities(caps)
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
        dismissedHotspotSession = false

        // Seed initial Wi-Fi enabled state without flashing
        try {
            val wm = ctx.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val st = wm?.wifiState
            lastAnnouncedWifiEnabled = when (st) {
                WifiManager.WIFI_STATE_ENABLED, WifiManager.WIFI_STATE_ENABLING -> true
                WifiManager.WIFI_STATE_DISABLED, WifiManager.WIFI_STATE_DISABLING -> false
                else -> null
            }
        } catch (_: Throwable) {
            lastAnnouncedWifiEnabled = null
        }

        // Seed initial Connectivity state without flashing
        val cm = try {
            ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        } catch (_: Throwable) {
            null
        }
        connectivityManager = cm
        if (cm != null) {
            try {
                val active = cm.activeNetwork
                val caps = if (active != null) cm.getNetworkCapabilities(active) else null
                val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                lastAnnouncedWifiConnected = onWifi
                if (onWifi && active != null) activeWifiNetworks.add(active)
                val validated = isValidatedInternet(caps)
                currentRawInternet = validated
                lastAnnouncedInternet = validated
            } catch (_: Throwable) {
            }

            try {
                val wifiReq = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .build()
                cm.registerNetworkCallback(wifiReq, wifiNetworkCallback)
                wifiCallbackRegistered = true
            } catch (t: Throwable) {
                LumaLog.w(TAG, "registerNetworkCallback(WIFI) failed: ${t.javaClass.simpleName}")
            }

            try {
                cm.registerDefaultNetworkCallback(defaultNetworkCallback)
                defaultCallbackRegistered = true
            } catch (t: Throwable) {
                LumaLog.w(TAG, "registerDefaultNetworkCallback failed: ${t.javaClass.simpleName}")
            }
        }

        // Register Wi-Fi state + non-public WIFI_AP_STATE_CHANGED broadcast receiver
        if (!wifiReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                addAction(ACTION_WIFI_AP_STATE_CHANGED)
            }
            try {
                ContextCompat.registerReceiver(ctx, wifiAndApReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
                wifiReceiverRegistered = true
            } catch (t: Throwable) {
                LumaLog.w(TAG, "registerReceiver(WIFI/AP) failed: ${t.javaClass.simpleName}")
            }
        }

        updateWifiIndicatorDiag()
        LumaLog.d(TAG, "Started NetworkAndHotspotMonitor (wifiEnabled=$lastAnnouncedWifiEnabled, wifiConn=$lastAnnouncedWifiConnected, internet=$lastAnnouncedInternet; hotspot uses WIFI_AP_STATE_CHANGED + system notification)")
    }

    fun stop() {
        started = false
        wifiToggleJob?.cancel()
        wifiToggleJob = null
        wifiConnJob?.cancel()
        wifiConnJob = null
        internetJob?.cancel()
        internetJob = null
        hotspotStateJob?.cancel()
        hotspotStateJob = null
        hotspotCountJob?.cancel()
        hotspotCountJob = null

        val ctx = appContext
        if (wifiReceiverRegistered && ctx != null) {
            try {
                ctx.unregisterReceiver(wifiAndApReceiver)
            } catch (_: Throwable) {
            }
            wifiReceiverRegistered = false
        }
        val cm = connectivityManager
        if (cm != null) {
            if (wifiCallbackRegistered) {
                try {
                    cm.unregisterNetworkCallback(wifiNetworkCallback)
                } catch (_: Throwable) {
                }
                wifiCallbackRegistered = false
            }
            if (defaultCallbackRegistered) {
                try {
                    cm.unregisterNetworkCallback(defaultNetworkCallback)
                } catch (_: Throwable) {
                }
                defaultCallbackRegistered = false
            }
        }

        activeWifiNetworks.clear()
        lastAnnouncedWifiEnabled = null
        pendingWifiEnabled = null
        lastAnnouncedWifiConnected = null
        lastAnnouncedInternet = null
        currentRawInternet = false
        broadcastHotspotOn = null
        notifHotspotKey = null
        notifHotspotOn = false
        notifHotspotCount = null
        lastAnnouncedHotspotOn = null
        lastAnnouncedHotspotCount = null
        dismissedHotspotSession = false
        RealActionStore.hotspotContentIntent = null
    }

    fun onHotspotDismissedByUser() {
        dismissedHotspotSession = true
    }

    fun openHotspotSettings(context: Context): Boolean {
        val pi = RealActionStore.hotspotContentIntent
        if (pi != null && PendingIntentHelper.sendActivityIntent(context, pi)) {
            return true
        }
        val intents = listOf(
            Intent().apply {
                setClassName("com.android.settings", "com.android.settings.TetherSettings")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        for (i in intents) {
            try {
                context.startActivity(i)
                return true
            } catch (_: Throwable) {
            }
        }
        return false
    }

    // ---- Wi-Fi & Internet state transitions ----

    private fun inStartupGrace(): Boolean =
        (SystemClock.elapsedRealtime() - startedAtElapsedMs) < STARTUP_GRACE_MS

    private fun updateWifiIndicatorDiag() {
        val stateLabel = when {
            lastAnnouncedWifiConnected == true -> "CONNECTED"
            lastAnnouncedWifiEnabled == false -> "OFF"
            lastAnnouncedWifiEnabled == true -> "ON (not connected)"
            else -> "unknown"
        }
        ProblemReportStore.updateSystemIndicator(
            SystemIndicatorDiag(
                key = "wifi",
                label = "Wi-Fi",
                registered = wifiCallbackRegistered || wifiReceiverRegistered,
                supported = true,
                currentState = stateLabel,
                detail = "NetworkCallback(WIFI)=$wifiCallbackRegistered, WIFI_STATE_CHANGED=$wifiReceiverRegistered, 2s anti-flicker"
            )
        )
    }

    /**
     * Reads current Wi-Fi SSID ONLY if ACCESS_FINE_LOCATION is already granted.
     * NEVER requests location permission and NEVER logs SSID into ProblemReportStore.
     */
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun readWifiSsidOnlyIfAlreadyPermitted(): String? {
        val ctx = appContext ?: return null
        val fineGranted = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted) return null

        val raw: String? = try {
            val cm = connectivityManager
            val net = activeWifiNetworks.lastOrNull() ?: cm?.activeNetwork
            val caps = if (net != null) cm?.getNetworkCapabilities(net) else null
            val infoFromCaps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                caps?.transportInfo as? WifiInfo
            } else {
                null
            }
            val info = infoFromCaps ?: (ctx.getSystemService(Context.WIFI_SERVICE) as? WifiManager)?.connectionInfo
            info?.ssid
        } catch (_: Throwable) {
            null
        }
        val cleaned = raw?.trim()?.removePrefix("\"")?.removeSuffix("\"")?.trim() ?: return null
        if (cleaned.isEmpty() || cleaned.equals("<unknown ssid>", ignoreCase = true) || cleaned == "0x") {
            return null
        }
        return cleaned
    }

    private fun emitWifiPopup(
        eventLabel: String,
        on: Boolean,
        title: String,
        sub: String,
        icon: String
    ) {
        updateWifiIndicatorDiag()
        val nowMs = SystemClock.elapsedRealtime()
        val dt = nowMs - lastWifiPopupElapsedMs
        if (lastWifiPopupElapsedMs > 0L && dt < WIFI_FLICKER_WINDOW_MS) {
            ProblemReportStore.recordSystemEvent(
                indicator = "wifi",
                event = eventLabel,
                shown = false,
                reason = "Ignored: flicker within 2s (${dt}ms)"
            )
            return
        }
        val st = LiveIslandEngine.state.value
        if (!st.settings.enabled || !st.settings.isActivityEnabled("wifi")) {
            ProblemReportStore.recordSystemEvent(
                indicator = "wifi",
                event = eventLabel,
                shown = false,
                reason = if (!st.settings.enabled) "LUMA off" else "Wi-Fi switch off"
            )
            return
        }
        lastWifiPopupElapsedMs = nowMs
        LumaLog.d(TAG, "Wi-Fi notice: event=$eventLabel, title=$title, icon=$icon")
        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.WIFI,
            sourceKey = "system:wifi",
            data = ActivityData(
                sysOn = on,
                wifiTitle = title,
                wifiSub = sub,
                wifiIcon = icon
            ),
            triggerPeek = true
        )
        ProblemReportStore.recordSystemEvent(
            indicator = "wifi",
            event = eventLabel,
            shown = true,
            reason = "Wi-Fi pop-up shown"
        )
    }

    private fun scheduleWifiEnabledChange(enabled: Boolean) {
        pendingWifiEnabled = enabled
        wifiToggleJob?.cancel()
        wifiToggleJob = scope.launch {
            delay(WIFI_TOGGLE_DEBOUNCE_MS)
            val target = pendingWifiEnabled ?: return@launch
            if (lastAnnouncedWifiEnabled == target) {
                ProblemReportStore.recordSystemEvent(
                    indicator = "wifi",
                    event = if (target) "WIFI_STATE_ENABLED" else "WIFI_STATE_DISABLED",
                    shown = false,
                    reason = "Unchanged Wi-Fi radio state"
                )
                return@launch
            }
            lastAnnouncedWifiEnabled = target
            if (!target) {
                // Turning Wi-Fi off supersedes any pending "Wi-Fi disconnected" notice
                wifiConnJob?.cancel()
                activeWifiNetworks.clear()
                lastAnnouncedWifiConnected = false
                emitWifiPopup(
                    eventLabel = "WIFI_STATE_DISABLED",
                    on = false,
                    title = "Wi-Fi off",
                    sub = "Turned off",
                    icon = "wifioff"
                )
            } else {
                // If Wi-Fi already connected inside the debounce window, let "Wi-Fi connected" speak for both
                if (activeWifiNetworks.isNotEmpty() && lastAnnouncedWifiConnected == true) {
                    ProblemReportStore.recordSystemEvent(
                        indicator = "wifi",
                        event = "WIFI_STATE_ENABLED",
                        shown = false,
                        reason = "Already announced connected"
                    )
                    return@launch
                }
                emitWifiPopup(
                    eventLabel = "WIFI_STATE_ENABLED",
                    on = true,
                    title = "Wi-Fi on",
                    sub = "Looking for networks",
                    icon = "wifi"
                )
            }
        }
    }

    private fun scheduleWifiConnectedEvaluation() {
        val nowConnected = activeWifiNetworks.isNotEmpty()
        if (inStartupGrace()) {
            lastAnnouncedWifiConnected = nowConnected
            updateWifiIndicatorDiag()
            ProblemReportStore.recordSystemEvent(
                indicator = "wifi",
                event = if (nowConnected) "TRANSPORT_WIFI available" else "TRANSPORT_WIFI lost",
                shown = false,
                reason = "Initial state seeded during startup"
            )
            return
        }
        wifiConnJob?.cancel()
        wifiConnJob = scope.launch {
            delay(WIFI_CONN_DEBOUNCE_MS)
            val stillConnected = activeWifiNetworks.isNotEmpty()
            if (lastAnnouncedWifiConnected == stillConnected) {
                ProblemReportStore.recordSystemEvent(
                    indicator = "wifi",
                    event = if (stillConnected) "TRANSPORT_WIFI available" else "TRANSPORT_WIFI lost",
                    shown = false,
                    reason = "Unchanged Wi-Fi connection state"
                )
                return@launch
            }

            if (!stillConnected && lastAnnouncedWifiEnabled == false) {
                // Wi-Fi was intentionally switched off — already showed "Wi-Fi off"
                lastAnnouncedWifiConnected = false
                updateWifiIndicatorDiag()
                ProblemReportStore.recordSystemEvent(
                    indicator = "wifi",
                    event = "TRANSPORT_WIFI lost",
                    shown = false,
                    reason = "Wi-Fi radio turned off (covered by Wi-Fi off)"
                )
                return@launch
            }

            lastAnnouncedWifiConnected = stillConnected
            if (stillConnected) {
                // Cancel redundant "Wi-Fi on" if still pending
                if (pendingWifiEnabled == true && lastAnnouncedWifiEnabled != true) {
                    wifiToggleJob?.cancel()
                    lastAnnouncedWifiEnabled = true
                }
                val ssid = readWifiSsidOnlyIfAlreadyPermitted()
                val sub = if (ssid != null) "Connected to “$ssid”" else "Connected"
                emitWifiPopup(
                    eventLabel = "TRANSPORT_WIFI connected",
                    on = true,
                    title = "Wi-Fi connected",
                    sub = sub,
                    icon = "wifi"
                )
            } else {
                emitWifiPopup(
                    eventLabel = "TRANSPORT_WIFI disconnected",
                    on = false,
                    title = "Wi-Fi disconnected",
                    sub = "Not connected",
                    icon = "wifioff"
                )
            }
        }
    }

    private fun isValidatedInternet(caps: NetworkCapabilities?): Boolean {
        if (caps == null) return false
        val hasNet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return hasNet && validated
    }

    private fun handleDefaultCapabilities(caps: NetworkCapabilities?) {
        val hasInternet = isValidatedInternet(caps)
        currentRawInternet = hasInternet
        if (inStartupGrace()) {
            lastAnnouncedInternet = hasInternet
            return
        }
        if (lastAnnouncedInternet == hasInternet) {
            // Returned to previously announced state before debounce fired -> cancel flicker!
            internetJob?.cancel()
            internetJob = null
            return
        }
        internetJob?.cancel()
        val waitMs = if (hasInternet) INTERNET_BACK_DEBOUNCE_MS else INTERNET_LOST_DEBOUNCE_MS
        internetJob = scope.launch {
            delay(waitMs)
            if (currentRawInternet != hasInternet) return@launch
            if (lastAnnouncedInternet == hasInternet) return@launch
            lastAnnouncedInternet = hasInternet

            if (hasInternet) {
                val activeCaps = try {
                    connectivityManager?.activeNetwork?.let { connectivityManager?.getNetworkCapabilities(it) }
                } catch (_: Throwable) {
                    null
                }
                val via = when {
                    activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Back online via Wi-Fi"
                    activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Back online via mobile data"
                    activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "Back online via Ethernet"
                    else -> "Back online"
                }
                emitNetworkNotice(
                    title = "Internet back",
                    sub = via,
                    icon = "wifi",
                    tone = "live"
                )
            } else {
                emitNetworkNotice(
                    title = "Internet lost",
                    sub = "No internet connection",
                    icon = "nointernet",
                    tone = "crit"
                )
            }
        }
    }

    private fun emitNetworkNotice(title: String, sub: String, icon: String, tone: String) {
        val st = LiveIslandEngine.state.value
        if (!st.settings.enabled || !st.settings.isActivityEnabled("network")) return
        LumaLog.d(TAG, "Network notice: title=$title, icon=$icon")
        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.NETWORK,
            sourceKey = "system:network",
            data = ActivityData(
                netTitle = title,
                netSub = sub,
                netIcon = icon,
                netTone = tone
            ),
            triggerPeek = true
        )
    }

    // ---- Hotspot unified state + system notification parsing ----

    data class ParsedHotspotNotification(
        val deviceCount: Int?
    )

    /**
     * Checks whether a StatusBarNotification is Android's own ongoing hotspot/tethering notification
     * and extracts the real connected device count if present. Returns null if not a hotspot notification.
     */
    fun parseHotspotNotification(sbn: StatusBarNotification, n: Notification): ParsedHotspotNotification? {
        val pkg = sbn.packageName.lowercase()
        val isSystemHotspotPkg = pkg == "android" ||
            pkg == "com.android.systemui" ||
            pkg == "com.android.settings" ||
            pkg == "com.android.networkstack.tethering" ||
            pkg == "com.google.android.networkstack.tethering" ||
            pkg.contains("tethering") ||
            pkg.contains("hotspot") ||
            pkg.contains("settings") ||
            pkg == "com.miui.securitycenter"
        if (!isSystemHotspotPkg) return null

        val isOngoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0 ||
            n.category == Notification.CATEGORY_STATUS ||
            n.category == Notification.CATEGORY_SYSTEM ||
            n.category == Notification.CATEGORY_SERVICE
        if (!isOngoing) return null

        val extras = n.extras ?: return null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val combined = listOf(title, text, bigText, subText)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        if (combined.isBlank()) return null

        val lower = combined.lowercase()
        val isHotspotText = lower.contains("hotspot") ||
            (lower.contains("tether") && (lower.contains("wi-fi") || lower.contains("wifi") || lower.contains("device") || lower.contains("connected") || lower.contains("active"))) ||
            lower.contains("sharing internet")
        if (!isHotspotText) return null

        val count = extractConnectedDeviceCount(lower)
        return ParsedHotspotNotification(deviceCount = count)
    }

    internal fun extractConnectedDeviceCount(lowerText: String): Int? {
        if (Regex("\\b(?:no|zero)\\s+(?:connected\\s+)?(?:devices?|clients?|users?)\\b").containsMatchIn(lowerText) ||
            Regex("\\bno\\s+devices?\\s+connected\\b").containsMatchIn(lowerText)
        ) {
            return 0
        }
        val patterns = listOf(
            Regex("\\b(\\d{1,2})\\s*(?:devices?|clients?|users?|connections?)\\s*(?:connected|attached|active)?\\b"),
            Regex("\\b(\\d{1,2})\\s*connected\\b"),
            Regex("\\bconnected\\s*(?:devices?|clients?|users?)?\\s*[:\\-]?\\s*(\\d{1,2})\\b")
        )
        for (p in patterns) {
            val m = p.find(lowerText) ?: continue
            val v = m.groupValues.getOrNull(1)?.toIntOrNull()
            if (v != null && v in 0..32) return v
        }
        return null
    }

    fun onSystemHotspotNotification(
        sbnKey: String,
        parsed: ParsedHotspotNotification,
        contentIntent: PendingIntent?,
        isRebuild: Boolean
    ) {
        scope.launch {
            notifHotspotKey = sbnKey
            notifHotspotOn = true
            notifHotspotCount = parsed.deviceCount
            RealActionStore.hotspotContentIntent = contentIntent
            if (isRebuild && lastAnnouncedHotspotOn == null) {
                seedInitialHotspotOn()
                return@launch
            }
            if (lastAnnouncedHotspotOn == true) {
                scheduleHotspotCountUpdate(parsed.deviceCount)
            } else {
                scheduleHotspotStateEvaluation()
            }
        }
    }

    fun onSystemHotspotNotificationRemoved(sbnKey: String) {
        scope.launch {
            if (notifHotspotKey != null && notifHotspotKey != sbnKey) return@launch
            notifHotspotKey = null
            notifHotspotOn = false
            notifHotspotCount = null
            RealActionStore.hotspotContentIntent = null
            scheduleHotspotStateEvaluation()
        }
    }

    fun onNotificationListenerDisconnected() {
        scope.launch {
            notifHotspotKey = null
            notifHotspotOn = false
            notifHotspotCount = null
            RealActionStore.hotspotContentIntent = null
        }
    }

    private fun effectiveHotspotOn(): Boolean =
        (broadcastHotspotOn == true) || notifHotspotOn

    private fun seedInitialHotspotOn() {
        lastAnnouncedHotspotOn = true
        lastAnnouncedHotspotCount = notifHotspotCount
        val count = notifHotspotCount
        val st = LiveIslandEngine.state.value
        if (!st.settings.enabled || !st.settings.isActivityEnabled("hotspot")) return
        if (dismissedHotspotSession) return
        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.HOTSPOT,
            sourceKey = "system:hotspot",
            data = buildHotspotData(
                on = true,
                count = count,
                noticeTitle = "Hotspot on",
                noticeSub = formatHotspotCountSub(count)
            ),
            triggerPeek = false,
            quiet = true
        )
    }

    private fun scheduleHotspotStateEvaluation() {
        hotspotStateJob?.cancel()
        hotspotStateJob = scope.launch {
            delay(HOTSPOT_DEBOUNCE_MS)
            val nowOn = effectiveHotspotOn()
            if (lastAnnouncedHotspotOn == nowOn) {
                if (nowOn && notifHotspotCount != lastAnnouncedHotspotCount) {
                    scheduleHotspotCountUpdate(notifHotspotCount)
                }
                return@launch
            }
            lastAnnouncedHotspotOn = nowOn

            val st = LiveIslandEngine.state.value
            if (!st.settings.enabled || !st.settings.isActivityEnabled("hotspot")) {
                if (!nowOn) LiveIslandEngine.removeBySource(ActivityKind.HOTSPOT, "system:hotspot")
                return@launch
            }

            if (nowOn) {
                dismissedHotspotSession = false
                val count = notifHotspotCount
                lastAnnouncedHotspotCount = count
                LumaLog.d(TAG, "Hotspot ON (count=${count ?: "unknown"})")
                LiveIslandEngine.upsertActivity(
                    kind = ActivityKind.HOTSPOT,
                    sourceKey = "system:hotspot",
                    data = buildHotspotData(
                        on = true,
                        count = count,
                        noticeTitle = "Hotspot on",
                        noticeSub = formatHotspotCountSub(count)
                    ),
                    triggerPeek = true
                )
            } else {
                dismissedHotspotSession = false
                lastAnnouncedHotspotCount = null
                hotspotCountJob?.cancel()
                LumaLog.d(TAG, "Hotspot OFF")
                // Flash "Hotspot off" notice briefly; LiveIslandEngine removes HOTSPOT when !realHsOn peek finishes
                LiveIslandEngine.upsertActivity(
                    kind = ActivityKind.HOTSPOT,
                    sourceKey = "system:hotspot",
                    data = buildHotspotData(
                        on = false,
                        count = null,
                        noticeTitle = "Hotspot off",
                        noticeSub = "Personal hotspot stopped"
                    ),
                    triggerPeek = true
                )
            }
        }
    }

    private fun scheduleHotspotCountUpdate(newCount: Int?) {
        hotspotCountJob?.cancel()
        hotspotCountJob = scope.launch {
            delay(HOTSPOT_COUNT_DEBOUNCE_MS)
            if (lastAnnouncedHotspotOn != true) return@launch
            val prevCount = lastAnnouncedHotspotCount
            if (newCount == prevCount) return@launch
            lastAnnouncedHotspotCount = newCount

            val st = LiveIslandEngine.state.value
            if (!st.settings.enabled || !st.settings.isActivityEnabled("hotspot")) return@launch

            val delta = if (prevCount != null && newCount != null) newCount - prevCount else 0
            val shouldPop = prevCount != null && newCount != null && delta != 0
            val noticeTitle = when {
                delta > 0 -> if (delta == 1) "Device connected" else "$delta devices connected"
                delta < 0 -> if (delta == -1) "Device disconnected" else "${-delta} devices disconnected"
                else -> "Hotspot on"
            }
            val noticeSub = formatHotspotCountSub(newCount)

            // If user previously dismissed the persistent pill, only bring it back when a device joins/leaves
            if (dismissedHotspotSession && !shouldPop) return@launch
            if (shouldPop) dismissedHotspotSession = false

            LumaLog.d(TAG, "Hotspot count changed: $prevCount -> $newCount (pop=$shouldPop)")
            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.HOTSPOT,
                sourceKey = "system:hotspot",
                data = buildHotspotData(
                    on = true,
                    count = newCount,
                    noticeTitle = noticeTitle,
                    noticeSub = noticeSub
                ),
                triggerPeek = shouldPop,
                quiet = !shouldPop
            )
        }
    }

    private fun buildHotspotData(
        on: Boolean,
        count: Int?,
        noticeTitle: String,
        noticeSub: String
    ): ActivityData = ActivityData(
        hsDevices = count ?: 0,
        hsMb = 0f,
        realHsOn = on,
        realHsCountKnown = count != null,
        realHsNoticeTitle = noticeTitle,
        realHsNoticeSub = noticeSub,
        realHsCountSource = when {
            !on -> null
            count != null -> "From Android hotspot notification"
            else -> "Device count not reported by this phone"
        }
    )

    private fun formatHotspotCountSub(count: Int?): String = when (count) {
        null -> "Personal hotspot active"
        0 -> "0 devices connected"
        1 -> "1 device connected"
        else -> "$count devices connected"
    }
}
