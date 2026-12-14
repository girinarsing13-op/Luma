package com.example.overlay

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowManager
import com.example.model.CameraPosition
import com.example.model.NovaSettings
import com.example.ui.motion.LumaMotionDebugLog
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Stable physical display geometry immune to status-bar visibility, screen-recording chips,
 * keyboard (IME) appearance, or transient inset callbacks (Glitch B fix).
 */
data class StableDisplayMetrics(
    val widthDp: Float,
    val heightDp: Float,
    val rotation: Int,
    /**
     * Physical camera cutout centre along the portrait top edge (in dp from portrait left),
     * or null when no hardware DisplayCutout is reported.
     */
    val cutoutCenterAlongDp: Float? = null,
    /**
     * Physical camera cutout vertical centre in the current landscape screen coordinates (dp from top),
     * read directly from DisplayCutout.boundingRectLeft (ROTATION_90) or boundingRectRight (ROTATION_270).
     */
    val cutoutCenterYDp: Float? = null,
    /**
     * Physical camera cutout horizontal centre in the current portrait screen coordinates (dp from left),
     * read directly from DisplayCutout.boundingRectTop (ROTATION_0).
     */
    val cutoutCenterXDp: Float? = null
) {
    fun approxEquals(other: StableDisplayMetrics): Boolean =
        abs(widthDp - other.widthDp) < 0.5f &&
            abs(heightDp - other.heightDp) < 0.5f &&
            rotation == other.rotation &&
            approxOpt(cutoutCenterAlongDp, other.cutoutCenterAlongDp) &&
            approxOpt(cutoutCenterYDp, other.cutoutCenterYDp) &&
            approxOpt(cutoutCenterXDp, other.cutoutCenterXDp)

    private fun approxOpt(a: Float?, b: Float?): Boolean =
        (a == null && b == null) || (a != null && b != null && abs(a - b) < 0.5f)
}

data class LandscapeRestPose(
    val winXDp: Float,
    val winYDp: Float,
    val winWidthDp: Float,
    val winHeightDp: Float,
    val camSpotXDp: Float,
    val camSpotYDp: Float,
    val pillWidthDp: Float,
    val pillHeightDp: Float,
    val cornerRadiusDp: Float
)

/**
 * Deterministic fixed geometry and stability guards for Glitch A (expanded music height flicker)
 * and Glitch B (landscape pill rest-position jump).
 */
object OverlayStabilityGeometry {

    const val MAIN_PAD_H_DP: Float = 14f
    const val LANDSCAPE_WIN_EXTRA_H_DP: Float = 24f

    /**
     * Landscape resting pill length equals portrait width (`s.idleW`), capped safely so even max width
     * stays centred and completely inside the landscape screen height.
     */
    fun landscapeRestLengthDp(idleWDp: Int, screenHeightDp: Float): Float {
        val maxFit = (screenHeightDp - LANDSCAPE_WIN_EXTRA_H_DP).coerceAtLeast(60f)
        return idleWDp.toFloat().coerceAtLeast(60f).coerceAtMost(maxFit)
    }

