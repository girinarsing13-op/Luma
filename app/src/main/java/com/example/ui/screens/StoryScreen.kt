package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.LocalReduceMotion
import com.example.ui.motion.LumaMotion
import com.example.ui.theme.NovaColors
import kotlinx.coroutines.delay

private val StoryAccentBlue = Color(0xFF0A84FF)
private val StoryHeartPink = Color(0xFFFF375F)
private val StoryTerminalRed = Color(0xFFFF453A)
private val StoryTerminalGreen = Color(0xFF30D158)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryScreen(
    firstRun: Boolean,
    onContinue: () -> Unit
) {
    val context = LocalContext.current
    val reduceMotion = LocalReduceMotion.current
    val scrollState = rememberScrollState()
    var showAboutSheet by remember { mutableStateOf(false) }
    var viewportHeightPx by remember { mutableFloatStateOf(0f) }

    // On first launch, hardware Back sends the app to the background without skipping the story.
    BackHandler(enabled = firstRun && !showAboutSheet) {
        (context as? Activity)?.moveTaskToBack(true)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NovaColors.Screen)
            .onGloballyPositioned { coords ->
                viewportHeightPx = coords.size.height.toFloat()
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 26.dp)
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.Start
        ) {
            Spacer(Modifier.height(64.dp))

            // Hero section
            StoryHero(reduceMotion = reduceMotion)

            Spacer(Modifier.height(56.dp))

            // 01 — EVERYTHING STARTS WITH AN IDEA.
            StoryChapter(
                number = "01",
                heading = "EVERYTHING STARTS WITH AN IDEA.",
                viewportHeightPx = viewportHeightPx,
                reduceMotion = reduceMotion,
                visual = { IdeaCapsuleVisual(reduceMotion = reduceMotion) }
            ) {
                StoryParagraph("Sometimes, you don’t need to be a professional to create something.")
                StoryParagraph("You just need an idea and the curiosity to find out whether you can bring it to life.")
                StoryEmphasizedParagraph(
                    prefix = "LUMA started with a simple thought: ",
                    emphasized = "What if Android could have a more interactive, beautiful and useful notification experience?"
                )
                StoryParagraph("And that’s where the journey began.")
            }

            Spacer(Modifier.height(56.dp))

            // 02 — MEET THE PERSON BEHIND IT.
            StoryChapter(
                number = "02",
                heading = "MEET THE PERSON BEHIND IT.",
                viewportHeightPx = viewportHeightPx,
                reduceMotion = reduceMotion,
                visual = { ClapperboardVisual(reduceMotion = reduceMotion) }
            ) {
                StoryParagraph("I’m Narsing Giri.", bold = true)
                StoryParagraph("I’m a filmmaker, a director and someone who loves creating things.")
                StoryParagraph("I’m not a professional software developer. I don’t know everything about coding.")
                StoryParagraph("I simply have ideas, curiosity and the desire to turn those ideas into something real.")
                StoryParagraph("Building applications is my hobby. Creating stories and cinema is another part of who I am.")
            }

            Spacer(Modifier.height(56.dp))

            // 03 — NOT BUILT ALONE.
            StoryChapter(
                number = "03",
                heading = "NOT BUILT ALONE.",
                viewportHeightPx = viewportHeightPx,
                reduceMotion = reduceMotion,
                visual = { CollaborationVisual(reduceMotion = reduceMotion) }
            ) {
                StoryParagraph("LUMA is a combination of imagination, technology, experimentation and collaboration.")
                StoryParagraph("I brought the original idea, creative direction and vision.")
                StoryParagraph("Google AI Studio helped bring the application to life.")
                StoryParagraph("ChatGPT helped me think through problems, understand concepts and refine the experience.")
                StoryParagraph("Claude helped me throughout the journey of building LUMA.")
                StoryParagraph("Different contributions, working towards one creation.")
                Spacer(Modifier.height(8.dp))
                StoryCreditsCard()
            }

            Spacer(Modifier.height(56.dp))

            // 04 — THE PART YOU DON’T SEE.
            StoryChapter(
                number = "04",
                heading = "THE PART YOU DON’T SEE.",
                viewportHeightPx = viewportHeightPx,
                reduceMotion = reduceMotion,
                visual = { TerminalBuildVisual(reduceMotion = reduceMotion) }
            ) {
                StoryParagraph("Behind this little application are countless attempts, broken builds, unexpected errors and things that didn’t work the way I imagined.")
                StoryParagraph("I spent hours trying to fix things, sometimes starting again from almost nothing.")
                StoryParagraph("It didn’t cost me a fortune in money.")
                StoryParagraph("It cost me time, patience and sometimes the one thing every creator struggles to keep: hope.")
                StoryParagraph("But eventually, here you are, looking at something that once existed only in my imagination.")
            }

            Spacer(Modifier.height(56.dp))

            // 05 — TECHNOLOGY SHOULD BE ACCESSIBLE.
            StoryChapter(
                number = "05",
                heading = "TECHNOLOGY SHOULD BE ACCESSIBLE.",
                viewportHeightPx = viewportHeightPx,
                reduceMotion = reduceMotion,
                visual = { FreeAccessVisual() }
            ) {
                StoryParagraph("I originally created LUMA for myself.")
                StoryParagraph("I wanted an experience that made my Android phone feel more alive.")
                StoryEmphasizedParagraph(
                    prefix = "But then I thought: ",
                    emphasized = "What if someone else wanted the same thing but didn’t know how to build it?"
                )
                StoryParagraph("So I decided to share it.")
                StoryParagraph("LUMA is free to use.", bold = true)
                StoryParagraph("No subscriptions. No premium walls. No mandatory payments.")
                StoryParagraph("My intention is to keep it free in the future too.")
                StoryParagraph("Technology should be something people can enjoy, not something everyone has to pay to experience.")
            }

            Spacer(Modifier.height(56.dp))

            // 06 — IF YOU FEEL LIKE SUPPORTING.
            StoryChapter(
                number = "06",
                heading = "IF YOU FEEL LIKE SUPPORTING.",
                viewportHeightPx = viewportHeightPx,
                reduceMotion = reduceMotion,
                visual = { SupportHeartVisual(reduceMotion = reduceMotion) }
            ) {
                StoryParagraph("If you enjoy LUMA and ever feel like supporting the person behind it, you’ll have that option in the future.")
                StoryParagraph("Even ₹1 would mean something.")
                StoryParagraph("But please remember:")
                StoryParagraph("You don’t owe me anything.", bold = true)
                StoryParagraph("Support will always be optional.")
                StoryParagraph("No features will be locked. No subscriptions will be introduced just for support. The application will remain free.")
            }

            Spacer(Modifier.height(56.dp))

            // 07 — THANK YOU FOR BEING HERE.
            StoryChapter(
                number = "07",
                heading = "THANK YOU FOR BEING HERE.",
                viewportHeightPx = viewportHeightPx,
                reduceMotion = reduceMotion,
                visual = { LumaLogoGlowVisual(reduceMotion = reduceMotion) }
            ) {
                StoryParagraph("If you’ve read this until the end, thank you.")
                StoryParagraph("Thank you for giving something I created a place on your phone.")
                StoryParagraph("I’m still learning, still experimenting and still creating.")
                StoryParagraph("LUMA is just one small part of that journey.")
                StoryParagraph("You’re not just using an application. You’re experiencing something that once existed only as an idea.")
                StoryParagraph("Take care.")
                StoryParagraph("And enjoy LUMA.", bold = true)
            }

            Spacer(Modifier.height(56.dp))

            // Final signature
            StorySignature()

            Spacer(Modifier.height(34.dp))

            // Primary action button ("Enter LUMA" on first run, "Done" when replayed from About)
            Button(
                onClick = onContinue,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("story_continue_btn"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = StoryAccentBlue,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = if (firstRun) "Enter LUMA" else "Done",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.2).sp
                )
            }

            Spacer(Modifier.height(48.dp))
        }

        // Top subtle fade + floating "About LUMA" pill (no Skip / no Close X)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to NovaColors.Screen,
                        0.68f to NovaColors.Screen.copy(alpha = 0.92f),
                        1f to Color.Transparent
                    )
                )
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .height(48.dp)
                    .clickable(
                        role = Role.Button,
                        onClick = { showAboutSheet = true }
                    )
                    .testTag("story_about_luma_btn"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(NovaColors.Surface1)
                        .border(1.dp, NovaColors.Line2, RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "About LUMA",
                        color = NovaColors.Fg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Bottom subtle fade
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(34.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to NovaColors.Screen
                    )
                )
        )
    }

    if (showAboutSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAboutSheet = false },
            sheetState = sheetState,
            containerColor = NovaColors.Surface1,
            contentColor = NovaColors.Fg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "About LUMA",
                    color = NovaColors.Fg,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp
                )
                Text(
                    text = "LUMA stands for Live, Unified, Mobile, Assistant.",
                    color = NovaColors.Fg,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 22.sp
                )
                Text(
                    text = "LUMA LIVE brings notifications, music, calls, charging information and supported live activities together in one interactive capsule on your Android device.",
                    color = NovaColors.Fg2,
                    fontSize = 14.5.sp,
                    lineHeight = 21.sp
                )
                Text(
                    text = "NARVO: Narrative, Artistry, Research, Vision, Originality. An independent creative and technology studio turning imagination into experiences.",
                    color = NovaColors.Fg2,
                    fontSize = 14.5.sp,
                    lineHeight = 21.sp
                )
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = { showAboutSheet = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("story_about_sheet_close_btn"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StoryAccentBlue,
                        contentColor = Color.White
                    )
                ) {
                    Text(
                        text = "Close",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun StoryHero(reduceMotion: Boolean) {
    var revealed by remember { mutableStateOf(reduceMotion) }
    LaunchedEffect(reduceMotion) {
        if (!reduceMotion) {
            delay(60)
            revealed = true
        } else {
            revealed = true
        }
    }
    val progress by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = if (reduceMotion) tween(0) else tween(700, easing = LumaMotion.EaseOut),
        label = "storyHeroReveal"
    )
    val density = LocalDensity.current
    val shiftPx = with(density) { (18.dp * (1f - progress)).toPx() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 10.dp)
            .graphicsLayer {
                alpha = progress
                translationY = shiftPx
            },
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = "NARVO STUDIO PRESENTS",
            color = NovaColors.Fg2,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.8.sp
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "The Art\n& The Artist",
            color = NovaColors.Fg,
            fontSize = 46.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 48.sp,
            letterSpacing = (-1.15).sp
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "A short letter from the person who made LUMA.",
            color = NovaColors.Fg2,
            fontSize = 16.sp,
            lineHeight = 23.sp
        )
        Spacer(Modifier.height(28.dp))
        ScrollCuePill(reduceMotion = reduceMotion)
    }
}

