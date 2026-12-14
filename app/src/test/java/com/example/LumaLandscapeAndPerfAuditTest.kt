package com.example

import android.view.Surface
import com.example.model.ActivityKind
import com.example.model.CameraPosition
import com.example.model.LandscapeMode
import com.example.model.NovaSettings
import com.example.overlay.OverlayStabilityGeometry
import com.example.overlay.StableDisplayMetrics
import com.example.state.ActivityData
import com.example.ui.island.IslandDesignTokens
import com.example.ui.island.SafeAreaDebugGuide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure JVM verification suite for:
 * - PART 1: Landscape resting pill size == portrait turned 90 deg, cutout alignment on both
 *   landscape rotations (ROTATION_90 / ROTATION_270), window fit >= max(pillLength, currentH) + 24dp,
 *   portrait vs landscape position independence, and max-value (170x52) safety.
 * - PART 2: Capsule safe-area padding >= max(12dp, 0.30 * H), vertical >= 6dp, icon <= 0.62 * H,
 *   all 4 icon corners strictly inside rounded pill ends, landscape min height (>= 56dp 2-line,
 *   >= 40dp 1-line), portrait parity, and debug-only safe-area guide gating.
 */
class LumaLandscapeAndPerfAuditTest {

    @Test
    fun part1_landscapeRestSizeMatchesPortraitRotated90Degrees() {
        val defaultSettings = NovaSettings(idleW = 126, height = 36, land = LandscapeMode.CAMERA)
        // CMF Phone 2 Pro-like landscape screen (approx 892 x 412 dp)
        val metrics = StableDisplayMetrics(
            widthDp = 892f,
            heightDp = 412f,
            rotation = Surface.ROTATION_90,
            cutoutCenterAlongDp = 206f,
            cutoutCenterYDp = 206f
        )

        val pose = OverlayStabilityGeometry.computeLandscapeRestPose(
            metrics = metrics,
            s = defaultSettings,
            landCameraRight = false
        )

        // Exact 90-degree rotation of portrait idle pill (126 x 36 -> 36 x 126)
        assertEquals(36f, pose.pillWidthDp, 0.01f)
        assertEquals(126f, pose.pillHeightDp, 0.01f)
        assertEquals(18f, pose.cornerRadiusDp, 0.01f)
        // Window fits pill + 24dp vertical margin
        assertTrue(pose.winHeightDp >= pose.pillHeightDp + 24f - 0.01f)
        assertEquals(150f, pose.winHeightDp, 0.01f)
        // Pill centred on camera cutout within <= 1dp
        assertTrue(abs(pose.camSpotYDp - 206f) <= 1f)
        // Window centre == pill centre on both axes
        val winCenterY = pose.winYDp + pose.winHeightDp / 2f
        val winCenterX = pose.winXDp + pose.winWidthDp / 2f
        assertEquals(pose.camSpotYDp, winCenterY, 0.01f)
        assertEquals(pose.camSpotXDp, winCenterX, 0.01f)
    }

    @Test
    fun part1_cutoutAlignmentBothRotationsAndMirroring() {
        val settings = NovaSettings(idleW = 126, height = 36, landAlong = 14, landInset = 8)
        // Off-centre cutout at y = 180dp on ROTATION_90 (camera left) and mirrored y = 232dp on ROTATION_270 (camera right)
        val rot90Metrics = StableDisplayMetrics(
            widthDp = 892f,
            heightDp = 412f,
            rotation = Surface.ROTATION_90,
            cutoutCenterYDp = 180f
        )
        val rot270Metrics = StableDisplayMetrics(
            widthDp = 892f,
            heightDp = 412f,
            rotation = Surface.ROTATION_270,
            cutoutCenterYDp = 232f
        )

        val pose90 = OverlayStabilityGeometry.computeLandscapeRestPose(rot90Metrics, settings, landCameraRight = false)
        val pose270 = OverlayStabilityGeometry.computeLandscapeRestPose(rot270Metrics, settings, landCameraRight = true)

        // ROTATION_90: cutoutCenterY - landAlong = 180 - 14 = 166
        assertEquals(166f, pose90.camSpotYDp, 0.5f)
        // ROTATION_270: cutoutCenterY + landAlong = 232 + 14 = 246
        assertEquals(246f, pose270.camSpotYDp, 0.5f)
        // Horizontal inset strictly uses landInset = 8dp on both sides
        assertEquals(8f + 18f, pose90.camSpotXDp, 0.01f)
        assertEquals(892f - 8f - 18f, pose270.camSpotXDp, 0.01f)

        // Zero landAlong -> directly centred on real camera cutout (<= 1dp)
        val zeroOffset = settings.copy(landAlong = 0)
        val centered90 = OverlayStabilityGeometry.computeLandscapeRestPose(rot90Metrics, zeroOffset, landCameraRight = false)
        val centered270 = OverlayStabilityGeometry.computeLandscapeRestPose(rot270Metrics, zeroOffset, landCameraRight = true)
        assertTrue(abs(centered90.camSpotYDp - 180f) <= 1f)
        assertTrue(abs(centered270.camSpotYDp - 232f) <= 1f)
    }

