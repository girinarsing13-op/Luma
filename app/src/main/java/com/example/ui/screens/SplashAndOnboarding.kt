package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ActivityKind
import com.example.model.NovaData
import com.example.state.ActiveSheet
import com.example.state.NovaUiState
import com.example.state.NovaViewModel
import com.example.state.NavTransition
import com.example.ui.components.LocalReduceMotion
import com.example.ui.components.NovaBackButton
import com.example.ui.components.NovaBadge
import com.example.ui.components.NovaBulletList
import com.example.ui.components.NovaButton
import com.example.ui.components.NovaCard
import com.example.ui.components.NovaDivider
import com.example.ui.components.NovaIcon
import com.example.ui.components.NovaMono
import com.example.ui.components.NovaRow
import com.example.ui.components.NovaTriggerChip
import com.example.ui.motion.LumaMotion
import com.example.ui.motion.lumaPressDip
import com.example.ui.theme.InterDisplayFontFamily
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.NovaColors
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    reduceMotion: Boolean,
    onContinue: () -> Unit
) {
    var stage by remember { mutableIntStateOf(if (reduceMotion) 3 else 0) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            stage = 3
        } else {
            delay(180L); stage = 1
            delay(500L); stage = 2
            delay(380L); stage = 3
        }
    }

    val pillW by animateDpAsState(
        targetValue = when (stage) {
            0 -> 12.dp
            1 -> 58.dp
            else -> 168.dp
        },
        animationSpec = LumaMotion.springSpec(reduceMotion),
        label = "spW"
    )
    val pillH by animateDpAsState(
        targetValue = when (stage) {
            0 -> 12.dp
            1 -> 34.dp
            else -> 44.dp
        },
        animationSpec = LumaMotion.springSpec(reduceMotion),
        label = "spH"
    )
    val dotAlpha by animateFloatAsState(
        targetValue = if (stage >= 3) 1f else 0f,
        animationSpec = LumaMotion.base(reduceMotion),
        label = "spDot"
    )
    val wordAlpha by animateFloatAsState(
        targetValue = if (stage >= 2) 1f else 0f,
        animationSpec = LumaMotion.slow(reduceMotion),
        label = "spWord"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NovaColors.Screen)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onContinue
            )
            .testTag("splash_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically)
    ) {
        Box(
            modifier = Modifier
                .size(pillW, pillH)
                .clip(RoundedCornerShape(44.dp))
                .background(Color.Black)
                .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(44.dp)),
            contentAlignment = Alignment.CenterEnd
        ) {
            Box(
                modifier = Modifier
                    .padding(end = 15.dp)
                    .size(9.dp)
                    .alpha(dotAlpha)
                    .clip(CircleShape)
                    .background(NovaColors.Live)
            )
        }
        Column(
            modifier = Modifier.alpha(wordAlpha),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "NARVO STUDIO",
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                letterSpacing = 1.4.sp
            )
            Image(
                painter = painterResource(R.drawable.luma_logo),
                contentDescription = "LUMA",
                contentScale = ContentScale.Fit,
                modifier = Modifier.width(210.dp).height(110.dp)
            )
            Text(
                text = "Live · Unified · Mobile · Assistant",
                color = NovaColors.Fg2,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.5.sp,
                letterSpacing = 0.4.sp
            )
            Text(
                text = "Your phone, more alive.",
                color = NovaColors.Fg,
                fontFamily = InterDisplayFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Tap to continue",
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                letterSpacing = 0.2.sp
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val step = state.obStep
    val reduceMotion = LocalReduceMotion.current || state.settings.reduce
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NovaColors.Screen)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top bar with back, 7 progress dots, Skip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 46.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (step > 0) {
                NovaBackButton(onClick = { vm.obBack() })
            } else {
                Spacer(Modifier.size(48.dp))
            }

            Row(
                modifier = Modifier.semantics { contentDescription = "Step ${step + 1} of 7" },
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (i in 0..6) {
                    val w by animateDpAsState(
                        targetValue = if (i == step) 20.dp else 5.dp,
                        animationSpec = LumaMotion.springSpec(reduceMotion),
                        label = "obDot$i"
                    )
                    Box(
                        modifier = Modifier
                            .size(w, 5.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (i == step) NovaColors.AppAccent else NovaColors.Fill)
                    )
                }
            }

            val skipInteraction = remember { MutableInteractionSource() }
            Text(
                text = "Skip",
                color = NovaColors.AppAccent,
                fontFamily = InterFontFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .lumaPressDip(skipInteraction)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(
                        interactionSource = skipInteraction,
                        indication = LocalIndication.current,
                        onClick = { vm.obSkip() }
                    )
                    .padding(horizontal = 8.dp, vertical = 10.dp)
                    .testTag("ob_skip_button")
            )
        }

        // Scrollable step body with LumaMotion step transition
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                val navDir = if (targetState >= initialState) NavTransition.PUSH else NavTransition.POP
                LumaMotion.screenTransition(navDir, reduceMotion)
            },
            label = "obStep",
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { currentStep ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (currentStep) {
                0 -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(216.dp)
                            .clip(RoundedCornerShape(34.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.luma_logo),
                            contentDescription = "LUMA",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.width(220.dp).height(116.dp)
                        )
                    }
                    ObHeading("The space around your camera, put to work")
                    ObBody("LUMA shows music, calls, timers and charging in a small pill that stays with you across apps. Tap it when you want more.")
                }

                1 -> {
                    Spacer(Modifier.height(112.dp))
                    ObHeading("Watch it respond")
                    ObBody("Pick an event. Then tap the Live Capsule to open it, or swipe it sideways when two things are happening.")
                    val picks = listOf(
                        Triple(ActivityKind.MUSIC, "music", "Music"),
                        Triple(ActivityKind.NOTIF, "bell", "Message"),
                        Triple(ActivityKind.INCOMING, "phone", "Call"),
                        Triple(ActivityKind.CHARGING, "bolt", "Charging"),
                        Triple(ActivityKind.TIMER, "timer", "Timer")
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        picks.forEach { (kind, icon, label) ->
                            NovaTriggerChip(
                                iconName = icon,
                                label = label,
                                pill = true,
                                onClick = { vm.obPick(kind) }
                            )
                        }
                    }
                }

                2 -> {
                    val perm = NovaData.permById("overlay")
                    val ok = state.isPermGranted("overlay")
                    ObArtBox {
                        FloatingLayersIllustration(reduceMotion = reduceMotion)
                    }
                    ObHeading("Let the capsule float")
                    ObBody(perm.why)
                    NovaBulletList(
                        listOf(
                            "check" to "Draws only the Live Capsule, over other apps",
                            "shield" to "Can’t read or tap what’s underneath"
                        )
                    )
                    NovaBadge(if (ok) "Granted" else "Not granted", if (ok) "ok" else "no")
                }

                3 -> {
                    val perm = NovaData.permById("notif")
                    val ok = state.isPermGranted("notif")
                    ObArtBox {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            listOf("mail", "pigeon", "cal").forEach { id ->
                                NovaMono(NovaData.appById(id), size = 46.dp, cornerRadius = 14.dp, fontSizeSp = 17f)
                            }
                        }
                    }
                    ObHeading("Bring messages and music")
                    ObBody(perm.why)
                    NovaBulletList(
                        listOf(
                            "eye" to "You choose which apps may appear",
                            "shield" to "Previews can be hidden completely"
                        )
                    )
                    NovaBadge(if (ok) "Granted" else "Not granted", if (ok) "ok" else "no")
                }

                4 -> {
                    ObHeading("Optional extras")
                    ObBody("Each one supports a single feature. Skip any you don’t want.")
                    val extras = listOf("battery", "post", "nearby", "phone", "answer")
                    NovaCard {
                        extras.forEachIndexed { idx, id ->
                            val p = NovaData.permById(id)
                            val ok = state.isPermGranted(id)
                            NovaRow(
                                iconName = p.icon,
                                title = p.name,
                                subtitle = p.level,
                                onClick = { vm.openSheet(ActiveSheet.Permission(id)) },
                                trailing = { NovaBadge(if (ok) "Granted" else "Review", if (ok) "ok" else "neutral") }
                            )
                            if (idx < extras.lastIndex) NovaDivider()
                        }
                    }
                }

                5 -> {
                    val miss = NovaData.GRANTABLE_PERMS.count { it.level == "Required" && !state.isPermGranted(it.id) }
                    ObHeading(if (miss > 0) "Check your setup" else "Everything required is ready")
                    ObBody(
                        if (miss > 0) "You can continue in demo mode and finish this later."
                        else "Your required permissions are ready."
                    )
                    NovaCard {
                        NovaData.GRANTABLE_PERMS.forEachIndexed { idx, p ->
                            val ok = state.isPermGranted(p.id)
                            NovaRow(
                                iconName = if (ok) "check" else p.icon,
                                title = p.name,
                                subtitle = p.level,
                                onClick = { vm.openSheet(ActiveSheet.Permission(p.id)) },
                                trailing = {
                                    NovaBadge(
                                        text = if (ok) "Granted" else "Not granted",
                                        state = if (ok) "ok" else if (p.level == "Required") "no" else "neutral"
                                    )
                                }
                            )
                            if (idx < NovaData.GRANTABLE_PERMS.lastIndex) NovaDivider()
                        }
                    }
                }

                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(216.dp)
                            .clip(RoundedCornerShape(34.dp))
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(Color(0xFF232326), Color(0xFF0C0C0D))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        val powerInteraction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .size(124.dp)
                                .lumaPressDip(powerInteraction, squashButton = true)
                                .clip(CircleShape)
                                .background(NovaColors.AppAccent)
                                .clickable(
                                    interactionSource = powerInteraction,
                                    indication = LocalIndication.current,
                                    onClick = { vm.obDone() }
                                )
                                .semantics { contentDescription = "Turn on LUMA" }
                                .testTag("ob_power_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            NovaIcon("power", size = 42.dp, tint = Color.White)
                        }
                    }
                    ObHeading("Ready when you are")
                    ObBody(
                        if (state.isPermGranted("overlay")) "Turn LUMA LIVE on to start."
                        else "Overlay access is needed over other apps. Demo mode works right away inside the app."
                    )
                }
            }
            }
        }

        // Footer action buttons
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when (step) {
                0 -> NovaButton("Get started", onClick = { vm.obNext() }, primary = true, block = true, modifier = Modifier.testTag("ob_next"))
                1 -> NovaButton("Continue", onClick = { vm.obNext() }, primary = true, block = true, modifier = Modifier.testTag("ob_next"))
                2, 3 -> {
                    val permId = if (step == 2) "overlay" else "notif"
                    val ok = state.isPermGranted(permId)
                    if (ok) {
                        NovaButton("Continue", onClick = { vm.obNext() }, primary = true, block = true, modifier = Modifier.testTag("ob_next"))
                    } else {
                        NovaButton(
                            "Review Android setting",
                            onClick = { vm.openSheet(ActiveSheet.Permission(permId)) },
                            primary = true,
                            block = true,
                            modifier = Modifier.testTag("ob_perm_btn")
                        )
                        Text(
                            text = "Not now",
                            color = NovaColors.AppAccent,
                            fontFamily = InterFontFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = { vm.obNext() })
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .testTag("ob_not_now")
                        )
                    }
                }
                4 -> {
                    NovaButton("Continue", onClick = { vm.obNext() }, primary = true, block = true, modifier = Modifier.testTag("ob_next"))
                    Text(
                        text = "Skip optional permissions",
                        color = NovaColors.AppAccent,
                        fontFamily = InterFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = { vm.obNext() })
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
                5 -> NovaButton("Continue", onClick = { vm.obNext() }, primary = true, block = true, modifier = Modifier.testTag("ob_next"))
                else -> NovaButton("Turn on LUMA", onClick = { vm.obDone() }, primary = true, block = true, modifier = Modifier.testTag("ob_done_button"))
            }
        }
    }
}

