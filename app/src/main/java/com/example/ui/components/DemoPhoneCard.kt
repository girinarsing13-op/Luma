package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CameraPosition
import com.example.model.IslandBgStyle
import com.example.overlay.LiveIslandEngine
import com.example.state.BackdropKind
import com.example.state.DemoOrientation
import com.example.state.IslandMode
import com.example.state.IslandModel
import com.example.state.NovaUiState
import com.example.state.NovaViewModel
import com.example.ui.island.NovaIslandOverlay
import com.example.ui.motion.LumaMotion
import com.example.ui.motion.lumaPressDip
import com.example.ui.theme.InterDisplayFontFamily
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.NovaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

private const val VIRTUAL_PHONE_W = 402f
private const val VIRTUAL_PHONE_H = 872f
private const val PORTRAIT_CLIP_H = 330f
private const val PORTRAIT_SHORT_CLIP_H = 268f

private val AccentBlue = Color(0xFF0A84FF)
private val PhoneBezelBorder = Color(0xFF35383D)

private fun demoStateCaption(model: IslandModel): String {
    val base = when (model.mode) {
        IslandMode.HIDDEN -> "Hidden"
        IslandMode.REST -> "Resting"
        IslandMode.IDLE -> "Idle"
        IslandMode.COMPACT -> when {
            model.third != null -> "Three activities"
            model.second != null -> "Split"
            else -> "Compact"
        }
        IslandMode.MEDIUM -> "Medium"
        IslandMode.BANNER -> "Banner"
        IslandMode.EXPANDED -> "Open"
        IslandMode.GLANCE -> "Glance"
    }
    return if (model.primary != null) "$base · ${model.primary.label}" else base
}

private fun mockupCamCoord(span: Float, cam: CameraPosition): Float = when (cam) {
    CameraPosition.CENTER -> span / 2f
    CameraPosition.LEFT -> 34f
    CameraPosition.RIGHT -> span - 34f
}

/**
 * Interactive in-app Demo Phone card.
 * Displays the real [NovaIslandOverlay] composable scaled inside a dark lock-screen phone mockup
 * with smooth 500ms ease-out portrait/landscape rotation (never rotates the real Activity).
 *
 * When LUMA is enabled and a real live activity exists while no demo is active, shows that live
 * activity as a read-only preview without modifying the real overlay or starting any demo.
 */
