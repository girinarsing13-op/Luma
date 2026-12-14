package com.example.ui.island

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.ActivityKind
import com.example.model.IslandBorderStyle
import com.example.model.IslandGlowStyle
import com.example.model.NovaData
import com.example.model.NovaSettings
import com.example.state.ActivityData
import com.example.state.IslandMode
import com.example.ui.theme.NovaColors
import com.example.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min

internal val LocalCompactLeadingOnly = compositionLocalOf { false }
internal val LocalCompactVertical = compositionLocalOf { false }
internal val LocalCompactVerticalLength = compositionLocalOf { 126.dp }
internal val LocalGlanceHeightDp = compositionLocalOf { 56f }

/**
 * Deterministic inner safe-area metrics for a rounded capsule of height [heightDp].
 * Guarantees no icon, badge, or text touches or crosses the curved capsule ends:
 * - Horizontal inset >= max(12 dp, 0.30 * H) on BOTH left and right ends
 * - Vertical inset >= 6 dp on BOTH top and bottom edges
 * - Icon size <= 0.62 * H (and always fits inside H - 2 * verticalPadDp)
 * - Gap between icon <-> text and text <-> trailing label = 10 dp
 */
data class CapsuleSafeArea(
    val heightDp: Float,
    val horizontalPadDp: Float,
    val verticalPadDp: Float,
    val maxIconSizeDp: Float,
    val contentGapDp: Float
)

/**
 * Debug-only toggle to render the capsule safe-area rectangle as a thin guide line.
 * Strictly compiled out / permanently false in release builds (`!BuildConfig.DEBUG`).
 */
object SafeAreaDebugGuide {
    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    val isActive: Boolean
        get() = BuildConfig.DEBUG && _enabled.value

    fun setEnabled(value: Boolean) {
        if (!BuildConfig.DEBUG) return
        _enabled.value = value
    }
}

/**
 * Shared layout, contrast, keyline, and adaptive sizing tokens for Nova Island
 * following Dynamic Island / Live Activities ergonomic geometry rules.
 */
object IslandDesignTokens {
    /** High-contrast secondary text on dark island surfaces (> 9:1 on black/graphite). */
    val SecondaryText: Color = Color(0xFFC8CDD4)

    /** High-contrast subtle caption text on dark island surfaces (> 7:1 on black/graphite). */
    val CaptionText: Color = Color(0xFFB4BAC2)

    /** Equal outer margin inside expanded cards (all sides balanced). */
    val ExpandedInsetDp: Dp = 20.dp

    /** Maximum width of each compact side slot (left / right of camera hole). */
    val CompactSideMaxWidthDp: Dp = 62.dp

    /** Maximum height of compact pill when active in portrait. */
    const val COMPACT_MAX_HEIGHT_DP: Float = 37f

    /** Minimum heights for landscape top capsules (Part 2 safe-area guarantee). */
    const val LANDSCAPE_MIN_TWO_LINE_HEIGHT_DP: Float = 56f
    const val LANDSCAPE_MIN_ONE_LINE_HEIGHT_DP: Float = 40f

    /** Safe-area constants for rounded capsules (left/right & top/bottom & icon/gap). */
    const val CAPSULE_MIN_H_PAD_DP: Float = 12f
    const val CAPSULE_H_PAD_RATIO: Float = 0.30f
    const val CAPSULE_V_PAD_DP: Float = 6f
    const val CAPSULE_MAX_ICON_RATIO: Float = 0.62f
    const val CAPSULE_CONTENT_GAP_DP: Float = 10f

    /** Standard minimal (2nd/3rd) bubble size bounds in portrait. */
    const val MINIMAL_MIN_DP: Float = 37f
    const val MINIMAL_MAX_DP: Float = 45f

    /** Minimal bubble size in landscape / tight status bars. */
    const val MINIMAL_TIGHT_DP: Float = 28f

    /** Standard expanded / pop-up height envelope (exempt: lyrics, reply box, live map). */
    const val OPEN_MIN_HEIGHT_DP: Float = 84f
    const val OPEN_MAX_HEIGHT_DP: Float = 220f

