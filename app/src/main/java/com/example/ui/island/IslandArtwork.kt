package com.example.ui.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.NovaData
import com.example.model.TeamInfo
import com.example.ui.components.LocalReduceMotion
import com.example.ui.components.NovaIcon
import com.example.ui.motion.LumaMotion
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.NovaColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AlbumArt(
    trackIndex: Int,
    size: Dp,
    cornerRadius: Dp = 14.dp,
    modifier: Modifier = Modifier
) {
    val track = NovaData.TRACKS[trackIndex.coerceIn(0, NovaData.TRACKS.lastIndex)]
    Canvas(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
    ) {
        val k = this.size.minDimension / 64f
        drawRect(track.artBg)
        when (trackIndex % 3) {
            0 -> {
                drawCircle(track.artMid, radius = 23f * k, center = Offset(32f * k, 40f * k))
                drawRect(track.artBg, topLeft = Offset(0f, 40f * k), size = Size(64f * k, 24f * k))
                drawLine(track.artFg, Offset(8f * k, 46f * k), Offset(56f * k, 46f * k), strokeWidth = 2.5f * k, cap = StrokeCap.Round)
                drawLine(track.artFg, Offset(15f * k, 53f * k), Offset(49f * k, 53f * k), strokeWidth = 2.5f * k, cap = StrokeCap.Round)
                drawLine(track.artFg, Offset(23f * k, 59f * k), Offset(41f * k, 59f * k), strokeWidth = 2.5f * k, cap = StrokeCap.Round)
            }
            1 -> {
                drawCircle(track.artFg, radius = 15f * k, center = Offset(22f * k, 24f * k))
                drawRoundRect(
                    color = track.artMid.copy(alpha = 0.85f),
                    topLeft = Offset(24f * k, 20f * k),
                    size = Size(30f * k, 34f * k),
                    cornerRadius = CornerRadius(15f * k, 15f * k)
                )
                val p = Path().apply {
                    moveTo(0f, 51f * k)
                    lineTo(64f * k, 38f * k)
                    lineTo(64f * k, 64f * k)
                    lineTo(0f, 64f * k)
                    close()
                }
                drawPath(p, track.artMid.copy(alpha = 0.4f))
            }
            else -> {
                val p1 = Path().apply {
                    moveTo(32f * k, 8f * k)
                    lineTo(55f * k, 55f * k)
                    lineTo(9f * k, 55f * k)
                    close()
                }
                val p2 = Path().apply {
                    moveTo(32f * k, 24f * k)
                    lineTo(44f * k, 55f * k)
                    lineTo(20f * k, 55f * k)
                    close()
                }
                drawPath(p1, track.artMid)
                drawPath(p2, track.artFg)
                drawCircle(track.artFg, radius = 4f * k, center = Offset(49f * k, 15f * k))
            }
        }
    }
}

@Composable
fun EqualizerWave(
    playing: Boolean,
    color: Color,
    bars: Int = 5,
    height: Dp = 18.dp,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val barStates: List<State<Float>> = if (playing && !reduceMotion) {
        val inf = rememberInfiniteTransition(label = "eq")
        List(bars) { idx ->
            val dur = LumaMotion.LOOP_EQ_DURATIONS_MS[idx % LumaMotion.LOOP_EQ_DURATIONS_MS.size]
            inf.animateFloat(
                initialValue = 0.2f,
                targetValue = 1.0f,
                animationSpec = LumaMotion.loopReverse(dur),
                label = "bar$idx"
            )
        }
    } else {
        List(bars) { remember { mutableFloatStateOf(0.22f) } }
    }
    val totalWidth = (3f * bars + 2.5f * (bars - 1).coerceAtLeast(0)).dp
    Canvas(modifier = modifier.size(width = totalWidth, height = height)) {
        val barW = 3.dp.toPx()
        val gap = 2.5.dp.toPx()
        val corner = CornerRadius(barW / 2f, barW / 2f)
        for (i in 0 until bars) {
            val f = barStates[i].value.coerceIn(0.15f, 1f)
            val bh = size.height * f
            val top = (size.height - bh) / 2f
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barW + gap), top),
                size = Size(barW, bh),
                cornerRadius = corner
            )
        }
    }
}

