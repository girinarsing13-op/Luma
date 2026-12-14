package com.example.overlay

import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.model.ActivityKind
import com.example.model.CameraPosition
import com.example.model.IslandBgStyle
import com.example.model.IslandBorderStyle
import com.example.model.IslandGlowStyle
import com.example.model.LandscapeMode
import com.example.model.NovaSettings
import com.example.model.SpringParams
import com.example.state.ActivityData
import com.example.state.IslandMode
import com.example.state.hasMediumView
import com.example.ui.components.LocalReduceMotion
import com.example.ui.island.BubbleContent
import com.example.ui.island.CompactIslandContent
import com.example.ui.island.ExpandedIslandContent
import com.example.ui.island.GlanceIslandContent
import com.example.ui.island.IslandDesignTokens
import com.example.ui.island.LandscapeWaterMotion
import com.example.ui.island.MediumIslandContent
import com.example.ui.island.PinnedNavRouteCard
import com.example.ui.motion.LumaMotion
import com.example.ui.theme.NovaTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign

private fun fluidRubberBand(deltaDp: Float, limitDp: Float): Float {
    if (deltaDp == 0f || limitDp <= 0f) return 0f
    return sign(deltaDp) * limitDp * (1f - exp(-abs(deltaDp) / limitDp))
}

private fun fluidProject(deltaDp: Float, velocityDpPerSec: Float): Float =
    deltaDp + (velocityDpPerSec * 0.14f).coerceIn(-240f, 240f)

private const val MAIN_PAD_H_DP = OverlayStabilityGeometry.MAIN_PAD_H_DP
private const val MAIN_PAD_TOP_DP = 4f
private const val MAIN_PAD_BOTTOM_DP = 20f
private const val SIDE_CIRCLE_PAD_DP = 8f
private const val SHRINK_SETTLE_DELAY_MS = 60L

private fun applyNoMoveAnimation(lp: WindowManager.LayoutParams) {
    lp.windowAnimations = 0
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        lp.setCanPlayMoveAnimation(false)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        lp.fitInsetsTypes = 0
    }
}

private fun evenPx(dp: Float, density: Float): Int {
    val px = (dp * density).roundToInt().coerceAtLeast(2)
    return if (px % 2 == 1) px + 1 else px
}

private fun camOffsetFromCenterDp(sw: Float, cam: CameraPosition, offX: Int): Float = when (cam) {
    CameraPosition.CENTER -> offX.toFloat()
    CameraPosition.LEFT -> (34f - sw / 2f + offX).coerceIn(-(sw / 2f - 24f), sw / 2f - 24f)
    CameraPosition.RIGHT -> (sw / 2f - 34f + offX).coerceIn(-(sw / 2f - 24f), sw / 2f - 24f)
}

private fun camX(sw: Float, cam: CameraPosition): Float = when (cam) {
    CameraPosition.CENTER -> sw / 2f
    CameraPosition.LEFT -> 34f
    CameraPosition.RIGHT -> sw - 34f
}

private class OverlayLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun onAttach() {
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun onDetach() {
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        store.clear()
    }
}

private class OverlayRootLayout(
    context: Context,
    private val onOutsideTouch: () -> Unit
) : FrameLayout(context) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_OUTSIDE) {
            onOutsideTouch()
            return false
        }
        return super.dispatchTouchEvent(ev)
    }
}

private data class MainWindowSpec(
    val gravity: Int,
    val xDp: Float,
    val yDp: Float,
    val widthDp: Float,
    val heightDp: Float,
    val touchable: Boolean,
    val watchOutside: Boolean,
    val focusable: Boolean,
    val modeName: String = "IDLE",
    val structuralSig: String = "",
    val isTickLocked: Boolean = false,
    val isLandscapeRest: Boolean = false,
    val restExpectedChangeSig: String = ""
)

private data class SideCircleSpec(
    val kind: ActivityKind,
    val data: ActivityData,
    val settings: NovaSettings,
    val offsetXDp: Float,
    val topDp: Float,
    val sizeDp: Float,
    val bgColor: Color,
    val borderColor: Color,
    val touchable: Boolean,
    val reduce: Boolean,
    val onTap: () -> Unit,
    val onLongPress: () -> Unit
)

private data class OverlayContentSnap(
    val sig: String,
    val mode: IslandMode,
    val kind: ActivityKind,
    val data: ActivityData,
    val isMedium: Boolean,
    val narrow: Boolean,
    val leadingOnly: Boolean,
    val targetW: Float,
    val targetH: Float = 0f,
    val vertical: Boolean = false,
    val verticalLengthDp: Float = 0f,
    val navPinned: Boolean = false
)

/**
 * Plain mutable frame-state holder updated inside `withFrameNanos`.
 * [version] is read ONLY in layout, offset, graphicsLayer, and draw phases so animating
 * springs produce ZERO recompositions per frame for island content composables.
 */
private class RealOverlayFrameState {
    val version = mutableIntStateOf(0)
    var initialized: Boolean = false
    var curW: Float = 126f
    var curH: Float = 36f
    var curTopPad: Float = 0f
    var curR: Float = 18f
    var curO: Float = 1f
    var curPressScale: Float = 1f
    var curCx: Float = 0f
    var curCy: Float = 0f
    var dx: Float = 0f
    var inAlpha: Float = 1f
    var outAlpha: Float = 0f
    var inScale: Float = 1f
    var outScale: Float = 1f
    var slideOffsetDp: Float = 0f
}

private class OverlaySpring(initial: Float) {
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

private class RealIslandSprings(initialTopPad: Float, initialW: Float, initialH: Float) {
    val w = OverlaySpring(initialW)
    val h = OverlaySpring(initialH)
    val topPad = OverlaySpring(initialTopPad)
    val r = OverlaySpring(min(24f, initialH / 2f))
    val o = OverlaySpring(1f)
    // Landscape water motion screen-space centre springs (unused in portrait)
    val cx = OverlaySpring(0f)
    val cy = OverlaySpring(0f)
    // Gesture-only drag/flick elasticity and instant press-scale feedback
    val dx = OverlaySpring(0f)
    val dy = OverlaySpring(0f)
    val pressScale = OverlaySpring(1f)

    fun snapAll() {
        w.snap()
        h.snap()
        topPad.snap()
        r.snap()
        o.snap()
        cx.snap()
        cy.snap()
        dx.snap()
        dy.snap()
        pressScale.snap()
    }

