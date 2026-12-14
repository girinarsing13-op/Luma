package com.example.overlay

import android.annotation.SuppressLint
import android.app.UiModeManager
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.media.MediaRouter
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.example.model.ActivityKind
import com.example.model.NovaSettings
import com.example.state.ActivityData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Monitors Group 3 (Accessories & sharing) using public Android APIs ONLY,
 * ZERO new permissions, and ZERO fabricated values:
 *
 * 1. Earbud battery: BluetoothHeadset.ACTION_VENDOR_SPECIFIC_HEADSET_EVENT (+IPHONEACCEV, +XEVENT),
 *    Bluetooth audio connection broadcasts, and standard battery-level broadcast (gated by existing
 *    BLUETOOTH_CONNECT). Shows L/R/Case ONLY if the device actually reports them; otherwise shows a
 *    single battery number, or none.
 * 3. Casting: public MediaRouter selected route (excluding default/phone/BT audio) + MediaSession
 *    with PlaybackInfo.PLAYBACK_TYPE_REMOTE. Stop button is shown ONLY when a public disconnect/stop
 *    call is actually available.
 * 4. Car: Android Auto CarConnection content provider (content://androidx.car.app.connection) +
 *    UiModeManager car mode + Bluetooth AUDIO_VIDEO_CAR_AUDIO / AUDIO_VIDEO_HANDSFREE.
 *    Shows name only. Zero location, zero driving data.
 * 5. Smartwatch: Bluetooth BluetoothClass.Device.Major.WEARABLE + reported battery if available.
 *    Zero health data.
 *
 * (2. File transfer is parsed in TransferNotificationParser via NovaNotificationListenerService.)
 *
 * Every accessory enforces a 3-second reconnect/flicker debounce and logs metadata-only events to
 * ProblemReportStore even when not shown.
 */
object AccessoriesAndSharingMonitor {
    private const val TAG = "NovaAccShare"
    private const val DEBOUNCE_MS = 3_000L

    private const val ACTION_BT_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
    private const val EXTRA_BT_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"

    private const val CAR_CONNECTION_AUTHORITY = "androidx.car.app.connection"
    private const val CAR_CONNECTION_COLUMN = "CarConnectionState"
    private const val ACTION_CAR_CONNECTION_UPDATED = "androidx.car.app.connection.action.CAR_CONNECTION_UPDATED"
    private const val CAR_CONN_NOT_CONNECTED = 0
    private const val CAR_CONN_NATIVE = 1
    private const val CAR_CONN_PROJECTION = 2

    private const val CAST_ROUTE_TYPES = MediaRouter.ROUTE_TYPE_LIVE_VIDEO or MediaRouter.ROUTE_TYPE_LIVE_AUDIO

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var appContext: Context? = null
    private var started = false
    private var receiverRegistered = false
    private var mediaRouterRegistered = false
    private var mediaRouter: MediaRouter? = null

    // Earbuds state (keyed by device address)
    private data class EarbudRecord(
        val address: String,
        val name: String,
        var connected: Boolean = true,
        var singleBattery: Int? = null,
        var leftBattery: Int? = null,
        var rightBattery: Int? = null,
        var caseBattery: Int? = null
    )

    private val earbudsByAddr = LinkedHashMap<String, EarbudRecord>()
    private var activeEarbudAddr: String? = null
    private var lastEarbudEventMs = 0L
    private var lastEarbudEventSig: String? = null

    // Watch state (keyed by device address)
    private data class WatchRecord(
        val address: String,
        val name: String,
        var connected: Boolean = true,
        var battery: Int? = null
    )

    private val watchesByAddr = LinkedHashMap<String, WatchRecord>()
    private var activeWatchAddr: String? = null
    private var lastWatchEventMs = 0L
    private var lastWatchEventSig: String? = null

    // Car state
    private var carConnectionState: Int = CAR_CONN_NOT_CONNECTED
    private var uiCarModeActive: Boolean = false
    private var connectedCarBtAddr: String? = null
    private var connectedCarBtName: String? = null
    private var carDismissedThisSession = false
    private var lastCarEventMs = 0L
    private var lastCarSig: String? = null

    // Casting state
    data class RemoteMediaCastInfo(
        val packageName: String,
        val appName: String,
        val title: String?,
        val canStop: Boolean,
        val controller: MediaController?
    )

    private var routerCastName: String? = null
    private var routerCastCanStop: Boolean = false
    private var remoteMediaCast: RemoteMediaCastInfo? = null
    private var castDismissedThisSession = false
    private var lastCastEventMs = 0L
    private var lastCastSig: String? = null

    private val mediaRouterCallback = object : MediaRouter.SimpleCallback() {
        override fun onRouteSelected(router: MediaRouter, type: Int, info: MediaRouter.RouteInfo) {
            scope.launch { evaluateMediaRouterRoute(router, "onRouteSelected") }
        }

        override fun onRouteUnselected(router: MediaRouter, type: Int, info: MediaRouter.RouteInfo) {
            scope.launch { evaluateMediaRouterRoute(router, "onRouteUnselected") }
        }

        override fun onRouteChanged(router: MediaRouter, info: MediaRouter.RouteInfo) {
            scope.launch { evaluateMediaRouterRoute(router, "onRouteChanged") }
        }

        override fun onRoutePresentationDisplayChanged(router: MediaRouter, info: MediaRouter.RouteInfo) {
            scope.launch { evaluateMediaRouterRoute(router, "onPresentationDisplayChanged") }
        }
    }

    private val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action ?: return
            when (action) {
                BluetoothHeadset.ACTION_VENDOR_SPECIFIC_HEADSET_EVENT -> {
                    scope.launch { handleVendorHeadsetEvent(context, intent) }
                }
                ACTION_BT_BATTERY_LEVEL_CHANGED -> {
                    scope.launch { handleBatteryLevelBroadcast(context, intent) }
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    scope.launch { handleBluetoothConnection(context, intent, connected = true, source = "ACL_CONNECTED") }
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    scope.launch { handleBluetoothConnection(context, intent, connected = false, source = "ACL_DISCONNECTED") }
                }
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                    if (state == BluetoothProfile.STATE_CONNECTED) {
                        scope.launch { handleBluetoothConnection(context, intent, connected = true, source = "HFP_CONNECTED") }
                    } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                        scope.launch { handleBluetoothConnection(context, intent, connected = false, source = "HFP_DISCONNECTED") }
                    }
                }
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                    if (state == BluetoothProfile.STATE_CONNECTED) {
                        scope.launch { handleBluetoothConnection(context, intent, connected = true, source = "A2DP_CONNECTED") }
                    } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                        scope.launch { handleBluetoothConnection(context, intent, connected = false, source = "A2DP_DISCONNECTED") }
                    }
                }
                UiModeManager.ACTION_ENTER_CAR_MODE -> {
                    scope.launch {
                        uiCarModeActive = true
                        refreshCarActivity(context, source = "ENTER_CAR_MODE", allowPeek = true)
                    }
                }
                UiModeManager.ACTION_EXIT_CAR_MODE -> {
                    scope.launch {
                        uiCarModeActive = false
                        refreshCarActivity(context, source = "EXIT_CAR_MODE", allowPeek = false)
                    }
                }
                ACTION_CAR_CONNECTION_UPDATED -> {
                    scope.launch {
                        queryCarConnectionProvider(context, allowPeek = true)
                    }
                }
            }
        }
    }

    /**
     * Prevents LiveIslandEngine's legacy generic BLUETOOTH pop-up from duplicating an event
     * that is already handled by Group 3 Earbud battery, Car, or Smartwatch.
     */
    @SuppressLint("MissingPermission")
    fun shouldSuppressGenericBluetooth(context: Context, device: BluetoothDevice): Boolean {
        val settings = LiveIslandEngine.state.value.settings
        if (!settings.enabled || !NovaPermissions.isNearbyDevicesGranted(context)) return false
        return when {
            isWatchDevice(device) && settings.isActivityEnabled("watch") -> true
            isCarBluetoothDevice(device) && settings.isActivityEnabled("car") -> true
            isAudioHeadsetOrEarbuds(device) && settings.isActivityEnabled("earbuds") -> true
            else -> false
        }
    }

    fun start(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (started) return
        started = true

        // 1, 4, 5. Register public Bluetooth, Car Mode, and CarConnection broadcasts
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                // Public Bluetooth headset vendor-specific battery events (+IPHONEACCEV, +XEVENT)
                addAction(BluetoothHeadset.ACTION_VENDOR_SPECIFIC_HEADSET_EVENT)
                addCategory(BluetoothHeadset.VENDOR_SPECIFIC_HEADSET_EVENT_COMPANY_ID_CATEGORY + "." + 76)   // Apple (+IPHONEACCEV)
                addCategory(BluetoothHeadset.VENDOR_SPECIFIC_HEADSET_EVENT_COMPANY_ID_CATEGORY + "." + 85)   // Plantronics (+XEVENT)
                addCategory(BluetoothHeadset.VENDOR_SPECIFIC_HEADSET_EVENT_COMPANY_ID_CATEGORY + "." + 117)  // Samsung
                addCategory(BluetoothHeadset.VENDOR_SPECIFIC_HEADSET_EVENT_COMPANY_ID_CATEGORY + "." + 224)  // Google
                addCategory(BluetoothHeadset.VENDOR_SPECIFIC_HEADSET_EVENT_COMPANY_ID_CATEGORY + "." + 301)  // Sony
                addCategory(BluetoothHeadset.VENDOR_SPECIFIC_HEADSET_EVENT_COMPANY_ID_CATEGORY + "." + 10)   // Qualcomm
                addAction(ACTION_BT_BATTERY_LEVEL_CHANGED)
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
                addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
                addAction(UiModeManager.ACTION_ENTER_CAR_MODE)
                addAction(UiModeManager.ACTION_EXIT_CAR_MODE)
                addAction(ACTION_CAR_CONNECTION_UPDATED)
            }
            try {
                ContextCompat.registerReceiver(ctx, broadcastReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
                receiverRegistered = true
            } catch (t: Throwable) {
                receiverRegistered = false
                LumaLog.w(TAG, "registerReceiver failed: ${t.javaClass.simpleName}")
            }
        }

        // 3. Register public MediaRouter callback for Casting
        val mr = try {
            ctx.getSystemService(Context.MEDIA_ROUTER_SERVICE) as? MediaRouter
        } catch (_: Throwable) {
            null
        }
        mediaRouter = mr
        if (mr != null && !mediaRouterRegistered) {
            try {
                mr.addCallback(CAST_ROUTE_TYPES, mediaRouterCallback, MediaRouter.CALLBACK_FLAG_UNFILTERED_EVENTS)
                mediaRouterRegistered = true
                evaluateMediaRouterRoute(mr, "initial", allowPeek = false)
            } catch (t: Throwable) {
                mediaRouterRegistered = false
                LumaLog.w(TAG, "MediaRouter.addCallback failed: ${t.javaClass.simpleName}")
            }
        }

        // 4. Read initial UiModeManager car mode & Android Auto CarConnection content provider
        uiCarModeActive = try {
            val uim = ctx.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            uim?.currentModeType == Configuration.UI_MODE_TYPE_CAR
        } catch (_: Throwable) {
            false
        }
        scope.launch {
            queryCarConnectionProvider(ctx, allowPeek = false)
        }

        updateAllDiagnostics(ctx)
    }

    fun stop() {
        started = false
        val ctx = appContext
        if (receiverRegistered && ctx != null) {
            try {
                ctx.unregisterReceiver(broadcastReceiver)
            } catch (_: Throwable) {
            }
            receiverRegistered = false
        }
        if (mediaRouterRegistered && mediaRouter != null) {
            try {
                mediaRouter?.removeCallback(mediaRouterCallback)
            } catch (_: Throwable) {
            }
            mediaRouterRegistered = false
        }
        earbudsByAddr.clear()
        watchesByAddr.clear()
        activeEarbudAddr = null
        activeWatchAddr = null
        connectedCarBtAddr = null
        connectedCarBtName = null
        carConnectionState = CAR_CONN_NOT_CONNECTED
        uiCarModeActive = false
        routerCastName = null
        routerCastCanStop = false
        remoteMediaCast = null
        carDismissedThisSession = false
        castDismissedThisSession = false
    }

    fun onUserDismissed(kind: ActivityKind) {
        when (kind) {
            ActivityKind.CAR -> carDismissedThisSession = true
            ActivityKind.CASTING -> castDismissedThisSession = true
            else -> Unit
        }
    }

    fun onSettingsUpdated(settings: NovaSettings) {
        val ctx = appContext ?: return
        if (!started || !settings.enabled) return
        if (!settings.isActivityEnabled("earbuds")) {
            LiveIslandEngine.removeBySource(ActivityKind.EARBUDS)
        }
        if (!settings.isActivityEnabled("watch")) {
            LiveIslandEngine.removeBySource(ActivityKind.WATCH)
        }
        if (!settings.isActivityEnabled("car")) {
            LiveIslandEngine.removeBySource(ActivityKind.CAR)
        } else {
            refreshCarActivity(ctx, source = "settings_sync", allowPeek = false)
        }
        if (!settings.isActivityEnabled("casting")) {
            LiveIslandEngine.removeBySource(ActivityKind.CASTING)
        } else {
            publishCastingActivity(source = "settings_sync", allowPeek = false)
        }
        updateAllDiagnostics(ctx)
    }

    /**
     * Called by MediaSessionTracker whenever active sessions update, so PLAYBACK_TYPE_REMOTE
     * casting (Chromecast / Google Cast / remote audio) appears automatically.
     */
    fun onRemoteMediaSessionsUpdated(info: RemoteMediaCastInfo?) {
        scope.launch {
            val prev = remoteMediaCast
            remoteMediaCast = info
            val changed = prev?.packageName != info?.packageName || prev?.title != info?.title || (prev == null) != (info == null)
            if (changed) {
                publishCastingActivity(source = "MediaSession_REMOTE", allowPeek = info != null && prev == null)
            }
        }
    }

    /**
     * Stops casting ONLY using real public APIs:
     * - MediaRouter.selectRoute(defaultRoute) when a non-default route is selected
     * - Remote MediaController.transportControls.stop() when PLAYBACK_TYPE_REMOTE supports ACTION_STOP
     * Returns true if a real stop command was sent.
     */
    fun stopCasting(): Boolean {
        val mr = mediaRouter
        if (mr != null && routerCastName != null && routerCastCanStop) {
            return try {
                val defRoute = mr.defaultRoute
                mr.selectRoute(CAST_ROUTE_TYPES, defRoute)
                ProblemReportStore.recordAccessoryEvent(
                    indicator = "casting",
                    event = "MediaRouter.selectRoute(defaultRoute)",
                    shown = true,
                    reason = "Requested disconnect via public MediaRouter API"
                )
                true
            } catch (t: Throwable) {
                routerCastCanStop = false
                ProblemReportStore.recordAccessoryEvent(
                    indicator = "casting",
                    event = "selectRoute(defaultRoute) failed",
                    shown = false,
                    reason = "${t.javaClass.simpleName}: hiding Stop button"
                )
                publishCastingActivity(source = "stop_failed", allowPeek = false)
                false
            }
        }
        val remote = remoteMediaCast
        if (remote != null && remote.canStop && remote.controller != null) {
            return try {
                remote.controller.transportControls.stop()
                ProblemReportStore.recordAccessoryEvent(
                    indicator = "casting",
                    event = "MediaController.stop() (remote)",
                    shown = true,
                    reason = "Requested remote playback stop via MediaController"
                )
                true
            } catch (t: Throwable) {
                ProblemReportStore.recordAccessoryEvent(
                    indicator = "casting",
                    event = "MediaController.stop() failed",
                    shown = false,
                    reason = t.javaClass.simpleName
                )
                false
            }
        }
        ProblemReportStore.recordAccessoryEvent(
            indicator = "casting",
            event = "stopCasting ignored",
            shown = false,
            reason = "No public disconnect/stop route available"
        )
        return false
    }

    // ==================== 1 & 5: EARBUDS + SMARTWATCH + CAR BLUETOOTH ====================

    @SuppressLint("MissingPermission")
    private fun handleBluetoothConnection(context: Context, intent: Intent, connected: Boolean, source: String) {
        if (!NovaPermissions.isNearbyDevicesGranted(context)) {
            ProblemReportStore.recordAccessoryEvent(
                indicator = "earbuds",
                event = "$source (no BLUETOOTH_CONNECT)",
                shown = false,
                reason = "Nearby devices permission not granted"
            )
            return
        }
        val device = try {
            IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } catch (_: Throwable) {
            null
        } ?: return

        val name = safeDeviceName(device)
        val addr = safeDeviceAddress(device) ?: name ?: return
        val btClass = try {
            device.bluetoothClass
        } catch (_: Throwable) {
            null
        }
        val majorHex = btClass?.majorDeviceClass?.toString(16) ?: "null"
        val devHex = btClass?.deviceClass?.toString(16) ?: "null"

        when {
            isWatchDevice(device) -> {
                handleWatchConnection(context, addr, name, connected, "$source(major=0x$majorHex,dev=0x$devHex)")
            }
            isCarBluetoothDevice(device) -> {
                handleCarBluetoothConnection(context, addr, name, connected, "$source(dev=0x$devHex)")
            }
            isAudioHeadsetOrEarbuds(device) || source.startsWith("HFP_") || source.startsWith("A2DP_") -> {
                handleEarbudConnection(context, addr, name, connected, "$source(major=0x$majorHex,dev=0x$devHex)")
            }
            else -> {
                // Other Bluetooth peripherals (keyboards, mice, etc.) stay with generic Bluetooth if enabled
                ProblemReportStore.recordAccessoryEvent(
                    indicator = "earbuds",
                    event = "$source ignored (major=0x$majorHex,dev=0x$devHex)",
                    shown = false,
                    reason = "Not audio earbuds, car, or wearable class"
                )
            }
        }
    }

    private fun handleEarbudConnection(
        context: Context,
        addr: String,
        name: String?,
        connected: Boolean,
        eventDesc: String
    ) {
        if (name.isNullOrBlank()) {
            ProblemReportStore.recordAccessoryEvent(
                indicator = "earbuds",
                event = "$eventDesc connected=$connected",
                shown = false,
                reason = "Bluetooth device name unavailable — not inventing a name"
            )
            return
        }
        val nowMs = SystemClock.elapsedRealtime()
        val sig = "$addr:$connected"
        if (sig == lastEarbudEventSig && (nowMs - lastEarbudEventMs) < DEBOUNCE_MS) {
            ProblemReportStore.recordAccessoryEvent(
                indicator = "earbuds",
                event = "$eventDesc connected=$connected",
                shown = false,
                reason = "Debounced (<3s reconnect/flicker)"
            )
            return
        }

        val rec = earbudsByAddr.getOrPut(addr) { EarbudRecord(address = addr, name = name) }
        val recUpdated = rec.copy(name = name, connected = connected)
        earbudsByAddr[addr] = recUpdated
        if (connected) {
            activeEarbudAddr = addr
        } else if (activeEarbudAddr == addr) {
            activeEarbudAddr = earbudsByAddr.values.firstOrNull { it.connected }?.address
        }

        updateEarbudsDiag(context)

        val st = LiveIslandEngine.state.value
        if (!st.settings.enabled || !st.settings.isActivityEnabled("earbuds")) {
            ProblemReportStore.recordAccessoryEvent(
                indicator = "earbuds",
                event = "$eventDesc connected=$connected",
                shown = false,
                reason = if (!st.settings.enabled) "LUMA off" else "Earbud battery switch off"
            )
            return
        }

        lastEarbudEventSig = sig
        lastEarbudEventMs = nowMs

        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.EARBUDS,
            sourceKey = "earbuds:$addr",
            data = ActivityData(
                earbudConnected = connected,
                earbudName = name,
                earbudBattery = recUpdated.singleBattery,
                earbudLeftBattery = recUpdated.leftBattery,
                earbudRightBattery = recUpdated.rightBattery,
                earbudCaseBattery = recUpdated.caseBattery,
                settled = false
            ),
            triggerPeek = true
        )
        ProblemReportStore.recordAccessoryEvent(
            indicator = "earbuds",
            event = "$eventDesc connected=$connected batt=${recUpdated.singleBattery ?: "none"}",
            shown = true,
            reason = if (connected) "Earbud pop-up shown" else "Earbud disconnected pop-up shown"
        )
    }

    @SuppressLint("MissingPermission")
    private fun handleVendorHeadsetEvent(context: Context, intent: Intent) {
        if (!NovaPermissions.isNearbyDevicesGranted(context)) {
            ProblemReportStore.recordAccessoryEvent(
                indicator = "earbuds",
                event = "VENDOR_SPECIFIC_HEADSET_EVENT",
                shown = false,
                reason = "Nearby devices permission not granted"
            )
            return
        }
        val cmd = intent.getStringExtra(BluetoothHeadset.EXTRA_VENDOR_SPECIFIC_HEADSET_EVENT_CMD)?.trim().orEmpty()
        val args = intent.extras?.get(BluetoothHeadset.EXTRA_VENDOR_SPECIFIC_HEADSET_EVENT_ARGS) as? Array<*>
        val device = try {
            IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } catch (_: Throwable) {
            null
        }
        if (cmd.isEmpty() || args == null || device == null) {
            ProblemReportStore.recordAccessoryEvent(
                indicator = "earbuds",
                event = "VENDOR_EVENT cmd=${cmd.ifEmpty { "none" }} args=${args?.size ?: 0}",
                shown = false,
                reason = "Missing cmd, args, or device"
            )
            return
        }

        val parsed = parseVendorBatteryEvent(cmd, args)
        if (parsed == null) {
            ProblemReportStore.recordAccessoryEvent(
                indicator = "earbuds",
                event = "VENDOR_EVENT cmd=$cmd args=${args.size}",
                shown = false,
                reason = "No battery values in vendor headset event"
            )
            return
        }

        val name = safeDeviceName(device)
        val addr = safeDeviceAddress(device) ?: name ?: return
        if (name.isNullOrBlank()) return

        if (isWatchDevice(device)) {
            val w = watchesByAddr.getOrPut(addr) { WatchRecord(address = addr, name = name) }
            val updated = w.copy(name = name, connected = true, battery = parsed.single ?: w.battery)
            watchesByAddr[addr] = updated
            activeWatchAddr = addr
            updateWatchDiag(context)
            publishWatchUpdateIfActive(updated, "VENDOR($cmd) batt=${updated.battery ?: "none"}")
            return
        }

        val rec = earbudsByAddr.getOrPut(addr) { EarbudRecord(address = addr, name = name) }
        val updated = rec.copy(
            name = name,
            connected = true,
            singleBattery = parsed.single ?: rec.singleBattery,
            leftBattery = parsed.left ?: rec.leftBattery,
            rightBattery = parsed.right ?: rec.rightBattery,
            caseBattery = parsed.caseBatt ?: rec.caseBattery
        )
        val changed = updated.singleBattery != rec.singleBattery ||
            updated.leftBattery != rec.leftBattery ||
            updated.rightBattery != rec.rightBattery ||
            updated.caseBattery != rec.caseBattery
        earbudsByAddr[addr] = updated
        activeEarbudAddr = addr
        updateEarbudsDiag(context)

        val st = LiveIslandEngine.state.value
        if (!st.settings.enabled || !st.settings.isActivityEnabled("earbuds")) {
            ProblemReportStore.recordAccessoryEvent(
                indicator = "earbuds",
                event = "VENDOR($cmd) single=${updated.singleBattery} L=${updated.leftBattery} R=${updated.rightBattery} C=${updated.caseBattery}",
                shown = false,
                reason = "Earbud battery switch off"
            )
            return
        }

        val nowMs = SystemClock.elapsedRealtime()
        val currentlyShown = st.activities.containsKey(ActivityKind.EARBUDS)
        val allowPeek = changed && (!currentlyShown || (nowMs - lastEarbudEventMs) >= DEBOUNCE_MS)
        if (allowPeek) {
            lastEarbudEventMs = nowMs
            lastEarbudEventSig = "$addr:batt:${updated.singleBattery}:${updated.leftBattery}:${updated.rightBattery}:${updated.caseBattery}"
        }
        if (changed || currentlyShown) {
            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.EARBUDS,
                sourceKey = "earbuds:$addr",
                data = ActivityData(
                    earbudConnected = true,
                    earbudName = updated.name,
                    earbudBattery = updated.singleBattery,
                    earbudLeftBattery = updated.leftBattery,
                    earbudRightBattery = updated.rightBattery,
                    earbudCaseBattery = updated.caseBattery,
                    settled = !allowPeek
                ),
                triggerPeek = allowPeek,
                quiet = !allowPeek
            )
        }
        ProblemReportStore.recordAccessoryEvent(
            indicator = "earbuds",
            event = "VENDOR($cmd) single=${updated.singleBattery} L=${updated.leftBattery} R=${updated.rightBattery} C=${updated.caseBattery}",
            shown = changed || currentlyShown,
            reason = if (allowPeek) "Updated earbud battery & showed pop-up" else "Updated earbud battery quietly"
        )
    }

    @SuppressLint("MissingPermission")
    private fun handleBatteryLevelBroadcast(context: Context, intent: Intent) {
        if (!NovaPermissions.isNearbyDevicesGranted(context)) return
        val level = intent.getIntExtra(EXTRA_BT_BATTERY_LEVEL, -1)
        if (level !in 0..100) return
        val device = try {
            IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } catch (_: Throwable) {
            null
        } ?: return

        val name = safeDeviceName(device) ?: return
        val addr = safeDeviceAddress(device) ?: name

        when {
            isWatchDevice(device) -> {
                val rec = watchesByAddr.getOrPut(addr) { WatchRecord(address = addr, name = name) }
                val changed = rec.battery != level
                val updated = rec.copy(name = name, connected = true, battery = level)
                watchesByAddr[addr] = updated
                activeWatchAddr = addr
                updateWatchDiag(context)
                if (changed) {
                    publishWatchUpdateIfActive(updated, "BATTERY_LEVEL_CHANGED=$level%")
                }
            }
            isAudioHeadsetOrEarbuds(device) -> {
                val rec = earbudsByAddr.getOrPut(addr) { EarbudRecord(address = addr, name = name) }
                val changed = rec.singleBattery != level
                val updated = rec.copy(name = name, connected = true, singleBattery = level)
                earbudsByAddr[addr] = updated
                activeEarbudAddr = addr
                updateEarbudsDiag(context)

                val st = LiveIslandEngine.state.value
                if (!st.settings.enabled || !st.settings.isActivityEnabled("earbuds")) {
                    ProblemReportStore.recordAccessoryEvent(
                        indicator = "earbuds",
                        event = "BATTERY_LEVEL_CHANGED=$level%",
                        shown = false,
                        reason = "Earbud battery switch off"
                    )
                    return
                }
                if (changed && st.activities.containsKey(ActivityKind.EARBUDS)) {
                    LiveIslandEngine.upsertActivity(
                        kind = ActivityKind.EARBUDS,
                        sourceKey = "earbuds:$addr",
                        data = ActivityData(
                            earbudConnected = true,
                            earbudName = updated.name,
                            earbudBattery = updated.singleBattery,
                            earbudLeftBattery = updated.leftBattery,
                            earbudRightBattery = updated.rightBattery,
                            earbudCaseBattery = updated.caseBattery,
                            settled = true
                        ),
                        triggerPeek = false,
                        quiet = true
                    )
                }
                ProblemReportStore.recordAccessoryEvent(
                    indicator = "earbuds",
                    event = "BATTERY_LEVEL_CHANGED=$level%",
                    shown = changed && st.activities.containsKey(ActivityKind.EARBUDS),
                    reason = if (changed) "Recorded reported single battery level" else "Unchanged battery level"
                )
            }
        }
    }

    private data class VendorBatteryResult(
        val single: Int? = null,
        val left: Int? = null,
        val right: Int? = null,
        val caseBatt: Int? = null
    )

    /**
     * Parses real public HFP vendor-specific battery commands:
     * - +IPHONEACCEV: count, key1, val1, key2, val2, ...
     *     key == 1 -> battery level (Apple HFP spec: 0..9 maps to 10%..100%; if vendor sends 0..100 use directly)
     * - +XEVENT: e.g. BATTERY, level, numLevels, ... (Plantronics / Bluetooth HFP)
     * Returns null if no real numeric battery value is present. Never invents L/R/Case.
     */
    private fun parseVendorBatteryEvent(cmd: String, args: Array<*>): VendorBatteryResult? {
        val upperCmd = cmd.uppercase()
        if (upperCmd.contains("IPHONEACCEV")) {
            val ints = args.mapNotNull { anyToInt(it) }
            if (ints.size >= 3) {
                val count = ints[0].coerceAtLeast(0)
                var single: Int? = null
                var i = 1
                var pairs = 0
                while (i + 1 < ints.size && pairs < count) {
                    val key = ints[i]
                    val value = ints[i + 1]
                    if (key == 1) {
                        single = when {
                            value in 0..9 -> (value + 1) * 10
                            value in 10..100 -> value
                            else -> null
                        }
                    }
                    i += 2
                    pairs++
                }
                if (single != null) return VendorBatteryResult(single = single)
            }
        }
        if (upperCmd.contains("XEVENT")) {
            val firstStr = args.firstOrNull()?.toString()?.uppercase().orEmpty()
            if (firstStr.contains("BATTERY")) {
                val level = args.getOrNull(1)?.let { anyToInt(it) }
                val numLevels = args.getOrNull(2)?.let { anyToInt(it) }
                if (level != null) {
                    val pct = when {
                        numLevels != null && numLevels > 1 && level in 0 until numLevels -> {
                            (((level + 1).toFloat() / numLevels.toFloat()) * 100f).toInt().coerceIn(0, 100)
                        }
                        numLevels == 100 && level in 0..100 -> level
                        level in 0..100 -> level
                        else -> null
                    }
                    if (pct != null) return VendorBatteryResult(single = pct)
                }
            }
        }
        return null
    }

    private fun anyToInt(v: Any?): Int? = when (v) {
        is Int -> v
        is Number -> v.toInt()
        is String -> v.trim().toIntOrNull()
        else -> null
    }

    // ==================== 5. SMARTWATCH ====================

    private fun handleWatchConnection(
        context: Context,
        addr: String,
        name: String?,
        connected: Boolean,
        eventDesc: String
    ) {
        if (name.isNullOrBlank()) {
            ProblemReportStore.recordAccessoryEvent(
                indicator = "watch",
                event = "$eventDesc connected=$connected",
                shown = false,
                reason = "Wearable name unavailable — not inventing a name"
            )
            return
        }
        val nowMs = SystemClock.elapsedRealtime()
        val sig = "$addr:$connected"
        if (sig == lastWatchEventSig && (nowMs - lastWatchEventMs) < DEBOUNCE_MS) {
            ProblemReportStore.recordAccessoryEvent(
                indicator = "watch",
                event = "$eventDesc connected=$connected",
                shown = false,
                reason = "Debounced (<3s reconnect/flicker)"
            )
            return
        }

        val rec = watchesByAddr.getOrPut(addr) { WatchRecord(address = addr, name = name) }
        val updated = rec.copy(name = name, connected = connected)
        watchesByAddr[addr] = updated
        if (connected) {
            activeWatchAddr = addr
        } else if (activeWatchAddr == addr) {
            activeWatchAddr = watchesByAddr.values.firstOrNull { it.connected }?.address
        }
        updateWatchDiag(context)

        val st = LiveIslandEngine.state.value
        if (!st.settings.enabled || !st.settings.isActivityEnabled("watch")) {
            ProblemReportStore.recordAccessoryEvent(
                indicator = "watch",
                event = "$eventDesc connected=$connected",
                shown = false,
                reason = if (!st.settings.enabled) "LUMA off" else "Smartwatch switch off"
            )
            return
        }

        lastWatchEventSig = sig
        lastWatchEventMs = nowMs

        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.WATCH,
            sourceKey = "watch:$addr",
            data = ActivityData(
                watchConnected = connected,
                watchName = name,
                watchBattery = updated.battery,
                settled = false
            ),
            triggerPeek = true
        )
        ProblemReportStore.recordAccessoryEvent(
            indicator = "watch",
            event = "$eventDesc connected=$connected batt=${updated.battery ?: "none"}",
            shown = true,
            reason = if (connected) "Smartwatch connected pop-up shown (no health data)" else "Smartwatch disconnected pop-up shown"
        )
    }

    private fun publishWatchUpdateIfActive(rec: WatchRecord, eventDesc: String) {
        val st = LiveIslandEngine.state.value
        if (!st.settings.enabled || !st.settings.isActivityEnabled("watch")) {
            ProblemReportStore.recordAccessoryEvent("watch", eventDesc, false, "Smartwatch switch off")
            return
        }
        if (st.activities.containsKey(ActivityKind.WATCH)) {
            LiveIslandEngine.upsertActivity(
                kind = ActivityKind.WATCH,
                sourceKey = "watch:${rec.address}",
                data = ActivityData(
                    watchConnected = rec.connected,
                    watchName = rec.name,
                    watchBattery = rec.battery,
                    settled = true
                ),
                triggerPeek = false,
                quiet = true
            )
            ProblemReportStore.recordAccessoryEvent("watch", eventDesc, true, "Updated smartwatch battery")
        } else {
            ProblemReportStore.recordAccessoryEvent("watch", eventDesc, false, "Battery cached (watch pill not currently open)")
        }
    }

    // ==================== 4. CAR ====================

    private fun handleCarBluetoothConnection(
        context: Context,
        addr: String,
        name: String?,
        connected: Boolean,
        eventDesc: String
    ) {
        if (connected) {
            connectedCarBtAddr = addr
            connectedCarBtName = name?.takeIf { it.isNotBlank() }
            carDismissedThisSession = false
        } else if (connectedCarBtAddr == addr) {
            connectedCarBtAddr = null
            connectedCarBtName = null
        }
        refreshCarActivity(context, source = "$eventDesc(connected=$connected)", allowPeek = connected)
    }

    private suspend fun queryCarConnectionProvider(context: Context, allowPeek: Boolean) {
        val state = withContext(Dispatchers.IO) {
            try {
                val uri = Uri.Builder()
                    .scheme("content")
                    .authority(CAR_CONNECTION_AUTHORITY)
                    .build()
                context.contentResolver.query(
                    uri,
                    arrayOf(CAR_CONNECTION_COLUMN),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val col = cursor.getColumnIndex(CAR_CONNECTION_COLUMN)
                    if (col >= 0 && cursor.moveToFirst()) {
                        cursor.getInt(col)
                    } else {
                        CAR_CONN_NOT_CONNECTED
                    }
                } ?: CAR_CONN_NOT_CONNECTED
            } catch (_: Throwable) {
                CAR_CONN_NOT_CONNECTED
            }
        }
        val prev = carConnectionState
        carConnectionState = state
        if (state != CAR_CONN_NOT_CONNECTED && prev == CAR_CONN_NOT_CONNECTED) {
            carDismissedThisSession = false
        }
        refreshCarActivity(context, source = "CarConnection=$state", allowPeek = allowPeek && state != prev && state != CAR_CONN_NOT_CONNECTED)
    }

    private fun refreshCarActivity(context: Context, source: String, allowPeek: Boolean) {
        val projection = carConnectionState == CAR_CONN_PROJECTION
        val nativeCar = carConnectionState == CAR_CONN_NATIVE
        val btConnected = connectedCarBtAddr != null
        val active = projection || nativeCar || uiCarModeActive || btConnected

        updateCarDiag(context)

        val nowMs = SystemClock.elapsedRealtime()
        val displayName = when {
            !connectedCarBtName.isNullOrBlank() -> connectedCarBtName!!
            projection -> "Android Auto"
            nativeCar -> "Android Automotive"
            uiCarModeActive -> "Car mode"
            else -> ""
        }
        val subtitle = when {
            projection && !connectedCarBtName.isNullOrBlank() -> "Android Auto"
            projection -> "Connected"
            nativeCar -> "Connected"
            btConnected -> "Car audio connected"
            uiCarModeActive -> "Car mode active"
            else -> ""
        }

        val sig = "$active:$displayName:$subtitle"
        if (sig == lastCarSig && (nowMs - lastCarEventMs) < DEBOUNCE_MS) {
            ProblemReportStore.recordAccessoryEvent("car", "$source active=$active", false, "Debounced (<3s)")
            return
        }

        if (!active) {
            carDismissedThisSession = false
            lastCarSig = sig
            lastCarEventMs = nowMs
            LiveIslandEngine.removeBySource(ActivityKind.CAR, "system:car")
            ProblemReportStore.recordAccessoryEvent("car", "$source active=false", false, "Car disconnected — pill removed")
            return
        }

        val st = LiveIslandEngine.state.value
        if (!st.settings.enabled || !st.settings.isActivityEnabled("car")) {
            ProblemReportStore.recordAccessoryEvent("car", "$source active=true", false, "Car switch off")
            return
        }
        if (carDismissedThisSession) {
            ProblemReportStore.recordAccessoryEvent("car", "$source active=true", false, "Dismissed for current car session")
            return
        }

        val shouldPeek = allowPeek && (nowMs - lastCarEventMs >= DEBOUNCE_MS || lastCarSig != sig)
        lastCarSig = sig
        lastCarEventMs = nowMs

        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.CAR,
            sourceKey = "system:car",
            data = ActivityData(
                carConnected = true,
                carName = displayName,
                carSubtitle = subtitle
            ),
            triggerPeek = shouldPeek,
            quiet = !shouldPeek
        )
        ProblemReportStore.recordAccessoryEvent(
            indicator = "car",
            event = "$source active=true (no location/driving data)",
            shown = true,
            reason = if (shouldPeek) "Car pill + pop-up shown" else "Car pill updated quietly"
        )
    }

    // ==================== 3. CASTING ====================

    private fun evaluateMediaRouterRoute(router: MediaRouter, source: String, allowPeek: Boolean = true) {
        val ctx = appContext ?: return
        val selected = try {
            router.getSelectedRoute(CAST_ROUTE_TYPES)
        } catch (_: Throwable) {
            null
        }
        val defaultRoute = try {
            router.defaultRoute
        } catch (_: Throwable) {
            null
        }

        val isCastingRoute = selected != null &&
            selected != defaultRoute &&
            isRemoteOrPresentationRoute(selected)

        val prevName = routerCastName
        if (isCastingRoute && selected != null) {
            val rawName = try {
                selected.getName(ctx)?.toString()?.trim()
            } catch (_: Throwable) {
                null
            }
            routerCastName = rawName?.takeIf { it.isNotBlank() } ?: "External screen"
            routerCastCanStop = defaultRoute != null
            if (prevName == null) castDismissedThisSession = false
        } else {
            routerCastName = null
            routerCastCanStop = false
        }

        publishCastingActivity(source = source, allowPeek = allowPeek && routerCastName != null && prevName == null)
    }

    private fun isRemoteOrPresentationRoute(route: MediaRouter.RouteInfo): Boolean {
        if (route.presentationDisplay != null) return true
        val deviceType = route.deviceType
        if (deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH) return false
        if (deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_TV ||
            deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_SPEAKER
        ) {
            return true
        }
        val supported = route.supportedTypes
        return (supported and MediaRouter.ROUTE_TYPE_LIVE_VIDEO) != 0 && route.playbackType == MediaRouter.RouteInfo.PLAYBACK_TYPE_REMOTE
    }

    private fun publishCastingActivity(source: String, allowPeek: Boolean) {
        val ctx = appContext ?: return
        val activeRouterName = routerCastName
        val remote = remoteMediaCast

        val active = activeRouterName != null || remote != null
        val targetName = activeRouterName ?: remote?.appName ?: ""
        val subtitle = when {
            activeRouterName != null && !remote?.title.isNullOrBlank() -> remote!!.title!!
            activeRouterName != null -> "Screen casting"
            remote != null && !remote.title.isNullOrBlank() -> remote.title
            remote != null -> "Remote playback"
            else -> ""
        }
        val canStop = (activeRouterName != null && routerCastCanStop) || (remote?.canStop == true)

        updateCastingDiag(ctx)

        val nowMs = SystemClock.elapsedRealtime()
        val sig = "$active:$targetName:$subtitle:$canStop"
        if (sig == lastCastSig && (nowMs - lastCastEventMs) < DEBOUNCE_MS) {
            ProblemReportStore.recordAccessoryEvent("casting", "$source active=$active", false, "Debounced (<3s)")
            return
        }

        if (!active) {
            castDismissedThisSession = false
            lastCastSig = sig
            lastCastEventMs = nowMs
            LiveIslandEngine.removeBySource(ActivityKind.CASTING, "system:casting")
            ProblemReportStore.recordAccessoryEvent("casting", "$source active=false", false, "Casting stopped — pill removed")
            return
        }

        val st = LiveIslandEngine.state.value
        if (!st.settings.enabled || !st.settings.isActivityEnabled("casting")) {
            ProblemReportStore.recordAccessoryEvent("casting", "$source active=true", false, "Casting switch off")
            return
        }
        if (castDismissedThisSession) {
            ProblemReportStore.recordAccessoryEvent("casting", "$source active=true", false, "Dismissed for current casting session")
            return
        }

        val shouldPeek = allowPeek && (nowMs - lastCastEventMs >= DEBOUNCE_MS || lastCastSig != sig)
        lastCastSig = sig
        lastCastEventMs = nowMs

        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.CASTING,
            sourceKey = "system:casting",
            data = ActivityData(
                castDeviceName = targetName,
                castSubtitle = subtitle,
                castCanStop = canStop
            ),
            triggerPeek = shouldPeek,
            quiet = !shouldPeek
        )
        ProblemReportStore.recordAccessoryEvent(
            indicator = "casting",
            event = "$source active=true canStop=$canStop",
            shown = true,
            reason = if (shouldPeek) "Casting pill + pop-up shown" else "Casting pill updated"
        )
    }

    // ==================== DEVICE CLASSIFICATION & HELPERS ====================

    @SuppressLint("MissingPermission")
    private fun isWatchDevice(device: BluetoothDevice): Boolean {
        val btClass = try {
            device.bluetoothClass
        } catch (_: Throwable) {
            null
        } ?: return false
        return btClass.majorDeviceClass == BluetoothClass.Device.Major.WEARABLE
    }

    @SuppressLint("MissingPermission")
    private fun isCarBluetoothDevice(device: BluetoothDevice): Boolean {
        val btClass = try {
            device.bluetoothClass
        } catch (_: Throwable) {
            null
        } ?: return false
        return btClass.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO ||
            btClass.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE
    }

    @SuppressLint("MissingPermission")
    private fun isAudioHeadsetOrEarbuds(device: BluetoothDevice): Boolean {
        val btClass = try {
            device.bluetoothClass
        } catch (_: Throwable) {
            null
        } ?: return false
        if (btClass.majorDeviceClass == BluetoothClass.Device.Major.WEARABLE) return false
        if (btClass.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO ||
            btClass.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE
        ) return false
        return btClass.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO ||
            btClass.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET ||
            btClass.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES ||
            btClass.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO ||
            btClass.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO ||
            btClass.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(device: BluetoothDevice): String? = try {
        val alias = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) device.alias else null
        (alias?.takeIf { it.isNotBlank() } ?: device.name)?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: Throwable) {
        null
    }

    @SuppressLint("MissingPermission")
    private fun safeDeviceAddress(device: BluetoothDevice): String? = try {
        device.address?.takeIf { it.isNotBlank() }
    } catch (_: Throwable) {
        null
    }

    private fun hasBluetoothAdapter(context: Context): Boolean = try {
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        (bm?.adapter ?: BluetoothAdapter.getDefaultAdapter()) != null
    } catch (_: Throwable) {
        false
    }

    private fun updateAllDiagnostics(context: Context) {
        updateEarbudsDiag(context)
        updateCastingDiag(context)
        updateCarDiag(context)
        updateWatchDiag(context)
    }

    private fun updateEarbudsDiag(context: Context) {
        val btOk = hasBluetoothAdapter(context)
        val permOk = NovaPermissions.isNearbyDevicesGranted(context)
        val active = activeEarbudAddr?.let { earbudsByAddr[it] }
        ProblemReportStore.updateAccessoryIndicator(
            SystemIndicatorDiag(
                key = "earbuds",
                label = "Earbud battery",
                registered = receiverRegistered && permOk,
                supported = btOk,
                currentState = when {
                    !permOk -> "BLUETOOTH_CONNECT not granted"
                    active?.connected == true -> "connected (batt=${active.singleBattery?.let { "$it%" } ?: "none"})"
                    else -> "idle"
                },
                detail = "HFP +IPHONEACCEV/+XEVENT & BATTERY_LEVEL_CHANGED, 3s debounce"
            )
        )
    }

    private fun updateCastingDiag(context: Context) {
        val active = routerCastName != null || remoteMediaCast != null
        val canStop = (routerCastName != null && routerCastCanStop) || (remoteMediaCast?.canStop == true)
        ProblemReportStore.updateAccessoryIndicator(
            SystemIndicatorDiag(
                key = "casting",
                label = "Casting",
                registered = mediaRouterRegistered,
                supported = mediaRouter != null,
                currentState = if (active) "CASTING (canStop=$canStop)" else "idle",
                detail = "MediaRouter + MediaSession PLAYBACK_TYPE_REMOTE, 3s debounce"
            )
        )
    }

    private fun updateCarDiag(context: Context) {
        val active = carConnectionState != CAR_CONN_NOT_CONNECTED || uiCarModeActive || connectedCarBtAddr != null
        val mode = when {
            carConnectionState == CAR_CONN_PROJECTION -> "Android Auto projection"
            carConnectionState == CAR_CONN_NATIVE -> "Android Automotive"
            connectedCarBtAddr != null -> "Car Bluetooth"
            uiCarModeActive -> "UiMode CAR"
            else -> "idle"
        }
        ProblemReportStore.updateAccessoryIndicator(
            SystemIndicatorDiag(
                key = "car",
                label = "Car",
                registered = receiverRegistered,
                supported = true,
                currentState = if (active) "CONNECTED ($mode)" else "idle",
                detail = "CarConnection provider + UiModeManager + BT car class (no location/driving data)"
            )
        )
    }

    private fun updateWatchDiag(context: Context) {
        val btOk = hasBluetoothAdapter(context)
        val permOk = NovaPermissions.isNearbyDevicesGranted(context)
        val active = activeWatchAddr?.let { watchesByAddr[it] }
        ProblemReportStore.updateAccessoryIndicator(
            SystemIndicatorDiag(
                key = "watch",
                label = "Smartwatch",
                registered = receiverRegistered && permOk,
                supported = btOk,
                currentState = when {
                    !permOk -> "BLUETOOTH_CONNECT not granted"
                    active?.connected == true -> "connected (batt=${active.battery?.let { "$it%" } ?: "none"})"
                    else -> "idle"
                },
                detail = "BluetoothClass.Major.WEARABLE + reported battery (no health data)"
            )
        )
    }
}
