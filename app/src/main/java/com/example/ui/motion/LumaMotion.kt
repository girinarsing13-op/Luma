package com.example.ui.motion

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.model.NovaSettings
import com.example.model.SpringParams
import com.example.overlay.IslandMotionAndHaptics
import com.example.state.NavTransition
import com.example.ui.components.LocalReduceMotion
import com.example.ui.island.LandscapeWaterMotion
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Single source of truth for every animation duration, curve, spring, stagger,
 * press anticipation, squash/stretch, and reduce-motion fallback in LUMA.
 *
 * No other file should hard-code animation durations, CubicBezier curves, or spring specs.
 */
object LumaMotion {
    // ── Core Durations (ms) ───────────────────────────────────────────────────────
    const val MICRO_MS: Int = 140
    const val BASE_MS: Int = 280
    const val SLOW_MS: Int = 460
    const val PRESS_DIP_MS: Int = 70
    const val REDUCE_FADE_MS: Int = 120
    const val STAGGER_STEP_MS: Int = 35
    const val STAGGER_MAX_ITEMS: Int = 5
    const val SWITCH_TRACK_DELAY_MS: Int = 40
    const val CONTENT_SETTLE_DELAY_MS: Int = 60
    const val PROGRESS_TICK_MS: Int = 1000
    const val LAYOUT_DEBOUNCE_MS: Long = 120L

    // ── Core Curves (Rule 3 & Rule 10) ────────────────────────────────────────────
    /** Arrive and settle: cubic-bezier(0.22, 1, 0.36, 1). */
    val EaseOut: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** Leave: cubic-bezier(0.55, 0, 0.8, 0.3). */
    val EaseIn: Easing = CubicBezierEasing(0.55f, 0f, 0.8f, 0.3f)

    /** Strictly for progress bars and continuous spinners (Rule 3). */
    val Linear: Easing = LinearEasing

    // ── Core Springs (Rule 11: controlled overshoot <= 8%) ────────────────────────
    const val SPRING_DAMPING: Float = 0.72f
    const val SPRING_STIFFNESS: Float = 380f
    const val SPRING_SETTLED_DAMPING: Float = 0.84f
    const val SPRING_SETTLED_STIFFNESS: Float = 320f

    // ── Motion Proportions (Rules 2, 4, 6, 7, 9) ──────────────────────────────────
    const val PRESS_SCALE: Float = 0.965f
    const val PRESS_SQUASH_X: Float = 0.985f // gentle constant-volume press squash (<= 5%)
    const val PRESS_SQUASH_Y: Float = 0.945f
    const val CARD_OPEN_ANTICIPATION_SCALE: Float = 0.98f // 2% squeeze before opening
    const val LEAVING_SCREEN_SCALE: Float = 0.985f        // Rule 7: leaving screen fades + scales to 0.985
    const val ARC_LIFT_DP: Float = 14f                    // Rule 6: rises 14dp while sliding 36dp
    const val ARC_SLIDE_DP: Float = 36f
    const val TAB_ARC_LIFT_DP: Float = 4f                 // Rule 6: vertical lift mid-travel
    const val SWITCH_THUMB_REST_DP: Float = 27f           // Rule 4: 27dp -> 33dp stretch while moving
    const val SWITCH_THUMB_STRETCH_DP: Float = 33f
    const val SWITCH_THUMB_STRETCH_H_DP: Float = 25f      // constant volume feel (wider = slightly flatter, <= 12%)
    const val CONTENT_OPEN_BLUR_DP: Float = 6f            // Rule 9: content blurs from 6dp -> 0

    // ── Continuous Loop Durations (Rule 8: stopped when invisible or reduceMotion) ──
    const val LOOP_CD_COMPACT_MS: Int = 6000
    const val LOOP_WAVE_INLINE_MS: Int = 1350
    const val LOOP_WAVE_EXPANDED_MS: Int = 1400
    const val LOOP_NAV_DASH_MS: Int = 1100
    const val LOOP_INDET_RING_MS: Int = 1200
    const val LOOP_INDET_BAR_MS: Int = 1350
    const val LOOP_BATTERY_FLOW_MS: Int = 1800
    const val LOOP_CHARGE_WAVE_MS: Int = 1600
    const val LOOP_CHARGE_BUBBLE_MS: Int = 2100
    const val LOOP_PRIVACY_PULSE_MS: Int = 1600
    const val LOOP_LIFTER_MS: Int = 850
    const val LOOP_OB_HOVER_MS: Int = 1600
    val LOOP_EQ_DURATIONS_MS: IntArray = intArrayOf(620, 900, 500, 760, 580, 840, 680, 720)
    const val FACE_UNLOCK_MS: Int = 1650

