package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.os.Build
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.SampleApp
import com.example.model.Screen
import com.example.ui.motion.LumaMotion
import com.example.ui.motion.lumaCardContentReveal
import com.example.ui.motion.lumaPressDip
import com.example.ui.theme.InterDisplayFontFamily
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.NovaColors
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

val LocalReduceMotion = compositionLocalOf { false }

private val GlassDarkTint = Color(0x660E1014)
private val GlassFillGradient = Brush.linearGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.16f),
        Color.White.copy(alpha = 0.05f)
    )
)
private val GlassBorderGradient = Brush.linearGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.28f),
        Color.White.copy(alpha = 0.06f)
    )
)
private val GlassTopHighlight = Color.White.copy(alpha = 0.30f)
private val PrimaryTopHighlight = Color.White.copy(alpha = 0.55f)
private val GlassInactiveFg = Color(0xFFC2C7D0)

/**
 * Glass look for bars, round action buttons, secondary buttons, chips, and segmented controls.
 * Uses a shape-clipped translucent dark tint + top-left-to-bottom-right white gradient,
 * a 1 dp gradient border, and a 1 dp top inner highlight with zero shadow overdraw.
 * On Android 12+ (when Reduce Motion is off), adds a decorative blurred sheen layer inside the
 * surface without blurring content or claiming a true backdrop blur.
 */
fun Modifier.glassSurface(
    shape: Shape,
    enabledAlpha: Float = 1f
): Modifier = this
    .clip(shape)
    .background(GlassDarkTint.copy(alpha = 0.40f * enabledAlpha))
    .background(
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.16f * enabledAlpha),
                Color.White.copy(alpha = 0.05f * enabledAlpha)
            )
        )
    )
    .border(1.dp, GlassBorderGradient, shape)
    .drawWithContent {
        drawContent()
        val strokePx = 1.dp.toPx()
        drawLine(
            color = GlassTopHighlight.copy(alpha = 0.30f * enabledAlpha),
            start = Offset(strokePx, strokePx * 0.5f),
            end = Offset(size.width - strokePx, strokePx * 0.5f),
            strokeWidth = strokePx
        )
    }

@Composable
fun GlassSurface(
    shape: Shape,
    modifier: Modifier = Modifier,
    enabledAlpha: Float = 1f,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable () -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    Box(
        modifier = modifier.glassSurface(shape = shape, enabledAlpha = enabledAlpha),
        contentAlignment = contentAlignment
    ) {
        if (!reduceMotion && enabledAlpha >= 0.9f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.08f),
                            0.48f to Color.White.copy(alpha = 0.02f),
                            1f to Color.Transparent
                        )
                    )
            )
        }
        content()
    }
}

private fun Modifier.primaryTopHighlight(): Modifier = drawWithContent {
    drawContent()
    val strokePx = 1.dp.toPx()
    drawLine(
        color = PrimaryTopHighlight,
        start = Offset(strokePx * 2f, strokePx * 0.5f),
        end = Offset(size.width - strokePx * 2f, strokePx * 0.5f),
        strokeWidth = strokePx
    )
}

@Composable
fun NovaCard(
    modifier: Modifier = Modifier,
    padded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(NovaColors.Surface1)
            .then(if (padded) Modifier.padding(16.dp) else Modifier),
        verticalArrangement = if (padded) Arrangement.spacedBy(14.dp) else Arrangement.Top,
        content = content
    )
}

@Composable
fun NovaDivider(insetStart: Dp = 16.dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = insetStart)
            .height(0.5.dp)
            .background(NovaColors.Line)
    )
}

@Composable
fun NovaSectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    extra: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 0.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = NovaColors.Fg2,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = InterFontFamily
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                color = NovaColors.AppAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = InterFontFamily,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        } else if (extra != null) {
            extra()
        }
    }
}