@Composable
private fun ObArtBox(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .clip(RoundedCornerShape(34.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF232326), Color(0xFF0C0C0D))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun ObHeading(text: String) {
    Text(
        text = text,
        color = NovaColors.Fg,
        fontFamily = InterDisplayFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.8).sp
    )
}

@Composable
private fun ObBody(text: String) {
    Text(
        text = text,
        color = NovaColors.Fg2,
        fontFamily = InterFontFamily,
        fontSize = 14.5.sp,
        lineHeight = 22.5.sp
    )
}

@Composable
private fun FloatingLayersIllustration(reduceMotion: Boolean) {
    val pillYState: State<Float> = if (reduceMotion) {
        remember { mutableFloatStateOf(0f) }
    } else {
        val inf = rememberInfiniteTransition(label = "obLayers")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = -5f,
            animationSpec = LumaMotion.loopReverse(LumaMotion.LOOP_OB_HOVER_MS),
            label = "obHover"
        )
    }
    Box(modifier = Modifier.size(150.dp)) {
        // Back layer
        Box(
            modifier = Modifier
                .offset(x = 20.dp, y = 26.dp)
                .size(110.dp, 120.dp)
                .alpha(0.45f)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF191C20))
                .border(1.dp, NovaColors.Line2, RoundedCornerShape(20.dp))
        )
        // Front app card layer
        Box(
            modifier = Modifier
                .offset(x = 20.dp, y = 14.dp)
                .size(110.dp, 120.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF191C20))
                .border(1.dp, NovaColors.Line2, RoundedCornerShape(20.dp))
        )
        // Floating island pill (graphicsLayer draw-phase hover)
        Box(
            modifier = Modifier
                .offset(x = 45.dp, y = 4.dp)
                .graphicsLayer {
                    translationY = pillYState.value.dp.toPx()
                }
                .size(60.dp, 20.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black)
                .border(1.dp, Color.White.copy(alpha = 0.40f), RoundedCornerShape(20.dp))
        )
    }
}