@Composable
fun VoiceMeter(
    live: Boolean,
    height: Dp = 20.dp,
    barWidth: Dp = 2.5.dp,
    gap: Dp = 1.8.dp,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val effectiveReduce = reduceMotion || LocalReduceMotion.current
    val timeSecState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(live, effectiveReduce) {
        if (!live || effectiveReduce) return@LaunchedEffect
        val start = System.nanoTime()
        while (true) {
            withFrameNanos { ns ->
                timeSecState.floatValue = ((ns - start) / 1_000_000_000.0).toFloat()
            }
        }
    }
    val bars = NovaData.VBARS
    val barColors = remember(live) {
        if (live) {
            List(bars.size) { i ->
                val mix = ((i * 0.07f) - 0.12f).coerceIn(0f, 1f)
                lerp(NovaColors.VoiceGreen, NovaColors.VoiceOrange, mix)
            }
        } else {
            val idleColor = Color.White.copy(alpha = 0.5f)
            List(bars.size) { idleColor }
        }
    }
    val totalWidth = barWidth * bars.size + gap * (bars.size - 1).coerceAtLeast(0)
    Canvas(modifier = modifier.size(width = totalWidth, height = height)) {
        val t = timeSecState.floatValue
        val bw = barWidth.toPx()
        val gapPx = gap.toPx()
        val corner = CornerRadius(3.dp.toPx(), 3.dp.toPx())
        val talk = if (live && !effectiveReduce) {
            0.5f + 0.5f * sin(t * 2.3f) * sin(t * 0.9f + 1.3f)
        } else {
            0f
        }
        for (i in bars.indices) {
            val base = bars[i]
            val v = when {
                !live -> 0.15f
                effectiveReduce -> base
                else -> {
                    val x = t * 11f + i
                    (base * (0.72f + 0.28f * talk + 0.34f * sin(x * 1.7f) * sin(x * 0.53f))).coerceIn(0.14f, 1f)
                }
            }
            val bh = size.height * v
            val top = (size.height - bh) * 0.5f
            drawRoundRect(
                color = barColors[i],
                topLeft = Offset(i * (bw + gapPx), top),
                size = Size(bw, bh),
                cornerRadius = corner
            )
        }
    }
}

@Composable
fun ProgressRing(
    progress: Float,
    color: Color,
    size: Dp,
    strokeWidth: Dp = 3.dp,
    trackAlpha: Float = 0.24f,
    modifier: Modifier = Modifier,
    content: (@Composable () -> Unit)? = null
) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sw = strokeWidth.toPx()
            val inset = sw / 2f
            val arcSize = Size(this.size.width - sw, this.size.height - sw)
            drawArc(
                color = color.copy(alpha = trackAlpha),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = sw)
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = sw, cap = StrokeCap.Round)
            )
        }
        if (content != null) content()
    }
}

@Composable
fun IndeterminateProgressRing(
    color: Color,
    size: Dp,
    strokeWidth: Dp = 3.dp,
    trackAlpha: Float = 0.24f,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier,
    content: (@Composable () -> Unit)? = null
) {
    val startAngleState: State<Float> = if (reduceMotion) {
        remember { mutableFloatStateOf(-90f) }
    } else {
        val inf = rememberInfiniteTransition(label = "indetRing")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = LumaMotion.loopLinear(LumaMotion.LOOP_INDET_RING_MS),
            label = "indetRingAngle"
        )
    }
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val startAngle = startAngleState.value
            val sw = strokeWidth.toPx()
            val inset = sw / 2f
            val arcSize = Size(this.size.width - sw, this.size.height - sw)
            drawArc(
                color = color.copy(alpha = trackAlpha),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = sw)
            )
            drawArc(
                color = color,
                startAngle = startAngle,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = sw, cap = StrokeCap.Round)
            )
        }
        if (content != null) content()
    }
}

@Composable
fun IndeterminateProgressBar(
    color: Color,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val phaseState: State<Float> = if (reduceMotion) {
        remember { mutableFloatStateOf(0.35f) }
    } else {
        val inf = rememberInfiniteTransition(label = "indetBar")
        inf.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.0f,
            animationSpec = LumaMotion.loopLinear(LumaMotion.LOOP_INDET_BAR_MS),
            label = "indetBarPhase"
        )
    }
    Canvas(modifier = modifier) {
        val phase = phaseState.value
        val h = size.height
        val radius = CornerRadius(h / 2f, h / 2f)
        drawRoundRect(
            color = Color.White.copy(alpha = 0.14f),
            cornerRadius = radius
        )
        val segW = size.width * 0.36f
        val left = (phase * size.width).coerceIn(0f, size.width)
        val right = (phase * size.width + segW).coerceIn(0f, size.width)
        if (right > left) {
            drawRoundRect(
                color = color,
                topLeft = Offset(left, 0f),
                size = Size(right - left, h),
                cornerRadius = radius
            )
        }
    }
}