@Composable
fun NovaHeader(
    title: String,
    showBack: Boolean = false,
    onBack: () -> Unit = {},
    topPadding: Dp = 50.dp,
    collapseFraction: Float = 0f
) {
    if (showBack) {
        NovaSubHeader(title = title, onBack = onBack, topPadding = topPadding)
    } else {
        val reduceMotion = LocalReduceMotion.current
        val clampedCollapse = if (reduceMotion) 0f else collapseFraction.coerceIn(0f, 1f)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = topPadding, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = NovaColors.Fg,
                fontFamily = InterDisplayFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
                lineHeight = 37.sp,
                letterSpacing = (-0.9).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        if (clampedCollapse > 0.001f) {
                            val s = 1f - 0.14f * clampedCollapse
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            alpha = 1f - 0.12f * clampedCollapse
                        }
                    }
            )
        }
    }
}

@Composable
fun NovaSubHeader(
    title: String,
    onBack: () -> Unit,
    topPadding: Dp = 50.dp
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = topPadding, bottom = 4.dp)
            .heightIn(min = 46.dp),
        contentAlignment = Alignment.Center
    ) {
        NovaBackButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.CenterStart)
        )
        Text(
            text = title,
            color = NovaColors.Fg,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 17.sp,
            letterSpacing = (-0.2).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 56.dp)
        )
    }
}

@Composable
fun NovaBackButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(48.dp)
            .lumaPressDip(interaction)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
                role = Role.Button
            )
            .testTag("back_button"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(NovaColors.BackBtnBg)
                .border(0.5.dp, NovaColors.BackBtnBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            NovaIcon("left", size = 18.dp, tint = NovaColors.Fg, contentDescription = "Back")
        }
    }
}

@Composable
fun NovaGlyph(
    iconName: String,
    modifier: Modifier = Modifier,
    tint: Color = NovaColors.AppAccent
) {
    Box(
        modifier = modifier.size(28.dp),
        contentAlignment = Alignment.Center
    ) {
        NovaIcon(iconName, size = 22.dp, tint = tint)
    }
}

@Composable
fun NovaMono(
    app: SampleApp,
    size: Dp = 38.dp,
    cornerRadius: Dp = 12.dp,
    fontSizeSp: Float = 15f
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(app.color),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = app.name.first().toString(),
            color = Color.White,
            fontFamily = InterDisplayFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = fontSizeSp.sp
        )
    }
}

@Composable
fun NovaSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    big: Boolean = false,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val interaction = remember { MutableInteractionSource() }
    val trackW = 51.dp
    val trackH = 31.dp

    // Rule 9 (Secondary action): track color fades in 40 ms after thumb starts (120 ms fade under Reduce Motion)
    val trackColor by animateColorAsState(
        targetValue = if (checked) NovaColors.AppGreen else NovaColors.SwitchTrackOff,
        animationSpec = if (reduceMotion) {
            LumaMotion.reduceFade()
        } else {
            LumaMotion.micro(reduce = false, delayMs = LumaMotion.SWITCH_TRACK_DELAY_MS)
        },
        label = "swTrack"
    )
    // Rules 4, 5, 11: spring thumb (damping 0.72 / stiffness 380) with subtle overshoot and mid-travel stretch
    val thumbProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = LumaMotion.springSpec(reduceMotion),
        label = "swPos"
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .lumaPressDip(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) }
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(trackW, trackH)) {
            val trackRadius = size.height / 2f
            drawRoundRect(
                color = trackColor,
                size = size,
                cornerRadius = CornerRadius(trackRadius, trackRadius)
            )
            val padPx = 2.dp.toPx()
            val restDp = LumaMotion.SWITCH_THUMB_REST_DP
            val p = thumbProgress
            val pClamped = p.coerceIn(0f, 1f)
            // Mid-travel stretch: 27dp -> 33dp wide, 27dp -> 25dp tall (constant volume, <= 12%)
            val midTravel = if (reduceMotion) 0f else (4f * pClamped * (1f - pClamped)).coerceIn(0f, 1f)
            val thumbW = (restDp + (LumaMotion.SWITCH_THUMB_STRETCH_DP - restDp) * midTravel).dp.toPx()
            val thumbH = (restDp - (restDp - LumaMotion.SWITCH_THUMB_STRETCH_H_DP) * midTravel).dp.toPx()
            val travelPx = (size.width - padPx * 2f - restDp.dp.toPx()).coerceAtLeast(0f)
            val centerRestStart = padPx + restDp.dp.toPx() / 2f
            val rawCx = centerRestStart + travelPx * p
            val minCx = 0.8.dp.toPx() + thumbW / 2f
            val maxCx = size.width - 0.8.dp.toPx() - thumbW / 2f
            val cx = rawCx.coerceIn(minCx, maxCx)
            val cy = size.height / 2f
            val left = cx - thumbW / 2f
            val top = cy - thumbH / 2f
            val corner = CornerRadius(thumbH / 2f, thumbH / 2f)

            // Soft elevation shadow drawn strictly in draw phase
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.24f),
                topLeft = Offset(left, top + 1.2.dp.toPx()),
                size = Size(thumbW, thumbH),
                cornerRadius = corner
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(left, top),
                size = Size(thumbW, thumbH),
                cornerRadius = corner
            )
        }
    }
}