    // ── Island Crossfade & Existing Spring Wrappers (Part 2: preserve feel) ───────
    const val ISLAND_CROSSFADE_SEC: Float = 0.20f
    const val ISLAND_REDUCE_FADE_SEC: Float = REDUCE_FADE_MS / 1000f // 0.12s = 120ms

    fun islandSpring(settings: NovaSettings, closing: Boolean, isFlick: Boolean = false): SpringParams =
        settings.springParams(closing = closing, isFlick = isFlick)

    fun islandWaterSpring(base: SpringParams): SpringParams =
        LandscapeWaterMotion.waterSpring(base)

    fun islandOpacitySpring(base: SpringParams): SpringParams =
        SpringParams((base.response * 0.55f).coerceIn(0.14f, 0.24f), 1.0f)

    fun islandDragSpring(base: SpringParams, dragging: Boolean, isFlick: Boolean): SpringParams =
        if (dragging) SpringParams(0.12f, 1.0f)
        else SpringParams(base.response * 0.72f, if (isFlick) 0.80f else 1.0f)

    fun islandPressSpring(): SpringParams = SpringParams(0.16f, 1.0f)

    fun islandLagSpring(base: SpringParams): SpringParams =
        SpringParams(base.response * 1.16f, minOf(1f, base.damping + 0.04f))

    fun islandWidthSpring(p: SpringParams, closing: Boolean): SpringParams =
        SpringParams(p.response * if (closing) 1f else 1.04f, p.damping)

    fun islandHeightSpring(p: SpringParams, closing: Boolean): SpringParams =
        SpringParams(p.response * if (closing) 1.04f else 0.96f, p.damping)

    // ── Reduce-motion Detection (App Toggle OR System Animator Scale 0) ───────────
    fun isReduceMotion(context: Context, settings: NovaSettings): Boolean =
        IslandMotionAndHaptics.effectiveReduceMotion(context, settings)

    // ── Reusable Specs ────────────────────────────────────────────────────────────
    fun <T> reduceFade(): FiniteAnimationSpec<T> =
        tween(durationMillis = REDUCE_FADE_MS, easing = EaseOut)

    fun <T> instant(): FiniteAnimationSpec<T> = snap()

    fun <T> micro(reduce: Boolean = false, delayMs: Int = 0): FiniteAnimationSpec<T> =
        if (reduce) reduceFade() else tween(durationMillis = MICRO_MS, delayMillis = delayMs, easing = EaseOut)

    fun <T> base(reduce: Boolean = false, delayMs: Int = 0): FiniteAnimationSpec<T> =
        if (reduce) reduceFade() else tween(durationMillis = BASE_MS, delayMillis = delayMs, easing = EaseOut)

    fun <T> slow(reduce: Boolean = false, delayMs: Int = 0): FiniteAnimationSpec<T> =
        if (reduce) reduceFade() else tween(durationMillis = SLOW_MS, delayMillis = delayMs, easing = EaseOut)

    fun <T> arrive(durationMs: Int = BASE_MS, delayMs: Int = 0, reduce: Boolean = false): FiniteAnimationSpec<T> =
        if (reduce) reduceFade() else tween(durationMillis = durationMs.coerceAtMost(500), delayMillis = delayMs, easing = EaseOut)

    fun <T> leave(durationMs: Int = MICRO_MS, reduce: Boolean = false): FiniteAnimationSpec<T> =
        if (reduce) reduceFade() else tween(durationMillis = durationMs.coerceAtMost(500), easing = EaseIn)

    fun <T> pressDip(reduce: Boolean = false): FiniteAnimationSpec<T> =
        if (reduce) snap() else tween(durationMillis = PRESS_DIP_MS, easing = EaseIn)

    fun <T> springSpec(
        reduce: Boolean = false,
        dampingRatio: Float = SPRING_DAMPING,
        stiffness: Float = SPRING_STIFFNESS
    ): FiniteAnimationSpec<T> =
        if (reduce) snap() else spring(dampingRatio = dampingRatio, stiffness = stiffness)

