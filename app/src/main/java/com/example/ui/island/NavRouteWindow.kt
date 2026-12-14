package com.example.ui.island

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.NavManeuver
import com.example.model.NovaData
import com.example.model.NovaSettings
import com.example.state.ActivityData
import com.example.ui.components.NovaIcon
import com.example.ui.motion.LumaMotion
import com.example.ui.motion.lumaPressDip
import com.example.ui.theme.InterDisplayFontFamily
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.NovaColors
import kotlin.math.min

private val RouteBgTop = Color(0xFF17171A)
private val RouteBgBottom = Color(0xFF0B0B0D)
private val RouteRoadEdge = Color(0xFF34343A)
private val RouteRoadFill = Color(0xFF0A0A0C)
private val RouteGlowOrange = Color(0xFFFF5A1F)
private val RouteStrokeOrange = Color(0xFFFF6A2A)
private val RouteDashCream = Color(0xFFFFE2CF)
private val RouteArrowPeach = Color(0xFFFFD9C2)

/**
 * Computes how far down (0..22 grid units) the upcoming turn slides as the remaining distance drops.
 * Uses only the notification's reported distance; returns 0 when distance is unknown.
 */
internal fun navSlideUnitsForDistance(distanceMeters: Float?): Float {
    if (distanceMeters == null || distanceMeters < 0f) return 0f
    val progress = 1f - (distanceMeters / 400f).coerceIn(0f, 1f)
    return progress * 22f
}

/**
 * Computes progress bar fill (0..1) from distance in meters, or null when distance is unknown.
 */
internal fun navProgressForDistance(distanceMeters: Float?): Float? {
    if (distanceMeters == null || distanceMeters < 0f) return null
    return (1f - (distanceMeters / 400f).coerceIn(0f, 1f)).coerceIn(0.06f, 1f)
}

/**
 * Draws the schematic road-ahead manoeuvre on a 100x100 logical grid:
 * background gradient, bottom radial orange glow, road edge, road fill,
 * 3-stroke orange glow (no Modifier.blur), route stroke, animated dashes,
 * arrive dot (for ARRIVE), and user arrow.
 */
