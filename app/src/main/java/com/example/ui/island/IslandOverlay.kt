package com.example.ui.island

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.model.ActivityKind
import com.example.model.CameraPosition
import com.example.model.IslandBgStyle
import com.example.model.IslandBorderStyle
import com.example.model.IslandGlowStyle
import com.example.model.LandscapeMode
import com.example.model.NovaData
import com.example.model.NovaSettings
import com.example.model.SpringParams
import com.example.overlay.IslandHapticEvent
import com.example.overlay.IslandMotionAndHaptics
import com.example.overlay.OverlayStabilityGeometry
import com.example.overlay.RealMapLocationTracker
import com.example.state.ActivityData
import com.example.state.DemoOrientation
import com.example.state.IslandMode
import com.example.state.NovaUiState
import com.example.state.NovaViewModel
import com.example.state.hasMediumView
import com.example.ui.motion.LumaMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

private fun previewRubberBand(deltaDp: Float, limitDp: Float): Float {
    if (deltaDp == 0f || limitDp <= 0f) return 0f
    return sign(deltaDp) * limitDp * (1f - exp(-abs(deltaDp) / limitDp))
}

private fun previewProject(deltaDp: Float, velocityDpPerSec: Float): Float =
    deltaDp + (velocityDpPerSec * 0.14f).coerceIn(-240f, 240f)

private class SpringVal(initial: Float) {
    var x: Float = initial
    var t: Float = initial
    var v: Float = 0f

    fun step(dt: Float, p: SpringParams) {
        val w = (2.0 * PI / p.response.coerceAtLeast(0.05f)).toFloat()
        val k = w * w
        val c = 2f * p.damping * w
        v += (k * (t - x) - c * v) * dt
        x += v * dt
    }

    fun snap() {
        x = t
        v = 0f
    }

    fun isSettled(): Boolean = abs(t - x) < 0.2f && abs(v) < 1.2f
}

private class IslandSprings(initialX: Float) {
    val w = SpringVal(12f)
    val h = SpringVal(12f)
    val x = SpringVal(initialX)
    val y = SpringVal(16f)
    val r = SpringVal(6f)
    val o = SpringVal(0f)
    val bx = SpringVal(0f)
    val bs = SpringVal(0f)
    val dx = SpringVal(0f)
    val dy = SpringVal(0f)
    val tx = SpringVal(0f)
    val ts = SpringVal(0f)
    val pressScale = SpringVal(1f)

    fun snapAll() {
        w.snap(); h.snap(); x.snap(); y.snap(); r.snap(); o.snap()
        bx.snap(); bs.snap(); dx.snap(); dy.snap(); tx.snap(); ts.snap(); pressScale.snap()
    }

    fun allSettled(): Boolean =
        w.isSettled() && h.isSettled() && x.isSettled() && y.isSettled() && r.isSettled() &&
            o.isSettled() && bx.isSettled() && bs.isSettled() && dx.isSettled() && dy.isSettled() &&
            tx.isSettled() && ts.isSettled() &&
            abs(pressScale.t - pressScale.x) < 0.004f && abs(pressScale.v) < 0.05f
}

private fun cameraX(sw: Float, cam: CameraPosition): Float = when (cam) {
    CameraPosition.CENTER -> sw / 2f
    CameraPosition.LEFT -> 34f
    CameraPosition.RIGHT -> sw - 34f
}

private fun compactWidthDp(kind: ActivityKind?, sw: Float, s: NovaSettings): Float {
    val base = s.compactW.toFloat()
    val w = when (kind) {
        ActivityKind.LOCK -> min(s.idleW + 32f, base)
        ActivityKind.ONGOING,
        ActivityKind.VIDEOCALL,
        ActivityKind.CHARGING,
        ActivityKind.DELIVERY,
        ActivityKind.RIDE,
        ActivityKind.FLIGHT,
        ActivityKind.TRANSIT,
        ActivityKind.TRANSFER,
        ActivityKind.EARBUDS,
        ActivityKind.CASTING,
        ActivityKind.CAR,
        ActivityKind.WATCH,
        ActivityKind.SCORE,
        ActivityKind.NAV -> if (s.compactW <= 160) min(base + 4f, 160f) else base + 12f
        else -> base
    }
    return min(w, sw - if (s.reflow) 124f else 24f)
}

