package com.example

import android.Manifest
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.Screen
import com.example.overlay.CompanionAccess
import com.example.overlay.HeadsUpSuppressionController
import com.example.overlay.NovaNotificationListenerService
import com.example.overlay.NovaPermissions
import com.example.overlay.OverlayCoordinator
import com.example.overlay.RealMapLocationTracker
import com.example.state.BackdropKind
import com.example.state.NovaUiState
import com.example.state.NovaViewModel
import com.example.ui.components.LocalReduceMotion
import com.example.ui.components.NovaBottomNav
import com.example.ui.components.NovaToast
import com.example.ui.components.WhatsNewPopupDialog
import com.example.ui.island.NovaIslandOverlay
import com.example.ui.motion.LumaMotion
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.ActivitiesScreen
import com.example.ui.screens.AnimationScreen
import com.example.ui.screens.NotificationReportScreen
import com.example.ui.screens.AppSelectionScreen
import com.example.ui.screens.AppearanceScreen
import com.example.ui.screens.BackdropOverlay
import com.example.ui.screens.CustomizeScreen
import com.example.ui.screens.DeliveryAppsScreen
import com.example.ui.screens.DemoCentreScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LivePreviewScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.NovaSheetHost
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PermissionsScreen
import com.example.ui.screens.PositionSizeScreen
import com.example.ui.screens.ProblemReportScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.StopDoublePopupsScreen
import com.example.ui.screens.StoryScreen
import com.example.ui.screens.VideoCallScreen
import com.example.ui.screens.WhatsNewScreen
import com.example.ui.theme.NovaColors
import com.example.ui.theme.NovaTheme

class MainActivity : ComponentActivity() {
    private val vm: NovaViewModel by viewModels()

    // Android's own "Choose a device" list for the optional Companion link (Hide system pop-ups)
    private val companionLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) {
        HeadsUpSuppressionController.sync(applicationContext)
        if (CompanionAccess.isAssociated(applicationContext)) vm.showToast("Linked. Hide system pop-ups can work now")
    }

    override fun onDestroy() {
        CompanionAccess.launchChooser = null
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CompanionAccess.launchChooser = { sender ->
            companionLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(sender).build())
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        setContent {
            NovaTheme {
                NovaIslandApp(vm)
            }
        }
    }
}

