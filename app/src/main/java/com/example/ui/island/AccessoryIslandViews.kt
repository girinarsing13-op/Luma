package com.example.ui.island

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.NovaSettings
import com.example.state.ActivityData
import com.example.ui.components.NovaIcon
import com.example.ui.theme.NovaColors

/* ==================== GROUP 3: EARBUD BATTERY ==================== */

@Composable
internal fun CompactEarbudsContent(
    d: ActivityData,
    h: Dp,
    padH: Dp,
    camGap: Dp,
    iconSz: Dp,
    txtSp: Float,
    isRealOverlay: Boolean
) {
    val accent = if (d.earbudConnected) NovaColors.EarbudsCyan else Color.White.copy(alpha = 0.55f)
    val pct = effectiveEarbudSinglePct(d, isRealOverlay)
    CompactSplitRow(
        h = h,
        padH = padH,
        cameraGap = camGap,
        left = { NovaIcon("earbuds", size = iconSz, tint = accent) },
        right = {
            val label = when {
                !d.earbudConnected -> "Off"
                pct != null -> "$pct%"
                else -> "On"
            }
            Text(
                text = label,
                color = accent,
                fontSize = txtSp.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
}

@Composable
internal fun RowScope.GlanceEarbudsContent(
    d: ActivityData,
    isRealOverlay: Boolean
) {
    val accent = if (d.earbudConnected) NovaColors.EarbudsCyan else Color.White.copy(alpha = 0.55f)
    val pct = effectiveEarbudSinglePct(d, isRealOverlay)
    val sub = when {
        !d.earbudConnected -> "Disconnected"
        pct != null -> "Connected · $pct%"
        else -> "Connected"
    }
    val iconSz = IslandDesignTokens.capsuleSafeArea(LocalGlanceHeightDp.current).maxIconSizeDp.dp
    IslandOrb("earbuds", iconSz, accent)
    GlanceTexts(d.earbudName, sub, Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
    if (d.earbudConnected && pct != null) {
        Text("$pct%", color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun MediumEarbudsContent(
    d: ActivityData,
    ik: Float,
    tk: Float,
    isRealOverlay: Boolean
) {
    val accent = if (d.earbudConnected) NovaColors.EarbudsCyan else Color.White.copy(alpha = 0.55f)
    val pct = effectiveEarbudSinglePct(d, isRealOverlay)
    val sub = when {
        !d.earbudConnected -> "Disconnected"
        d.earbudLeftBattery != null || d.earbudRightBattery != null || d.earbudCaseBattery != null -> {
            listOfNotNull(
                d.earbudLeftBattery?.let { "L $it%" },
                d.earbudRightBattery?.let { "R $it%" },
                d.earbudCaseBattery?.let { "Case $it%" }
            ).joinToString(" · ")
        }
        pct != null -> "Connected · $pct% battery"
        else -> "Connected"
    }
    MediumRow(
        lead = { IslandOrb("earbuds", (46f * ik).dp, accent) },
        title = d.earbudName,
        sub = sub,
        tk = tk,
        tail = if (d.earbudConnected && pct != null) {
            { AccessoryStatusPill(text = "$pct%", accent = accent, tk = tk) }
        } else null
    )
}

@Composable
internal fun ExpandedEarbudsContent(
    d: ActivityData,
    ik: Float,
    tk: Float,
    fullControls: Boolean,
    isRealOverlay: Boolean,
    onAction: (String, String) -> Unit
) {
    val accent = if (d.earbudConnected) NovaColors.EarbudsCyan else Color.White.copy(alpha = 0.55f)
    val pct = effectiveEarbudSinglePct(d, isRealOverlay)
    val left = if (isRealOverlay) d.earbudLeftBattery else d.earbudLeftBattery
    val right = if (isRealOverlay) d.earbudRightBattery else d.earbudRightBattery
    val caseBatt = if (isRealOverlay) d.earbudCaseBattery else d.earbudCaseBattery
    val hasParts = d.earbudConnected && (left != null || right != null || caseBatt != null)

    ExpHeader(
        lead = { IslandOrb("earbuds", (46f * ik).dp, accent) },
        title = d.earbudName,
        sub = if (d.earbudConnected) {
            if (pct != null && !hasParts) "Connected · $pct% battery" else "Connected"
        } else {
            "Disconnected"
        },
        tk = tk,
        tail = if (d.earbudConnected && pct != null && !hasParts) {
            { AccessoryStatusPill(text = "$pct%", accent = accent, tk = tk) }
        } else null
    )

    if (hasParts) {
        val cells = buildList {
            if (left != null) add("Left" to "$left%")
            if (right != null) add("Right" to "$right%")
            if (caseBatt != null) add("Case" to "$caseBatt%")
        }
        AccessoryMetaRow(items = cells, accent = accent, tk = tk)
    } else if (d.earbudConnected && pct != null) {
        AccessoryProgressBar(progress = pct / 100f, accent = accent)
    }

    if (fullControls) {
        IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
    }
}

private fun effectiveEarbudSinglePct(d: ActivityData, isRealOverlay: Boolean): Int? {
    if (d.earbudBattery != null) return d.earbudBattery.coerceIn(0, 100)
    val parts = listOfNotNull(d.earbudLeftBattery, d.earbudRightBattery)
    if (parts.isNotEmpty()) return parts.min().coerceIn(0, 100)
    return if (isRealOverlay) null else 84
}

/* ==================== GROUP 3: FILE TRANSFER ==================== */

@Composable
internal fun CompactTransferContent(
    d: ActivityData,
    s: NovaSettings,
    h: Dp,
    padH: Dp,
    camGap: Dp,
    artSz: Dp,
    iconSz: Dp,
    txtSp: Float,
    locked: Boolean,
    isRealOverlay: Boolean
) {
    val accent = transferAccentColor(d)
    CompactSplitRow(
        h = h,
        padH = padH,
        cameraGap = camGap,
        left = {
            if (isRealOverlay && d.realAppIcon != null) {
                RealArtworkTile(d.realAppIcon, artSz, artSz * 0.32f, fallbackIcon = "transfer")
            } else {
                NovaIcon("transfer", size = iconSz, tint = accent)
            }
        },
        right = {
            val label = when {
                isRealOverlay && locked && s.lockHide -> "Share"
                d.transferFailed -> "Failed"
                d.transferComplete -> "Done"
                d.transferPercent != null -> "${d.transferPercent}%"
                !isRealOverlay -> "62%"
                else -> "Share"
            }
            Text(
                text = label,
                color = accent,
                fontSize = txtSp.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
}

@Composable
internal fun RowScope.GlanceTransferContent(
    d: ActivityData,
    s: NovaSettings,
    locked: Boolean,
    isRealOverlay: Boolean
) {
    val accent = transferAccentColor(d)
    val iconSz = IslandDesignTokens.capsuleSafeArea(LocalGlanceHeightDp.current).maxIconSizeDp.dp
    if (isRealOverlay && d.realAppIcon != null) {
        RealArtworkTile(d.realAppIcon, iconSz, iconSz / 2f, fallbackIcon = "transfer")
    } else {
        IslandOrb("transfer", iconSz, accent)
    }
    if (isRealOverlay && locked && s.lockHide) {
        GlanceTexts(d.realAppName ?: "File transfer", "Content hidden", Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
    } else {
        GlanceTexts(
            title = transferTitle(d, isRealOverlay),
            sub = transferSubtitle(d, isRealOverlay),
            subColor = Color.White.copy(alpha = 0.62f),
            modifier = Modifier.weight(1f)
        )
        val badge = transferBadgeText(d, isRealOverlay)
        if (badge != null) {
            Text(badge, color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun MediumTransferContent(
    d: ActivityData,
    s: NovaSettings,
    ik: Float,
    tk: Float,
    locked: Boolean,
    isRealOverlay: Boolean
) {
    val hidden = isRealOverlay && locked && s.lockHide
    val accent = transferAccentColor(d)
    val badge = if (hidden) null else transferBadgeText(d, isRealOverlay)
    MediumRow(
        lead = {
            if (isRealOverlay && d.realAppIcon != null) {
                RealArtworkTile(d.realAppIcon, (44f * ik).dp, (13f * ik).dp, fallbackIcon = "transfer")
            } else {
                IslandOrb("transfer", (46f * ik).dp, accent)
            }
        },
        title = if (hidden) (d.realAppName ?: "File transfer") else transferTitle(d, isRealOverlay),
        sub = if (hidden) "Content hidden" else transferSubtitle(d, isRealOverlay),
        tk = tk,
        tail = badge?.let { b ->
            { AccessoryStatusPill(text = b, accent = accent, tk = tk) }
        }
    )
}

@Composable
internal fun ExpandedTransferContent(
    d: ActivityData,
    s: NovaSettings,
    ik: Float,
    tk: Float,
    locked: Boolean,
    fullControls: Boolean,
    isRealOverlay: Boolean,
    onAction: (String, String) -> Unit
) {
    val hidden = isRealOverlay && locked && s.lockHide
    val accent = transferAccentColor(d)
    val badge = if (hidden) null else transferBadgeText(d, isRealOverlay)

    ExpHeader(
        lead = {
            if (isRealOverlay && d.realAppIcon != null) {
                RealArtworkTile(d.realAppIcon, (44f * ik).dp, (13f * ik).dp, fallbackIcon = "transfer")
            } else {
                IslandOrb("transfer", (46f * ik).dp, accent)
            }
        },
        title = if (hidden) (d.realAppName ?: "File transfer") else transferTitle(d, isRealOverlay),
        sub = if (hidden) "Content hidden" else transferSubtitle(d, isRealOverlay),
        tk = tk,
        tail = badge?.let { b ->
            { AccessoryStatusPill(text = b, accent = accent, tk = tk) }
        }
    )

    if (!hidden && !d.transferFailed) {
        val pct = if (d.transferComplete) 100 else (d.transferPercent ?: if (isRealOverlay) null else 62)
        if (pct != null) {
            AccessoryProgressBar(progress = pct / 100f, accent = accent)
        }
    }

    if (fullControls && !hidden) {
        if (isRealOverlay) {
            // Cancel ONLY through the notification's own action button
            val acts = d.transferActions
            if (acts.isNotEmpty() || d.hasContentIntent) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    acts.take(2).forEachIndexed { idx, label ->
                        IslandPillBtn(label = label, modifier = Modifier.weight(1f)) {
                            onAction("act", idx.toString())
                        }
                    }
                    if (d.hasContentIntent) {
                        IslandPillBtn("Open", bg = Color.White, fg = Color.Black, modifier = Modifier.weight(1f)) {
                            onAction("openapp", "")
                        }
                    }
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IslandPillBtn("Cancel", modifier = Modifier.weight(1f)) { onAction("transfercancel", "") }
                IslandPillBtn("Dismiss", modifier = Modifier.weight(1f)) { onAction("dismiss", "") }
            }
        }
    }
}

private fun transferAccentColor(d: ActivityData): Color = when {
    d.transferFailed -> NovaColors.Crit
    d.transferComplete -> NovaColors.Live
    else -> NovaColors.TransferBlue
}

private fun transferTitle(d: ActivityData, isRealOverlay: Boolean): String {
    if (!isRealOverlay) return d.transferFileName ?: "Trip_Video.mp4"
    return d.transferFileName
        ?: d.transferDirection?.let { "$it file" }
        ?: d.realAppName
        ?: "File transfer"
}

private fun transferSubtitle(d: ActivityData, isRealOverlay: Boolean): String {
    val status = when {
        d.transferFailed -> "Transfer failed"
        d.transferComplete -> "Transfer complete"
        d.transferDirection != null -> d.transferDirection
        else -> null
    }
    val peer = d.transferPeer?.let { p ->
        when (d.transferDirection?.lowercase()) {
            "receiving" -> "from $p"
            "sending" -> "to $p"
            else -> p
        }
    }
    val combined = listOfNotNull(status, peer).joinToString(" ")
    if (combined.isNotBlank()) return combined
    return d.realAppName ?: if (isRealOverlay) "File transfer" else "Quick Share"
}

private fun transferBadgeText(d: ActivityData, isRealOverlay: Boolean): String? = when {
    d.transferFailed -> "Failed"
    d.transferComplete -> "Done"
    d.transferPercent != null -> "${d.transferPercent}%"
    !isRealOverlay -> "62%"
    else -> null
}

/* ==================== GROUP 3: CASTING ==================== */

@Composable
internal fun CompactCastingContent(
    d: ActivityData,
    h: Dp,
    padH: Dp,
    camGap: Dp,
    iconSz: Dp,
    txtSp: Float
) {
    CompactSplitRow(
        h = h,
        padH = padH,
        cameraGap = camGap,
        left = { NovaIcon("cast", size = iconSz, tint = NovaColors.CastIndigo) },
        right = {
            Text(
                text = "Cast",
                color = NovaColors.CastIndigo,
                fontSize = txtSp.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    )
}

@Composable
internal fun RowScope.GlanceCastingContent(d: ActivityData) {
    val iconSz = IslandDesignTokens.capsuleSafeArea(LocalGlanceHeightDp.current).maxIconSizeDp.dp
    IslandOrb("cast", iconSz, NovaColors.CastIndigo)
    GlanceTexts(
        title = d.castDeviceName.ifBlank { "Casting" },
        sub = d.castSubtitle.ifBlank { "Casting" },
        subColor = Color.White.copy(alpha = 0.62f),
        modifier = Modifier.weight(1f)
    )
    Text("Live", color = NovaColors.CastIndigo, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun MediumCastingContent(
    d: ActivityData,
    ik: Float,
    tk: Float,
    onAction: (String, String) -> Unit
) {
    MediumRow(
        lead = { IslandOrb("cast", (46f * ik).dp, NovaColors.CastIndigo) },
        title = d.castDeviceName.ifBlank { "Casting" },
        sub = d.castSubtitle.ifBlank { "Casting" },
        tk = tk,
        tail = if (d.castCanStop) {
            {
                IslandCircleBtn(
                    icon = "stop",
                    size = 38.dp,
                    bg = NovaColors.DeclineRed,
                    fg = Color.White,
                    contentDescription = "Stop casting",
                    onClick = { onAction("caststop", "") }
                )
            }
        } else {
            { AccessoryStatusPill(text = "Live", accent = NovaColors.CastIndigo, tk = tk) }
        }
    )
}

@Composable
internal fun ExpandedCastingContent(
    d: ActivityData,
    ik: Float,
    tk: Float,
    fullControls: Boolean,
    onAction: (String, String) -> Unit
) {
    ExpHeader(
        lead = { IslandOrb("cast", (46f * ik).dp, NovaColors.CastIndigo) },
        title = d.castDeviceName.ifBlank { "Casting" },
        sub = d.castSubtitle.ifBlank { "Casting" },
        tk = tk,
        tail = { AccessoryStatusPill(text = "Casting", accent = NovaColors.CastIndigo, tk = tk) }
    )
    if (fullControls) {
        if (d.castCanStop) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IslandPillBtn("Dismiss", modifier = Modifier.weight(1f)) { onAction("dismiss", "") }
                IslandPillBtn(
                    label = "Stop casting",
                    icon = "stop",
                    bg = NovaColors.DeclineRed,
                    fg = Color.White,
                    modifier = Modifier.weight(1f)
                ) { onAction("caststop", "") }
            }
        } else {
            IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
        }
    }
}

/* ==================== GROUP 3: CAR ==================== */

@Composable
internal fun CompactCarContent(
    d: ActivityData,
    h: Dp,
    padH: Dp,
    camGap: Dp,
    iconSz: Dp,
    txtSp: Float
) {
    CompactSplitRow(
        h = h,
        padH = padH,
        cameraGap = camGap,
        left = { NovaIcon("car", size = iconSz, tint = NovaColors.CarEmerald) },
        right = {
            Text(
                text = "Car",
                color = NovaColors.CarEmerald,
                fontSize = txtSp.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    )
}

@Composable
internal fun RowScope.GlanceCarContent(d: ActivityData) {
    val iconSz = IslandDesignTokens.capsuleSafeArea(LocalGlanceHeightDp.current).maxIconSizeDp.dp
    IslandOrb("car", iconSz, NovaColors.CarEmerald)
    GlanceTexts(
        title = d.carName.ifBlank { "Car" },
        sub = d.carSubtitle.ifBlank { "Connected" },
        subColor = Color.White.copy(alpha = 0.62f),
        modifier = Modifier.weight(1f)
    )
}

@Composable
internal fun MediumCarContent(
    d: ActivityData,
    ik: Float,
    tk: Float
) {
    MediumRow(
        lead = { IslandOrb("car", (46f * ik).dp, NovaColors.CarEmerald) },
        title = d.carName.ifBlank { "Car" },
        sub = d.carSubtitle.ifBlank { "Connected" },
        tk = tk,
        tail = { AccessoryStatusPill(text = "Connected", accent = NovaColors.CarEmerald, tk = tk) }
    )
}

@Composable
internal fun ExpandedCarContent(
    d: ActivityData,
    ik: Float,
    tk: Float,
    fullControls: Boolean,
    onAction: (String, String) -> Unit
) {
    ExpHeader(
        lead = { IslandOrb("car", (46f * ik).dp, NovaColors.CarEmerald) },
        title = d.carName.ifBlank { "Car" },
        sub = d.carSubtitle.ifBlank { "Connected" },
        tk = tk,
        tail = { AccessoryStatusPill(text = "Connected", accent = NovaColors.CarEmerald, tk = tk) }
    )
    if (fullControls) {
        IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
    }
}

/* ==================== GROUP 3: SMARTWATCH ==================== */

@Composable
internal fun CompactWatchContent(
    d: ActivityData,
    h: Dp,
    padH: Dp,
    camGap: Dp,
    iconSz: Dp,
    txtSp: Float,
    isRealOverlay: Boolean
) {
    val accent = if (d.watchConnected) NovaColors.WatchTeal else Color.White.copy(alpha = 0.55f)
    val pct = d.watchBattery ?: if (isRealOverlay) null else 78
    CompactSplitRow(
        h = h,
        padH = padH,
        cameraGap = camGap,
        left = { NovaIcon("watch", size = iconSz, tint = accent) },
        right = {
            val label = when {
                !d.watchConnected -> "Off"
                pct != null -> "$pct%"
                else -> "On"
            }
            Text(
                text = label,
                color = accent,
                fontSize = txtSp.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    )
}

@Composable
internal fun RowScope.GlanceWatchContent(
    d: ActivityData,
    isRealOverlay: Boolean
) {
    val accent = if (d.watchConnected) NovaColors.WatchTeal else Color.White.copy(alpha = 0.55f)
    val pct = d.watchBattery ?: if (isRealOverlay) null else 78
    val sub = when {
        !d.watchConnected -> "Disconnected"
        pct != null -> "Connected · $pct%"
        else -> "Connected"
    }
    val iconSz = IslandDesignTokens.capsuleSafeArea(LocalGlanceHeightDp.current).maxIconSizeDp.dp
    IslandOrb("watch", iconSz, accent)
    GlanceTexts(d.watchName.ifBlank { "Smartwatch" }, sub, Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
    if (d.watchConnected && pct != null) {
        Text("$pct%", color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun MediumWatchContent(
    d: ActivityData,
    ik: Float,
    tk: Float,
    isRealOverlay: Boolean
) {
    val accent = if (d.watchConnected) NovaColors.WatchTeal else Color.White.copy(alpha = 0.55f)
    val pct = d.watchBattery ?: if (isRealOverlay) null else 78
    MediumRow(
        lead = { IslandOrb("watch", (46f * ik).dp, accent) },
        title = d.watchName.ifBlank { "Smartwatch" },
        sub = if (d.watchConnected) {
            if (pct != null) "Connected · $pct% battery" else "Connected"
        } else {
            "Disconnected"
        },
        tk = tk,
        tail = if (d.watchConnected && pct != null) {
            { AccessoryStatusPill(text = "$pct%", accent = accent, tk = tk) }
        } else null
    )
}

@Composable
internal fun ExpandedWatchContent(
    d: ActivityData,
    ik: Float,
    tk: Float,
    fullControls: Boolean,
    isRealOverlay: Boolean,
    onAction: (String, String) -> Unit
) {
    val accent = if (d.watchConnected) NovaColors.WatchTeal else Color.White.copy(alpha = 0.55f)
    val pct = d.watchBattery ?: if (isRealOverlay) null else 78
    ExpHeader(
        lead = { IslandOrb("watch", (46f * ik).dp, accent) },
        title = d.watchName.ifBlank { "Smartwatch" },
        sub = if (d.watchConnected) {
            if (pct != null) "Connected · $pct% battery" else "Connected"
        } else {
            "Disconnected"
        },
        tk = tk,
        tail = if (d.watchConnected && pct != null) {
            { AccessoryStatusPill(text = "$pct%", accent = accent, tk = tk) }
        } else null
    )
    if (d.watchConnected && pct != null) {
        AccessoryProgressBar(progress = pct / 100f, accent = accent)
    }
    if (fullControls) {
        IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
    }
}

/* ==================== SHARED ACCESSORY SUB-COMPONENTS ==================== */

@Composable
private fun AccessoryStatusPill(text: String, accent: Color, tk: Float) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(accent.copy(alpha = 0.16f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(99.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = accent,
            fontSize = (12f * tk).sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AccessoryProgressBar(progress: Float, accent: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(7.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(NovaColors.DeliveryTrackOff)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(7.dp))
                .background(accent)
        )
    }
}

@Composable
private fun AccessoryMetaRow(items: List<Pair<String, String>>, accent: Color, tk: Float) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(IslandDesignTokens.concentricInnerRadius(36f, 14f)))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items.forEach { (label, value) ->
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    color = IslandDesignTokens.SecondaryText,
                    fontSize = (11f * tk).sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    color = accent,
                    fontSize = (14f * tk).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
