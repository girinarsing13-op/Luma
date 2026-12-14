package com.example.ui.island

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import com.example.model.SpringParams
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure, stateless (distance- and velocity-only) helpers for landscape water motion.
 * Used identically for opening (camera spot -> top) and returning (top -> camera spot)
 * in both the real system overlay and the in-app demo phone.
 *
 * Uses Compose Path exclusively (compatible with minSdk 24 / Android 7.0+).
 */
object LandscapeWaterMotion {
    private const val DROP_RANGE_DP = 300f
    private const val NECK_MAX_REACH_MULT = 2.6f

    /** Slower, softer travel: ~1.8x normal spring response time and slightly higher damping. */
    fun waterSpring(base: SpringParams): SpringParams = SpringParams(
        response = base.response * 1.8f,
        damping = (base.damping + 0.08f).coerceAtMost(1.05f)
    )

    fun smoothstep01(v: Float): Float {
        val t = v.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Drop diameter = pillThickness * sqrt(smoothstep(1 - distance / 300dp)),
     * where distance is from the island centre to the fixed camera spot.
     */
    fun dropDiameterDp(pillThickDp: Float, distanceDp: Float): Float {
        if (pillThickDp <= 0f) return 0f
        val ss = smoothstep01(1f - distanceDp / DROP_RANGE_DP)
        return pillThickDp * sqrt(ss)
    }

    /**
     * Content travel attenuation while moving (identical in both directions):
     * returns (alphaMultiplier in 0.25..1.0, extraBlurDp in 0..5.5).
     */
    fun contentMotionEffects(
        curCxDp: Float,
        curCyDp: Float,
        targetCxDp: Float,
        targetCyDp: Float,
        vxDpPerSec: Float,
        vyDpPerSec: Float
    ): Pair<Float, Float> {
        val remDist = hypot(targetCxDp - curCxDp, targetCyDp - curCyDp)
        val speed = hypot(vxDpPerSec, vyDpPerSec)
        val raw = max((remDist / 56f).coerceIn(0f, 1f), (speed / 440f).coerceIn(0f, 1f))
        val m = smoothstep01((raw - 0.03f) / 0.82f)
        val alphaMul = (1f - 0.62f * m).coerceIn(0.28f, 1f)
        val blurDp = m * 5.2f
        return alphaMul to blurDp
    }

    /**
     * Builds a single Compose Path containing:
     * 1. The fixed circular drop anchored on the camera spot (when visible and separated).
     * 2. The stretching/thinning cubic-Bezier metaball liquid neck joining the island's nearest
     *    rounded end to the camera drop (reaching at most 2.6 * (islandEndRadius + dropRadius)).
     *
     * Returns null when the island is resting right on the camera spot or beyond 300dp.
     */
    fun buildDropAndNeckPath(
        islandCxPx: Float,
        islandCyPx: Float,
        islandWPx: Float,
        islandHPx: Float,
        islandRPx: Float,
        camSpotXPx: Float,
        camSpotYPx: Float,
        pillThickDp: Float,
        density: Float,
        reusePath: Path? = null
    ): Path? {
        if (density <= 0f || islandWPx <= 1f || islandHPx <= 1f) return null
        val distanceDp = hypot(islandCxPx - camSpotXPx, islandCyPx - camSpotYPx) / density
        if (distanceDp <= 1.5f || distanceDp >= DROP_RANGE_DP) return null

        val dropDiamDp = dropDiameterDp(pillThickDp, distanceDp)
        val dropRadiusPx = (dropDiamDp * 0.5f) * density
        if (dropRadiusPx <= 0.5f) return null

        val path = (reusePath ?: Path()).apply { reset() }
        path.addOval(
            Rect(
                left = camSpotXPx - dropRadiusPx,
                top = camSpotYPx - dropRadiusPx,
                right = camSpotXPx + dropRadiusPx,
                bottom = camSpotYPx + dropRadiusPx
            )
        )

        // Closest rounded-end circle inside the island facing the camera spot
        val endR = min(islandRPx, min(islandWPx, islandHPx) * 0.5f).coerceAtLeast(1f)
        val halfInnerW = (islandWPx * 0.5f - endR).coerceAtLeast(0f)
        val halfInnerH = (islandHPx * 0.5f - endR).coerceAtLeast(0f)
        val anchorX = camSpotXPx.coerceIn(islandCxPx - halfInnerW, islandCxPx + halfInnerW)
        val anchorY = camSpotYPx.coerceIn(islandCyPx - halfInnerH, islandCyPx + halfInnerH)

        val maxReachPx = NECK_MAX_REACH_MULT * (endR + dropRadiusPx)
        appendLiquidNeck(
            path = path,
            c1x = anchorX,
            c1y = anchorY,
            r1 = endR,
            c2x = camSpotXPx,
            c2y = camSpotYPx,
            r2 = dropRadiusPx,
            maxDist = maxReachPx
        )
        return path
    }

    /**
     * Smooth metaball neck connecting circles (c1, r1) and (c2, r2) via cubic Beziers.
     * Stretches, thins smoothly as distance approaches maxDist, and releases cleanly at maxDist.
     */
    private fun appendLiquidNeck(
        path: Path,
        c1x: Float,
        c1y: Float,
        r1: Float,
        c2x: Float,
        c2y: Float,
        r2: Float,
        maxDist: Float
    ) {
        val d = hypot(c2x - c1x, c2y - c1y)
        if (r1 <= 0.5f || r2 <= 0.5f || d >= maxDist || d <= abs(r1 - r2) + 0.5f) return

        var u1 = 0f
        var u2 = 0f
        if (d < r1 + r2) {
            u1 = acos(((r1 * r1 + d * d - r2 * r2) / (2f * r1 * d)).coerceIn(-1f, 1f))
            u2 = acos(((r2 * r2 + d * d - r1 * r1) / (2f * r2 * d)).coerceIn(-1f, 1f))
        }
        val a = atan2(c2y - c1y, c2x - c1x)
        val ms = acos(((r1 - r2) / d).coerceIn(-1f, 1f))

        // Thin the waist gracefully as the neck stretches toward maxDist
        val stretchFrac = ((d - (r1 + r2) * 0.65f) / (maxDist - (r1 + r2) * 0.65f).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val spread = (0.56f * (1f - 0.58f * smoothstep01(stretchFrac))).coerceIn(0.20f, 0.56f)

        val piF = PI.toFloat()
        val a0 = a + u1 + (ms - u1) * spread
        val a1 = a - u1 - (ms - u1) * spread
        val a2 = a + piF - u2 - (piF - u2 - ms) * spread
        val a3 = a - piF + u2 + (piF - u2 - ms) * spread

        val p1x = c1x + r1 * cos(a0)
        val p1y = c1y + r1 * sin(a0)
        val p2x = c1x + r1 * cos(a1)
        val p2y = c1y + r1 * sin(a1)
        val p3x = c2x + r2 * cos(a2)
        val p3y = c2y + r2 * sin(a2)
        val p4x = c2x + r2 * cos(a3)
        val p4y = c2y + r2 * sin(a3)

        val handleRate = 2.4f
        val d2 = min(spread * handleRate, hypot(p3x - p1x, p3y - p1y) / (r1 + r2)) *
            min(1f, d * 2f / (r1 + r2))

        val h1x = p1x + r1 * d2 * cos(a0 - piF * 0.5f)
        val h1y = p1y + r1 * d2 * sin(a0 - piF * 0.5f)
        val h2x = p3x + r2 * d2 * cos(a2 + piF * 0.5f)
        val h2y = p3y + r2 * d2 * sin(a2 + piF * 0.5f)
        val h3x = p4x + r2 * d2 * cos(a3 - piF * 0.5f)
        val h3y = p4y + r2 * d2 * sin(a3 - piF * 0.5f)
        val h4x = p2x + r1 * d2 * cos(a1 + piF * 0.5f)
        val h4y = p2y + r1 * d2 * sin(a1 + piF * 0.5f)

        path.moveTo(p1x, p1y)
        path.cubicTo(h1x, h1y, h2x, h2y, p3x, p3y)
        path.lineTo(p4x, p4y)
        path.cubicTo(h3x, h3y, h4x, h4y, p2x, p2y)
        path.close()
    }
}
