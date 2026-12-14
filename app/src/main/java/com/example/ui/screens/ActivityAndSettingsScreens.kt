package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.model.ActivityKind
import com.example.model.LandscapeMode
import com.example.model.NotifBehaviour
import com.example.model.NotifPreviewMode
import com.example.model.NovaData
import com.example.model.Screen
import com.example.overlay.ChannelPopupTracker
import com.example.overlay.CompanionAccess
import com.example.overlay.GitHubUpdateChecker
import com.example.overlay.HeadsUpSuppressionController
import com.example.overlay.InstalledAppsLoader
import com.example.overlay.NotificationReportStore
import com.example.overlay.NovaNotificationListenerService
import com.example.overlay.NovaPermissions
import com.example.overlay.PrivacyAndSystemMonitor
import com.example.overlay.UpdateCheckState
import com.example.state.ActiveSheet
import com.example.state.NovaUiState
import com.example.state.NovaViewModel
import com.example.ui.components.DotMatrixText
import com.example.ui.components.NovaBadge
import com.example.ui.components.NovaBottomSheet
import com.example.ui.components.NovaBulletList
import com.example.ui.components.NovaButton
import com.example.ui.components.NovaCard
import com.example.ui.components.NovaDivider
import com.example.ui.components.NovaHeader
import com.example.ui.components.NovaIcon
import com.example.ui.components.NovaMono
import com.example.ui.components.NovaProgressRing
import com.example.ui.components.NovaRoundButton
import com.example.ui.components.NovaRow
import com.example.ui.components.NovaSectionHeader
import com.example.ui.components.NovaSegmented
import com.example.ui.components.NovaSlider
import androidx.compose.ui.focus.onFocusChanged
import com.example.ui.components.LocalReduceMotion
import com.example.ui.components.NovaSwitch
import com.example.ui.components.NovaSwitchRow
import com.example.ui.components.lumaHighlightAnchor
import com.example.ui.island.SafeAreaDebugGuide
import com.example.ui.motion.LumaMotion
import com.example.ui.motion.lumaStaggerEnter
import com.example.ui.theme.InterDisplayFontFamily
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.NovaColors
import kotlinx.coroutines.delay

@Composable
fun ActivitiesScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val context = LocalContext.current
    val s = state.settings
    val installed = state.installedApps
    val totalApps = installed.size
    val allowedApps = installed.count { s.isPackageAllowed(it.packageName) }

    val scroll = rememberScrollState()
    val headerCollapse = (scroll.value / 160f).coerceIn(0f, 1f)

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaHeader("Activities", collapseFraction = headerCollapse)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Choose what may appear. Play sends a sample to the Live Capsule.",
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            val hasNfc = remember(context) { PrivacyAndSystemMonitor.hasNfcHardware(context) }
            val orderedActivities = remember(s.activityOrder, hasNfc) {
                val visibleItems = NovaData.ACTIVITY_ITEMS.filter { hasNfc || it.actKey != "nfc" }
                val byKey = visibleItems.associateBy { it.actKey }
                buildList {
                    for (k in s.activityOrder) byKey[k]?.let { add(it) }
                    for (item in visibleItems) {
                        if (none { it.actKey == item.actKey }) add(item)
                    }
                }
            }

            NovaCard(modifier = Modifier.lumaStaggerEnter(0)) {
                NovaRow(
                    iconName = "sliders",
                    title = "Customize music, lyrics & order",
                    subtitle = "Wave style, LRCLIB lyrics, gestures & activity order",
                    showArrow = true,
                    onClick = { vm.go(Screen.CUSTOMIZE) },
                    modifier = Modifier.testTag("activities_customize_row")
                )
            }

            NovaCard(
                modifier = Modifier
                    .lumaStaggerEnter(1)
                    .lumaHighlightAnchor("activities_list", state.highlightAnchor)
            ) {
                orderedActivities.forEachIndexed { idx, item ->
                    val demoArg = if (item.kind == ActivityKind.NOTIF) "mail" else item.kind.name.lowercase()
                    NovaRow(
                        iconName = item.icon,
                        title = item.title,
                        subtitle = item.subtitle,
                        trailing = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                NovaRoundButton(
                                    iconName = "play",
                                    contentDescription = "Preview ${item.title}",
                                    onClick = { vm.runDemo(demoArg) }
                                )
                                val needsNearby = item.actKey == "bluetooth"
                                val needsNotif = NovaViewModel.NOTIF_PERMISSION_ACTIVITIES.contains(item.actKey)
                                val effectiveChecked = s.isActivityEnabled(item.actKey) &&
                                    (!needsNearby || state.isPermGranted("nearby")) &&
                                    (!needsNotif || state.isPermGranted("notif"))
                                NovaSwitch(
                                    checked = effectiveChecked,
                                    onCheckedChange = { v ->
                                        vm.onToggleActivity(item.actKey, v)
                                    },
                                    label = item.title
                                )
                            }
                        }
                    )
                    if (idx < orderedActivities.lastIndex) NovaDivider()
                }
            }

            NovaSectionHeader("Notifications")
            NovaCard {
                NovaRow(
                    iconName = "bell",
                    title = "Notification settings",
                    subtitle = "Previews, timing and privacy",
                    showArrow = true,
                    onClick = { vm.go(Screen.NOTIFICATIONS) },
                    modifier = Modifier.testTag("activities_notif_settings_row")
                )
                NovaDivider()
                NovaRow(
                    iconName = "grid",
                    title = "Choose apps",
                    subtitle = "$allowedApps of $totalApps apps allowed",
                    showArrow = true,
                    onClick = { vm.go(Screen.APPS) },
                    modifier = Modifier.testTag("activities_choose_apps_row")
                )
            }

            NovaSectionHeader("When several are live")
            NovaSegmented(
                options = listOf("1" to "One", "2" to "Two", "3" to "Three"),
                selectedKey = s.maxLive.toString(),
                onSelect = { k -> vm.updateSettings { it.copy(maxLive = k.toIntOrNull() ?: 3) } }
            )
            NovaCard(padded = true) {
                Text(
                    text = "Calls and ringing alarms come first, then short alerts and system notices, video calls, privacy dots and recordings, navigation, rides, flights, transit, workouts, timers, deliveries, file transfers, downloads, music, casting, car, scores, earbuds, watch, rain, hotspot, flashlight and charging. The first sits in the main capsule and the next ones in circles beside it. Tap a circle or swipe the capsule to switch. Hold a circle to expand it. Every activity keeps running while it is not shown.",
                    color = NovaColors.Fg3,
                    fontFamily = InterFontFamily,
                    fontSize = 12.5.sp,
                    lineHeight = 18.5.sp
                )
                NovaButton(
                    text = "Show three at once",
                    iconName = "layers",
                    block = true,
                    onClick = { vm.runStack("three") },
                    modifier = Modifier.testTag("activities_show_three_button")
                )
            }
        }
    }
}