@Composable
fun DoneCheckmark(
    size: Dp = 42.dp,
    color: Color = NovaColors.Live,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val ringProg = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val tickProg = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            ringProg.snapTo(1f)
            tickProg.snapTo(1f)
        } else {
            ringProg.animateTo(1f, LumaMotion.slow(delayMs = 50))
            tickProg.animateTo(1f, LumaMotion.base())
        }
    }
    Canvas(modifier = modifier.size(size)) {
        val k = this.size.minDimension / 32f
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 360f * ringProg.value,
            useCenter = false,
            topLeft = Offset(2.5f * k, 2.5f * k),
            size = Size(27f * k, 27f * k),
            style = Stroke(width = 2.4f * k, cap = StrokeCap.Round)
        )
        if (tickProg.value > 0f) {
            val p1 = Offset(9.5f * k, 16.5f * k)
            val p2 = Offset(14f * k, 21f * k)
            val p3 = Offset(22.5f * k, 11.5f * k)
            val path = Path().apply {
                moveTo(p1.x, p1.y)
                if (tickProg.value < 0.35f) {
                    val t = tickProg.value / 0.35f
                    lineTo(p1.x + (p2.x - p1.x) * t, p1.y + (p2.y - p1.y) * t)
                } else {
                    lineTo(p2.x, p2.y)
                    val t = ((tickProg.value - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    lineTo(p2.x + (p3.x - p2.x) * t, p2.y + (p3.y - p2.y) * t)
                }
            }
            drawPath(path, color, style = Stroke(width = 3f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun BatteryLiquidBar(
    level: Int,
    height: Dp = 46.dp,
    reduceMotion: Boolean = false,
    wattLabel: String? = "33 W",
    modifier: Modifier = Modifier
) {
    val dotPhaseState: State<Float> = if (reduceMotion) {
        remember { mutableFloatStateOf(0f) }
    } else {
        val inf = rememberInfiniteTransition(label = "batt")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = LumaMotion.loopLinear(LumaMotion.LOOP_BATTERY_FLOW_MS),
            label = "battFlow"
        )
    }
    val frac = (level / 100f).coerceIn(0.05f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.09f))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val dotPhase = dotPhaseState.value
            val fillW = size.width * frac
            drawRect(color = NovaColors.AcceptGreen, size = Size(fillW, size.height))
            if (!reduceMotion && fillW > 12f) {
                val ys = listOf(0.5f, 0.3f, 0.68f)
                val offsets = listOf(0f, 0.33f, 0.66f)
                for (i in 0..2) {
                    val p = (dotPhase + offsets[i]) % 1f
                    val alpha = if (p < 0.2f) p / 0.2f * 0.8f else (1f - p) * 0.8f
                    drawCircle(
                        color = Color(0xFFD9FFE6).copy(alpha = alpha.coerceIn(0f, 0.8f)),
                        radius = 2.5.dp.toPx(),
                        center = Offset(fillW * p, size.height * ys[i])
                    )
                }
            }
        }
        if (!wattLabel.isNullOrEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 15.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = wattLabel,
                    color = Color.White,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp
                )
            }
        }
    }
}

@Composable
fun CompactBatteryIcon(level: Int, modifier: Modifier = Modifier) {
    val frac = (level / 100f).coerceIn(0.08f, 1f)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(23.dp, 12.dp)
                .border(1.5.dp, Color.White.copy(alpha = 0.42f), RoundedCornerShape(4.dp))
                .padding(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(frac)
                    .clip(RoundedCornerShape(2.dp))
                    .background(NovaColors.Live)
            )
        }
        Box(
            modifier = Modifier
                .padding(start = 1.dp)
                .size(2.dp, 4.dp)
                .clip(RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp))
                .background(Color.White.copy(alpha = 0.42f))
        )
    }
}