@Composable
fun DemoPhoneCard(
    state: NovaUiState,
    vm: NovaViewModel,
    short: Boolean = false,
    compactCustomize: Boolean = false,
    includeTopStatusSpace: Boolean = false,
    modifier: Modifier = Modifier
) {
    val liveState by LiveIslandEngine.state.collectAsState()
    val hasDemo = state.activeList().isNotEmpty() || state.preview != null
    val showLiveMirror = !hasDemo && state.settings.enabled && liveState.activeList().isNotEmpty()

    val keepHiddenPreview = state.preview?.mode == "hidden"
    val displaySettings = if (showLiveMirror) {
        state.settings.copy(
            enabled = true,
            showIdle = true
        )
    } else {
        state.settings.copy(
            enabled = true,
            showIdle = !keepHiddenPreview,
            landAlerts = true
        )
    }
    val displayState = if (showLiveMirror) {
        state.copy(
            settings = displaySettings,
            activities = liveState.activities,
            focus = liveState.focus,
            openKind = liveState.openKind,
            navRoutePinned = liveState.navRoutePinned,
            peek = liveState.peek,
            slideDir = liveState.slideDir,
            backdrop = if (liveState.isDeviceLocked) BackdropKind.LOCK else BackdropKind.NOVA,
            preview = null
        )
    } else {
        state.copy(settings = displaySettings)
    }

    val model = displayState.islandModel()
    val orient = state.demoOrientation
    val isLand = orient != DemoOrientation.PORTRAIT
    val reduceMotion = LocalReduceMotion.current || state.settings.reduce
    val isExpandedOpen = !isLand && (
        model.mode == IslandMode.EXPANDED ||
            model.mode == IslandMode.MEDIUM ||
            model.mode == IslandMode.BANNER
        )

    // Track 90-degree physical turn sweep whenever DemoOrientation changes
    var lastOrient by remember { mutableStateOf(orient) }
    val turnRotation = remember { Animatable(0f) }
    LaunchedEffect(orient, reduceMotion) {
        if (orient != lastOrient) {
            val prev = lastOrient
            lastOrient = orient
            if (reduceMotion) {
                turnRotation.snapTo(0f)
            } else {
                val startDeg = when {
                    prev == DemoOrientation.PORTRAIT && orient == DemoOrientation.LAND_L -> 90f
                    prev == DemoOrientation.PORTRAIT && orient == DemoOrientation.LAND_R -> -90f
                    prev == DemoOrientation.LAND_L && orient == DemoOrientation.PORTRAIT -> -90f
                    prev == DemoOrientation.LAND_R && orient == DemoOrientation.PORTRAIT -> 90f
                    prev == DemoOrientation.LAND_L && orient == DemoOrientation.LAND_R -> -180f
                    prev == DemoOrientation.LAND_R && orient == DemoOrientation.LAND_L -> 180f
                    else -> 0f
                }
                turnRotation.snapTo(startDeg)
                turnRotation.animateTo(
                    targetValue = 0f,
                    animationSpec = LumaMotion.slow(reduce = false)
                )
            }
        }
    }

    val cardShape = RoundedCornerShape(24.dp)
    val outerPadTop = if (includeTopStatusSpace) 50.dp else 4.dp
    val density = LocalDensity.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = outerPadTop,
                bottom = if (compactCustomize) 8.dp else 10.dp
            )
            .clip(cardShape)
            .background(NovaColors.Surface1)
            .padding(
                horizontal = 12.dp,
                vertical = if (compactCustomize) 8.dp else 12.dp
            )
            .testTag("demo_phone_card"),
        verticalArrangement = Arrangement.spacedBy(if (compactCustomize) 6.dp else 10.dp)
    ) {
        // Card Header: state caption (left) + orientation / Rotate 90° control (right)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = demoStateCaption(model),
                color = NovaColors.Fg2,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
                    .testTag("demo_phone_state_caption")
            )

            if (compactCustomize) {
                val rotateInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 28.dp)
                        .lumaPressDip(rotateInteraction)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            interactionSource = rotateInteraction,
                            indication = LocalIndication.current,
                            onClick = { vm.rotateDemo90() }
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .testTag("demo_phone_rotate_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Rotate 90°",
                        color = AccentBlue,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp
                    )
                }
            } else {
                DemoOrientationSegmented(
                    selected = orient,
                    onSelect = { vm.setDemoOrientation(it) }
                )
            }
        }

        // Mockup Phone Stage
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val availW = maxWidth.value.coerceAtLeast(220f)
            val sizeSpec = if (reduceMotion) LumaMotion.instant<androidx.compose.ui.unit.Dp>() else LumaMotion.slow()

            // Portrait target: compact ~150dp sticky card on Customize, or top 330/872 units elsewhere
            val portraitScale: Float
            val portraitVisibleUnits: Float
            if (compactCustomize) {
                portraitVisibleUnits = if (isExpandedOpen) 290f else 250f
                val targetStageH = if (isExpandedOpen) 136f else 112f
                portraitScale = min(targetStageH / portraitVisibleUnits, (availW - 20f) / VIRTUAL_PHONE_W)
            } else {
                portraitScale = min(212f / PORTRAIT_CLIP_H, (availW - 20f) / VIRTUAL_PHONE_W)
                portraitVisibleUnits = if (short && !isExpandedOpen) PORTRAIT_SHORT_CLIP_H else PORTRAIT_CLIP_H
            }
            val portraitW = VIRTUAL_PHONE_W * portraitScale
            val portraitH = portraitVisibleUnits * portraitScale

            // Landscape target: whole phone (872 x 402)
            val landscapeMaxW = if (compactCustomize) 300f else 360f
            val landscapeW = (availW - 4f).coerceAtMost(landscapeMaxW)
            val landscapeScale = landscapeW / VIRTUAL_PHONE_H
            val landscapeH = VIRTUAL_PHONE_W * landscapeScale

            val targetW = if (isLand) landscapeW.dp else portraitW.dp
            val targetH = if (isLand) landscapeH.dp else portraitH.dp

            val animW by animateDpAsState(
                targetValue = targetW,
                animationSpec = sizeSpec,
                label = "demoPhoneW"
            )
            val animH by animateDpAsState(
                targetValue = targetH,
                animationSpec = sizeSpec,
                label = "demoPhoneH"
            )

            val virtualW = if (isLand) VIRTUAL_PHONE_H else VIRTUAL_PHONE_W
            val virtualH = if (isLand) VIRTUAL_PHONE_W else VIRTUAL_PHONE_H
            val curScale = (animW.value / virtualW).coerceIn(0.2f, 1f)
            val vwPx = with(density) { virtualW.dp.roundToPx() }
            val vhPx = with(density) { virtualH.dp.roundToPx() }

            // Clip ONLY on the card's stage container — never clip/mask the scaled or rotated phone itself
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(animH + if (isLand) 8.dp else 0.dp)
                    .clipToBounds(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(animW, animH)
                        .graphicsLayer {
                            rotationZ = turnRotation.value
                        },
                    contentAlignment = Alignment.TopStart
                ) {
                    // Full-size virtual phone (402x872 portrait, 872x402 landscape) scaled from (0,0)
                    Box(
                        modifier = Modifier
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(Constraints.fixed(vwPx, vhPx))
                                val outW = constraints.maxWidth.coerceAtMost((vwPx * curScale).roundToInt().coerceAtLeast(1))
                                val outH = constraints.maxHeight.coerceAtMost((vhPx * curScale).roundToInt().coerceAtLeast(1))
                                layout(outW, outH) {
                                    placeable.place(0, 0)
                                }
                            }
                            .graphicsLayer {
                                scaleX = curScale
                                scaleY = curScale
                                transformOrigin = TransformOrigin(0f, 0f)
                            }
                    ) {
                        MockPhoneWallpaperAndChrome(
                            state = displayState,
                            virtualW = virtualW,
                            virtualH = virtualH,
                            orientation = orient
                        )

                        // The exact same interactive island composable, scaled inside the mockup
                        NovaIslandOverlay(
                            state = displayState,
                            vm = vm,
                            topSafeDp = 0f,
                            isRealMirror = showLiveMirror,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Portrait soft bottom fade into card surface
                if (!isLand) {
                    val fadeHeightFrac = if (compactCustomize && isExpandedOpen) 0.22f else 0.40f
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .fillMaxHeight(fadeHeightFrac)
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.62f to NovaColors.Surface1.copy(alpha = 0.82f),
                                    1f to NovaColors.Surface1
                                )
                            )
                    )
                }
            }
        }

        // Card Footer: interaction hint (left) + Rotate 90° button (right) — compactCustomize puts Rotate 90° in header
        if (!compactCustomize) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tap the pill on the demo phone to interact",
                    color = NovaColors.Fg2,
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                val rotateFooterInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 32.dp)
                        .lumaPressDip(rotateFooterInteraction)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            interactionSource = rotateFooterInteraction,
                            indication = LocalIndication.current,
                            onClick = { vm.rotateDemo90() }
                        )
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("demo_phone_rotate_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Rotate 90°",
                        color = AccentBlue,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun DemoOrientationSegmented(
    selected: DemoOrientation,
    onSelect: (DemoOrientation) -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    val trackShape = RoundedCornerShape(9.dp)
    val itemShape = RoundedCornerShape(7.dp)
    val entries = DemoOrientation.entries
    val selectedIdx = entries.indexOf(selected).coerceAtLeast(0)
    val indicatorPos by animateFloatAsState(
        targetValue = selectedIdx.toFloat(),
        animationSpec = LumaMotion.springSpec(reduceMotion),
        label = "demoOrientInd"
    )

    Box(
        modifier = Modifier
            .height(IntrinsicSize.Min)
            .clip(trackShape)
            .background(NovaColors.Fill)
            .padding(2.dp)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val count = entries.size.coerceAtLeast(1)
            val gapPx = 2.dp.toPx()
            val slotW = ((size.width - gapPx * (count - 1)) / count).coerceAtLeast(1f)
            val x = (indicatorPos * (slotW + gapPx)).coerceIn(0f, (size.width - slotW).coerceAtLeast(0f))
            val r = 7.dp.toPx()
            drawRoundRect(
                color = NovaColors.SegSelected,
                topLeft = Offset(x, 0f),
                size = Size(slotW, size.height),
                cornerRadius = CornerRadius(r, r)
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            entries.forEach { opt ->
                val isSel = opt == selected
                val interaction = remember { MutableInteractionSource() }
                val fg by animateColorAsState(
                    targetValue = if (isSel) NovaColors.Fg else NovaColors.Fg2,
                    animationSpec = LumaMotion.micro(reduceMotion),
                    label = "demoOrientFg"
                )
                Box(
                    modifier = Modifier
                        .lumaPressDip(interaction)
                        .clip(itemShape)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onSelect(opt) }
                        )
                        .semantics {
                            role = Role.Tab
                            this.selected = isSel
                            contentDescription = "Demo phone ${opt.label}"
                        }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                        .testTag("demo_orient_${opt.key}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = opt.label,
                        color = fg,
                        fontFamily = InterFontFamily,
                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 11.5.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun MockPhoneWallpaperAndChrome(
    state: NovaUiState,
    virtualW: Float,
    virtualH: Float,
    orientation: DemoOrientation
) {
    val s = state.settings
    val isLand = orientation != DemoOrientation.PORTRAIT
    val showGlassShapes = s.bg == IslandBgStyle.GLASS || s.opacity < 100
    val clockStr = remember(state.tickCounter / 60L) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }
    val dateStr = remember(state.tickCounter / 60L) {
        SimpleDateFormat("EEEE, d MMM", Locale.getDefault()).format(Date())
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Dark lock-screen radial atmospheric wallpaper & rounded chassis drawn directly on Canvas
        // (no .clip() on the scaled phone, so it never renders blank on any device)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val bodyRadiusPx = 54.dp.toPx()
            val cr = CornerRadius(bodyRadiusPx, bodyRadiusPx)
            drawRoundRect(color = Color(0xFF05070C), cornerRadius = cr)
            drawRoundRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF1B2A44),
                        Color(0xFF0A1020),
                        Color(0xFF05070C)
                    ),
                    center = Offset(size.width * 0.5f, size.height * (if (isLand) 0.32f else 0.24f)),
                    radius = size.width * (if (isLand) 0.72f else 1.15f)
                ),
                cornerRadius = cr
            )
            // Soft luminous horizon veil inside the exact same rounded body
            drawRoundRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF284878).copy(alpha = 0.28f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * (if (isLand) 0.40f else 0.16f)),
                    radius = size.width * 0.55f
                ),
                cornerRadius = cr
            )
            // Crisp phone bezel outline
            val bezelStroke = 4.dp.toPx()
            drawRoundRect(
                color = PhoneBezelBorder,
                topLeft = Offset(bezelStroke / 2f, bezelStroke / 2f),
                size = Size(size.width - bezelStroke, size.height - bezelStroke),
                cornerRadius = CornerRadius((bodyRadiusPx - bezelStroke / 2f).coerceAtLeast(0f), (bodyRadiusPx - bezelStroke / 2f).coerceAtLeast(0f)),
                style = Stroke(width = bezelStroke)
            )
        }

        // Translucent luminous orbs behind the island when Glass or Opacity < 100
        if (showGlassShapes) {
            Box(modifier = Modifier.fillMaxWidth().height(116.dp)) {
                Box(
                    Modifier
                        .offset(x = (virtualW * 0.16f).dp, y = 16.dp)
                        .size(72.dp, 28.dp)
                        .clip(RoundedCornerShape(40.dp))
                        .background(Color(0xFFFF453A).copy(alpha = 0.55f))
                )
                Box(
                    Modifier
                        .offset(x = (virtualW * 0.36f).dp, y = 24.dp)
                        .size(92.dp, 30.dp)
                        .clip(RoundedCornerShape(40.dp))
                        .background(Color(0xFF0A84FF).copy(alpha = 0.55f))
                )
                Box(
                    Modifier
                        .offset(x = (virtualW * 0.58f).dp, y = 14.dp)
                        .size(74.dp, 30.dp)
                        .clip(RoundedCornerShape(40.dp))
                        .background(Color(0xFFBF5AF2).copy(alpha = 0.55f))
                )
                Box(
                    Modifier
                        .offset(x = (virtualW * 0.44f).dp, y = 52.dp)
                        .size(84.dp, 24.dp)
                        .clip(RoundedCornerShape(40.dp))
                        .background(Color(0xFF30D158).copy(alpha = 0.48f))
                )
            }
        }

        // Mock status bar row
        val statusPadStart = when {
            isLand && orientation == DemoOrientation.LAND_L -> 54.dp
            !isLand && s.cam == CameraPosition.LEFT -> 58.dp
            else -> 28.dp
        }
        val statusPadEnd = when {
            isLand && orientation == DemoOrientation.LAND_R -> 54.dp
            !isLand && s.cam == CameraPosition.RIGHT -> 58.dp
            else -> 26.dp
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = statusPadStart, end = statusPadEnd, top = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = clockStr,
                color = Color.White.copy(alpha = 0.92f),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            )
            MockStatusIcons()
        }

        // Lock screen date and bold clock (matching LUMA prototype #mini)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isLand) {
                        Modifier.align(Alignment.Center)
                    } else {
                        Modifier.padding(top = 98.dp)
                    }
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = dateStr,
                color = Color.White.copy(alpha = 0.72f),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (isLand) 18.sp else 18.sp,
                letterSpacing = (-0.2).sp
            )
            Text(
                text = clockStr,
                color = Color.White.copy(alpha = 0.94f),
                fontFamily = InterDisplayFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = if (isLand) 84.sp else 96.sp,
                lineHeight = if (isLand) 88.sp else 100.sp,
                letterSpacing = (-3).sp
            )
        }

        // Physical camera punch-hole cutout moving with rotation + saved CameraPosition
        val camSize = 15f
        val (camCx, camCy) = when (orientation) {
            DemoOrientation.PORTRAIT -> mockupCamCoord(virtualW, s.cam) to (s.offY + s.height / 2f).coerceIn(18f, 34f)
            DemoOrientation.LAND_L -> 22f to (virtualH - mockupCamCoord(virtualH, s.cam))
            DemoOrientation.LAND_R -> (virtualW - 22f) to mockupCamCoord(virtualH, s.cam)
        }
        Box(
            modifier = Modifier
                .offset(x = (camCx - camSize / 2f).dp, y = (camCy - camSize / 2f).dp)
                .size(camSize.dp)
                .clip(CircleShape)
                .background(Color(0xFF040507))
                .border(1.dp, Color(0xFF263042), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1A2A42).copy(alpha = 0.7f))
            )
        }

        // Home bar (landscape only; portrait clips top ~330 units with no home bar)
        if (isLand) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
                    .width(168.dp)
                    .height(5.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.White.copy(alpha = 0.55f))
            )
        }
    }
}