    /**
     * Computes exact safe-area padding and maximum icon size for a rounded capsule of height [heightDp].
     */
    fun capsuleSafeArea(heightDp: Float): CapsuleSafeArea {
        val h = heightDp.coerceAtLeast(24f)
        val hPad = max(CAPSULE_MIN_H_PAD_DP, h * CAPSULE_H_PAD_RATIO)
        val vPad = CAPSULE_V_PAD_DP
        val maxIcon = min(h * CAPSULE_MAX_ICON_RATIO, (h - vPad * 2f).coerceAtLeast(12f))
        return CapsuleSafeArea(
            heightDp = h,
            horizontalPadDp = hPad,
            verticalPadDp = vPad,
            maxIconSizeDp = maxIcon,
            contentGapDp = CAPSULE_CONTENT_GAP_DP
        )
    }

    /**
     * Minimum height for a horizontal top capsule in landscape:
     * - >= 56 dp when showing icon + two lines of text
     * - >= 40 dp when showing one line of text
     */
    fun landscapeCapsuleMinHeightDp(twoLines: Boolean): Float =
        if (twoLines) LANDSCAPE_MIN_TWO_LINE_HEIGHT_DP else LANDSCAPE_MIN_ONE_LINE_HEIGHT_DP

    /**
     * Concentric inner corner radius: outerRadius - innerMargin, clamped to a clean minimum.
     */
    fun concentricInnerRadius(outerRadiusDp: Float, innerMarginDp: Float = 14f): Dp {
        return (outerRadiusDp - innerMarginDp).coerceIn(10f, 32f).dp
    }

    /**
     * Computes compact pill height:
     * - Portrait: clamped to 26..37 dp
     * - Horizontal landscape top bar: at least 40 dp so 1-line content never cramps into curved ends
     */
    fun compactHeightDp(s: NovaSettings, isLandscapeTop: Boolean = false): Float =
        if (isLandscapeTop) max(LANDSCAPE_MIN_ONE_LINE_HEIGHT_DP, s.height.toFloat().coerceAtMost(48f))
        else s.height.toFloat().coerceIn(26f, COMPACT_MAX_HEIGHT_DP)

    /**
     * Computes minimal side circle size: 37–45 dp in portrait, 28 dp in landscape or tight space.
     */
    fun minimalBubbleSizeDp(s: NovaSettings, isLandscape: Boolean, tight: Boolean): Float =
        if (isLandscape || tight) MINIMAL_TIGHT_DP
        else s.height.toFloat().coerceIn(MINIMAL_MIN_DP, MINIMAL_MAX_DP)

    /**
     * Adaptive height clamp for pop-ups & expanded cards.
     * Standard cards stay within 84..160 dp (expanding cleanly if fontScale > 1.3x).
     * Taller heights are explicitly allowed for Music (player/lyrics), Reply composer,
     * Navigation (with live map), and large Media/Score cards.
     */
    fun adaptiveOpenHeightDp(
        measuredDp: Float,
        kind: ActivityKind?,
        d: ActivityData?,
        isMedium: Boolean,
        fontScale: Float = 1f,
        liveMapActive: Boolean = false
    ): Float {
        if (isMedium) {
            val baseMedMax = if (kind == ActivityKind.NAV) 196f else 116f
            val medCap = if (kind == ActivityKind.NAV) 236f else 160f
            val medMax = (baseMedMax * fontScale.coerceIn(1f, 1.5f)).coerceAtMost(medCap)
            return measuredDp.coerceIn(72f, medMax)
        }
        val allowTall = when (kind) {
            ActivityKind.MUSIC -> true // player controls + wave, or synced lyrics
            ActivityKind.NOTIF -> true // chat card: chip + person + text + bubble + always-visible reply bar
            ActivityKind.NAV -> true // 86dp route window + 42dp action row (or live map)
            ActivityKind.SCORE -> !d?.realScoreScorers.isNullOrBlank()
            ActivityKind.TORCH -> (d?.torchMaxLevel ?: 0) > 1 // brightness arc needs room so buttons are not cut off
            else -> false
        }
        val maxH = if (allowTall) {
            if (kind == ActivityKind.NOTIF || kind == ActivityKind.MUSIC) 420f else 340f
        } else {
            // Allow gentle expansion when user raises system font scale up to 200%
            (OPEN_MAX_HEIGHT_DP * (1f + (fontScale - 1f).coerceIn(0f, 0.55f)))
        }
        return measuredDp.coerceIn(OPEN_MIN_HEIGHT_DP, maxH)
    }