@Composable
fun NotificationsScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val s = state.settings
    val installed = state.installedApps
    val totalApps = installed.size
    val allowedApps = installed.count { s.isPackageAllowed(it.packageName) }

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaHeader("Notifications", showBack = true, onBack = { vm.goBack() })
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NovaCard(modifier = Modifier.lumaStaggerEnter(0)) {
                NovaSwitchRow(
                    iconName = "bell",
                    title = "Show notifications",
                    checked = s.isActivityEnabled("notifications") && state.isPermGranted("notif"),
                    onCheckedChange = { v -> vm.onToggleActivity("notifications", v) }
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NovaButton(
                    text = "Send sample",
                    iconName = "play",
                    onClick = { vm.runDemo("chat") },
                    modifier = Modifier.weight(1f).testTag("notif_send_sample")
                )
                NovaButton(
                    text = "Test a code",
                    iconName = "shield",
                    onClick = { vm.startActivity(ActivityKind.NOTIF) { it.copy(appId = "courier") } },
                    modifier = Modifier.weight(1f).testTag("notif_test_code")
                )
            }

            NovaSectionHeader("Preview")
            NovaSegmented(
                options = NotifPreviewMode.entries.map { it.key to it.label },
                selectedKey = s.preview.key,
                onSelect = { k -> vm.updateSettings { it.copy(preview = NotifPreviewMode.fromKey(k)) } }
            )

            NovaSectionHeader("Behaviour")
            NovaSegmented(
                options = NotifBehaviour.entries.map { it.key to it.label },
                selectedKey = s.behaviour.key,
                onSelect = { k -> vm.updateSettings { it.copy(behaviour = NotifBehaviour.fromKey(k)) } }
            )
            val behavNote = when (s.behaviour) {
                NotifBehaviour.BANNER -> "Expands for ${s.duration} seconds, then clears."
                NotifBehaviour.COMPACT -> "Shows the app icon in the small pill for ${s.duration} seconds. Tap to read."
                NotifBehaviour.SILENT -> "Nothing appears on the Live Capsule. Recent activity still lists it."
            }
            Text(
                text = behavNote,
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            NovaCard {
                NovaSlider(
                    label = "On screen for",
                    valueText = "${s.duration} s",
                    value = s.duration,
                    min = 3,
                    max = 12,
                    onValueChange = { v -> vm.updateSettings { it.copy(duration = v) } }
                )
            }

            NovaSectionHeader("Privacy")
            NovaCard {
                NovaSwitchRow(
                    iconName = "shield",
                    title = "Mask codes",
                    subtitle = "Hides runs of four or more digits",
                    checked = s.hideCodes,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(hideCodes = v) } }
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "eye",
                    title = "Hide content when locked",
                    subtitle = "Lock screen display depends on your phone and may not be available.",
                    checked = s.lockHide,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(lockHide = v) } }
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "moon",
                    title = "Do not disturb",
                    checked = s.dnd,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(dnd = v) } }
                )
                NovaDivider()
                NovaRow(
                    iconName = "power",
                    title = "Preview on a locked screen",
                    subtitle = "Sends a sample while locked",
                    showArrow = true,
                    onClick = { vm.previewOnLockedScreen() }
                )
            }

            val context = LocalContext.current
            val headsUpState by HeadsUpSuppressionController.state.collectAsState()
            val observedChannels by ChannelPopupTracker.channels.collectAsState()
            val reportEntries by NotificationReportStore.report.collectAsState()
            val allowedPoppingCount = observedChannels.count {
                s.isPackageAllowed(it.packageName) && it.canPopOnScreen
            }

            LaunchedEffect(Unit) {
                HeadsUpSuppressionController.sync(context)
            }

            NovaSectionHeader("System pop-ups")
            NovaCard(modifier = Modifier.lumaHighlightAnchor("notif_system_popups", state.highlightAnchor)) {
                NovaSwitchRow(
                    iconName = "belloff",
                    title = "Hide system pop-ups",
                    subtitle = when {
                        !headsUpState.hasGrant && s.onlyIslandPopups ->
                            "Needs the Wi-Fi link again. Tap Connect below"
                        !headsUpState.hasGrant ->
                            "Off. Needs a one-time Wi-Fi link (Android Companion device)"
                        s.onlyIslandPopups && headsUpState.suppressedByNova ->
                            "Active for ${headsUpState.loweredCount} categories of your allowed apps. Calls are never changed"
                        s.onlyIslandPopups && (!headsUpState.islandRunning || !headsUpState.listenerConnected) ->
                            "Paused until LUMA LIVE and notification access are both running. Everything is put back"
                        s.onlyIslandPopups -> "On. Waiting for the next notification from an allowed app"
                        else -> "Off. System pop-ups are normal"
                    },
                    checked = s.onlyIslandPopups && headsUpState.hasGrant,
                    onCheckedChange = { v ->
                        if (v && !headsUpState.hasGrant) {
                            vm.showToast("Tap Connect first")
                        } else {
                            vm.updateSettings { it.copy(onlyIslandPopups = v) }
                            HeadsUpSuppressionController.sync(context, overrideSwitchEnabled = v)
                        }
                    },
                    modifier = Modifier.testTag("notif_only_island_popups_switch")
                )
                NovaDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "What this does: for the apps you allowed, LUMA changes each notification category from \"pops on screen\" to \"default\" (sound stays, no pop-up), so only the Live Capsule shows it. LUMA saves the original setting first and puts everything back when you turn this off, when LUMA LIVE stops or closes, when LUMA crashes (best effort), or when you tap Restore now. Calls are never changed. If you uninstall LUMA while this is on, those categories can stay changed, so turn this off first. Connect asks Android to link LUMA to any Wi-Fi network in the list. Nothing is read from that network.",
                        color = NovaColors.Fg2,
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 17.5.sp
                    )
                    NovaSwitchRow(
                        iconName = "phone",
                        title = "Also hide the call pop-up",
                        subtitle = if (s.hideCallPopup)
                            "On. Only while your phone is unlocked. Put back when the screen locks or turns off"
                        else
                            "Off. Calls show the system pop-up under the Live Capsule",
                        checked = s.hideCallPopup && headsUpState.hasGrant,
                        onCheckedChange = { v ->
                            if (v && !headsUpState.hasGrant) {
                                vm.showToast("Tap Connect first")
                            } else {
                                vm.updateSettings { it.copy(hideCallPopup = v) }
                                HeadsUpSuppressionController.sync(context)
                            }
                        },
                        modifier = Modifier.testTag("notif_hide_call_popup_switch")
                    )
                    Text(
                        text = "The first call after turning this on can still show the system pop-up once, because LUMA learns the call category from that call. The phone still rings, the Live Capsule shows Answer and Decline, and the lock-screen call screen is never changed.",
                        color = NovaColors.Fg2,
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 17.5.sp
                    )
                    if (headsUpState.needsReconnect) {
                        Text(
                            text = "The Wi-Fi link is gone. Tap Connect to set it up again.",
                            color = NovaColors.Warn,
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp
                        )
                    }
                    if (!headsUpState.lastError.isNullOrBlank()) {
                        Text(
                            text = "Warning: ${headsUpState.lastError}",
                            color = NovaColors.Warn,
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!headsUpState.hasGrant) {
                            NovaButton(
                                text = "Connect",
                                small = true,
                                primary = true,
                                onClick = {
                                    CompanionAccess.startAssociation(context) { e ->
                                        if (e != null) vm.showToast(e)
                                    }
                                },
                                modifier = Modifier.testTag("notif_companion_connect")
                            )
                        }
                        NovaButton(
                            text = "Restore now",
                            small = true,
                            onClick = {
                                vm.updateSettings { it.copy(onlyIslandPopups = false, hideCallPopup = false) }
                                HeadsUpSuppressionController.sync(context, overrideSwitchEnabled = false)
                                vm.showToast("Putting pop-ups back")
                            },
                            modifier = Modifier.testTag("notif_restore_popups")
                        )
                    }
                }
                NovaDivider()
                NovaRow(
                    iconName = "belloff",
                    title = "Stop double pop-ups",
                    subtitle = if (allowedPoppingCount > 0) {
                        "$allowedPoppingCount ${if (allowedPoppingCount == 1) "category" else "categories"} can still pop on screen"
                    } else {
                        "Turn off system pop-ups per app"
                    },
                    showArrow = true,
                    onClick = { vm.go(Screen.STOP_DOUBLE_POPUPS) },
                    modifier = Modifier.testTag("notif_stop_double_popups")
                )
                NovaDivider()
                NovaRow(
                    iconName = "bag",
                    title = "Delivery apps",
                    subtitle = "Detected food, grocery and parcel apps",
                    showArrow = true,
                    onClick = { vm.go(Screen.DELIVERY_APPS) },
                    modifier = Modifier.testTag("notif_delivery_apps")
                )
            }

            NovaCard {
                NovaRow(
                    iconName = "grid",
                    title = "Choose apps",
                    subtitle = "$allowedApps of $totalApps apps allowed",
                    showArrow = true,
                    onClick = { vm.go(Screen.APPS) }
                )
                NovaDivider()
                NovaRow(
                    iconName = "info",
                    title = "Notification report",
                    subtitle = if (reportEntries.isEmpty()) {
                        "Recent notification metadata (in memory only)"
                    } else {
                        "${reportEntries.size} recent entries · metadata only"
                    },
                    showArrow = true,
                    onClick = { vm.go(Screen.NOTIFICATION_REPORT) },
                    modifier = Modifier.testTag("notif_report_row")
                )
            }
        }
    }
}