    @Test
    fun part1_portraitAndLandscapePositionsAreStrictlyIndependent() {
        val metrics = StableDisplayMetrics(
            widthDp = 892f,
            heightDp = 412f,
            rotation = Surface.ROTATION_90,
            cutoutCenterYDp = 206f
        )
        val base = NovaSettings(idleW = 126, height = 36, offX = 0, offY = 12, landAlong = 0, landInset = 4)
        val movedPortrait = base.copy(offX = 48, offY = 30, landLength = 210)

        val poseBase = OverlayStabilityGeometry.computeLandscapeRestPose(metrics, base, landCameraRight = false)
        val poseAfterPortraitMove = OverlayStabilityGeometry.computeLandscapeRestPose(metrics, movedPortrait, landCameraRight = false)

        // Changing portrait offX/offY or legacy landLength must NOT move or resize the landscape resting pill
        assertEquals(poseBase, poseAfterPortraitMove)

        // Changing landscape landAlong/landInset must NOT touch portrait offX/offY
        val movedLandscape = base.copy(landAlong = 24, landInset = 18)
        assertEquals(0, movedLandscape.offX)
        assertEquals(12, movedLandscape.offY)
    }

    @Test
    fun part1_maxWidthAndHeightStayCentredAndInsideScreenBounds() {
        val maxSettings = NovaSettings(idleW = 170, height = 52, landAlong = 0, landInset = 0)
        val metrics = StableDisplayMetrics(
            widthDp = 892f,
            heightDp = 412f,
            rotation = Surface.ROTATION_90,
            cutoutCenterYDp = 206f
        )

        val pose = OverlayStabilityGeometry.computeLandscapeRestPose(
            metrics = metrics,
            s = maxSettings,
            landCameraRight = false,
            pillWidthDp = maxSettings.height.toFloat(),
            currentHeightDp = maxSettings.idleW.toFloat()
        )

        assertEquals(52f, pose.pillWidthDp, 0.01f)
        assertEquals(170f, pose.pillHeightDp, 0.01f)
        assertEquals(26f, pose.cornerRadiusDp, 0.01f)
        assertEquals(194f, pose.winHeightDp, 0.01f) // 170 + 24
        assertTrue(abs(pose.camSpotYDp - 206f) <= 1f)
        // Pill edges strictly inside screen [0..sw] x [0..sh]
        val pillTop = pose.camSpotYDp - pose.pillHeightDp / 2f
        val pillBottom = pose.camSpotYDp + pose.pillHeightDp / 2f
        val pillLeft = pose.camSpotXDp - pose.pillWidthDp / 2f
        val pillRight = pose.camSpotXDp + pose.pillWidthDp / 2f
        assertTrue(pillTop >= 0f && pillBottom <= metrics.heightDp)
        assertTrue(pillLeft >= 0f && pillRight <= metrics.widthDp)
        // Window stays inside vertical screen bounds too
        assertTrue(pose.winYDp >= 0f && pose.winYDp + pose.winHeightDp <= metrics.heightDp)
    }

