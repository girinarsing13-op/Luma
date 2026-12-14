package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.Screen
import com.example.overlay.DiagnosticStep
import com.example.overlay.HeadsUpSuppressionController
import com.example.overlay.NotificationReportStore
import com.example.overlay.NovaInCallController
import com.example.overlay.NovaNotificationListenerService
import com.example.overlay.OverlayCoordinator
import com.example.overlay.ProblemReportStore
import com.example.overlay.RealMapLocationTracker
import com.example.state.NovaUiState
import com.example.state.NovaViewModel
import com.example.ui.components.NovaBadge
import com.example.ui.components.NovaButton
import com.example.ui.components.NovaCard
import com.example.ui.components.NovaDivider
import com.example.ui.components.NovaHeader
import com.example.ui.components.NovaRow
import com.example.ui.components.NovaSectionHeader
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.NovaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun copyTextToClipboard(context: Context, label: String, text: String): Boolean {
    return try {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        true
    } catch (_: Throwable) {
        false
    }
}

@Composable
fun NotificationReportScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val context = LocalContext.current
    val entries by NotificationReportStore.report.collectAsState()
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaHeader("Notification report", showBack = true, onBack = { vm.goBack() })
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Technical metadata from the most recent notifications (kept in memory only, never saved to disk). No message text, sender names, or titles are recorded.",
                color = NovaColors.Fg2,
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NovaButton(
                    text = "Copy report (${entries.size})",
                    primary = entries.isNotEmpty(),
                    enabled = entries.isNotEmpty(),
                    onClick = {
                        val text = NotificationReportStore.formatReportText()
                        if (copyTextToClipboard(context, "LUMA notification report", text)) {
                            vm.showToast("Copied notification report")
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("notif_report_copy_btn")
                )
                NovaButton(
                    text = "Clear",
                    small = true,
                    enabled = entries.isNotEmpty(),
                    onClick = {
                        NotificationReportStore.clear()
                        vm.showToast("Cleared in-memory report")
                    },
                    modifier = Modifier.testTag("notif_report_clear_btn")
                )
            }

            if (entries.isEmpty()) {
                NovaCard {
                    Text(
                        text = "No notifications recorded yet. Once notifications arrive while notification access is on, their package, category, flags, extras keys, actions, icon/view presence, timestamps, and ignore/handled reason will appear here.",
                        color = NovaColors.Fg3,
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp)
                    )
                }
            } else {
                NovaSectionHeader(title = "Recent notifications", actionLabel = "${entries.size}")
                NovaCard {
                    entries.forEachIndexed { idx, e ->
                        val postedStr = timeFmt.format(Date(e.postedAtMs))
                        val removedStr = e.removedAtMs?.let { rm ->
                            val dtMs = (rm - e.postedAtMs).coerceAtLeast(0L)
                            "${timeFmt.format(Date(rm))} (+${dtMs}ms${e.removedReason?.let { ", $it" } ?: ""})"
                        } ?: "still active"
                        val isIgnored = e.outcome.startsWith("Ignored", ignoreCase = true)

                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = e.packageName,
                                    color = NovaColors.Fg,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                NovaBadge(
                                    text = if (isIgnored) "Ignored" else "Handled",
                                    state = if (isIgnored) "no" else "ok"
                                )
                            }
                            Text(
                                text = e.outcome,
                                color = if (isIgnored) NovaColors.Warn else NovaColors.Live,
                                fontFamily = InterFontFamily,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                            Text(
                                text = "Category: ${e.category} · Flags: 0x${e.flags.toString(16)}" +
                                    if (e.flagNames.isNotEmpty()) " (${e.flagNames.joinToString(", ")})" else "",
                                color = NovaColors.Fg2,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                            Text(
                                text = "largeIcon=${e.hasLargeIcon} · personIcon=${e.hasPersonIcon} · customView=${e.hasCustomView}",
                                color = NovaColors.Fg2,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                            if (e.actionTitles.isNotEmpty()) {
                                Text(
                                    text = "Actions: ${e.actionTitles.joinToString(", ")}",
                                    color = NovaColors.Fg2,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp
                                )
                            }
                            Text(
                                text = "Extras keys: ${if (e.extrasKeys.isEmpty()) "(none)" else e.extrasKeys.joinToString(", ")}",
                                color = NovaColors.Fg3,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                lineHeight = 14.5.sp
                            )
                            Text(
                                text = "Posted: $postedStr · Removed: $removedStr",
                                color = NovaColors.Fg3,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp
                            )
                        }
                        if (idx < entries.lastIndex) NovaDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticStepRow(step: DiagnosticStep) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 15.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = step.name,
                color = NovaColors.Fg,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            NovaBadge(
                text = if (step.passed) "PASS" else "FAIL",
                state = if (step.passed) "ok" else "no"
            )
        }
        Text(
            text = step.reason,
            color = if (step.passed) NovaColors.Fg2 else NovaColors.Warn,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            lineHeight = 15.5.sp
        )
    }
}

@Composable
fun ProblemReportScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val inCallSnap by NovaInCallController.snapshot.collectAsState()
    val headsUpState by HeadsUpSuppressionController.state.collectAsState()
    val navDiag by ProblemReportStore.navDiag.collectAsState()
    val mapDiag by ProblemReportStore.mapDiag.collectAsState()
    val callNotifDiag by ProblemReportStore.callNotifDiag.collectAsState()
    val videoNotifDiag by ProblemReportStore.videoNotifDiag.collectAsState()
    val ongoingAppCallActions by ProblemReportStore.ongoingAppCallActions.collectAsState()
    val systemIndicators by ProblemReportStore.systemIndicators.collectAsState()
    val systemEvents by ProblemReportStore.systemEvents.collectAsState()
    val travelEvents by ProblemReportStore.travelEvents.collectAsState()
    val realMapState by RealMapLocationTracker.state.collectAsState()
    val recentNotifs by NotificationReportStore.report.collectAsState()
    val overlayMode by OverlayCoordinator.activeMode.collectAsState()
    val overlayActive by OverlayCoordinator.isRealOverlayActive.collectAsState()
    var refreshTick by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        HeadsUpSuppressionController.sync(context)
        refreshTick++
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                HeadsUpSuppressionController.sync(context)
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val snap = remember(
        inCallSnap,
        headsUpState,
        navDiag,
        mapDiag,
        callNotifDiag,
        ongoingAppCallActions,
        videoNotifDiag,
        systemIndicators,
        systemEvents,
        travelEvents,
        realMapState,
        recentNotifs,
        overlayMode,
        overlayActive,
        refreshTick
    ) {
        ProblemReportStore.buildSnapshot(context)
    }

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaHeader("Problem report", showBack = true, onBack = { vm.goBack() })
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Live PASS / FAIL diagnostic report with zero personal text (no names, phone numbers, streets, destinations, or message bodies). Tap Copy to send to your engineer.",
                color = NovaColors.Fg2,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NovaButton(
                    text = "Copy report",
                    primary = true,
                    onClick = {
                        val txt = ProblemReportStore.formatPlainText(context)
                        if (copyTextToClipboard(context, "LUMA Problem Report", txt)) {
                            vm.showToast("Copied problem report (no personal text)")
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("problem_report_copy_btn")
                )
                NovaButton(
                    text = "Re-check",
                    small = true,
                    onClick = {
                        HeadsUpSuppressionController.sync(context)
                        refreshTick++
                        vm.showToast("Refreshed live status")
                    },
                    modifier = Modifier.testTag("problem_report_recheck_btn")
                )
            }

            NovaCard {
                NovaRow(
                    iconName = "info",
                    title = "Service & listener state",
                    subtitle = "NotificationListener=${if (NovaNotificationListenerService.isConnected) "connected" else "disconnected"} · Overlay=$overlayMode (active=$overlayActive) · Recent notifs=${recentNotifs.size}",
                    trailing = {
                        NovaBadge(
                            if (NovaNotificationListenerService.isConnected) "PASS" else "FAIL",
                            if (NovaNotificationListenerService.isConnected) "ok" else "no"
                        )
                    }
                )
            }

            NovaSectionHeader("1. Navigation")
            NovaCard {
                snap.navSteps.forEachIndexed { idx, step ->
                    DiagnosticStepRow(step = step)
                    if (idx < snap.navSteps.lastIndex) NovaDivider()
                }
            }

            NovaSectionHeader("2. Call buttons")
            NovaCard {
                snap.callSteps.forEachIndexed { idx, step ->
                    DiagnosticStepRow(step = step)
                    if (idx < snap.callSteps.lastIndex) NovaDivider()
                }
            }

            NovaSectionHeader("3. Video call")
            NovaCard {
                snap.videoSteps.forEachIndexed { idx, step ->
                    DiagnosticStepRow(step = step)
                    if (idx < snap.videoSteps.lastIndex) NovaDivider()
                }
            }

            NovaSectionHeader("4. Privacy & system (Group 1)")
            NovaCard {
                snap.systemSteps.forEachIndexed { idx, step ->
                    DiagnosticStepRow(step = step)
                    if (idx < snap.systemSteps.lastIndex) NovaDivider()
                }
            }

            NovaSectionHeader("Last privacy & system events (${snap.systemEvents.size})")
            NovaCard {
                if (snap.systemEvents.isEmpty()) {
                    NovaRow(
                        iconName = "info",
                        title = "No system events recorded yet",
                        subtitle = "Toggle Camera, Mic, Flashlight, Airplane mode, Wi-Fi, NFC, or Focus mode while LUMA LIVE is active"
                    )
                } else {
                    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                    val shownList = snap.systemEvents.take(20)
                    shownList.forEachIndexed { idx, ev ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 15.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "${timeFmt.format(Date(ev.timestampMs))} · ${ev.indicator} · ${ev.event}",
                                    color = NovaColors.Fg,
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = ev.reason,
                                    color = NovaColors.Fg3,
                                    fontFamily = InterFontFamily,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.5.sp
                                )
                            }
                            NovaBadge(
                                if (ev.shown) "SHOWN" else "SKIP",
                                if (ev.shown) "ok" else "warn"
                            )
                        }
                        if (idx < shownList.lastIndex) NovaDivider()
                    }
                }
            }

            NovaSectionHeader("5. Rides & travel (Group 2)")
            NovaCard {
                snap.travelSteps.forEachIndexed { idx, step ->
                    DiagnosticStepRow(step = step)
                    if (idx < snap.travelSteps.lastIndex) NovaDivider()
                }
            }

            NovaSectionHeader("Last rides & travel notifications (${snap.travelEvents.size})")
            NovaCard {
                if (snap.travelEvents.isEmpty()) {
                    NovaRow(
                        iconName = "info",
                        title = "No ride, flight, or transit notifications seen yet",
                        subtitle = "Allow your ride, airline, rail, or bus app in App selection. Unreadable notifications are logged here with metadata only (no message text)."
                    )
                } else {
                    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                    val shownList = snap.travelEvents.take(20)
                    shownList.forEachIndexed { idx, ev ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 15.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "${timeFmt.format(Date(ev.timestampMs))} · ${ev.kind} · ${ev.packageName}",
                                    color = NovaColors.Fg,
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "cat=${ev.category} · flags=0x${ev.flags.toString(16)} (${ev.flagNames}) · actions=${ev.actionCount} · keys=${ev.extrasKeys.joinToString(", ")}",
                                    color = NovaColors.Fg2,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.5.sp
                                )
                                Text(
                                    text = ev.reason,
                                    color = NovaColors.Fg3,
                                    fontFamily = InterFontFamily,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.5.sp
                                )
                            }
                            NovaBadge(
                                if (ev.shown) "SHOWN" else "SKIP",
                                if (ev.shown) "ok" else "warn"
                            )
                        }
                        if (idx < shownList.lastIndex) NovaDivider()
                    }
                }
            }

            NovaSectionHeader("6. Accessories & sharing (Group 3)")
            NovaCard {
                snap.accessorySteps.forEachIndexed { idx, step ->
                    DiagnosticStepRow(step = step)
                    if (idx < snap.accessorySteps.lastIndex) NovaDivider()
                }
            }

            NovaSectionHeader("Last accessories & sharing events (${snap.accessoryEvents.size})")
            NovaCard {
                if (snap.accessoryEvents.isEmpty()) {
                    NovaRow(
                        iconName = "info",
                        title = "No accessory or sharing events recorded yet",
                        subtitle = "Connect earbuds, a smartwatch, a car, start casting, or share a file via Quick Share / Bluetooth while LUMA is active"
                    )
                } else {
                    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                    val shownList = snap.accessoryEvents.take(20)
                    shownList.forEachIndexed { idx, ev ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 15.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "${timeFmt.format(Date(ev.timestampMs))} · ${ev.indicator} · ${ev.event}",
                                    color = NovaColors.Fg,
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = ev.reason,
                                    color = NovaColors.Fg3,
                                    fontFamily = InterFontFamily,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.5.sp
                                )
                            }
                            NovaBadge(
                                if (ev.shown) "SHOWN" else "SKIP",
                                if (ev.shown) "ok" else "warn"
                            )
                        }
                        if (idx < shownList.lastIndex) NovaDivider()
                    }
                }
            }

            NovaCard {
                NovaRow(
                    iconName = "bell",
                    title = "Recent notifications log",
                    subtitle = "${recentNotifs.size} entries (metadata only, no personal text)",
                    showArrow = true,
                    onClick = { vm.go(Screen.NOTIFICATION_REPORT) },
                    modifier = Modifier.testTag("problem_report_notif_log_row")
                )
            }
        }
    }
}

