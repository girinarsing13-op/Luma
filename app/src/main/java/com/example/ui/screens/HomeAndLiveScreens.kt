package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import android.content.res.Configuration
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ActivityKind
import com.example.model.IslandBgStyle
import com.example.model.NovaData
import com.example.model.Screen
import com.example.overlay.PrivacyAndSystemMonitor
import com.example.overlay.RealMapLocationTracker
import com.example.state.ActiveSheet
import com.example.state.BackdropKind
import com.example.state.NovaUiState
import com.example.state.NovaViewModel
import com.example.ui.components.DemoPhoneCard
import com.example.ui.components.DotMatrixText
import com.example.ui.components.NovaBackButton
import com.example.ui.components.NovaButton
import com.example.ui.components.NovaCard
import com.example.ui.components.NovaDivider
import com.example.ui.components.NovaGlyph
import com.example.ui.components.NovaHeader
import com.example.ui.components.NovaIcon
import com.example.ui.components.NovaMono
import com.example.ui.components.NovaProgressRing
import com.example.ui.components.NovaRoundButton
import com.example.ui.components.NovaRow
import com.example.ui.components.NovaSectionHeader
import com.example.ui.components.NovaSegmented
import com.example.ui.components.NovaSubHeader
import com.example.ui.components.NovaSwitch
import com.example.ui.components.NovaSwitchRow
import com.example.ui.components.LocalReduceMotion
import com.example.ui.components.NovaTile
import com.example.ui.components.NovaTriggerChip
import com.example.ui.components.lumaHighlightAnchor
import com.example.ui.island.IslandAvatar
import com.example.ui.motion.LumaMotion
import com.example.ui.motion.lumaPressDip
import com.example.ui.motion.lumaStaggerEnter
import com.example.ui.theme.InterDisplayFontFamily
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.NovaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StageBox(
    state: NovaUiState,
    modifier: Modifier = Modifier
) {
    if (state.isLandscape) return
    val s = state.settings
    val through = s.bg == IslandBgStyle.GLASS || s.opacity < 100
    val model = state.islandModel()
    val timeStr = remember(state.tickCounter / 60L) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }
    val shape = RoundedCornerShape(topStart = 44.dp, topEnd = 44.dp, bottomStart = 28.dp, bottomEnd = 28.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 12.dp)
            .height(246.dp)
            .clip(shape)
            .background(Color(0xFF101215))
            .border(1.dp, NovaColors.Line, shape)
    ) {
        // Dotted grid background (14dp spacing, 1dp dots)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 14.dp.toPx()
            val dotR = 1.dp.toPx()
            val dotColor = Color.White.copy(alpha = 0.13f)
            var y = 0f
            while (y < size.height) {
                var x = 0f
                while (x < size.width) {
                    drawCircle(dotColor, dotR, Offset(x, y))
                    x += step
                }
                y += step
            }
        }

        // Translucent shapes behind the island when Glass or Opacity < 100
        if (through) {
            Box(modifier = Modifier.fillMaxWidth().height(112.dp)) {
                Box(
                    Modifier
                        .offset(x = 76.dp, y = 14.dp)
                        .size(72.dp, 26.dp)
                        .clip(RoundedCornerShape(40.dp))
                        .background(Color(0xFF5EE0C1).copy(alpha = 0.55f))
                )
                Box(
                    Modifier
                        .offset(x = 156.dp, y = 26.dp)
                        .size(96.dp, 28.dp)
                        .clip(RoundedCornerShape(40.dp))
                        .background(Color(0xFFFF9D7A).copy(alpha = 0.55f))
                )
                Box(
                    Modifier
                        .offset(x = 240.dp, y = 12.dp)
                        .size(64.dp, 32.dp)
                        .clip(RoundedCornerShape(40.dp))
                        .background(Color(0xFF6CB6FF).copy(alpha = 0.55f))
                )
                Box(
                    Modifier
                        .offset(x = 114.dp, y = 58.dp)
                        .size(120.dp, 24.dp)
                        .clip(RoundedCornerShape(40.dp))
                        .background(Color(0xFFB78DFF).copy(alpha = 0.45f))
                )
            }
        }

        // Center dot-matrix clock + label
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 86.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DotMatrixText(
                text = timeStr,
                height = 34.dp,
                color = Color(0xFF555C66)
            )
            Text(
                text = if (through) "Shapes show what the surface lets through" else "Your Live Capsule, live above",
                color = Color(0xFF555C66),
                fontFamily = InterFontFamily,
                fontSize = 12.sp
            )
        }

        // Bottom caption bar: Demo mode | current island state
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(NovaColors.Warn))
                Text("Demo mode", color = NovaColors.Fg2, fontFamily = InterFontFamily, fontSize = 12.sp)
            }
            Text(
                text = model.stageLabel(),
                color = NovaColors.Fg2,
                fontFamily = InterFontFamily,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
fun screenScrollPadding(isLandscape: Boolean): PaddingValues {
    val deviceLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return if (deviceLandscape) PaddingValues(start = 24.dp, end = 96.dp, top = 8.dp, bottom = 24.dp)
    else PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = navBottom + 150.dp)
}