    fun <T> settledSpring(reduce: Boolean = false): FiniteAnimationSpec<T> =
        if (reduce) snap() else spring(dampingRatio = SPRING_SETTLED_DAMPING, stiffness = SPRING_SETTLED_STIFFNESS)

    /** Linear progress interpolation (Rule 3: linear allowed strictly for progress bars & spinners). */
    fun <T> progressLinear(durationMs: Int = PROGRESS_TICK_MS, reduce: Boolean = false): FiniteAnimationSpec<T> =
        if (reduce) snap() else tween(durationMillis = durationMs, easing = Linear)

    /** Custom speed-adjusted lyrics transition spec (capped at 500 ms per Rule 1). */
    fun <T> lyricsSpring(speedMul: Float, bounceMul: Float, reduce: Boolean): FiniteAnimationSpec<T> =
        if (reduce) snap() else spring(
            dampingRatio = (0.76f - 0.12f * bounceMul).coerceIn(0.60f, 0.92f),
            stiffness = (260f * speedMul).coerceIn(160f, 520f)
        )

    fun <T> lyricsTween(speedMul: Float, reduce: Boolean): FiniteAnimationSpec<T> =
        if (reduce) reduceFade() else tween(
            durationMillis = (BASE_MS / speedMul).roundToInt().coerceIn(MICRO_MS, SLOW_MS),
            easing = EaseOut
        )

    /** Continuous linear loop (CD spin, progress wave, nav dashes, spinners). */
    fun loopLinear(durationMs: Int): InfiniteRepeatableSpec<Float> =
        infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = Linear),
            repeatMode = RepeatMode.Restart
        )

    /** Continuous reversing loop (EQ bars, subtle hover, pulsing dot). */
    fun loopReverse(durationMs: Int): InfiniteRepeatableSpec<Float> =
        infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = EaseOut),
            repeatMode = RepeatMode.Reverse
        )

    /** Rule 5: 35 ms stagger apart, capped at 5 items (0, 35, 70, 105, 140 ms). */
    fun staggerDelayMs(index: Int): Int =
        index.coerceIn(0, STAGGER_MAX_ITEMS - 1) * STAGGER_STEP_MS

    // ── Navigation Screen Transitions (Rules 1, 3, 6, 7, 10, Reduce Motion) ──────
    fun screenTransition(transition: NavTransition, reduce: Boolean): ContentTransform {
        if (reduce) {
            return fadeIn(reduceFade()) togetherWith fadeOut(reduceFade())
        }
        return when (transition) {
            NavTransition.PUSH -> {
                val enter = slideInHorizontally(base()) { (it * 0.10f).roundToInt().coerceAtMost(108) } +
                    slideInVertically(base()) { 36 } +
                    fadeIn(base())
                val exit = fadeOut(leave()) + scaleOut(
                    targetScale = LEAVING_SCREEN_SCALE,
                    animationSpec = leave()
                )
                enter togetherWith exit
            }
            NavTransition.POP -> {
                val enter = slideInHorizontally(base()) { -(it * 0.08f).roundToInt().coerceAtMost(84) } +
                    fadeIn(base())
                val exit = fadeOut(leave()) + scaleOut(
                    targetScale = LEAVING_SCREEN_SCALE,
                    animationSpec = leave()
                )
                enter togetherWith exit
            }
            NavTransition.TAB -> {
                val enter = fadeIn(base()) + slideInVertically(base()) { 16 }
                val exit = fadeOut(leave()) + scaleOut(
                    targetScale = LEAVING_SCREEN_SCALE,
                    animationSpec = leave()
                )
                enter togetherWith exit
            }
        }
    }

    // ── Toast & Sheet Transitions ────────────────────────────────────────────────
    fun toastEnter(reduce: Boolean): EnterTransition =
        if (reduce) fadeIn(reduceFade())
        else fadeIn(micro()) +
            slideInVertically(base()) { 28 } +
            scaleIn(initialScale = 0.94f, animationSpec = springSpec())

    fun toastExit(reduce: Boolean): ExitTransition =
        if (reduce) fadeOut(reduceFade())
        else fadeOut(leave()) + slideOutVertically(leave()) { 16 }

    fun sheetScrimEnter(reduce: Boolean): EnterTransition =
        fadeIn(if (reduce) reduceFade() else micro())

    fun sheetScrimExit(reduce: Boolean): ExitTransition =
        fadeOut(if (reduce) reduceFade() else leave())

    fun sheetPanelEnter(reduce: Boolean): EnterTransition =
        if (reduce) fadeIn(reduceFade())
        else fadeIn(micro()) + slideInVertically(springSpec()) { (it * 0.35f).roundToInt().coerceAtLeast(120) }

    fun sheetPanelExit(reduce: Boolean): ExitTransition =
        if (reduce) fadeOut(reduceFade())
        else fadeOut(leave()) + slideOutVertically(leave(BASE_MS)) { (it * 0.25f).roundToInt().coerceAtLeast(90) }

    fun replyBubbleEnter(reduce: Boolean): EnterTransition =
        if (reduce) fadeIn(reduceFade())
        else fadeIn(micro()) +
            slideInHorizontally(springSpec()) { it / 3 } +
            scaleIn(
                initialScale = 0.86f,
                transformOrigin = TransformOrigin(1f, 1f),
                animationSpec = springSpec()
            )

    fun replyBubbleExit(reduce: Boolean): ExitTransition =
        fadeOut(if (reduce) reduceFade() else leave())

    fun rollingDigitTransition(reduce: Boolean): ContentTransform =
        if (reduce) {
            fadeIn(reduceFade()) togetherWith fadeOut(reduceFade())
        } else {
            (slideInVertically(base()) { it / 2 } + fadeIn(micro())) togetherWith
                (slideOutVertically(leave(BASE_MS)) { -it / 2 } + fadeOut(leave()))
        }

    // ── LazyColumn animateItem() specs ───────────────────────────────────────────
    fun itemFadeInSpec(reduce: Boolean): FiniteAnimationSpec<Float> =
        if (reduce) reduceFade() else micro()

    fun itemPlacementSpec(reduce: Boolean): FiniteAnimationSpec<IntOffset> =
        if (reduce) snap() else springSpec()

    fun itemFadeOutSpec(reduce: Boolean): FiniteAnimationSpec<Float> =
        if (reduce) reduceFade() else leave()
}