    /**
     * Live accent color for the current activity — drives the thin 1 dp accent keyline
     * around the island and side bubbles so each activity stands out cleanly on dark wallpapers.
     */
    fun activityAccentColor(
        kind: ActivityKind?,
        d: ActivityData?,
        isRealOverlay: Boolean,
        accentOverrideAll: Boolean = false
    ): Color {
        if (kind == null) return Color.White
        if (accentOverrideAll) return NovaColors.Live
        if (d?.done != null) {
            return if (isRealOverlay && d.doneIsError) NovaColors.Crit else NovaColors.Live
        }
        return when (kind) {
            ActivityKind.MUSIC -> {
                if (isRealOverlay) {
                    d?.realTrackAccentArgb?.let { Color(it.toInt()) } ?: NovaColors.Link
                } else {
                    val idx = (d?.trackIndex ?: 0) % NovaData.TRACKS.size
                    NovaData.TRACKS[idx].hue
                }
            }
            ActivityKind.INCOMING, ActivityKind.ONGOING, ActivityKind.VIDEOCALL -> NovaColors.Live
            ActivityKind.MISSED, ActivityKind.LOWBAT, ActivityKind.SCREENREC, ActivityKind.VOICEREC -> NovaColors.Crit
            ActivityKind.TIMER, ActivityKind.TIMERDONE, ActivityKind.STOPWATCH, ActivityKind.ALARM -> NovaColors.Warn
            ActivityKind.CHARGING, ActivityKind.HOTSPOT, ActivityKind.SCORE -> NovaColors.Live
            ActivityKind.NAV -> NovaColors.NavTurnBlue
            ActivityKind.DELIVERY -> NovaColors.Live
            ActivityKind.RIDE -> if (d?.realRideArrived == true) NovaColors.Live else NovaColors.RideAmber
            ActivityKind.FLIGHT -> NovaColors.FlightSky
            ActivityKind.TRANSIT -> if (d?.realTransitLate == true) NovaColors.Warn else NovaColors.TransitMint
            ActivityKind.EARBUDS -> if (d?.earbudConnected != false) NovaColors.EarbudsCyan else Color.White
            ActivityKind.TRANSFER -> when {
                d?.transferFailed == true -> NovaColors.Crit
                d?.transferComplete == true -> NovaColors.Live
                else -> NovaColors.TransferBlue
            }
            ActivityKind.CASTING -> NovaColors.CastIndigo
            ActivityKind.CAR -> NovaColors.CarEmerald
            ActivityKind.WATCH -> if (d?.watchConnected != false) NovaColors.WatchTeal else Color.White
            ActivityKind.CAMERA -> NovaColors.CamGreen
            ActivityKind.MIC -> NovaColors.MicOrange
            ActivityKind.TORCH -> NovaColors.TorchYellow
            ActivityKind.AIRPLANE -> NovaColors.AirOrange
            ActivityKind.WIFI, ActivityKind.NFC, ActivityKind.BLUETOOTH, ActivityKind.DOWNLOAD -> NovaColors.Link
            ActivityKind.FOCUS -> NovaColors.FocusViolet
            ActivityKind.WORKOUT -> NovaColors.WorkoutLime
            ActivityKind.RAIN -> NovaColors.RainBlue
            ActivityKind.NETWORK -> when (d?.netTone) {
                "live" -> NovaColors.Live
                "warn" -> NovaColors.Warn
                "crit" -> NovaColors.Crit
                "link" -> NovaColors.Link
                else -> Color.White
            }
            ActivityKind.NOTIF -> {
                if (isRealOverlay) NovaColors.Link
                else NovaData.appById(d?.appId ?: "wa").color
            }
            ActivityKind.SOUND, ActivityKind.HEADPHONES, ActivityKind.LOCK, ActivityKind.FACEID -> Color.White
        }
    }