@Composable
fun FaceUnlockAnimation(
    size: Dp,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val prog = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            prog.snapTo(1f)
        } else {
            prog.snapTo(0f)
            prog.animateTo(1f, LumaMotion.progressLinear(LumaMotion.FACE_UNLOCK_MS, reduce = false))
        }
    }
    val p = prog.value
    Canvas(modifier = modifier.size(size)) {
        val box = this.size.minDimension * 0.56f
        val left = (this.size.width - box) / 2f
        val top = (this.size.height - box) / 2f
        val k = box / 64f

        fun drawFaceFeatures(color: Color, alpha: Float) {
            if (alpha <= 0.01f) return
            val c = color.copy(alpha = alpha)
            val sw = 4f * k
            drawLine(c, Offset(left + 23f * k, top + 24f * k), Offset(left + 23f * k, top + 30f * k), sw, StrokeCap.Round)
            drawLine(c, Offset(left + 41f * k, top + 24f * k), Offset(left + 41f * k, top + 30f * k), sw, StrokeCap.Round)
            val nose = Path().apply {
                moveTo(left + 33f * k, top + 24f * k)
                lineTo(left + 33f * k, top + 36f * k)
                lineTo(left + 29f * k, top + 36f * k)
            }
            drawPath(nose, c, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            val smile = Path().apply {
                moveTo(left + 23f * k, top + 43f * k)
                quadraticTo(left + 32f * k, top + 51f * k, left + 41f * k, top + 43f * k)
            }
            drawPath(smile, c, style = Stroke(sw, cap = StrokeCap.Round))
        }

        // Phase 1: Scan brackets (0..0.35)
        if (!reduceMotion && p < 0.36f) {
            val a = when {
                p < 0.1f -> p / 0.1f
                p < 0.27f -> 1f
                else -> (1f - (p - 0.27f) / 0.09f).coerceIn(0f, 1f)
            }
            val sc = if (p < 0.12f) 0.6f + 0.45f * (p / 0.12f) else 1f
            scale(sc, sc, Offset(this.size.width / 2f, this.size.height / 2f)) {
                val c = Color.White.copy(alpha = a)
                val sw = 4f * k
                val corners = listOf(
                    Path().apply { moveTo(left + 5 * k, top + 18 * k); lineTo(left + 5 * k, top + 11 * k); quadraticTo(left + 5 * k, top + 5 * k, left + 11 * k, top + 5 * k); lineTo(left + 18 * k, top + 5 * k) },
                    Path().apply { moveTo(left + 46 * k, top + 5 * k); lineTo(left + 53 * k, top + 5 * k); quadraticTo(left + 59 * k, top + 5 * k, left + 59 * k, top + 11 * k); lineTo(left + 59 * k, top + 18 * k) },
                    Path().apply { moveTo(left + 59 * k, top + 46 * k); lineTo(left + 59 * k, top + 53 * k); quadraticTo(left + 59 * k, top + 59 * k, left + 53 * k, top + 59 * k); lineTo(left + 46 * k, top + 59 * k) },
                    Path().apply { moveTo(left + 18 * k, top + 59 * k); lineTo(left + 11 * k, top + 59 * k); quadraticTo(left + 5 * k, top + 59 * k, left + 5 * k, top + 53 * k); lineTo(left + 5 * k, top + 46 * k) }
                )
                corners.forEach { drawPath(it, c, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                drawFaceFeatures(Color.White, a)
            }
        }

        // Phase 2: Spinning rings (0.26..0.67)
        if (!reduceMotion && p in 0.26f..0.68f) {
            val a = when {
                p < 0.34f -> (p - 0.26f) / 0.08f
                p < 0.58f -> 1f
                else -> (1f - (p - 0.58f) / 0.1f).coerceIn(0f, 1f)
            }
            val angle = p * 900f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val tint = if (p < 0.35f) Color.White else NovaColors.Live
            for (i in 0..2) {
                val rot = angle - i * 32f
                val squeeze = (0.35f + 0.65f * kotlin.math.abs(cos(rot * PI / 180.0))).toFloat()
                rotate(rot * 0.5f, center) {
                    scale(squeeze, 1f, center) {
                        drawCircle(
                            color = tint.copy(alpha = a * (1f - i * 0.26f)),
                            radius = box * 0.46f,
                            center = center,
                            style = Stroke((3.5f - i * 0.5f).dp.toPx())
                        )
                    }
                }
            }
        }

        // Phase 3: Green face circle (0.60..1.0)
        if (reduceMotion || p >= 0.60f) {
            val a = if (reduceMotion) 1f else ((p - 0.60f) / 0.14f).coerceIn(0f, 1f)
            val sc = if (reduceMotion) 1f else if (p < 0.75f) 0.85f + 0.22f * ((p - 0.60f) / 0.15f) else 1.07f - 0.07f * ((p - 0.75f) / 0.15f).coerceIn(0f, 1f)
            scale(sc, sc, Offset(this.size.width / 2f, this.size.height / 2f)) {
                drawCircle(
                    color = NovaColors.Live.copy(alpha = a),
                    radius = 28f * k,
                    center = Offset(left + 32f * k, top + 32f * k),
                    style = Stroke(4f * k)
                )
                drawFaceFeatures(NovaColors.Live, a)
            }
        }
    }
}

@Composable
fun TeamCrest(team: TeamInfo, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val k = this.size.minDimension / 32f
            val shield = Path().apply {
                moveTo(16 * k, 2 * k)
                lineTo(28 * k, 6 * k)
                lineTo(28 * k, 16 * k)
                cubicTo(28 * k, 23 * k, 23 * k, 27.5f * k, 16 * k, 30 * k)
                cubicTo(9 * k, 27.5f * k, 4 * k, 23 * k, 4 * k, 16 * k)
                lineTo(4 * k, 6 * k)
                close()
            }
            drawPath(shield, team.colorA)
            val bottom = Path().apply {
                moveTo(4 * k, 16 * k)
                lineTo(28 * k, 16 * k)
                cubicTo(27.2f * k, 22.5f * k, 22.5f * k, 27 * k, 16 * k, 30 * k)
                cubicTo(9.5f * k, 27 * k, 4.8f * k, 22.5f * k, 4 * k, 16 * k)
                close()
            }
            drawPath(bottom, team.colorB)
        }
        Text(
            text = team.letter,
            color = Color.White,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.34f).sp
        )
    }
}

