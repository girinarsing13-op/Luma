package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CameraPosition
import com.example.model.IslandBgStyle
import com.example.model.IslandBorderStyle
import com.example.model.IslandGlowStyle
import com.example.model.MotionPreset
import com.example.model.Screen
import com.example.state.NovaUiState
import com.example.state.NovaViewModel
import com.example.ui.components.DemoPhoneCard
import com.example.ui.components.NovaButton
import com.example.ui.components.NovaCard
import com.example.ui.components.NovaDivider
import com.example.ui.components.NovaRow
import com.example.ui.components.NovaSectionHeader
import com.example.ui.components.NovaSegmented
import com.example.ui.components.NovaSlider
import com.example.ui.components.NovaStepper
import com.example.ui.components.LocalReduceMotion
import com.example.ui.components.NovaSubHeader
import com.example.ui.components.NovaSwitchRow
import com.example.ui.components.lumaHighlightAnchor
import com.example.ui.motion.LumaMotion
import com.example.ui.motion.lumaPressDip
import com.example.ui.motion.lumaStaggerEnter
import com.example.ui.theme.InterDisplayFontFamily
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.NovaColors
import kotlin.math.PI
import kotlin.math.abs

@Composable
fun AppearanceScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val s = state.settings
    val curPreview = state.preview?.mode ?: "live"

    val scroll = rememberScrollState()
    val reduceMotion = LocalReduceMotion.current
    val collapse = (scroll.value / 160f).coerceIn(0f, 1f)

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 50.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Appearance",
                color = NovaColors.Fg,
                fontFamily = InterDisplayFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
                lineHeight = 37.sp,
                letterSpacing = (-0.9).sp,
                modifier = Modifier.graphicsLayer {
                    if (!reduceMotion && collapse > 0.001f) {
                        val sc = 1f - 0.08f * collapse
                        scaleX = sc
                        scaleY = sc
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        alpha = 1f - 0.14f * collapse
                    }
                }
            )
            NovaSegmented(
                options = listOf(
                    "live" to "Live",
                    "idle" to "Idle",
                    "compact" to "Compact",
                    "medium" to "Medium",
                    "split" to "Split",
                    "expanded" to "Open"
                ),
                selectedKey = curPreview,
                onSelect = { vm.setPreviewMode(it) },
                compactText = true
            )
        }
        DemoPhoneCard(state = state, vm = vm, includeTopStatusSpace = false)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NovaSectionHeader("Placement")
            NovaCard(modifier = Modifier.lumaStaggerEnter(0)) {
                NovaRow(
                    iconName = "target",
                    title = "Position and size",
                    subtitle = "Fit the Live Capsule over your camera",
                    showArrow = true,
                    onClick = { vm.go(Screen.POSITION) },
                    modifier = Modifier.testTag("appearance_position_row")
                )
                NovaDivider()
                NovaRow(
                    iconName = "sliders",
                    title = "Customize music, lyrics & activities",
                    subtitle = "Waves, LRCLIB lyrics, gestures & activity order",
                    showArrow = true,
                    onClick = { vm.go(Screen.CUSTOMIZE) },
                    modifier = Modifier.testTag("appearance_customize_row")
                )
            }

            NovaSectionHeader("Size when active")
            NovaCard(modifier = Modifier.lumaStaggerEnter(1)) {
                NovaSlider(
                    label = "Active width",
                    valueText = "${s.compactW} dp",
                    value = s.compactW,
                    min = 128,
                    max = 240,
                    onValueChange = { v -> vm.updateSliderWithAutoPreview("compactW") { it.copy(compactW = v) } }
                )
                NovaDivider()
                NovaSlider(
                    label = "Extra height when open",
                    valueText = "${s.expandedPad} dp",
                    value = s.expandedPad,
                    min = 0,
                    max = 40,
                    onValueChange = { v -> vm.updateSliderWithAutoPreview("expandedPad") { it.copy(expandedPad = v) } }
                )
                NovaDivider()
                NovaSlider(
                    label = "Inner content padding",
                    valueText = "${s.expandedInset} dp",
                    value = s.expandedInset,
                    min = 12,
                    max = 28,
                    onValueChange = { v -> vm.updateSliderWithAutoPreview("expandedPad") { it.copy(expandedInset = v) } }
                )
            }

            NovaSectionHeader("Surface")
            NovaCard(modifier = Modifier.lumaStaggerEnter(2)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("Background style", color = NovaColors.Fg, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                    NovaSegmented(
                        options = IslandBgStyle.entries.map { it.key to it.label },
                        selectedKey = s.bg.key,
                        onSelect = { k -> vm.updateSettings { it.copy(bg = IslandBgStyle.fromKey(k)) } }
                    )
                }
                NovaDivider()
                NovaSlider(
                    label = "Opacity",
                    valueText = "${s.opacity}%",
                    value = s.opacity,
                    min = 35,
                    max = 100,
                    onValueChange = { v -> vm.updateSettings { it.copy(opacity = v) } }
                )
                NovaDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("Border", color = NovaColors.Fg, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                    NovaSegmented(
                        options = IslandBorderStyle.entries.map { it.key to it.label },
                        selectedKey = s.border.key,
                        onSelect = { k -> vm.updateSettings { it.copy(border = IslandBorderStyle.fromKey(k)) } }
                    )
                }
                NovaDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("Ambient glow", color = NovaColors.Fg, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                    NovaSegmented(
                        options = IslandGlowStyle.entries.map { it.key to it.label },
                        selectedKey = s.islandGlow.key,
                        onSelect = { k -> vm.updateSettings { it.copy(islandGlow = IslandGlowStyle.fromKey(k)) } }
                    )
                }
            }

            NovaSectionHeader("Content")
            NovaCard {
                NovaSlider(
                    label = "Icon size",
                    valueText = "${s.iconK}%",
                    value = s.iconK,
                    min = 80,
                    max = 125,
                    step = 5,
                    onValueChange = { v -> vm.updateSettings { it.copy(iconK = v) } }
                )
                NovaDivider()
                NovaSlider(
                    label = "Text size",
                    valueText = "${s.textK}%",
                    value = s.textK,
                    min = 85,
                    max = 120,
                    step = 5,
                    onValueChange = { v -> vm.updateSliderWithAutoPreview("textK") { it.copy(textK = v) } }
                )
            }

            NovaSectionHeader("Motion")
            NovaCard {
                NovaRow(
                    iconName = "pulse",
                    title = "Animation",
                    subtitle = "Style, speed and intensity",
                    showArrow = true,
                    onClick = { vm.go(Screen.MOTION) },
                    modifier = Modifier.testTag("appearance_motion_row")
                )
            }

            NovaButton(
                text = "Reset appearance",
                iconName = "replay",
                block = true,
                onClick = { vm.resetAppearance() },
                modifier = Modifier.testTag("reset_appearance_button")
            )
        }
    }
}

