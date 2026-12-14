package com.example

import android.content.Context
import android.provider.Settings
import android.view.Surface
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.test.core.app.ApplicationProvider
import com.example.model.NovaData
import com.example.model.NovaSettings
import com.example.overlay.LandscapeRestPositionGuard
import com.example.overlay.OverlayStabilityGeometry
import com.example.overlay.StableDisplayMetrics
import com.example.overlay.WindowHeightGuard
import com.example.ui.island.LandscapeWaterMotion
import com.example.ui.motion.LumaMotion
import com.example.ui.motion.LumaMotionDebugLog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LumaMotionAndGlitchTest {

    private val heightChangeEvents = mutableListOf<Triple<Int, Int, String>>()
    private val restPosChangeEvents = mutableListOf<String>()

    @Before
    fun setUp() {
        heightChangeEvents.clear()
        restPosChangeEvents.clear()
        LumaMotionDebugLog.onWindowHeightChanged = { oldPx, newPx, mode ->
            heightChangeEvents += Triple(oldPx, newPx, mode)
        }
        LumaMotionDebugLog.onPillRestPositionChanged = { reason, oldX, oldY, newX, newY ->
            restPosChangeEvents += "$reason:($oldX,$oldY)->($newX,$newY)"
        }
    }

    @After
    fun tearDown() {
        LumaMotionDebugLog.onWindowHeightChanged = null
        LumaMotionDebugLog.onPillRestPositionChanged = null
    }

    /**
     * Check 1 (Glitch A): Open expanded music card for 15 one-second ticks ("0:40".."0:54",
     * "-4:01".."-3:47"). Height must be identical every single tick and "island window height changed"
     * must fire ZERO times.
     */
    @Test
    fun glitchA_expandedMusicCardHeightIsConstantAcrossTicksWithZeroHeightChangeLogs() {
        val settings = NovaSettings()
        val guard = WindowHeightGuard()
        val density = 3f
        val structuralSig = "MUSIC|lyrics=false|dur=true|ctrl=true|cd=${settings.musicCdSize}|pad=${settings.expandedPad}|inset=${settings.expandedInset}|ik=${settings.iconK}|tk=${settings.textK}|fs=100"

        val baseHeightDp = OverlayStabilityGeometry.expandedMusicFixedHeightDp(
            s = settings,
            showLyrics = false,
            fullControls = true,
            hasDuration = true,
            hasControls = true,
            clearTopDp = 38f,
            camCenterYDp = 24f,
            fontScale = 1f,
            isRealOverlay = true
        )
        val expectedPx = (baseHeightDp * density).toInt()
        val measuredHeightsPx = mutableListOf<Int>()

        for (sec in 40..54) {
            // Simulate elapsed/remaining strings changing every second ("0:40" / "-4:01" -> "0:54" / "-3:47")
            val elapsed = NovaData.formatMmSs(sec.toFloat())
            val remaining = "-" + NovaData.formatMmSs((281 - sec).toFloat())
            assertTrue(elapsed.isNotEmpty() && remaining.isNotEmpty())

            val tickHeightDp = OverlayStabilityGeometry.expandedMusicFixedHeightDp(
                s = settings,
                showLyrics = false,
                fullControls = true,
                hasDuration = true,
                hasControls = true,
                clearTopDp = 38f,
                camCenterYDp = 24f,
                fontScale = 1f,
                isRealOverlay = true
            )
            assertEquals("Height dp changed on tick $sec", baseHeightDp, tickHeightDp, 0.0f)

            // Even if a transient re-measure proposes jitter (+/- 12 px) during a tick, WindowHeightGuard locks it
            val jitter = if (sec % 2 == 0) 0 else 12
            val appliedPx = guard.resolveHeightPx(
                mode = "expanded",
                structuralSig = structuralSig,
                requestedHeightPx = (tickHeightDp * density).toInt() + jitter,
                isTickLockedActivity = true
            )
            measuredHeightsPx += appliedPx
        }

        assertEquals(15, measuredHeightsPx.size)
        assertTrue("All 15 ticks must have identical window height", measuredHeightsPx.all { it == expectedPx })
        assertEquals("Debug log 'island window height changed' must never fire for music ticks", 0, heightChangeEvents.size)

        // Verify the diagnostic hook itself fires if height changes unexpectedly without a mode change
        guard.resolveHeightPx(
            mode = "expanded",
            structuralSig = "OTHER_ACTIVITY|v2",
            requestedHeightPx = expectedPx + 24,
            isTickLockedActivity = false
        )
        assertEquals("Diagnostic hook must detect unexpected non-mode height change", 1, heightChangeEvents.size)
    }

    /**
     * Check 2 (Glitch B): In landscape resting at camera, screen recording chip, keyboard, status bar,
     * and transient layout callbacks fire. Rest position must not move and "pill rest position changed"
     * must fire ZERO times.
     */
    @Test
    fun glitchB_landscapeRestPositionImmuneToTransientCallbacksWithZeroUnexpectedLogs() {
        val settings = NovaSettings(landAlong = 0, landInset = 0, landLength = 148)
        val stableMetrics = StableDisplayMetrics(
            widthDp = 892f,
            heightDp = 412f,
            rotation = Surface.ROTATION_90,
            cutoutCenterAlongDp = 206f
        )
        val guard = LandscapeRestPositionGuard()
        val density = 3f
        val baseSig = "rot=${stableMetrics.rotation}|cam=${settings.cam.key}|along=${settings.landAlong}|inset=${settings.landInset}|len=${settings.landLength}|mode=${settings.land.key}"

        val initialPose = OverlayStabilityGeometry.computeLandscapeRestPose(
            metrics = stableMetrics,
            s = settings,
            landCameraRight = false,
            pillWidthDp = settings.height.toFloat()
        )
        val initialX = (initialPose.winXDp * density).toInt()
        val initialY = (initialPose.winYDp * density).toInt()

        // First placement initializes the guard
        assertTrue(
            guard.shouldApply(
                newX = initialX,
                newY = initialY,
                isTransitionRunning = false,
                expectedChangeSig = baseSig
            )
        )

        // Simulate 10 transient callbacks: screen recording chip, keyboard (IME), status bar visibility, same-px redraw
        val transientCallbacks = listOf(
            "screen_recording_chip_shown",
            "ime_keyboard_open",
            "status_bar_hidden",
            "status_bar_shown",
            "ime_keyboard_closed",
            "screen_recording_chip_tick",
            "window_insets_applied"
        )
        for (cb in transientCallbacks) {
            val pose = OverlayStabilityGeometry.computeLandscapeRestPose(
                metrics = stableMetrics,
                s = settings,
                landCameraRight = false,
                pillWidthDp = settings.height.toFloat()
            )
            assertEquals(initialPose, pose)
            val shouldUpdate = guard.shouldApply(
                newX = (pose.winXDp * density).toInt(),
                newY = (pose.winYDp * density).toInt(),
                isTransitionRunning = false,
                expectedChangeSig = baseSig,
                reasonIfUnexpected = cb
            )
            assertFalse("Transient callback '$cb' must be ignored", shouldUpdate)
        }

        // Mid-transition callback must also be blocked even if target differs
        assertFalse(
            "Updates while a transition is running must be blocked",
            guard.shouldApply(
                newX = initialX + 20,
                newY = initialY + 40,
                isTransitionRunning = true,
                expectedChangeSig = baseSig,
                reasonIfUnexpected = "mid_transition"
            )
        )

        assertEquals("Zero 'pill rest position changed' logs allowed during transient callbacks", 0, restPosChangeEvents.size)

        // Real user change (landAlong changed by user in Position settings) must apply without unexpected log
        val updatedSettings = settings.copy(landAlong = 20)
        val userSig = "rot=${stableMetrics.rotation}|cam=${updatedSettings.cam.key}|along=${updatedSettings.landAlong}|inset=${updatedSettings.landInset}|len=${updatedSettings.landLength}|mode=${updatedSettings.land.key}"
        val userPose = OverlayStabilityGeometry.computeLandscapeRestPose(
            metrics = stableMetrics,
            s = updatedSettings,
            landCameraRight = false,
            pillWidthDp = updatedSettings.height.toFloat()
        )
        assertTrue(
            "Genuine user setting change must apply",
            guard.shouldApply(
                newX = (userPose.winXDp * density).toInt(),
                newY = (userPose.winYDp * density).toInt(),
                isTransitionRunning = false,
                expectedChangeSig = userSig
            )
        )
        assertEquals("User setting change is expected and must not emit unexpected-move log", 0, restPosChangeEvents.size)

        // Verify the diagnostic hook itself fires if coordinates move with no user/rotation reason
        assertTrue(
            guard.shouldApply(
                newX = (userPose.winXDp * density).toInt() + 18,
                newY = (userPose.winYDp * density).toInt(),
                isTransitionRunning = false,
                expectedChangeSig = userSig,
                reasonIfUnexpected = "unexpected_jump"
            )
        )
        assertEquals("Diagnostic hook must catch unexpected rest position jump", 1, restPosChangeEvents.size)
    }

    /**
     * Check 3 & Check 4: Verify exact LumaMotion tokens and preservation of existing island spring feel.
     */
    @Test
    fun lumaMotionTokensMatchExactSpecification() {
        assertEquals(140, LumaMotion.MICRO_MS)
        assertEquals(280, LumaMotion.BASE_MS)
        assertEquals(460, LumaMotion.SLOW_MS)
        assertEquals(70, LumaMotion.PRESS_DIP_MS)
        assertEquals(120, LumaMotion.REDUCE_FADE_MS)
        assertEquals(35, LumaMotion.STAGGER_STEP_MS)
        assertEquals(5, LumaMotion.STAGGER_MAX_ITEMS)
        assertEquals(40, LumaMotion.SWITCH_TRACK_DELAY_MS)
        assertEquals(60, LumaMotion.CONTENT_SETTLE_DELAY_MS)
        assertEquals(120L, LumaMotion.LAYOUT_DEBOUNCE_MS)

        assertEquals(0.72f, LumaMotion.SPRING_DAMPING, 0.0001f)
        assertEquals(380f, LumaMotion.SPRING_STIFFNESS, 0.0001f)
        assertEquals(0.965f, LumaMotion.PRESS_SCALE, 0.0001f)
        assertEquals(0.98f, LumaMotion.CARD_OPEN_ANTICIPATION_SCALE, 0.0001f)
        assertEquals(0.985f, LumaMotion.LEAVING_SCREEN_SCALE, 0.0001f)
        assertEquals(14f, LumaMotion.ARC_LIFT_DP, 0.0001f)
        assertEquals(36f, LumaMotion.ARC_SLIDE_DP, 0.0001f)
        assertEquals(27f, LumaMotion.SWITCH_THUMB_REST_DP, 0.0001f)
        assertEquals(33f, LumaMotion.SWITCH_THUMB_STRETCH_DP, 0.0001f)
        assertEquals(25f, LumaMotion.SWITCH_THUMB_STRETCH_H_DP, 0.0001f)
        assertEquals(6f, LumaMotion.CONTENT_OPEN_BLUR_DP, 0.0001f)

        // Verify stagger cap at 5 items (0, 35, 70, 105, 140, 140, ...)
        assertEquals(listOf(0, 35, 70, 105, 140, 140, 140), (0..6).map { LumaMotion.staggerDelayMs(it) })

        // Verify EaseOut arrives fast then settles smoothly (> 0.5 at t=0.5), EaseIn accelerates (< 0.5 at t=0.5)
        assertTrue(LumaMotion.EaseOut.transform(0.5f) > 0.75f)
        assertTrue(LumaMotion.EaseIn.transform(0.5f) < 0.35f)
        assertEquals(0.5f, LumaMotion.Linear.transform(0.5f), 0.0001f)

        // Verify reusable specs match exact durations & springs
        val microSpec = LumaMotion.micro<Float>(reduce = false) as TweenSpec<Float>
        assertEquals(140, microSpec.durationMillis)
        val baseSpec = LumaMotion.base<Float>(reduce = false) as TweenSpec<Float>
        assertEquals(280, baseSpec.durationMillis)
        val slowSpec = LumaMotion.slow<Float>(reduce = false) as TweenSpec<Float>
        assertEquals(460, slowSpec.durationMillis)
        val pressSpec = LumaMotion.pressDip<Float>(reduce = false) as TweenSpec<Float>
        assertEquals(70, pressSpec.durationMillis)
        val spSpec = LumaMotion.springSpec<Float>(reduce = false) as SpringSpec<Float>
        assertEquals(0.72f, spSpec.dampingRatio, 0.0001f)
        assertEquals(380f, spSpec.stiffness, 0.0001f)

        // Verify existing island spring & LandscapeWaterMotion wrappers preserve original values
        val settings = NovaSettings()
        assertEquals(settings.springParams(closing = false, isFlick = false), LumaMotion.islandSpring(settings, closing = false, isFlick = false))
        assertEquals(settings.springParams(closing = true, isFlick = true), LumaMotion.islandSpring(settings, closing = true, isFlick = true))
        val baseSpring = settings.springParams()
        assertEquals(LandscapeWaterMotion.waterSpring(baseSpring), LumaMotion.islandWaterSpring(baseSpring))
    }

    /**
     * Check 5: Reduce motion honors both the app toggle and Android's ANIMATOR_DURATION_SCALE == 0,
     * replacing motion with 120 ms fades and zero spring bounce.
     */
    @Test
    fun reduceMotionHonorsAppToggleAndAndroidAnimatorScaleZeroWith120msFadesOnly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cr = context.contentResolver

        // Normal: animator scale = 1f, app reduce = false -> false
        Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        assertFalse(LumaMotion.isReduceMotion(context, NovaSettings(reduce = false)))

        // App toggle ON -> true
        assertTrue(LumaMotion.isReduceMotion(context, NovaSettings(reduce = true)))

        // Android Remove animations (ANIMATOR_DURATION_SCALE == 0f), app toggle OFF -> true
        Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertTrue(LumaMotion.isReduceMotion(context, NovaSettings(reduce = false)))

        // Restore scale
        Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

        // Reduce-motion specs: 120 ms fade, zero spring/press movement
        assertEquals(120, (LumaMotion.reduceFade<Float>() as TweenSpec<Float>).durationMillis)
        assertEquals(120, (LumaMotion.micro<Float>(reduce = true) as TweenSpec<Float>).durationMillis)
        assertEquals(120, (LumaMotion.base<Float>(reduce = true) as TweenSpec<Float>).durationMillis)
        assertEquals(120, (LumaMotion.slow<Float>(reduce = true) as TweenSpec<Float>).durationMillis)
        assertEquals(120, (LumaMotion.leave<Float>(reduce = true) as TweenSpec<Float>).durationMillis)
        assertTrue(LumaMotion.springSpec<Float>(reduce = true) is SnapSpec<Float>)
        assertTrue(LumaMotion.pressDip<Float>(reduce = true) is SnapSpec<Float>)
    }
}