@Composable
fun NovaIslandApp(vm: NovaViewModel) {
    val state by vm.ui.collectAsStateWithLifecycle()
    val isRealOverlayActive by OverlayCoordinator.isRealOverlayActive.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE

    var isAppForeground by remember { mutableStateOf(true) }
    var resumeTick by remember { mutableIntStateOf(0) }
    var askedPostNotifOnce by remember { mutableStateOf(false) }
    var askedNearbyOnce by remember { mutableStateOf(false) }
    var askedPhoneOnce by remember { mutableStateOf(false) }
    var askedAnswerOnce by remember { mutableStateOf(false) }
    var askedApproxLocOnce by remember { mutableStateOf(false) }

    val approxLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.onApproxLocationPermissionResult(granted)
        if (!granted && askedApproxLocOnce) {
            vm.showToast("Approximate location can be changed in App info")
        }
        askedApproxLocOnce = true
    }

    val postNotifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.refreshPermissionStatuses()
        if (!granted && askedPostNotifOnce) {
            vm.showToast("Notification permission can be changed in Android settings")
        }
        askedPostNotifOnce = true
    }

    val nearbyPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.onNearbyPermissionResult(granted)
        if (!granted && askedNearbyOnce) {
            vm.showToast("Nearby devices permission can be changed in App info")
        }
        askedNearbyOnce = true
    }

    val phoneStatePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.onPhonePermissionResult(granted)
        if (!granted && askedPhoneOnce) {
            vm.showToast("Phone permission can be changed in App info")
        }
        askedPhoneOnce = true
    }

    val answerCallsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.onAnswerPermissionResult(granted)
        if (!granted && askedAnswerOnce) {
            vm.showToast("Answer calls permission can be changed in App info")
        }
        askedAnswerOnce = true
    }

    val recordAudioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.onRecordAudioPermissionResult(granted)
    }

    LaunchedEffect(isLandscape) {
        vm.setLandscape(isLandscape)
    }

    LaunchedEffect(
        isAppForeground,
        isRealOverlayActive,
        state.screen,
        state.preview,
        state.activities,
        state.inVideoCall,
        state.backdrop
    ) {
        vm.syncRealOverlayInAppState(isAppForeground)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isAppForeground = true
                    resumeTick++
                    OverlayCoordinator.clearBootSuppression()
                    RealMapLocationTracker.onAppForegrounded(context)
                    NovaNotificationListenerService.instance?.refreshObservedChannels()
                    HeadsUpSuppressionController.sync(context)
                    vm.refreshPermissionStatuses()
                    vm.syncRealOverlayInAppState(true)
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isAppForeground = false
                    RealMapLocationTracker.onAppBackgrounded(context)
                    vm.syncRealOverlayInAppState(false)
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.settingsLoaded, state.screen, state.activeSheet) {
        vm.maybeTriggerWhatsNewOnHome()
    }

    val canHandleBack = state.whatsNewPopup != null ||
        state.activeSheet != null ||
        state.inVideoCall ||
        state.backdrop != BackdropKind.NOVA ||
        state.openKind != null ||
        (state.screen == Screen.ONBOARDING && state.obStep > 0) ||
        (state.screen == Screen.STORY && !state.storyFirstRun) ||
        (!state.screen.isMainTab() && state.screen != Screen.SPLASH && state.screen != Screen.ONBOARDING && state.screen != Screen.STORY)

    BackHandler(enabled = canHandleBack) {
        vm.goBack()
    }

    val showNav = !state.inVideoCall &&
        state.backdrop == BackdropKind.NOVA &&
        state.screen != Screen.SPLASH &&
        state.screen != Screen.STORY &&
        state.screen != Screen.ONBOARDING

    val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().value
    // In portrait on screens with StageBox, let the island sit cleanly inside the top area (just below status bar inset if large, or right at topSafe)
    val islandTopOffset = if (isLandscape) 0f else (statusTopDp * 0.2f).coerceAtMost(8f)

    val effectiveReduce = remember(state.settings.reduce, resumeTick) {
        LumaMotion.isReduceMotion(context, state.settings)
    }

    CompositionLocalProvider(LocalReduceMotion provides effectiveReduce) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NovaColors.Screen)
    ) {
        // Main screens driven strictly by LumaMotion (arriving moves, leaving fades + scales to 0.985;
        // under Reduce Motion: pure 120 ms crossfade with zero movement)
        AnimatedContent(
            targetState = state.screen,
            transitionSpec = {
                LumaMotion.screenTransition(state.transition, effectiveReduce)
            },
            label = "novaScreen",
            modifier = Modifier.fillMaxSize()
        ) { screen ->
            ScreenRouter(
                screen = screen,
                state = state,
                vm = vm,
                reduceMotion = effectiveReduce,
                onRequestAudioPerm = { recordAudioPermLauncher.launch(Manifest.permission.RECORD_AUDIO) }
            )
        }

        // Bottom fade behind floating portrait nav (adapts to Light & Dark theme)
        if (showNav && !isLandscape) {
            val navBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(navBottomDp + 114.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.32f to NovaColors.Screen.copy(alpha = 0.72f),
                            0.58f to NovaColors.Screen.copy(alpha = 0.96f),
                            1f to NovaColors.Screen
                        )
                    )
            )
        }

        // Sample backdrops (Home screen / Reading / Locked)
        BackdropOverlay(
            backdrop = state.backdrop,
            onUnlock = { vm.unlockFromSampleLockScreen() },
            onExit = { vm.setBackdrop(BackdropKind.NOVA) }
        )

        // Full-screen sample video call (minimizes into island on back / swipe up)
        if (state.inVideoCall) {
            VideoCallScreen(state = state, vm = vm)
        }

        // Floating pill nav bar (portrait) / vertical side rail (landscape)
        NovaBottomNav(
            activeTab = state.screen.parentTab(),
            visible = showNav,
            landscape = isLandscape,
            onSelectTab = { vm.go(it) },
            modifier = if (isLandscape) {
                Modifier.align(Alignment.CenterEnd)
            } else {
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp)
            }
        )

        // Toast pill
        NovaToast(
            message = state.toast?.message,
            actionLabel = state.toast?.actionLabel,
            onAction = {
                val act = state.toast?.action
                vm.dismissToast()
                act?.invoke()
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (showNav && !isLandscape) 94.dp else 32.dp)
        )

        // Modal bottom sheets (Permissions, Restricted settings, Battery guide, Troubleshooting, Reset, Info, Real map)
        NovaSheetHost(
            state = state,
            vm = vm,
            onRequestPermissionAction = { permId ->
                when (permId) {
                    "overlay" -> {
                        if (!NovaPermissions.openOverlaySettings(context)) {
                            vm.showToast("Could not open overlay settings on this phone")
                        }
                    }
                    "access" -> {
                        if (!NovaPermissions.openAccessibilitySettings(context)) {
                            vm.showToast("Could not open Accessibility settings on this phone")
                        }
                    }
                    "battery" -> {
                        val already = state.isPermGranted("battery")
                        if (!NovaPermissions.openBatteryOptimization(context, alreadyGranted = already)) {
                            vm.showToast("Could not open battery settings on this phone")
                        }
                    }
                    "post" -> {
                        val already = state.isPermGranted("post")
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !already && !askedPostNotifOnce) {
                            postNotifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            if (!NovaPermissions.openAppNotificationSettings(context)) {
                                vm.showToast("Could not open notification settings on this phone")
                            }
                        }
                    }
                    "nearby" -> {
                        val already = state.isPermGranted("nearby")
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !already && !askedNearbyOnce) {
                            nearbyPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        } else {
                            if (!NovaPermissions.openAppInfoSettings(context)) {
                                vm.showToast("Could not open App info on this phone")
                            }
                        }
                    }
                    "notif" -> {
                        if (!NovaPermissions.openNotificationListenerSettings(context)) {
                            vm.showToast("Could not open Notification access on this phone")
                        }
                    }
                    "phone" -> {
                        val already = state.isPermGranted("phone")
                        if (!already && !askedPhoneOnce) {
                            phoneStatePermLauncher.launch(Manifest.permission.READ_PHONE_STATE)
                        } else {
                            if (!NovaPermissions.openAppInfoSettings(context)) {
                                vm.showToast("Could not open App info on this phone")
                            }
                        }
                    }
                    "answer" -> {
                        val already = state.isPermGranted("answer")
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !already && !askedAnswerOnce) {
                            answerCallsPermLauncher.launch(Manifest.permission.ANSWER_PHONE_CALLS)
                        } else {
                            if (!NovaPermissions.openAppInfoSettings(context)) {
                                vm.showToast("Could not open App info on this phone")
                            }
                        }
                    }
                    "location" -> {
                        if (NovaPermissions.isApproxLocationGranted(context)) {
                            vm.onApproxLocationPermissionResult(true)
                        } else {
                            approxLocationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                    }
                }
            },
            onOpenAppInfo = {
                if (!NovaPermissions.openAppInfoSettings(context)) {
                    vm.showToast("Could not open App info on this phone")
                }
            }
        )

        // The in-app demo island lives inside DemoPhoneCard on Home, Live preview, Appearance,
        // Position and size, Animation, and Demo centre—never at the top of the real screen.
        // Only full-screen sample takeovers (Onboarding, Sample Backdrop, Sample Video Call) draw here.
        val showFullscreenDemoOverlay = state.screen == Screen.ONBOARDING ||
            state.backdrop != BackdropKind.NOVA ||
            state.inVideoCall

        if (showFullscreenDemoOverlay) {
            NovaIslandOverlay(
                state = state,
                vm = vm,
                topSafeDp = islandTopOffset,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Automatic once-per-update What's New pop-up (and debug-only preview)
        state.whatsNewPopup?.let { entry ->
            WhatsNewPopupDialog(
                entry = entry,
                onSelectItem = { item -> vm.openReleaseNoteItem(item) },
                onDismiss = { vm.dismissWhatsNewPopup() }
            )
        }
    }
    }
}