    /**
     * Exact deterministic height of the Expanded Music card from frame 1 (Glitch A fix).
     * Depends ONLY on layout/style/lyrics settings — NEVER on elapsed time, remaining time,
     * playback progress, or waveform phase.
     */
    fun expandedMusicFixedHeightDp(
        s: NovaSettings,
        showLyrics: Boolean,
        fullControls: Boolean,
        hasDuration: Boolean,
        hasControls: Boolean,
        clearTopDp: Float,
        camCenterYDp: Float?,
        fontScale: Float = 1f,
        isRealOverlay: Boolean = true
    ): Float {
        val ik = s.iconK / 100f
        val tk = s.textK / 100f
        val fs = fontScale.coerceIn(0.85f, 1.6f)
        val sideInset = s.expandedInset.coerceIn(12, 28).toFloat()
        val topPad = s.expandedPad / 2f
        val bottomPad = (if (!isRealOverlay && s.sampleTag && fullControls) 16f else sideInset + 6f) + s.expandedPad / 2f

        val bigCd = (s.musicCdSize.toFloat() * ik).coerceIn(72f, 180f)
        val baseCamY = camCenterYDp ?: (clearTopDp - 8f).coerceAtLeast(14f)
        val camY = (baseCamY + s.musicCdOffY).coerceAtLeast(4f)
        val lyrZoneH = 140f + s.expandedPad * 0.6f
        val normalZoneH = max(76f, camY + bigCd / 2f + 6f) + s.expandedPad * 0.25f
        val zoneH = if (showLyrics) lyrZoneH else normalZoneH

        var total = topPad + bottomPad + zoneH
        if (hasDuration) {
            val rowTopPad = 8f + s.expandedPad * 0.2f
            val rowH = expandedMusicProgressRowHeightDp(tk, fs)
            total += 10f + rowTopPad + rowH
        }
        if (fullControls && hasControls) {
            val rowTopPad = 4f + s.expandedPad * 0.2f
            val rowH = expandedMusicControlsRowHeightDp(ik)
            total += 10f + rowTopPad + rowH
        }
        return total.roundToInt().toFloat().coerceIn(84f, 420f)
    }

    fun expandedMusicProgressRowHeightDp(tk: Float, fontScale: Float = 1f): Float =
        max(26f, 18f * tk * fontScale.coerceIn(0.85f, 1.6f))

    fun expandedMusicControlsRowHeightDp(ik: Float): Float =
        max(48f, 48f * ik)