@Composable
fun NovaRow(
    iconName: String? = null,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    showArrow: Boolean = false,
    minHeight: Dp = 54.dp,
    lead: (@Composable () -> Unit)? = null,
    subtitleContent: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val clickMod = if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        Modifier
            .lumaPressDip(interaction)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick
            )
    } else Modifier

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .then(clickMod)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (lead != null) {
            lead()
        } else if (iconName != null) {
            NovaGlyph(iconName)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = NovaColors.Fg,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 15.5.sp,
                lineHeight = 20.sp
            )
            if (subtitleContent != null) {
                subtitleContent()
            } else if (!subtitle.isNullOrEmpty()) {
                Text(
                    text = subtitle,
                    color = NovaColors.Fg2,
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 17.5.sp
                )
            }
        }
        if (trailing != null) trailing()
        if (showArrow) {
            NovaIcon("right", size = 15.dp, tint = NovaColors.Fg3)
        }
    }
}

@Composable
fun NovaSwitchRow(
    iconName: String? = null,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    NovaRow(
        iconName = iconName,
        title = title,
        subtitle = subtitle,
        modifier = modifier,
        trailing = { NovaSwitch(checked = checked, onCheckedChange = onCheckedChange, label = title) }
    )
}

@Composable
fun NovaButton(
    text: String,
    onClick: () -> Unit,
    primary: Boolean = false,
    small: Boolean = false,
    danger: Boolean = false,
    iconName: String? = null,
    block: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val alpha = if (enabled) 1f else 0.45f
    val bg = when {
        danger -> NovaColors.AppCrit.copy(alpha = 0.14f * alpha)
        primary -> NovaColors.AppAccent.copy(alpha = alpha)
        else -> NovaColors.AppAccentSoft.copy(alpha = 0.16f * alpha)
    }
    val fg = when {
        danger -> NovaColors.AppCrit.copy(alpha = alpha)
        primary -> Color.White.copy(alpha = alpha)
        else -> NovaColors.AppAccent.copy(alpha = alpha)
    }
    val shape = RoundedCornerShape(if (small) 17.dp else 25.dp)
    val visualMinH = if (small) 34.dp else 50.dp
    val hPad = if (small) 14.dp else 20.dp
    val vPad = if (small) 6.dp else 12.dp

    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .then(if (block) Modifier.fillMaxWidth() else Modifier)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .lumaPressDip(interaction, enabled = enabled, squashButton = true)
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                onClick = onClick,
                role = Role.Button
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .then(if (block) Modifier.fillMaxWidth() else Modifier)
                .heightIn(min = visualMinH)
                .clip(shape)
                .background(bg)
                .padding(horizontal = hPad, vertical = vPad),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (iconName != null) {
                NovaIcon(iconName, size = if (small) 15.dp else 17.dp, tint = fg)
            }
            Text(
                text = text,
                color = fg,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (small) 14.sp else 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun NovaRoundButton(
    iconName: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(48.dp)
            .lumaPressDip(interaction)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
                role = Role.Button
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(NovaColors.Fill),
            contentAlignment = Alignment.Center
        ) {
            NovaIcon(iconName, size = 15.dp, tint = NovaColors.Fg, contentDescription = contentDescription)
        }
    }
}