@Composable
private fun ScreenRouter(
    screen: Screen,
    state: NovaUiState,
    vm: NovaViewModel,
    reduceMotion: Boolean,
    onRequestAudioPerm: () -> Unit
) {
    when (screen) {
        Screen.SPLASH -> SplashScreen(
            reduceMotion = reduceMotion,
            onContinue = { vm.finishSplash() }
        )
        Screen.STORY -> StoryScreen(
            firstRun = state.storyFirstRun,
            onContinue = { vm.completeStory() }
        )
        Screen.ONBOARDING -> OnboardingScreen(state = state, vm = vm)
        Screen.HOME -> HomeScreen(state = state, vm = vm)
        Screen.LIVE -> LivePreviewScreen(state = state, vm = vm)
        Screen.APPEARANCE -> AppearanceScreen(state = state, vm = vm)
        Screen.CUSTOMIZE -> CustomizeScreen(state = state, vm = vm, onRequestAudioPerm = onRequestAudioPerm)
        Screen.POSITION -> PositionSizeScreen(state = state, vm = vm)
        Screen.MOTION -> AnimationScreen(state = state, vm = vm)
        Screen.ACTIVITIES -> ActivitiesScreen(state = state, vm = vm)
        Screen.NOTIFICATIONS -> NotificationsScreen(state = state, vm = vm)
        Screen.STOP_DOUBLE_POPUPS -> StopDoublePopupsScreen(state = state, vm = vm)
        Screen.DELIVERY_APPS -> DeliveryAppsScreen(state = state, vm = vm)
        Screen.NOTIFICATION_REPORT -> NotificationReportScreen(state = state, vm = vm)
        Screen.APPS -> AppSelectionScreen(state = state, vm = vm)
        Screen.PERMISSIONS -> PermissionsScreen(state = state, vm = vm)
        Screen.DEMOS -> DemoCentreScreen(state = state, vm = vm)
        Screen.PREFERENCES -> SettingsScreen(state = state, vm = vm)
        Screen.ABOUT -> AboutScreen(state = state, vm = vm)
        Screen.PROBLEM_REPORT -> ProblemReportScreen(state = state, vm = vm)
        Screen.WHATS_NEW -> WhatsNewScreen(state = state, vm = vm)
    }
}