@Composable
fun StopDoublePopupsScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val context = LocalContext.current
    val s = state.settings
    val allObserved by ChannelPopupTracker.channels.collectAsState()
    val notifAccessGranted = state.isPermGranted("notif")

    LaunchedEffect(Unit) {
        NovaNotificationListenerService.instance?.refreshObservedChannels()
    }

    val allowedObserved = allObserved.filter { s.isPackageAllowed(it.packageName) }
    val poppingList = allowedObserved.filter { it.canPopOnScreen }
    val quietList = allowedObserved.filter { !it.canPopOnScreen }

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaHeader("Stop double pop-ups", showBack = true, onBack = { vm.goBack() })
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Turn off Android’s “Pop on screen” for each category so only LUMA pops up. The Live Capsule still shows these notifications after you lower their pop-up setting. LUMA never changes settings, cancels notifications, or touches Do Not Disturb for you.",
                color = NovaColors.Fg2,
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            NovaCard {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    NovaIcon("phone", size = 18.dp, tint = NovaColors.Warn)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Be careful with call categories",
                            color = NovaColors.Warn,
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = "Turning off call pop-ups means incoming call alerts depend on LUMA. Keep system call pop-ups on if you want Android’s own banner as backup.",
                            color = NovaColors.Fg2,
                            fontFamily = InterFontFamily,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            if (!notifAccessGranted) {
                NovaCard {
                    NovaRow(
                        iconName = "bell",
                        title = "Notification access is off",
                        subtitle = "Turn it on so LUMA can see which categories pop on screen",
                        trailing = {
                            NovaButton(
                                text = "Turn on",
                                small = true,
                                primary = true,
                                onClick = { vm.go(Screen.PERMISSIONS) }
                            )
                        }
                    )
                }
            }

            NovaSectionHeader(
                title = "Can still pop on screen",
                actionLabel = "${poppingList.size}"
            )
            NovaCard {
                if (poppingList.isEmpty()) {
                    Text(
                        text = if (allowedObserved.isEmpty()) {
                            "No categories seen yet. LUMA lists an allowed app here only after it has seen a notification from that app."
                        } else {
                            "None of the allowed categories LUMA has seen can still pop on screen."
                        },
                        color = NovaColors.Fg3,
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp)
                    )
                } else {
                    poppingList.forEachIndexed { idx, ch ->
                        val iconBmp = remember(ch.packageName) {
                            InstalledAppsLoader.getAppIconBitmap(context, ch.packageName)
                        }
                        val sub = buildString {
                            append(ch.channelName)
                            append(" · ")
                            append(ch.importanceLabel())
                            if (ch.isCallChannel) append(" · Calls will depend on Live Capsule")
                            if (!ch.hasActiveNotificationNow) append(" · re-checks on next alert")
                        }
                        NovaRow(
                            lead = {
                                if (iconBmp != null) {
                                    Image(
                                        bitmap = iconBmp.asImageBitmap(),
                                        contentDescription = ch.appLabel,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(NovaColors.Surface2),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            ch.appLabel.take(1).uppercase(),
                                            color = NovaColors.Fg,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            },
                            title = ch.appLabel,
                            subtitle = sub,
                            showArrow = true,
                            onClick = {
                                val ok = NovaPermissions.openChannelNotificationSettings(
                                    context,
                                    ch.packageName,
                                    ch.channelId
                                )
                                if (!ok) {
                                    vm.showToast("Could not open notification settings for ${ch.appLabel}")
                                }
                            },
                            modifier = Modifier.testTag("double_popup_row_${ch.packageName}_${idx}")
                        )
                        if (idx < poppingList.lastIndex) NovaDivider()
                    }
                }
            }

            if (quietList.isNotEmpty()) {
                NovaSectionHeader(
                    title = "Won’t pop on screen",
                    actionLabel = "${quietList.size}"
                )
                NovaCard {
                    quietList.forEachIndexed { idx, ch ->
                        val iconBmp = remember(ch.packageName) {
                            InstalledAppsLoader.getAppIconBitmap(context, ch.packageName)
                        }
                        NovaRow(
                            lead = {
                                if (iconBmp != null) {
                                    Image(
                                        bitmap = iconBmp.asImageBitmap(),
                                        contentDescription = ch.appLabel,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(NovaColors.Surface2),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            ch.appLabel.take(1).uppercase(),
                                            color = NovaColors.Fg,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            },
                            title = ch.appLabel,
                            subtitle = "${ch.channelName} · ${ch.importanceLabel()}",
                            trailing = { NovaBadge("Capsule only", state = "ok") },
                            onClick = {
                                NovaPermissions.openChannelNotificationSettings(
                                    context,
                                    ch.packageName,
                                    ch.channelId
                                )
                            }
                        )
                        if (idx < quietList.lastIndex) NovaDivider()
                    }
                }
            }

            Text(
                text = "LUMA lists an app only after it sees a notification from an allowed app. Tap any row to open Android’s category settings, turn off “Pop on screen”, and return here to check again.",
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
fun AppSelectionScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val context = LocalContext.current
    val s = state.settings
    val installed = state.installedApps
    val allowedCount = installed.count { s.isPackageAllowed(it.packageName) }
    val q = state.appQuery.trim().lowercase()
    val filtered = installed.filter { a ->
        val matchesQuery = q.isEmpty() ||
            a.label.lowercase().contains(q) ||
            a.category.lowercase().contains(q) ||
            a.packageName.lowercase().contains(q)
        val matchesFilter = when (state.appFilter) {
            "on" -> s.isPackageAllowed(a.packageName)
            "off" -> !s.isPackageAllowed(a.packageName)
            else -> true
        }
        matchesQuery && matchesFilter
    }

    val reduceMotion = LocalReduceMotion.current
    var searchFocused by remember { mutableStateOf(false) }
    val searchBorderColor by animateColorAsState(
        targetValue = if (searchFocused) NovaColors.AppAccent.copy(alpha = 0.75f) else Color.Transparent,
        animationSpec = LumaMotion.micro(reduceMotion),
        label = "appsSearchFocusBorder"
    )

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaHeader("Choose apps", showBack = true, onBack = { vm.goBack() })
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = screenScrollPadding(state.isLandscape)
        ) {
            item(key = "apps_search_controls") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .lumaStaggerEnter(0),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Apple-style search bar with smooth focus outline
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 42.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(NovaColors.Fill)
                            .border(1.dp, searchBorderColor, RoundedCornerShape(11.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NovaIcon("search", size = 16.dp, tint = if (searchFocused) NovaColors.AppAccent else NovaColors.Fg3)
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (state.appQuery.isEmpty()) {
                                Text("Search apps", color = NovaColors.Fg3, fontSize = 15.sp)
                            }
                            BasicTextField(
                                value = state.appQuery,
                                onValueChange = { vm.setAppQuery(it) },
                                singleLine = true,
                                textStyle = TextStyle(color = NovaColors.Fg, fontSize = 15.sp, fontFamily = InterFontFamily),
                                cursorBrush = SolidColor(NovaColors.AppAccent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { searchFocused = it.isFocused }
                                    .testTag("apps_search_input")
                            )
                        }
                    }

                    NovaSegmented(
                        options = listOf("all" to "All", "on" to "Allowed", "off" to "Blocked"),
                        selectedKey = state.appFilter,
                        onSelect = { vm.setAppFilter(it) }
                    )

                    NovaSectionHeader(
                        title = "$allowedCount of ${installed.size} apps allowed",
                        extra = {
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text(
                                    text = "Allow all",
                                    color = NovaColors.AppAccent,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.clickable(onClick = { vm.setAllAppsAllowed(true) }).testTag("apps_allow_all")
                                )
                                Text(
                                    text = "Block all",
                                    color = NovaColors.AppAccent,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.clickable(onClick = { vm.setAllAppsAllowed(false) }).testTag("apps_block_all")
                                )
                            }
                        }
                    )
                }
            }

            if (installed.isEmpty()) {
                item(key = "apps_loading") {
                    NovaCard {
                        Text(
                            text = "Loading apps installed on this phone…",
                            color = NovaColors.Fg3,
                            fontSize = 13.5.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp)
                        )
                    }
                }
            } else if (filtered.isEmpty()) {
                item(key = "apps_empty") {
                    NovaCard {
                        Text(
                            text = "No apps match. Clear the search or change the filter.",
                            color = NovaColors.Fg3,
                            fontSize = 13.5.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(filtered, key = { _, app -> app.packageName }) { idx, app ->
                    val isFirst = idx == 0
                    val isLast = idx == filtered.lastIndex
                    val itemShape = RoundedCornerShape(
                        topStart = if (isFirst) 20.dp else 0.dp,
                        topEnd = if (isFirst) 20.dp else 0.dp,
                        bottomStart = if (isLast) 20.dp else 0.dp,
                        bottomEnd = if (isLast) 20.dp else 0.dp
                    )
                    val iconBmp = remember(app.packageName) {
                        InstalledAppsLoader.getAppIconBitmap(context, app.packageName, sizePx = 96)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = LumaMotion.itemFadeInSpec(reduceMotion),
                                placementSpec = LumaMotion.itemPlacementSpec(reduceMotion),
                                fadeOutSpec = LumaMotion.itemFadeOutSpec(reduceMotion)
                            )
                            .clip(itemShape)
                            .background(NovaColors.Surface1)
                    ) {
                        NovaRow(
                            lead = {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(NovaColors.Surface2),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (iconBmp != null) {
                                        Image(
                                            bitmap = iconBmp.asImageBitmap(),
                                            contentDescription = app.label,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = app.label.take(1).uppercase(),
                                            color = NovaColors.Fg,
                                            fontFamily = InterDisplayFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            },
                            title = app.label,
                            subtitle = app.category,
                            trailing = {
                                NovaSwitch(
                                    checked = s.isPackageAllowed(app.packageName),
                                    onCheckedChange = { v ->
                                        vm.setPackageAllowed(app.packageName, v)
                                    },
                                    label = "Allow ${app.label}"
                                )
                            }
                        )
                        if (!isLast) NovaDivider()
                    }
                }
            }

            item(key = "apps_footer") {
                Text(
                    text = "Only apps switched on here can appear on the Live Capsule over other apps. Phone, music, messaging, clock and recorder apps are included.",
                    color = NovaColors.Fg3,
                    fontFamily = InterFontFamily,
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp)
                )
            }
        }
    }
}

@Composable
fun PermissionsScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val grantable = NovaData.GRANTABLE_PERMS
    val grantedCount = grantable.count { state.isPermGranted(it.id) }
    val groups = listOf(
        "Required" to "Required",
        "Included" to "Included with notification access",
        "Recommended" to "Recommended",
        "Optional" to "Optional"
    )

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaHeader("Permissions", showBack = true, onBack = { vm.goBack() })
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Each permission opens its Android setting or prompt. LUMA never changes a permission without your approval.",
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            NovaCard(modifier = Modifier.lumaStaggerEnter(0)) {
                NovaRow(
                    lead = { NovaProgressRing(grantedCount, grantable.size) },
                    title = "Permission status",
                    subtitle = "$grantedCount of ${grantable.size} granted on this phone"
                )
            }

            groups.forEachIndexed { groupIdx, (level, headerTitle) ->
                val items = NovaData.PERMS.filter { it.level == level }
                if (items.isNotEmpty()) {
                    NovaSectionHeader(headerTitle)
                    NovaCard(modifier = Modifier.lumaStaggerEnter(groupIdx + 1)) {
                        items.forEachIndexed { idx, p ->
                            val ok = state.isPermGranted(p.id)
                            NovaRow(
                                iconName = p.icon,
                                title = p.name,
                                showArrow = true,
                                onClick = { vm.openSheet(ActiveSheet.Permission(p.id)) },
                                subtitleContent = {
                                    Row(
                                        modifier = Modifier.padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        NovaBadge(if (ok) "Granted" else "Not granted", if (ok) "ok" else "no")
                                        NovaBadge(p.level)
                                    }
                                }
                            )
                            if (idx < items.lastIndex) NovaDivider()
                        }
                    }
                }
            }

            NovaSectionHeader("Blocked by Android?")
            NovaCard {
                NovaRow(
                    iconName = "info",
                    title = "Restricted settings",
                    subtitle = "When a switch is greyed out",
                    showArrow = true,
                    onClick = { vm.openSheet(ActiveSheet.RestrictedSettings) }
                )
            }
        }
    }
}