@Composable
fun NovaSegmented(
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    compactText: Boolean = false,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val trackShape = RoundedCornerShape(10.dp)
    val selectedIdx = options.indexOfFirst { it.first == selectedKey }.coerceAtLeast(0)
    val indicatorPos by animateFloatAsState(
        targetValue = selectedIdx.toFloat(),
        animationSpec = LumaMotion.springSpec(reduceMotion),
        label = "segInd"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(trackShape)
            .background(NovaColors.Fill)
            .padding(2.dp)
    ) {
        // Draw-phase gliding selection pill (zero layout re-measure)
        Canvas(modifier = Modifier.matchParentSize()) {
            val count = options.size.coerceAtLeast(1)
            val gapPx = 2.dp.toPx()
            val slotW = ((size.width - gapPx * (count - 1)) / count).coerceAtLeast(1f)
            val x = (indicatorPos * (slotW + gapPx)).coerceIn(0f, (size.width - slotW).coerceAtLeast(0f))
            val r = 8.dp.toPx()
            drawRoundRect(
                color = NovaColors.SegSelected,
                topLeft = Offset(x, 0f),
                size = Size(slotW, size.height),
                cornerRadius = CornerRadius(r, r)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            options.forEach { (key, label) ->
                val selected = key == selectedKey
                val interaction = remember { MutableInteractionSource() }
                val fg by animateColorAsState(
                    targetValue = if (selected) NovaColors.Fg else NovaColors.Fg2,
                    animationSpec = LumaMotion.micro(reduceMotion),
                    label = "segFg"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 34.dp)
                        .lumaPressDip(interaction)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onSelect(key) }
                        )
                        .padding(horizontal = if (compactText) 3.dp else 6.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = fg,
                        fontFamily = InterFontFamily,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = if (compactText) 11.5.sp else 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun NovaSlider(
    label: String,
    valueText: String,
    value: Int,
    min: Int,
    max: Int,
    step: Int = 1,
    onValueChange: (Int) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = NovaColors.Fg,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp
            )
            Text(
                text = valueText,
                color = NovaColors.Fg2,
                fontFamily = InterFontFamily,
                fontSize = 14.sp
            )
        }
        NovaSliderBar(
            value = value,
            min = min,
            max = max,
            step = step,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished
        )
    }
}

@Composable
fun NovaStepper(
    label: String,
    valueText: String,
    value: Int,
    min: Int,
    max: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = NovaColors.Fg,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp
            )
            Text(
                text = valueText,
                color = NovaColors.Fg2,
                fontFamily = InterFontFamily,
                fontSize = 14.sp
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NovaRoundButton(
                iconName = "minus",
                contentDescription = "Decrease $label",
                onClick = { onValueChange((value - 1).coerceIn(min, max)) }
            )
            NovaSliderBar(
                value = value,
                min = min,
                max = max,
                step = 1,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f)
            )
            NovaRoundButton(
                iconName = "plus",
                contentDescription = "Increase $label",
                onClick = { onValueChange((value + 1).coerceIn(min, max)) }
            )
        }
    }
}