    /**
     * Reads physical, inset-independent screen metrics + camera cutout location (Glitch B fix).
     * Uses DisplayCutout boundingRectLeft / boundingRectRight / boundingRectTop for the current
     * display rotation so the resting pill centres directly on the real camera cutout.
     */
    fun readStableDisplayMetrics(context: Context, windowManager: WindowManager): StableDisplayMetrics {
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        val rotation = readStableRotation(context, windowManager)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val maxMetrics = windowManager.maximumWindowMetrics
            val bounds = maxMetrics.bounds
            val wDp = bounds.width() / density
            val hDp = bounds.height() / density
            val isLand = wDp > hDp
            val cutout = maxMetrics.windowInsets.displayCutout
            var cutoutCenterAlongDp: Float? = null
            var cutoutCenterYDp: Float? = null
            var cutoutCenterXDp: Float? = null
            if (cutout != null) {
                if (isLand) {
                    val edgeRect = when (rotation) {
                        Surface.ROTATION_90 -> cutout.boundingRectLeft.takeIf { !it.isEmpty }
                        Surface.ROTATION_270 -> cutout.boundingRectRight.takeIf { !it.isEmpty }
                        else -> null
                    } ?: cutout.boundingRectLeft.takeIf { !it.isEmpty }
                        ?: cutout.boundingRectRight.takeIf { !it.isEmpty }
                        ?: cutout.boundingRects.firstOrNull { !it.isEmpty }
                    if (edgeRect != null) {
                        val cyPx = edgeRect.exactCenterY()
                        cutoutCenterYDp = (cyPx / density).coerceIn(16f, (hDp - 16f).coerceAtLeast(16f))
                        val alongPx = if (rotation == Surface.ROTATION_270) cyPx else (bounds.height() - cyPx)
                        cutoutCenterAlongDp = (alongPx / density).coerceIn(16f, (hDp - 16f).coerceAtLeast(16f))
                    }
                } else {
                    val topRect = cutout.boundingRectTop.takeIf { !it.isEmpty }
                        ?: cutout.boundingRects.firstOrNull { !it.isEmpty }
                    if (topRect != null) {
                        val cxDp = (topRect.exactCenterX() / density).coerceIn(16f, (wDp - 16f).coerceAtLeast(16f))
                        cutoutCenterXDp = cxDp
                        cutoutCenterAlongDp = cxDp
                    }
                }
            }
            StableDisplayMetrics(
                widthDp = wDp,
                heightDp = hDp,
                rotation = rotation,
                cutoutCenterAlongDp = cutoutCenterAlongDp,
                cutoutCenterYDp = cutoutCenterYDp,
                cutoutCenterXDp = cutoutCenterXDp
            )
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(dm)
            StableDisplayMetrics(
                widthDp = dm.widthPixels / density,
                heightDp = dm.heightPixels / density,
                rotation = rotation,
                cutoutCenterAlongDp = null,
                cutoutCenterYDp = null,
                cutoutCenterXDp = null
            )
        }
    }

    private fun readStableRotation(context: Context, windowManager: WindowManager): Int = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.display?.rotation ?: Surface.ROTATION_0
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.rotation
        }
    } catch (_: Throwable) {
        try {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.rotation
        } catch (_: Throwable) {
            Surface.ROTATION_0
        }
    }

    /**
     * Computes landscape rest geometry strictly from stable physical screen metrics,
     * current-rotation DisplayCutout centre, shared portrait size (rotated 90°: thickness = s.height,
     * length = s.idleW, cornerRadius = thickness / 2), and independent landscape position
     * (`s.landAlong`, `s.landInset`). Never reads portrait `s.offX`, `s.offY`, or `s.landLength`.
     */
    fun computeLandscapeRestPose(
        metrics: StableDisplayMetrics,
        s: NovaSettings,
        landCameraRight: Boolean,
        pillWidthDp: Float = s.height.toFloat(),
        currentHeightDp: Float = 0f
    ): LandscapeRestPose {
        val sw = metrics.widthDp
        val sh = metrics.heightDp
        val thickness = pillWidthDp.coerceAtLeast(20f).coerceAtMost((sw - 16f).coerceAtLeast(20f))
        val pillLength = landscapeRestLengthDp(s.idleW, sh)
        val requiredH = max(pillLength, currentHeightDp)
        val landWinH = (requiredH + LANDSCAPE_WIN_EXTRA_H_DP).coerceAtMost(sh)

        // Centre of pill along edge = real camera cutout centre for this rotation + landAlong
        // (mirrored across ROTATION_90 vs ROTATION_270). Fall back to s.cam only when no cutout rect is reported.
        val centreY = when {
            metrics.cutoutCenterYDp != null -> {
                metrics.cutoutCenterYDp + if (landCameraRight) s.landAlong else -s.landAlong
            }
            metrics.cutoutCenterAlongDp != null -> {
                val along = metrics.cutoutCenterAlongDp + s.landAlong
                if (landCameraRight) along else sh - along
            }
            else -> {
                val baseAlong = when (s.cam) {
                    CameraPosition.CENTER -> sh / 2f
                    CameraPosition.LEFT -> 34f
                    CameraPosition.RIGHT -> sh - 34f
                }
                val along = baseAlong + s.landAlong
                if (landCameraRight) along else sh - along
            }
        }

        // Clamp window vertically so even max-size pills stay completely inside screen bounds
        val landWinY = (centreY - landWinH / 2f).coerceIn(0f, (sh - landWinH).coerceAtLeast(0f))

        // Horizontal inset from screen edge uses ONLY s.landInset (never portrait offX/offY).
        // Clamp inset so the full pill thickness stays inside screen bounds.
        val maxInset = (sw - thickness).coerceAtLeast(0f)
        val edgeInset = s.landInset.toFloat().coerceIn(0f, maxInset)
        val winW = (thickness + MAIN_PAD_H_DP * 2f).coerceAtMost(sw)
        val winX = edgeInset - MAIN_PAD_H_DP

        // Pill centre == window centre on both X and Y axes
        val camSpotX = if (landCameraRight) {
            (sw - edgeInset - thickness / 2f).coerceIn(thickness / 2f, (sw - thickness / 2f).coerceAtLeast(thickness / 2f))
        } else {
            (edgeInset + thickness / 2f).coerceIn(thickness / 2f, (sw - thickness / 2f).coerceAtLeast(thickness / 2f))
        }
        val camSpotY = landWinY + landWinH / 2f

        return LandscapeRestPose(
            winXDp = winX,
            winYDp = landWinY,
            winWidthDp = winW,
            winHeightDp = landWinH,
            camSpotXDp = camSpotX,
            camSpotYDp = camSpotY,
            pillWidthDp = thickness,
            pillHeightDp = pillLength,
            cornerRadiusDp = thickness / 2f
        )
    }
}