@Composable
fun SettingsScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val s = state.settings
    val grantable = NovaData.GRANTABLE_PERMS
    val grantedCount = grantable.count { state.isPermGranted(it.id) }

    val scroll = rememberScrollState()
    val headerCollapse = (scroll.value / 160f).coerceIn(0f, 1f)

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaHeader("Settings", collapseFraction = headerCollapse)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NovaSectionHeader("Permissions")
            NovaCard(modifier = Modifier.lumaStaggerEnter(0)) {
                NovaRow(
                    iconName = "shield",
                    title = "Manage permissions",
                    subtitle = "$grantedCount of ${grantable.size} granted",
                    showArrow = true,
                    onClick = { vm.go(Screen.PERMISSIONS) },
                    modifier = Modifier.testTag("settings_permissions_row")
                )
                NovaDivider()
                NovaRow(
                    iconName = "layers",
                    title = "Overlay access",
                    subtitle = if (state.isPermGranted("overlay")) "Granted" else "Not granted",
                    showArrow = true,
                    onClick = { vm.openSheet(ActiveSheet.Permission("overlay")) }
                )
                NovaDivider()
                NovaRow(
                    iconName = "bell",
                    title = "Notification access",
                    subtitle = if (state.isPermGranted("notif")) "Granted" else "Not granted",
                    showArrow = true,
                    onClick = { vm.openSheet(ActiveSheet.Permission("notif")) }
                )
                NovaDivider()
                NovaRow(
                    iconName = "battery",
                    title = "Battery optimisation",
                    subtitle = "How to keep LUMA LIVE running",
                    showArrow = true,
                    onClick = { vm.openSheet(ActiveSheet.BatteryGuide) }
                )
            }

            NovaSectionHeader("Overlay")
            NovaCard(modifier = Modifier.lumaStaggerEnter(1)) {
                NovaSwitchRow(
                    iconName = "power",
                    title = "LUMA",
                    checked = s.enabled,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(enabled = v) } }
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "eye",
                    title = "Show when idle",
                    subtitle = "Keep a small pill around the camera",
                    checked = s.showIdle,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(showIdle = v) } }
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "info",
                    title = "Label sample events",
                    subtitle = "Marks demonstrations when opened",
                    checked = s.sampleTag,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(sampleTag = v) } }
                )
                NovaDivider()
                NovaRow(
                    iconName = "target",
                    title = "Position and size",
                    subtitle = "Camera cutout, size and status icons",
                    showArrow = true,
                    onClick = { vm.go(Screen.POSITION) }
                )
            }

            NovaSectionHeader("In landscape")
            NovaSegmented(
                options = LandscapeMode.entries.map { it.key to it.label },
                selectedKey = s.land.key,
                onSelect = { k -> vm.updateSettings { it.copy(land = LandscapeMode.fromKey(k)) } }
            )
            val restDesc = when (s.land) {
                LandscapeMode.CAMERA -> "Rests as a quiet upright pill beside the camera."
                LandscapeMode.TOP -> "Rests as a quiet flat pill at the top centre."
                LandscapeMode.HIDE -> "Nothing is drawn until there is something to show."
            }
            val alertDesc = when {
                s.landAlerts -> "Important alerts appear at the top for a few seconds. They can’t be tapped."
                s.land == LandscapeMode.HIDE -> "Alerts are off too."
                else -> "No alerts while sideways."
            }
            Text(
                text = "$restDesc $alertDesc",
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            NovaCard {
                NovaSwitchRow(
                    iconName = "bell",
                    title = "Important alerts in landscape",
                    subtitle = "Calls, missed calls, messages, deliveries",
                    checked = s.landAlerts,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(landAlerts = v) } }
                )
            }

            NovaSectionHeader("Startup")
            NovaCard {
                NovaSwitchRow(
                    iconName = "power",
                    title = "Start after restart",
                    subtitle = "Where Android allows it",
                    checked = s.bootStart,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(bootStart = v) } }
                )
            }

            NovaSectionHeader("Preferences")
            NovaCard {
                NovaRow(
                    iconName = "pulse",
                    title = "Animation",
                    showArrow = true,
                    onClick = { vm.go(Screen.MOTION) }
                )
                NovaDivider()
                NovaRow(
                    iconName = "bell",
                    title = "Notifications",
                    showArrow = true,
                    onClick = { vm.go(Screen.NOTIFICATIONS) }
                )
            }

            NovaSectionHeader("Help")
            NovaCard {
                NovaRow(
                    iconName = "wrench",
                    title = "Troubleshooting",
                    subtitle = "Check why the Live Capsule isn’t showing",
                    showArrow = true,
                    onClick = { vm.openSheet(ActiveSheet.Troubleshooting) }
                )
                NovaDivider()
                NovaRow(
                    iconName = "play",
                    title = "Replay introduction",
                    showArrow = true,
                    onClick = { vm.replayIntro() }
                )
                NovaDivider()
                NovaRow(
                    iconName = "replay",
                    title = "Reset settings",
                    subtitle = "Restore every setting",
                    showArrow = true,
                    onClick = { vm.openSheet(ActiveSheet.ResetConfirm) }
                )
            }

            NovaSectionHeader("LUMA")
            NovaCard {
                NovaRow(
                    iconName = "info",
                    title = "Version",
                    subtitle = BuildConfig.VERSION_NAME,
                    onClick = { vm.showToast("LUMA ${BuildConfig.VERSION_NAME}") }
                )
                NovaDivider()
                NovaRow(
                    iconName = "info",
                    title = "About LUMA",
                    showArrow = true,
                    onClick = { vm.go(Screen.ABOUT) },
                    modifier = Modifier.testTag("settings_about_row")
                )
            }
        }
    }
}