@Composable
private fun NovaSliderBar(
    value: Int,
    min: Int,
    max: Int,
    step: Int,
    onValueChange: (Int) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    var widthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    val fraction = ((value - min).toFloat() / (max - min).coerceAtLeast(1)).coerceIn(0f, 1f)
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging && !reduceMotion) 1.07f else 1f,
        animationSpec = LumaMotion.springSpec(reduceMotion),
        label = "sliderThumb"
    )

    fun updateFromX(x: Float) {
        val f = (x / widthPx).coerceIn(0f, 1f)
        val raw = min + f * (max - min)
        val stepped = ((raw - min) / step).roundToInt() * step + min
        onValueChange(stepped.coerceIn(min, max))
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(30.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(min, max, step) {
                detectTapGestures { offset ->
                    updateFromX(offset.x)
                    onValueChangeFinished?.invoke()
                }
            }
            .pointerInput(min, max, step) {
                detectHorizontalDragGestures(
                    onDragStart = { isDragging = true },
                    onDragCancel = { isDragging = false },
                    onDragEnd = {
                        isDragging = false
                        onValueChangeFinished?.invoke()
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        updateFromX(change.position.x)
                    }
                )
            }
    ) {
        val trackH = 4.dp.toPx()
        val cy = size.height / 2f
        val thumbR = 13.dp.toPx()
        val drawThumbR = thumbR * thumbScale
        val usableW = (size.width - thumbR * 2f).coerceAtLeast(1f)
        val thumbCx = thumbR + usableW * fraction

        drawRoundRect(
            color = NovaColors.SwitchTrackOff,
            topLeft = Offset(0f, cy - trackH / 2f),
            size = Size(size.width, trackH),
            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
        )
        drawRoundRect(
            color = NovaColors.AppAccent,
            topLeft = Offset(0f, cy - trackH / 2f),
            size = Size(thumbCx, trackH),
            cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
        )
        // Subtle drop halo under clean Apple white thumb
        drawCircle(
            color = Color.Black.copy(alpha = 0.30f),
            radius = drawThumbR + 1.dp.toPx(),
            center = Offset(thumbCx, cy + 1.5.dp.toPx())
        )
        drawCircle(
            color = Color.White,
            radius = drawThumbR,
            center = Offset(thumbCx, cy)
        )
    }
}

@Composable
fun NovaBadge(
    text: String,
    state: String = "neutral", // "ok", "no", "warn", "neutral"
    modifier: Modifier = Modifier
) {
    val fg = when (state) {
        "ok" -> NovaColors.AppGreen
        "no", "warn" -> NovaColors.AppWarn
        else -> NovaColors.Fg2
    }
    val bg = when (state) {
        "ok" -> NovaColors.AppGreen.copy(alpha = 0.16f)
        "no", "warn" -> NovaColors.AppWarn.copy(alpha = 0.16f)
        else -> NovaColors.Fill
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            color = fg,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            maxLines = 1
        )
    }
}