@Composable
fun HomeScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val s = state.settings
    val activeCount = state.activeList().size
    val grantable = NovaData.GRANTABLE_PERMS
    val grantedCount = grantable.count { state.isPermGranted(it.id) }
    val missingReq = grantable.count { it.level == "Required" && !state.isPermGranted(it.id) }

    val scroll = rememberScrollState()
    val reduceMotion = LocalReduceMotion.current
    val collapse = (scroll.value / 160f).coerceIn(0f, 1f)

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        // Large Apple-style title + live status pill above DemoPhoneCard
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 50.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "LUMA",
                color = NovaColors.Fg,
                fontFamily = InterDisplayFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
                lineHeight = 37.sp,
                letterSpacing = (-0.9).sp,
                modifier = Modifier.graphicsLayer {
                    if (!reduceMotion && collapse > 0.001f) {
                        val sc = 1f - 0.08f * collapse
                        scaleX = sc
                        scaleY = sc
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        alpha = 1f - 0.14f * collapse
                    }
                }
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(NovaColors.Fill)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (s.enabled) NovaColors.AppGreen else NovaColors.Fg3)
                )
                Text(
                    text = if (s.enabled) {
                        if (activeCount > 0) "On · $activeCount live"
                        else "On · ready"
                    } else "Off",
                    color = NovaColors.Fg2,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp
                )
            }
        }
        DemoPhoneCard(state = state, vm = vm, short = true, includeTopStatusSpace = false)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            // Horizontal quick-trigger chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .lumaStaggerEnter(0),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NovaTriggerChip("music", "Music", { vm.runDemo("music") }, pill = true, modifier = Modifier.testTag("home_chip_music"))
                NovaTriggerChip("chat", "Message", { vm.runDemo("chat") }, pill = true, modifier = Modifier.testTag("home_chip_chat"))
                NovaTriggerChip("phone", "Call", { vm.runDemo("incoming") }, pill = true, modifier = Modifier.testTag("home_chip_call"))
                NovaTriggerChip("bolt", "Charge", { vm.runDemo("charging") }, pill = true, modifier = Modifier.testTag("home_chip_charge"))
                NovaTriggerChip("timer", "Timer", { vm.runDemo("timer") }, pill = true, modifier = Modifier.testTag("home_chip_timer"))
            }

            // Master toggle card
            NovaCard(modifier = Modifier.lumaStaggerEnter(1)) {
                NovaRow(
                    title = if (s.enabled) "LUMA LIVE is on" else "LUMA LIVE is off",
                    subtitle = if (state.isPermGranted("overlay")) "Overlay access granted" else "Demo works now. Live mode needs overlay access.",
                    trailing = {
                        NovaSwitch(
                            checked = s.enabled,
                            onCheckedChange = { v -> vm.updateSettings { it.copy(enabled = v) } },
                            label = "LUMA",
                            big = true,
                            modifier = Modifier.testTag("home_master_switch")
                        )
                    }
                )
            }

            // Permission status summary card
            NovaCard(modifier = Modifier.lumaStaggerEnter(2)) {
                NovaRow(
                    title = "Permission status",
                    subtitle = if (missingReq > 0) "$missingReq required still missing" else "All required granted",
                    onClick = { vm.go(Screen.PERMISSIONS) },
                    showArrow = true,
                    lead = { NovaProgressRing(grantedCount, grantable.size) },
                    modifier = Modifier.testTag("home_perms_card")
                )
            }

            // Quick settings
            NovaSectionHeader("Quick settings")
            NovaCard(modifier = Modifier.lumaStaggerEnter(3)) {
                NovaSwitchRow(
                    iconName = "expand",
                    title = "Open new activities",
                    subtitle = "Briefly expand, then settle",
                    checked = s.autoExpand,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(autoExpand = v) } }
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "bell",
                    title = "Notifications",
                    checked = s.isActivityEnabled("notifications"),
                    onCheckedChange = { v -> vm.updateSettings { it.copy(act = it.act + ("notifications" to v)) } }
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "music",
                    title = "Music controls",
                    checked = s.isActivityEnabled("music"),
                    onCheckedChange = { v -> vm.updateSettings { it.copy(act = it.act + ("music" to v)) } }
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "moon",
                    title = "Do not disturb",
                    subtitle = "Holds back notification banners",
                    checked = s.dnd,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(dnd = v) } }
                )
            }

            // Recently active
            NovaSectionHeader("Recently active")
            NovaCard {
                if (state.recentLog.isEmpty()) {
                    Text(
                        text = "Events you send will appear here.",
                        color = NovaColors.Fg3,
                        fontFamily = InterFontFamily,
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp)
                    )
                } else {
                    state.recentLog.take(4).forEachIndexed { idx, entry ->
                        val ic = NovaData.ACTIVITY_ITEMS.find { it.actKey == entry.kind.actKey }?.icon ?: "bell"
                        NovaRow(
                            iconName = ic,
                            title = entry.title,
                            subtitle = entry.whenText,
                            onClick = { vm.replayLog(idx) },
                            trailing = { NovaIcon("replay", size = 17.dp, tint = NovaColors.Fg3) }
                        )
                        if (idx < state.recentLog.take(4).lastIndex) NovaDivider()
                    }
                }
            }

            // Shortcuts 2x2 tiles
            NovaSectionHeader("Shortcuts")
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NovaTile("eye", "right", "Live preview", "Over other apps", onClick = { vm.go(Screen.LIVE) }, modifier = Modifier.weight(1f).testTag("shortcut_live"))
                    NovaTile("grid", "right", "Demo centre", "Try every event", onClick = { vm.go(Screen.DEMOS) }, modifier = Modifier.weight(1f).testTag("shortcut_demos"))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NovaTile("bell", "right", "Notifications", "Privacy and timing", onClick = { vm.go(Screen.NOTIFICATIONS) }, modifier = Modifier.weight(1f).testTag("shortcut_notifs"))
                    NovaTile("pulse", "right", "Motion", "Springs and speed", onClick = { vm.go(Screen.MOTION) }, modifier = Modifier.weight(1f).testTag("shortcut_motion"))
                }
            }
        }
    }
}