private fun smoothstep(a: Float, b: Float, v: Float): Float {
    val t = ((v - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun addMetaballPath(
    path: Path,
    c1x: Float, c1y: Float, r1: Float,
    c2x: Float, c2y: Float, r2: Float,
    maxDist: Float
) {
    val d = hypot(c2x - c1x, c2y - c1y)
    if (r1 <= 0f || r2 <= 0f || d > maxDist || d <= abs(r1 - r2) + 0.5f) return
    var u1 = 0f
    var u2 = 0f
    if (d < r1 + r2) {
        u1 = acos(((r1 * r1 + d * d - r2 * r2) / (2f * r1 * d)).coerceIn(-1f, 1f))
        u2 = acos(((r2 * r2 + d * d - r1 * r1) / (2f * r2 * d)).coerceIn(-1f, 1f))
    }
    val a = atan2(c2y - c1y, c2x - c1x)
    val ms = acos(((r1 - r2) / d).coerceIn(-1f, 1f))
    val v = 0.52f
    val a0 = a + u1 + (ms - u1) * v
    val a1 = a - u1 - (ms - u1) * v
    val a2 = a + PI.toFloat() - u2 - (PI.toFloat() - u2 - ms) * v
    val a3 = a - PI.toFloat() + u2 + (PI.toFloat() - u2 - ms) * v

    val p1x = c1x + r1 * cos(a0); val p1y = c1y + r1 * sin(a0)
    val p2x = c1x + r1 * cos(a1); val p2y = c1y + r1 * sin(a1)
    val p3x = c2x + r2 * cos(a2); val p3y = c2y + r2 * sin(a2)
    val p4x = c2x + r2 * cos(a3); val p4y = c2y + r2 * sin(a3)

    val k = min(v * 2.4f, hypot(p3x - p1x, p3y - p1y) / (r1 + r2)) * min(1f, d * 2f / (r1 + r2))
    val h1x = p1x + r1 * k * cos(a0 - PI.toFloat() / 2f)
    val h1y = p1y + r1 * k * sin(a0 - PI.toFloat() / 2f)
    val h2x = p3x + r2 * k * cos(a2 + PI.toFloat() / 2f)
    val h2y = p3y + r2 * k * sin(a2 + PI.toFloat() / 2f)
    val h3x = p4x + r2 * k * cos(a3 - PI.toFloat() / 2f)
    val h3y = p4y + r2 * k * sin(a3 - PI.toFloat() / 2f)
    val h4x = p2x + r1 * k * cos(a1 + PI.toFloat() / 2f)
    val h4y = p2y + r1 * k * sin(a1 + PI.toFloat() / 2f)

    path.moveTo(p1x, p1y)
    path.cubicTo(h1x, h1y, h2x, h2y, p3x, p3y)
    path.lineTo(p4x, p4y)
    path.cubicTo(h3x, h3y, h4x, h4y, p2x, p2y)
    path.close()
}

private data class LandscapeWaterReturnSnap(
    val mode: IslandMode,
    val kind: ActivityKind,
    val data: ActivityData,
    val isMedium: Boolean,
    val narrow: Boolean,
    val leadingOnly: Boolean,
    val targetW: Float,
    val targetH: Float
)

/**
 * Plain mutable frame-state holder updated inside `withFrameNanos`.
 * [version] is read ONLY in layout, offset, graphicsLayer, and draw phases so animating
 * springs produce ZERO recompositions per frame for preview island content composables.
 */
private class PreviewOverlayFrameState {
    val version = mutableIntStateOf(0)
    var initialized: Boolean = false
    var curW: Float = 126f
    var curH: Float = 36f
    var curX: Float = 180f
    var curY: Float = 16f
    var curR: Float = 18f
    var curO: Float = 1f
    var curPressScale: Float = 1f
    var effectiveAlpha: Float = 1f
    var effectiveScale: Float = 1f
    var slideOffsetDp: Float = 0f
    var bSize: Float = 0f
    var bCx: Float = 0f
    var bCy: Float = 0f
    var showRight: Boolean = false
    var rightAlpha: Float = 0f
    var lSize: Float = 0f
    var lCx: Float = 0f
    var lCy: Float = 0f
    var showLeft: Boolean = false
    var leftAlpha: Float = 0f
}

@Composable
fun NovaIslandOverlay(
    state: NovaUiState,
    vm: NovaViewModel,
    topSafeDp: Float = 0f,
    isRealMirror: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val rawSettings = state.settings
    val effectiveReduce = LumaMotion.isReduceMotion(context, rawSettings)
    val s = if (effectiveReduce != rawSettings.reduce) rawSettings.copy(reduce = effectiveReduce) else rawSettings
    androidx.compose.runtime.SideEffect {
        com.example.ui.theme.NovaColors.Live =
            if (s.accentArgb == 0) com.example.ui.theme.NovaColors.DefaultLive else Color(s.accentArgb)
    }
    val model = state.islandModel()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val sw = maxWidth.value
        val sh = maxHeight.value
        val springs = remember { IslandSprings(sw / 2f) }
        val realMap by RealMapLocationTracker.state.collectAsState()

        // Track orientation changes so we initialize at the new resting position once
        var prevOrient by remember { mutableStateOf(state.demoOrientation) }
        val orientChanged = prevOrient != state.demoOrientation
        if (orientChanged) {
            prevOrient = state.demoOrientation
        }

        // Dynamic measured height for medium/expanded/banner/glance views
        var measuredOpenH by remember { mutableFloatStateOf(96f) }
        var measuredGlanceH by remember { mutableFloatStateOf(56f) }

        val open = model.mode == IslandMode.EXPANDED || model.mode == IslandMode.MEDIUM || model.mode == IslandMode.BANNER
        val face = model.primary == ActivityKind.FACEID
        val primaryData = model.primary?.let { state.dataFor(it) }
        val isMedium = model.mode == IslandMode.MEDIUM ||
            (model.mode == IslandMode.BANNER && model.primary != null && primaryData != null && hasMediumView(model.primary, primaryData))
        val isNavPinned = state.navRoutePinned &&
            model.primary == ActivityKind.NAV &&
            model.mode == IslandMode.EXPANDED &&
            !state.isLandscape

        val margin = s.offY.toFloat().coerceIn(6f, 14f)
        val rawFull = ((sw - 16f) * s.popupW / 100f).roundToInt().toFloat()
        val full = if (state.isLandscape) min(rawFull, 420f) else rawFull

        val isExpandedMusicFixed = open && !isMedium && model.primary == ActivityKind.MUSIC && primaryData?.done == null
        val musicClearTopDp = max(0f, s.offY + s.height / 2f + 8f - margin)
        val musicCamCenterYDp = (s.offY + s.height / 2f - margin).coerceAtLeast(8f)
        val landRestLengthDp = OverlayStabilityGeometry.landscapeRestLengthDp(s.idleW, sh)
        val glanceTwoLines = model.mode == IslandMode.GLANCE &&
            IslandDesignTokens.glanceHasTwoLines(model.primary, primaryData, isRealOverlay = isRealMirror)
        val minGlanceHDp = if (state.isLandscape) {
            IslandDesignTokens.landscapeCapsuleMinHeightDp(glanceTwoLines)
        } else {
            56f
        }

        var targetW: Float
        var targetH: Float
        var targetR: Float
        var bs = 0f
        var bl = 0f
        var effectiveThird = model.third

        when (model.mode) {
            IslandMode.HIDDEN -> {
                targetW = 12f; targetH = 12f; targetR = 6f
            }
            IslandMode.REST -> {
                val side = s.land == LandscapeMode.CAMERA
                // Part 1: exact same size as portrait pill turned 90° (thickness = s.height, length = s.idleW, radius = thickness/2)
                targetW = if (side) s.height.toFloat() else s.idleW.toFloat()
                targetH = if (side) landRestLengthDp else s.height.toFloat()
                targetR = if (side) targetW / 2f else min(s.radius.toFloat(), targetH / 2f)
            }
            IslandMode.IDLE -> {
                targetW = s.idleW.toFloat()
                targetH = s.height.toFloat()
                targetR = min(s.radius.toFloat(), targetH / 2f)
            }
            IslandMode.COMPACT -> {
                targetH = IslandDesignTokens.compactHeightDp(
                    s = s,
                    isLandscapeTop = state.isLandscape && s.land == LandscapeMode.TOP
                )
                targetW = compactWidthDp(model.primary, sw, s)
                val tightBubbles = state.isLandscape || sw < 340f
                val bubbleTarget = IslandDesignTokens.minimalBubbleSizeDp(s, state.isLandscape, tightBubbles)
                if (effectiveThird != null) {
                    val room = sw - 2f * (bubbleTarget + 8f) - if (s.reflow) 128f else 16f
                    if (room >= 120f) {
                        targetW = min(targetW, room)
                        bl = bubbleTarget
                    } else {
                        effectiveThird = null
                    }
                }
                if (model.second != null) {
                    if (bl == 0f) {
                        targetW = max(s.idleW.toFloat(), targetW - bubbleTarget * 0.7f)
                        if (s.reflow) targetW = min(targetW, sw - 132f - bubbleTarget)
                    }
                    bs = bubbleTarget
                }
                targetR = min(s.radius.toFloat(), targetH / 2f)
            }
            IslandMode.GLANCE -> {
                targetW = if (state.isLandscape) {
                    min(300f, (sw - 120f).coerceAtLeast(200f))
                } else {
                    min(340f, (sw - 160f).coerceAtLeast(220f))
                }
                targetH = max(minGlanceHDp, measuredGlanceH)
                targetR = targetH / 2f
            }
            IslandMode.MEDIUM, IslandMode.BANNER, IslandMode.EXPANDED -> {
                if (face) {
                    val sq = (s.height * 3.1f).roundToInt().toFloat()
                    targetW = sq; targetH = sq; targetR = sq * 0.3f
                } else if (isNavPinned) {
                    targetW = full
                    targetH = (full * 2f / 3f).roundToInt().toFloat()
                    targetR = IslandDesignTokens.outerExpandedRadiusDp(s, false, targetH)
                } else if (isExpandedMusicFixed) {
                    val hasDur = if (isRealMirror) (primaryData?.realTrackDurationSec ?: 0f) > 0f
                    else NovaData.TRACKS[(primaryData?.trackIndex ?: 0) % NovaData.TRACKS.size].len > 0f
                    val hasCtrls = !isRealMirror || primaryData == null ||
                        primaryData.realCanPrev || primaryData.realCanPlayPause || primaryData.realCanNext
                    targetW = full
                    targetH = OverlayStabilityGeometry.expandedMusicFixedHeightDp(
                        s = s,
                        showLyrics = primaryData?.musicShowLyrics == true,
                        fullControls = model.mode == IslandMode.EXPANDED,
                        hasDuration = hasDur,
                        hasControls = hasCtrls,
                        clearTopDp = musicClearTopDp,
                        camCenterYDp = musicCamCenterYDp,
                        fontScale = density.fontScale,
                        isRealOverlay = isRealMirror
                    )
                    targetR = IslandDesignTokens.outerExpandedRadiusDp(s, false, targetH)
                } else {
                    targetW = full
                    targetH = IslandDesignTokens.adaptiveOpenHeightDp(
                        measuredDp = max(s.height.toFloat(), measuredOpenH),
                        kind = model.primary,
                        d = primaryData,
                        isMedium = isMedium,
                        fontScale = density.fontScale,
                        liveMapActive = state.realMapState != "off"
                    )
                    targetR = IslandDesignTokens.outerExpandedRadiusDp(s, isMedium, targetH)
                }
            }
        }

        val narrow = model.mode == IslandMode.COMPACT && targetW <= 170f
        val leadingOnly = model.mode == IslandMode.COMPACT && (targetW < 126f || (state.isLandscape && targetW < 146f))
        val clearTopDp = max(0f, s.offY + s.height / 2f + 8f - margin)

        // Target center X & top Y
        val camCenter = cameraX(sw, s.cam) + s.offX
        val minCx = targetW / 2f + 6f
        val maxCx = (sw - targetW / 2f - 6f).coerceAtLeast(minCx)
        val cx = camCenter.coerceIn(minCx, maxCx)
        val mainCx = when {
            bl > 0f -> {
                val lo = bl + 8f + targetW / 2f + 6f
                val hi = (sw - bs - 8f - targetW / 2f - 6f).coerceAtLeast(lo)
                cx.coerceIn(lo, hi)
            }
            bs > 0f -> {
                val hi = (sw - targetW / 2f - bs - 14f).coerceAtLeast(minCx)
                (cx - (bs + 8f) / 2f).coerceIn(minCx, hi)
            }
            else -> cx
        }

        // Part 1: Landscape rest position uses ONLY s.landAlong and s.landInset (never portrait s.offX/s.offY)
        val isLandscapeWater = state.isLandscape && s.land == LandscapeMode.CAMERA
        val landRight = state.demoOrientation == DemoOrientation.LAND_R
        val landAlong = cameraX(sh, s.cam) + s.landAlong
        val landEdgeInset = s.landInset.toFloat().coerceIn(0f, (sw - s.height.toFloat()).coerceAtLeast(0f))
        val landRestH = landRestLengthDp
        val camCentreYRaw = if (landRight) landAlong else sh - landAlong
        val camRestTop = (camCentreYRaw - landRestH / 2f).coerceIn(6f, (sh - landRestH - 6f).coerceAtLeast(6f))
        val camSpotX = if (landRight) sw - landEdgeInset - s.height / 2f else landEdgeInset + s.height / 2f
        val camSpotY = camRestTop + landRestH / 2f

        var targetLeft = mainCx
        var targetTop = topSafeDp + s.offY.toFloat()
        if (open && !face) {
            targetLeft = sw / 2f
            targetTop = topSafeDp + margin
        } else if (model.mode == IslandMode.GLANCE) {
            targetLeft = sw / 2f
            targetTop = 10f
        } else if (model.mode == IslandMode.REST && s.land == LandscapeMode.CAMERA) {
            targetLeft = if (landRight) sw - landEdgeInset - targetW / 2f else landEdgeInset + targetW / 2f
            targetTop = (camCentreYRaw - targetH / 2f).coerceIn(6f, (sh - targetH - 6f).coerceAtLeast(6f))
        }

        val prevTargetH = remember { mutableFloatStateOf(12f) }
        val prevMode = remember { mutableStateOf(model.mode) }
        val closing = remember { mutableStateOf(false) }
        val justExpanded = remember { mutableStateOf(false) }
        if (abs(targetH - prevTargetH.floatValue) > 0.5f) {
            closing.value = targetH < prevTargetH.floatValue - 2f
            prevTargetH.floatValue = targetH
        }
        if (prevMode.value != model.mode) {
            val wasCompactOrIdle = prevMode.value == IslandMode.IDLE || prevMode.value == IslandMode.COMPACT || prevMode.value == IslandMode.REST
            justExpanded.value = wasCompactOrIdle && (model.mode == IslandMode.EXPANDED || model.mode == IslandMode.MEDIUM || model.mode == IslandMode.BANNER)
            prevMode.value = model.mode
        } else {
            justExpanded.value = false
        }

        springs.w.t = targetW
        springs.h.t = targetH
        springs.r.t = targetR
        springs.x.t = targetLeft
        springs.y.t = targetTop
        springs.o.t = if (model.mode == IslandMode.HIDDEN) 0f else 1f
        springs.bs.t = bs
        springs.ts.t = bl
        springs.bx.t = if (bs > 0f) targetW / 2f + 8f + bs / 2f else targetW / 2f - s.height / 2f
        springs.tx.t = if (bl > 0f) targetW / 2f + 8f + bl / 2f else targetW / 2f - s.height / 2f

        if (!s.reduce && justExpanded.value) {
            springs.pressScale.x = LumaMotion.CARD_OPEN_ANTICIPATION_SCALE
            springs.pressScale.t = 1f
        }
        if (orientChanged) {
            springs.snapAll()
            springs.o.x = 0f
        } else if (s.reduce) {
            springs.snapAll()
        }

        // Track last visible landscape content so returning to REST fades smoothly
        var lastLandscapeContent by remember { mutableStateOf<LandscapeWaterReturnSnap?>(null) }
        val showActiveContentNow = model.primary != null && primaryData != null &&
            model.mode != IslandMode.IDLE && model.mode != IslandMode.REST && model.mode != IslandMode.HIDDEN
        if (isLandscapeWater && !s.reduce && showActiveContentNow && model.primary != null && primaryData != null) {
            lastLandscapeContent = LandscapeWaterReturnSnap(
                mode = model.mode,
                kind = model.primary,
                data = primaryData,
                isMedium = isMedium,
                narrow = narrow,
                leadingOnly = leadingOnly,
                targetW = targetW,
                targetH = targetH
            )
        } else if (!isLandscapeWater || s.reduce) {
            lastLandscapeContent = null
        }

        // Content focus transition tracking (musicShowLyrics animates smoothly in-place without blinking the card)
        val contentSig = "${model.mode}:${model.primary}:$isNavPinned:${primaryData?.trackIndex}:${primaryData?.appId}:${primaryData?.soundMode}:${primaryData?.done}:${primaryData?.replying}:${primaryData?.sentText?.isNotEmpty()}:${primaryData?.alarmState}:${primaryData?.wkRest}:${primaryData?.goal}"
        var lastSig by remember { mutableStateOf(contentSig) }
        var transStartNs by remember { mutableLongStateOf(0L) }
        var transDist0 by remember { mutableFloatStateOf(0f) }
        if (contentSig != lastSig) {
            lastSig = contentSig
            transStartNs = System.nanoTime()
            transDist0 = hypot(springs.w.x - targetW, springs.h.x - targetH)
        }

        // Part 3: Plain mutable frame holder read ONLY in layout/offset/graphicsLayer/draw phases (0 recompositions/frame)
        val frame = remember { PreviewOverlayFrameState() }
        var dragging by remember { mutableStateOf(false) }
        val flickBoostUntilNs = remember { mutableLongStateOf(0L) }
        val latestSettings by rememberUpdatedState(s)
        val latestTransStartNs by rememberUpdatedState(transStartNs)
        val latestTransDist0 by rememberUpdatedState(transDist0)
        val latestLandscapeWater by rememberUpdatedState(isLandscapeWater)
        val latestTargetW by rememberUpdatedState(targetW)
        val latestTargetH by rememberUpdatedState(targetH)
        val latestTargetLeft by rememberUpdatedState(targetLeft)
        val latestTargetTop by rememberUpdatedState(targetTop)
        val latestCamSpotX by rememberUpdatedState(camSpotX)
        val latestCamSpotY by rememberUpdatedState(camSpotY)
        val latestShowActive by rememberUpdatedState(showActiveContentNow)
        val latestSlideDir by rememberUpdatedState(state.slideDir)

        fun syncPreviewFrame(nowNanos: Long) {
            val st = latestSettings
            val cw = max(0f, springs.w.x + abs(springs.dx.x) * 0.30f)
            val ch = max(0f, springs.h.x + springs.dy.x)
            val cxCur = springs.x.x + springs.dx.x * 0.65f
            val cyCur = springs.y.x
            val cr = springs.r.x.coerceIn(0f, min(cw, ch) / 2f)
            val co = springs.o.x.coerceIn(0f, 1f)
            val cPress = if (st.reduce) 1f else springs.pressScale.x.coerceIn(0.92f, 1.04f)

            val tStart = latestTransStartNs
            val ageSec = if (tStart > 0L && nowNanos > tStart) (nowNanos - tStart) / 1_000_000_000f else 1f
            val tDist0 = latestTransDist0
            val tW = latestTargetW
            val tH = latestTargetH
            val geo = if (tDist0 > 14f) 1f - hypot(cw - tW, ch - tH) / tDist0 else ageSec / 0.26f
            val transP = if (st.reduce) {
                (ageSec / LumaMotion.ISLAND_REDUCE_FADE_SEC).coerceIn(0f, 1f)
            } else if (ageSec > 0.65f) {
                1f
            } else {
                min(geo, ageSec / 0.12f).coerceIn(0f, 1f)
            }

            val (waterAlphaMul, waterSoftDp) = if (latestLandscapeWater && !st.reduce) {
                LandscapeWaterMotion.contentMotionEffects(
                    curCxDp = cxCur,
                    curCyDp = cyCur + ch / 2f,
                    targetCxDp = latestTargetLeft,
                    targetCyDp = latestTargetTop + tH / 2f,
                    vxDpPerSec = springs.x.v,
                    vyDpPerSec = springs.y.v
                )
            } else {
                1f to 0f
            }
            val baseContentAlpha = if (transP > 0.99f) 1f else if (st.reduce) transP.coerceIn(0.2f, 1f) else smoothstep(0.35f, 0.90f, transP)
            val distFromCamDp = if (latestLandscapeWater) hypot(cxCur - latestCamSpotX, (cyCur + ch / 2f) - latestCamSpotY) else 0f
            val returnFadeMul = if (latestShowActive) 1f else LandscapeWaterMotion.smoothstep01(distFromCamDp / 52f)
            val rawAlpha = (baseContentAlpha * waterAlphaMul * returnFadeMul).coerceIn(0f, 1f)
            val softFrac = if (!st.reduce) {
                val baseSoft = if (st.blur && transP < 0.98f) (1f - smoothstep(0.55f, 0.98f, transP)) * 0.75f else 0f
                val retSoft = if (latestShowActive) 0f else (1f - returnFadeMul)
                max(max(baseSoft, (waterSoftDp / 6f).coerceIn(0f, 1f)), retSoft)
            } else 0f

            val widthRatio = if (tW > 1f) (cw / tW).coerceIn(0.55f, 1.12f) else 1f
            val baseScale = if (st.reduce) 1f else widthRatio * (0.94f + 0.06f * smoothstep(0.4f, 1f, transP))

            val bSz = max(0f, springs.bs.x)
            val bDetached = springs.bx.x + bSz / 2f - cw / 2f
            val lSz = max(0f, springs.ts.x)
            val lDetached = springs.tx.x + lSz / 2f - cw / 2f

            frame.curW = cw
            frame.curH = ch
            frame.curX = cxCur
            frame.curY = cyCur
            frame.curR = cr
            frame.curO = co
            frame.curPressScale = cPress
            frame.effectiveAlpha = (rawAlpha * (1f - 0.12f * softFrac)).coerceIn(0f, 1f)
            frame.effectiveScale = baseScale * (1f - 0.015f * softFrac)
            frame.slideOffsetDp = if (st.reduce || transP >= 0.99f) 0f else latestSlideDir * (1f - smoothstep(0f, 1f, transP)) * 24f
            frame.bSize = bSz
            frame.bCx = cxCur + springs.bx.x
            frame.bCy = cyCur + min(ch, st.height.toFloat()) / 2f
            frame.showRight = bSz > 4f && bDetached > 1f && co > 0.02f
            frame.rightAlpha = (bDetached / (st.height * 0.7f)).coerceIn(0f, 1f) * co
            frame.lSize = lSz
            frame.lCx = cxCur - springs.tx.x
            frame.lCy = cyCur + min(ch, st.height.toFloat()) / 2f
            frame.showLeft = lSz > 4f && lDetached > 1f && co > 0.02f
            frame.leftAlpha = (lDetached / (st.height * 0.7f)).coerceIn(0f, 1f) * co
            frame.initialized = true
            frame.version.intValue = frame.version.intValue + 1
        }

        SideEffect {
            if (!frame.initialized || s.reduce || orientChanged) {
                syncPreviewFrame(System.nanoTime())
            }
        }

        val animKey = listOf(
            targetW, targetH, targetR, targetLeft, targetTop,
            model.mode, bs, bl, contentSig, s.reduce, isLandscapeWater
        )
        LaunchedEffect(animKey, dragging) {
            var prevNanos = 0L
            var settledFrames = 0
            while (true) {
                var nowNanosCaptured = 0L
                withFrameNanos { nowNanos ->
                    nowNanosCaptured = nowNanos
                    if (prevNanos == 0L) prevNanos = nowNanos
                    val dt = ((nowNanos - prevNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    prevNanos = nowNanos
                    val st = latestSettings
                    if (st.reduce) {
                        springs.pressScale.t = 1f
                        springs.snapAll()
                    } else {
                        val isFlick = nowNanos < flickBoostUntilNs.longValue
                        val baseP = LumaMotion.islandSpring(st, closing.value, isFlick = isFlick)
                        val p = if (latestLandscapeWater) LumaMotion.islandWaterSpring(baseP) else baseP
                        val opacityP = LumaMotion.islandOpacitySpring(baseP)
                        val dragP = LumaMotion.islandDragSpring(baseP, dragging, isFlick)
                        val pressP = LumaMotion.islandPressSpring()
                        val lag = LumaMotion.islandLagSpring(baseP)
                        val wP = LumaMotion.islandWidthSpring(p, closing.value)
                        val hP = LumaMotion.islandHeightSpring(p, closing.value)
                        var left = dt
                        val stepSize = 1f / 240f
                        while (left > 0f) {
                            val d = min(left, stepSize)
                            springs.w.step(d, wP)
                            springs.h.step(d, hP)
                            springs.x.step(d, p)
                            springs.y.step(d, p)
                            springs.r.step(d, p)
                            springs.o.step(d, opacityP)
                            springs.bx.step(d, lag)
                            springs.bs.step(d, baseP)
                            springs.tx.step(d, lag)
                            springs.ts.step(d, baseP)
                            springs.dx.step(d, dragP)
                            springs.dy.step(d, dragP)
                            springs.pressScale.step(d, pressP)
                            left -= stepSize
                        }
                    }
                    syncPreviewFrame(nowNanos)
                }
                val tStart = latestTransStartNs
                val transDur = if (latestSettings.reduce) LumaMotion.ISLAND_REDUCE_FADE_SEC + 0.02f else 0.68f
                val transDone = tStart == 0L ||
                    (nowNanosCaptured > tStart && (nowNanosCaptured - tStart) / 1_000_000_000f >= transDur)
                if (!dragging && springs.allSettled() && transDone) {
                    settledFrames++
                    if (settledFrames >= 3) {
                        springs.snapAll()
                        if (!latestShowActive) {
                            lastLandscapeContent = null
                        }
                        syncPreviewFrame(nowNanosCaptured)
                        break
                    }
                } else {
                    settledFrames = 0
                }
            }
        }

        // Skin styling
        val baseRgb = when (s.bg) {
            IslandBgStyle.OBSIDIAN -> Color(0xFF000000)
            IslandBgStyle.GRAPHITE -> Color(0xFF1E2025)
            IslandBgStyle.GLASS -> Color(0xFF161A22)
        }
        val bgAlpha = (s.opacity / 100f) * if (s.bg == IslandBgStyle.GLASS) 0.66f else 1f
        val isDarkLandscapePill = state.isLandscape && model.mode != IslandMode.EXPANDED
        val islandBgColor = if (isDarkLandscapePill) Color.Black else baseRgb.copy(alpha = bgAlpha.coerceIn(0.15f, 1f))
        val borderColor = if (isDarkLandscapePill) Color.Transparent else IslandDesignTokens.keylineColor(
            border = s.border,
            mode = model.mode,
            kind = model.primary,
            d = primaryData,
            isRealOverlay = isRealMirror,
            accentOverrideAll = s.accentOverrideAll,
            glow = s.islandGlow
        )
        val glowAccent = IslandDesignTokens.activityAccentColor(model.primary, primaryData, isRealMirror, s.accentOverrideAll)
        val drawInternalGlow = !isDarkLandscapePill && s.islandGlow != IslandGlowStyle.NONE && (open || model.primary == ActivityKind.MUSIC)
        val shadowTint = when {
            isDarkLandscapePill -> Color.Transparent
            drawInternalGlow -> Color.Black.copy(alpha = 0.65f)
            s.islandGlow == IslandGlowStyle.NONE -> Color.Black.copy(alpha = 0.65f)
            s.islandGlow == IslandGlowStyle.SUBTLE -> glowAccent.copy(alpha = 0.55f)
            else -> glowAccent.copy(alpha = 0.92f)
        }
        val shadowElev = if (isDarkLandscapePill) 0.dp else when (s.islandGlow) {
            IslandGlowStyle.NONE -> if (open) 18.dp else 10.dp
            IslandGlowStyle.SUBTLE -> if (open) 20.dp else 14.dp
            IslandGlowStyle.VIVID -> if (open) 22.dp else 18.dp
        }
        val exactCamCenterYDp = (s.offY + s.height / 2f - margin).coerceAtLeast(8f).dp
        val exactCamOffsetXDp = ((cameraX(sw, s.cam) + s.offX) - sw / 2f).dp

        // Pre-allocated pill shapes, Paths, Brushes, and Stroke so draw callbacks allocate 0 objects/frame
        val pillShapeCache = remember { Array(121) { RoundedCornerShape((it * 0.5f).dp) } }
        val reusableWaterPath = remember { Path() }
        val reusableMetaballPath = remember { Path() }
        val glowAlpha = if (s.islandGlow == IslandGlowStyle.VIVID) 0.34f else 0.20f
        val glowVerticalBrush = remember(glowAccent, glowAlpha) {
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.68f to Color.Transparent,
                1f to glowAccent.copy(alpha = glowAlpha)
            )
        }
        val glowBottomColor = remember(glowAccent, glowAlpha) {
            glowAccent.copy(alpha = glowAlpha * 0.42f)
        }
        val borderWidthDp = if (s.islandGlow == IslandGlowStyle.VIVID && s.border == IslandBorderStyle.NONE) 1.5.dp else 1.dp
        val borderStroke = remember(borderWidthDp, density) {
            Stroke(width = with(density) { borderWidthDp.toPx() })
        }
        val shadowElevPx = with(density) { shadowElev.toPx() }

        // Outside scrim when user opened the island (hidden while route window is pinned or in read-only live mirror)
        if (model.userOpened && !isNavPinned && !isRealMirror) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { vm.collapseIsland() }
                    )
                    .testTag("island_outside_scrim")
            )
        }

        // Landscape water motion: fixed camera drop + liquid metaball neck (distance-only, zero-alloc Path reuse)
        if (isLandscapeWater && !s.reduce && model.mode != IslandMode.HIDDEN) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                frame.version.intValue
                val curO = frame.curO
                val curW = frame.curW
                val curH = frame.curH
                if (curO <= 0.01f || curW <= 1f || curH <= 1f) return@Canvas
                val dropNeckPath = LandscapeWaterMotion.buildDropAndNeckPath(
                    islandCxPx = frame.curX.dp.toPx(),
                    islandCyPx = (frame.curY + curH / 2f).dp.toPx(),
                    islandWPx = curW.dp.toPx(),
                    islandHPx = curH.dp.toPx(),
                    islandRPx = frame.curR.dp.toPx(),
                    camSpotXPx = camSpotX.dp.toPx(),
                    camSpotYPx = camSpotY.dp.toPx(),
                    pillThickDp = s.height.toFloat(),
                    density = this.density,
                    reusePath = reusableWaterPath
                )
                if (dropNeckPath != null) {
                    drawPath(
                        path = dropNeckPath,
                        color = islandBgColor.copy(alpha = (islandBgColor.alpha * curO).coerceIn(0f, 1f))
                    )
                }
            }
        }

        // Liquid metaball bridge canvas (portrait side bubbles, zero-alloc Path reuse)
        if (s.liquid && !s.reduce && (model.second != null || effectiveThird != null)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                frame.version.intValue
                val curH = frame.curH
                if ((!frame.showRight && !frame.showLeft) || curH >= s.height * 1.5f) return@Canvas
                reusableMetaballPath.reset()
                if (frame.showRight) {
                    addMetaballPath(
                        reusableMetaballPath,
                        (frame.curX + (frame.curW / 2f - curH / 2f)).dp.toPx(),
                        (frame.curY + curH / 2f).dp.toPx(),
                        (curH / 2f - 0.5f).dp.toPx(),
                        frame.bCx.dp.toPx(),
                        frame.bCy.dp.toPx(),
                        (frame.bSize / 2f - 0.5f).dp.toPx(),
                        ((curH / 2f + frame.bSize / 2f) * 1.19f).dp.toPx()
                    )
                }
                if (frame.showLeft) {
                    addMetaballPath(
                        reusableMetaballPath,
                        (frame.curX - (frame.curW / 2f - curH / 2f)).dp.toPx(),
                        (frame.curY + curH / 2f).dp.toPx(),
                        (curH / 2f - 0.5f).dp.toPx(),
                        frame.lCx.dp.toPx(),
                        frame.lCy.dp.toPx(),
                        (frame.lSize / 2f - 0.5f).dp.toPx(),
                        ((curH / 2f + frame.lSize / 2f) * 1.19f).dp.toPx()
                    )
                }
                drawPath(reusableMetaballPath, color = islandBgColor.copy(alpha = (bgAlpha * frame.curO).coerceIn(0f, 1f)))
            }
        }

        val passive = isRealMirror || model.mode == IslandMode.HIDDEN || model.mode == IslandMode.REST
        val latestModel by rememberUpdatedState(model)
        val lastTapMs = remember { mutableLongStateOf(0L) }
        val pendingTapJob = remember { mutableStateOf<Job?>(null) }

        // Main Island pill / card (0 recompositions/frame during spring animation)
        if (model.mode != IslandMode.HIDDEN) {
            Box(
                modifier = Modifier
                    .offset {
                        frame.version.intValue
                        IntOffset(
                            (frame.curX - frame.curW / 2f).dp.roundToPx(),
                            frame.curY.dp.roundToPx()
                        )
                    }
                    .layout { measurable, _ ->
                        frame.version.intValue
                        val wPx = frame.curW.dp.roundToPx().coerceAtLeast(0)
                        val hPx = frame.curH.dp.roundToPx().coerceAtLeast(0)
                        val placeable = measurable.measure(Constraints.fixed(wPx, hPx))
                        layout(wPx, hPx) {
                            placeable.place(0, 0)
                        }
                    }
                    .graphicsLayer {
                        frame.version.intValue
                        val cO = frame.curO
                        val cPress = frame.curPressScale
                        val rIdx = (frame.curR * 2f).roundToInt().coerceIn(0, pillShapeCache.lastIndex)
                        alpha = cO
                        scaleX = cPress
                        scaleY = cPress
                        shape = pillShapeCache[rIdx]
                        clip = true
                        shadowElevation = if (cO > 0.01f) shadowElevPx else 0f
                        ambientShadowColor = shadowTint
                        spotShadowColor = shadowTint
                        compositingStrategy = CompositingStrategy.Auto
                    }
                    .background(islandBgColor)
                    .drawWithContent {
                        frame.version.intValue
                        val rPx = frame.curR.dp.toPx().coerceIn(0f, min(size.width, size.height) * 0.5f)
                        drawContent()
                        if (drawInternalGlow) {
                            drawRect(brush = glowVerticalBrush)
                            drawOval(
                                color = glowBottomColor,
                                topLeft = Offset(size.width * 0.12f, size.height * 0.72f),
                                size = Size(size.width * 0.76f, size.height * 0.56f)
                            )
                        }
                        if (borderColor.alpha > 0.005f) {
                            val strokePx = borderStroke.width
                            val inset = strokePx * 0.5f
                            drawRoundRect(
                                color = borderColor,
                                topLeft = Offset(inset, inset),
                                size = Size(
                                    (size.width - strokePx).coerceAtLeast(0f),
                                    (size.height - strokePx).coerceAtLeast(0f)
                                ),
                                cornerRadius = CornerRadius(
                                    (rPx - inset).coerceAtLeast(0f),
                                    (rPx - inset).coerceAtLeast(0f)
                                ),
                                style = borderStroke
                            )
                        }
                    }
                    .semantics {
                        role = Role.Button
                        val actLabel = model.primary?.label ?: "Idle"
                        contentDescription = "LUMA, ${model.stageLabel()}, $actLabel"
                        val isTicking = model.primary == ActivityKind.TIMER ||
                            model.primary == ActivityKind.STOPWATCH ||
                            model.primary == ActivityKind.MUSIC ||
                            model.primary == ActivityKind.ONGOING ||
                            model.primary == ActivityKind.SCREENREC ||
                            model.primary == ActivityKind.VOICEREC
                        if (!isTicking && (model.mode == IslandMode.MEDIUM || model.mode == IslandMode.BANNER || model.mode == IslandMode.GLANCE)) {
                            liveRegion = LiveRegionMode.Polite
                        }
                        val a11yActions = mutableListOf<CustomAccessibilityAction>()
                        if (!isRealMirror) {
                            if ((model.mode == IslandMode.COMPACT || model.mode == IslandMode.MEDIUM || model.mode == IslandMode.BANNER || model.mode == IslandMode.GLANCE) && model.primary != null) {
                                a11yActions += CustomAccessibilityAction("Expand") {
                                    vm.openIsland(model.primary)
                                    true
                                }
                            }
                            if (model.mode == IslandMode.EXPANDED || model.mode == IslandMode.MEDIUM || model.mode == IslandMode.BANNER) {
                                a11yActions += CustomAccessibilityAction("Collapse") {
                                    vm.collapseIsland()
                                    true
                                }
                            }
                            if (state.activeList().size >= 2) {
                                a11yActions += CustomAccessibilityAction("Next activity") {
                                    vm.cycleActivity(1)
                                    true
                                }
                            }
                            if (model.primary != null) {
                                a11yActions += CustomAccessibilityAction("Dismiss") {
                                    vm.onSwipeUpIsland()
                                    true
                                }
                            }
                        }
                        if (a11yActions.isNotEmpty()) {
                            customActions = a11yActions
                        }
                    }
                    .testTag("nova_island_pill")
                    .then(
                        if (!passive && !isNavPinned) {
                            Modifier.pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = true)
                                    val startX = down.position.x
                                    val startY = down.position.y
                                    var isLong = false
                                    dragging = true
                                    if (!latestSettings.reduce) {
                                        springs.pressScale.t = LumaMotion.PRESS_SCALE
                                    }
                                    IslandMotionAndHaptics.trigger(context, latestSettings, IslandHapticEvent.PRESS)
                                    val longJob = scope.launch {
                                        delay(360L)
                                        isLong = true
                                        springs.dx.t = 0f
                                        springs.dy.t = 0f
                                        springs.pressScale.t = 1f
                                        val m = latestModel
                                        if (m.mode == IslandMode.IDLE) vm.onIdleLongPress()
                                        else vm.openIsland(m.primary)
                                    }
                                    var lastX = startX
                                    var lastY = startY
                                    var prevX = startX
                                    var prevY = startY
                                    var prevTimeMs = down.uptimeMillis
                                    var vxDpPerSec = 0f
                                    var vyDpPerSec = 0f
                                    var cancelled = false
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Main)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        val nowMs = change.uptimeMillis
                                        val dtSec = ((nowMs - prevTimeMs) / 1000f).coerceAtLeast(0.004f)
                                        val stepDxDp = with(density) { (change.position.x - prevX).toDp().value }
                                        val stepDyDp = with(density) { (change.position.y - prevY).toDp().value }
                                        if (nowMs > prevTimeMs) {
                                            vxDpPerSec = vxDpPerSec * 0.45f + (stepDxDp / dtSec) * 0.55f
                                            vyDpPerSec = vyDpPerSec * 0.45f + (stepDyDp / dtSec) * 0.55f
                                            prevX = change.position.x
                                            prevY = change.position.y
                                            prevTimeMs = nowMs
                                        }
                                        lastX = change.position.x
                                        lastY = change.position.y
                                        if (!change.pressed) {
                                            if (change.isConsumed) cancelled = true
                                            break
                                        }
                                        val dxDp = with(density) { (lastX - startX).toDp().value }
                                        val dyDp = with(density) { (lastY - startY).toDp().value }
                                        if (hypot(dxDp, dyDp) > 8f) {
                                            longJob.cancel()
                                        }
                                        if (!isLong && !change.isConsumed && !latestSettings.reduce) {
                                            springs.dx.t = previewRubberBand(dxDp * 0.62f, 30f)
                                            springs.dy.t = previewRubberBand(dyDp * 0.52f, 24f)
                                        }
                                    }
                                    longJob.cancel()
                                    springs.pressScale.t = 1f
                                    springs.dx.t = 0f
                                    springs.dy.t = 0f
                                    dragging = false
                                    if (isLong || cancelled) return@awaitEachGesture

                                    val dxDp = with(density) { (lastX - startX).toDp().value }
                                    val dyDp = with(density) { (lastY - startY).toDp().value }
                                    val projX = previewProject(dxDp, vxDpPerSec)
                                    val projY = previewProject(dyDp, vyDpPerSec)
                                    val wasFlick = hypot(vxDpPerSec, vyDpPerSec) > 420f
                                    if (wasFlick) {
                                        flickBoostUntilNs.longValue = System.nanoTime() + 420_000_000L
                                    }
                                    val m = latestModel
                                    when {
                                        abs(projX) > 44f && abs(projX) > abs(projY) && abs(dxDp) > 10f -> {
                                            val dir = if (projX < 0f) 1 else -1
                                            if (state.activeList().size < 2) {
                                                springs.dx.v += (vxDpPerSec.coerceIn(-900f, 900f) * 0.45f) + dir * 240f
                                                flickBoostUntilNs.longValue = System.nanoTime() + 360_000_000L
                                            } else {
                                                springs.dx.v += vxDpPerSec.coerceIn(-700f, 700f) * 0.25f
                                                vm.cycleActivity(dir)
                                            }
                                        }
                                        projY > 48f && dyDp > 22f -> {
                                            if (!latestSettings.reduce) {
                                                springs.h.v += vyDpPerSec.coerceIn(0f, 1100f) * 0.55f
                                            }
                                            if (m.primary == ActivityKind.MUSIC && s.pullDownOpenMusic &&
                                                (m.mode == IslandMode.COMPACT || m.mode == IslandMode.MEDIUM || m.mode == IslandMode.BANNER || m.mode == IslandMode.EXPANDED)
                                            ) {
                                                vm.islandAction("openapp", "")
                                            } else if (m.mode == IslandMode.COMPACT || m.mode == IslandMode.MEDIUM || m.mode == IslandMode.BANNER || m.mode == IslandMode.GLANCE) {
                                                vm.openIsland(m.primary)
                                            }
                                        }
                                        projY < -34f && dyDp < -8f -> {
                                            if (!latestSettings.reduce) {
                                                springs.h.v += vyDpPerSec.coerceIn(-1100f, 0f) * 0.55f
                                            }
                                            vm.onSwipeUpIsland()
                                        }
                                        hypot(dxDp, dyDp) <= 10f -> {
                                            val nowMs = System.currentTimeMillis()
                                            if (nowMs - lastTapMs.longValue < 270L) {
                                                pendingTapJob.value?.cancel()
                                                lastTapMs.longValue = 0L
                                                vm.onDoubleTapIsland()
                                            } else {
                                                lastTapMs.longValue = nowMs
                                                pendingTapJob.value?.cancel()
                                                pendingTapJob.value = scope.launch {
                                                    delay(250L)
                                                    val curM = latestModel
                                                    when (curM.mode) {
                                                        IslandMode.IDLE -> {
                                                            springs.w.v += 320f
                                                            flickBoostUntilNs.longValue = System.nanoTime() + 340_000_000L
                                                            vm.onIdleTap()
                                                        }
                                                        IslandMode.COMPACT, IslandMode.MEDIUM, IslandMode.BANNER, IslandMode.GLANCE -> vm.openIsland(curM.primary)
                                                        IslandMode.EXPANDED -> vm.collapseIsland()
                                                        else -> {}
                                                    }
                                                }
                                            }
                                        }
                                        else -> {
                                            if (!latestSettings.reduce) {
                                                springs.dx.v += vxDpPerSec.coerceIn(-700f, 700f) * 0.35f
                                                springs.dy.v += vyDpPerSec.coerceIn(-700f, 700f) * 0.35f
                                            }
                                        }
                                    }
                                }
                            }
                        } else Modifier
                    ),
                contentAlignment = Alignment.TopCenter
            ) {
                val pKind = model.primary
                val returnSnap = if (!showActiveContentNow && isLandscapeWater && !s.reduce && model.mode == IslandMode.REST) {
                    lastLandscapeContent
                } else null

                val renderMode = if (showActiveContentNow) model.mode else returnSnap?.mode
                val renderKind = if (showActiveContentNow) pKind else returnSnap?.kind
                val renderData = if (showActiveContentNow) primaryData else returnSnap?.data
                val renderIsMedium = if (showActiveContentNow) isMedium else (returnSnap?.isMedium == true)
                val renderNarrow = if (showActiveContentNow) narrow else (returnSnap?.narrow == true)
                val renderLeadingOnly = if (showActiveContentNow) leadingOnly else (returnSnap?.leadingOnly == true)
                val renderTargetW = if (showActiveContentNow) targetW else (returnSnap?.targetW ?: targetW)
                val renderTargetH = if (showActiveContentNow) targetH else (returnSnap?.targetH ?: targetH)
                val effectiveInteractive = showActiveContentNow && !isRealMirror
                val actionCallback: (String, String) -> Unit = if (effectiveInteractive) {
                    { a, v -> vm.islandAction(a, v) }
                } else {
                    { _, _ -> }
                }

                if (renderMode != null && renderKind != null && renderData != null) {
                    Box(
                        modifier = Modifier
                            .then(
                                if (showActiveContentNow && isNavPinned) {
                                    Modifier.size(renderTargetW.dp, targetH.dp)
                                } else {
                                    Modifier
                                        .width(renderTargetW.dp)
                                        .wrapContentHeight(align = Alignment.Top, unbounded = true)
                                }
                            )
                            .onSizeChanged { sz ->
                                if (showActiveContentNow && sz.height > 0) {
                                    val hDp = with(density) { sz.height.toDp().value }
                                    if (open && !face && !isNavPinned && !isExpandedMusicFixed) {
                                        measuredOpenH = hDp
                                    } else if (model.mode == IslandMode.GLANCE) {
                                        measuredGlanceH = max(minGlanceHDp, hDp)
                                    }
                                }
                            }
                            .graphicsLayer {
                                frame.version.intValue
                                alpha = frame.effectiveAlpha
                                scaleX = frame.effectiveScale
                                scaleY = frame.effectiveScale
                                translationX = frame.slideOffsetDp.dp.toPx()
                                compositingStrategy = CompositingStrategy.Auto
                            },
                        contentAlignment = Alignment.TopCenter
                    ) {
                        when (renderMode) {
                            IslandMode.COMPACT -> CompactIslandContent(
                                kind = renderKind,
                                d = renderData,
                                s = s,
                                locked = state.locked,
                                narrow = renderNarrow,
                                isRealOverlay = isRealMirror,
                                leadingOnly = renderLeadingOnly,
                                capsuleHeightDp = renderTargetH
                            )
                            IslandMode.GLANCE -> GlanceIslandContent(
                                kind = renderKind,
                                d = renderData,
                                s = s,
                                locked = state.locked,
                                isRealOverlay = isRealMirror,
                                capsuleHeightDp = renderTargetH
                            )
                            IslandMode.MEDIUM -> MediumIslandContent(
                                kind = renderKind,
                                d = renderData,
                                s = s,
                                clearTopDp = clearTopDp.dp,
                                onAction = actionCallback,
                                isRealOverlay = isRealMirror,
                                locked = state.locked
                            )
                            IslandMode.BANNER -> {
                                if (renderIsMedium) {
                                    MediumIslandContent(
                                        kind = renderKind,
                                        d = renderData,
                                        s = s,
                                        clearTopDp = clearTopDp.dp,
                                        onAction = actionCallback,
                                        isRealOverlay = isRealMirror,
                                        locked = state.locked
                                    )
                                } else {
                                    ExpandedIslandContent(
                                        kind = renderKind,
                                        d = renderData,
                                        s = s,
                                        locked = state.locked,
                                        fullControls = false,
                                        realMapState = state.realMapState,
                                        realMapLat = realMap.lat,
                                        realMapLng = realMap.lng,
                                        realMapFailed = realMap.mapFailed,
                                        onRealMapFailed = { reason -> RealMapLocationTracker.markMapUnavailable(reason) },
                                        clearTopDp = clearTopDp.dp,
                                        onAction = actionCallback,
                                        onSeekMusic = { if (effectiveInteractive) vm.seekMusic(it) },
                                        onReplyDraftChange = { if (effectiveInteractive) vm.updateReplyDraft(renderKind, it) },
                                        isRealOverlay = isRealMirror,
                                        camCenterYDp = exactCamCenterYDp,
                                        camOffsetXDp = exactCamOffsetXDp
                                    )
                                }
                            }
                            IslandMode.EXPANDED -> {
                                if (showActiveContentNow && isNavPinned && renderKind == ActivityKind.NAV) {
                                    PinnedNavRouteCard(
                                        d = renderData,
                                        s = s,
                                        locked = state.locked,
                                        isRealOverlay = isRealMirror,
                                        clearTopDp = clearTopDp.dp,
                                        onClose = { if (effectiveInteractive) vm.islandAction("unpin_route", "") }
                                    )
                                } else {
                                    ExpandedIslandContent(
                                        kind = renderKind,
                                        d = renderData,
                                        s = s,
                                        locked = state.locked,
                                        fullControls = true,
                                        realMapState = state.realMapState,
                                        realMapLat = realMap.lat,
                                        realMapLng = realMap.lng,
                                        realMapFailed = realMap.mapFailed,
                                        onRealMapFailed = { reason -> RealMapLocationTracker.markMapUnavailable(reason) },
                                        clearTopDp = clearTopDp.dp,
                                        onAction = actionCallback,
                                        onSeekMusic = { if (effectiveInteractive) vm.seekMusic(it) },
                                        onReplyDraftChange = { if (effectiveInteractive) vm.updateReplyDraft(renderKind, it) },
                                        isRealOverlay = isRealMirror,
                                        camCenterYDp = exactCamCenterYDp,
                                        camOffsetXDp = exactCamOffsetXDp
                                    )
                                }
                            }
                            else -> {}
                        }
                    }
                }
            }
        }

        // Detached right side bubble (second activity, 0 recompositions/frame)
        if (bs > 0f && model.second != null) {
            val secondKind = model.second
            val secondData = state.dataFor(secondKind)
            val secBorder = IslandDesignTokens.keylineColor(s.border, IslandMode.COMPACT, secondKind, secondData, isRealMirror)
            SideBubble(
                frame = frame,
                isRight = true,
                targetSizeDp = bs,
                bgColor = islandBgColor,
                borderColor = secBorder,
                kind = secondKind,
                settings = s,
                contentDesc = "Switch to ${secondKind.label}",
                testTag = "island_bubble_right",
                interactive = !isRealMirror,
                onTap = { vm.focusCircle(secondKind, 1) },
                onLongPress = { vm.openIsland(secondKind) }
            ) {
                BubbleContent(secondKind, secondData, s, isRealOverlay = isRealMirror, bubbleSizeDp = bs.dp)
            }
        }

        // Detached left side bubble (third activity, 0 recompositions/frame)
        if (bl > 0f && effectiveThird != null) {
            val thirdKind = effectiveThird
            val thirdData = state.dataFor(thirdKind)
            val thirdBorder = IslandDesignTokens.keylineColor(s.border, IslandMode.COMPACT, thirdKind, thirdData, isRealMirror)
            SideBubble(
                frame = frame,
                isRight = false,
                targetSizeDp = bl,
                bgColor = islandBgColor,
                borderColor = thirdBorder,
                kind = thirdKind,
                settings = s,
                contentDesc = "Switch to ${thirdKind.label}",
                testTag = "island_bubble_left",
                interactive = !isRealMirror,
                onTap = { vm.focusCircle(thirdKind, -1) },
                onLongPress = { vm.openIsland(thirdKind) }
            ) {
                BubbleContent(thirdKind, thirdData, s, isRealOverlay = isRealMirror, bubbleSizeDp = bl.dp)
            }
        }
    }
}