@Composable
private fun ScrollCuePill(reduceMotion: Boolean) {
    val dotOffsetY = if (reduceMotion) {
        0f
    } else {
        val inf = rememberInfiniteTransition(label = "scrollCue")
        val v by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "scrollCueDot"
        )
        v
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(width = 22.dp, height = 36.dp)
                .clip(RoundedCornerShape(999.dp))
                .border(1.5.dp, NovaColors.Fg3, RoundedCornerShape(999.dp)),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .offset(y = (dotOffsetY * 14f).dp)
                    .size(width = 3.dp, height = 7.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(NovaColors.Fg2)
            )
        }
        Text(
            text = "Scroll to read",
            color = NovaColors.Fg3,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun StoryChapter(
    number: String,
    heading: String,
    viewportHeightPx: Float,
    reduceMotion: Boolean,
    visual: @Composable () -> Unit,
    body: @Composable () -> Unit
) {
    var revealed by remember { mutableStateOf(reduceMotion) }
    val progress by animateFloatAsState(
        targetValue = if (revealed || reduceMotion) 1f else 0f,
        animationSpec = if (reduceMotion) tween(0) else tween(700, easing = LumaMotion.EaseOut),
        label = "storyChapter_$number"
    )
    val density = LocalDensity.current
    val shiftPx = with(density) { (18.dp * (1f - progress)).toPx() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                if (!revealed && viewportHeightPx > 0f) {
                    val topY = coords.positionInWindow().y
                    if (topY < viewportHeightPx * 0.94f) {
                        revealed = true
                    }
                }
            }
            .graphicsLayer {
                alpha = progress
                translationY = shiftPx
            },
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = number,
                color = StoryAccentBlue,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Box(
                modifier = Modifier
                    .width(20.dp)
                    .height(1.dp)
                    .background(NovaColors.Line2)
            )
            Text(
                text = heading,
                color = NovaColors.Fg2,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp
            )
        }

        // Chapter visual card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(NovaColors.Surface1)
                .border(1.dp, NovaColors.Line, RoundedCornerShape(22.dp))
                .padding(vertical = 24.dp, horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            visual()
        }

        Spacer(Modifier.height(2.dp))

        body()
    }
}