@Composable
fun NovaProgressRing(
    granted: Int,
    total: Int,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val pct = if (total > 0) granted.toFloat() / total else 0f
    val animPctState = animateFloatAsState(
        targetValue = pct,
        animationSpec = LumaMotion.slow(reduceMotion),
        label = "progressRingPct"
    )
    Box(modifier = modifier.size(44.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 4.5.dp.toPx()
            drawArc(
                color = NovaColors.Fill,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke)
            )
            drawArc(
                color = NovaColors.AppAccent,
                startAngle = -90f,
                sweepAngle = 360f * animPctState.value,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Text(
            text = "$granted/$total",
            color = NovaColors.Fg,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp
        )
    }
}

@Composable
fun NovaTriggerChip(
    iconName: String,
    label: String,
    onClick: () -> Unit,
    pill: Boolean = false,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(if (pill) 30.dp else 14.dp)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .lumaPressDip(interaction)
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
                role = Role.Button
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 40.dp)
                .clip(shape)
                .background(NovaColors.Fill)
                .padding(
                    horizontal = if (pill) 14.dp else 12.dp,
                    vertical = 9.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NovaIcon(iconName, size = 16.dp, tint = NovaColors.AppAccent)
            Text(
                text = label,
                color = NovaColors.Fg,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun NovaTile(
    iconName: String,
    trailingIcon: String,
    title: String,
    subtitle: String,
    active: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(20.dp)
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .lumaPressDip(interaction)
            .clip(shape)
            .background(NovaColors.Surface1)
            .then(if (active) Modifier.border(1.5.dp, NovaColors.AppAccent, shape) else Modifier)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NovaIcon(iconName, size = 20.dp, tint = NovaColors.AppAccent)
            NovaIcon(trailingIcon, size = 15.dp, tint = NovaColors.Fg3)
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = NovaColors.Fg,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = NovaColors.Fg2,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun NovaBottomNav(
    activeTab: Screen?,
    visible: Boolean,
    landscape: Boolean,
    onSelectTab: (Screen) -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    val tabs = remember {
        listOf(
            Triple(Screen.HOME, "home", "Home"),
            Triple(Screen.ACTIVITIES, "pulse", "Activities"),
            Triple(Screen.APPEARANCE, "sliders", "Appearance"),
            Triple(Screen.PREFERENCES, "gear", "Settings")
        )
    }
    val selectedIdx = tabs.indexOfFirst { it.first == activeTab }.coerceAtLeast(0)
    val slideOffset by animateFloatAsState(
        targetValue = if (visible || reduceMotion) 0f else 110f,
        animationSpec = if (visible) LumaMotion.base(reduceMotion) else LumaMotion.leave(LumaMotion.BASE_MS, reduceMotion),
        label = "navSlide"
    )
    val navAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (visible) LumaMotion.base(reduceMotion) else LumaMotion.leave(reduce = reduceMotion),
        label = "navAlpha"
    )
    if (navAlpha <= 0.01f && !visible) return

    val indicatorFraction by animateFloatAsState(
        targetValue = selectedIdx.toFloat(),
        animationSpec = LumaMotion.springSpec(reduceMotion),
        label = "navInd"
    )

    val shape = RoundedCornerShape(31.dp)

    if (!landscape) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .graphicsLayer {
                    translationY = if (reduceMotion) 0f else slideOffset.dp.toPx()
                    alpha = navAlpha
                }
                .height(62.dp)
                .shadow(18.dp, shape, clip = false)
                .clip(shape)
                .background(NovaColors.NavPillBg)
                .border(0.5.dp, NovaColors.NavPillBorder, shape)
                .drawWithContent {
                    drawContent()
                    drawLine(
                        color = Color.White.copy(alpha = 0.14f),
                        start = Offset(24.dp.toPx(), 0.5.dp.toPx()),
                        end = Offset(size.width - 24.dp.toPx(), 0.5.dp.toPx()),
                        strokeWidth = 0.5.dp.toPx()
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
            ) {
                val slotW = maxWidth / 4f
                Box(
                    modifier = Modifier
                        .width(slotW)
                        .fillMaxHeight()
                        .graphicsLayer {
                            translationX = slotW.toPx() * indicatorFraction
                            // Rule 6 (Arcs): subtle vertical lift mid-travel between tabs
                            if (!reduceMotion) {
                                val frac = (indicatorFraction - floor(indicatorFraction)).coerceIn(0f, 1f)
                                translationY = -sin(frac * PI).toFloat() * LumaMotion.TAB_ARC_LIFT_DP.dp.toPx()
                            }
                        }
                        .clip(RoundedCornerShape(26.dp))
                        .background(NovaColors.NavActivePill)
                )
                Row(modifier = Modifier.fillMaxSize()) {
                    tabs.forEach { (screen, iconName, label) ->
                        val current = screen == activeTab
                        val interaction = remember { MutableInteractionSource() }
                        val fgColor by animateColorAsState(
                            targetValue = if (current) NovaColors.AppAccent else NovaColors.Fg3,
                            animationSpec = LumaMotion.micro(reduceMotion),
                            label = "navTabFg"
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .lumaPressDip(interaction)
                                .clip(RoundedCornerShape(26.dp))
                                .clickable(
                                    interactionSource = interaction,
                                    indication = null,
                                    onClick = { onSelectTab(screen) }
                                )
                                .testTag("nav_${screen.name.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                        ) {
                            NovaIcon(
                                iconName,
                                size = 20.dp,
                                tint = fgColor
                            )
                            Text(
                                text = label,
                                color = fgColor,
                                fontFamily = InterFontFamily,
                                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    } else {
        // Landscape vertical side rail (matching HTML .land #nav)
        Box(
            modifier = modifier
                .graphicsLayer {
                    translationX = if (reduceMotion) 0f else slideOffset.dp.toPx()
                    alpha = navAlpha
                }
                .width(76.dp)
                .fillMaxHeight()
                .padding(top = 44.dp, bottom = 22.dp, end = 16.dp)
                .shadow(18.dp, shape, clip = false)
                .clip(shape)
                .background(NovaColors.NavPillBg)
                .border(0.5.dp, NovaColors.NavPillBorder, shape),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
            ) {
                val slotH = maxHeight / 4f
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(slotH)
                        .graphicsLayer {
                            translationY = slotH.toPx() * indicatorFraction
                            if (!reduceMotion) {
                                val frac = (indicatorFraction - floor(indicatorFraction)).coerceIn(0f, 1f)
                                translationX = -sin(frac * PI).toFloat() * LumaMotion.TAB_ARC_LIFT_DP.dp.toPx()
                            }
                        }
                        .clip(RoundedCornerShape(26.dp))
                        .background(NovaColors.NavActivePill)
                )
                Column(modifier = Modifier.fillMaxSize()) {
                    tabs.forEach { (screen, iconName, label) ->
                        val current = screen == activeTab
                        val interaction = remember { MutableInteractionSource() }
                        val fgColor by animateColorAsState(
                            targetValue = if (current) NovaColors.AppAccent else NovaColors.Fg3,
                            animationSpec = LumaMotion.micro(reduceMotion),
                            label = "navRailFg"
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .lumaPressDip(interaction)
                                .clip(RoundedCornerShape(26.dp))
                                .clickable(
                                    interactionSource = interaction,
                                    indication = null,
                                    onClick = { onSelectTab(screen) }
                                )
                                .testTag("nav_${screen.name.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                        ) {
                            NovaIcon(
                                iconName,
                                size = 20.dp,
                                tint = fgColor
                            )
                            Text(
                                text = label,
                                color = fgColor,
                                fontFamily = InterFontFamily,
                                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NovaToast(
    message: String?,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalReduceMotion.current
    AnimatedVisibility(
        visible = message != null,
        enter = LumaMotion.toastEnter(reduceMotion),
        exit = LumaMotion.toastExit(reduceMotion),
        modifier = modifier
    ) {
        if (message != null) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 18.dp)
                    .shadow(16.dp, RoundedCornerShape(30.dp))
                    .clip(RoundedCornerShape(30.dp))
                    .background(NovaColors.Paper)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = message,
                    color = NovaColors.Ink,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.5.sp,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (actionLabel != null && onAction != null) {
                    Text(
                        text = actionLabel,
                        color = NovaColors.AppAccent,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickable(onClick = onAction)
                    )
                }
            }
        }
    }
}

@Composable
fun NovaBottomSheet(
    onDismiss: () -> Unit,
    visible: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Rule 7 (Staging): dim background fades behind the sheet
        AnimatedVisibility(
            visible = visible,
            enter = LumaMotion.sheetScrimEnter(reduceMotion),
            exit = LumaMotion.sheetScrimExit(reduceMotion),
            modifier = Modifier.matchParentSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        // Sheet panel slides/springs in while content settles 60 ms later (Rules 5 & 9)
        AnimatedVisibility(
            visible = visible,
            enter = LumaMotion.sheetPanelEnter(reduceMotion),
            exit = LumaMotion.sheetPanelExit(reduceMotion),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .clip(shape)
                    .background(NovaColors.Surface1)
                    .border(0.5.dp, NovaColors.Line, shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(38.dp, 4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(NovaColors.Surface3)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .lumaCardContentReveal(visible = visible),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
fun NovaBulletList(
    items: List<Pair<String, String>>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items.forEach { (iconName, text) ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                NovaIcon(
                    iconName,
                    size = 17.dp,
                    tint = NovaColors.AppAccent,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    text = text,
                    color = NovaColors.Fg2,
                    fontFamily = InterFontFamily,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            }
        }
    }
}