@Composable
fun AboutScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaHeader("About", showBack = true, onBack = { vm.goBack() })
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val context = LocalContext.current
            val s = state.settings
            val updateState by GitHubUpdateChecker.state.collectAsState()
            var repoDraft by remember(s.githubRepo) { mutableStateOf(s.githubRepo) }

            NovaCard(padded = true, modifier = Modifier.lumaStaggerEnter(0)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black)
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.luma_logo),
                            contentDescription = "LUMA",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(width = 190.dp, height = 100.dp)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "LUMA",
                            color = NovaColors.Fg,
                            fontFamily = InterDisplayFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 19.sp
                        )
                        Text(
                            text = "Version ${BuildConfig.VERSION_NAME}",
                            color = NovaColors.Fg3,
                            fontSize = 12.5.sp
                        )
                    }
                    Text(
                        text = "LUMA LIVE brings notifications, music, calls, charging information and supported live activities together in one interactive capsule on your Android device.",
                        color = NovaColors.Fg2,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
                NovaDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "LUMA",
                            color = NovaColors.Fg,
                            fontFamily = InterDisplayFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = "Live · Unified · Mobile · Assistant",
                            color = NovaColors.Fg3,
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "NARVO STUDIO",
                            color = NovaColors.Fg,
                            fontFamily = InterDisplayFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = "Narrative · Artistry · Research · Vision · Originality",
                            color = NovaColors.Fg3,
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                        Text(
                            text = "Dream. Create. Share.",
                            color = NovaColors.Fg2,
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.5.sp,
                            lineHeight = 17.5.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Navigation route window",
                            color = NovaColors.Fg,
                            fontFamily = InterDisplayFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = "Route window shows the next manoeuvre. Drawn from the manoeuvre in your navigation notification—not real road geometry—with no routing server, no GPS and no API key.",
                            color = NovaColors.Fg2,
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 17.5.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }

            NovaSectionHeader("Updates (GitHub Releases)")
            NovaCard(padded = true, modifier = Modifier.lumaStaggerEnter(1)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Check your GitHub repository for newer APK releases. LUMA opens the release or APK download link in your browser—it never downloads or runs code in the background.",
                        color = NovaColors.Fg2,
                        fontFamily = InterFontFamily,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 42.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(NovaColors.Fill)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (repoDraft.isEmpty()) {
                                Text("owner/repo (e.g. yourname/luma)", color = NovaColors.Fg3, fontSize = 14.sp)
                            }
                            BasicTextField(
                                value = repoDraft,
                                onValueChange = { next ->
                                    repoDraft = next
                                    val cleaned = GitHubUpdateChecker.sanitizeRepo(next)
                                    vm.updateSettings { it.copy(githubRepo = cleaned) }
                                },
                                singleLine = true,
                                textStyle = TextStyle(color = NovaColors.Fg, fontSize = 14.sp, fontFamily = InterFontFamily),
                                cursorBrush = SolidColor(NovaColors.AppAccent),
                                modifier = Modifier.fillMaxWidth().testTag("about_github_repo_input")
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NovaButton(
                            text = if (updateState is UpdateCheckState.Checking) "Checking…" else "Check for updates",
                            primary = true,
                            small = true,
                            onClick = {
                                val cleaned = GitHubUpdateChecker.sanitizeRepo(repoDraft)
                                vm.updateSettings { it.copy(githubRepo = cleaned) }
                                GitHubUpdateChecker.checkNow(cleaned)
                            },
                            modifier = Modifier.testTag("about_check_updates_btn")
                        )
                        if (GitHubUpdateChecker.isValidRepo(repoDraft)) {
                            NovaButton(
                                text = "Open releases",
                                small = true,
                                onClick = {
                                    val cleaned = GitHubUpdateChecker.sanitizeRepo(repoDraft)
                                    GitHubUpdateChecker.openReleaseUrl(context, "https://github.com/$cleaned/releases")
                                }
                            )
                        }
                    }

                    when (val st = updateState) {
                        is UpdateCheckState.Idle -> Unit
                        is UpdateCheckState.Checking -> {
                            Text("Contacting GitHub Releases API…", color = NovaColors.Fg3, fontSize = 12.5.sp)
                        }
                        is UpdateCheckState.NoRepoConfigured -> {
                            Text(
                                "Enter your GitHub repository as owner/repo above to check for new releases.",
                                color = NovaColors.Warn,
                                fontSize = 12.5.sp
                            )
                        }
                        is UpdateCheckState.UpToDate -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                NovaBadge("Up to date", state = "ok")
                                Text(
                                    "Installed v${st.currentVersion} · latest ${st.latestTag}",
                                    color = NovaColors.Fg2,
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                        is UpdateCheckState.UpdateAvailable -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(NovaColors.Surface2)
                                    .border(1.dp, NovaColors.Live.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    NovaBadge("Update available", state = "ok")
                                    Text(
                                        "${st.release.tagName} (you have v${st.currentVersion})",
                                        color = NovaColors.Fg,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                }
                                if (st.release.notes.isNotBlank()) {
                                    Text(
                                        st.release.notes.take(360),
                                        color = NovaColors.Fg2,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (st.release.apkDownloadUrl != null) {
                                        NovaButton(
                                            text = "Download APK",
                                            primary = true,
                                            small = true,
                                            onClick = { GitHubUpdateChecker.openReleaseUrl(context, st.release.apkDownloadUrl) },
                                            modifier = Modifier.testTag("about_download_apk_btn")
                                        )
                                    }
                                    NovaButton(
                                        text = "View release",
                                        small = true,
                                        onClick = { GitHubUpdateChecker.openReleaseUrl(context, st.release.htmlUrl) }
                                    )
                                }
                            }
                        }
                        is UpdateCheckState.Error -> {
                            Text(st.message, color = NovaColors.Warn, fontSize = 12.5.sp)
                        }
                    }
                }
            }

            NovaCard(modifier = Modifier.lumaStaggerEnter(2)) {
                NovaRow(
                    iconName = "layers",
                    title = "The Art & The Artist",
                    subtitle = "The story behind LUMA and NARVO STUDIO",
                    showArrow = true,
                    onClick = { vm.openStoryFromAbout() },
                    modifier = Modifier.testTag("about_story_row")
                )
                NovaDivider()
                NovaRow(
                    iconName = "info",
                    title = "What’s new",
                    subtitle = "Release notes for LUMA ${BuildConfig.VERSION_NAME}",
                    showArrow = true,
                    onClick = { vm.go(Screen.WHATS_NEW) },
                    modifier = Modifier.testTag("about_whats_new_row")
                )
                NovaDivider()
                NovaRow(
                    iconName = "shield",
                    title = "Privacy",
                    subtitle = "What stays on your phone and what is optional",
                    showArrow = true,
                    onClick = { vm.openSheet(ActiveSheet.Info("privacy")) },
                    modifier = Modifier.testTag("about_privacy_row")
                )
                NovaDivider()
                NovaRow(
                    iconName = "info",
                    title = "Open-source licences",
                    showArrow = true,
                    onClick = { vm.openSheet(ActiveSheet.Info("credits")) },
                    modifier = Modifier.testTag("about_licences_row")
                )
                NovaDivider()
                NovaRow(
                    iconName = "shield",
                    title = "Problem report",
                    subtitle = "Live PASS / FAIL checks for navigation, calls & video calls (no personal text)",
                    showArrow = true,
                    onClick = { vm.go(Screen.PROBLEM_REPORT) },
                    modifier = Modifier.testTag("about_problem_report_row")
                )
                NovaDivider()
                NovaRow(
                    iconName = "eye",
                    title = "What demo mode shows",
                    showArrow = true,
                    onClick = { vm.openSheet(ActiveSheet.Info("demo")) }
                )
                NovaDivider()
                NovaRow(
                    iconName = "sliders",
                    title = "Design reference",
                    subtitle = "Colours, type and motion values",
                    showArrow = true,
                    onClick = { vm.openSheet(ActiveSheet.Info("spec")) }
                )
                if (BuildConfig.DEBUG) {
                    val safeAreaGuideOn by SafeAreaDebugGuide.enabled.collectAsState()
                    NovaDivider()
                    NovaRow(
                        iconName = "play",
                        title = "Preview the update pop-up",
                        subtitle = "Debug only · test New / Improved / Fixed / Removed & tap highlight",
                        showArrow = true,
                        onClick = { vm.previewWhatsNewPopupDebug() },
                        modifier = Modifier.testTag("about_preview_whats_new_debug")
                    )
                    NovaDivider()
                    NovaSwitchRow(
                        iconName = "sliders",
                        title = "Show capsule safe-area guide (Debug)",
                        subtitle = "Debug only · draws thin safe-area outline inside compact & notification capsules",
                        checked = safeAreaGuideOn,
                        onCheckedChange = { SafeAreaDebugGuide.setEnabled(it) },
                        modifier = Modifier.testTag("about_safe_area_guide_debug")
                    )
                }
            }

            Text(
                text = "LUMA is an independent creation by NARVO STUDIO. Not affiliated with any phone maker.",
                color = NovaColors.Fg3,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun NovaSheetHost(
    state: NovaUiState,
    vm: NovaViewModel,
    onRequestPermissionAction: (String) -> Unit,
    onOpenAppInfo: () -> Unit
) {
    var retainedSheet by remember { mutableStateOf<ActiveSheet?>(null) }
    val active = state.activeSheet
    if (active != null) {
        retainedSheet = active
    }
    val sheet = active ?: retainedSheet ?: return

    NovaBottomSheet(
        visible = active != null,
        onDismiss = {
            vm.clearPendingActivityPerm()
            vm.closeSheet()
        }
    ) {
        when (sheet) {
            is ActiveSheet.Permission -> {
                val p = NovaData.permById(sheet.permId)
                val ok = state.isPermGranted(p.id)
                val isConnected = NovaPermissions.isPermissionConnected(p.id)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = p.name,
                        color = NovaColors.Fg,
                        fontFamily = InterDisplayFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 21.sp,
                        letterSpacing = (-0.4).sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NovaBadge(if (ok) "Granted" else "Not granted", if (ok) "ok" else "no")
                        NovaBadge(p.level)
                    }
                }
                Text(p.why, color = NovaColors.Fg2, fontSize = 14.sp, lineHeight = 21.sp)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SheetLabeledBullet("eye", "Reads:", p.reads)
                    SheetLabeledBullet("shield", "Never:", p.never)
                }
                Text("Android name: ${p.androidConst}", color = NovaColors.Fg3, fontSize = 12.5.sp)

                if (p.askType == "none") {
                    NovaButton(
                        text = "Review notification access",
                        primary = true,
                        block = true,
                        onClick = { vm.openSheet(ActiveSheet.Permission("notif")) }
                    )
                } else {
                    val primaryLabel = when {
                        !isConnected -> "Not connected yet"
                        ok -> "Review Android setting"
                        p.id == "access" -> "Continue to disclosure"
                        p.askType == "dialog" || p.askType == "battery" -> "Agree and continue"
                        else -> "Agree and open Android setting"
                    }
                    NovaButton(
                        text = primaryLabel,
                        primary = true,
                        block = true,
                        onClick = {
                            when {
                                !isConnected -> {
                                    vm.closeSheet()
                                    vm.showToast("This permission is not required yet")
                                }
                                p.id == "access" && !ok -> {
                                    vm.openSheet(ActiveSheet.AccessibilityDisclosure)
                                }
                                else -> {
                                    vm.closeSheet()
                                    onRequestPermissionAction(p.id)
                                }
                            }
                        }
                    )
                }
                NovaButton(
                    text = if (ok) "Done" else "Not now",
                    block = true,
                    onClick = {
                        vm.clearPendingActivityPerm()
                        vm.closeSheet()
                    }
                )
            }

            ActiveSheet.AccessibilityDisclosure -> {
                SheetTitle("Accessibility overlay disclosure")
                Text(
                    text = "LUMA can optionally use Android’s Accessibility overlay solely to draw the Live Capsule pill in the status bar and camera cutout area.",
                    color = NovaColors.Fg2,
                    fontSize = 14.sp,
                    lineHeight = 21.sp
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SheetLabeledBullet(
                        "eye",
                        "Reads:",
                        "Nothing. Window content access is disabled (canRetrieveWindowContent=\"false\") and no accessibility events are requested."
                    )
                    SheetLabeledBullet(
                        "shield",
                        "Never:",
                        "Reads text on your screen, captures input or passwords, performs taps, or changes device settings."
                    )
                }
                Text(
                    text = "This service is optional and not an accessibility tool. You can leave it off and use Display over other apps instead, or disable it in Android Accessibility settings at any time.",
                    color = NovaColors.Fg3,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp
                )
                NovaButton(
                    text = "Agree and open Accessibility",
                    primary = true,
                    block = true,
                    onClick = {
                        vm.closeSheet()
                        onRequestPermissionAction("access")
                    }
                )
                NovaButton(
                    text = "Not now",
                    block = true,
                    onClick = { vm.closeSheet() }
                )
            }

            ActiveSheet.RestrictedSettings -> {
                SheetTitle("Restricted settings")
                Text(
                    text = "On Android 13 and later, apps installed from a file may find notification access greyed out. You can allow it yourself:",
                    color = NovaColors.Fg2,
                    fontSize = 14.sp,
                    lineHeight = 21.sp
                )
                NovaBulletList(
                    listOf(
                        "check" to "Try the switch once so Android shows the block.",
                        "check" to "Open Settings, then Apps, then LUMA.",
                        "check" to "Open the ⋮ menu and choose “Allow restricted settings”.",
                        "check" to "Go back and switch on the permission."
                    )
                )
                Text(
                    text = "Only do this for apps you trust. Menu names vary between phones.",
                    color = NovaColors.Fg3,
                    fontSize = 12.5.sp
                )
                NovaButton(
                    text = "Open App info",
                    primary = true,
                    block = true,
                    onClick = {
                        vm.closeSheet()
                        onOpenAppInfo()
                    }
                )
                NovaButton("Close", block = true, onClick = { vm.closeSheet() })
            }

            ActiveSheet.BatteryGuide -> {
                SheetTitle("Keep LUMA LIVE running")
                Text("Phone makers manage background apps differently.", color = NovaColors.Fg2, fontSize = 14.sp, lineHeight = 21.sp)
                NovaBulletList(
                    listOf(
                        "check" to "Open Settings, then Apps, then LUMA.",
                        "check" to "Choose Battery and select Unrestricted, if offered.",
                        "check" to "If your phone has an auto-start list, allow LUMA.",
                        "check" to "Restart the phone and check that the Live Capsule returns."
                    )
                )
                NovaButton(
                    text = "Review battery permission",
                    primary = true,
                    block = true,
                    onClick = { vm.openSheet(ActiveSheet.Permission("battery")) }
                )
                NovaButton("Close", block = true, onClick = { vm.closeSheet() })
            }

            ActiveSheet.Troubleshooting -> {
                val s = state.settings
                val onActs = s.act.values.count { it }
                val checks = listOf(
                    Triple("LUMA LIVE switched on", s.enabled, "on"),
                    Triple("Overlay access", state.isPermGranted("overlay"), "overlay"),
                    Triple("Notification access", state.isPermGranted("notif"), "notif"),
                    Triple("Unrestricted battery", state.isPermGranted("battery"), "battery"),
                    Triple("$onActs of ${s.act.size} activities enabled", onActs > 0, "acts")
                )
                var running by remember { mutableStateOf(false) }
                var checkedCount by remember { mutableIntStateOf(0) }
                LaunchedEffect(running) {
                    if (running) {
                        checkedCount = 0
                        for (i in 1..checks.size) {
                            delay(320L)
                            checkedCount = i
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SheetTitle("Troubleshooting")
                    Text("Checks your current settings and permissions.", color = NovaColors.Fg3, fontSize = 12.5.sp)
                }
                NovaCard {
                    checks.forEachIndexed { idx, (name, ok, fix) ->
                        val done = idx < checkedCount
                        val icon = if (!done) "wrench" else if (ok) "check" else "x"
                        val sub = when {
                            done -> if (ok) "Looks good" else "Needs attention"
                            running -> "Checking"
                            else -> "Not checked yet"
                        }
                        NovaRow(
                            iconName = icon,
                            title = name,
                            subtitle = sub,
                            trailing = if (done && !ok) {
                                {
                                    NovaButton(
                                        text = "Fix",
                                        small = true,
                                        onClick = {
                                            vm.closeSheet()
                                            when (fix) {
                                                "on" -> {
                                                    vm.updateSettings { it.copy(enabled = true) }
                                                    vm.showToast("LUMA LIVE switched on")
                                                }
                                                "acts" -> vm.go(Screen.ACTIVITIES)
                                                else -> vm.openSheet(ActiveSheet.Permission(fix))
                                            }
                                        }
                                    )
                                }
                            } else null
                        )
                        if (idx < checks.lastIndex) NovaDivider()
                    }
                }
                NovaButton("Run checks", primary = true, block = true, onClick = { running = true })
                NovaButton("Close", block = true, onClick = { vm.closeSheet() })
            }

            ActiveSheet.ResetConfirm -> {
                SheetTitle("Reset settings?")
                Text(
                    text = "Appearance, motion and app choices return to their defaults.",
                    color = NovaColors.Fg2,
                    fontSize = 14.sp,
                    lineHeight = 21.sp
                )
                NovaButton("Reset everything", danger = true, block = true, onClick = { vm.resetAllSettings() })
                NovaButton("Keep my settings", block = true, onClick = { vm.closeSheet() })
            }

            is ActiveSheet.Info -> {
                val info = NovaData.INFO[sheet.key]
                if (info != null) {
                    SheetTitle(info.title)
                    NovaBulletList(info.bullets.map { "check" to it })
                }
                NovaButton("Close", block = true, onClick = { vm.closeSheet() })
            }

            ActiveSheet.RealMapOptIn -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SheetTitle("Show a real map")
                    Text(
                        text = "Streets come from OpenStreetMap through OpenFreeMap, so this needs internet. The map server sees which area is being viewed.",
                        color = NovaColors.Fg3,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SheetLabeledBullet("pin", "My location", "is asked for by Android only while the app is in use, used only to centre this map, and never saved.")
                    NovaBulletList(listOf("info" to "Turn directions and road names in the card stay sample data."))
                }
                NovaButton("Use my location", primary = true, block = true, onClick = {
                    vm.closeSheet()
                    onRequestPermissionAction("location")
                })
                NovaButton("Show India Gate instead", block = true, onClick = { vm.setRealMapMode("sample") })
                NovaButton("Not now", block = true, onClick = { vm.closeSheet() })
            }
        }
    }
}

@Composable
private fun SheetTitle(text: String) {
    Text(
        text = text,
        color = NovaColors.Fg,
        fontFamily = InterDisplayFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        letterSpacing = (-0.4).sp
    )
}

@Composable
private fun SheetLabeledBullet(icon: String, boldPrefix: String, rest: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        NovaIcon(icon, size = 17.dp, tint = NovaColors.AppAccent, modifier = Modifier.padding(top = 2.dp))
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = NovaColors.Fg, fontWeight = FontWeight.SemiBold)) { append(boldPrefix) }
                append(" ")
                withStyle(SpanStyle(color = NovaColors.Fg2)) { append(rest) }
            },
            fontFamily = InterFontFamily,
            fontSize = 13.5.sp,
            lineHeight = 19.sp
        )
    }
}