@Composable
fun PositionSizeScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val s = state.settings
    val curPreview = state.preview?.mode ?: "live"

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaSubHeader("Position and size", onBack = { vm.goBack() })
        DemoPhoneCard(state = state, vm = vm, includeTopStatusSpace = false)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NovaSegmented(
                options = listOf(
                    "idle" to "Idle",
                    "compact" to "Compact",
                    "medium" to "Medium",
                    "expanded" to "Open",
                    "live" to "Live"
                ),
                selectedKey = curPreview,
                onSelect = { vm.setPreviewMode(it) },
                compactText = true
            )

            NovaSectionHeader("Camera cutout")
            NovaSegmented(
                options = CameraPosition.entries.map { it.key to it.label },
                selectedKey = s.cam.key,
                onSelect = { k -> vm.updateSettings { it.copy(cam = CameraPosition.fromKey(k)) } }
            )
            Text(
                text = "Pick where your camera hole is, then use the arrows until the Live Capsule covers it.",
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            NovaSectionHeader("Position", actionLabel = "Snap to camera", onAction = { vm.snapToCamera() })
            val offXText = if (s.offX == 0) "On camera" else "${abs(s.offX)} dp ${if (s.offX < 0) "left" else "right"}"
            NovaCard(modifier = Modifier.lumaStaggerEnter(0)) {
                NovaStepper(
                    label = "Horizontal position",
                    valueText = offXText,
                    value = s.offX,
                    min = -60,
                    max = 60,
                    onValueChange = { v -> vm.updateSettings { it.copy(offX = v) } }
                )
                NovaDivider()
                NovaStepper(
                    label = "Vertical position",
                    valueText = "${s.offY} dp",
                    value = s.offY,
                    min = 0,
                    max = 40,
                    onValueChange = { v -> vm.updateSettings { it.copy(offY = v) } }
                )
            }

            NovaSectionHeader("Sideways (landscape) position")
            NovaCard(
                modifier = Modifier
                    .lumaStaggerEnter(1)
                    .lumaHighlightAnchor("position_sideways", state.highlightAnchor)
            ) {
                NovaStepper(
                    label = "Along the edge",
                    valueText = if (s.landAlong == 0) "On camera" else "${abs(s.landAlong)} dp ${if (s.landAlong < 0) "up" else "down"}",
                    value = s.landAlong,
                    min = -80,
                    max = 80,
                    onValueChange = { v ->
                        com.example.overlay.PositionGuide.flash()
                        vm.updateSettings { it.copy(landAlong = v) }
                    },
                    modifier = Modifier.testTag("position_land_along_stepper")
                )
                NovaDivider()
                NovaStepper(
                    label = "Distance from the edge",
                    valueText = "${s.landInset} dp",
                    value = s.landInset,
                    min = -24,
                    max = 24,
                    onValueChange = { v ->
                        com.example.overlay.PositionGuide.flash()
                        vm.updateSettings { it.copy(landInset = v) }
                    },
                    modifier = Modifier.testTag("position_land_inset_stepper")
                )
            }
            Text(
                text = "Size is the same as portrait, turned on its side. Only the position here is separate.",
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            NovaSectionHeader("Size")
            NovaCard {
                NovaStepper(
                    label = "Width",
                    valueText = "${s.idleW} dp",
                    value = s.idleW,
                    min = 60,
                    max = 170,
                    onValueChange = { v -> vm.updateSliderWithAutoPreview("idleW") { it.copy(idleW = v) } }
                )
                NovaDivider()
                NovaStepper(
                    label = "Height",
                    valueText = "${s.height} dp",
                    value = s.height,
                    min = 24,
                    max = 52,
                    onValueChange = { v -> vm.updateSettings { it.copy(height = v) } }
                )
            }
            Text(
                text = "Width and height are shared and change both portrait and landscape on purpose.",
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            NovaSectionHeader("General")
            NovaCard {
                NovaSlider(
                    label = "Edge rounding",
                    valueText = "${s.radius} dp",
                    value = s.radius,
                    min = 6,
                    max = 30,
                    onValueChange = { v -> vm.updateSettings { it.copy(radius = v) } }
                )
                NovaDivider()
                NovaSlider(
                    label = "Maximum popup width",
                    valueText = "${s.popupW}%",
                    value = s.popupW,
                    min = 80,
                    max = 100,
                    onValueChange = { v -> vm.updateSliderWithAutoPreview("popupW") { it.copy(popupW = v) } }
                )
                NovaDivider()
                NovaSwitchRow(
                    title = "Move status icons aside",
                    subtitle = "Leaves space for time and battery beside the Live Capsule",
                    checked = s.reflow,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(reflow = v) } }
                )
            }
            Text(
                text = "System status icons (clock, Wi-Fi, battery) are drawn on a higher system layer by Android and may appear over the expanded capsule on some phones.",
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            NovaButton(
                text = "Reset position and size",
                iconName = "replay",
                block = true,
                onClick = { vm.resetPosition() },
                modifier = Modifier.testTag("reset_position_button")
            )
        }
    }
}