@Composable
private fun StoryParagraph(text: String, bold: Boolean = false) {
    Text(
        text = text,
        color = if (bold) NovaColors.Fg else NovaColors.Fg2,
        fontSize = 16.sp,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        lineHeight = 25.sp
    )
}

@Composable
private fun StoryEmphasizedParagraph(prefix: String, emphasized: String) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = NovaColors.Fg2, fontWeight = FontWeight.Normal)) {
                append(prefix)
            }
            withStyle(SpanStyle(color = NovaColors.Fg, fontWeight = FontWeight.Medium)) {
                append(emphasized)
            }
        },
        fontSize = 16.sp,
        lineHeight = 25.sp
    )
}

// --- Visual 01: White 16dp dot stretching into a 128dp #0A84FF glowing capsule and back (4.2s) ---
@Composable
private fun IdeaCapsuleVisual(reduceMotion: Boolean) {
    val morph = if (reduceMotion) {
        1f
    } else {
        val inf = rememberInfiniteTransition(label = "ideaMorph")
        val v by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = 4200
                    0f at 0
                    0f at 500
                    1f at 1650 using FastOutSlowInEasing
                    1f at 2750
                    0f at 3800 using FastOutSlowInEasing
                    0f at 4200
                },
                repeatMode = RepeatMode.Restart
            ),
            label = "ideaCapsuleT"
        )
        v
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .semantics { contentDescription = "A small white dot expanding into a glowing blue capsule" }
    ) {
        val minW = 16.dp.toPx()
        val maxW = 128.dp.toPx()
        val minH = 16.dp.toPx()
        val maxH = 34.dp.toPx()
        val w = minW + (maxW - minW) * morph
        val h = minH + (maxH - minH) * morph
        val cx = size.width / 2f
        val cy = size.height / 2f

        if (morph > 0.05f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        StoryAccentBlue.copy(alpha = 0.36f * morph),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = maxW * 0.72f
                ),
                radius = maxW * 0.72f,
                center = Offset(cx, cy)
            )
        }

        val pillColor = androidx.compose.ui.graphics.lerp(Color.White, StoryAccentBlue, morph)
        drawRoundRect(
            color = pillColor,
            topLeft = Offset(cx - w / 2f, cy - h / 2f),
            size = Size(w, h),
            cornerRadius = CornerRadius(h / 2f, h / 2f)
        )
    }
}