@Composable
fun LivePreviewScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val activeList = state.activeList()
    val model = state.islandModel()
    val mainDemos = remember { NovaData.DEMOS.take(NovaData.MAIN_DEMOS_COUNT) }

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaSubHeader("Live preview", onBack = { vm.goBack() })
        DemoPhoneCard(state = state, vm = vm, includeTopStatusSpace = false)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NovaSectionHeader("Orientation")
            NovaSegmented(
                options = listOf("portrait" to "Portrait", "landscape" to "Landscape"),
                selectedKey = if (state.isLandscape) "landscape" else "portrait",
                onSelect = { key -> vm.setLandscape(key == "landscape") }
            )

            NovaSectionHeader("See it over other screens")
            NovaSegmented(
                options = BackdropKind.entries.map { it.key to it.label },
                selectedKey = state.backdrop.key,
                onSelect = { key ->
                    BackdropKind.entries.find { it.key == key }?.let { vm.setBackdrop(it) }
                },
                compactText = true
            )

            NovaSectionHeader("Send an event")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                mainDemos.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { demo ->
                            NovaTriggerChip(
                                iconName = demo.icon,
                                label = demo.title,
                                onClick = { vm.runDemo(demo.id) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            NovaSectionHeader("Several at once")
            val stackEntries = NovaData.STACKS.map { it.key to it.label } + ("__clear__" to "Clear Live Capsule")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                stackEntries.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (key, label) ->
                            val isClear = key == "__clear__"
                            NovaTriggerChip(
                                iconName = if (isClear) "x" else "layers",
                                label = label,
                                onClick = { if (isClear) vm.clearAll() else vm.runStack(key) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            NovaSectionHeader("Live now")
            NovaCard {
                if (activeList.isEmpty()) {
                    Text(
                        text = "Nothing is live. Send an event above.",
                        color = NovaColors.Fg3,
                        fontFamily = InterFontFamily,
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp)
                    )
                } else {
                    activeList.forEachIndexed { idx, kind ->
                        val ic = NovaData.ACTIVITY_ITEMS.find { it.actKey == kind.actKey }?.icon ?: "bell"
                        val role = when (kind) {
                            model.primary -> "In the Live Capsule now"
                            model.second, model.third -> "In the side bubble"
                            else -> "Waiting, swipe to reach it"
                        }
                        NovaRow(
                            iconName = ic,
                            title = kind.label,
                            subtitle = role,
                            trailing = {
                                NovaRoundButton("x", "End ${kind.label}", onClick = { vm.dismissActivity(kind) })
                            }
                        )
                        if (idx < activeList.lastIndex) NovaDivider()
                    }
                }
            }

            NovaSectionHeader("Navigation map")
            val realMap by RealMapLocationTracker.state.collectAsState()
            val mapOn = state.realMapState != "off"
            val mapTitle = when (state.realMapState) {
                "mine" -> "Live map (your area)"
                "sample" -> "India Gate reference"
                else -> "Illustrated map"
            }
            val mapSub = when {
                mapOn && realMap.mapFailed -> realMap.mapError?.let { "Map hidden: $it" }
                    ?: "Map could not load — check internet or try again"
                state.realMapState == "mine" -> "Approximate location while in use · OpenFreeMap"
                state.realMapState == "sample" -> "India Gate map · directions stay sample data"
                else -> "Tap to switch to a real street map"
            }
            NovaCard(modifier = Modifier.lumaHighlightAnchor("live_nav_map", state.highlightAnchor)) {
                NovaRow(
                    iconName = "pin",
                    title = mapTitle,
                    subtitle = mapSub,
                    trailing = {
                        NovaButton(
                            text = if (mapOn) "Turn off" else "Turn on",
                            small = true,
                            onClick = {
                                if (mapOn) vm.setRealMapMode("off")
                                else vm.openSheet(ActiveSheet.RealMapOptIn)
                            }
                        )
                    }
                )
            }
            Text(
                text = "Map: OpenFreeMap © OpenMapTiles. Data © OpenStreetMap contributors.",
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            NovaSectionHeader("Gestures")
            val gestures = listOf(
                "Tap compact pill" to "Open the activity’s app (or expand if no app)",
                "Press and hold" to "Expand straight away",
                "Tap open card or outside" to "Collapse",
                "Double tap" to "Pause music or a timer, mute a call",
                "Swipe sideways" to "Switch activity",
                "Swipe down" to "Expand (or open music player)",
                "Swipe up" to "Close, then dismiss"
            )
            NovaCard {
                gestures.forEachIndexed { idx, (a, b) ->
                    NovaRow(title = a, subtitle = b, minHeight = 48.dp)
                    if (idx < gestures.lastIndex) NovaDivider()
                }
            }
        }
    }
}

@Composable
fun DemoCentreScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaSubHeader("Demo centre", onBack = { vm.goBack() })
        DemoPhoneCard(state = state, vm = vm, includeTopStatusSpace = false)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Warning banner
            NovaCard(padded = true, modifier = Modifier.lumaStaggerEnter(0)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(NovaColors.Warn))
                    Text(
                        text = "Everything here is sample data. Nothing comes from your phone.",
                        color = NovaColors.Fg2,
                        fontFamily = InterFontFamily,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                }
            }

            // Guided tour card
            val tour = state.tour
            NovaCard(modifier = Modifier.lumaStaggerEnter(1)) {
                NovaRow(
                    iconName = if (tour != null) "stop" else "play",
                    title = if (tour != null) "Stop guided tour" else "Play guided tour",
                    subtitle = if (tour != null) "Step ${tour.stepIndex + 1} of ${tour.totalSteps}: ${tour.name}"
                    else "${NovaData.MAIN_DEMOS_COUNT} demonstrations, about a minute",
                    showArrow = tour == null,
                    onClick = { vm.toggleTour() },
                    modifier = Modifier.testTag("demo_tour_button")
                )
            }

            // All demo tiles in 2-col grid (hide NFC on phones without NFC hardware)
            val context = LocalContext.current
            val hasNfc = remember(context) { PrivacyAndSystemMonitor.hasNfcHardware(context) }
            val visibleDemos = remember(hasNfc) { NovaData.DEMOS.filter { hasNfc || it.id != "nfc" } }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                visibleDemos.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { demo ->
                            val k = NovaData.demoKind(demo.id)
                            val a = state.activities[k]
                            val live = a != null &&
                                (demo.id != "mail" || a.appId == "mail") &&
                                (demo.id != "chat" || a.appId == "pigeon") &&
                                (demo.id != "bluetooth" || a.btConnected) &&
                                (demo.id != "btoff" || !a.btConnected) &&
                                (demo.id != "timershort" || a.timerLen == 60f) &&
                                (demo.id != "timer" || a.timerLen != 60f)

                            NovaTile(
                                iconName = demo.icon,
                                trailingIcon = if (live) "replay" else "play",
                                title = demo.title,
                                subtitle = if (live) "Live. Tap to replay" else demo.subtitle,
                                active = live,
                                onClick = { vm.runDemo(demo.id) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            NovaSectionHeader("Several at once")
            NovaCard {
                NovaData.STACKS.forEachIndexed { idx, stack ->
                    NovaRow(
                        iconName = "layers",
                        title = stack.label,
                        showArrow = true,
                        onClick = { vm.runStack(stack.key) }
                    )
                    if (idx < NovaData.STACKS.lastIndex) NovaDivider()
                }
            }

            NovaButton(
                text = "Clear Live Capsule",
                iconName = "x",
                block = true,
                onClick = { vm.clearAll() },
                modifier = Modifier.testTag("demo_clear_button")
            )
        }
    }
}

@Composable
fun BackdropOverlay(
    backdrop: BackdropKind,
    onUnlock: () -> Unit,
    onExit: () -> Unit
) {
    if (backdrop == BackdropKind.NOVA) return
    val clock = remember {
        SimpleDateFormat("h:mm", Locale.getDefault()).format(Date())
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                when (backdrop) {
                    BackdropKind.READ -> Modifier.background(Color(0xFFECE8DF))
                    BackdropKind.LOCK -> Modifier.background(
                        Brush.verticalGradient(listOf(Color(0xFF1A252C), Color(0xFF0E1418)))
                    )
                    BackdropKind.HOME -> Modifier.background(
                        Brush.verticalGradient(listOf(Color(0xFF24343C), Color(0xFF152026)))
                    )
                    BackdropKind.NOVA -> Modifier
                }
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        when (backdrop) {
            BackdropKind.HOME -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 74.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = clock,
                        color = Color.White,
                        fontFamily = InterDisplayFontFamily,
                        fontWeight = FontWeight.Light,
                        fontSize = 64.sp,
                        letterSpacing = (-2).sp
                    )
                    Text("Sample home screen", color = Color(0xFFC7D6DC), fontSize = 13.sp)
                    Spacer(Modifier.weight(1f))
                    val apps = NovaData.APPS.take(8)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                        modifier = Modifier.padding(bottom = 80.dp)
                    ) {
                        apps.chunked(4).forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                row.forEach { app ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        NovaMono(app, size = 50.dp, cornerRadius = 15.dp, fontSizeSp = 19f)
                                        Text(
                                            text = app.name.substringBefore(" "),
                                            color = Color.White,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            BackdropKind.LOCK -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 150.dp, bottom = 96.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = clock,
                        color = Color.White,
                        fontFamily = InterDisplayFontFamily,
                        fontWeight = FontWeight.Light,
                        fontSize = 64.sp,
                        letterSpacing = (-2).sp
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Sample lock screen", color = Color(0xFFC7D6DC), fontSize = 13.sp)
                    Spacer(Modifier.weight(1f))
                    NovaButton(
                        text = "Unlock (sample)",
                        iconName = "face",
                        small = true,
                        onClick = onUnlock,
                        modifier = Modifier.testTag("backdrop_unlock_button")
                    )
                }
            }
            BackdropKind.READ -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 26.dp, end = 26.dp, top = 74.dp, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("Sample reading app", color = Color(0xFF77736A), fontSize = 13.sp)
                    Text(
                        text = "The quiet hour before the market opens",
                        color = Color(0xFF201E1A),
                        fontFamily = InterDisplayFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 24.sp,
                        lineHeight = 30.sp
                    )
                    Text(
                        text = "By six the lane is still blue. A kettle starts somewhere behind the flower stall, and the first crates of marigold arrive on the back of a bicycle.",
                        color = Color(0xFF33302B),
                        fontSize = 15.5.sp,
                        lineHeight = 25.sp
                    )
                    Text(
                        text = "Nobody hurries yet. The vendors talk about rain, about a cousin’s wedding, about whether the new tarpaulin will hold.",
                        color = Color(0xFF33302B),
                        fontSize = 15.5.sp,
                        lineHeight = 25.sp
                    )
                    Text(
                        text = "Then the buses begin, and the morning belongs to everyone else.",
                        color = Color(0xFF33302B),
                        fontSize = 15.5.sp,
                        lineHeight = 25.sp
                    )
                }
            }
            BackdropKind.NOVA -> {}
        }

        NovaButton(
            text = "Back to LUMA",
            small = true,
            onClick = onExit,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 26.dp)
                .testTag("exit_backdrop_button")
        )
    }
}