/**
 * Guards overlay window height updates so live ticks (such as music time/progress) never
 * change window height, and emits the debug-only diagnostic log `"island window height changed"`
 * whenever height changes while mode did not change (Glitch A fix).
 */
class WindowHeightGuard {
    private var lastMode: String? = null
    private var lastStructuralSig: String? = null
    private var lastHeightPx: Int = -1

    /**
     * Returns the safe window height in px to apply. If mode and structural signature are
     * unchanged (e.g. a 1-second music tick), returns the locked `lastHeightPx` so a tick
     * can NEVER resize the overlay window.
     */
    fun resolveHeightPx(
        mode: String,
        structuralSig: String,
        requestedHeightPx: Int,
        isTickLockedActivity: Boolean
    ): Int {
        val prevMode = lastMode
        val prevSig = lastStructuralSig
        val prevH = lastHeightPx

        if (prevMode == null || prevH <= 0) {
            lastMode = mode
            lastStructuralSig = structuralSig
            lastHeightPx = requestedHeightPx
            return requestedHeightPx
        }

        val modeChanged = prevMode != mode
        val structureChanged = prevSig != structuralSig

        // For tick-locked cards (e.g. expanded music), never let a tick alter height when mode & layout structure are unchanged.
        if (isTickLockedActivity && !modeChanged && !structureChanged) {
            return prevH
        }

        val changed = requestedHeightPx != prevH
        if (changed && !modeChanged) {
            LumaMotionDebugLog.logWindowHeightChanged(prevH, requestedHeightPx, mode)
        }
        lastMode = mode
        lastStructuralSig = structuralSig
        lastHeightPx = requestedHeightPx
        return requestedHeightPx
    }

    fun reset() {
        lastMode = null
        lastStructuralSig = null
        lastHeightPx = -1
    }
}

/**
 * Guards landscape pill rest-position updates (Glitch B fix):
 * - Ignores updates differing by < 1 px.
 * - Blocks updates while a transition is running.
 * - Logs `"pill rest position changed"` in debug builds whenever rest position moves without
 *   an explicit user/orientation reason.
 */
class LandscapeRestPositionGuard {
    private var initialized = false
    private var lastX: Int = 0
    private var lastY: Int = 0
    private var lastReasonSig: String = ""

    fun shouldApply(
        newX: Int,
        newY: Int,
        isTransitionRunning: Boolean,
        expectedChangeSig: String,
        reasonIfUnexpected: String = "layout_callback"
    ): Boolean {
        if (!initialized) {
            initialized = true
            lastX = newX
            lastY = newY
            lastReasonSig = expectedChangeSig
            return true
        }
        if (isTransitionRunning) {
            return false
        }
        val dx = abs(newX - lastX)
        val dy = abs(newY - lastY)
        if (dx < 1 && dy < 1) {
            lastReasonSig = expectedChangeSig
            return false
        }
        val expectedChange = expectedChangeSig != lastReasonSig
        if (!expectedChange) {
            LumaMotionDebugLog.logPillRestPositionChanged(
                reason = reasonIfUnexpected,
                oldX = lastX,
                oldY = lastY,
                newX = newX,
                newY = newY
            )
        }
        lastX = newX
        lastY = newY
        lastReasonSig = expectedChangeSig
        return true
    }

    fun reset() {
        initialized = false
        lastX = 0
        lastY = 0
        lastReasonSig = ""
    }
}