    fun allSettled(checkCenter: Boolean = false): Boolean =
        w.isSettled() && h.isSettled() && topPad.isSettled() && r.isSettled() &&
            o.isSettled() && dx.isSettled() && dy.isSettled() &&
            (!checkCenter || (cx.isSettled() && cy.isSettled())) &&
            abs(pressScale.t - pressScale.x) < 0.004f && abs(pressScale.v) < 0.05f
}

private class SideCircleWindow(
    private val context: Context,
    private val windowManager: WindowManager,
    private val mainHandler: Handler,
    private val sideLabel: String,
    private val isAccessibilityOverlay: Boolean
) {
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var rootView: FrameLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isAttached = false
    private val specFlow = MutableStateFlow<SideCircleSpec?>(null)
    private var pendingDetach: Runnable? = null

    fun update(spec: SideCircleSpec?) {
        val run = {
            if (spec == null) {
                hideAndScheduleDetach()
            } else {
                showOrUpdate(spec)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            run()
        } else {
            mainHandler.post(run)
        }
    }

    private fun showOrUpdate(spec: SideCircleSpec) {
        if (!isAccessibilityOverlay && !NovaPermissions.isOverlayGranted(context)) {
            detachImmediate()
            return
        }
        pendingDetach?.let { mainHandler.removeCallbacks(it) }
        pendingDetach = null

        specFlow.value = spec

        val density = context.resources.displayMetrics.density
        val winSizeDp = max(48f, spec.sizeDp + SIDE_CIRCLE_PAD_DP * 2f)
        val winSizePx = evenPx(winSizeDp, density)
        val newX = (spec.offsetXDp * density).roundToInt()
        val padTopDp = (winSizeDp - spec.sizeDp) / 2f
        val newY = ((spec.topDp - padTopDp) * density).roundToInt()

        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (!spec.touchable) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }

        if (!isAttached) {
            val windowType = if (isAccessibilityOverlay) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
            }
            val owner = OverlayLifecycleOwner()
            val root = FrameLayout(context).apply {
                fitsSystemWindows = false
            }
            val cv = ComposeView(context).apply {
                fitsSystemWindows = false
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    NovaTheme {
                        SideCircleWindowContent(specFlow = specFlow, sideLabel = sideLabel)
                    }
                }
            }
            root.addView(
                cv,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
            root.setViewTreeLifecycleOwner(owner)
            root.setViewTreeViewModelStoreOwner(owner)
            root.setViewTreeSavedStateRegistryOwner(owner)

            val params = WindowManager.LayoutParams(
                winSizePx,
                winSizePx,
                windowType,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = newX
                y = newY
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                applyNoMoveAnimation(this)
            }
            try {
                owner.onAttach()
                windowManager.addView(root, params)
                lifecycleOwner = owner
                rootView = root
                layoutParams = params
                isAttached = true
            } catch (_: Throwable) {
                owner.onDetach()
            }
        } else {
            val root = rootView ?: return
            val lp = layoutParams ?: return
            val changed = lp.x != newX || lp.y != newY || lp.width != winSizePx ||
                lp.height != winSizePx || lp.flags != flags
            if (!changed) return
            lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            lp.x = newX
            lp.y = newY
            lp.width = winSizePx
            lp.height = winSizePx
            lp.flags = flags
            applyNoMoveAnimation(lp)
            try {
                if (root.isAttachedToWindow) {
                    windowManager.updateViewLayout(root, lp)
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun hideAndScheduleDetach() {
        val reduce = specFlow.value?.reduce == true
        specFlow.value = null
        if (!isAttached) return
        // Immediately stop intercepting touches while fading out
        val root = rootView
        val lp = layoutParams
        if (root != null && lp != null && (lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) == 0) {
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            applyNoMoveAnimation(lp)
            try {
                if (root.isAttachedToWindow) {
                    windowManager.updateViewLayout(root, lp)
                }
            } catch (_: Throwable) {
            }
        }
        if (reduce) {
            detachImmediate()
            return
        }
        if (pendingDetach == null) {
            val task = Runnable {
                pendingDetach = null
                if (specFlow.value == null) {
                    detachImmediate()
                }
            }
            pendingDetach = task
            mainHandler.postDelayed(task, 180L)
        }
    }

    fun detachImmediate() {
        pendingDetach?.let { mainHandler.removeCallbacks(it) }
        pendingDetach = null
        specFlow.value = null
        if (!isAttached) return
        isAttached = false
        val root = rootView
        val owner = lifecycleOwner
        rootView = null
        lifecycleOwner = null
        layoutParams = null
        try {
            if (root != null && root.isAttachedToWindow) {
                windowManager.removeViewImmediate(root)
            }
        } catch (_: Throwable) {
            try {
                if (root != null) windowManager.removeView(root)
            } catch (_: Throwable) {
            }
        }
        try {
            owner?.onDetach()
        } catch (_: Throwable) {
        }
    }
}

@Composable
private fun SideCircleWindowContent(
    specFlow: MutableStateFlow<SideCircleSpec?>,
    sideLabel: String
) {
    val liveSpec by specFlow.collectAsState()
    var lastSpec by remember { mutableStateOf<SideCircleSpec?>(null) }
    if (liveSpec != null) {
        lastSpec = liveSpec
    }
    val shown = liveSpec != null
    val spec = lastSpec ?: return
    var pressed by remember { mutableStateOf(false) }
    val animAlphaState = animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = if (shown) LumaMotion.micro(spec.reduce) else LumaMotion.leave(reduce = spec.reduce),
        label = "side_circle_alpha_$sideLabel"
    )
    val animScaleState = animateFloatAsState(
        targetValue = when {
            spec.reduce -> 1f
            !shown -> 0.78f
            pressed -> LumaMotion.PRESS_SCALE
            else -> 1f
        },
        animationSpec = if (pressed) LumaMotion.pressDip(spec.reduce) else LumaMotion.springSpec(spec.reduce),
        label = "side_circle_scale_$sideLabel"
    )
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val tapRef by rememberUpdatedState(spec.onTap)
    val longRef by rememberUpdatedState(spec.onLongPress)
    val specRef by rememberUpdatedState(spec)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .semantics {
                role = Role.Button
                contentDescription = "LUMA $sideLabel activity, ${spec.kind.label}"
                customActions = listOf(
                    CustomAccessibilityAction("Switch to ${spec.kind.label}") {
                        tapRef()
                        true
                    },
                    CustomAccessibilityAction("Expand ${spec.kind.label}") {
                        longRef()
                        true
                    }
                )
            }
            .then(
                if (shown && spec.touchable) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            pressed = true
                            IslandMotionAndHaptics.trigger(context, specRef.settings, IslandHapticEvent.PRESS)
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
                .size(spec.sizeDp.dp)
                .graphicsLayer {
                    val a = animAlphaState.value
                    val sc = animScaleState.value
                    alpha = a
                    scaleX = sc
                    scaleY = sc
                    compositingStrategy = CompositingStrategy.Auto
                }
                .shadow(6.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(CircleShape)
                .background(spec.bgColor)
                .border(1.dp, spec.borderColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            BubbleContent(spec.kind, spec.data, spec.settings, isRealOverlay = true, bubbleSizeDp = spec.sizeDp.dp)
        }
    }
}

class OverlayWindowController(
    private val context: Context,
    private val isAccessibilityOverlay: Boolean = false
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var rootView: OverlayRootLayout? = null
    private var composeView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private val stableMetrics = MutableStateFlow(readStableMetrics())
    private val appliedWinOriginDp = MutableStateFlow(0f to 0f)
    private val windowHeightGuard = WindowHeightGuard()
    private val landscapeRestGuard = LandscapeRestPositionGuard()
    @Volatile
    private var isTransitionRunning: Boolean = false
    private var pendingConfigDebounce: Runnable? = null
    private var displayListenerRegistered: Boolean = false

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != Display.DEFAULT_DISPLAY || !isAttached) return
            scheduleMetricsRefresh(explicitLandscape = null)
        }
    }

    private val rightCircleWindow = SideCircleWindow(
        context = context,
        windowManager = windowManager,
        mainHandler = mainHandler,
        sideLabel = "right",
        isAccessibilityOverlay = isAccessibilityOverlay
    )
    private val leftCircleWindow = SideCircleWindow(
        context = context,
        windowManager = windowManager,
        mainHandler = mainHandler,
        sideLabel = "left",
        isAccessibilityOverlay = isAccessibilityOverlay
    )

    private var appliedWidthPx: Int = 0
    private var appliedHeightPx: Int = 0
    private var appliedX: Int = 0
    private var appliedY: Int = 0
    private var appliedGravity: Int = Gravity.TOP or Gravity.CENTER_HORIZONTAL
    private var lastFocusable: Boolean = false
    private var pendingShrinkRunnable: Runnable? = null

    var isAttached: Boolean = false
        private set

    fun attach(): Boolean {
        if (isAttached) return true
        if (!isAccessibilityOverlay && !NovaPermissions.isOverlayGranted(context)) {
            return false
        }
        windowHeightGuard.reset()
        landscapeRestGuard.reset()
        val m = readStableMetrics()
        stableMetrics.value = m
        val sw = m.widthDp
        val sh = m.heightDp
        LiveIslandEngine.setLandscape(context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)

        val s = LiveIslandEngine.state.value.settings
        val density = context.resources.displayMetrics.density
        val initW = (s.idleW.toFloat().coerceAtLeast(60f) + MAIN_PAD_H_DP * 2f).coerceAtMost(sw)
        val margin = s.offY.toFloat().coerceIn(6f, 14f)
        val baseTop = min(s.offY.toFloat(), margin)
        val winTop = if (s.offY < 0) baseTop - MAIN_PAD_TOP_DP else (baseTop - MAIN_PAD_TOP_DP).coerceAtLeast(0f)
        val topInWin = (s.offY.toFloat() - winTop).coerceAtLeast(0f)
        val initH = (topInWin + s.height.toFloat().coerceAtLeast(24f) + MAIN_PAD_BOTTOM_DP).coerceAtMost(sh)

        val initWidthPx = evenPx(initW, density)
        val initHeightPx = (initH * density).roundToInt().coerceAtLeast(2)
        val initX = (camOffsetFromCenterDp(sw, s.cam, s.offX) * density).roundToInt()
        val initY = (winTop * density).roundToInt()

        val owner = OverlayLifecycleOwner()
        val root = OverlayRootLayout(context) {
            LiveIslandEngine.collapse()
        }.apply {
            fitsSystemWindows = false
        }
        val cv = ComposeView(context).apply {
            fitsSystemWindows = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                NovaTheme {
                    RealIslandOverlayComposable(
                        stableMetricsFlow = stableMetrics,
                        winOriginFlow = appliedWinOriginDp,
                        onSyncWindowBeforeAnim = { spec, immediateExact ->
                            syncWindowBeforeAnim(spec, immediateExact)
                        },
                        onScheduleShrinkAfterSettle = { spec ->
                            scheduleShrinkAfterSettle(spec)
                        },
                        onCancelPendingShrink = {
                            cancelPendingShrink()
                        },
                        onTransitionStateChanged = { running ->
                            isTransitionRunning = running
                        },
                        onUpdateSideCircles = { rightSpec, leftSpec ->
                            rightCircleWindow.update(rightSpec)
                            leftCircleWindow.update(leftSpec)
                        }
                    )
                }
            }
        }
        root.addView(
            cv,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeViewModelStoreOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)

        val windowType = if (isAccessibilityOverlay) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            initWidthPx,
            initHeightPx,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = initX
            y = initY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            applyNoMoveAnimation(this)
        }