// --- Visual 02: Film clapperboard snapping -24° -> 0° (3.6s loop) ---
@Composable
private fun ClapperboardVisual(reduceMotion: Boolean) {
    val angle = if (reduceMotion) {
        -12f
    } else {
        val inf = rememberInfiniteTransition(label = "clapper")
        val v by inf.animateFloat(
            initialValue = -24f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = 3600
                    -24f at 0
                    -24f at 900
                    0f at 1180 using FastOutSlowInEasing
                    0f at 2450
                    -24f at 3200 using FastOutSlowInEasing
                    -24f at 3600
                },
                repeatMode = RepeatMode.Restart
            ),
            label = "clapperAngle"
        )
        v
    }

    val fg = NovaColors.Fg
    val fg2 = NovaColors.Fg2
    val surface = NovaColors.Surface2

    Canvas(
        modifier = Modifier
            .size(width = 124.dp, height = 96.dp)
            .semantics { contentDescription = "Animated film clapperboard" }
    ) {
        val boardW = 86.dp.toPx()
        val boardH = 54.dp.toPx()
        val clapperH = 14.dp.toPx()
        val left = (size.width - boardW) / 2f
        val top = size.height - boardH - 6.dp.toPx()

        // Main slate body
        drawRoundRect(
            color = surface,
            topLeft = Offset(left, top),
            size = Size(boardW, boardH),
            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
        )
        drawRoundRect(
            color = fg.copy(alpha = 0.28f),
            topLeft = Offset(left, top),
            size = Size(boardW, boardH),
            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
            style = Stroke(width = 1.5.dp.toPx())
        )
        // Slate horizontal guide lines
        val lineY1 = top + boardH * 0.42f
        val lineY2 = top + boardH * 0.68f
        drawLine(
            color = fg2.copy(alpha = 0.35f),
            start = Offset(left + 12.dp.toPx(), lineY1),
            end = Offset(left + boardW - 12.dp.toPx(), lineY1),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = fg2.copy(alpha = 0.25f),
            start = Offset(left + 12.dp.toPx(), lineY2),
            end = Offset(left + boardW * 0.62f, lineY2),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Rotating clapper arm pivoted at bottom-left hinge
        val hinge = Offset(left + 2.dp.toPx(), top)
        rotate(degrees = angle, pivot = hinge) {
            drawRoundRect(
                color = fg,
                topLeft = Offset(left, top - clapperH - 2.dp.toPx()),
                size = Size(boardW, clapperH),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
            // Diagonal stripes
            val stripeW = 9.dp.toPx()
            val gap = 16.dp.toPx()
            var sx = left + 8.dp.toPx()
            while (sx < left + boardW - 8.dp.toPx()) {
                val p = Path().apply {
                    moveTo(sx, top - 2.dp.toPx())
                    lineTo(sx + stripeW, top - 2.dp.toPx())
                    lineTo(sx + stripeW + 6.dp.toPx(), top - clapperH - 2.dp.toPx())
                    lineTo(sx + 6.dp.toPx(), top - clapperH - 2.dp.toPx())
                    close()
                }
                drawPath(p, color = StoryAccentBlue)
                sx += gap
            }
        }
        // Hinge rivet
        drawCircle(
            color = StoryAccentBlue,
            radius = 3.dp.toPx(),
            center = Offset(left + 5.dp.toPx(), top)
        )
    }
}

// --- Visual 03: 4 nodes (N, AI, GPT, C) with dashed bezier paths into central #0A84FF capsule ---
@Composable
private fun CollaborationVisual(reduceMotion: Boolean) {
    val dashPhase = if (reduceMotion) {
        0f
    } else {
        val inf = rememberInfiniteTransition(label = "collabDash")
        val v by inf.animateFloat(
            initialValue = 0f,
            targetValue = 36f,
            animationSpec = infiniteRepeatable(
                animation = tween(1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dashPhase"
        )
        v
    }

    val fg = NovaColors.Fg
    val nodeSurface = NovaColors.Surface2
    val lineColor = StoryAccentBlue.copy(alpha = 0.65f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(142.dp)
            .semantics { contentDescription = "Four contributor nodes flowing into a central LUMA capsule" }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val nodes = listOf(
                Offset(cx - 98.dp.toPx(), cy - 42.dp.toPx()),
                Offset(cx + 98.dp.toPx(), cy - 42.dp.toPx()),
                Offset(cx - 98.dp.toPx(), cy + 42.dp.toPx()),
                Offset(cx + 98.dp.toPx(), cy + 42.dp.toPx())
            )
            val effect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), -dashPhase)
            nodes.forEach { pt ->
                val path = Path().apply {
                    moveTo(pt.x, pt.y)
                    quadraticTo(
                        (pt.x + cx) / 2f,
                        pt.y,
                        cx,
                        cy
                    )
                }
                drawPath(
                    path = path,
                    color = lineColor,
                    style = Stroke(width = 1.6.dp.toPx(), pathEffect = effect, cap = StrokeCap.Round)
                )
            }
            // Central glowing capsule
            val pillW = 74.dp.toPx()
            val pillH = 28.dp.toPx()
            drawRoundRect(
                color = StoryAccentBlue,
                topLeft = Offset(cx - pillW / 2f, cy - pillH / 2f),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillH / 2f, pillH / 2f)
            )
        }

        val labels = listOf("N", "AI", "GPT", "C")
        val alignments = listOf(
            Alignment.TopStart,
            Alignment.TopEnd,
            Alignment.BottomStart,
            Alignment.BottomEnd
        )
        labels.forEachIndexed { idx, label ->
            Box(
                modifier = Modifier
                    .align(alignments[idx])
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(nodeSurface)
                    .border(1.dp, NovaColors.Line2, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = fg,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        Text(
            text = "LUMA",
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            modifier = Modifier.align(Alignment.Center)
        )
    }
}

@Composable
private fun StoryCreditsCard() {
    val credits = remember {
        listOf(
            "Original idea and creative direction" to "Narsing Giri",
            "Development environment" to "Google AI Studio",
            "Creative and technical assistance" to "ChatGPT",
            "Development assistance" to "Claude"
        )
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(NovaColors.Surface1)
            .border(1.dp, NovaColors.Line, RoundedCornerShape(18.dp))
    ) {
        credits.forEachIndexed { idx, (role, name) ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 13.dp)
            ) {
                Text(
                    text = role,
                    color = NovaColors.Fg2,
                    fontSize = 12.5.sp
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = name,
                    color = NovaColors.Fg,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (idx < credits.lastIndex) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(0.8.dp)
                        .background(NovaColors.Line)
                )
            }
        }
    }
}