@Composable
fun LifterArtwork(width: Dp = 112.dp, reduceMotion: Boolean = false, modifier: Modifier = Modifier) {
    val liftYState: State<Float> = if (!reduceMotion) {
        val inf = rememberInfiniteTransition(label = "lift")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = -6f,
            animationSpec = LumaMotion.loopReverse(LumaMotion.LOOP_LIFTER_MS),
            label = "liftY"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val height = width * (64f / 96f)
    Canvas(modifier = modifier.size(width, height)) {
        val liftY = liftYState.value
        val k = size.width / 96f
        // Bench
        drawLine(Color(0xFFC9CED6), Offset(14 * k, 44 * k), Offset(76 * k, 44 * k), 3.5f * k, StrokeCap.Round)
        drawLine(Color(0xFFC9CED6), Offset(20 * k, 44 * k), Offset(20 * k, 58 * k), 3.5f * k, StrokeCap.Round)
        drawLine(Color(0xFFC9CED6), Offset(70 * k, 44 * k), Offset(70 * k, 58 * k), 3.5f * k, StrokeCap.Round)
        // Head + torso
        drawCircle(Color(0xFFD9DDE3), 6.5f * k, Offset(68 * k, 14 * k))
        drawLine(Color(0xFFAEB5BF), Offset(62 * k, 21 * k), Offset(38 * k, 28 * k), 12f * k, StrokeCap.Round)
        drawLine(NovaColors.WorkoutLime, Offset(57 * k, 19.5f * k), Offset(45 * k, 23 * k), 5f * k, StrokeCap.Round)
        // Legs
        drawLine(Color(0xFF8D949E), Offset(38 * k, 28 * k), Offset(27 * k, 41 * k), 7f * k, StrokeCap.Round)
        drawLine(Color(0xFF8D949E), Offset(27 * k, 41 * k), Offset(27 * k, 57 * k), 7f * k, StrokeCap.Round)
        drawLine(Color(0xFF8D949E), Offset(39 * k, 30 * k), Offset(47 * k, 41 * k), 7f * k, StrokeCap.Round)
        // Animated arm + dumbbell
        translate(top = liftY * k) {
            val arm = Path().apply {
                moveTo(59 * k, 24 * k)
                lineTo(56 * k, 34 * k)
                lineTo(62 * k, 42 * k)
            }
            drawPath(arm, Color(0xFFD9DDE3), style = Stroke(5f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawLine(Color.White, Offset(55 * k, 42 * k), Offset(70 * k, 42 * k), 3f * k, StrokeCap.Round)
            drawLine(Color.White, Offset(56 * k, 38 * k), Offset(56 * k, 46 * k), 3f * k, StrokeCap.Round)
            drawLine(Color.White, Offset(69 * k, 38 * k), Offset(69 * k, 46 * k), 3f * k, StrokeCap.Round)
        }
    }
}

@Composable
fun IllustratedNavMap(
    step: Int,
    dist: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        drawRect(Color(0xFFDFE4EA))
        val k = minOf(size.width, size.height) / 100f
        val mapK = 0.22f
        val travelled = NovaData.ROUTE.take(step).sumOf { it.len.toDouble() }.toFloat() +
            (NovaData.ROUTE[step].len - dist)
        var x = 0f
        var y = 0f
        var left = travelled
        var end = 0f
        var hd = NovaData.ROUTE[0].heading
        NovaData.ROUTE.forEachIndexed { i, leg ->
            val run = left.coerceIn(0f, leg.len)
            val rad = leg.heading * PI / 180.0
            left -= run
            x += (sin(rad) * run * mapK).toFloat()
            y -= (cos(rad) * run * mapK).toFloat()
            end += leg.len
            val next = NovaData.ROUTE.getOrNull(i + 1)
            if (next != null && travelled > end - 30f) {
                hd = leg.heading + (next.heading - leg.heading) * ((travelled - end + 30f) / 60f).coerceIn(0f, 1f)
            }
        }

        val cx = size.width * 0.5f
        val cy = size.height * 0.64f
        translate(cx, cy) {
            rotate(-hd, Offset.Zero) {
                translate(-x * k, -y * k) {
                    // Park
                    drawRoundRect(Color(0xFFC4E5C5), Offset(9 * k, -102 * k), Size(66 * k, 62 * k), CornerRadius(9 * k, 9 * k))
                    // Water
                    drawRect(Color(0xFFA8D4F4), Offset(-120 * k, -186 * k), Size(112 * k, 90 * k))
                    // Buildings
                    drawRoundRect(Color(0xFFD2D8DF), Offset(95 * k, -100 * k), Size(24 * k, 34 * k), CornerRadius(4 * k, 4 * k))
                    drawRoundRect(Color(0xFFD2D8DF), Offset(-34 * k, -58 * k), Size(24 * k, 20 * k), CornerRadius(4 * k, 4 * k))
                    // Road grid
                    val roadW = 6f * k
                    listOf(36f, -30f, -110f, -158.4f, -210f).forEach { ry ->
                        drawLine(Color.White, Offset(-160 * k, ry * k), Offset(220 * k, ry * k), roadW)
                    }
                    listOf(-42f, 0f, 42f, 83.6f, 132f).forEach { rx ->
                        drawLine(Color.White, Offset(rx * k, 90 * k), Offset(rx * k, -260 * k), roadW)
                    }
                    // Route path
                    val route = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(0f, -110 * k)
                        lineTo(83.6f * k, -110 * k)
                        lineTo(83.6f * k, -158.4f * k)
                    }
                    drawPath(route, Color(0xFF1C55C4), style = Stroke(8.5f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(route, Color(0xFF3D8BFF), style = Stroke(5.5f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    // Destination pin
                    drawCircle(Color.White, 6f * k, Offset(83.6f * k, -158.4f * k))
                    drawCircle(Color(0xFFFF5A4E), 6f * k, Offset(83.6f * k, -158.4f * k), style = Stroke(4f * k))
                }
            }
        }
        // User arrow puck
        drawCircle(Color(0x333D8BFF), 21f * k, Offset(cx, cy))
        drawCircle(Color.White, 11.5f * k, Offset(cx, cy))
        val arrow = Path().apply {
            moveTo(cx, cy - 8.5f * k)
            lineTo(cx + 7f * k, cy + 7.5f * k)
            lineTo(cx, cy + 3.8f * k)
            lineTo(cx - 7f * k, cy + 7.5f * k)
            close()
        }
        drawPath(arrow, Color(0xFF2574F5))
    }
}

@Composable
fun RollingDigitsText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight = FontWeight.SemiBold,
    reduceMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (reduceMotion) {
        Text(
            text = text,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = InterFontFamily,
            maxLines = 1,
            modifier = modifier
        )
        return
    }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { idx, ch ->
            if (ch.isDigit()) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = { LumaMotion.rollingDigitTransition(reduceMotion) },
                    label = "d$idx"
                ) { digit ->
                    Text(
                        text = digit.toString(),
                        color = color,
                        fontSize = fontSize,
                        fontWeight = fontWeight,
                        fontFamily = InterFontFamily,
                        maxLines = 1
                    )
                }
            } else {
                Text(
                    text = ch.toString(),
                    color = color,
                    fontSize = fontSize,
                    fontWeight = fontWeight,
                    fontFamily = InterFontFamily,
                    maxLines = 1
                )
            }
        }
    }
}