        return try {
            owner.onAttach()
            windowManager.addView(root, params)
            lifecycleOwner = owner
            rootView = root
            composeView = cv
            layoutParams = params
            appliedWidthPx = initWidthPx
            appliedHeightPx = initHeightPx
            appliedX = initX
            appliedY = initY
            appliedGravity = params.gravity
            appliedWinOriginDp.value = computeWinOriginDp(params.gravity, initX, initY, initWidthPx)
            lastFocusable = false
            isAttached = true
            if (!displayListenerRegistered) {
                try {
                    displayManager?.registerDisplayListener(displayListener, mainHandler)
                    displayListenerRegistered = true
                } catch (_: Throwable) {
                }
            }
            true
        } catch (_: Throwable) {
            owner.onDetach()
            false
        }
    }

    fun onConfigurationChanged(newConfig: Configuration) {
        scheduleMetricsRefresh(
            explicitLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        )
    }

    private fun scheduleMetricsRefresh(explicitLandscape: Boolean?) {
        // Glitch B + Part 3 fix: event-driven DisplayListener + onConfigurationChanged (zero polling),
        // debounced (~120 ms) so transient insets/bars never shift the resting pill.
        pendingConfigDebounce?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingConfigDebounce = null
            val next = readStableMetrics()
            if (!next.approxEquals(stableMetrics.value)) {
                stableMetrics.value = next
            }
            val isLand = explicitLandscape ?: (next.widthDp > next.heightDp)
            if (LiveIslandEngine.state.value.isLandscape != isLand) {
                LiveIslandEngine.setLandscape(isLand)
            }
        }
        pendingConfigDebounce = task
        mainHandler.postDelayed(task, LumaMotion.LAYOUT_DEBOUNCE_MS)
    }

    fun detach() {
        pendingConfigDebounce?.let { mainHandler.removeCallbacks(it) }
        pendingConfigDebounce = null
        if (displayListenerRegistered) {
            try {
                displayManager?.unregisterDisplayListener(displayListener)
            } catch (_: Throwable) {
            }
            displayListenerRegistered = false
        }
        cancelPendingShrink()
        rightCircleWindow.detachImmediate()
        leftCircleWindow.detachImmediate()
        if (!isAttached) return
        isAttached = false
        val root = rootView
        val owner = lifecycleOwner
        rootView = null
        composeView = null
        lifecycleOwner = null
        layoutParams = null
        try {
            if (root != null && root.isAttachedToWindow) {
                windowManager.removeViewImmediate(root)
            }
        } catch (_: Throwable) {
            try {
                if (root != null) windowManager.removeView(root)
            } catch (_: Throwable) {
            }
        }
        try {
            owner?.onDetach()
        } catch (_: Throwable) {
        }
    }

    private fun cancelPendingShrink() {
        pendingShrinkRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingShrinkRunnable = null
    }

    /**
     * Called BEFORE animation starts:
     * - Always cancels any pending shrink.
     * - Enforces WindowHeightGuard (Glitch A: never resize height on a live tick) and
     *   LandscapeRestPositionGuard (Glitch B: >= 1 px threshold & never move rest position mid-transition).
     */
    private fun syncWindowBeforeAnim(spec: MainWindowSpec, immediateExact: Boolean) {
        if (!isAttached) return
        cancelPendingShrink()

        val density = context.resources.displayMetrics.density
        val targetW = evenPx(spec.widthDp, density)
        val rawTargetH = (spec.heightDp * density).roundToInt().coerceAtLeast(2)
        val targetH = windowHeightGuard.resolveHeightPx(
            mode = spec.modeName,
            structuralSig = spec.structuralSig,
            requestedHeightPx = rawTargetH,
            isTickLockedActivity = spec.isTickLocked
        )
        val targetX = (spec.xDp * density).roundToInt()
        val targetY = (spec.yDp * density).roundToInt()

        val finalW = if (immediateExact) targetW else max(appliedWidthPx, targetW)
        val finalH = if (immediateExact) targetH else max(appliedHeightPx, targetH)

        if (spec.isLandscapeRest && appliedGravity == spec.gravity &&
            finalW == appliedWidthPx && finalH == appliedHeightPx
        ) {
            if (!landscapeRestGuard.shouldApply(
                    newX = targetX,
                    newY = targetY,
                    isTransitionRunning = isTransitionRunning,
                    expectedChangeSig = spec.restExpectedChangeSig,
                    reasonIfUnexpected = "sync_before_anim"
                )
            ) {
                return
            }
        } else if (spec.isLandscapeRest) {
            landscapeRestGuard.shouldApply(
                newX = targetX,
                newY = targetY,
                isTransitionRunning = false,
                expectedChangeSig = spec.restExpectedChangeSig,
                reasonIfUnexpected = "sync_rest_entry"
            )
        }

        applyMainLayoutParams(
            gravity = spec.gravity,
            x = targetX,
            y = targetY,
            widthPx = finalW,
            heightPx = finalH,
            touchable = spec.touchable,
            watchOutside = spec.watchOutside,
            focusable = spec.focusable
        )
    }

    /**
     * Called ONLY AFTER all springs and cross-fade have settled.
     * Shrinks the window ONCE after a short cancellable delay.
     */
    private fun scheduleShrinkAfterSettle(spec: MainWindowSpec) {
        if (!isAttached) return
        val density = context.resources.displayMetrics.density
        val targetW = evenPx(spec.widthDp, density)
        val rawTargetH = (spec.heightDp * density).roundToInt().coerceAtLeast(2)
        val targetH = windowHeightGuard.resolveHeightPx(
            mode = spec.modeName,
            structuralSig = spec.structuralSig,
            requestedHeightPx = rawTargetH,
            isTickLockedActivity = spec.isTickLocked
        )
        val targetX = (spec.xDp * density).roundToInt()
        val targetY = (spec.yDp * density).roundToInt()

        if (targetW >= appliedWidthPx && targetH >= appliedHeightPx &&
            abs(targetX - appliedX) < 1 && abs(targetY - appliedY) < 1 && spec.gravity == appliedGravity
        ) {
            return
        }

        cancelPendingShrink()
        val task = Runnable {
            pendingShrinkRunnable = null
            if (!isAttached || isTransitionRunning) return@Runnable
            if (spec.isLandscapeRest) {
                landscapeRestGuard.shouldApply(
                    newX = targetX,
                    newY = targetY,
                    isTransitionRunning = false,
                    expectedChangeSig = spec.restExpectedChangeSig,
                    reasonIfUnexpected = "shrink_after_settle"
                )
            }
            applyMainLayoutParams(
                gravity = spec.gravity,
                x = targetX,
                y = targetY,
                widthPx = targetW,
                heightPx = targetH,
                touchable = spec.touchable,
                watchOutside = spec.watchOutside,
                focusable = spec.focusable
            )
        }
        pendingShrinkRunnable = task
        mainHandler.postDelayed(task, SHRINK_SETTLE_DELAY_MS)
    }

    private fun applyMainLayoutParams(
        gravity: Int,
        x: Int,
        y: Int,
        widthPx: Int,
        heightPx: Int,
        touchable: Boolean,
        watchOutside: Boolean,
        focusable: Boolean
    ) {
        if (!isAttached) return
        val root = rootView ?: return
        val lp = layoutParams ?: return
        if (!NovaPermissions.isOverlayGranted(context)) {
            detach()
            return
        }

        var flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        if (!focusable) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (!touchable) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        if (watchOutside && touchable) {
            flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        }

        val softInput = if (focusable) {
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        } else {
            WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
        }

        // Glitch B: ignore sub-pixel / identical LayoutParams updates
        val changed = lp.gravity != gravity || abs(lp.x - x) >= 1 || abs(lp.y - y) >= 1 ||
            lp.width != widthPx || lp.height != heightPx ||
            lp.flags != flags || lp.softInputMode != softInput
        if (!changed) return

        val wasFocusable = lastFocusable
        lastFocusable = focusable

        lp.gravity = gravity
        lp.x = x
        lp.y = y
        lp.width = widthPx
        lp.height = heightPx
        lp.flags = flags
        lp.softInputMode = softInput
        applyNoMoveAnimation(lp)

        appliedGravity = gravity
        appliedX = x
        appliedY = y
        appliedWidthPx = widthPx
        appliedHeightPx = heightPx
        val nextOrigin = computeWinOriginDp(gravity, x, y, widthPx)

        val commit = {
            try {
                if (isAttached && root.isAttachedToWindow) {
                    if (wasFocusable && !focusable) {
                        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                        imm?.hideSoftInputFromWindow(root.windowToken, 0)
                    }
                    applyNoMoveAnimation(lp)
                    windowManager.updateViewLayout(root, lp)
                    // Commit winOrigin together with updateViewLayout to eliminate 1-frame origin mismatch
                    appliedWinOriginDp.value = nextOrigin
                }
            } catch (_: Throwable) {
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            commit()
        } else {
            mainHandler.post(commit)
        }
    }

    private fun computeWinOriginDp(gravity: Int, xPx: Int, yPx: Int, widthPx: Int): Pair<Float, Float> {
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        val swPx = stableMetrics.value.widthDp * density
        val originXPx = when (gravity and Gravity.HORIZONTAL_GRAVITY_MASK) {
            Gravity.CENTER_HORIZONTAL -> (swPx - widthPx) / 2f + xPx
            Gravity.END, Gravity.RIGHT -> swPx - widthPx - xPx
            else -> xPx.toFloat()
        }
        return (originXPx / density) to (yPx / density)
    }

    private fun readStableMetrics(): StableDisplayMetrics =
        OverlayStabilityGeometry.readStableDisplayMetrics(context, windowManager)
}

private fun realCompactWidthDp(kind: ActivityKind?, sw: Float, s: NovaSettings): Float {
    val base = s.compactW.toFloat()
    val w = when (kind) {
        ActivityKind.LOCK -> min(s.idleW + 32f, base)
        ActivityKind.ONGOING,
        ActivityKind.VIDEOCALL,
        ActivityKind.CHARGING,
        ActivityKind.DELIVERY,
        ActivityKind.SCORE,
        ActivityKind.NAV -> if (s.compactW <= 160) min(base + 4f, 160f) else base + 12f
        else -> base
    }
    return min(w, sw - if (s.reflow) 124f else 24f)
}

private fun defaultOpenHeightDp(
    kind: ActivityKind?,
    mode: IslandMode,
    isMedium: Boolean,
    replying: Boolean
): Float {
    if (isMedium) {
        return when (kind) {
            ActivityKind.SOUND, ActivityKind.BLUETOOTH, ActivityKind.HEADPHONES, ActivityKind.NETWORK,
            ActivityKind.CAMERA, ActivityKind.MIC, ActivityKind.TORCH,
            ActivityKind.AIRPLANE, ActivityKind.WIFI, ActivityKind.NFC, ActivityKind.FOCUS,
            ActivityKind.EARBUDS, ActivityKind.CASTING, ActivityKind.CAR, ActivityKind.WATCH,
            ActivityKind.CHARGING, ActivityKind.LOWBAT -> 72f
            ActivityKind.TIMER -> 78f
            ActivityKind.NOTIF -> 84f
            else -> 84f
        }
    }
    return when (kind) {
        ActivityKind.MUSIC -> 216f
        ActivityKind.NOTIF -> when {
            mode == IslandMode.BANNER -> 84f
            replying -> 224f
            else -> 184f
        }
        ActivityKind.INCOMING, ActivityKind.ONGOING -> 148f
        ActivityKind.TIMER -> 176f
        ActivityKind.TIMERDONE -> 158f
        ActivityKind.STOPWATCH -> 144f
        ActivityKind.ALARM -> 148f
        ActivityKind.DOWNLOAD -> 158f
        ActivityKind.DELIVERY -> 164f
        ActivityKind.RIDE, ActivityKind.FLIGHT, ActivityKind.TRANSIT -> 172f
        ActivityKind.TRANSFER -> 156f
        ActivityKind.EARBUDS, ActivityKind.WATCH -> 148f
        ActivityKind.CASTING, ActivityKind.CAR -> 136f
        ActivityKind.NAV -> 168f
        else -> if (mode == IslandMode.BANNER) 104f else 168f
    }
}