// --- Visual 04: Monospace terminal printing sequential build failures then success ---
@Composable
private fun TerminalBuildVisual(reduceMotion: Boolean) {
    val lines = remember {
        listOf(
            "Build failed" to StoryTerminalRed,
            "Build failed" to StoryTerminalRed,
            "Unexpected error" to StoryTerminalRed,
            "Build failed" to StoryTerminalRed,
            "Start again" to StoryTerminalRed,
            "Build successful" to StoryTerminalGreen
        )
    }
    var visibleCount by remember(reduceMotion) { mutableStateOf(if (reduceMotion) lines.size else 1) }

    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            visibleCount = lines.size
            return@LaunchedEffect
        }
        while (true) {
            for (count in 1..lines.size) {
                visibleCount = count
                delay(if (count == lines.size) 2200L else 520L)
            }
            visibleCount = 0
            delay(360L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0E0F12))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        lines.forEachIndexed { idx, (text, color) ->
            val shown = idx < visibleCount
            Text(
                text = if (idx == lines.lastIndex) "✓ $text" else "× $text",
                color = color,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (idx == lines.lastIndex) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.alpha(if (shown) 1f else 0f)
            )
        }
    }
}

// --- Visual 05: ₹0 + free commitments ---
@Composable
private fun FreeAccessVisual() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "₹0",
            color = NovaColors.Fg,
            fontSize = 54.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1.5).sp
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "No subscriptions",
                color = NovaColors.Fg2,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "No premium walls",
                color = NovaColors.Fg2,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "No mandatory payments",
                color = NovaColors.Fg2,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