/**
 * Debug-only diagnostic hooks for Glitch A ("island window height changed")
 * and Glitch B ("pill rest position changed"). Never logs in release builds.
 */
object LumaMotionDebugLog {
    private const val TAG = "LUMA_MOTION"

    @Volatile
    var onWindowHeightChanged: ((oldPx: Int, newPx: Int, mode: String) -> Unit)? = null

    @Volatile
    var onPillRestPositionChanged: ((reason: String, oldX: Int, oldY: Int, newX: Int, newY: Int) -> Unit)? = null

    fun logWindowHeightChanged(oldPx: Int, newPx: Int, mode: String) {
        if (!BuildConfig.DEBUG) return
        try {
            Log.d(TAG, "island window height changed: old=${oldPx}px new=${newPx}px mode=$mode")
        } catch (_: Throwable) {
        }
        onWindowHeightChanged?.invoke(oldPx, newPx, mode)
    }

    fun logPillRestPositionChanged(reason: String, oldX: Int, oldY: Int, newX: Int, newY: Int) {
        if (!BuildConfig.DEBUG) return
        try {
            Log.d(TAG, "pill rest position changed: reason=$reason old=($oldX,$oldY) new=($newX,$newY)")
        } catch (_: Throwable) {
        }
        onPillRestPositionChanged?.invoke(reason, oldX, oldY, newX, newY)
    }
}

/**
 * Lightweight motion softening during fast pill morphs.
 * Avoids live RenderEffect `Modifier.blur` passes which cause frame drops on mid-range GPUs;
 * uses a subtle GPU-layer alpha & scale dip instead.
 */
fun Modifier.lumaMotionBlur(radiusDp: Float): Modifier =
    if (radiusDp > 0.15f) {
        val t = (radiusDp / 8f).coerceIn(0f, 1f)
        this.graphicsLayer {
            alpha = (1f - 0.14f * t).coerceIn(0.84f, 1f)
            val s = 1f - 0.015f * t
            scaleX = s
            scaleY = s
        }
    } else {
        this
    }