@Composable
private fun MockStatusIcons() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Cellular signal bars + Wi-Fi + Battery drawn crisply on Canvas
        Canvas(modifier = Modifier.size(width = 68.dp, height = 14.dp)) {
            val fg = Color.White.copy(alpha = 0.90f)
            val dim = Color.White.copy(alpha = 0.35f)

            // 4 cellular bars
            val barW = 2.6.dp.toPx()
            val barGap = 1.8.dp.toPx()
            val heights = floatArrayOf(0.35f, 0.55f, 0.78f, 1f)
            for (i in heights.indices) {
                val bh = size.height * 0.78f * heights[i]
                val bx = i * (barW + barGap)
                drawRoundRect(
                    color = fg,
                    topLeft = Offset(bx, size.height - bh - 1.dp.toPx()),
                    size = Size(barW, bh),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
            }

            // Wi-Fi arcs
            val wifiCx = 27.dp.toPx()
            val wifiCy = size.height - 2.dp.toPx()
            drawCircle(fg, radius = 1.3.dp.toPx(), center = Offset(wifiCx, wifiCy))
            val arcStroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
            for (rDp in listOf(4.2f, 7.6f)) {
                val r = rDp.dp.toPx()
                drawArc(
                    color = fg,
                    startAngle = -135f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(wifiCx - r, wifiCy - r),
                    size = Size(r * 2f, r * 2f),
                    style = arcStroke
                )
            }

            // Battery outline + tip + fill
            val batLeft = 41.dp.toPx()
            val batTop = 1.5.dp.toPx()
            val batW = 22.dp.toPx()
            val batH = 11.dp.toPx()
            val batR = 3.dp.toPx()
            drawRoundRect(
                color = dim,
                topLeft = Offset(batLeft, batTop),
                size = Size(batW, batH),
                cornerRadius = CornerRadius(batR, batR),
                style = Stroke(width = 1.2.dp.toPx())
            )
            // Fill (82%)
            val pad = 2.dp.toPx()
            drawRoundRect(
                color = fg,
                topLeft = Offset(batLeft + pad, batTop + pad),
                size = Size((batW - pad * 2f) * 0.82f, batH - pad * 2f),
                cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
            )
            // Battery cap
            drawRoundRect(
                color = dim,
                topLeft = Offset(batLeft + batW + 1.2.dp.toPx(), batTop + batH * 0.28f),
                size = Size(1.8.dp.toPx(), batH * 0.44f),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
        }
    }
}