@Composable
fun VideoCallScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val d = state.activities[ActivityKind.VIDEOCALL] ?: return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0D10))
            .pointerInput(Unit) {
                var totalDx = 0f
                var totalDy = 0f
                detectDragGestures(
                    onDragStart = { totalDx = 0f; totalDy = 0f },
                    onDragEnd = {
                        if (totalDy < -120f || totalDx > 160f) vm.leaveVideoCall(ended = false)
                    },
                    onDrag = { _, dragAmount ->
                        totalDx += dragAmount.x
                        totalDy += dragAmount.y
                    }
                )
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NovaBackButton(onClick = { vm.leaveVideoCall(ended = false) })
            Column {
                Text(
                    text = NovaData.CALLER_NAME,
                    color = Color.White,
                    fontFamily = InterDisplayFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp
                )
                Text(
                    text = "${NovaData.formatMmSsPadded(d.elapsed)} · Video call",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 12.5.sp
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            IslandAvatar(NovaData.CALLER_INITIALS, 92.dp)
            Text(
                text = NovaData.CALLER_NAME,
                color = Color.White,
                fontFamily = InterDisplayFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp
            )
            Text(
                text = "LUMA does not display or capture live video from other apps. Tap the Live Capsule card to open your video call app.",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                VideoCallControlBtn(
                    icon = "speaker",
                    label = "Speaker",
                    active = d.speaker,
                    onClick = { vm.videoCallControl("spk") }
                )
                VideoCallControlBtn(
                    icon = if (d.muted) "micoff" else "micfill",
                    label = if (d.muted) "Unmute" else "Mute",
                    active = d.muted,
                    onClick = { vm.videoCallControl("mute") }
                )
                VideoCallControlBtn(
                    icon = if (d.camOn) "video" else "videooff",
                    label = "Camera",
                    active = !d.camOn,
                    onClick = { vm.videoCallControl("cam") }
                )
                VideoCallControlBtn(
                    icon = "hangup",
                    label = "End",
                    danger = true,
                    onClick = { vm.videoCallControl("end") }
                )
            }
        }
    }
}

@Composable
private fun VideoCallControlBtn(
    icon: String,
    label: String,
    active: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    val interaction = remember { MutableInteractionSource() }
    val bg by animateColorAsState(
        targetValue = when {
            danger -> NovaColors.DeclineRed
            active -> Color.White
            else -> Color(0xFF1E2125).copy(alpha = 0.76f)
        },
        animationSpec = LumaMotion.micro(reduceMotion),
        label = "videoCallBg"
    )
    val fg by animateColorAsState(
        targetValue = when {
            danger -> Color.White
            active -> Color.Black
            else -> Color.White
        },
        animationSpec = LumaMotion.micro(reduceMotion),
        label = "videoCallFg"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier
            .lumaPressDip(interaction, squashButton = true)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            NovaIcon(icon, size = 24.dp, tint = fg, contentDescription = label)
        }
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
    }
}