/**
 * Rule 2 (Anticipation) + Rule 4 (Subtle Squash) + Rule 12 (Solid Form) press feedback.
 * Dips to scale 0.965 in 70 ms (EaseIn) on press, releases with LumaMotion.springSpec() (0.72 / 380).
 * Operates strictly in graphicsLayer (zero layout re-measure).
 * Under Reduce Motion: scale stays 1.0f with a subtle 120 ms opacity dip.
 */
fun Modifier.lumaPressDip(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    squashButton: Boolean = false
): Modifier = composed {
    val reduce = LocalReduceMotion.current
    val pressed by interactionSource.collectIsPressedAsState()
    val active = enabled && pressed

    val scaleXAnim by animateFloatAsState(
        targetValue = when {
            reduce || !active -> 1f
            squashButton -> LumaMotion.PRESS_SQUASH_X
            else -> LumaMotion.PRESS_SCALE
        },
        animationSpec = if (active) LumaMotion.pressDip(reduce) else LumaMotion.springSpec(reduce),
        label = "lumaPressSX"
    )
    val scaleYAnim by animateFloatAsState(
        targetValue = when {
            reduce || !active -> 1f
            squashButton -> LumaMotion.PRESS_SQUASH_Y
            else -> LumaMotion.PRESS_SCALE
        },
        animationSpec = if (active) LumaMotion.pressDip(reduce) else LumaMotion.springSpec(reduce),
        label = "lumaPressSY"
    )
    val reduceAlpha by animateFloatAsState(
        targetValue = if (reduce && active) 0.78f else 1f,
        animationSpec = LumaMotion.reduceFade(),
        label = "lumaPressReduceA"
    )

    this.graphicsLayer {
        scaleX = scaleXAnim
        scaleY = scaleYAnim
        if (reduce) {
            alpha = reduceAlpha
        }
    }
}

/**
 * Rule 5 (Staggered group arrival, 35 ms apart, max 5 items) + Rule 6 (Arc) + Reduce Motion.
 * Animates strictly inside graphicsLayer so layout never re-measures or jumps.
 * Under Reduce Motion: pure 120 ms fade with zero translation.
 */
fun Modifier.lumaStaggerEnter(
    index: Int,
    arcSideways: Boolean = false
): Modifier = composed {
    val reduce = LocalReduceMotion.current
    val progress = remember { Animatable(0f) }
    LaunchedEffect(reduce) {
        if (reduce) {
            progress.animateTo(1f, LumaMotion.reduceFade())
        } else {
            val delayMs = LumaMotion.staggerDelayMs(index)
            if (delayMs > 0) delay(delayMs.toLong())
            progress.animateTo(1f, LumaMotion.base())
        }
    }
    this.graphicsLayer {
        val p = progress.value.coerceIn(0f, 1f)
        alpha = p
        if (!reduce && p < 0.999f) {
            val inv = 1f - p
            translationY = LumaMotion.ARC_LIFT_DP.dp.toPx() * inv
            if (arcSideways) {
                translationX = LumaMotion.ARC_SLIDE_DP.dp.toPx() * inv
            }
        }
    }
}

/**
 * Rule 5 & Rule 9 (Secondary action): content inside a sheet or card settles 60 ms after
 * the container starts opening, fading in with a subtle lift and scale strictly in graphicsLayer
 * (zero per-frame recompositions and zero RenderEffect blur).
 * Under Reduce Motion: pure 120 ms fade, zero offset.
 */
@Composable
fun Modifier.lumaCardContentReveal(
    visible: Boolean = true,
    delayMs: Int = LumaMotion.CONTENT_SETTLE_DELAY_MS
): Modifier {
    val reduce = LocalReduceMotion.current
    val anim = remember { Animatable(if (visible) 0f else 1f) }
    LaunchedEffect(visible, reduce) {
        if (visible) {
            if (!reduce && delayMs > 0) delay(delayMs.toLong())
            anim.animateTo(1f, LumaMotion.base(reduce))
        } else {
            anim.animateTo(0f, LumaMotion.leave(reduce = reduce))
        }
    }
    return this.graphicsLayer {
        val p = anim.value.coerceIn(0f, 1f)
        alpha = p
        if (!reduce && p < 0.999f) {
            val inv = 1f - p
            translationY = inv * 6.dp.toPx()
            val sc = 0.985f + 0.015f * p
            scaleX = sc
            scaleY = sc
        }
    }
}