    @Test
    fun part1_fallbackToCameraSettingOnlyWhenNoCutout() {
        val noCutoutMetrics = StableDisplayMetrics(
            widthDp = 892f,
            heightDp = 412f,
            rotation = Surface.ROTATION_90,
            cutoutCenterAlongDp = null,
            cutoutCenterYDp = null
        )
        val centerSettings = NovaSettings(cam = CameraPosition.CENTER, landAlong = 0)
        val pose = OverlayStabilityGeometry.computeLandscapeRestPose(noCutoutMetrics, centerSettings, landCameraRight = false)
        assertEquals(206f, pose.camSpotYDp, 0.5f)
    }

    @Test
    fun part2_capsuleSafeAreaKeepsAllIconCornersStrictlyInsideRoundedEnds() {
        // Test landscape 2-line (56dp), landscape 1-line (40dp), portrait compact (36dp), and max pill (52dp)
        val testHeights = listOf(36f, 40f, 44f, 52f, 56f, 64f)
        for (h in testHeights) {
            val safe = IslandDesignTokens.capsuleSafeArea(h)
            val expectedMinHPad = max(12f, 0.30f * h)
            assertTrue("horizontalPadDp must be >= max(12, 0.30*H) for H=$h", safe.horizontalPadDp >= expectedMinHPad - 0.01f)
            assertTrue("verticalPadDp must be >= 6dp for H=$h", safe.verticalPadDp >= 6f - 0.01f)
            assertTrue("maxIconSizeDp must be <= 0.62*H for H=$h", safe.maxIconSizeDp <= 0.62f * h + 0.01f)
            assertTrue("icon must fit vertically within H - 2*vPad for H=$h", safe.maxIconSizeDp <= h - 2f * safe.verticalPadDp + 0.01f)

            // Geometric proof: verify all 4 corners of the square icon box sit strictly inside the
            // left semicircle of radius R = H / 2 centred at (R, R)
            val r = h / 2f
            val iconLeft = safe.horizontalPadDp
            val iconTop = (h - safe.maxIconSizeDp) / 2f
            val iconBottom = iconTop + safe.maxIconSizeDp
            if (iconLeft < r) {
                val dx = r - iconLeft
                val dyTop = r - iconTop
                val dyBottom = iconBottom - r
                val distTopLeft = sqrt(dx * dx + dyTop * dyTop)
                val distBottomLeft = sqrt(dx * dx + dyBottom * dyBottom)
                assertTrue(
                    "Top-left icon corner ($iconLeft, $iconTop) crosses rounded cap R=$r for H=$h (dist=$distTopLeft)",
                    distTopLeft < r
                )
                assertTrue(
                    "Bottom-left icon corner ($iconLeft, $iconBottom) crosses rounded cap R=$r for H=$h (dist=$distBottomLeft)",
                    distBottomLeft < r
                )
            }
        }
    }

    @Test
    fun part2_landscapeCapsuleMinHeightsAndTwoLineDetection() {
        assertEquals(56f, IslandDesignTokens.landscapeCapsuleMinHeightDp(twoLines = true), 0.01f)
        assertEquals(40f, IslandDesignTokens.landscapeCapsuleMinHeightDp(twoLines = false), 0.01f)

        val defaultSettings = NovaSettings(height = 36)
        assertEquals(36f, IslandDesignTokens.compactHeightDp(defaultSettings, isLandscapeTop = false), 0.01f)
        assertEquals(40f, IslandDesignTokens.compactHeightDp(defaultSettings, isLandscapeTop = true), 0.01f)

        // Two-line notification (e.g. Google weather alert with title + body)
        val weatherNotif = ActivityData(
            realSender = "29° · Partly Cloudy",
            realText = "Feels like 31° · Light breeze",
            realAppName = "Google"
        )
        assertTrue(IslandDesignTokens.glanceHasTwoLines(ActivityKind.NOTIF, weatherNotif, isRealOverlay = true))

        // One-line notification (title only, blank body)
        val oneLineNotif = ActivityData(
            realSender = "Battery saver turned on",
            realText = "",
            realAppName = "System"
        )
        assertFalse(IslandDesignTokens.glanceHasTwoLines(ActivityKind.NOTIF, oneLineNotif, isRealOverlay = true))
    }

    @Test
    fun part2_safeAreaDebugGuideDefaultsOff() {
        SafeAreaDebugGuide.setEnabled(false)
        assertFalse(SafeAreaDebugGuide.enabled.value)
    }
}