// --- Visual 06: Softly pulsing #FF375F heart + "Optional. Always." ---
@Composable
private fun SupportHeartVisual(reduceMotion: Boolean) {
    val heartScale = if (reduceMotion) {
        1f
    } else {
        val inf = rememberInfiniteTransition(label = "heartBeat")
        val v by inf.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(
                animation = tween(1150, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "heartScale"
        )
        v
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Canvas(
            modifier = Modifier
                .size(54.dp)
                .scale(heartScale)
                .semantics { contentDescription = "Pulsing heart icon" }
        ) {
            val w = size.width
            val h = size.height
            val path = Path().apply {
                moveTo(w * 0.5f, h * 0.86f)
                cubicTo(w * 0.12f, h * 0.60f, w * 0.04f, h * 0.28f, w * 0.26f, h * 0.16f)
                cubicTo(w * 0.39f, h * 0.09f, w * 0.48f, h * 0.19f, w * 0.5f, h * 0.28f)
                cubicTo(w * 0.52f, h * 0.19f, w * 0.61f, h * 0.09f, w * 0.74f, h * 0.16f)
                cubicTo(w * 0.96f, h * 0.28f, w * 0.88f, h * 0.60f, w * 0.5f, h * 0.86f)
                close()
            }
            drawPath(path, color = StoryHeartPink)
        }
        Text(
            text = "Optional. Always.",
            color = NovaColors.Fg2,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

// --- Visual 07: LUMA logo with gentle scale/glow pulse on dark container ---
@Composable
private fun LumaLogoGlowVisual(reduceMotion: Boolean) {
    val pulse = if (reduceMotion) {
        1f
    } else {
        val inf = rememberInfiniteTransition(label = "lumaLogoPulse")
        val v by inf.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(1900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "logoScale"
        )
        v
    }

    Box(
        modifier = Modifier
            .size(104.dp)
            .scale(pulse),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        StoryAccentBlue.copy(alpha = 0.34f),
                        Color.Transparent
                    )
                )
            )
        }
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color.Black)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.luma_logo),
                contentDescription = "LUMA logo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(22.dp))
            )
        }
    }
}

@Composable
private fun StorySignature() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "NARVO STUDIO",
            color = NovaColors.Fg,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 3.2.sp,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Created by Narsing Giri.",
            color = NovaColors.Fg2,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Dream. Create. Share.",
            color = StoryAccentBlue,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
    }
}