@Composable
private fun SideBubble(
    frame: PreviewOverlayFrameState,
    isRight: Boolean,
    targetSizeDp: Float,
    bgColor: Color,
    borderColor: Color,
    kind: ActivityKind,
    settings: NovaSettings,
    contentDesc: String,
    testTag: String,
    interactive: Boolean = true,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tapRef by rememberUpdatedState(onTap)
    val longRef by rememberUpdatedState(onLongPress)
    val settingsRef by rememberUpdatedState(settings)
    var pressed by remember { mutableStateOf(false) }
    val pressScaleState = animateFloatAsState(
        targetValue = if (pressed && !settings.reduce) LumaMotion.PRESS_SCALE else 1f,
        animationSpec = if (pressed) LumaMotion.pressDip(settings.reduce) else LumaMotion.springSpec(settings.reduce),
        label = "preview_bubble_press_$testTag"
    )

    val hitDp = max(48f, targetSizeDp)
    Box(
        modifier = Modifier
            .offset {
                frame.version.intValue
                val cx = if (isRight) frame.bCx else frame.lCx
                val cy = if (isRight) frame.bCy else frame.lCy
                IntOffset(
                    (cx - hitDp / 2f).dp.roundToPx(),
                    (cy - hitDp / 2f).dp.roundToPx()
                )
            }
            .size(hitDp.dp)
            .semantics {
                role = Role.Button
                contentDescription = contentDesc
                if (interactive) {
                    customActions = listOf(
                        CustomAccessibilityAction("Switch to ${kind.label}") {
                            tapRef()
                            true
                        },
                        CustomAccessibilityAction("Expand ${kind.label}") {
                            longRef()
                            true
                        }
                    )
                }
            }
            .testTag(testTag)
            .then(
                if (interactive) {
                    Modifier.pointerInput(kind) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            pressed = true
                            IslandMotionAndHaptics.trigger(context, settingsRef, IslandHapticEvent.PRESS)
                            var held = false
                            val holdJob = scope.launch {
                                delay(360L)
                                held = true
                                pressed = false
                                longRef()
                            }
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!ch.pressed) break
                            }
                            pressed = false
                            holdJob.cancel()
                            if (!held) tapRef()
                        }
                    }
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .layout { measurable, _ ->
                    frame.version.intValue
                    val szDp = if (isRight) frame.bSize else frame.lSize
                    val szPx = szDp.dp.roundToPx().coerceAtLeast(0)
                    val placeable = measurable.measure(Constraints.fixed(szPx, szPx))
                    layout(szPx, szPx) {
                        placeable.place(0, 0)
                    }
                }
                .graphicsLayer {
                    frame.version.intValue
                    val shown = if (isRight) frame.showRight else frame.showLeft
                    val a = if (shown) (if (isRight) frame.rightAlpha else frame.leftAlpha) else 0f
                    val ps = pressScaleState.value
                    alpha = a
                    scaleX = ps
                    scaleY = ps
                    compositingStrategy = CompositingStrategy.Auto
                }
                .shadow(10.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(CircleShape)
                .background(bgColor)
                .border(1.dp, borderColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}
