package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.ReleaseEntry
import com.example.model.ReleaseItem
import com.example.model.ReleaseItemType
import com.example.ui.theme.NovaColors
import kotlinx.coroutines.delay

private val WhatsNewBlue = Color(0xFF0A84FF)
private val WhatsNewAmber = Color(0xFFFF9F0A)
private val WhatsNewGreen = Color(0xFF30D158)

private fun groupAccent(type: ReleaseItemType): Color = when (type) {
    ReleaseItemType.NEW -> WhatsNewBlue
    ReleaseItemType.IMPROVED -> WhatsNewAmber
    ReleaseItemType.FIXED -> WhatsNewGreen
    ReleaseItemType.REMOVED -> NovaColors.Fg3
}

@Composable
fun WhatsNewPopupDialog(
    entry: ReleaseEntry,
    onSelectItem: (ReleaseItem) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 28.dp)
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .heightIn(max = 640.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(NovaColors.Surface1)
                .border(1.dp, NovaColors.Line2, RoundedCornerShape(26.dp))
                .padding(20.dp)
                .testTag("whats_new_popup_dialog")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "What’s new",
                        color = NovaColors.Fg,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Version ${entry.versionName}",
                        color = NovaColors.Fg2,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (entry.isSamplePreview) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(WhatsNewBlue.copy(alpha = 0.16f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Preview",
                            color = WhatsNewBlue,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (entry.headline.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = entry.headline,
                    color = NovaColors.Fg2,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )
            }

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                WhatsNewSectionsList(
                    entry = entry,
                    onSelectItem = onSelectItem
                )
            }

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("whats_new_got_it_btn"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = WhatsNewBlue,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = "Got it",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun WhatsNewSectionsList(
    entry: ReleaseEntry,
    onSelectItem: (ReleaseItem) -> Unit
) {
    val orderedGroups = listOf(
        ReleaseItemType.NEW,
        ReleaseItemType.IMPROVED,
        ReleaseItemType.FIXED,
        ReleaseItemType.REMOVED
    )

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        orderedGroups.forEach { type ->
            val items = entry.items.filter { it.type == type }
            val accent = groupAccent(type)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Text(
                        text = type.label.uppercase(),
                        color = accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp
                    )
                }

                if (items.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(NovaColors.Surface2)
                            .padding(horizontal = 14.dp, vertical = 11.dp)
                    ) {
                        Text(
                            text = "None",
                            color = NovaColors.Fg3,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else {
                    items.forEachIndexed { idx, item ->
                        val tappable = item.type != ReleaseItemType.REMOVED && item.destination != null
                        val rowModifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(NovaColors.Surface2)
                            .border(1.dp, NovaColors.Line, RoundedCornerShape(14.dp))
                            .let { m ->
                                if (tappable) {
                                    m.clickable(
                                        role = Role.Button,
                                        onClick = { onSelectItem(item) }
                                    )
                                } else {
                                    m
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("whats_new_item_${type.name.lowercase()}_$idx")

                        Row(
                            modifier = rowModifier,
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = item.title,
                                    color = if (item.type == ReleaseItemType.REMOVED) NovaColors.Fg2 else NovaColors.Fg,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    lineHeight = 19.sp
                                )
                                Text(
                                    text = item.detail,
                                    color = NovaColors.Fg2,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.5.sp
                                )
                            }
                            if (tappable) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Open ${item.title}",
                                    tint = NovaColors.Fg3,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Scrolls the target section into view and renders a 2-second `#0A84FF` pulse ring
 * when the user taps a What’s New item pointing to [anchorKey].
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.lumaHighlightAnchor(
    anchorKey: String,
    activeAnchor: String?
): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    val active = activeAnchor == anchorKey
    val reduceMotion = LocalReduceMotion.current

    LaunchedEffect(active) {
        if (active) {
            delay(180L)
            try {
                requester.bringIntoView()
            } catch (_: Throwable) {
            }
        }
    }

    val pulseAlpha = if (!active) {
        0f
    } else if (reduceMotion) {
        0.85f
    } else {
        val inf = rememberInfiniteTransition(label = "anchorPulse_$anchorKey")
        val v by inf.animateFloat(
            initialValue = 0.30f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "anchorAlpha"
        )
        v
    }

    this
        .bringIntoViewRequester(requester)
        .drawWithContent {
            drawContent()
            if (pulseAlpha > 0.01f) {
                val radiusPx = 20.dp.toPx()
                drawRoundRect(
                    color = WhatsNewBlue.copy(alpha = 0.10f * pulseAlpha),
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
                drawRoundRect(
                    color = WhatsNewBlue.copy(alpha = pulseAlpha),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
}