    /**
     * Thin 1 dp accent-colored keyline around the island / side bubble.
     * Idle/rest pills keep a subtle neutral rim; active pills tint the keyline to the activity color.
     */
    fun keylineColor(
        border: IslandBorderStyle,
        mode: IslandMode,
        kind: ActivityKind?,
        d: ActivityData?,
        isRealOverlay: Boolean,
        accentOverrideAll: Boolean = false,
        glow: IslandGlowStyle = IslandGlowStyle.NONE
    ): Color {
        val active = kind != null && mode != IslandMode.IDLE && mode != IslandMode.REST && mode != IslandMode.HIDDEN
        val accent = if (active) activityAccentColor(kind, d, isRealOverlay, accentOverrideAll) else Color.White
        val base = when (border) {
            IslandBorderStyle.NONE -> Color.Transparent
            IslandBorderStyle.HAIRLINE -> Color.White.copy(alpha = 0.14f)
            IslandBorderStyle.LUMINOUS -> if (active) accent.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.34f)
        }
        if (base != Color.Transparent) return base
        return when (glow) {
            IslandGlowStyle.NONE -> Color.Transparent
            IslandGlowStyle.SUBTLE -> accent.copy(alpha = if (active) 0.34f else 0.16f)
            IslandGlowStyle.VIVID -> accent.copy(alpha = if (active) 0.72f else 0.32f)
        }
    }

    /**
     * Computes outer corner radius in dp for the current island geometry so inner containers
     * can derive matching concentric corner radii.
     */
    fun outerExpandedRadiusDp(s: NovaSettings, isMedium: Boolean, heightDp: Float): Float =
        if (isMedium) min(heightDp / 2f, (s.radius * 1.6f).coerceIn(10f, 44f))
        else (s.radius * 1.75f).coerceIn(10f, 48f)

    /**
     * Determines whether a Glance capsule displays two lines of text (title + subtitle)
     * so landscape height stays >= 56 dp for two lines and >= 40 dp for one line.
     */
    fun glanceHasTwoLines(kind: ActivityKind?, d: ActivityData?, isRealOverlay: Boolean): Boolean {
        if (kind == null || d == null) return true
        return when (kind) {
            ActivityKind.NOTIF -> {
                if (isRealOverlay) {
                    val hasSub = !d.realText.isNullOrBlank() || d.realMessagePhoto != null
                    hasSub
                } else true
            }
            ActivityKind.ALARM -> {
                if (isRealOverlay) !d.realAlarmLabel.isNullOrBlank() else d.alarmLabel.isNotBlank()
            }
            else -> true
        }
    }
}

/**
 * Debug-only thin outline showing the exact safe-area rectangle inside a rounded capsule.
 * Completely stripped/no-op in release builds (`!BuildConfig.DEBUG`).
 */
internal fun Modifier.debugSafeAreaGuide(
    heightDp: Float,
    enabled: Boolean
): Modifier = if (BuildConfig.DEBUG && enabled) {
    this.drawWithContent {
        drawContent()
        val safe = IslandDesignTokens.capsuleSafeArea(heightDp)
        val padH = safe.horizontalPadDp.dp.toPx()
        val padV = safe.verticalPadDp.dp.toPx()
        val w = (size.width - padH * 2f).coerceAtLeast(0f)
        val h = (size.height - padV * 2f).coerceAtLeast(0f)
        if (w > 0f && h > 0f) {
            drawRect(
                color = Color(0xFF00E5FF).copy(alpha = 0.85f),
                topLeft = androidx.compose.ui.geometry.Offset(padH, padV),
                size = androidx.compose.ui.geometry.Size(w, h),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
            )
        }
    }
} else {
    this
}

/**
 * Thick inset divider (never edge-to-edge) used inside expanded island cards.
 */
@Composable
internal fun IslandInsetDivider(
    modifier: Modifier = Modifier,
    color: Color = Color.White.copy(alpha = 0.14f)
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .height(2.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(color)
    )
}