@Composable
fun NavRouteCanvas(
    maneuver: NavManeuver,
    distanceMeters: Float?,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val dashPhaseState: State<Float> = if (reduceMotion) {
        remember { mutableFloatStateOf(0f) }
    } else {
        val transition = rememberInfiniteTransition(label = "nav_route_dash")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = LumaMotion.loopLinear(LumaMotion.LOOP_NAV_DASH_MS),
            label = "nav_route_dash_phase"
        )
    }

    val slideY = navSlideUnitsForDistance(distanceMeters)

    Canvas(modifier = modifier) {
        val dashPhaseFrac = dashPhaseState.value
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        val sx = w / 100f
        val sy = h / 100f
        val unit = min(sx, sy)
        fun gx(x: Float): Float = x * sx
        fun gy(y: Float): Float = (y + slideY) * sy

        // 1. Background vertical gradient #17171A -> #0B0B0D
        drawRect(
            brush = Brush.verticalGradient(listOf(RouteBgTop, RouteBgBottom)),
            size = size
        )

        // 2. Radial orange glow at the bottom (~42% of height)
        val glowCenterX = if (maneuver == NavManeuver.U_TURN) gx(62f) else gx(50f)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    RouteGlowOrange.copy(alpha = 0.28f),
                    RouteGlowOrange.copy(alpha = 0.08f),
                    Color.Transparent
                ),
                center = Offset(glowCenterX, h * 0.96f),
                radius = maxOf(w * 0.55f, h * 0.42f)
            ),
            size = size
        )

        // Build exact manoeuvre Path on 100x100 grid (shifted down by slideY)
        val routePath = Path().apply {
            when (maneuver) {
                NavManeuver.STRAIGHT -> {
                    moveTo(gx(50f), gy(118f))
                    lineTo(gx(50f), gy(-18f))
                }
                NavManeuver.RIGHT -> {
                    moveTo(gx(50f), gy(118f))
                    lineTo(gx(50f), gy(54f))
                    quadraticTo(gx(50f), gy(34f), gx(68f), gy(28f))
                    lineTo(gx(112f), gy(10f))
                }
                NavManeuver.LEFT -> {
                    moveTo(gx(50f), gy(118f))
                    lineTo(gx(50f), gy(54f))
                    quadraticTo(gx(50f), gy(34f), gx(32f), gy(28f))
                    lineTo(gx(-12f), gy(10f))
                }
                NavManeuver.SLIGHT_RIGHT -> {
                    moveTo(gx(50f), gy(118f))
                    lineTo(gx(50f), gy(62f))
                    quadraticTo(gx(50f), gy(42f), gx(62f), gy(22f))
                    lineTo(gx(74f), gy(-18f))
                }
                NavManeuver.SLIGHT_LEFT -> {
                    moveTo(gx(50f), gy(118f))
                    lineTo(gx(50f), gy(62f))
                    quadraticTo(gx(50f), gy(42f), gx(38f), gy(22f))
                    lineTo(gx(26f), gy(-18f))
                }
                NavManeuver.SHARP_RIGHT -> {
                    moveTo(gx(50f), gy(118f))
                    lineTo(gx(50f), gy(46f))
                    quadraticTo(gx(50f), gy(26f), gx(68f), gy(32f))
                    quadraticTo(gx(84f), gy(38f), gx(96f), gy(78f))
                }
                NavManeuver.SHARP_LEFT -> {
                    moveTo(gx(50f), gy(118f))
                    lineTo(gx(50f), gy(46f))
                    quadraticTo(gx(50f), gy(26f), gx(32f), gy(32f))
                    quadraticTo(gx(16f), gy(38f), gx(4f), gy(78f))
                }
                NavManeuver.U_TURN -> {
                    moveTo(gx(62f), gy(118f))
                    lineTo(gx(62f), gy(40f))
                    quadraticTo(gx(62f), gy(8f), gx(46f), gy(8f))
                    quadraticTo(gx(30f), gy(8f), gx(30f), gy(40f))
                    lineTo(gx(30f), gy(118f))
                }
                NavManeuver.ARRIVE -> {
                    moveTo(gx(50f), gy(118f))
                    lineTo(gx(50f), gy(24f))
                }
            }
        }

        // 3. Road edge: width 27, #34343A
        drawPath(
            path = routePath,
            color = RouteRoadEdge,
            style = Stroke(width = 27f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // 4. Road fill: width 24, #0A0A0C
        drawPath(
            path = routePath,
            color = RouteRoadFill,
            style = Stroke(width = 24f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // 5. Glow: 3 strokes of #FF5A1F at widths 13, 9, 6 with alpha 0.12, 0.20, 0.30 (no Modifier.blur)
        drawPath(
            path = routePath,
            color = RouteGlowOrange.copy(alpha = 0.12f),
            style = Stroke(width = 13f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = routePath,
            color = RouteGlowOrange.copy(alpha = 0.20f),
            style = Stroke(width = 9f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = routePath,
            color = RouteGlowOrange.copy(alpha = 0.30f),
            style = Stroke(width = 6f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // 6. Route stroke: width 3.4, #FF6A2A
        drawPath(
            path = routePath,
            color = RouteStrokeOrange,
            style = Stroke(width = 3.4f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // 7. Animated dashes: [1.5, 12], #FFE2CF, width 1.3, flowing along the route
        val dashOn = (1.5f * unit).coerceAtLeast(1f)
        val dashOff = (12f * unit).coerceAtLeast(4f)
        val dashPeriod = dashOn + dashOff
        val phasePx = -dashPhaseFrac * dashPeriod
        drawPath(
            path = routePath,
            color = RouteDashCream,
            style = Stroke(
                width = (1.3f * unit).coerceAtLeast(0.8f),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashOn, dashOff), phasePx)
            )
        )

        // ARRIVE destination marker: white dot with orange ring at (50, 24)
        if (maneuver == NavManeuver.ARRIVE) {
            val dotCenter = Offset(gx(50f), gy(24f))
            drawCircle(
                color = RouteGlowOrange.copy(alpha = 0.30f),
                radius = 9.5f * unit,
                center = dotCenter
            )
            drawCircle(
                color = Color.White,
                radius = 4.6f * unit,
                center = dotCenter
            )
            drawCircle(
                color = RouteStrokeOrange,
                radius = 6.2f * unit,
                center = dotCenter,
                style = Stroke(width = 2.4f * unit)
            )
        }

        // 8. User arrow anchored at (50, 74), or (62, 74) for U_TURN: peach #FFD9C2 with white edge
        val ax = if (maneuver == NavManeuver.U_TURN) gx(62f) else gx(50f)
        val ay = 74f * sy
        val arrowR = 7.4f * unit
        val arrowPath = Path().apply {
            moveTo(ax, ay - arrowR * 1.18f)
            lineTo(ax + arrowR * 0.88f, ay + arrowR * 0.92f)
            lineTo(ax, ay + arrowR * 0.44f)
            lineTo(ax - arrowR * 0.88f, ay + arrowR * 0.92f)
            close()
        }
        drawPath(
            path = arrowPath,
            color = RouteArrowPeach
        )
        drawPath(
            path = arrowPath,
            color = Color.White,
            style = Stroke(width = (1.4f * unit).coerceAtLeast(0.9f), join = StrokeJoin.Round)
        )
    }
}

/**
 * Displays the schematic route window if a manoeuvre is parsed;
 * otherwise shows the notification's own large icon bitmap if available;
 * returns false (hidden) if neither is available.
 */
@Composable
fun NavRouteWindowBox(
    maneuver: NavManeuver?,
    distanceMeters: Float?,
    iconBitmap: Bitmap?,
    reduceMotion: Boolean,
    size: Dp,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    if (maneuver == null && iconBitmap == null) return
    val shape = RoundedCornerShape(cornerRadius)
    val clickMod = if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        Modifier
            .lumaPressDip(interaction)
            .semantics {
                role = Role.Button
                contentDescription = "Open pinned route window"
            }
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .testTag("nav_route_window_btn")
    } else Modifier
    val baseMod = modifier
        .size(size)
        .clip(shape)
        .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
        .then(clickMod)

    Box(modifier = baseMod, contentAlignment = Alignment.Center) {
        if (maneuver != null) {
            NavRouteCanvas(
                maneuver = maneuver,
                distanceMeters = distanceMeters,
                reduceMotion = reduceMotion,
                modifier = Modifier.fillMaxSize()
            )
        } else if (iconBitmap != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(RouteBgTop, RouteBgBottom))),
                contentAlignment = Alignment.Center
            ) {
                val img = remember(iconBitmap) { iconBitmap.asImageBitmap() }
                Image(
                    bitmap = img,
                    contentDescription = "Navigation manoeuvre",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (size <= 40.dp) 5.dp else 14.dp)
                )
            }
        }
    }
}

/**
 * Single action row for the normal navigation card (height 42dp, round pills matching call card buttons).
 * Strict max 5 real working buttons:
 * 1. Maps (contentIntent / launch intent)
 * 2. Quieter (46dp icon-only, STREAM_MUSIC ADJUST_LOWER)
 * 3. Louder (46dp icon-only, STREAM_MUSIC ADJUST_RAISE)
 * 4. Share (ACTION_SEND text/plain with ONLY arrival text; hidden if no arrival text)
 * 5. Exit (red, last; hidden if real nav has no exit action)
 */
@Composable
fun NavActionRow(
    showMaps: Boolean,
    showShare: Boolean,
    showExit: Boolean,
    tk: Float,
    onAction: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val pillBg = Color.White.copy(alpha = 0.12f)
    val pillShape = RoundedCornerShape(21.dp)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showMaps) {
            val mapsInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .lumaPressDip(mapsInteraction, squashButton = true)
                    .clip(pillShape)
                    .background(pillBg)
                    .semantics {
                        role = Role.Button
                        contentDescription = "Maps"
                    }
                    .clickable(
                        interactionSource = mapsInteraction,
                        indication = LocalIndication.current
                    ) { onAction("openmaps", "") }
                    .testTag("nav_action_maps")
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NovaIcon("map", size = 15.dp, tint = Color.White)
                Text(
                    text = "Maps",
                    color = Color.White,
                    fontFamily = InterFontFamily,
                    fontSize = (12.5f * tk).coerceAtMost(14.5f).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        val quieterInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .size(width = 46.dp, height = 42.dp)
                .lumaPressDip(quieterInteraction)
                .clip(pillShape)
                .background(pillBg)
                .semantics {
                    role = Role.Button
                    contentDescription = "Quieter"
                }
                .clickable(
                    interactionSource = quieterInteraction,
                    indication = LocalIndication.current
                ) { onAction("vol_down", "") }
                .testTag("nav_action_quieter"),
            contentAlignment = Alignment.Center
        ) {
            NovaIcon("volumedown", size = 18.dp, tint = Color.White)
        }

        val louderInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .size(width = 46.dp, height = 42.dp)
                .lumaPressDip(louderInteraction)
                .clip(pillShape)
                .background(pillBg)
                .semantics {
                    role = Role.Button
                    contentDescription = "Louder"
                }
                .clickable(
                    interactionSource = louderInteraction,
                    indication = LocalIndication.current
                ) { onAction("vol_up", "") }
                .testTag("nav_action_louder"),
            contentAlignment = Alignment.Center
        ) {
            NovaIcon("volumeup", size = 18.dp, tint = Color.White)
        }

        if (showShare) {
            val shareInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .lumaPressDip(shareInteraction, squashButton = true)
                    .clip(pillShape)
                    .background(pillBg)
                    .semantics {
                        role = Role.Button
                        contentDescription = "Share"
                    }
                    .clickable(
                        interactionSource = shareInteraction,
                        indication = LocalIndication.current
                    ) { onAction("share_eta", "") }
                    .testTag("nav_action_share")
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NovaIcon("share", size = 15.dp, tint = Color.White)
                Text(
                    text = "Share",
                    color = Color.White,
                    fontFamily = InterFontFamily,
                    fontSize = (12.5f * tk).coerceAtMost(14.5f).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (showExit) {
            val exitInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .weight(0.95f)
                    .height(42.dp)
                    .lumaPressDip(exitInteraction, squashButton = true)
                    .clip(pillShape)
                    .background(NovaColors.NavExitRed)
                    .semantics {
                        role = Role.Button
                        contentDescription = "Exit navigation"
                    }
                    .clickable(
                        interactionSource = exitInteraction,
                        indication = LocalIndication.current
                    ) { onAction("exit", "") }
                    .testTag("nav_action_exit")
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NovaIcon("x", size = 14.dp, tint = Color.White)
                Text(
                    text = "Exit",
                    color = Color.White,
                    fontFamily = InterFontFamily,
                    fontSize = (12.5f * tk).coerceAtMost(14.5f).sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Resolves manoeuvre, distance meters, distance label, road, instruction, arrival, and turn icon
 * for both real overlay notifications and in-app sample demos.
 */
internal data class ResolvedNavDisplay(
    val maneuver: NavManeuver?,
    val distanceMeters: Float?,
    val distanceText: String?,
    val road: String?,
    val instruction: String?,
    val arrival: String?,
    val iconBitmap: Bitmap?,
    val turnIconName: String,
    val hasExit: Boolean,
    val hasMaps: Boolean
)

internal fun resolveNavDisplay(d: ActivityData, isRealOverlay: Boolean, locked: Boolean, s: NovaSettings): ResolvedNavDisplay {
    if (isRealOverlay) {
        val hidden = locked && s.lockHide
        return ResolvedNavDisplay(
            maneuver = if (hidden) null else d.realNavManeuver,
            distanceMeters = if (hidden) null else d.realNavDistanceMeters,
            distanceText = if (hidden) null else d.realNavDistance?.takeIf { it.isNotBlank() },
            road = if (hidden) null else d.realNavRoad?.takeIf { it.isNotBlank() },
            instruction = if (hidden) null else d.realNavInstruction?.takeIf { it.isNotBlank() },
            arrival = if (hidden) null else d.realNavArrival?.takeIf { it.isNotBlank() },
            iconBitmap = if (hidden) null else d.realNavIcon,
            turnIconName = d.realNavManeuver?.iconName ?: d.realNavTurnIconName,
            hasExit = d.realNavHasExit,
            hasMaps = d.hasContentIntent || !d.realNotifPackage.isNullOrBlank()
        )
    }
    val leg = NovaData.ROUTE[d.navStep.coerceIn(0, NovaData.ROUTE.lastIndex)]
    val maneuver = d.realNavManeuver ?: leg.maneuver
    val road = d.realNavRoad?.takeIf { it.isNotBlank() } ?: leg.road
    val arrival = d.realNavArrival?.takeIf { it.isNotBlank() } ?: "Arriving at 2:07 pm"
    return ResolvedNavDisplay(
        maneuver = maneuver,
        distanceMeters = d.navDist.coerceAtLeast(0f),
        distanceText = NovaData.navDistText(d.navDist),
        road = road,
        instruction = d.realNavInstruction?.takeIf { it.isNotBlank() },
        arrival = arrival,
        iconBitmap = null,
        turnIconName = maneuver.iconName,
        hasExit = true,
        hasMaps = true
    )
}

/**
 * Full-bleed pinned 3:2 navigation route window card.
 * Only the Close button closes it (outside taps, card taps, swipes, and auto-collapse do nothing).
 */
@Composable
fun PinnedNavRouteCard(
    d: ActivityData,
    s: NovaSettings,
    locked: Boolean,
    isRealOverlay: Boolean,
    clearTopDp: Dp,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val nav = resolveNavDisplay(d, isRealOverlay, locked, s)
    val tk = s.textK / 100f
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val topPad = maxOf(14.dp, clearTopDp.coerceAtMost(28.dp))

    val hasRoad = !nav.road.isNullOrBlank()
    val verbText = when {
        hasRoad && nav.maneuver != null -> nav.maneuver.verbWithRoad
        !hasRoad && nav.maneuver != null -> nav.maneuver.verbStandalone
        else -> null
    }
    val headlineText = when {
        hasRoad -> nav.road
        !nav.instruction.isNullOrBlank() -> nav.instruction
        else -> d.realAppName ?: "Navigation"
    }
    val progress = navProgressForDistance(nav.distanceMeters)

    Box(modifier = modifier.fillMaxSize().testTag("pinned_nav_route_card")) {
        // 1. Full-bleed route drawing (or notification large icon fallback)
        if (nav.maneuver != null) {
            NavRouteCanvas(
                maneuver = nav.maneuver,
                distanceMeters = nav.distanceMeters,
                reduceMotion = s.reduce,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(RouteBgTop, RouteBgBottom))),
                contentAlignment = Alignment.Center
            ) {
                if (nav.iconBitmap != null) {
                    val img = remember(nav.iconBitmap) { nav.iconBitmap.asImageBitmap() }
                    Image(
                        bitmap = img,
                        contentDescription = "Navigation manoeuvre",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(96.dp)
                    )
                }
            }
        }

        // 2. Top dark scrim (black 82% -> transparent over top 46%) for text legibility
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.46f)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.82f),
                            Color.Black.copy(alpha = 0.42f),
                            Color.Transparent
                        )
                    )
                )
        )

        // 3. Top-left (or top-right in RTL) verb + bold road name + thin orange progress bar
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(
                    top = topPad,
                    start = 18.dp,
                    end = 64.dp
                ),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (!verbText.isNullOrBlank()) {
                Text(
                    text = verbText,
                    color = RouteDashCream.copy(alpha = 0.86f),
                    fontFamily = InterFontFamily,
                    fontSize = (10.5f * tk).coerceIn(9.5f, 13f).sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!headlineText.isNullOrBlank()) {
                Text(
                    text = headlineText,
                    color = Color.White,
                    fontFamily = InterDisplayFontFamily,
                    fontSize = (18.5f * tk).coerceIn(15f, 22f).sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (progress != null) {
                Spacer(Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.68f)
                        .height(3.5.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color.White.copy(alpha = 0.18f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .clip(RoundedCornerShape(99.dp))
                            .background(RouteStrokeOrange)
                    )
                }
            }
        }

        // 4. Top-right 36dp round Close button (automatically mirrored to top-left in RTL via TopEnd)
        val closeInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = (topPad - 4.dp).coerceAtLeast(8.dp), end = 10.dp)
                .size(48.dp)
                .lumaPressDip(closeInteraction)
                .semantics {
                    role = Role.Button
                    contentDescription = "Close pinned route window"
                }
                .clickable(
                    interactionSource = closeInteraction,
                    indication = LocalIndication.current,
                    onClick = onClose
                )
                .testTag("pinned_nav_close_btn"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.56f))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                NovaIcon("x", size = 16.dp, tint = Color.White)
            }
        }

        // 5. Bottom-left 34dp rounded-square turn badge
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, bottom = 14.dp)
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.60f))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (nav.maneuver == null && nav.iconBitmap != null) {
                val img = remember(nav.iconBitmap) { nav.iconBitmap.asImageBitmap() }
                Image(
                    bitmap = img,
                    contentDescription = "Turn direction",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(22.dp)
                )
            } else {
                NovaIcon(nav.turnIconName, size = 18.dp, tint = Color.White)
            }
        }

        // 6. Bottom-right distance (only if known)
        if (!nav.distanceText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 14.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.52f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = nav.distanceText,
                    color = Color.White,
                    fontFamily = InterDisplayFontFamily,
                    fontSize = (16f * tk).coerceIn(13f, 20f).sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        // Bottom "Sample data" label in demo mode only (never shown on real overlay)
        if (!isRealOverlay && s.sampleTag) {
            Text(
                text = "Sample data",
                color = Color.White.copy(alpha = 0.42f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp)
            )
        }
    }
}