private fun realSmoothstep(a: Float, b: Float, v: Float): Float {
    val t = ((v - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

@Composable
private fun RealIslandOverlayComposable(
    stableMetricsFlow: MutableStateFlow<StableDisplayMetrics>,
    winOriginFlow: MutableStateFlow<Pair<Float, Float>>,
    onSyncWindowBeforeAnim: (spec: MainWindowSpec, immediateExact: Boolean) -> Unit,
    onScheduleShrinkAfterSettle: (spec: MainWindowSpec) -> Unit,
    onCancelPendingShrink: () -> Unit,
    onTransitionStateChanged: (running: Boolean) -> Unit,
    onUpdateSideCircles: (right: SideCircleSpec?, left: SideCircleSpec?) -> Unit
) {
    val state by LiveIslandEngine.state.collectAsState()
    val realMap by RealMapLocationTracker.state.collectAsState()
    val metrics by stableMetricsFlow.collectAsState()
    val winOriginState = winOriginFlow.collectAsState()
    val sw = metrics.widthDp
    val sh = metrics.heightDp
    val context = LocalContext.current
    val rawSettings = state.settings
    val effectiveReduce = LumaMotion.isReduceMotion(context, rawSettings)
    val s = if (effectiveReduce != rawSettings.reduce) rawSettings.copy(reduce = effectiveReduce) else rawSettings
    val model = state.islandModel()

    // Rotation comes strictly from event-driven DisplayListener + onConfigurationChanged (zero polling).
    val screenRotation = metrics.rotation
    val callShown = state.activities.containsKey(ActivityKind.ONGOING) ||
        state.activities.containsKey(ActivityKind.VIDEOCALL)
    LaunchedEffect(callShown, !state.isScreenOff) {
        while (callShown && !state.isScreenOff) {
            LiveIslandEngine.syncCallAudio(context)
            kotlinx.coroutines.delay(1000L)
        }
    }
    val landCameraRight = state.isLandscape && screenRotation == android.view.Surface.ROTATION_270
    val isLandscapeWater = state.isLandscape && s.land == LandscapeMode.CAMERA
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val margin = s.offY.toFloat().coerceIn(6f, 14f)
    val baseTopDp = min(s.offY.toFloat(), margin)
    val winTopDp = if (s.offY < 0) baseTopDp - MAIN_PAD_TOP_DP else (baseTopDp - MAIN_PAD_TOP_DP).coerceAtLeast(0f)
    val initTopInWin = (s.offY.toFloat() - winTopDp).coerceAtLeast(0f)

    val springs = remember {
        RealIslandSprings(initTopInWin, s.idleW.toFloat(), s.height.toFloat())
    }

    var prevLandscape by remember { mutableStateOf(state.isLandscape) }
    var prevLandCameraRight by remember { mutableStateOf(landCameraRight) }
    var prevLandscapeWater by remember { mutableStateOf(isLandscapeWater) }
    val orientOrWaterModeChanged = prevLandscape != state.isLandscape ||
        prevLandCameraRight != landCameraRight ||
        prevLandscapeWater != isLandscapeWater
    if (orientOrWaterModeChanged) {
        if (prevLandscape != state.isLandscape) {
            springs.o.x = 0f
        }
        prevLandscape = state.isLandscape
        prevLandCameraRight = landCameraRight
        prevLandscapeWater = isLandscapeWater
    }

    // Per-view measured heights (FACEID never writes here)
    val measuredHeights = remember { mutableStateMapOf<String, Float>() }

    val open = model.mode == IslandMode.EXPANDED || model.mode == IslandMode.MEDIUM || model.mode == IslandMode.BANNER
    val face = model.primary == ActivityKind.FACEID
    val primaryData = model.primary?.let { state.activities[it] }
    val isMedium = model.mode == IslandMode.MEDIUM ||
        (model.mode == IslandMode.BANNER && model.primary != null && primaryData != null && hasMediumView(model.primary, primaryData))

    val isNavPinned = state.navRoutePinned &&
        model.primary == ActivityKind.NAV &&
        model.mode == IslandMode.EXPANDED &&
        !state.isLandscape
    val partCActionSig = when (model.primary) {
        ActivityKind.NOTIF -> "${primaryData?.realNotifRemoved}:${primaryData?.hasRemoteReply}:${primaryData?.sentText?.isNotEmpty()}"
        ActivityKind.MUSIC -> "${primaryData?.musicShowLyrics}:${primaryData?.realCanFavorite}:${s.musicWaveStyle}:${s.lyricsEnabled}:${s.musicCdSize}:${s.musicCdOffY}:${s.musicPlayBtnStyle}:${s.musicShowFavorite}:${s.musicShowVolume}"
        ActivityKind.SCORE -> "${primaryData?.realScoreSport}:${primaryData?.realScoreEventWord != null}:${!primaryData?.realScoreScorers.isNullOrBlank()}"
        ActivityKind.ONGOING -> "${primaryData?.realCallCanMute}:${primaryData?.realCallCanSpeaker}:${primaryData?.realCallCanHold}:${primaryData?.realCallHasHangup}:${primaryData?.realCallActions?.size ?: 0}"
        ActivityKind.VIDEOCALL -> "${primaryData?.realCallCanSpeaker}:${primaryData?.realCallCanMute}:${primaryData?.realCallCanCamera}:${primaryData?.realCallHasHangup}"
        ActivityKind.TIMER, ActivityKind.TIMERDONE -> primaryData?.realTimerActions?.size ?: 0
        ActivityKind.STOPWATCH -> primaryData?.realStopwatchActions?.size ?: 0
        ActivityKind.ALARM -> "${primaryData?.alarmState}:${primaryData?.realAlarmActions?.size ?: 0}"
        ActivityKind.DOWNLOAD -> primaryData?.realDlActions?.size ?: 0
        ActivityKind.DELIVERY -> "${primaryData?.realDeliveryProgress != null}:${primaryData?.realDeliveryStep}:${primaryData?.realDeliveryDelivered}:${primaryData?.realDeliveryActions?.size ?: 0}:${primaryData?.hasContentIntent}"
        ActivityKind.RIDE -> "${primaryData?.realRideArrived}:${primaryData?.realRidePlate != null}:${primaryData?.realRideProgress != null}:${primaryData?.realRideDestination != null}:${primaryData?.realRideActions?.size ?: 0}"
        ActivityKind.FLIGHT -> "${primaryData?.realFlightGate != null}:${primaryData?.realFlightBoarding != null}:${primaryData?.realFlightDeparture != null}:${primaryData?.realFlightArrival != null}:${primaryData?.realFlightProgress != null}:${primaryData?.realFlightActions?.size ?: 0}"
        ActivityKind.TRANSIT -> "${primaryData?.realTransitPlatform != null}:${primaryData?.realTransitDeparture != null}:${primaryData?.realTransitStatus != null}:${primaryData?.realTransitProgress != null}:${primaryData?.realTransitActions?.size ?: 0}"
        ActivityKind.NAV -> "${isNavPinned}:${primaryData?.realNavHasExit}:${primaryData?.realNavHasVoice}:${primaryData?.realNavManeuver}:${!primaryData?.realNavArrival.isNullOrBlank()}:${realMap.hasRealLocationForOverlay}:${realMap.retryToken}:${!primaryData?.realNavRoad.isNullOrBlank()}:${!primaryData?.realNavToward.isNullOrBlank()}:${!primaryData?.realNavDistance.isNullOrBlank()}:${!primaryData?.realNavDistanceLeft.isNullOrBlank()}"
        ActivityKind.HOTSPOT -> "${primaryData?.realHsOn}:${primaryData?.realHsCountKnown}:${primaryData?.hsDevices}"
        ActivityKind.NETWORK -> "${primaryData?.netIcon}:${primaryData?.netTitle}"
        ActivityKind.TORCH -> "${primaryData?.torchCanTurnOff}:${primaryData?.sysOn}"
        ActivityKind.WIFI -> "${primaryData?.wifiIcon}:${primaryData?.wifiTitle}:${primaryData?.wifiSub}"
        ActivityKind.AIRPLANE, ActivityKind.NFC, ActivityKind.FOCUS -> "${primaryData?.sysOn}"
        ActivityKind.EARBUDS -> "${primaryData?.earbudConnected}:${primaryData?.earbudBattery}:${primaryData?.earbudLeftBattery}:${primaryData?.earbudRightBattery}:${primaryData?.earbudCaseBattery}"
        ActivityKind.TRANSFER -> "${primaryData?.transferComplete}:${primaryData?.transferFailed}:${primaryData?.transferPercent != null}:${primaryData?.transferActions?.size ?: 0}"
        ActivityKind.CASTING -> "${primaryData?.castCanStop}:${primaryData?.castDeviceName}"
        ActivityKind.CAR -> "${primaryData?.carConnected}:${primaryData?.carName}"
        ActivityKind.WATCH -> "${primaryData?.watchConnected}:${primaryData?.watchBattery}"
        else -> 0
    }
    val measureKey = "${model.mode}:${model.primary}:$isMedium:$isNavPinned:${primaryData?.replying}:${primaryData?.done}:${primaryData?.realMessagePhoto != null}:$partCActionSig:${s.expandedPad}:${s.expandedInset}:${s.popupW}:${s.iconK}:${s.textK}:${s.height}:${s.offY}"
    val isExpandedMusicFixed = open && !isMedium && model.primary == ActivityKind.MUSIC && primaryData?.done == null
    val musicClearTopDp = max(0f, s.offY + s.height / 2f + 8f - margin)
    val musicCamCenterYDp = (s.offY + s.height / 2f - margin).coerceAtLeast(8f)
    val openHeightDp = if (isExpandedMusicFixed) {
        // Glitch A fix: exact fixed height from frame 1, independent of time/progress ticks
        val hasDur = (primaryData?.realTrackDurationSec ?: 0f) > 0f
        val hasCtrls = primaryData == null || primaryData.realCanPrev || primaryData.realCanPlayPause || primaryData.realCanNext
        OverlayStabilityGeometry.expandedMusicFixedHeightDp(
            s = s,
            showLyrics = primaryData?.musicShowLyrics == true,
            fullControls = model.mode == IslandMode.EXPANDED,
            hasDuration = hasDur,
            hasControls = hasCtrls,
            clearTopDp = musicClearTopDp,
            camCenterYDp = musicCamCenterYDp,
            fontScale = density.fontScale,
            isRealOverlay = true
        )
    } else {
        measuredHeights[measureKey]
            ?: defaultOpenHeightDp(model.primary, model.mode, isMedium, primaryData?.replying == true)
    }

    // Portrait pop-ups (medium, banner, expanded): screen width minus 8 dp on each side by default (100%).
    // In landscape, keep expanded cards sleek and centered rather than spanning the entire wide screen.
    val sideMargin = 8f
    val rawFull = ((sw - 2f * sideMargin) * s.popupW / 100f).roundToInt().toFloat()
    val full = if (state.isLandscape) min(rawFull, 420f) else rawFull
    val camOffsetDp = camOffsetFromCenterDp(sw, s.cam, s.offX)

    val landRestLengthDp = OverlayStabilityGeometry.landscapeRestLengthDp(s.idleW, sh)
    val glanceTwoLines = model.mode == IslandMode.GLANCE &&
        IslandDesignTokens.glanceHasTwoLines(model.primary, primaryData, isRealOverlay = true)
    val minGlanceHDp = if (state.isLandscape) {
        IslandDesignTokens.landscapeCapsuleMinHeightDp(glanceTwoLines)
    } else {
        56f
    }

    var targetW: Float
    var targetH: Float
    var targetR: Float
    var showRightCircle = false
    var showLeftCircle = false
    var effectiveThird = model.third

    when (model.mode) {
        IslandMode.HIDDEN -> {
            targetW = 12f
            targetH = 12f
            targetR = 6f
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
            targetW = realCompactWidthDp(model.primary, sw, s)
            val tightBubbles = state.isLandscape || sw < 340f
            val bubbleSize = IslandDesignTokens.minimalBubbleSizeDp(s, state.isLandscape, tightBubbles)

            // Side circles live in separate windows and NEVER shift the main island's x.
            // Keep compact width within room available on each side of the fixed anchor.
            val maxRightRoom = sw / 2f - 6f - camOffsetDp - 8f - bubbleSize
            val maxLeftRoom = sw / 2f - 6f + camOffsetDp - 8f - bubbleSize

            if (effectiveThird != null) {
                val room = min(
                    sw - 2f * (bubbleSize + 8f) - if (s.reflow) 128f else 16f,
                    2f * min(maxRightRoom, maxLeftRoom)
                )
                if (room >= 120f) {
                    targetW = min(targetW, room)
                    showLeftCircle = true
                } else {
                    effectiveThird = null
                }
            }
            if (model.second != null) {
                if (!showLeftCircle) {
                    targetW = max(s.idleW.toFloat(), targetW - bubbleSize * 0.7f)
                    if (s.reflow) targetW = min(targetW, sw - 132f - bubbleSize)
                }
                val rightCap = (2f * maxRightRoom).coerceAtLeast(s.idleW.toFloat())
                targetW = min(targetW, rightCap)
                showRightCircle = maxRightRoom >= s.idleW / 2f
            }
            targetR = min(s.radius.toFloat(), targetH / 2f)
        }
        IslandMode.GLANCE -> {
            // Part 2: landscape notification capsule >= 56dp for two lines (>= 40dp for one line),
            // grows smoothly via spring if needed rather than squeezing icons or text into the corner curve.
            targetW = if (state.isLandscape) {
                min(300f, (sw - 120f).coerceAtLeast(200f))
            } else {
                min(340f, (sw - 160f).coerceAtLeast(220f))
            }
            targetH = max(minGlanceHDp, measuredHeights[measureKey] ?: minGlanceHDp)
            targetR = targetH / 2f
        }
        IslandMode.MEDIUM, IslandMode.BANNER, IslandMode.EXPANDED -> {
            if (face) {
                val sq = (s.height * 3.1f).roundToInt().toFloat()
                targetW = sq
                targetH = sq
                targetR = sq * 0.3f
            } else if (isNavPinned) {
                targetW = full
                targetH = (full * 2f / 3f).roundToInt().toFloat()
                targetR = IslandDesignTokens.outerExpandedRadiusDp(s, false, targetH)
            } else {
                targetW = full
                targetH = IslandDesignTokens.adaptiveOpenHeightDp(
                    measuredDp = max(s.height.toFloat(), openHeightDp),
                    kind = model.primary,
                    d = primaryData,
                    isMedium = isMedium,
                    fontScale = density.fontScale,
                    liveMapActive = realMap.hasRealLocationForOverlay
                )
                targetR = IslandDesignTokens.outerExpandedRadiusDp(s, isMedium, targetH)
            }
        }
    }

    // In landscape CAMERA mode: REST and COMPACT live vertically on the camera edge;
    // alerts (GLANCE) and open states (EXPANDED / MEDIUM / BANNER) travel to the top with water motion.
    val landVertical = state.isLandscape && s.land == LandscapeMode.CAMERA && !face &&
        model.primary != null && model.mode == IslandMode.COMPACT
    if (landVertical) {
        targetW = s.height.toFloat()
        targetH = landRestLengthDp
        targetR = targetW / 2f
    }
    val narrow = model.mode == IslandMode.COMPACT && targetW <= 170f
    val leadingOnly = !landVertical && model.mode == IslandMode.COMPACT && (targetW < 126f || (state.isLandscape && targetW < 146f))
    val clearTopDp = max(0f, s.offY + s.height / 2f + 8f - margin)

    val isLandscapeCameraRest = state.isLandscape && s.land == LandscapeMode.CAMERA &&
        (model.mode == IslandMode.REST || model.mode == IslandMode.COMPACT)
    val targetTopInWin = when {
        isLandscapeCameraRest -> MAIN_PAD_TOP_DP
        open && !face -> (margin - winTopDp).coerceAtLeast(0f)
        model.mode == IslandMode.GLANCE -> (10f - winTopDp).coerceAtLeast(0f)
        else -> (s.offY.toFloat() - winTopDp).coerceAtLeast(0f)
    }

    // Part 1 + Glitch B fix: screen-space camera spot & landscape rest pose computed strictly from
    // physical display metrics + current-rotation DisplayCutout + shared portrait size + independent
    // landscape position (s.landAlong, s.landInset). Window always >= max(pillLength, currentH) + 24dp.
    val landRestPose = OverlayStabilityGeometry.computeLandscapeRestPose(
        metrics = metrics,
        s = s,
        landCameraRight = landCameraRight,
        pillWidthDp = targetW,
        currentHeightDp = targetH
    )
    val landWinH = landRestPose.winHeightDp
    val landWinY = landRestPose.winYDp
    val camSpotX = landRestPose.camSpotXDp
    val camSpotY = landRestPose.camSpotYDp
    val targetCx = if (isLandscapeCameraRest) camSpotX else sw / 2f
    val targetTopScreen = when {
        isLandscapeCameraRest -> camSpotY - targetH / 2f
        open && !face -> margin
        model.mode == IslandMode.GLANCE -> 10f
        else -> s.offY.toFloat()
    }
    val targetCy = targetTopScreen + targetH / 2f

    val posKey = "${s.cam}:${s.offX}:${s.offY}:${s.idleW}:${s.height}:${s.compactW}:${s.popupW}:${s.expandedPad}:${s.expandedInset}:${s.musicCdSize}:${s.musicCdOffX}:${s.musicCdOffY}:${s.landAlong}:${s.landInset}:${sw.roundToInt()}:${sh.roundToInt()}:$screenRotation"
    var lastPosKey by remember { mutableStateOf(posKey) }
    val posSettingsChanged = posKey != lastPosKey
    if (posSettingsChanged) {
        lastPosKey = posKey
    }

    val prevTargetH = remember { mutableFloatStateOf(targetH) }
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

    androidx.compose.runtime.SideEffect {
        com.example.ui.theme.NovaColors.Live =
            if (s.accentArgb == 0) com.example.ui.theme.NovaColors.DefaultLive else androidx.compose.ui.graphics.Color(s.accentArgb)
    }
    val passive = model.mode == IslandMode.HIDDEN || model.mode == IslandMode.REST ||
        (state.isLandscape && !landVertical && model.mode != IslandMode.EXPANDED &&
            model.mode != IslandMode.GLANCE && model.mode != IslandMode.MEDIUM && model.mode != IslandMode.BANNER)
    val touchable = !passive
    // Only a fully expanded island reacts to touches outside it; small pop-ups and pinned route window ignore outside touches
    val watchOutside = model.mode == IslandMode.EXPANDED && !isNavPinned
    val needsKeyboardFocus = touchable &&
        !isNavPinned &&
        model.mode == IslandMode.EXPANDED &&
        model.primary == ActivityKind.NOTIF &&
        primaryData?.replying == true

    val structuralSig = "$measureKey:$posKey:${state.isLandscape}:$landCameraRight"
    val restExpectedChangeSig = "${s.cam}:${s.landAlong}:${s.landInset}:${s.idleW}:${s.height}:${sw.roundToInt()}:${sh.roundToInt()}:$screenRotation:${state.isLandscape}"

    // Tight settled Window LayoutParams spec
    val desiredWindowSpec = if (isLandscapeCameraRest) {
        MainWindowSpec(
            gravity = Gravity.TOP or (if (landCameraRight) Gravity.END else Gravity.START),
            xDp = landRestPose.winXDp,
            yDp = landWinY,
            widthDp = landRestPose.winWidthDp,
            heightDp = landWinH,
            touchable = landVertical,
            watchOutside = false,
            focusable = false,
            modeName = model.mode.name,
            structuralSig = structuralSig,
            isTickLocked = false,
            isLandscapeRest = true,
            restExpectedChangeSig = restExpectedChangeSig
        )
    } else if (model.mode == IslandMode.HIDDEN) {
        MainWindowSpec(
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL,
            xDp = if (state.isLandscape) 0f else camOffsetDp,
            yDp = winTopDp,
            widthDp = 2f,
            heightDp = 2f,
            touchable = false,
            watchOutside = false,
            focusable = false,
            modeName = model.mode.name,
            structuralSig = structuralSig,
            isTickLocked = false
        )
    } else {
        MainWindowSpec(
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL,
            xDp = if (state.isLandscape) 0f else camOffsetDp,
            yDp = winTopDp,
            widthDp = (targetW + MAIN_PAD_H_DP * 2f).coerceAtMost(sw),
            heightDp = (targetTopInWin + targetH + MAIN_PAD_BOTTOM_DP).coerceAtMost((sh - winTopDp).coerceAtLeast(48f)),
            touchable = touchable,
            watchOutside = watchOutside,
            focusable = needsKeyboardFocus,
            modeName = model.mode.name,
            structuralSig = structuralSig,
            isTickLocked = isExpandedMusicFixed
        )
    }

    // Wide travel canvas used ONLY while landscape water motion is actively moving between camera edge and top
    val landscapeTravelNeeded = isLandscapeWater && !s.reduce && !orientOrWaterModeChanged && !posSettingsChanged &&
        model.mode != IslandMode.HIDDEN &&
        (hypot(springs.cx.x - targetCx, springs.cy.x - targetCy) > 1.5f ||
            abs(springs.cx.v) > 2f || abs(springs.cy.v) > 2f)
    val travelWinH = max(
        max(camSpotY + landRestLengthDp / 2f + 24f, targetTopScreen + targetH + MAIN_PAD_BOTTOM_DP),
        min(sh, 260f)
    ).coerceAtMost(sh)
    val syncWindowSpec = if (landscapeTravelNeeded) {
        MainWindowSpec(
            gravity = Gravity.TOP or Gravity.START,
            xDp = 0f,
            yDp = 0f,
            widthDp = sw,
            heightDp = travelWinH,
            touchable = false,
            watchOutside = false,
            focusable = false,
            modeName = model.mode.name,
            structuralSig = "$structuralSig:travel",
            isTickLocked = false
        )
    } else {
        desiredWindowSpec
    }

    val baseRgb = when (s.bg) {
        IslandBgStyle.OBSIDIAN -> Color(0xFF000000)
        IslandBgStyle.GRAPHITE -> Color(0xFF1E2025)
        IslandBgStyle.GLASS -> Color(0xFF161A22)
    }
    val bgAlpha = (s.opacity / 100f) * if (s.bg == IslandBgStyle.GLASS) 0.66f else 1f
    // Sideways pill is always solid pitch-black so it blends cleanly with the camera (no grey border or shadow halo)
    val isDarkLandscapePill = landVertical || isLandscapeCameraRest
    val islandBgColor = if (isDarkLandscapePill) Color.Black else baseRgb.copy(alpha = bgAlpha.coerceIn(0.15f, 1f))
    val borderColor = if (isDarkLandscapePill) Color.Transparent else IslandDesignTokens.keylineColor(
        border = s.border,
        mode = model.mode,
        kind = model.primary,
        d = primaryData,
        isRealOverlay = true,
        accentOverrideAll = s.accentOverrideAll,
        glow = s.islandGlow
    )
    val glowAccent = IslandDesignTokens.activityAccentColor(model.primary, primaryData, true, s.accentOverrideAll)
    // Glitch A fix: keep external shadow neutral black for expanded cards; draw colored glow INSIDE clip(pillShape)
    val drawInternalGlow = !isDarkLandscapePill && s.islandGlow != IslandGlowStyle.NONE && (open || model.primary == ActivityKind.MUSIC)
    val shadowTint = when {
        isDarkLandscapePill -> Color.Transparent
        drawInternalGlow -> Color.Black.copy(alpha = 0.62f)
        s.islandGlow == IslandGlowStyle.NONE -> Color.Black.copy(alpha = 0.6f)
        s.islandGlow == IslandGlowStyle.SUBTLE -> glowAccent.copy(alpha = 0.55f)
        else -> glowAccent.copy(alpha = 0.92f)
    }
    val shadowElev = if (isDarkLandscapePill) 0.dp else when (s.islandGlow) {
        IslandGlowStyle.NONE -> if (open) 14.dp else 6.dp
        IslandGlowStyle.SUBTLE -> if (open) 16.dp else 10.dp
        IslandGlowStyle.VIVID -> if (open) 18.dp else 14.dp
    }
    val exactCamCenterYDp = (s.offY + s.height / 2f - margin).coerceAtLeast(8f)
    val winHalf = ((targetW + MAIN_PAD_H_DP * 2f).coerceAtMost(sw)) / 2f
    val maxCenterShift = (sw / 2f - winHalf).coerceAtLeast(0f)
    val clampedWinCenter = camOffsetDp.coerceIn(-maxCenterShift, maxCenterShift)
    val exactCamOffsetXDp = camOffsetDp - clampedWinCenter

    val bubbleSize = IslandDesignTokens.minimalBubbleSizeDp(s, state.isLandscape, state.isLandscape || sw < 340f)

    // Separate side-circle window specs (strictly outside main window, never move main island)
    val rightCircleSpec = if (showRightCircle && model.mode == IslandMode.COMPACT && !passive && model.second != null) {
        val secKind = model.second
        val secData = state.activities[secKind]
        if (secData != null) {
            val secBorder = IslandDesignTokens.keylineColor(s.border, IslandMode.COMPACT, secKind, secData, true)
            SideCircleSpec(
                kind = secKind,
                data = secData,
                settings = s,
                offsetXDp = camOffsetDp + targetW / 2f + 8f + bubbleSize / 2f,
                topDp = s.offY.toFloat(),
                sizeDp = bubbleSize,
                bgColor = islandBgColor,
                borderColor = secBorder,
                touchable = touchable,
                reduce = s.reduce,
                onTap = { LiveIslandEngine.focusCircle(secKind, 1) },
                onLongPress = { LiveIslandEngine.open(secKind) }
            )
        } else null
    } else null

    val leftCircleSpec = if (showLeftCircle && model.mode == IslandMode.COMPACT && !passive && effectiveThird != null) {
        val thirdKind = effectiveThird
        val thirdData = state.activities[thirdKind]
        if (thirdData != null) {
            val thirdBorder = IslandDesignTokens.keylineColor(s.border, IslandMode.COMPACT, thirdKind, thirdData, true)
            SideCircleSpec(
                kind = thirdKind,
                data = thirdData,
                settings = s,
                offsetXDp = camOffsetDp - targetW / 2f - 8f - bubbleSize / 2f,
                topDp = s.offY.toFloat(),
                sizeDp = bubbleSize,
                bgColor = islandBgColor,
                borderColor = thirdBorder,
                touchable = touchable,
                reduce = s.reduce,
                onTap = { LiveIslandEngine.focusCircle(thirdKind, -1) },
                onLongPress = { LiveIslandEngine.open(thirdKind) }
            )
        } else null
    } else null

    // Content cross-fade state (no empty/blank frame between transitions; value updates never re-trigger fade)
    val soundSig = if (model.primary == ActivityKind.SOUND) primaryData?.soundMode?.name.orEmpty() else ""
    val alarmSig = if (model.primary == ActivityKind.ALARM) primaryData?.alarmState.orEmpty() else ""
    val contentSig = "${model.mode}:${model.primary}:$isNavPinned:${primaryData?.done}:$soundSig:$alarmSig"
    val curSnap = if (
        model.primary != null &&
        primaryData != null &&
        model.mode != IslandMode.IDLE &&
        model.mode != IslandMode.REST &&
        model.mode != IslandMode.HIDDEN
    ) {
        OverlayContentSnap(
            sig = contentSig,
            mode = model.mode,
            kind = model.primary,
            data = primaryData,
            isMedium = isMedium,
            narrow = narrow,
            leadingOnly = leadingOnly,
            targetW = targetW,
            targetH = targetH,
            vertical = landVertical,
            verticalLengthDp = landRestLengthDp,
            navPinned = isNavPinned
        )
    } else null

    var activeSnap by remember { mutableStateOf<OverlayContentSnap?>(curSnap) }
    var outgoingSnap by remember { mutableStateOf<OverlayContentSnap?>(null) }
    var fadeStartNs by remember { mutableLongStateOf(0L) }

    if (curSnap?.sig != activeSnap?.sig) {
        outgoingSnap = if (!s.reduce) activeSnap else null
        activeSnap = curSnap
        fadeStartNs = System.nanoTime()
    } else if (curSnap != null) {
        // Keep live values (timer tick, battery %, reply draft, music time) fresh without restarting fade
        activeSnap = curSnap
    }

    // Part 3: Plain mutable frame holder read ONLY in layout/offset/graphicsLayer/draw phases (0 recompositions/frame)
    val frame = remember { RealOverlayFrameState() }
    var dragging by remember { mutableStateOf(false) }
    val flickBoostUntilNs = remember { mutableLongStateOf(0L) }

    val latestSettings by rememberUpdatedState(s)
    val latestDesiredSpec by rememberUpdatedState(desiredWindowSpec)
    val latestFadeStartNs by rememberUpdatedState(fadeStartNs)
    val latestLandscapeWater by rememberUpdatedState(isLandscapeWater)
    val latestIsLandscapeCameraRest by rememberUpdatedState(isLandscapeCameraRest)
    val latestLandWinH by rememberUpdatedState(landWinH)
    val latestTargetW by rememberUpdatedState(targetW)
    val latestTargetCx by rememberUpdatedState(targetCx)
    val latestTargetCy by rememberUpdatedState(targetCy)
    val latestCamSpotX by rememberUpdatedState(camSpotX)
    val latestCamSpotY by rememberUpdatedState(camSpotY)
    val latestActiveSnapNull by rememberUpdatedState(activeSnap == null)
    val latestIsFaceSnap by rememberUpdatedState(activeSnap?.kind == ActivityKind.FACEID)
    val latestSlideDir by rememberUpdatedState(state.slideDir)

    fun syncFrameFromSprings(nowNanos: Long) {
        val st = latestSettings
        val cw = max(0f, springs.w.x + abs(springs.dx.x) * 0.30f)
        val ch = max(0f, springs.h.x + springs.dy.x)
        val cTop = if (latestIsLandscapeCameraRest) ((latestLandWinH - ch) / 2f).coerceAtLeast(0f) else springs.topPad.x.coerceAtLeast(0f)
        val cR = springs.r.x.coerceIn(0f, min(cw, ch) / 2f)
        val cO = springs.o.x.coerceIn(0f, 1f)
        val cPress = if (st.reduce) 1f else springs.pressScale.x.coerceIn(0.92f, 1.04f)
        val cCx = springs.cx.x
        val cCy = springs.cy.x

        val (waterAlphaMul, waterSoftDp) = if (latestLandscapeWater && !st.reduce) {
            LandscapeWaterMotion.contentMotionEffects(
                curCxDp = cCx,
                curCyDp = cCy,
                targetCxDp = latestTargetCx,
                targetCyDp = latestTargetCy,
                vxDpPerSec = springs.cx.v,
                vyDpPerSec = springs.cy.v
            )
        } else {
            1f to 0f
        }

        val fStart = latestFadeStartNs
        val fadeAgeSec = when {
            fStart == 0L -> 1f
            nowNanos <= fStart -> 0f
            else -> (nowNanos - fStart) / 1_000_000_000f
        }
        val fadeDurSec = if (st.reduce) LumaMotion.ISLAND_REDUCE_FADE_SEC else LumaMotion.ISLAND_CROSSFADE_SEC
        val fadeP = if (fStart == 0L) 1f else (fadeAgeSec / fadeDurSec).coerceIn(0f, 1f)
        val baseInAlpha = if (fadeP >= 0.99f) 1f else if (st.reduce) fadeP.coerceIn(0.2f, 1f) else (0.22f + 0.78f * realSmoothstep(0f, 0.85f, fadeP))
        val distFromCamDp = if (latestLandscapeWater) hypot(cCx - latestCamSpotX, cCy - latestCamSpotY) else 0f
        val isReturning = latestLandscapeWater && !st.reduce && latestActiveSnapNull && distFromCamDp > 4f
        val returnFadeMul = if (isReturning) LandscapeWaterMotion.smoothstep01(distFromCamDp / 52f) else 1f
        val rawInAlpha = (baseInAlpha * waterAlphaMul).coerceIn(0f, 1f)
        val rawOutAlpha = if (isReturning) {
            (waterAlphaMul * returnFadeMul).coerceIn(0f, 1f)
        } else if (fadeP >= 0.55f || st.reduce) {
            0f
        } else {
            (1f - realSmoothstep(0f, 0.55f, fadeP)) * 0.82f
        }

        // Part 3: Lightweight alpha + subtle scale attenuation instead of expensive RenderEffect blur
        val inSoftFrac = if (!latestIsFaceSnap && !st.reduce) {
            val baseSoft = if (st.blur && fadeP < 0.72f) (1f - realSmoothstep(0f, 0.72f, fadeP)) * 0.75f else 0f
            max(baseSoft, (waterSoftDp / 6f).coerceIn(0f, 1f))
        } else 0f
        val outSoftFrac = if (isReturning) {
            max((waterSoftDp / 6f).coerceIn(0f, 1f), 1f - returnFadeMul)
        } else if (latestLandscapeWater && !st.reduce) {
            (waterSoftDp / 6f).coerceIn(0f, 1f)
        } else 0f

        val tW = latestTargetW
        val widthRatio = if (tW > 1f) (cw / tW).coerceIn(0.68f, 1.08f) else 1f
        val baseContentScale = if (st.reduce || latestIsFaceSnap) 1f else widthRatio * (0.96f + 0.04f * realSmoothstep(0f, 1f, fadeP))

        frame.curW = cw
        frame.curH = ch
        frame.curTopPad = cTop
        frame.curR = cR
        frame.curO = cO
        frame.curPressScale = cPress
        frame.curCx = cCx
        frame.curCy = cCy
        frame.dx = springs.dx.x
        frame.inAlpha = (rawInAlpha * (1f - 0.10f * inSoftFrac)).coerceIn(0f, 1f)
        frame.outAlpha = (rawOutAlpha * (1f - 0.14f * outSoftFrac)).coerceIn(0f, 1f)
        frame.inScale = baseContentScale * (1f - 0.015f * inSoftFrac)
        frame.outScale = 1f - 0.018f * outSoftFrac
        frame.slideOffsetDp = if (st.reduce || fadeP >= 0.99f) 0f else latestSlideDir * (1f - realSmoothstep(0f, 1f, fadeP)) * 18f
        frame.initialized = true
        frame.version.intValue = frame.version.intValue + 1
    }

    // Grow window BEFORE updating spring targets, and update side-circle windows
    SideEffect {
        onSyncWindowBeforeAnim(syncWindowSpec, landscapeTravelNeeded || orientOrWaterModeChanged || posSettingsChanged || s.reduce)
        onUpdateSideCircles(rightCircleSpec, leftCircleSpec)

        springs.w.t = targetW
        springs.h.t = targetH
        springs.r.t = targetR
        springs.topPad.t = targetTopInWin
        springs.cx.t = targetCx
        springs.cy.t = targetCy
        springs.o.t = if (model.mode == IslandMode.HIDDEN) 0f else 1f
        if (s.reduce) {
            springs.pressScale.t = 1f
        } else if (justExpanded.value) {
            // Rule 2 (Anticipation): gentle 2% squeeze before opening
            springs.pressScale.x = LumaMotion.CARD_OPEN_ANTICIPATION_SCALE
            springs.pressScale.t = 1f
        }

        // Glitch B: real changes (rotation / position settings) animate via spring — never snap unless Reduce Motion is on
        if (s.reduce || state.isScreenOff) {
            springs.snapAll()
            outgoingSnap = null
            syncFrameFromSprings(System.nanoTime())
        } else {
            if (!isLandscapeWater || !frame.initialized) {
                springs.cx.snap()
                springs.cy.snap()
            }
            if (!frame.initialized) {
                springs.snapAll()
                syncFrameFromSprings(System.nanoTime())
            }
        }
    }

    // Fire sound-mode feedback strictly once per sound event, never on unrelated layout/height refreshes
    val soundModeNow = if (model.primary == ActivityKind.SOUND) primaryData?.soundMode else null
    val soundRevNow = if (model.primary == ActivityKind.SOUND) primaryData?.rev else null
    LaunchedEffect(soundModeNow, soundRevNow, state.isScreenOff) {
        if (state.isScreenOff) return@LaunchedEffect
        if (!latestSettings.reduce && soundModeNow == com.example.model.SoundMode.VIBRATE) {
            repeat(7) { i ->
                springs.dx.x = if (i % 2 == 0) 14f else -14f
                kotlinx.coroutines.delay(48)
            }
        } else if (!latestSettings.reduce && soundModeNow == com.example.model.SoundMode.SILENT) {
            springs.pressScale.x = 0.93f
        }
    }

    val animTrigger = listOf(desiredWindowSpec, model, contentSig, posKey, openHeightDp, soundRevNow, isLandscapeWater, state.isScreenOff)
    LaunchedEffect(animTrigger, dragging) {
        if (state.isScreenOff) {
            springs.snapAll()
            outgoingSnap = null
            syncFrameFromSprings(System.nanoTime())
            onTransitionStateChanged(false)
            return@LaunchedEffect
        }
        onCancelPendingShrink()
        onTransitionStateChanged(true)
        try {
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
                        springs.snapAll()
                    } else {
                        val isFlick = nowNanos < flickBoostUntilNs.longValue
                        val baseP = LumaMotion.islandSpring(st, closing.value, isFlick = isFlick)
                        val p = if (latestLandscapeWater) LumaMotion.islandWaterSpring(baseP) else baseP
                        val opacityP = LumaMotion.islandOpacitySpring(baseP)
                        val dragP = LumaMotion.islandDragSpring(baseP, dragging, isFlick)
                        val pressP = LumaMotion.islandPressSpring()
                        val wP = LumaMotion.islandWidthSpring(p, closing.value)
                        val hP = LumaMotion.islandHeightSpring(p, closing.value)
                        var left = dt
                        val stepSize = 1f / 240f
                        while (left > 0f) {
                            val d = min(left, stepSize)
                            springs.w.step(d, wP)
                            springs.h.step(d, hP)
                            springs.topPad.step(d, p)
                            springs.r.step(d, p)
                            if (latestLandscapeWater) {
                                springs.cx.step(d, p)
                                springs.cy.step(d, p)
                            }
                            springs.o.step(d, opacityP)
                            springs.dx.step(d, dragP)
                            springs.dy.step(d, dragP)
                            springs.pressScale.step(d, pressP)
                            left -= stepSize
                        }
                    }
                    syncFrameFromSprings(nowNanos)
                }
                val fStart = latestFadeStartNs
                val targetFadeDur = if (latestSettings.reduce) LumaMotion.ISLAND_REDUCE_FADE_SEC else LumaMotion.ISLAND_CROSSFADE_SEC
                val baseFadeDone = fStart == 0L ||
                    (nowNanosCaptured > fStart && (nowNanosCaptured - fStart) / 1_000_000_000f >= targetFadeDur + 0.03f)
                val allSpringsSettled = springs.allSettled(checkCenter = latestLandscapeWater)
                val fadeDone = if (latestLandscapeWater && !latestSettings.reduce) {
                    baseFadeDone && allSpringsSettled
                } else {
                    baseFadeDone
                }
                if (fadeDone && outgoingSnap != null) {
                    outgoingSnap = null
                }
                if (!dragging && allSpringsSettled && fadeDone) {
                    settledFrames++
                    if (settledFrames >= 3) {
                        springs.snapAll()
                        outgoingSnap = null
                        syncFrameFromSprings(nowNanosCaptured)
                        onTransitionStateChanged(false)
                        onScheduleShrinkAfterSettle(latestDesiredSpec)
                        break
                    }
                } else {
                    settledFrames = 0
                }
            }
        } finally {
            onTransitionStateChanged(false)
        }
    }

    val latestModel by rememberUpdatedState(model)
    val latestState by rememberUpdatedState(state)
    val lastTapMs = remember { mutableLongStateOf(0L) }
    val pendingTapJob = remember { mutableStateOf<Job?>(null) }

    // Pre-allocated pill shapes, Path, Brush, and Stroke so draw/graphicsLayer callbacks allocate 0 objects/frame
    val pillShapeCache = remember { Array(121) { RoundedCornerShape((it * 0.5f).dp) } }
    val reusableWaterPath = remember { Path() }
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
    val effectiveBorderWidthDp = when {
        PositionGuide.active -> 2.dp
        s.islandGlow == IslandGlowStyle.VIVID && s.border == IslandBorderStyle.NONE -> 1.5.dp
        else -> 1.dp
    }
    val effectiveBorderColor = if (PositionGuide.active) Color(0xFF4DA3FF) else borderColor
    val effectiveBorderStroke = remember(effectiveBorderWidthDp, density) {
        Stroke(width = with(density) { effectiveBorderWidthDp.toPx() })
    }
    val shadowElevPx = with(density) { shadowElev.toPx() }
    val extraHitBottomDp = if (model.mode == IslandMode.COMPACT && !landVertical && !passive) 12f else 0f

    CompositionLocalProvider(LocalReduceMotion provides (effectiveReduce || state.isScreenOff)) {
    // Root container:
    // - Portrait & non-water modes: ALWAYS TopCenter — ZERO changes to portrait layout!
    // - Landscape CAMERA water mode: TopStart relative to exact applied window origin (zero-jump travel & drop/neck)
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = if (isLandscapeWater) Alignment.TopStart else Alignment.TopCenter
    ) {
        if (isLandscapeWater && !s.reduce && model.mode != IslandMode.HIDDEN) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                frame.version.intValue
                val curO = frame.curO
                val curW = frame.curW
                val curH = frame.curH
                if (curO <= 0.01f || curW <= 1f || curH <= 1f) return@Canvas
                val winOrg = winOriginState.value
                val localCx = frame.curCx - winOrg.first
                val localCy = frame.curCy - winOrg.second
                val localCamX = camSpotX - winOrg.first
                val localCamY = camSpotY - winOrg.second
                val dropNeckPath = LandscapeWaterMotion.buildDropAndNeckPath(
                    islandCxPx = localCx.dp.toPx(),
                    islandCyPx = localCy.dp.toPx(),
                    islandWPx = curW.dp.toPx(),
                    islandHPx = curH.dp.toPx(),
                    islandRPx = frame.curR.dp.toPx(),
                    camSpotXPx = localCamX.dp.toPx(),
                    camSpotYPx = localCamY.dp.toPx(),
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

        if (model.mode != IslandMode.HIDDEN || outgoingSnap != null) {
            val positionModifier = if (isLandscapeWater) {
                Modifier.offset {
                    frame.version.intValue
                    val winOrg = winOriginState.value
                    val localLeft = (frame.curCx - frame.curW / 2f) - winOrg.first
                    val localTop = (frame.curCy - frame.curH / 2f) - winOrg.second
                    IntOffset(
                        localLeft.dp.roundToPx(),
                        localTop.dp.roundToPx()
                    )
                }
            } else {
                Modifier.offset {
                    frame.version.intValue
                    IntOffset(0, frame.curTopPad.dp.roundToPx())
                }
            }
            Box(
                modifier = positionModifier
                    .layout { measurable, _ ->
                        frame.version.intValue
                        val wPx = frame.curW.dp.roundToPx().coerceAtLeast(0)
                        val hPx = (frame.curH + extraHitBottomDp).dp.roundToPx().coerceAtLeast(0)
                        val placeable = measurable.measure(Constraints.fixed(wPx, hPx))
                        layout(wPx, hPx) {
                            placeable.place(0, 0)
                        }
                    }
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
                                        if (m.primary != null) LiveIslandEngine.open(m.primary)
                                    }
                                    var lastX = startX
                                    var lastY = startY
                                    var prevX = startX
                                    var prevY = startY
                                    var prevTimeMs = down.uptimeMillis
                                    var vxDpPerSec = 0f
                                    var vyDpPerSec = 0f
                                    var cancelled = false
                                    var firedEarly = false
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
                                        if (hypot(dxDp, dyDp) > 8f) longJob.cancel()
                                        // The phone's own pull-down menu steals a downward drag after a few dp,
                                        // so act as soon as the drag is clearly downward (do not wait for release).
                                        if (!firedEarly && !isLong && dyDp > 12f && abs(dxDp) < dyDp * 0.8f) {
                                            val em = latestModel
                                            val ek = em.primary
                                            if (ek != null) {
                                                if (em.mode == IslandMode.COMPACT || em.mode == IslandMode.MEDIUM ||
                                                    em.mode == IslandMode.BANNER || em.mode == IslandMode.GLANCE) {
                                                    firedEarly = true
                                                    longJob.cancel()
                                                    LiveIslandEngine.open(ek)
                                                } else if (em.mode == IslandMode.EXPANDED) {
                                                    // Dragging an open island down opens the app behind it (any app)
                                                    firedEarly = true
                                                    longJob.cancel()
                                                    LiveIslandEngine.handleRealAction(ek, "openapp", "")
                                                }
                                                if (firedEarly) change.consume()
                                            }
                                        }
                                        if (!isLong && !change.isConsumed && !latestSettings.reduce) {
                                            // Direct 1:1 tracking with soft rubber-band edges (no hard walls)
                                            springs.dx.t = fluidRubberBand(dxDp * 0.62f, 30f)
                                            springs.dy.t = fluidRubberBand(dyDp * 0.52f, 24f)
                                        }
                                    }
                                    longJob.cancel()
                                    springs.pressScale.t = 1f
                                    springs.dx.t = 0f
                                    springs.dy.t = 0f
                                    dragging = false
                                    if (isLong || cancelled || firedEarly) return@awaitEachGesture

                                    val dxDp = with(density) { (lastX - startX).toDp().value }
                                    val dyDp = with(density) { (lastY - startY).toDp().value }
                                    val projX = fluidProject(dxDp, vxDpPerSec)
                                    val projY = fluidProject(dyDp, vyDpPerSec)
                                    val wasFlick = hypot(vxDpPerSec, vyDpPerSec) > 420f
                                    if (wasFlick) {
                                        flickBoostUntilNs.longValue = System.nanoTime() + 420_000_000L
                                    }
                                    val m = latestModel
                                    when {
                                        abs(projX) > 44f && abs(projX) > abs(projY) && abs(dxDp) > 10f -> {
                                            val dir = if (projX < 0f) 1 else -1
                                            if (latestState.activeList().size < 2) {
                                                springs.dx.v += (vxDpPerSec.coerceIn(-900f, 900f) * 0.45f) + dir * 240f
                                                flickBoostUntilNs.longValue = System.nanoTime() + 360_000_000L
                                            } else {
                                                springs.dx.v += vxDpPerSec.coerceIn(-700f, 700f) * 0.25f
                                                LiveIslandEngine.cycle(dir)
                                            }
                                        }
                                        projY > 48f && dyDp > 22f -> {
                                            if (!latestSettings.reduce) {
                                                springs.h.v += vyDpPerSec.coerceIn(0f, 1100f) * 0.55f
                                            }
                                            if (m.primary != null && m.mode == IslandMode.EXPANDED) {
                                                LiveIslandEngine.handleRealAction(m.primary, "openapp", "")
                                            } else if (m.primary != null && (m.mode == IslandMode.COMPACT || m.mode == IslandMode.MEDIUM ||
                                                    m.mode == IslandMode.BANNER || m.mode == IslandMode.GLANCE)) {
                                                LiveIslandEngine.open(m.primary)
                                            }
                                        }
                                        projY < -34f && dyDp < -8f -> {
                                            if (!latestSettings.reduce) {
                                                springs.h.v += vyDpPerSec.coerceIn(-1100f, 0f) * 0.55f
                                            }
                                            LiveIslandEngine.onSwipeUp()
                                        }
                                        hypot(dxDp, dyDp) <= 12f -> {
                                            val needsDoubleTapCheck = m.mode == IslandMode.EXPANDED &&
                                                m.primary == ActivityKind.MUSIC &&
                                                latestSettings.musicDoubleTapLyrics
                                            if (needsDoubleTapCheck) {
                                                val nowMs = System.currentTimeMillis()
                                                if (nowMs - lastTapMs.longValue < 270L) {
                                                    pendingTapJob.value?.cancel()
                                                    lastTapMs.longValue = 0L
                                                    LiveIslandEngine.toggleMusicLyrics()
                                                } else {
                                                    lastTapMs.longValue = nowMs
                                                    pendingTapJob.value?.cancel()
                                                    pendingTapJob.value = scope.launch {
                                                        delay(250L)
                                                        if (latestModel.mode == IslandMode.EXPANDED) {
                                                            LiveIslandEngine.collapse()
                                                        }
                                                    }
                                                }
                                            } else {
                                                pendingTapJob.value?.cancel()
                                                lastTapMs.longValue = 0L
                                                when (m.mode) {
                                                    IslandMode.IDLE -> {
                                                        springs.w.v += 320f
                                                        flickBoostUntilNs.longValue = System.nanoTime() + 340_000_000L
                                                    }
                                                    IslandMode.COMPACT -> LiveIslandEngine.onCompactTap(m.primary)
                                                    IslandMode.MEDIUM, IslandMode.BANNER, IslandMode.GLANCE ->
                                                        LiveIslandEngine.open(m.primary)
                                                    IslandMode.EXPANDED -> LiveIslandEngine.collapse()
                                                    else -> {}
                                                }
                                            }
                                        }
                                        else -> {
                                            // Elastic snap-back carrying residual finger velocity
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
                Box(
                    modifier = Modifier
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
                            translationX = if (abs(frame.dx) > 0.05f) (frame.dx * 0.65f).dp.toPx() else 0f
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
                            if (effectiveBorderColor.alpha > 0.005f) {
                                val strokePx = effectiveBorderStroke.width
                                val inset = strokePx * 0.5f
                                drawRoundRect(
                                    color = effectiveBorderColor,
                                    topLeft = Offset(inset, inset),
                                    size = Size(
                                        (size.width - strokePx).coerceAtLeast(0f),
                                        (size.height - strokePx).coerceAtLeast(0f)
                                    ),
                                    cornerRadius = CornerRadius(
                                        (rPx - inset).coerceAtLeast(0f),
                                        (rPx - inset).coerceAtLeast(0f)
                                    ),
                                    style = effectiveBorderStroke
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
                            if (model.mode == IslandMode.COMPACT && model.primary != null) {
                                a11yActions += CustomAccessibilityAction("Open app") {
                                    LiveIslandEngine.onCompactTap(model.primary)
                                    true
                                }
                                a11yActions += CustomAccessibilityAction("Expand") {
                                    LiveIslandEngine.open(model.primary)
                                    true
                                }
                            } else if ((model.mode == IslandMode.MEDIUM || model.mode == IslandMode.BANNER) && model.primary != null) {
                                a11yActions += CustomAccessibilityAction("Expand") {
                                    LiveIslandEngine.open(model.primary)
                                    true
                                }
                            }
                            if (model.mode == IslandMode.EXPANDED || model.mode == IslandMode.MEDIUM || model.mode == IslandMode.BANNER) {
                                a11yActions += CustomAccessibilityAction("Collapse") {
                                    LiveIslandEngine.collapse()
                                    true
                                }
                            }
                            if (state.activeList().size >= 2) {
                                a11yActions += CustomAccessibilityAction("Next activity") {
                                    LiveIslandEngine.cycle(1)
                                    true
                                }
                            }
                            if (model.primary != null) {
                                a11yActions += CustomAccessibilityAction("Dismiss") {
                                    LiveIslandEngine.onSwipeUp()
                                    true
                                }
                            }
                            if (a11yActions.isNotEmpty()) {
                                customActions = a11yActions
                            }
                        },
                    contentAlignment = Alignment.TopCenter
                ) {
                    // Outgoing layer fading out inside the same clipped pill (0 recompositions/frame)
                    val outSnap = outgoingSnap
                    if (outSnap != null) {
                        Box(
                            modifier = Modifier
                                .then(
                                    if (outSnap.navPinned && outSnap.targetH > 1f) {
                                        Modifier.size(outSnap.targetW.dp, outSnap.targetH.dp)
                                    } else {
                                        Modifier
                                            .width(outSnap.targetW.dp)
                                            .wrapContentHeight(align = Alignment.Top, unbounded = true)
                                    }
                                )
                                .graphicsLayer {
                                    frame.version.intValue
                                    alpha = frame.outAlpha
                                    scaleX = frame.outScale
                                    scaleY = frame.outScale
                                    compositingStrategy = CompositingStrategy.Auto
                                },
                            contentAlignment = Alignment.TopCenter
                        ) {
                            RenderOverlayContentSnap(
                                snap = outSnap,
                                s = s,
                                locked = state.isDeviceLocked,
                                clearTopDp = clearTopDp,
                                interactive = false,
                                camCenterYDp = exactCamCenterYDp,
                                camOffsetXDp = exactCamOffsetXDp
                            )
                        }
                    }

                    // Incoming / active layer (0 recompositions/frame during pill spring motion)
                    val inSnap = activeSnap
                    if (inSnap != null) {
                        Box(
                            modifier = Modifier
                                .width(inSnap.targetW.dp)
                                .then(
                                    if (inSnap.navPinned && inSnap.targetH > 1f) {
                                        Modifier.size(inSnap.targetW.dp, inSnap.targetH.dp)
                                    } else {
                                        Modifier.wrapContentHeight(align = Alignment.Top, unbounded = true)
                                    }
                                )
                                .onSizeChanged { sz ->
                                    // Glitch A fix: expanded Music uses deterministic fixed height from frame 1, never tick re-measure.
                                    // Part 2: GLANCE also measures so 2-line alerts grow smoothly via spring instead of clipping.
                                    val canMeasure = (open || model.mode == IslandMode.GLANCE) &&
                                        !face && !inSnap.navPinned && !isExpandedMusicFixed && sz.height > 0
                                    if (canMeasure) {
                                        val rawHDp = with(density) { sz.height.toDp().value }
                                        val hDp = if (model.mode == IslandMode.GLANCE) max(minGlanceHDp, rawHDp) else rawHDp
                                        val prev = measuredHeights[measureKey]
                                        if (prev == null || abs(prev - hDp) > 1f) {
                                            measuredHeights[measureKey] = hDp
                                        }
                                    }
                                }
                                .graphicsLayer {
                                    frame.version.intValue
                                    alpha = frame.inAlpha
                                    scaleX = frame.inScale
                                    scaleY = frame.inScale
                                    translationX = frame.slideOffsetDp.dp.toPx()
                                    compositingStrategy = CompositingStrategy.Auto
                                },
                            contentAlignment = Alignment.TopCenter
                        ) {
                            RenderOverlayContentSnap(
                                snap = inSnap,
                                s = s,
                                locked = state.isDeviceLocked,
                                clearTopDp = clearTopDp,
                                interactive = true,
                                realMap = realMap,
                                camCenterYDp = exactCamCenterYDp,
                                camOffsetXDp = exactCamOffsetXDp
                            )
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun RenderOverlayContentSnap(
    snap: OverlayContentSnap,
    s: NovaSettings,
    locked: Boolean,
    clearTopDp: Float,
    interactive: Boolean,
    realMap: RealMapState = RealMapState(),
    camCenterYDp: Float = (clearTopDp - 8f).coerceAtLeast(8f),
    camOffsetXDp: Float = 0f
) {
    val actionHandler: (String, String) -> Unit = if (interactive) {
        { a, arg -> LiveIslandEngine.handleRealAction(snap.kind, a, arg) }
    } else {
        { _, _ -> }
    }
    if (snap.navPinned && snap.kind == ActivityKind.NAV) {
        PinnedNavRouteCard(
            d = snap.data,
            s = s,
            locked = locked,
            isRealOverlay = true,
            clearTopDp = clearTopDp.dp,
            onClose = { if (interactive) LiveIslandEngine.unpinNavRoute() }
        )
        return
    }
    if (snap.vertical) {
        CompactIslandContent(
            kind = snap.kind,
            d = snap.data,
            s = s,
            locked = locked,
            narrow = true,
            isRealOverlay = true,
            leadingOnly = false,
            vertical = true,
            capsuleHeightDp = snap.targetW,
            verticalLengthDp = snap.verticalLengthDp
        )
        return
    }
    when (snap.mode) {
        IslandMode.COMPACT -> CompactIslandContent(
            kind = snap.kind,
            d = snap.data,
            s = s,
            locked = locked,
            narrow = snap.narrow,
            isRealOverlay = true,
            leadingOnly = snap.leadingOnly,
            capsuleHeightDp = snap.targetH
        )
        IslandMode.GLANCE -> GlanceIslandContent(
            kind = snap.kind,
            d = snap.data,
            s = s,
            locked = locked,
            isRealOverlay = true,
            capsuleHeightDp = snap.targetH
        )
        IslandMode.MEDIUM -> MediumIslandContent(
            kind = snap.kind,
            d = snap.data,
            s = s,
            clearTopDp = clearTopDp.dp,
            onAction = actionHandler,
            isRealOverlay = true,
            locked = locked
        )
        IslandMode.BANNER, IslandMode.EXPANDED -> {
            if (snap.mode == IslandMode.BANNER && snap.isMedium) {
                MediumIslandContent(
                    kind = snap.kind,
                    d = snap.data,
                    s = s,
                    clearTopDp = clearTopDp.dp,
                    onAction = actionHandler,
                    isRealOverlay = true,
                    locked = locked
                )
            } else {
                ExpandedIslandContent(
                    kind = snap.kind,
                    d = snap.data,
                    s = s,
                    locked = locked,
                    fullControls = snap.mode == IslandMode.EXPANDED,
                    realMapState = if (realMap.hasRealLocationForOverlay) "mine" else "off",
                    clearTopDp = clearTopDp.dp,
                    onAction = actionHandler,
                    onSeekMusic = { if (interactive) LiveIslandEngine.seekRealMusic(it) },
                    onReplyDraftChange = { if (interactive) LiveIslandEngine.updateReplyDraft(it) },
                    isRealOverlay = true,
                    realMapLat = realMap.lat,
                    realMapLng = realMap.lng,
                    realMapFailed = realMap.mapFailed,
                    realMapRetryKey = realMap.retryToken,
                    onRealMapFailed = { reason -> RealMapLocationTracker.markMapUnavailable(reason) },
                    camCenterYDp = camCenterYDp.dp,
                    camOffsetXDp = camOffsetXDp.dp
                )
            }
        }
        else -> {}
    }
}