@Composable
fun AnimationScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val s = state.settings
    val sp = s.springParams()

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaSubHeader("Animation", onBack = { vm.goBack() })
        DemoPhoneCard(state = state, vm = vm, includeTopStatusSpace = false)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NovaButton(
                text = "Play morph sequence",
                iconName = "play",
                primary = true,
                block = true,
                onClick = { vm.playMorphSequence() },
                modifier = Modifier.testTag("play_morph_sequence_button")
            )

            val reduceMotion = LocalReduceMotion.current
            NovaSectionHeader("Style")
            Column(
                modifier = Modifier.lumaHighlightAnchor("motion_style", state.highlightAnchor),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MotionPreset.entries.chunked(2).forEachIndexed { rowIdx, pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .lumaStaggerEnter(rowIdx),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { preset ->
                            val selected = s.style == preset
                            val shape = RoundedCornerShape(20.dp)
                            val interaction = remember { MutableInteractionSource() }
                            val borderColor by animateColorAsState(
                                targetValue = if (selected) NovaColors.AppAccent else Color.Transparent,
                                animationSpec = LumaMotion.micro(reduceMotion),
                                label = "presetBorder"
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .lumaPressDip(interaction)
                                    .clip(shape)
                                    .background(NovaColors.Surface1)
                                    .border(2.dp, borderColor, shape)
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = LocalIndication.current,
                                        onClick = { vm.selectMotionPreset(preset) }
                                    )
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = preset.title,
                                    color = NovaColors.Fg,
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = preset.note,
                                    color = NovaColors.Fg2,
                                    fontFamily = InterFontFamily,
                                    fontSize = 12.5.sp,
                                    lineHeight = 16.5.sp
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }

            // Live spring response curve over 1.2s (matching HTML PARTS.curve())
            NovaCard(padded = true, modifier = Modifier.lumaStaggerEnter(2)) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .semantics { contentDescription = "Spring curve over 1.2 seconds" }
                ) {
                    val sx = size.width / 360f
                    val sy = size.height / 100f
                    drawLine(NovaColors.Line2, Offset(0f, 24f * sy), Offset(size.width, 24f * sy), strokeWidth = 1.dp.toPx())
                    drawLine(NovaColors.Line2, Offset(0f, 90f * sy), Offset(size.width, 90f * sy), strokeWidth = 1.dp.toPx())

                    val w = (2.0 * PI / sp.response.coerceAtLeast(0.05f)).toFloat()
                    val k = w * w
                    val c = 2f * sp.damping * w
                    var x = 0f
                    var v = 0f
                    val path = Path().apply { moveTo(0f, 90f * sy) }
                    for (i in 1..360) {
                        v += (k * (1f - x) - c * v) / 300f
                        x += v / 300f
                        path.lineTo(i * sx, (90f - x * 66f) * sy)
                    }
                    drawPath(
                        path = path,
                        color = NovaColors.AppAccent,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Response %.2f s".format(sp.response),
                        color = NovaColors.Fg,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp
                    )
                    Text(
                        text = "Damping %.2f · 1.2 s shown".format(sp.damping),
                        color = NovaColors.Fg3,
                        fontSize = 13.5.sp
                    )
                }
            }

            NovaCard {
                val speedText = "%.2f".format(s.speed / 100f).let { if (it.endsWith("0")) it.dropLast(1) else it } + "×"
                NovaSlider(
                    label = "Speed",
                    valueText = speedText,
                    value = s.speed,
                    min = 50,
                    max = 200,
                    step = 5,
                    onValueChange = { v -> vm.updateSettings { it.copy(speed = v) } },
                    onValueChangeFinished = { vm.playMorphSequence() }
                )
                NovaDivider()
                NovaSlider(
                    label = "Bounce intensity",
                    valueText = "${s.intensity}%",
                    value = s.intensity,
                    min = 0,
                    max = 150,
                    step = 5,
                    onValueChange = { v -> vm.updateSettings { it.copy(intensity = v) } },
                    onValueChangeFinished = { vm.playMorphSequence() }
                )
            }

            NovaCard {
                NovaSwitchRow(
                    title = "Liquid split",
                    subtitle = "The side bubble pulls away from the pill",
                    checked = s.liquid,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(liquid = v) } }
                )
                NovaDivider()
                NovaSwitchRow(
                    title = "Focus transitions",
                    subtitle = "Content sharpens as it arrives",
                    checked = s.blur,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(blur = v) } }
                )
                NovaDivider()
                NovaSwitchRow(
                    title = "Open new activities",
                    checked = s.autoExpand,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(autoExpand = v) } }
                )
                NovaDivider()
                NovaSwitchRow(
                    title = "Haptic feedback",
                    subtitle = "Short taps on expand, switch, and alerts (muted during camera or mic use)",
                    checked = s.hapticsEnabled,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(hapticsEnabled = v) } }
                )
                NovaDivider()
                NovaSwitchRow(
                    title = "Reduce motion",
                    subtitle = "Replaces springs with short fades (also follows Android Remove animations)",
                    checked = s.reduce,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(reduce = v) } }
                )
            }

            NovaCard {
                NovaSlider(
                    label = "Close an open capsule after",
                    valueText = if (s.autoCollapse == 0) "Never" else "${s.autoCollapse} s",
                    value = s.autoCollapse,
                    min = 0,
                    max = 20,
                    onValueChange = { v -> vm.updateSettings { it.copy(autoCollapse = v) } }
                )
            }

            Text(
                text = "Springs are time based, so they run the same at 60 and 120 Hz.",
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}
