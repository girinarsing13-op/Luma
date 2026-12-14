package com.example.ui.island

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ActivityKind
import com.example.model.CameraPosition
import com.example.model.MusicBgTint
import com.example.model.NotifPreviewMode
import com.example.model.NovaData
import com.example.model.NovaSettings
import com.example.model.SoundMode
import com.example.state.ActivityData
import com.example.ui.components.DotMatrixText
import com.example.ui.components.NovaIcon
import com.example.ui.components.NovaMono
import com.example.ui.motion.LumaMotion
import com.example.ui.motion.lumaPressDip
import com.example.ui.theme.InterDisplayFontFamily
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.NovaColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private data class ResolvedNotif(
    val appId: String,
    val appName: String,
    val appColor: Color,
    val from: String,
    val text: String
)

private fun resolveNotif(
    d: ActivityData,
    s: NovaSettings,
    locked: Boolean,
    isRealOverlay: Boolean = false
): ResolvedNotif {
    if (isRealOverlay) {
        val appName = d.realAppName?.takeIf { it.isNotBlank() } ?: "Notification"
        var from = d.realSender?.takeIf { it.isNotBlank() }.orEmpty()
        var text = d.realText.orEmpty()
        if (s.hideCodes && text.isNotEmpty()) text = text.replace(Regex("\\d{4,}"), "••••")
        if (s.preview == NotifPreviewMode.SENDER) text = "Message hidden"
        if (s.preview == NotifPreviewMode.HIDDEN || (locked && s.lockHide)) {
            from = "New notification"
            text = "Content hidden"
        }
        return ResolvedNotif("", appName, NovaColors.AvatarSlate, from, text)
    }
    val app = NovaData.appById(d.appId)
    val list = NovaData.NOTES[d.appId].orEmpty()
    val idx = ((d.count - 1 + d.noteIdx).coerceAtLeast(0)) % list.size.coerceAtLeast(1)
    val note = list.getOrNull(idx)
    var from = note?.from ?: app.name
    var text = note?.text ?: ""
    if (s.hideCodes) text = text.replace(Regex("\\d{4,}"), "••••")
    if (s.preview == NotifPreviewMode.SENDER) text = "Message hidden"
    if (s.preview == NotifPreviewMode.HIDDEN || (locked && s.lockHide)) {
        from = "New notification"
        text = "Content hidden"
    }
    return ResolvedNotif(app.id, app.name, app.color, from, text)
}

private fun realCallerTitle(d: ActivityData, s: NovaSettings, locked: Boolean, fallback: String): String {
    if (locked && s.lockHide) return fallback
    return d.realCallerName?.takeIf { it.isNotBlank() } ?: fallback
}

private fun navEtaString(d: ActivityData): String {
    val remaining = d.navDist + NovaData.ROUTE.drop(d.navStep + 1).sumOf { it.len.toDouble() }.toFloat()
    val etaMillis = System.currentTimeMillis() + (remaining / 14f * 1000f).toLong()
    val arrival = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(etaMillis))
    return "%.1f km left · arrive %s".format(remaining / 1000f, arrival)
}

/* ==================== COMPACT VIEW ==================== */
@Composable
fun CompactIslandContent(
    kind: ActivityKind,
    d: ActivityData,
    s: NovaSettings,
    locked: Boolean,
    narrow: Boolean,
    isRealOverlay: Boolean = false,
    leadingOnly: Boolean = false,
    vertical: Boolean = false,
    capsuleHeightDp: Float? = null,
    verticalLengthDp: Float? = null
) {
    val compactHDp = capsuleHeightDp ?: IslandDesignTokens.compactHeightDp(s)
    val safeArea = IslandDesignTokens.capsuleSafeArea(compactHDp)
    val h = compactHDp.dp
    val ik = s.iconK / 100f
    val tk = s.textK / 100f
    val iconSz = minOf((if (narrow) 15.5f else 17f) * ik, safeArea.maxIconSizeDp).dp
    val artSz = minOf(compactHDp * 0.62f * ik, safeArea.maxIconSizeDp).coerceAtLeast(14f).dp
    val txtSp = (if (narrow) 11.5f else 12.5f) * tk
    // Safe-area rule: never closer than max(12dp, 0.30 * H) to left/right rounded end
    val padH = safeArea.horizontalPadDp.dp
    // Sit snug around a centred camera cutout with no dead gap between content and camera.
    val camGap = if (leadingOnly) 0.dp else if (s.cam == CameraPosition.CENTER) 28.dp else 10.dp
    val resolvedVerticalLen = (verticalLengthDp ?: s.idleW.toFloat()).dp

    CompositionLocalProvider(LocalCompactLeadingOnly provides leadingOnly, LocalCompactVertical provides vertical, LocalCompactVerticalLength provides resolvedVerticalLen) {
    if (d.done != null) {
        CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            leadingOnly = leadingOnly,
            left = {
                if (isRealOverlay && d.doneIsError) {
                    NovaIcon("x", size = iconSz, tint = NovaColors.Crit)
                } else {
                    DoneCheckmark(size = (s.height * 0.62f).dp, reduceMotion = s.reduce)
                }
            },
            right = {
                if (isRealOverlay && d.doneIsError) {
                    Text("Failed", color = NovaColors.Crit, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, fontFamily = InterFontFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else {
                    Text(if (isRealOverlay) d.done else "Done", color = NovaColors.Live, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, fontFamily = InterFontFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        )
        return@CompositionLocalProvider
    }

    when (kind) {
        ActivityKind.MUSIC -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = {
                // Round cover that spins like a CD while the music plays (draw-phase read; stops when paused or Reduce Motion is on)
                val spinning = d.playing && s.compactShowCdSpin && !s.reduce
                val cdTurnState: State<Float> = if (spinning) {
                    rememberInfiniteTransition(label = "cd").animateFloat(
                        initialValue = 0f,
                        targetValue = 360f,
                        animationSpec = LumaMotion.loopLinear(LumaMotion.LOOP_CD_COMPACT_MS),
                        label = "cdTurn"
                    )
                } else {
                    remember { mutableFloatStateOf(0f) }
                }
                Box(
                    modifier = Modifier
                        .size(artSz)
                        .graphicsLayer { rotationZ = cdTurnState.value }
                        .clip(androidx.compose.foundation.shape.CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (isRealOverlay) {
                        RealArtworkTile(d.realTrackArt ?: d.realAppIcon, artSz, artSz / 2f, fallbackIcon = "music")
                    } else {
                        AlbumArt(d.trackIndex, size = artSz, cornerRadius = artSz / 2f)
                    }
                    Box(
                        modifier = Modifier
                            .size(artSz * 0.2f)
                            .background(Color.Black, androidx.compose.foundation.shape.CircleShape)
                    )
                }
            },
            right = {
                val accent = when {
                    s.accentOverrideAll -> NovaColors.Live
                    isRealOverlay -> d.realTrackAccentArgb?.let { Color(it.toInt()) } ?: Color.White
                    else -> NovaData.TRACKS[d.trackIndex].hue
                }
                if (s.compactShowEq) {
                    EqualizerWave(d.playing, accent, bars = if (narrow) 4 else 5, height = (s.height * 0.48f).dp, reduceMotion = s.reduce)
                } else {
                    NovaIcon(if (d.playing) "pause" else "play", size = iconSz * 0.85f, tint = accent)
                }
            }
        )
        ActivityKind.NOTIF -> {
            val n = resolveNotif(d, s, locked, isRealOverlay)
            val hideAvatar = (locked && s.lockHide) || s.preview == NotifPreviewMode.HIDDEN
            CompactSplitRow(
                h = h,
                padH = padH,
                cameraGap = camGap,
                left = {
                    if (isRealOverlay) {
                        RealPersonAvatarWithBadge(
                            avatarBitmap = if (hideAvatar) null else d.realAvatar,
                            fallbackLetter = if (hideAvatar) null else n.from.ifBlank { n.appName }.take(1),
                            fallbackIcon = "bell",
                            appBadgeBitmap = d.realAppIcon,
                            size = artSz
                        )
                    } else {
                        NovaMono(NovaData.appById(n.appId), size = artSz, cornerRadius = artSz * 0.32f, fontSizeSp = 11f * tk)
                    }
                },
                right = {
                    Text(
                        if (d.count > 1) "${d.count} new" else "1 new",
                        color = IslandDesignTokens.SecondaryText,
                        fontSize = txtSp.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = InterFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
        ActivityKind.INCOMING -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = {
                if (isRealOverlay && !(locked && s.lockHide) && d.realAvatar != null) {
                    RealPersonAvatarWithBadge(
                        avatarBitmap = d.realAvatar,
                        fallbackLetter = d.realCallerName?.take(1),
                        fallbackIcon = "phone",
                        appBadgeBitmap = d.realAppIcon,
                        size = artSz,
                        ripple = true
                    )
                } else {
                    NovaIcon("phone", size = iconSz, tint = NovaColors.Live)
                }
            },
            right = {
                val label = if (isRealOverlay) {
                    realCallerTitle(d, s, locked, "Call").substringBefore(" ")
                } else {
                    NovaData.CALLER_NAME.substringBefore(" ")
                }
                Text(label, color = Color.White, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, fontFamily = InterFontFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        )
        ActivityKind.ONGOING -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = {
                NovaIcon("phonefill", size = (s.height * 0.42f * ik).dp, tint = NovaColors.CallGreen)
            },
            right = {
                if (!isRealOverlay || d.realCallHasDuration) {
                    RollingDigitsText(NovaData.formatMmSs(d.elapsed.coerceAtLeast(0f)), NovaColors.CallGreen, txtSp.sp, FontWeight.SemiBold, s.reduce)
                } else if (d.muted) {
                    NovaIcon("micoff", size = iconSz, tint = Color.White)
                } else {
                    VoiceMeter(live = !d.hold && !d.muted, height = (s.height * 0.32f * ik).dp, barWidth = (s.height * 0.048f).dp, gap = (s.height * 0.032f).dp, reduceMotion = s.reduce)
                }
            }
        )
        ActivityKind.VIDEOCALL -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = {
                if (isRealOverlay) {
                    val hidePic = locked && s.lockHide
                    RealPersonAvatarWithBadge(
                        avatarBitmap = if (hidePic) null else d.realAvatar,
                        fallbackLetter = if (hidePic) null else d.realCallerName?.take(1),
                        fallbackIcon = "video",
                        appBadgeBitmap = d.realAppIcon,
                        size = artSz
                    )
                } else {
                    IslandAvatar(NovaData.CALLER_INITIALS, artSz)
                }
            },
            right = {
                if (!isRealOverlay || d.realCallHasDuration) {
                    RollingDigitsText(
                        NovaData.formatMmSs(d.elapsed.coerceAtLeast(0f)),
                        NovaColors.Live,
                        txtSp.sp,
                        FontWeight.SemiBold,
                        s.reduce
                    )
                } else {
                    NovaIcon("video", size = iconSz, tint = NovaColors.Live)
                }
            }
        )
        ActivityKind.NAV -> {
            val nav = resolveNavDisplay(d, isRealOverlay, locked, s)
            val routeWinSz = (h - 2.dp).coerceIn(24.dp, 34.dp)
            CompactSplitRow(
                h = h,
                padH = padH,
                cameraGap = camGap,
                left = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (nav.maneuver == null && nav.iconBitmap != null) {
                            RealArtworkTile(nav.iconBitmap, (s.height * 0.50f * ik).dp, 5.dp, fallbackIcon = nav.turnIconName)
                        } else {
                            NovaIcon(nav.turnIconName, size = (s.height * 0.48f * ik).dp, tint = NovaColors.NavTurnBlue)
                        }
                        if (isRealOverlay && locked && s.lockHide) {
                            Text(
                                text = "Nav",
                                color = NovaColors.NavDistBlue,
                                fontSize = txtSp.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        } else if (!nav.distanceText.isNullOrBlank()) {
                            Text(
                                text = nav.distanceText,
                                color = Color.White,
                                fontSize = (s.height * 0.34f * tk).coerceAtMost(13f).sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                right = {
                    if (nav.maneuver != null || nav.iconBitmap != null) {
                        NavRouteWindowBox(
                            maneuver = nav.maneuver,
                            distanceMeters = nav.distanceMeters,
                            iconBitmap = nav.iconBitmap,
                            reduceMotion = s.reduce,
                            size = routeWinSz,
                            cornerRadius = 11.dp
                        )
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                }
            )
        }
        ActivityKind.LOCK -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon("lock", size = (s.height * 0.48f * ik).dp, tint = Color.White) },
            right = { Spacer(Modifier.width(1.dp)) }
        )
        ActivityKind.RIDE -> CompactRideContent(
            d = d, s = s, h = h, padH = padH, camGap = camGap, artSz = artSz,
            iconSz = iconSz, txtSp = txtSp, locked = locked, isRealOverlay = isRealOverlay
        )
        ActivityKind.FLIGHT -> CompactFlightContent(
            d = d, s = s, h = h, padH = padH, camGap = camGap, artSz = artSz,
            iconSz = iconSz, txtSp = txtSp, locked = locked, isRealOverlay = isRealOverlay
        )
        ActivityKind.TRANSIT -> CompactTransitContent(
            d = d, s = s, h = h, padH = padH, camGap = camGap, artSz = artSz,
            iconSz = iconSz, txtSp = txtSp, locked = locked, isRealOverlay = isRealOverlay
        )
        ActivityKind.EARBUDS -> CompactEarbudsContent(
            d = d, h = h, padH = padH, camGap = camGap, iconSz = iconSz, txtSp = txtSp, isRealOverlay = isRealOverlay
        )
        ActivityKind.TRANSFER -> CompactTransferContent(
            d = d, s = s, h = h, padH = padH, camGap = camGap, artSz = artSz,
            iconSz = iconSz, txtSp = txtSp, locked = locked, isRealOverlay = isRealOverlay
        )
        ActivityKind.CASTING -> CompactCastingContent(
            d = d, h = h, padH = padH, camGap = camGap, iconSz = iconSz, txtSp = txtSp
        )
        ActivityKind.CAR -> CompactCarContent(
            d = d, h = h, padH = padH, camGap = camGap, iconSz = iconSz, txtSp = txtSp
        )
        ActivityKind.WATCH -> CompactWatchContent(
            d = d, h = h, padH = padH, camGap = camGap, iconSz = iconSz, txtSp = txtSp, isRealOverlay = isRealOverlay
        )
        ActivityKind.DELIVERY -> {
            val hidden = isRealOverlay && locked && s.lockHide
            val appName = d.realAppName ?: "Delivery"
            CompactSplitRow(
                h = h,
                padH = padH,
                cameraGap = camGap,
                left = { RealArtworkTile(d.realAppIcon, artSz, artSz * 0.32f, fallbackLetter = appName.take(1), fallbackIcon = "bag") },
                right = {
                    when {
                        hidden -> Text("Hidden", color = Color.White.copy(alpha = 0.55f), fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        d.realDeliveryDelivered -> Text("Delivered", color = NovaColors.Live, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        !d.realDeliveryEta.isNullOrBlank() -> Text(d.realDeliveryEta, color = Color.White, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        d.realDeliveryProgress != null -> Text("${(d.realDeliveryProgress * 100).toInt()}%", color = NovaColors.Live, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        else -> Text(appName, color = Color.White, fontSize = (txtSp * 0.92f).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            )
        }
        ActivityKind.CHARGING -> {
            // Colour follows the real battery level: red when low, then orange, yellow, green
            val chgColor = chargeColor(d.batteryLevel)
            CompactSplitRow(
                h = h,
                padH = padH,
                cameraGap = camGap,
                left = { ChargeBolt(d.batteryLevel, chgColor, iconSz, s.reduce) },
                right = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        RollingDigitsText("${d.batteryLevel}%", chgColor, txtSp.sp, FontWeight.SemiBold, s.reduce)
                        if (!narrow) CompactBatteryIcon(d.batteryLevel)
                    }
                }
            )
        }
        ActivityKind.LOWBAT -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon("battery", size = iconSz, tint = NovaColors.Crit) },
            right = { Text("${d.batteryLevel}%", color = NovaColors.Crit, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        )
        ActivityKind.TIMER -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { ProgressRing(d.timerLeft / d.timerLen.coerceAtLeast(1f), NovaColors.Warn, (18f * ik).dp, 2.8.dp) },
            right = { RollingDigitsText(formatTimerDisplay(ceil(d.timerLeft)), NovaColors.Warn, txtSp.sp, FontWeight.SemiBold, s.reduce) }
        )
        ActivityKind.TIMERDONE -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { DoneCheckmark(size = (s.height * 0.62f).dp, color = NovaColors.Warn, reduceMotion = s.reduce) },
            right = { Text("Done", color = NovaColors.Warn, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        )
        ActivityKind.STOPWATCH -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon("stopwatch", size = iconSz, tint = NovaColors.Warn) },
            right = { RollingDigitsText(NovaData.formatMmSsPadded(d.elapsed), Color.White, txtSp.sp, FontWeight.SemiBold, s.reduce) }
        )
        ActivityKind.BLUETOOTH -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon("headphones", size = (s.height * 0.5f * ik).dp, tint = if (d.btConnected) Color.White else Color.White.copy(alpha = 0.55f)) },
            right = {
                if (d.btConnected) {
                    if (isRealOverlay) {
                        NovaIcon("check", size = iconSz, tint = NovaColors.Live)
                    } else {
                        ProgressRing(d.btLevel / 100f, NovaColors.Live, (s.height * 0.56f).dp, 3.dp)
                    }
                } else {
                    Text("Off", color = Color.White.copy(alpha = 0.55f), fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        )
        ActivityKind.SOUND -> {
            val isSilent = d.soundMode == SoundMode.SILENT
            val tint = when (d.soundMode) {
                SoundMode.SILENT -> NovaColors.Crit
                SoundMode.DND -> NovaColors.DndPurple
                else -> Color.White
            }
            CompactSplitRow(
                h = h,
                padH = padH,
                cameraGap = camGap,
                left = {
                    if (isSilent) {
                        Box(
                            modifier = Modifier
                                .width((compactHDp * if (narrow) 0.86f else 1.12f).dp)
                                .height((compactHDp - 12f).coerceAtLeast(16f).dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(NovaColors.Crit),
                            contentAlignment = Alignment.Center
                        ) {
                            NovaIcon(d.soundMode.iconName, size = iconSz, tint = Color.White)
                        }
                    } else {
                        NovaIcon(d.soundMode.iconName, size = iconSz, tint = tint)
                    }
                },
                right = {
                    Text(d.soundMode.label, color = tint, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, fontFamily = InterFontFamily, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            )
        }
        ActivityKind.MISSED -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon("phonemissed", size = iconSz, tint = NovaColors.Crit) },
            right = { Text("Missed", color = NovaColors.Crit, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        )
        ActivityKind.FACEID -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon("face", size = iconSz, tint = NovaColors.Live) },
            right = { Spacer(Modifier.width(1.dp)) }
        )
        ActivityKind.HEADPHONES -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon("headphones", size = iconSz, tint = Color.White) },
            right = { Text("Wired", color = Color.White, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        )
        ActivityKind.NETWORK -> {
            val toneColor = networkToneColor(d.netTone)
            CompactSplitRow(
                h = h,
                padH = padH,
                cameraGap = camGap,
                left = { NovaIcon(d.netIcon, size = iconSz, tint = toneColor) },
                right = { Text(d.netTitle, color = toneColor, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            )
        }
        ActivityKind.CAMERA -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon("camera", size = iconSz, tint = NovaColors.CamGreen) },
            right = { PulsingPrivacyDot(NovaColors.CamGreen, reduceMotion = s.reduce) }
        )
        ActivityKind.MIC -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon("micfill", size = iconSz, tint = NovaColors.MicOrange) },
            right = { PulsingPrivacyDot(NovaColors.MicOrange, reduceMotion = s.reduce) }
        )
        ActivityKind.TORCH -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon("torch", size = iconSz, tint = NovaColors.TorchYellow) },
            right = { Text("On", color = NovaColors.TorchYellow, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        )
        ActivityKind.AIRPLANE -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon("plane", size = iconSz, tint = NovaColors.AirOrange) },
            right = { Text(if (d.sysOn) "On" else "Off", color = NovaColors.AirOrange, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        )
        ActivityKind.WIFI -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon(d.wifiIcon, size = iconSz, tint = NovaColors.Link) },
            right = { Text(if (d.sysOn) "On" else "Off", color = NovaColors.Link, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        )
        ActivityKind.NFC -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon("nfc", size = iconSz, tint = NovaColors.Link) },
            right = { Text(if (d.sysOn) "On" else "Off", color = NovaColors.Link, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        )
        ActivityKind.FOCUS -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon("moon", size = iconSz, tint = NovaColors.FocusViolet) },
            right = { Text(if (d.sysOn) "On" else "Off", color = NovaColors.FocusViolet, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        )
        ActivityKind.SCREENREC -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { Box(Modifier.size(10.dp).clip(CircleShape).background(NovaColors.Crit)) },
            right = { RollingDigitsText(NovaData.formatMmSs(d.elapsed), NovaColors.Crit, txtSp.sp, FontWeight.SemiBold, s.reduce) }
        )
        ActivityKind.VOICEREC -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { EqualizerWave(d.running, NovaColors.Crit, bars = if (narrow) 4 else 6, height = (s.height * 0.46f).dp, reduceMotion = s.reduce) },
            right = { RollingDigitsText(NovaData.formatMmSs(d.elapsed), NovaColors.Crit, txtSp.sp, FontWeight.SemiBold, s.reduce) }
        )
        ActivityKind.ALARM -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon(if (d.alarmState == "ringing") "alarm" else "snooze", size = iconSz, tint = NovaColors.Warn) },
            right = {
                val alarmCompactText = if (isRealOverlay) {
                    d.realAlarmTime ?: if (d.alarmState == "ringing") "Alarm" else "Snoozed"
                } else {
                    if (d.alarmState == "ringing") d.alarmTime else NovaData.formatMmSs(ceil(d.alarmLeft))
                }
                Text(
                    alarmCompactText,
                    color = NovaColors.Warn,
                    fontSize = txtSp.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        )
        ActivityKind.DOWNLOAD -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = {
                if (isRealOverlay && (d.realDlIndeterminate || !d.realDlHasPercent)) {
                    IndeterminateProgressRing(NovaColors.Link, (s.height * 0.68f).dp, 2.8.dp, reduceMotion = s.reduce) {
                        NovaIcon("download", size = (s.height * 0.35f).dp, tint = NovaColors.Link)
                    }
                } else {
                    ProgressRing(d.dlProgress, NovaColors.Link, (s.height * 0.68f).dp, 2.8.dp) {
                        NovaIcon("download", size = (s.height * 0.35f).dp, tint = NovaColors.Link)
                    }
                }
            },
            right = {
                if (isRealOverlay && (d.realDlIndeterminate || !d.realDlHasPercent)) {
                    Text(if (d.paused) "Paused" else "…", color = NovaColors.Link, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                } else {
                    RollingDigitsText("${(d.dlProgress * 100).toInt()}%", NovaColors.Link, txtSp.sp, FontWeight.SemiBold, s.reduce)
                }
            }
        )
        ActivityKind.HOTSPOT -> {
            val tint = if (isRealOverlay && !d.realHsOn) NovaColors.Fg2 else NovaColors.Live
            val rightLabel = if (isRealOverlay) {
                when {
                    !d.realHsOn -> "Off"
                    d.realHsCountKnown -> "${d.hsDevices}"
                    else -> "On"
                }
            } else {
                "${d.hsDevices}"
            }
            CompactSplitRow(
                h = h,
                padH = padH,
                cameraGap = camGap,
                left = { NovaIcon("hotspot", size = iconSz, tint = tint) },
                right = { Text(rightLabel, color = tint, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
            )
        }
        ActivityKind.WORKOUT -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = {
                ProgressRing(d.wkLeft / d.wkLen.coerceAtLeast(1f), NovaColors.WorkoutLime, (s.height * 0.68f).dp, 2.8.dp) {
                    NovaIcon("dumbbell", size = (s.height * 0.35f).dp, tint = NovaColors.WorkoutLime)
                }
            },
            right = {
                RollingDigitsText(
                    NovaData.formatMmSs(ceil(d.wkLeft)),
                    if (d.wkRest) NovaColors.WorkoutLime else NovaColors.WorkoutCyan,
                    txtSp.sp,
                    FontWeight.SemiBold,
                    s.reduce
                )
            }
        )
        ActivityKind.RAIN -> CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = { NovaIcon("umbrella", size = iconSz, tint = NovaColors.RainBlue) },
            right = {
                Column(horizontalAlignment = Alignment.End) {
                    Text("RAIN", color = NovaColors.RainBlue, fontSize = (s.height * 0.20f * tk).sp, fontWeight = FontWeight.Bold, lineHeight = (s.height * 0.21f * tk).sp)
                    Text("${d.rainMins}m", color = NovaColors.RainBlue, fontSize = (s.height * 0.34f * tk).sp, fontWeight = FontWeight.SemiBold, lineHeight = (s.height * 0.36f * tk).sp)
                }
            }
        )
        ActivityKind.SCORE -> CompactLiveScoreRow(
            d = d,
            s = s,
            h = h,
            padH = padH,
            camGap = camGap,
            tk = tk,
            isRealOverlay = isRealOverlay
        )
    }
    }
}

@Composable
internal fun CompactSplitRow(
    h: Dp,
    padH: Dp,
    cameraGap: Dp,
    leadingOnly: Boolean = false,
    left: @Composable () -> Unit,
    right: @Composable () -> Unit
) {
    val showSafeGuide by SafeAreaDebugGuide.enabled.collectAsState()
    if (LocalCompactVertical.current) {
        // Landscape: a slim vertical pill along the camera edge. The camera sits in the middle, so the
        // first item fills the half above it and the second fills the half below it (nothing left blank).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(LocalCompactVerticalLength.current)
                .padding(vertical = padH, horizontal = 6.dp)
        ) {
            Box(modifier = Modifier.align(Alignment.TopCenter), contentAlignment = Alignment.Center) { left() }
            Box(modifier = Modifier.align(Alignment.BottomCenter), contentAlignment = Alignment.Center) { right() }
        }
        return
    }
    val safe = IslandDesignTokens.capsuleSafeArea(h.value)
    val effPadH = maxOf(padH, safe.horizontalPadDp.dp)
    val effPadV = safe.verticalPadDp.dp
    val effLeadingOnly = leadingOnly || LocalCompactLeadingOnly.current
    if (effLeadingOnly) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(h)
                .debugSafeAreaGuide(h.value, showSafeGuide)
                .padding(horizontal = effPadH, vertical = effPadV),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(modifier = Modifier.widthIn(max = IslandDesignTokens.CompactSideMaxWidthDp)) {
                left()
            }
        }
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(h)
            .debugSafeAreaGuide(h.value, showSafeGuide)
            .padding(horizontal = effPadH, vertical = effPadV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = IslandDesignTokens.CompactSideMaxWidthDp),
            contentAlignment = Alignment.CenterStart
        ) {
            left()
        }
        Spacer(Modifier.width(cameraGap))
        Box(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = IslandDesignTokens.CompactSideMaxWidthDp),
            contentAlignment = Alignment.CenterEnd
        ) {
            right()
        }
    }
}

/* ==================== BUBBLE (SIDE CIRCLE) VIEW ==================== */
@Composable
fun BubbleContent(
    kind: ActivityKind,
    d: ActivityData,
    s: NovaSettings,
    isRealOverlay: Boolean = false,
    bubbleSizeDp: Dp = IslandDesignTokens.compactHeightDp(s).dp
) {
    val tight = bubbleSizeDp <= 30.dp
    val sz = (bubbleSizeDp.value * if (tight) 0.68f else 0.70f).dp
    val iconSz = (bubbleSizeDp.value * if (tight) 0.50f else 0.48f * (s.iconK / 100f).coerceIn(0.85f, 1.15f)).dp
    val liveTextSp = if (tight) 8.5f else 9.5f
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (d.done != null) {
            if (isRealOverlay && d.doneIsError) {
                NovaIcon("x", size = iconSz, tint = NovaColors.Crit)
            } else {
                DoneCheckmark(size = sz, reduceMotion = s.reduce)
            }
            return
        }
        when (kind) {
            ActivityKind.MUSIC -> {
                Box(contentAlignment = Alignment.Center) {
                    if (isRealOverlay) {
                        RealArtworkTile(d.realTrackArt ?: d.realAppIcon, sz, sz / 2, fallbackIcon = "music")
                    } else {
                        AlbumArt(d.trackIndex, size = sz, cornerRadius = sz / 2)
                    }
                    if (d.playing && !tight) {
                        val accent = IslandDesignTokens.activityAccentColor(kind, d, isRealOverlay)
                        Box(
                            modifier = Modifier
                                .size(sz)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.42f)),
                            contentAlignment = Alignment.Center
                        ) {
                            EqualizerWave(
                                playing = true,
                                color = accent,
                                bars = 3,
                                height = (bubbleSizeDp.value * 0.34f).dp,
                                reduceMotion = s.reduce
                            )
                        }
                    }
                }
            }
            ActivityKind.VIDEOCALL -> {
                if (isRealOverlay) {
                    RealPersonAvatarWithBadge(
                        avatarBitmap = d.realAvatar,
                        fallbackLetter = d.realCallerName?.take(1),
                        fallbackIcon = "video",
                        appBadgeBitmap = d.realAppIcon,
                        size = sz
                    )
                } else {
                    IslandAvatar(NovaData.CALLER_INITIALS, sz)
                }
            }
            ActivityKind.NAV -> {
                if (isRealOverlay) {
                    if (d.realNavIcon != null) {
                        RealArtworkTile(d.realNavIcon, sz, sz / 2, fallbackIcon = d.realNavTurnIconName)
                    } else {
                        NovaIcon(d.realNavTurnIconName, size = iconSz, tint = NovaColors.NavTurnBlue)
                    }
                } else {
                    NovaIcon(NovaData.ROUTE[d.navStep].actionIcon, size = iconSz, tint = NovaColors.NavTurnBlue)
                }
            }
            ActivityKind.RIDE -> {
                val accent = if (d.realRideArrived) NovaColors.Live else NovaColors.RideAmber
                val liveLabel = when {
                    d.realRideArrived -> "Arr"
                    d.realRideMinutes != null -> "${d.realRideMinutes}m"
                    !isRealOverlay -> "4m"
                    else -> null
                }
                if (liveLabel != null) {
                    Text(liveLabel, color = accent, fontSize = liveTextSp.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                } else if (isRealOverlay && d.realAppIcon != null) {
                    RealArtworkTile(d.realAppIcon, sz, sz / 2, fallbackIcon = "car")
                } else {
                    NovaIcon("car", size = iconSz, tint = accent)
                }
            }
            ActivityKind.FLIGHT -> {
                val gate = if (isRealOverlay) d.realFlightGate else (d.realFlightGate ?: "A12")
                if (!gate.isNullOrBlank() && gate.length <= 4 && !tight) {
                    Text(gate, color = NovaColors.FlightSky, fontSize = liveTextSp.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                } else if (isRealOverlay && d.realAppIcon != null) {
                    RealArtworkTile(d.realAppIcon, sz, sz / 2, fallbackIcon = "plane")
                } else {
                    NovaIcon("plane", size = iconSz, tint = NovaColors.FlightSky)
                }
            }
            ActivityKind.TRANSIT -> {
                val accent = if (d.realTransitLate) NovaColors.Warn else NovaColors.TransitMint
                val pf = if (isRealOverlay) d.realTransitPlatform else (d.realTransitPlatform ?: "4")
                if (!pf.isNullOrBlank() && pf.length <= 3 && !tight) {
                    Text("P$pf", color = accent, fontSize = liveTextSp.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                } else if (isRealOverlay && d.realAppIcon != null) {
                    RealArtworkTile(d.realAppIcon, sz, sz / 2, fallbackIcon = "train")
                } else {
                    NovaIcon("train", size = iconSz, tint = accent)
                }
            }
            ActivityKind.EARBUDS -> {
                val pct = d.earbudBattery ?: listOfNotNull(d.earbudLeftBattery, d.earbudRightBattery).minOrNull()
                    ?: if (isRealOverlay) null else 84
                if (d.earbudConnected && pct != null && !tight) {
                    Text("$pct%", color = NovaColors.EarbudsCyan, fontSize = liveTextSp.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                } else {
                    NovaIcon("earbuds", size = iconSz, tint = if (d.earbudConnected) NovaColors.EarbudsCyan else IslandDesignTokens.SecondaryText)
                }
            }
            ActivityKind.TRANSFER -> {
                val accent = when {
                    d.transferFailed -> NovaColors.Crit
                    d.transferComplete -> NovaColors.Live
                    else -> NovaColors.TransferBlue
                }
                val pct = d.transferPercent ?: if (isRealOverlay) null else 62
                if (!d.transferFailed && !d.transferComplete && pct != null && !tight) {
                    ProgressRing(pct / 100f, accent, (bubbleSizeDp.value * 0.78f).dp, 2.5.dp) {
                        Text("$pct", color = accent, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                } else if (isRealOverlay && d.realAppIcon != null) {
                    RealArtworkTile(d.realAppIcon, sz, sz / 2, fallbackIcon = "transfer")
                } else {
                    NovaIcon("transfer", size = iconSz, tint = accent)
                }
            }
            ActivityKind.CASTING -> NovaIcon("cast", size = iconSz, tint = NovaColors.CastIndigo)
            ActivityKind.CAR -> NovaIcon("car", size = iconSz, tint = NovaColors.CarEmerald)
            ActivityKind.WATCH -> {
                val pct = d.watchBattery ?: if (isRealOverlay) null else 78
                if (d.watchConnected && pct != null && !tight) {
                    Text("$pct%", color = NovaColors.WatchTeal, fontSize = liveTextSp.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                } else {
                    NovaIcon("watch", size = iconSz, tint = if (d.watchConnected) NovaColors.WatchTeal else IslandDesignTokens.SecondaryText)
                }
            }
            ActivityKind.DELIVERY -> {
                val appName = d.realAppName ?: "Delivery"
                RealArtworkTile(d.realAppIcon, sz, sz / 2, fallbackLetter = appName.take(1), fallbackIcon = "bag")
            }
            ActivityKind.NOTIF -> {
                if (isRealOverlay) {
                    RealPersonAvatarWithBadge(
                        avatarBitmap = d.realAvatar,
                        fallbackLetter = (d.realSender ?: d.realAppName)?.take(1),
                        fallbackIcon = "bell",
                        appBadgeBitmap = d.realAppIcon,
                        size = sz
                    )
                } else {
                    NovaMono(NovaData.appById(d.appId), size = sz, cornerRadius = sz / 2, fontSizeSp = 11f)
                }
            }
            ActivityKind.TIMER -> {
                val frac = (d.timerLeft / d.timerLen.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val sec = ceil(d.timerLeft).toInt().coerceAtLeast(0)
                val lbl = if (sec >= 60) "${sec / 60}m" else "${sec}s"
                ProgressRing(frac, NovaColors.Warn, (bubbleSizeDp.value * 0.78f).dp, 2.5.dp) {
                    if (!tight) {
                        Text(lbl, color = NovaColors.Warn, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
            ActivityKind.STOPWATCH -> {
                val sec = d.elapsed.toInt().coerceAtLeast(0)
                val lbl = if (sec >= 60) "${sec / 60}m" else "${sec}s"
                if (!tight) {
                    Text(lbl, color = NovaColors.Warn, fontSize = liveTextSp.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                } else {
                    NovaIcon("stopwatch", size = iconSz, tint = NovaColors.Warn)
                }
            }
            ActivityKind.CHARGING -> {
                if (!tight) {
                    Text("${d.batteryLevel}%", color = NovaColors.Live, fontSize = liveTextSp.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                } else {
                    NovaIcon("bolt", size = iconSz, tint = NovaColors.Live)
                }
            }
            ActivityKind.ONGOING, ActivityKind.INCOMING -> NovaIcon("phone", size = iconSz, tint = NovaColors.Live)
            ActivityKind.SCREENREC -> Box(Modifier.size(10.dp).clip(CircleShape).background(NovaColors.Crit))
            ActivityKind.VOICEREC -> NovaIcon("mic", size = iconSz, tint = NovaColors.Crit)
            ActivityKind.BLUETOOTH -> NovaIcon("wireless", size = iconSz, tint = NovaColors.Link)
            ActivityKind.HEADPHONES -> NovaIcon("headphones", size = iconSz, tint = Color.White)
            ActivityKind.NETWORK -> NovaIcon(d.netIcon, size = iconSz, tint = networkToneColor(d.netTone))
            ActivityKind.CAMERA -> NovaIcon("camera", size = iconSz, tint = NovaColors.CamGreen)
            ActivityKind.MIC -> NovaIcon("micfill", size = iconSz, tint = NovaColors.MicOrange)
            ActivityKind.TORCH -> NovaIcon("torch", size = iconSz, tint = NovaColors.TorchYellow)
            ActivityKind.AIRPLANE -> NovaIcon("plane", size = iconSz, tint = NovaColors.AirOrange)
            ActivityKind.WIFI -> NovaIcon(d.wifiIcon, size = iconSz, tint = NovaColors.Link)
            ActivityKind.NFC -> NovaIcon("nfc", size = iconSz, tint = NovaColors.Link)
            ActivityKind.FOCUS -> NovaIcon("moon", size = iconSz, tint = NovaColors.FocusViolet)
            ActivityKind.MISSED -> NovaIcon("phonemissed", size = iconSz, tint = NovaColors.Crit)
            ActivityKind.LOWBAT -> {
                if (!tight) {
                    Text("${d.batteryLevel}%", color = NovaColors.Crit, fontSize = liveTextSp.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                } else {
                    NovaIcon("battery", size = iconSz, tint = NovaColors.Crit)
                }
            }
            ActivityKind.ALARM -> NovaIcon(if (d.alarmState == "ringing") "alarm" else "snooze", size = iconSz, tint = NovaColors.Warn)
            ActivityKind.DOWNLOAD -> {
                val ringSz = (bubbleSizeDp.value * 0.78f).dp
                if (isRealOverlay && (d.realDlIndeterminate || !d.realDlHasPercent)) {
                    IndeterminateProgressRing(NovaColors.Link, ringSz, 2.5.dp, reduceMotion = s.reduce) {
                        NovaIcon("download", size = (bubbleSizeDp.value * 0.36f).dp, tint = NovaColors.Link)
                    }
                } else {
                    val pct = (d.dlProgress * 100f).roundToInt().coerceIn(0, 100)
                    ProgressRing(d.dlProgress, NovaColors.Link, ringSz, 2.5.dp) {
                        if (!tight) {
                            Text("$pct", color = NovaColors.Link, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        } else {
                            NovaIcon("download", size = (bubbleSizeDp.value * 0.36f).dp, tint = NovaColors.Link)
                        }
                    }
                }
            }
            ActivityKind.HOTSPOT -> NovaIcon("hotspot", size = iconSz, tint = if (isRealOverlay && !d.realHsOn) IslandDesignTokens.SecondaryText else NovaColors.Live)
            ActivityKind.WORKOUT -> {
                val sec = ceil(d.wkLeft).toInt().coerceAtLeast(0)
                val lbl = if (sec >= 60) "${sec / 60}m" else "${sec}s"
                ProgressRing(d.wkLeft / d.wkLen.coerceAtLeast(1f), NovaColors.WorkoutLime, (bubbleSizeDp.value * 0.78f).dp, 2.5.dp) {
                    if (!tight) {
                        Text(lbl, color = NovaColors.WorkoutLime, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    } else {
                        NovaIcon("dumbbell", size = (bubbleSizeDp.value * 0.36f).dp, tint = NovaColors.WorkoutLime)
                    }
                }
            }
            ActivityKind.RAIN -> {
                if (!tight) {
                    Text("${d.rainMins}m", color = NovaColors.RainBlue, fontSize = liveTextSp.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                } else {
                    NovaIcon("umbrella", size = iconSz, tint = NovaColors.RainBlue)
                }
            }
            ActivityKind.SCORE -> {
                if (!tight && !isRealOverlay) {
                    Text("${d.scoreA}-${d.scoreB}", color = NovaColors.Live, fontSize = liveTextSp.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                } else if (!tight && isRealOverlay && !d.realScoreValA.isNullOrBlank() && d.realScoreValA.length <= 5) {
                    Text(d.realScoreValA, color = NovaColors.Live, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                } else {
                    NovaIcon("ball", size = iconSz, tint = NovaColors.Live)
                }
            }
            else -> NovaIcon("bell", size = iconSz, tint = Color.White)
        }
    }
}

/* ==================== GLANCE (LANDSCAPE ALERT) VIEW ==================== */
@Composable
fun GlanceIslandContent(
    kind: ActivityKind,
    d: ActivityData,
    s: NovaSettings,
    locked: Boolean,
    isRealOverlay: Boolean = false,
    capsuleHeightDp: Float = IslandDesignTokens.LANDSCAPE_MIN_TWO_LINE_HEIGHT_DP
) {
    val safe = IslandDesignTokens.capsuleSafeArea(capsuleHeightDp)
    val iconSz = safe.maxIconSizeDp.dp
    val showSafeGuide by SafeAreaDebugGuide.enabled.collectAsState()

    CompositionLocalProvider(LocalGlanceHeightDp provides capsuleHeightDp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = capsuleHeightDp.dp)
                .debugSafeAreaGuide(capsuleHeightDp, showSafeGuide)
                .padding(horizontal = safe.horizontalPadDp.dp, vertical = safe.verticalPadDp.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(safe.contentGapDp.dp)
        ) {
            when (kind) {
                ActivityKind.INCOMING -> {
                    if (isRealOverlay) {
                        val title = realCallerTitle(d, s, locked, "Incoming call")
                        val hidePic = locked && s.lockHide
                        RealPersonAvatarWithBadge(
                            avatarBitmap = if (hidePic) null else d.realAvatar,
                            fallbackLetter = if (hidePic) null else d.realCallerName?.take(1),
                            fallbackIcon = "phone",
                            appBadgeBitmap = d.realAppIcon,
                            size = iconSz
                        )
                        GlanceTexts(title, "Calling you", NovaColors.Live, Modifier.weight(1f))
                    } else {
                        IslandAvatar(NovaData.CALLER_INITIALS, iconSz)
                        GlanceTexts(NovaData.CALLER_NAME, "Calling you", NovaColors.Live, Modifier.weight(1f))
                    }
                    NovaIcon("phone", size = 18.dp, tint = NovaColors.Live)
                }
                ActivityKind.MISSED -> {
                    if (isRealOverlay) {
                        val title = realCallerTitle(d, s, locked, "Missed call")
                        val hidePic = locked && s.lockHide
                        RealPersonAvatarWithBadge(
                            avatarBitmap = if (hidePic) null else d.realAvatar,
                            fallbackLetter = if (hidePic) null else d.realCallerName?.take(1),
                            fallbackIcon = "phone",
                            appBadgeBitmap = d.realAppIcon,
                            size = iconSz
                        )
                        GlanceTexts(title, "Missed call", NovaColors.Crit, Modifier.weight(1f))
                    } else {
                        IslandAvatar(NovaData.CALLER_INITIALS, iconSz)
                        GlanceTexts(NovaData.CALLER_NAME, "Missed call", NovaColors.Crit, Modifier.weight(1f))
                    }
                    NovaIcon("phonemissed", size = 18.dp, tint = NovaColors.Crit)
                }
                ActivityKind.NOTIF -> {
                    val n = resolveNotif(d, s, locked, isRealOverlay)
                    val hidePic = (locked && s.lockHide) || s.preview == NotifPreviewMode.HIDDEN
                    if (isRealOverlay) {
                        RealPersonAvatarWithBadge(
                            avatarBitmap = if (hidePic) null else d.realAvatar,
                            fallbackLetter = if (hidePic) null else n.from.ifBlank { n.appName }.take(1),
                            fallbackIcon = "bell",
                            appBadgeBitmap = d.realAppIcon,
                            size = iconSz
                        )
                    } else {
                        NovaMono(NovaData.appById(n.appId), size = iconSz, cornerRadius = iconSz / 2f, fontSizeSp = 14f)
                    }
                    val gTitle = n.from.ifBlank { n.appName }
                    val gSub = n.text.ifBlank { if (!hidePic && s.preview == NotifPreviewMode.FULL && d.realMessagePhoto != null) "Photo" else "" }
                    GlanceTexts(gTitle, gSub, Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
                    if (gTitle != n.appName) {
                        Text(
                            text = n.appName,
                            color = IslandDesignTokens.CaptionText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 76.dp)
                        )
                    }
                }
                ActivityKind.RIDE -> GlanceRideContent(d = d, s = s, locked = locked, isRealOverlay = isRealOverlay)
                ActivityKind.FLIGHT -> GlanceFlightContent(d = d, s = s, locked = locked, isRealOverlay = isRealOverlay)
                ActivityKind.TRANSIT -> GlanceTransitContent(d = d, s = s, locked = locked, isRealOverlay = isRealOverlay)
                ActivityKind.EARBUDS -> GlanceEarbudsContent(d = d, isRealOverlay = isRealOverlay)
                ActivityKind.TRANSFER -> GlanceTransferContent(d = d, s = s, locked = locked, isRealOverlay = isRealOverlay)
                ActivityKind.CASTING -> GlanceCastingContent(d = d)
                ActivityKind.CAR -> GlanceCarContent(d = d)
                ActivityKind.WATCH -> GlanceWatchContent(d = d, isRealOverlay = isRealOverlay)
                ActivityKind.DELIVERY -> {
                    val hidden = isRealOverlay && locked && s.lockHide
                    val appName = d.realAppName ?: "Delivery"
                    RealArtworkTile(d.realAppIcon, iconSz, iconSz / 2f, fallbackLetter = appName.take(1), fallbackIcon = "bag")
                    if (hidden) {
                        GlanceTexts(appName, "Content hidden", Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
                    } else {
                        val t = if (d.realDeliveryDelivered) "Delivered" else (d.realDeliveryTitle ?: appName)
                        val sub = d.realDeliveryText?.takeIf { it != t } ?: appName
                        GlanceTexts(t, sub, Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
                        val badge = if (d.realDeliveryDelivered) {
                            null
                        } else {
                            d.realDeliveryEta ?: d.realDeliveryProgress?.let { "${(it * 100).toInt()}%" }
                        }
                        if (!badge.isNullOrBlank()) {
                            Text(
                                text = badge,
                                color = NovaColors.Live,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                ActivityKind.TIMERDONE -> {
                    IslandOrb("timer", iconSz, NovaColors.Warn)
                    GlanceTexts("Time’s up", "Timer finished", Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
                }
                ActivityKind.LOWBAT -> {
                    IslandOrb("battery", iconSz, NovaColors.Crit)
                    GlanceTexts("Low battery", "${d.batteryLevel}% left", Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
                }
                ActivityKind.SOUND -> {
                    IslandOrb(d.soundMode.iconName, iconSz, Color.White)
                    GlanceTexts(d.soundMode.label, "Sound mode", Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
                }
                ActivityKind.NETWORK -> {
                    val toneColor = networkToneColor(d.netTone)
                    IslandOrb(d.netIcon, iconSz, toneColor)
                    GlanceTexts(d.netTitle, d.netSub, Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
                }
                ActivityKind.CAMERA -> {
                    IslandOrb("camera", iconSz, NovaColors.CamGreen)
                    GlanceTexts("Camera in use", "Some app or system service is using it", Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
                }
                ActivityKind.MIC -> {
                    IslandOrb("micfill", iconSz, NovaColors.MicOrange)
                    GlanceTexts("Microphone in use", "An app is recording audio", Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
                }
                ActivityKind.TORCH -> {
                    IslandOrb("torch", iconSz, NovaColors.TorchYellow)
                    GlanceTexts("Flashlight on", if (d.torchCanTurnOff) "Tap to turn off" else "Shining now", Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
                }
                ActivityKind.AIRPLANE -> {
                    IslandOrb("plane", iconSz, NovaColors.AirOrange)
                    GlanceTexts(
                        if (d.sysOn) "Airplane mode on" else "Airplane mode off",
                        if (d.sysOn) "Radios are off" else "Radios are back on",
                        Color.White.copy(alpha = 0.62f),
                        Modifier.weight(1f)
                    )
                }
                ActivityKind.WIFI -> {
                    IslandOrb(d.wifiIcon, iconSz, NovaColors.Link)
                    GlanceTexts(d.wifiTitle, d.wifiSub, Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
                }
                ActivityKind.NFC -> {
                    IslandOrb("nfc", iconSz, NovaColors.Link)
                    GlanceTexts(
                        if (d.sysOn) "NFC on" else "NFC off",
                        if (d.sysOn) "Ready to tap" else "Turned off",
                        Color.White.copy(alpha = 0.62f),
                        Modifier.weight(1f)
                    )
                }
                ActivityKind.FOCUS -> {
                    IslandOrb("moon", iconSz, NovaColors.FocusViolet)
                    GlanceTexts(
                        if (d.sysOn) "Focus on" else "Focus off",
                        if (d.sysOn) "Do Not Disturb is on" else "Back to normal",
                        Color.White.copy(alpha = 0.62f),
                        Modifier.weight(1f)
                    )
                }
                ActivityKind.ALARM -> {
                    Box(Modifier.size(iconSz), contentAlignment = Alignment.Center) {
                        NovaIcon(if (d.alarmState == "ringing") "alarm" else "snooze", size = iconSz * 0.72f, tint = NovaColors.Warn)
                    }
                    if (isRealOverlay) {
                        val title = if (d.realAlarmTime != null) "Alarm ${d.realAlarmTime}" else "Alarm"
                        GlanceTexts(title, d.realAlarmLabel.orEmpty(), Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
                    } else {
                        GlanceTexts("Alarm ${d.alarmTime}", d.alarmLabel, Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
                    }
                }
                else -> {}
            }
        }
    }
}

@Composable
internal fun GlanceTexts(title: String, sub: String, subColor: Color, modifier: Modifier) {
    val highContrastSub = if (subColor == Color.White.copy(alpha = 0.62f)) IslandDesignTokens.SecondaryText else subColor
    Column(modifier = modifier) {
        Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (sub.isNotBlank()) {
            Text(sub, color = highContrastSub, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/* ==================== MEDIUM VIEW (ONE ROW) ==================== */
@Composable
fun MediumIslandContent(
    kind: ActivityKind,
    d: ActivityData,
    s: NovaSettings,
    clearTopDp: Dp,
    onAction: (String, String) -> Unit,
    isRealOverlay: Boolean = false,
    locked: Boolean = false
) {
    val ik = s.iconK / 100f
    val tk = s.textK / 100f
    val topPad = maxOf(12.dp, clearTopDp)

    Box(modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = topPad, bottom = 12.dp)) {
        if (d.done != null) {
            MediumRow(
                lead = {
                    if (isRealOverlay && d.doneIsError) {
                        IslandOrb("x", (42f * ik).dp, NovaColors.Crit)
                    } else {
                        DoneCheckmark(size = (42f * ik).dp, reduceMotion = s.reduce)
                    }
                },
                title = d.done,
                titleColor = if (isRealOverlay && d.doneIsError) NovaColors.Crit else Color.White,
                sub = if (isRealOverlay) (d.doneSub ?: "") else "Demonstration only",
                tk = tk
            )
            return
        }

        when (kind) {
            ActivityKind.MUSIC -> {
                if (isRealOverlay) {
                    val accent = d.realTrackAccentArgb?.let { Color(it.toInt()) } ?: Color.White
                    MediumRow(
                        lead = { RealArtworkTile(d.realTrackArt ?: d.realAppIcon, (46f * ik).dp, 12.dp, fallbackIcon = "music") },
                        title = d.realTrackTitle.orEmpty(),
                        sub = d.realTrackArtist.orEmpty(),
                        tk = tk,
                        tail = { EqualizerWave(d.playing, accent, bars = 7, reduceMotion = s.reduce) }
                    )
                } else {
                    val track = NovaData.TRACKS[d.trackIndex]
                    MediumRow(
                        lead = { AlbumArt(d.trackIndex, (46f * ik).dp, 12.dp) },
                        title = track.title,
                        sub = track.artist,
                        tk = tk,
                        tail = { EqualizerWave(d.playing, track.hue, bars = 7, reduceMotion = s.reduce) }
                    )
                }
            }
            ActivityKind.INCOMING -> {
                if (isRealOverlay) {
                    val caller = realCallerTitle(d, s, locked, "Incoming call")
                    val hidePic = locked && s.lockHide
                    val hasButtons = d.realCallHasDecline || d.realCallHasAnswer
                    MediumRow(
                        lead = {
                            RealPersonAvatarWithBadge(
                                avatarBitmap = if (hidePic) null else d.realAvatar,
                                fallbackLetter = if (hidePic) null else d.realCallerName?.take(1),
                                fallbackIcon = "phone",
                                appBadgeBitmap = d.realAppIcon,
                                size = (46f * ik).dp,
                                ripple = true
                            )
                        },
                        title = caller,
                        sub = "Incoming call",
                        tk = tk,
                        tail = if (hasButtons) {
                            {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (d.realCallHasDecline) {
                                        IslandCircleBtn("hangup", "Decline call", NovaColors.DeclineRed, Color.White, (44f * ik).dp) { onAction("decline", "") }
                                    }
                                    if (d.realCallHasAnswer) {
                                        IslandCircleBtn("phone", "Accept call", NovaColors.AcceptGreen, Color.White, (44f * ik).dp) { onAction("accept", "") }
                                    }
                                }
                            }
                        } else null
                    )
                } else {
                    MediumRow(
                        lead = { IslandAvatar(NovaData.CALLER_INITIALS, (46f * ik).dp, ripple = true) },
                        title = NovaData.CALLER_NAME,
                        sub = "Incoming call",
                        tk = tk,
                        tail = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IslandCircleBtn("hangup", "Decline call", NovaColors.DeclineRed, Color.White, (44f * ik).dp) { onAction("decline", "") }
                                IslandCircleBtn("phone", "Accept call", NovaColors.AcceptGreen, Color.White, (44f * ik).dp) { onAction("accept", "") }
                            }
                        }
                    )
                }
            }
            ActivityKind.ONGOING -> {
                if (isRealOverlay) {
                    val caller = realCallerTitle(d, s, locked, "Ongoing call")
                    val hidePic = locked && s.lockHide
                    val sub = if (d.realCallHasDuration) NovaData.formatMmSs(d.elapsed.coerceAtLeast(0f)) else "In call"
                    MediumRow(
                        lead = {
                            RealPersonAvatarWithBadge(
                                avatarBitmap = if (hidePic) null else d.realAvatar,
                                fallbackLetter = if (hidePic) null else d.realCallerName?.take(1),
                                fallbackIcon = "phone",
                                appBadgeBitmap = d.realAppIcon,
                                size = (46f * ik).dp
                            )
                        },
                        title = caller,
                        sub = sub,
                        subColor = NovaColors.Live,
                        tk = tk,
                        tail = if (d.realCallHasHangup) {
                            {
                                IslandCircleBtn("hangup", "End call", NovaColors.DeclineRed, Color.White, (44f * ik).dp) { onAction("end", "") }
                            }
                        } else null
                    )
                } else {
                    MediumRow(
                        lead = { IslandAvatar(NovaData.CALLER_INITIALS, (46f * ik).dp) },
                        title = NovaData.CALLER_NAME,
                        sub = "${NovaData.formatMmSs(d.elapsed)}${if (d.hold) " · On hold" else ""}",
                        subColor = NovaColors.Live,
                        tk = tk,
                        tail = {
                            IslandCircleBtn("hangup", "End call", NovaColors.DeclineRed, Color.White, (44f * ik).dp) { onAction("end", "") }
                        }
                    )
                }
            }
            ActivityKind.TIMER -> Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isRealOverlay) {
                    // Show at most 1 main real button in Medium pop-up (full controls stay in Expanded)
                    d.realTimerActions.take(1).forEachIndexed { idx, label ->
                        val lower = label.lowercase()
                        val icon = when {
                            lower.contains("pause") -> "pause"
                            lower.contains("resume") || lower.contains("start") || lower.contains("play") -> "play"
                            lower.contains("cancel") || lower.contains("delete") || lower.contains("stop") || lower.contains("dismiss") -> "x"
                            lower.contains("reset") || lower.contains("repeat") -> "replay"
                            else -> null
                        }
                        if (icon != null) {
                            val isPrimary = icon == "pause" || icon == "play"
                            IslandCircleBtn(
                                icon = icon,
                                contentDescription = label,
                                bg = if (isPrimary) NovaColors.Warn.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.12f),
                                fg = if (isPrimary) NovaColors.Warn else Color.White,
                                size = (44f * ik).dp
                            ) { onAction("timer_action", idx.toString()) }
                        } else {
                            IslandPillBtn(
                                label = label,
                                bg = Color.White.copy(alpha = 0.12f),
                                fg = Color.White
                            ) { onAction("timer_action", idx.toString()) }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(if (d.running) "Timer" else "Paused", color = NovaColors.Warn, fontSize = (12.5f * tk).sp, fontWeight = FontWeight.Medium)
                    RollingDigitsText(formatTimerDisplay(ceil(d.timerLeft)), NovaColors.Warn, (30f * tk).sp, FontWeight.Normal, s.reduce)
                } else {
                    IslandCircleBtn(
                        if (d.running) "pause" else "play", "Toggle timer",
                        NovaColors.Warn.copy(alpha = 0.24f), NovaColors.Warn, (44f * ik).dp
                    ) { onAction("toggle", "") }
                    Spacer(Modifier.weight(1f))
                    Text(if (d.running) "Timer" else "Paused", color = NovaColors.Warn, fontSize = (12.5f * tk).sp, fontWeight = FontWeight.Medium)
                    RollingDigitsText(NovaData.formatMmSs(ceil(d.timerLeft)), NovaColors.Warn, (30f * tk).sp, FontWeight.Normal, s.reduce)
                }
            }
            ActivityKind.STOPWATCH -> Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isRealOverlay) {
                    d.realStopwatchActions.take(1).forEachIndexed { idx, label ->
                        val lower = label.lowercase()
                        val icon = when {
                            lower.contains("pause") || lower.contains("stop") -> "pause"
                            lower.contains("start") || lower.contains("resume") || lower.contains("play") -> "play"
                            lower.contains("lap") -> "flag"
                            lower.contains("reset") -> "replay"
                            else -> null
                        }
                        if (icon != null) {
                            val isPrimary = icon == "pause" || icon == "play"
                            IslandCircleBtn(
                                icon = icon,
                                contentDescription = label,
                                bg = if (isPrimary) NovaColors.Warn.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.12f),
                                fg = if (isPrimary) NovaColors.Warn else Color.White,
                                size = (44f * ik).dp
                            ) { onAction("act", idx.toString()) }
                        } else {
                            IslandPillBtn(label = label, bg = Color.White.copy(alpha = 0.12f), fg = Color.White) {
                                onAction("act", idx.toString())
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(if (d.running) "Stopwatch" else "Stopped", color = IslandDesignTokens.SecondaryText, fontSize = (12.5f * tk).sp, fontWeight = FontWeight.Medium)
                    RollingDigitsText(NovaData.formatMmSsPadded(d.elapsed), Color.White, (30f * tk).sp, FontWeight.Normal, s.reduce)
                } else {
                    IslandCircleBtn(
                        if (d.running) "pause" else "play", "Toggle stopwatch",
                        NovaColors.Warn.copy(alpha = 0.24f), NovaColors.Warn, (44f * ik).dp
                    ) { onAction("toggle", "") }
                    Spacer(Modifier.weight(1f))
                    Text("Stopwatch", color = IslandDesignTokens.SecondaryText, fontSize = (12.5f * tk).sp, fontWeight = FontWeight.Medium)
                    RollingDigitsText(NovaData.formatMmSsPadded(d.elapsed), Color.White, (30f * tk).sp, FontWeight.Normal, s.reduce)
                }
            }
            ActivityKind.BLUETOOTH -> MediumRow(
                lead = {
                    Box(Modifier.size((42f * ik).dp), contentAlignment = Alignment.Center) {
                        NovaIcon("headphones", size = (36f * ik).dp, tint = if (d.btConnected) Color.White else Color.White.copy(alpha = 0.55f))
                    }
                },
                title = d.btName,
                sub = if (d.btConnected) "Connected" else "Disconnected",
                flipOrder = true,
                tk = tk,
                tail = if (!isRealOverlay && d.btConnected) {
                    {
                        ProgressRing(d.btLevel / 100f, NovaColors.Live, (46f * ik).dp, 3.2.dp) {
                            Text("${d.btLevel}", color = NovaColors.Live, fontSize = (14f * tk).sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else null
            )
            ActivityKind.NAV -> {
                NavNormalCardContent(
                    d = d,
                    s = s,
                    ik = ik,
                    tk = tk,
                    locked = locked,
                    isRealOverlay = isRealOverlay,
                    onAction = onAction
                )
            }
            ActivityKind.RIDE -> MediumRideContent(
                d = d, s = s, ik = ik, tk = tk, locked = locked, isRealOverlay = isRealOverlay
            )
            ActivityKind.FLIGHT -> MediumFlightContent(
                d = d, s = s, ik = ik, tk = tk, locked = locked, isRealOverlay = isRealOverlay
            )
            ActivityKind.TRANSIT -> MediumTransitContent(
                d = d, s = s, ik = ik, tk = tk, locked = locked, isRealOverlay = isRealOverlay
            )
            ActivityKind.EARBUDS -> MediumEarbudsContent(
                d = d, ik = ik, tk = tk, isRealOverlay = isRealOverlay
            )
            ActivityKind.TRANSFER -> MediumTransferContent(
                d = d, s = s, ik = ik, tk = tk, locked = locked, isRealOverlay = isRealOverlay
            )
            ActivityKind.CASTING -> MediumCastingContent(
                d = d, ik = ik, tk = tk, onAction = onAction
            )
            ActivityKind.CAR -> MediumCarContent(
                d = d, ik = ik, tk = tk
            )
            ActivityKind.WATCH -> MediumWatchContent(
                d = d, ik = ik, tk = tk, isRealOverlay = isRealOverlay
            )
            ActivityKind.DELIVERY -> {
                val hidden = isRealOverlay && locked && s.lockHide
                val appName = d.realAppName ?: "Delivery"
                val delTitle = when {
                    hidden -> appName
                    d.realDeliveryDelivered -> "Delivered"
                    else -> d.realDeliveryTitle ?: d.realDeliveryText ?: appName
                }
                val delSub = if (hidden) "Content hidden" else (d.realDeliveryText?.takeIf { it != delTitle } ?: appName)
                MediumRow(
                    lead = { RealArtworkTile(d.realAppIcon, (42f * ik).dp, 12.dp, fallbackLetter = appName.take(1), fallbackIcon = "bag") },
                    title = delTitle,
                    sub = delSub,
                    tk = tk,
                    tail = if (!hidden && !d.realDeliveryDelivered) {
                        when {
                            !d.realDeliveryEta.isNullOrBlank() -> {
                                {
                                    Text(
                                        d.realDeliveryEta,
                                        color = NovaColors.Live,
                                        fontSize = (18f * tk).sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            d.realDeliveryProgress != null -> {
                                {
                                    ProgressRing(d.realDeliveryProgress, NovaColors.Live, (40f * ik).dp, 3.dp) {
                                        Text(
                                            "${(d.realDeliveryProgress * 100).toInt()}%",
                                            color = NovaColors.Live,
                                            fontSize = (11f * tk).sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            else -> null
                        }
                    } else null
                )
            }
            ActivityKind.HEADPHONES -> MediumRow(
                lead = { IslandOrb("headphones", (46f * ik).dp, Color.White) },
                title = "Headphones",
                sub = "Connected · wired",
                tk = tk
            )
            ActivityKind.NETWORK -> {
                val toneColor = networkToneColor(d.netTone)
                MediumRow(
                    lead = { IslandOrb(d.netIcon, (46f * ik).dp, toneColor) },
                    title = d.netTitle,
                    titleColor = if (d.netTone == "crit") NovaColors.Crit else Color.White,
                    sub = d.netSub,
                    tk = tk
                )
            }
            ActivityKind.CAMERA -> MediumRow(
                lead = { IslandOrb("camera", (46f * ik).dp, NovaColors.CamGreen) },
                title = "Camera in use",
                sub = "Some app or system service is using it",
                tk = tk
            )
            ActivityKind.MIC -> MediumRow(
                lead = { IslandOrb("micfill", (46f * ik).dp, NovaColors.MicOrange) },
                title = "Microphone in use",
                sub = "An app is recording audio",
                tk = tk
            )
            ActivityKind.TORCH -> MediumRow(
                lead = { IslandOrb("torch", (46f * ik).dp, NovaColors.TorchYellow) },
                title = "Flashlight on",
                sub = if (d.torchCanTurnOff) "Tap to turn off" else "Shining now",
                tk = tk,
                tail = if (d.torchCanTurnOff) {
                    {
                        IslandCircleBtn(
                            icon = "power",
                            contentDescription = "Turn flashlight off",
                            bg = NovaColors.DeclineRed,
                            fg = Color.White,
                            size = (44f * ik).dp
                        ) { onAction("torchoff", "") }
                    }
                } else {
                    null
                }
            )
            ActivityKind.AIRPLANE -> MediumRow(
                lead = { IslandOrb("plane", (46f * ik).dp, NovaColors.AirOrange) },
                title = if (d.sysOn) "Airplane mode on" else "Airplane mode off",
                sub = if (d.sysOn) "Radios are off" else "Radios are back on",
                tk = tk,
                tail = {
                    IslandCircleBtn(
                        icon = if (isRealOverlay) "gear" else "x",
                        contentDescription = if (isRealOverlay) "Open settings to turn on or off" else "Dismiss",
                        bg = Color.White.copy(alpha = 0.14f),
                        fg = Color.White,
                        size = (36f * ik).dp
                    ) { onAction(if (isRealOverlay) "opensettings" else "dismiss", "") }
                }
            )
            ActivityKind.WIFI -> MediumRow(
                lead = { IslandOrb(d.wifiIcon, (46f * ik).dp, NovaColors.Link) },
                title = d.wifiTitle,
                sub = d.wifiSub,
                tk = tk,
                tail = {
                    IslandCircleBtn(
                        icon = if (isRealOverlay) "gear" else "x",
                        contentDescription = if (isRealOverlay) "Open settings to turn on or off" else "Dismiss",
                        bg = Color.White.copy(alpha = 0.14f),
                        fg = Color.White,
                        size = (36f * ik).dp
                    ) { onAction(if (isRealOverlay) "opensettings" else "dismiss", "") }
                }
            )
            ActivityKind.NFC -> MediumRow(
                lead = { IslandOrb("nfc", (46f * ik).dp, NovaColors.Link) },
                title = if (d.sysOn) "NFC on" else "NFC off",
                sub = if (d.sysOn) "Ready to tap" else "Turned off",
                tk = tk,
                tail = {
                    IslandCircleBtn(
                        icon = if (isRealOverlay) "gear" else "x",
                        contentDescription = if (isRealOverlay) "Open settings to turn on or off" else "Dismiss",
                        bg = Color.White.copy(alpha = 0.14f),
                        fg = Color.White,
                        size = (36f * ik).dp
                    ) { onAction(if (isRealOverlay) "opensettings" else "dismiss", "") }
                }
            )
            ActivityKind.FOCUS -> MediumRow(
                lead = { IslandOrb("moon", (46f * ik).dp, NovaColors.FocusViolet) },
                title = if (d.sysOn) "Focus on" else "Focus off",
                sub = if (d.sysOn) "Do Not Disturb is on" else "Back to normal",
                tk = tk,
                tail = {
                    IslandCircleBtn(
                        icon = if (isRealOverlay) "gear" else "x",
                        contentDescription = if (isRealOverlay) "Open settings to turn on or off" else "Dismiss",
                        bg = Color.White.copy(alpha = 0.14f),
                        fg = Color.White,
                        size = (36f * ik).dp
                    ) { onAction(if (isRealOverlay) "opensettings" else "dismiss", "") }
                }
            )
            ActivityKind.SCREENREC -> MediumRow(
                lead = { Box(Modifier.size(12.dp).clip(CircleShape).background(NovaColors.Crit)) },
                title = "Screen recording",
                sub = NovaData.formatMmSs(d.elapsed),
                tk = tk,
                tail = { IslandCircleBtn("stop", "Stop recording", NovaColors.DeclineRed, Color.White, (44f * ik).dp) { onAction("stoprec", "") } }
            )
            ActivityKind.VOICEREC -> MediumRow(
                lead = { IslandOrb("mic", (46f * ik).dp, NovaColors.Crit) },
                title = "Recording",
                sub = NovaData.formatMmSs(d.elapsed),
                tk = tk,
                tail = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EqualizerWave(d.running, NovaColors.Crit, bars = 6, reduceMotion = s.reduce)
                        IslandCircleBtn("stop", "Stop and save", NovaColors.DeclineRed, Color.White, (44f * ik).dp) { onAction("stoprec", "") }
                    }
                }
            )
            ActivityKind.ALARM -> {
                if (isRealOverlay) {
                    val ringing = d.alarmState == "ringing"
                    val title = if (ringing) {
                        if (d.realAlarmTime != null) "Alarm ${d.realAlarmTime}" else (d.realAlarmLabel ?: "Alarm")
                    } else {
                        "Snoozed"
                    }
                    val sub = if (ringing) {
                        if (d.realAlarmTime != null) d.realAlarmLabel.orEmpty() else ""
                    } else {
                        d.realAlarmLabel ?: d.realAlarmTime.orEmpty()
                    }
                    MediumRow(
                        lead = { Box(Modifier.size((42f * ik).dp), contentAlignment = Alignment.Center) { NovaIcon(if (ringing) "alarm" else "snooze", size = (32f * ik).dp, tint = NovaColors.Warn) } },
                        title = title,
                        titleColor = if (ringing) NovaColors.Warn else Color.White,
                        sub = sub,
                        tk = tk,
                        tail = if (d.realAlarmActions.isNotEmpty()) {
                            {
                                d.realAlarmActions.take(1).forEachIndexed { idx, label ->
                                    val lower = label.lowercase()
                                    val isSnooze = lower.contains("snooze")
                                    val isStop = lower.contains("stop") || lower.contains("dismiss") || lower.contains("off")
                                    when {
                                        isSnooze -> IslandCircleBtn("snooze", label, NovaColors.Warn.copy(alpha = 0.24f), NovaColors.Warn, (44f * ik).dp) { onAction("act", idx.toString()) }
                                        isStop -> IslandCircleBtn("x", label, Color.White.copy(alpha = 0.12f), Color.White, (44f * ik).dp) { onAction("act", idx.toString()) }
                                        else -> IslandPillBtn(label = label, bg = Color.White.copy(alpha = 0.12f), fg = Color.White) { onAction("act", idx.toString()) }
                                    }
                                }
                            }
                        } else null
                    )
                } else if (d.alarmState == "ringing") {
                    MediumRow(
                        lead = { Box(Modifier.size((42f * ik).dp), contentAlignment = Alignment.Center) { NovaIcon("alarm", size = (32f * ik).dp, tint = NovaColors.Warn) } },
                        title = "Alarm ${d.alarmTime}",
                        titleColor = NovaColors.Warn,
                        sub = d.alarmLabel,
                        tk = tk,
                        tail = {
                            IslandCircleBtn("x", "Stop alarm", Color.White.copy(alpha = 0.14f), Color.White, (44f * ik).dp) { onAction("alarmoff", "") }
                        }
                    )
                } else {
                    MediumRow(
                        lead = { Box(Modifier.size((42f * ik).dp), contentAlignment = Alignment.Center) { NovaIcon("snooze", size = (32f * ik).dp, tint = NovaColors.Warn) } },
                        title = "Snoozed",
                        sub = "Rings again in ${NovaData.formatMmSs(ceil(d.alarmLeft))}",
                        tk = tk,
                        tail = { IslandCircleBtn("x", "Stop alarm", Color.White.copy(alpha = 0.12f), Color.White, (44f * ik).dp) { onAction("alarmoff", "") } }
                    )
                }
            }
            ActivityKind.DOWNLOAD -> {
                if (isRealOverlay) {
                    val indet = d.realDlIndeterminate || !d.realDlHasPercent
                    MediumRow(
                        lead = {
                            if (indet) {
                                IndeterminateProgressRing(NovaColors.Link, (44f * ik).dp, 3.dp, reduceMotion = s.reduce) {
                                    NovaIcon("download", size = (21f * ik).dp, tint = NovaColors.Link)
                                }
                            } else {
                                ProgressRing(d.dlProgress, NovaColors.Link, (44f * ik).dp, 3.dp) {
                                    NovaIcon("download", size = (21f * ik).dp, tint = NovaColors.Link)
                                }
                            }
                        },
                        title = d.realDlTitle ?: "Downloading",
                        sub = d.realDlSub.orEmpty(),
                        tk = tk,
                        tail = when {
                            d.realDlActions.isNotEmpty() -> {
                                {
                                    d.realDlActions.take(1).forEachIndexed { idx, label ->
                                        val lower = label.lowercase()
                                        val icon = when {
                                            lower.contains("pause") -> "pause"
                                            lower.contains("resume") || lower.contains("retry") -> "play"
                                            lower.contains("cancel") || lower.contains("stop") -> "x"
                                            else -> null
                                        }
                                        if (icon != null) {
                                            IslandCircleBtn(icon, label, Color.White.copy(alpha = 0.12f), Color.White, (44f * ik).dp) { onAction("act", idx.toString()) }
                                        } else {
                                            IslandPillBtn(label = label, bg = Color.White.copy(alpha = 0.12f), fg = Color.White) { onAction("act", idx.toString()) }
                                        }
                                    }
                                }
                            }
                            !indet -> {
                                {
                                    RollingDigitsText("${(d.dlProgress * 100).toInt()}%", NovaColors.Link, (24f * tk).sp, FontWeight.Normal, s.reduce)
                                }
                            }
                            else -> null
                        }
                    )
                } else {
                    val doneMb = (d.dlProgress * d.dlMb).roundToInt()
                    val sub = if (d.paused) "Paused · $doneMb of ${d.dlMb} MB" else "$doneMb/${d.dlMb} MB · ${max(1, ceil((1f - d.dlProgress) * 24f).toInt())} s"
                    MediumRow(
                        lead = {
                            ProgressRing(d.dlProgress, NovaColors.Link, (44f * ik).dp, 3.dp) {
                                NovaIcon("download", size = (21f * ik).dp, tint = NovaColors.Link)
                            }
                        },
                        title = d.dlName,
                        sub = sub,
                        tk = tk,
                        tail = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IslandCircleBtn(if (d.paused) "play" else "pause", "Toggle download", Color.White.copy(alpha = 0.12f), Color.White, (44f * ik).dp) { onAction("dlpause", "") }
                                IslandCircleBtn("x", "Cancel download", Color.White.copy(alpha = 0.12f), Color.White, (44f * ik).dp) { onAction("dlcancel", "") }
                            }
                        }
                    )
                }
            }
            ActivityKind.HOTSPOT -> {
                if (isRealOverlay) {
                    val tint = if (d.realHsOn) NovaColors.Live else NovaColors.Fg2
                    MediumRow(
                        lead = { IslandOrb("hotspot", (46f * ik).dp, tint) },
                        title = d.realHsNoticeTitle ?: if (d.realHsOn) "Hotspot on" else "Hotspot off",
                        sub = d.realHsNoticeSub ?: if (d.realHsOn) {
                            if (d.realHsCountKnown) {
                                if (d.hsDevices == 1) "1 device connected" else "${d.hsDevices} devices connected"
                            } else "Personal hotspot active"
                        } else "Personal hotspot stopped",
                        tk = tk,
                        tail = if (d.realHsOn && d.realHsCountKnown) {
                            {
                                Text(
                                    text = "${d.hsDevices}",
                                    color = NovaColors.Live,
                                    fontSize = (22f * tk).sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        } else null
                    )
                } else {
                    MediumRow(
                        lead = { IslandOrb("hotspot", (46f * ik).dp, NovaColors.Live) },
                        title = "Hotspot on",
                        sub = "${d.hsDevices} device · ${d.hsMb.toInt()} MB used",
                        tk = tk,
                        tail = { IslandCircleBtn("power", "Turn hotspot off", NovaColors.DeclineRed, Color.White, (44f * ik).dp) { onAction("hsoff", "") } }
                    )
                }
            }
            ActivityKind.WORKOUT -> MediumRow(
                lead = {
                    ProgressRing(d.wkLeft / d.wkLen.coerceAtLeast(1f), NovaColors.WorkoutLime, (44f * ik).dp, 3.dp) {
                        NovaIcon("dumbbell", size = (21f * ik).dp, tint = NovaColors.WorkoutLime)
                    }
                },
                title = if (d.wkRest) "Rest" else d.wkName,
                sub = "Set ${d.wkSet} of ${d.wkSets}",
                tk = tk,
                tail = {
                    RollingDigitsText(
                        NovaData.formatMmSs(ceil(d.wkLeft)),
                        if (d.wkRest) NovaColors.WorkoutLime else NovaColors.WorkoutCyan,
                        (28f * tk).sp,
                        FontWeight.Normal,
                        s.reduce
                    )
                }
            )
            ActivityKind.RAIN -> MediumRow(
                lead = { Box(Modifier.size((42f * ik).dp), contentAlignment = Alignment.Center) { NovaIcon("umbrella", size = (32f * ik).dp, tint = NovaColors.RainBlue) } },
                title = "Light rain",
                sub = "Starts in ${d.rainMins} min",
                tk = tk,
                tail = { IslandCircleBtn("x", "Dismiss", Color.White.copy(alpha = 0.12f), Color.White, (44f * ik).dp) { onAction("dismiss", "") } }
            )
            ActivityKind.SCORE -> MediumLiveScoreRow(
                d = d,
                s = s,
                ik = ik,
                tk = tk,
                isRealOverlay = isRealOverlay
            )
            else -> {}
        }
    }
}

@Composable
internal fun MediumRow(
    lead: @Composable () -> Unit,
    title: String,
    sub: String,
    tk: Float,
    titleColor: Color = Color.White,
    subColor: Color = IslandDesignTokens.SecondaryText,
    flipOrder: Boolean = false,
    tail: (@Composable () -> Unit)? = null
) {
    val fontScale = LocalDensity.current.fontScale
    val effSubColor = if (subColor == Color.White.copy(alpha = 0.58f) || subColor == Color.White.copy(alpha = 0.55f)) {
        IslandDesignTokens.SecondaryText
    } else subColor
    val titleMaxLines = if (fontScale > 1.35f) 2 else 1
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        lead()
        Column(modifier = Modifier.weight(1f)) {
            if (flipOrder) {
                if (sub.isNotEmpty()) {
                    Text(sub, color = effSubColor, fontSize = (12.5f * tk).sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(title, color = titleColor, fontSize = (15.5f * tk).sp, fontWeight = FontWeight.SemiBold, maxLines = titleMaxLines, overflow = TextOverflow.Ellipsis)
            } else {
                Text(title, color = titleColor, fontSize = (15.5f * tk).sp, fontWeight = FontWeight.SemiBold, maxLines = titleMaxLines, overflow = TextOverflow.Ellipsis)
                if (sub.isNotEmpty()) {
                    Text(sub, color = effSubColor, fontSize = (12.5f * tk).sp, fontWeight = FontWeight.Medium, maxLines = if (fontScale > 1.45f) 2 else 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (tail != null) tail()
    }
}

/* ==================== EXPANDED / BANNER VIEW ==================== */
@Composable
fun ExpandedIslandContent(
    kind: ActivityKind,
    d: ActivityData,
    s: NovaSettings,
    locked: Boolean,
    fullControls: Boolean,
    realMapState: String,
    clearTopDp: Dp,
    onAction: (String, String) -> Unit,
    onSeekMusic: (Float) -> Unit,
    onReplyDraftChange: (String) -> Unit,
    isRealOverlay: Boolean = false,
    realMapLat: Double? = null,
    realMapLng: Double? = null,
    realMapFailed: Boolean = false,
    realMapRetryKey: Int = 0,
    onRealMapFailed: (String?) -> Unit = {},
    camCenterYDp: Dp? = null,
    camOffsetXDp: Dp = 0.dp
) {
    val ik = s.iconK / 100f
    val tk = s.textK / 100f

    if (kind == ActivityKind.FACEID) {
        key(d.rev) {
            FaceUnlockAnimation(size = (s.height * 3.1f).dp, reduceMotion = s.reduce)
        }
        return
    }

    // Customizable outer inset with safe top clearance above camera hole
    val sideInset = s.expandedInset.coerceIn(12, 28).dp
    val topPad = when (kind) {
        ActivityKind.NAV, ActivityKind.VIDEOCALL, ActivityKind.DELIVERY -> sideInset
        ActivityKind.MUSIC -> 0.dp // the CD zone sits flush with the island's top edge, hole on the camera
        else -> maxOf(sideInset, clearTopDp)
    } + (s.expandedPad / 2f).dp
    val bottomPad = (if (!isRealOverlay && s.sampleTag && fullControls) 16.dp else sideInset + 6.dp) + (s.expandedPad / 2f).dp

    // Respect parent island's Obsidian / Graphite / Glass + Opacity when PURE; add optional album art tint when Subtle/Vivid
    val musicBgColor = if (kind == ActivityKind.MUSIC && d.done == null && s.musicBgTint != MusicBgTint.PURE) {
        rememberMusicCardBgColor(d, isRealOverlay, s.reduce)
    } else Color.Transparent
    val musicBgMod = if (kind == ActivityKind.MUSIC && d.done == null) {
        when (s.musicBgTint) {
            MusicBgTint.PURE -> Modifier
            MusicBgTint.SUBTLE -> Modifier.background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.38f to Color.Transparent,
                    1f to musicBgColor.copy(alpha = 0.52f)
                )
            )
            MusicBgTint.VIVID -> Modifier.background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.26f to musicBgColor.copy(alpha = 0.30f),
                    1f to musicBgColor.copy(alpha = 0.92f)
                )
            )
        }
    } else Modifier

    Box(modifier = Modifier.fillMaxWidth().then(musicBgMod)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = sideInset,
                    end = if (kind == ActivityKind.NAV) 16.dp else sideInset,
                    top = topPad,
                    bottom = bottomPad
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (d.done != null) {
                ExpHeader(
                    lead = {
                        if (isRealOverlay && d.doneIsError) {
                            IslandOrb("x", (42f * ik).dp, NovaColors.Crit)
                        } else {
                            DoneCheckmark(size = (42f * ik).dp, reduceMotion = s.reduce)
                        }
                    },
                    title = d.done,
                    sub = if (isRealOverlay) (d.doneSub ?: "") else "Demonstration only",
                    subColor = if (isRealOverlay && d.doneIsError) NovaColors.Crit else Color.White.copy(alpha = 0.58f),
                    tk = tk
                )
            } else {
                when (kind) {
                    ActivityKind.MUSIC -> ExpandedMusicCard(
                        d = d,
                        s = s,
                        ik = ik,
                        tk = tk,
                        fullControls = fullControls,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction,
                        onSeekMusic = onSeekMusic,
                        clearTopDp = clearTopDp,
                        camCenterYDp = camCenterYDp,
                        camOffsetXDp = camOffsetXDp
                    )

                    ActivityKind.NOTIF -> ExpandedNotifContent(
                        d = d,
                        s = s,
                        ik = ik,
                        tk = tk,
                        locked = locked,
                        fullControls = fullControls,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction,
                        onReplyDraftChange = onReplyDraftChange
                    )

                    ActivityKind.MISSED -> {
                        if (isRealOverlay) {
                            val caller = realCallerTitle(d, s, locked, "Missed call")
                            val hidePic = locked && s.lockHide
                            ExpHeader(
                                lead = {
                                    RealPersonAvatarWithBadge(
                                        avatarBitmap = if (hidePic) null else d.realAvatar,
                                        fallbackLetter = if (hidePic) null else d.realCallerName?.take(1),
                                        fallbackIcon = "phone",
                                        appBadgeBitmap = d.realAppIcon,
                                        size = (46f * ik).dp
                                    )
                                },
                                title = caller,
                                sub = "Missed call",
                                subColor = NovaColors.Crit,
                                tk = tk,
                                tail = { NovaIcon("phonemissed", size = 20.dp, tint = NovaColors.Crit) }
                            )
                            if (d.realMissedActions.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    d.realMissedActions.forEachIndexed { idx, label ->
                                        val isPrimary = idx == d.realMissedActions.lastIndex
                                        IslandPillBtn(
                                            label = label,
                                            bg = if (isPrimary) Color.White else Color.White.copy(alpha = 0.12f),
                                            fg = if (isPrimary) Color.Black else Color.White,
                                            modifier = Modifier.weight(1f)
                                        ) { onAction("missed_action", idx.toString()) }
                                    }
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    IslandPillBtn("Dismiss", modifier = Modifier.weight(1f)) { onAction("dismiss", "") }
                                    if (d.hasContentIntent) {
                                        IslandPillBtn("Open", bg = Color.White, fg = Color.Black, modifier = Modifier.weight(1f)) { onAction("openapp", "") }
                                    }
                                }
                            }
                        } else {
                            ExpHeader(
                                lead = { IslandAvatar(NovaData.CALLER_INITIALS, (46f * ik).dp) },
                                title = NovaData.CALLER_NAME,
                                sub = "Missed call · just now",
                                subColor = NovaColors.Crit,
                                tk = tk,
                                tail = { NovaIcon("phonemissed", size = 20.dp, tint = NovaColors.Crit) }
                            )
                            if (d.replying) {
                                InlineReplyBox(
                                    toName = NovaData.CALLER_NAME.substringBefore(" "),
                                    draft = d.draft,
                                    onDraftChange = onReplyDraftChange,
                                    onSend = { onAction("send", "") },
                                    onCancel = { onAction("cancelreply", "") }
                                )
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    IslandPillBtn("Message", icon = "chat", modifier = Modifier.weight(1f)) { onAction("writereply", "") }
                                    IslandPillBtn("Call back", icon = "phone", bg = NovaColors.AcceptGreen, modifier = Modifier.weight(1f)) { onAction("callback", "") }
                                }
                            }
                        }
                    }

                    ActivityKind.INCOMING -> {
                        if (isRealOverlay) {
                            val caller = realCallerTitle(d, s, locked, "Incoming call")
                            val hidePic = locked && s.lockHide
                            ExpHeader(
                                lead = {
                                    RealPersonAvatarWithBadge(
                                        avatarBitmap = if (hidePic) null else d.realAvatar,
                                        fallbackLetter = if (hidePic) null else d.realCallerName?.take(1),
                                        fallbackIcon = "phone",
                                        appBadgeBitmap = d.realAppIcon,
                                        size = (46f * ik).dp,
                                        ripple = true
                                    )
                                },
                                title = caller,
                                sub = "Incoming call",
                                tk = tk
                            )
                            if (d.realCallHasDecline || d.realCallHasAnswer) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (d.realCallHasDecline) {
                                        IslandPillBtn("Decline", icon = "hangup", bg = NovaColors.DeclineRed, modifier = Modifier.weight(1f)) { onAction("decline", "") }
                                    }
                                    if (d.realCallHasAnswer) {
                                        IslandPillBtn("Accept", icon = "phone", bg = NovaColors.AcceptGreen, modifier = Modifier.weight(1f)) { onAction("accept", "") }
                                    }
                                }
                            } else if (d.hasContentIntent) {
                                IslandPillBtn("Open call", icon = "phone", bg = Color.White, fg = Color.Black, modifier = Modifier.fillMaxWidth()) { onAction("openapp", "") }
                            }
                        } else {
                            ExpHeader(
                                lead = { IslandAvatar(NovaData.CALLER_INITIALS, (46f * ik).dp, ripple = true) },
                                title = NovaData.CALLER_NAME,
                                sub = "Incoming call · ${NovaData.CALLER_LINE}",
                                tk = tk
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IslandPillBtn("Decline", icon = "hangup", bg = NovaColors.DeclineRed, modifier = Modifier.weight(1f)) { onAction("decline", "") }
                                IslandPillBtn("Accept", icon = "phone", bg = NovaColors.AcceptGreen, modifier = Modifier.weight(1f)) { onAction("accept", "") }
                            }
                        }
                    }

                    ActivityKind.ONGOING -> {
                        if (isRealOverlay) {
                            val caller = realCallerTitle(d, s, locked, "Ongoing call")
                            val hidePic = locked && s.lockHide
                            val stateSuffix = when {
                                d.hold -> "On hold"
                                d.speaker && d.realCallInCallBound -> "Speaker"
                                d.muted && d.realCallInCallBound -> "Muted"
                                else -> null
                            }
                            val sub = when {
                                d.realCallHasDuration && stateSuffix != null ->
                                    "${NovaData.formatMmSs(d.elapsed.coerceAtLeast(0f))} · $stateSuffix"
                                d.realCallHasDuration ->
                                    NovaData.formatMmSs(d.elapsed.coerceAtLeast(0f))
                                stateSuffix != null -> stateSuffix
                                else -> "Ongoing call"
                            }
                            val canOpenCall = d.hasContentIntent || d.realCallInCallBound
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (canOpenCall) Modifier.clickable { onAction("openapp", "") } else Modifier)
                            ) {
                                ExpHeader(
                                    lead = {
                                        RealPersonAvatarWithBadge(
                                            avatarBitmap = if (hidePic) null else d.realAvatar,
                                            fallbackLetter = if (hidePic) null else d.realCallerName?.take(1),
                                            fallbackIcon = "phone",
                                            appBadgeBitmap = d.realAppIcon,
                                            size = (46f * ik).dp
                                        )
                                    },
                                    title = caller,
                                    sub = sub,
                                    subColor = NovaColors.Live,
                                    tk = tk,
                                    tail = {
                                        VoiceMeter(
                                            live = !d.hold && !d.muted,
                                            height = (22f * ik).dp,
                                            barWidth = 2.6.dp,
                                            gap = 1.6.dp,
                                            reduceMotion = s.reduce
                                        )
                                    }
                                )
                            }
                            val hasInCallControls = d.realCallCanSpeaker || d.realCallCanMute || d.realCallCanHold
                            val isNonPhoneAppCall = !d.realCallInCallBound && !d.realCallIsPhoneApp
                            if (isNonPhoneAppCall && (d.hasContentIntent || d.realCallActions.isNotEmpty() || d.realCallHasHangup)) {
                                // WhatsApp / Meet / other non-phone calling apps:
                                // Show Open call (contentIntent) + EVERY real notification action in its exact original order.
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    if (d.hasContentIntent) {
                                        AppCallBtn(
                                            label = "Open call",
                                            icon = "phone",
                                            on = false,
                                            testTag = "app_call_open_btn"
                                        ) { onAction("openapp", "") }
                                    }
                                    if (d.realCallActions.isNotEmpty()) {
                                        d.realCallActions.forEachIndexed { idx, actionTitle ->
                                            val visual = callActionVisualForTitle(actionTitle)
                                            AppCallBtn(
                                                label = actionTitle,
                                                icon = visual.icon,
                                                on = false,
                                                red = visual.red,
                                                monogram = visual.monogram,
                                                testTag = "app_call_action_$idx"
                                            ) { onAction("call_notif_action", idx.toString()) }
                                        }
                                    } else if (d.realCallHasHangup) {
                                        AppCallBtn(
                                            label = "End",
                                            icon = "hangup",
                                            on = false,
                                            red = true,
                                            testTag = "app_call_end_btn"
                                        ) { onAction("end", "") }
                                    }
                                }
                            } else if (hasInCallControls) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (d.realCallCanSpeaker) {
                                        IslandPillBtn(
                                            label = "",
                                            icon = "speaker",
                                            bg = if (d.speaker) Color.White else Color.White.copy(alpha = 0.12f),
                                            fg = if (d.speaker) Color.Black else Color.White,
                                            modifier = Modifier.weight(1f)
                                        ) { onAction("spk", "") }
                                    }
                                    if (d.realCallCanMute) {
                                        IslandPillBtn(
                                            label = "",
                                            icon = if (d.muted) "micoff" else "mic",
                                            bg = if (d.muted) Color.White else Color.White.copy(alpha = 0.12f),
                                            fg = if (d.muted) Color.Black else Color.White,
                                            modifier = Modifier.weight(1f)
                                        ) { onAction("mute", "") }
                                    }
                                    if (d.realCallCanHold) {
                                        IslandPillBtn(
                                            label = "",
                                            icon = if (d.hold) "play" else "pause",
                                            bg = if (d.hold) Color.White else Color.White.copy(alpha = 0.12f),
                                            fg = if (d.hold) Color.Black else Color.White,
                                            modifier = Modifier.weight(1f)
                                        ) { onAction("hold", "") }
                                    }
                                    if (d.realCallHasHangup) {
                                        IslandPillBtn(
                                            label = "",
                                            icon = "hangup",
                                            bg = NovaColors.DeclineRed,
                                            modifier = Modifier.weight(1f)
                                        ) { onAction("end", "") }
                                    }
                                }
                            } else if (d.hasContentIntent || d.realCallHasHangup) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (d.hasContentIntent) {
                                        IslandPillBtn("Open", modifier = Modifier.weight(1f)) { onAction("openapp", "") }
                                    }
                                    if (d.realCallHasHangup) {
                                        IslandPillBtn("End", icon = "hangup", bg = NovaColors.DeclineRed, modifier = Modifier.weight(1f)) { onAction("end", "") }
                                    }
                                }
                            }
                        } else {
                            val sub = "${NovaData.formatMmSs(d.elapsed)} · ${when { d.hold -> "On hold"; d.speaker && (!isRealOverlay || d.realCallInCallBound) -> "Speaker"; else -> NovaData.CALLER_LINE }}"
                            ExpHeader(
                                lead = { IslandAvatar(NovaData.CALLER_INITIALS, (46f * ik).dp) },
                                title = NovaData.CALLER_NAME,
                                sub = sub,
                                subColor = NovaColors.Live,
                                tk = tk,
                                tail = { VoiceMeter(live = !d.hold && !d.muted, height = (22f * ik).dp, barWidth = 2.6.dp, gap = 1.6.dp, reduceMotion = s.reduce) }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IslandPillBtn("", icon = "speaker", bg = if (d.speaker) Color.White else Color.White.copy(alpha = 0.12f), fg = if (d.speaker) Color.Black else Color.White, modifier = Modifier.weight(1f)) { onAction("spk", "") }
                                IslandPillBtn("", icon = if (d.muted) "micoff" else "mic", bg = if (d.muted) Color.White else Color.White.copy(alpha = 0.12f), fg = if (d.muted) Color.Black else Color.White, modifier = Modifier.weight(1f)) { onAction("mute", "") }
                                IslandPillBtn("", icon = if (d.hold) "play" else "pause", bg = if (d.hold) Color.White else Color.White.copy(alpha = 0.12f), fg = if (d.hold) Color.Black else Color.White, modifier = Modifier.weight(1f)) { onAction("hold", "") }
                                IslandPillBtn("", icon = "hangup", bg = NovaColors.DeclineRed, modifier = Modifier.weight(1f)) { onAction("end", "") }
                            }
                        }
                    }

                    ActivityKind.VIDEOCALL -> {
                        val hidePic = isRealOverlay && locked && s.lockHide
                        val callerName = if (isRealOverlay) {
                            realCallerTitle(d, s, locked, "Video call")
                        } else {
                            NovaData.CALLER_NAME
                        }
                        val showTimer = !isRealOverlay || d.realCallHasDuration
                        val canOpenApp = !isRealOverlay || d.hasContentIntent || d.realCallInCallBound
                        val showSpeaker = !isRealOverlay || d.realCallCanSpeaker
                        val showMute = !isRealOverlay || d.realCallCanMute
                        val showCamera = !isRealOverlay || d.realCallCanCamera
                        val showEnd = !isRealOverlay || d.realCallHasHangup

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (canOpenApp) Modifier.clickable { onAction("openapp", "") } else Modifier),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (isRealOverlay) {
                                    RealPersonAvatarWithBadge(
                                        avatarBitmap = if (hidePic) null else d.realAvatar,
                                        fallbackLetter = if (hidePic) null else d.realCallerName?.take(1),
                                        fallbackIcon = "video",
                                        appBadgeBitmap = d.realAppIcon,
                                        size = (48f * ik).dp
                                    )
                                } else {
                                    Box(modifier = Modifier.size((48f * ik).dp)) {
                                        IslandAvatar(NovaData.CALLER_INITIALS, (48f * ik).dp)
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(NovaColors.Live)
                                                .border(1.5.dp, Color.Black, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            NovaIcon("video", size = 10.dp, tint = Color.White)
                                        }
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = callerName,
                                        color = Color.White,
                                        fontFamily = InterDisplayFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = (16f * tk).sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Video call",
                                            color = Color.White.copy(alpha = 0.62f),
                                            fontSize = (12.5f * tk).sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1
                                        )
                                        if (showTimer) {
                                            Text("·", color = Color.White.copy(alpha = 0.4f), fontSize = (12.5f * tk).sp)
                                            RollingDigitsText(
                                                NovaData.formatMmSsPadded(d.elapsed.coerceAtLeast(0f)),
                                                NovaColors.Live,
                                                (12.5f * tk).sp,
                                                FontWeight.SemiBold,
                                                s.reduce
                                            )
                                        }
                                    }
                                }
                            }

                            if (showSpeaker || showMute || showCamera || showEnd) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (showSpeaker) {
                                            IslandCircleBtn(
                                                icon = "speaker",
                                                contentDescription = "Speaker",
                                                bg = if (d.speaker) Color.White else NovaColors.DarkBtn,
                                                fg = if (d.speaker) Color.Black else Color.White,
                                                size = 44.dp
                                            ) { onAction("spk", "") }
                                        }
                                        if (showMute) {
                                            IslandCircleBtn(
                                                icon = if (d.muted) "micoff" else "micfill",
                                                contentDescription = "Mute",
                                                bg = if (d.muted) Color.White else NovaColors.DarkBtn,
                                                fg = if (d.muted) Color.Black else Color.White,
                                                size = 44.dp
                                            ) { onAction("mute", "") }
                                        }
                                        if (showCamera) {
                                            IslandCircleBtn(
                                                icon = if (d.camOn) "video" else "videooff",
                                                contentDescription = "Camera",
                                                bg = if (d.camOn) NovaColors.DarkBtn else Color.White,
                                                fg = if (d.camOn) Color.White else Color.Black,
                                                size = 44.dp
                                            ) { onAction("cam", "") }
                                        }
                                    }
                                    if (showEnd) {
                                        IslandCircleBtn(
                                            icon = "hangup",
                                            contentDescription = "End video call",
                                            bg = NovaColors.DeclineRed,
                                            fg = Color.White,
                                            size = 44.dp
                                        ) { onAction(if (isRealOverlay) "end" else "endvideo", "") }
                                    }
                                }
                            }
                        }
                    }

                    ActivityKind.NAV -> ExpandedNavContent(
                        d = d,
                        s = s,
                        ik = ik,
                        tk = tk,
                        locked = locked,
                        fullControls = fullControls,
                        realMapState = realMapState,
                        realMapLat = realMapLat,
                        realMapLng = realMapLng,
                        realMapFailed = realMapFailed,
                        realMapRetryKey = realMapRetryKey,
                        onRealMapFailed = onRealMapFailed,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction
                    )

                    ActivityKind.RIDE -> ExpandedRideContent(
                        d = d,
                        s = s,
                        ik = ik,
                        tk = tk,
                        locked = locked,
                        fullControls = fullControls,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction
                    )

                    ActivityKind.FLIGHT -> ExpandedFlightContent(
                        d = d,
                        s = s,
                        ik = ik,
                        tk = tk,
                        locked = locked,
                        fullControls = fullControls,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction
                    )

                    ActivityKind.TRANSIT -> ExpandedTransitContent(
                        d = d,
                        s = s,
                        ik = ik,
                        tk = tk,
                        locked = locked,
                        fullControls = fullControls,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction
                    )

                    ActivityKind.EARBUDS -> ExpandedEarbudsContent(
                        d = d,
                        ik = ik,
                        tk = tk,
                        fullControls = fullControls,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction
                    )

                    ActivityKind.TRANSFER -> ExpandedTransferContent(
                        d = d,
                        s = s,
                        ik = ik,
                        tk = tk,
                        locked = locked,
                        fullControls = fullControls,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction
                    )

                    ActivityKind.CASTING -> ExpandedCastingContent(
                        d = d,
                        ik = ik,
                        tk = tk,
                        fullControls = fullControls,
                        onAction = onAction
                    )

                    ActivityKind.CAR -> ExpandedCarContent(
                        d = d,
                        ik = ik,
                        tk = tk,
                        fullControls = fullControls,
                        onAction = onAction
                    )

                    ActivityKind.WATCH -> ExpandedWatchContent(
                        d = d,
                        ik = ik,
                        tk = tk,
                        fullControls = fullControls,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction
                    )

                    ActivityKind.DELIVERY -> ExpandedDeliveryContent(
                        d = d,
                        s = s,
                        ik = ik,
                        tk = tk,
                        locked = locked,
                        fullControls = fullControls,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction
                    )

                    ActivityKind.CHARGING -> {
                        val eta = if (isRealOverlay) {
                            d.chargeSub ?: ""
                        } else {
                            if (d.batteryLevel >= 100) "Fully charged" else "Fast · ${ceil((100 - d.batteryLevel) * 0.9f).toInt()} min to full"
                        }
                        ExpHeader(
                            lead = { IslandOrb("bolt", (46f * ik).dp, NovaColors.Live) },
                            title = "Charging",
                            sub = eta,
                            tk = tk,
                            tail = { DotMatrixText("${d.batteryLevel}%", height = (28f * tk).dp, color = NovaColors.Live) }
                        )
                        BatteryLiquidBar(
                            level = d.batteryLevel,
                            height = (46f * ik).dp,
                            reduceMotion = s.reduce,
                            wattLabel = if (isRealOverlay) d.chargeWatt else "33 W"
                        )
                        if (fullControls && !isRealOverlay) {
                            IslandPillBtn("Simulate unplug", modifier = Modifier.fillMaxWidth()) { onAction("unplug", "") }
                        }
                    }

                    ActivityKind.LOWBAT -> {
                        ExpHeader(
                            lead = { IslandOrb("battery", (46f * ik).dp, NovaColors.Crit) },
                            title = if (d.batterySaver) "Battery saver on" else "Low battery",
                            sub = if (isRealOverlay) "" else if (d.batterySaver) "About 3 hours left" else "About 1 hour left",
                            tk = tk,
                            tail = { DotMatrixText("${d.batteryLevel}%", height = (28f * tk).dp, color = NovaColors.Crit) }
                        )
                        if (isRealOverlay) {
                            IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IslandPillBtn("Dismiss", modifier = Modifier.weight(1f)) { onAction("dismiss", "") }
                                IslandPillBtn(
                                    if (d.batterySaver) "Turn saver off" else "Turn on saver",
                                    bg = if (d.batterySaver) Color.White.copy(alpha = 0.12f) else Color.White,
                                    fg = if (d.batterySaver) Color.White else Color.Black,
                                    modifier = Modifier.weight(1f)
                                ) { onAction("saver", "") }
                            }
                        }
                    }

                    ActivityKind.TIMER -> ExpandedTimerContent(
                        d = d,
                        ik = ik,
                        tk = tk,
                        fullControls = fullControls,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction
                    )

                    ActivityKind.TIMERDONE -> ExpandedTimerDoneContent(
                        d = d,
                        s = s,
                        ik = ik,
                        tk = tk,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction
                    )

                    ActivityKind.STOPWATCH -> ExpandedStopwatchContent(
                        d = d,
                        ik = ik,
                        tk = tk,
                        fullControls = fullControls,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction
                    )

                    ActivityKind.BLUETOOTH -> {
                        ExpHeader(
                            lead = { IslandOrb("headphones", (46f * ik).dp, if (d.btConnected) NovaColors.Link else Color.White.copy(alpha = 0.55f)) },
                            title = d.btName,
                            sub = when {
                                !d.btConnected -> "Disconnected"
                                isRealOverlay -> "Connected"
                                else -> "Connected · ${d.btLevel}% battery"
                            },
                            tk = tk,
                            tail = when {
                                !d.btConnected -> { { NovaIcon("x", size = 20.dp, tint = Color.White.copy(alpha = 0.55f)) } }
                                !isRealOverlay -> { { ProgressRing(d.btLevel / 100f, NovaColors.Link, 36.dp, 3.dp) } }
                                else -> null
                            }
                        )
                        if (fullControls) {
                            if (isRealOverlay) {
                                IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    IslandPillBtn("Dismiss", modifier = Modifier.weight(1f)) { onAction("dismiss", "") }
                                    IslandPillBtn(
                                        if (d.btConnected) "Simulate disconnect" else "Simulate reconnect",
                                        bg = Color.White, fg = Color.Black, modifier = Modifier.weight(1.4f)
                                    ) { onAction("reconnect", "") }
                                }
                            }
                        }
                    }

                    ActivityKind.HEADPHONES -> {
                        ExpHeader(
                            lead = { IslandOrb("headphones", (46f * ik).dp, Color.White) },
                            title = "Headphones connected",
                            sub = "Wired · audio now plays here",
                            tk = tk
                        )
                        if (fullControls) {
                            IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
                        }
                    }

                    ActivityKind.NETWORK -> {
                        val toneColor = networkToneColor(d.netTone)
                        ExpHeader(
                            lead = { IslandOrb(d.netIcon, (46f * ik).dp, toneColor) },
                            title = d.netTitle,
                            sub = d.netSub,
                            tk = tk
                        )
                        if (fullControls) {
                            IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
                        }
                    }

                    ActivityKind.CAMERA -> {
                        ExpHeader(
                            lead = { IslandOrb("camera", (46f * ik).dp, NovaColors.CamGreen) },
                            title = "Camera in use",
                            sub = "Some app or system service is using it",
                            tk = tk
                        )
                        if (fullControls) {
                            IslandPillBtn("Hide", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
                        }
                    }

                    ActivityKind.MIC -> {
                        ExpHeader(
                            lead = { IslandOrb("micfill", (46f * ik).dp, NovaColors.MicOrange) },
                            title = "Microphone in use",
                            sub = "An app is recording audio",
                            tk = tk
                        )
                        if (fullControls) {
                            IslandPillBtn("Hide", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
                        }
                    }

                    ActivityKind.TORCH -> {
                        if (fullControls) {
                            // Same idea as the iPhone flashlight: drag up/down for brightness, tap the torch to switch it off
                            TorchPanel(
                                level = d.torchLevel,
                                maxLevel = d.torchMaxLevel,
                                canAdjust = d.torchMaxLevel > 1,
                                canTurnOff = d.torchCanTurnOff,
                                reduce = s.reduce,
                                onLevel = { onAction("torchlevel", it.toString()) },
                                onOff = { onAction("torchoff", "") }
                            )
                        } else {
                            ExpHeader(
                                lead = { IslandOrb("torch", (46f * ik).dp, NovaColors.TorchYellow) },
                                title = "Flashlight on",
                                sub = "Shining now",
                                tk = tk
                            )
                        }
                    }

                    ActivityKind.AIRPLANE -> {
                        ExpHeader(
                            lead = { IslandOrb("plane", (46f * ik).dp, NovaColors.AirOrange) },
                            title = if (d.sysOn) "Airplane mode on" else "Airplane mode off",
                            sub = if (d.sysOn) "Radios are off" else "Radios are back on",
                            tk = tk
                        )
                        if (fullControls) {
                            IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
                        }
                    }

                    ActivityKind.WIFI -> {
                        ExpHeader(
                            lead = { IslandOrb(d.wifiIcon, (46f * ik).dp, NovaColors.Link) },
                            title = d.wifiTitle,
                            sub = d.wifiSub,
                            tk = tk
                        )
                        if (fullControls) {
                            IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
                        }
                    }

                    ActivityKind.NFC -> {
                        ExpHeader(
                            lead = { IslandOrb("nfc", (46f * ik).dp, NovaColors.Link) },
                            title = if (d.sysOn) "NFC on" else "NFC off",
                            sub = if (d.sysOn) "Ready to tap" else "Turned off",
                            tk = tk
                        )
                        if (fullControls) {
                            IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
                        }
                    }

                    ActivityKind.FOCUS -> {
                        ExpHeader(
                            lead = { IslandOrb("moon", (46f * ik).dp, NovaColors.FocusViolet) },
                            title = if (d.sysOn) "Focus on" else "Focus off",
                            sub = if (d.sysOn) "Do Not Disturb is on" else "Back to normal",
                            tk = tk
                        )
                        if (fullControls) {
                            IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
                        }
                    }

                    ActivityKind.SCREENREC -> {
                        ExpHeader(
                            lead = { IslandOrb("record", (46f * ik).dp, NovaColors.Crit) },
                            title = "Screen recording",
                            sub = "${NovaData.formatMmSs(d.elapsed)} · if Android reports it",
                            tk = tk,
                            tail = { Box(Modifier.size(10.dp).clip(CircleShape).background(NovaColors.Crit)) }
                        )
                        if (fullControls) {
                            IslandPillBtn("Stop recording", icon = "stop", bg = NovaColors.DeclineRed, modifier = Modifier.fillMaxWidth()) { onAction("stoprec", "") }
                        }
                    }

                    ActivityKind.VOICEREC -> {
                        ExpHeader(
                            lead = { IslandOrb("mic", (46f * ik).dp, NovaColors.Crit) },
                            title = "Voice recording",
                            sub = "${NovaData.formatMmSs(d.elapsed)} · ${if (d.running) "Recording" else "Paused"}",
                            tk = tk,
                            tail = { EqualizerWave(d.running, NovaColors.Crit, bars = 8, reduceMotion = s.reduce) }
                        )
                        if (fullControls) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IslandPillBtn(if (d.running) "Pause" else "Resume", icon = if (d.running) "pause" else "play", modifier = Modifier.weight(1f)) { onAction("toggle", "") }
                                IslandPillBtn("Stop", icon = "stop", bg = NovaColors.DeclineRed, modifier = Modifier.weight(1f)) { onAction("stoprec", "") }
                            }
                        }
                    }

                    ActivityKind.ALARM -> ExpandedAlarmContent(
                        d = d,
                        ik = ik,
                        tk = tk,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction
                    )

                    ActivityKind.DOWNLOAD -> ExpandedDownloadContent(
                        d = d,
                        s = s,
                        ik = ik,
                        tk = tk,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction
                    )

                    ActivityKind.HOTSPOT -> {
                        if (isRealOverlay) {
                            val tint = if (d.realHsOn) NovaColors.Live else NovaColors.Fg2
                            val subText = if (d.realHsOn) {
                                buildString {
                                    if (d.realHsCountKnown) {
                                        append(if (d.hsDevices == 1) "1 device connected" else "${d.hsDevices} devices connected")
                                    } else {
                                        append("Active")
                                    }
                                    if (!d.realHsCountSource.isNullOrBlank()) {
                                        append(" · ")
                                        append(d.realHsCountSource)
                                    }
                                }
                            } else {
                                "Personal hotspot stopped"
                            }
                            ExpHeader(
                                lead = { IslandOrb("hotspot", (46f * ik).dp, tint) },
                                title = if (d.realHsOn) "Personal hotspot" else "Hotspot off",
                                sub = subText,
                                tk = tk
                            )
                            if (fullControls) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    IslandPillBtn("Dismiss", modifier = Modifier.weight(1f)) { onAction("dismiss", "") }
                                    if (d.realHsOn) {
                                        IslandPillBtn("Settings", icon = "gear", bg = Color.White, fg = Color.Black, modifier = Modifier.weight(1f)) { onAction("hssettings", "") }
                                    }
                                }
                            }
                        } else {
                            ExpHeader(
                                lead = { IslandOrb("hotspot", (46f * ik).dp, NovaColors.Live) },
                                title = "Personal hotspot",
                                sub = "${d.hsDevices} device · ${d.hsMb.toInt()} MB used",
                                tk = tk
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IslandPillBtn("Dismiss", modifier = Modifier.weight(1f)) { onAction("dismiss", "") }
                                IslandPillBtn("Turn off", icon = "power", bg = NovaColors.DeclineRed, modifier = Modifier.weight(1f)) { onAction("hsoff", "") }
                            }
                        }
                    }

                    ActivityKind.WORKOUT -> {
                        if (d.wkRest) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                LifterArtwork(width = (108f * ik).dp, reduceMotion = s.reduce)
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("REST", color = Color.White.copy(alpha = 0.55f), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                    RollingDigitsText(NovaData.formatMmSs(ceil(d.wkLeft)), NovaColors.WorkoutLime, (48f * tk).sp, FontWeight.SemiBold, s.reduce)
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("NEXT SET", color = Color.White.copy(alpha = 0.55f), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(if (d.wkSet < d.wkSets) d.wkName else d.wkNext, color = Color.White, fontSize = (14.5f * tk).sp, fontWeight = FontWeight.SemiBold)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    IslandPillBtn("", icon = "x", modifier = Modifier.width(56.dp)) { onAction("wkend", "") }
                                    IslandPillBtn("", icon = "replay", bg = NovaColors.WorkoutLime.copy(alpha = 0.24f), fg = NovaColors.WorkoutLime, modifier = Modifier.width(56.dp)) { onAction("wkagain", "") }
                                }
                            }
                        } else {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                                    LifterArtwork(width = (108f * ik).dp, reduceMotion = s.reduce)
                                    Text(d.wkName, color = Color.White, fontSize = (15f * tk).sp, fontWeight = FontWeight.SemiBold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        for (i in 1..d.wkSets) {
                                            val bg = when {
                                                i == d.wkSet -> NovaColors.WorkoutLime
                                                i < d.wkSet -> NovaColors.WorkoutLime.copy(alpha = 0.28f)
                                                else -> Color.White.copy(alpha = 0.13f)
                                            }
                                            val fg = when {
                                                i == d.wkSet -> Color(0xFF0B1400)
                                                i < d.wkSet -> Color.White
                                                else -> Color.White.copy(alpha = 0.62f)
                                            }
                                            Box(Modifier.size(21.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
                                                Text("$i", color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                                Box(modifier = Modifier.clip(CircleShape).clickable { onAction("wkpause", "") }) {
                                    ProgressRing(d.wkLeft / d.wkLen.coerceAtLeast(1f), NovaColors.WorkoutDialCyan, (106f * ik).dp, 3.dp, trackAlpha = 0.2f) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("${ceil(d.wkLeft).toInt()}", color = NovaColors.WorkoutCyan, fontSize = (42f * tk).sp, fontWeight = FontWeight.Normal)
                                            if (d.paused) Text("Paused", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ActivityKind.RAIN -> {
                        ExpHeader(
                            lead = { Box(Modifier.size((42f * ik).dp), contentAlignment = Alignment.Center) { NovaIcon("umbrella", size = (32f * ik).dp, tint = NovaColors.RainBlue) } },
                            title = "Light rain",
                            sub = "Starts in ${d.rainMins} min · sample forecast",
                            tk = tk
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().height(62.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            NovaData.RAIN_BARS.forEach { pct ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(pct / 100f)
                                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                        .background(NovaColors.RainBarTop)
                                )
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Now", color = Color.White.copy(alpha = 0.5f), fontSize = 10.5.sp)
                            Text("30 min", color = Color.White.copy(alpha = 0.5f), fontSize = 10.5.sp)
                            Text("1 hr", color = Color.White.copy(alpha = 0.5f), fontSize = 10.5.sp)
                        }
                        IslandPillBtn("Dismiss", bg = Color.White, fg = Color.Black, modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
                    }

                    ActivityKind.SCORE -> ExpandedLiveScoreCard(
                        d = d,
                        s = s,
                        ik = ik,
                        tk = tk,
                        isRealOverlay = isRealOverlay,
                        onAction = onAction
                    )

                    else -> {}
                }
            }
        }

        // Bottom "Sample data" label (never shown on real system overlay)
        val tagText = when {
            isRealOverlay -> null
            kind == ActivityKind.NAV && realMapState != "off" ->
                "${if (realMapState == "mine") "Real map" else "Map of ${NovaData.SAMPLE_PLACE_NAME}"} · sample directions"
            s.sampleTag && fullControls && d.done == null -> "Sample data"
            else -> null
        }
        if (tagText != null) {
            Text(
                text = tagText,
                color = Color.White.copy(alpha = 0.34f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp)
            )
        }
    }
}

@Composable
private fun InlineReplyBox(
    toName: String,
    draft: String,
    autoFocus: Boolean = false,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            delay(80L)
            try {
                focusRequester.requestFocus()
                keyboardController?.show()
            } catch (_: Throwable) {
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(42.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(42.dp))
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (draft.isEmpty()) {
                    Text("Reply to $toName", color = Color.White.copy(alpha = 0.45f), fontSize = 14.sp)
                }
                BasicTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 14.sp, fontFamily = InterFontFamily),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
            IslandCircleBtn("send", "Send reply", Color.White, Color.Black, 42.dp, onClick = onSend)
        }
        IslandPillBtn("Cancel", modifier = Modifier.fillMaxWidth(), onClick = onCancel)
    }
}

@Composable
private fun ChatReplyBar(
    draft: String,
    replying: Boolean,
    autoFocus: Boolean,
    reduce: Boolean,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onStart: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val ready = draft.isNotBlank()

    LaunchedEffect(replying, autoFocus) {
        if (replying && autoFocus) {
            delay(80L)
            try {
                focusRequester.requestFocus()
                keyboardController?.show()
            } catch (_: Throwable) {
            }
        }
    }

    val sendBg by animateColorAsState(
        targetValue = if (ready) Color.White else Color.White.copy(alpha = 0.12f),
        animationSpec = LumaMotion.micro(reduce),
        label = "chatSendBg"
    )
    val sendScale by animateFloatAsState(
        targetValue = if (ready) 1f else 0.92f,
        animationSpec = LumaMotion.springSpec(reduce),
        label = "chatSendScale"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val pillShape = RoundedCornerShape(26.dp)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .clip(pillShape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(
                    1.5.dp,
                    Color.White.copy(alpha = if (replying) 0.24f else 0.16f),
                    pillShape
                )
                .then(
                    if (!replying && autoFocus) {
                        Modifier.clickable(onClickLabel = "Write a reply", onClick = onStart)
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (!replying && autoFocus) {
                Text(
                    text = draft.ifEmpty { "Message…" },
                    color = if (draft.isEmpty()) Color.White.copy(alpha = 0.5f) else Color.White,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                if (draft.isEmpty()) {
                    Text(
                        text = "Message…",
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 15.sp,
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp, fontFamily = InterFontFamily),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (ready) onSend() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
        }
        Box(
            modifier = Modifier
                .size(52.dp)
                .graphicsLayer {
                    scaleX = sendScale
                    scaleY = sendScale
                }
                .clip(CircleShape)
                .background(sendBg)
                .clickable(enabled = ready, onClickLabel = "Send reply", onClick = onSend)
                .semantics {
                    role = Role.Button
                    contentDescription = "Send reply"
                },
            contentAlignment = Alignment.Center
        ) {
            NovaIcon(
                name = "send",
                size = 22.dp,
                tint = if (ready) Color.Black else Color.White.copy(alpha = 0.55f)
            )
        }
    }
}

@Composable
internal fun RealArtworkTile(
    bitmap: Bitmap?,
    size: Dp,
    cornerRadius: Dp,
    fallbackLetter: String? = null,
    fallbackIcon: String = "music"
) {
    val shape = RoundedCornerShape(cornerRadius)
    if (bitmap != null) {
        val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
        Image(
            bitmap = imageBitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(shape)
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(Color.White.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            if (!fallbackLetter.isNullOrBlank()) {
                Text(
                    text = fallbackLetter.uppercase(),
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (size.value * 0.44f).sp
                )
            } else {
                NovaIcon(fallbackIcon, size = size * 0.52f, tint = Color.White)
            }
        }
    }
}

@Composable
private fun RealPersonAvatarWithBadge(
    avatarBitmap: Bitmap?,
    fallbackLetter: String?,
    fallbackIcon: String,
    appBadgeBitmap: Bitmap?,
    size: Dp,
    ripple: Boolean = false
) {
    // Badge stays strictly inside the icon's own clipped box so it can never cross the capsule safe area
    Box(modifier = Modifier.size(size).clipToBounds()) {
        val mainMod = Modifier
            .fillMaxSize()
            .clip(CircleShape)
            .then(if (ripple) Modifier.border(2.dp, NovaColors.AcceptGreen, CircleShape) else Modifier)
        if (avatarBitmap != null) {
            val img = remember(avatarBitmap) { avatarBitmap.asImageBitmap() }
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = mainMod
            )
        } else {
            Box(
                modifier = mainMod.background(NovaColors.AvatarSlate),
                contentAlignment = Alignment.Center
            ) {
                if (!fallbackLetter.isNullOrBlank()) {
                    Text(
                        text = fallbackLetter.take(1).uppercase(),
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = (size.value * 0.42f).sp
                    )
                } else {
                    NovaIcon(fallbackIcon, size = size * 0.48f, tint = Color.White)
                }
            }
        }
        if (appBadgeBitmap != null) {
            val badgeSz = (size.value * 0.42f).coerceIn(11f, 20f).dp
            val badgeImg = remember(appBadgeBitmap) { appBadgeBitmap.asImageBitmap() }
            Image(
                bitmap = badgeImg,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(badgeSz)
                    .clip(CircleShape)
                    .background(Color.Black, CircleShape)
                    .border(1.5.dp, Color.Black, CircleShape)
            )
        }
    }
}

@Composable
private fun ExpandedNotifContent(
    d: ActivityData,
    s: NovaSettings,
    ik: Float,
    tk: Float,
    locked: Boolean,
    fullControls: Boolean,
    isRealOverlay: Boolean,
    onAction: (String, String) -> Unit,
    onReplyDraftChange: (String) -> Unit
) {
    val n = resolveNotif(d, s, locked, isRealOverlay)
    val hideContent = (locked && s.lockHide) || s.preview == NotifPreviewMode.HIDDEN
    val canReply = if (isRealOverlay) {
        d.hasRemoteReply && s.preview == NotifPreviewMode.FULL && !(locked && s.lockHide)
    } else {
        (d.appId == "pigeon" || d.appId == "huddle") && s.preview == NotifPreviewMode.FULL && !(locked && s.lockHide)
    }
    val displayTitle = n.from.ifBlank { n.appName }
    val showAppInSub = displayTitle != n.appName

    if (!fullControls) {
        // Pop-up (BANNER): picture + app badge, name, and one short line
        val oneLine = n.text.ifBlank {
            if (isRealOverlay && !hideContent && s.preview == NotifPreviewMode.FULL && d.realMessagePhoto != null) "Photo" else ""
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isRealOverlay) {
                RealPersonAvatarWithBadge(
                    avatarBitmap = if (hideContent) null else d.realAvatar,
                    fallbackLetter = if (hideContent) null else displayTitle.take(1),
                    fallbackIcon = "bell",
                    appBadgeBitmap = d.realAppIcon,
                    size = (46f * ik).dp
                )
            } else {
                NovaMono(NovaData.appById(n.appId), (46f * ik).dp, 14.dp, 16f)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    displayTitle,
                    color = Color.White,
                    fontSize = (15.5f * tk).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (oneLine.isNotEmpty()) {
                    Text(
                        oneLine,
                        color = Color.White.copy(alpha = 0.80f),
                        fontSize = (13.5f * tk).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        return
    }

    // Tapped (EXPANDED): chat-style card. App chip + time + collapse, person, message, Open link,
    // the reply you just sent as a bubble, and an always-there reply bar.
    val notifRemoved = isRealOverlay && d.realNotifRemoved
    val timeLabel = if (d.count > 1) "${d.count} new" else "now"
    val chipShape = RoundedCornerShape(50)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .clip(chipShape)
                .background(Color.White.copy(alpha = 0.08f))
                .border(1.dp, Color.White.copy(alpha = 0.10f), chipShape)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(NovaColors.Live)
            )
            Text(
                text = n.appName.ifBlank { "Message" },
                color = Color.White,
                fontSize = (14.5f * tk).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = timeLabel,
            color = IslandDesignTokens.SecondaryText,
            fontSize = (13f * tk).sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f))
                .clickable(onClickLabel = "Collapse") { onAction("collapse", "") }
                .semantics {
                    role = Role.Button
                    contentDescription = "Collapse"
                },
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.graphicsLayer { rotationZ = -90f }) {
                NovaIcon(
                    name = "right",
                    size = 16.dp,
                    tint = Color.White
                )
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isRealOverlay) {
            RealPersonAvatarWithBadge(
                avatarBitmap = if (hideContent) null else d.realAvatar,
                fallbackLetter = if (hideContent) null else displayTitle.take(1),
                fallbackIcon = "bell",
                appBadgeBitmap = d.realAppIcon,
                size = (44f * ik).dp
            )
        } else {
            NovaMono(NovaData.appById(n.appId), (44f * ik).dp, 14.dp, 16f)
        }
        Text(
            text = displayTitle,
            color = Color.White,
            fontSize = (18f * tk).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if ((!isRealOverlay || d.hasContentIntent) && !notifRemoved) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClickLabel = "Open app") { onAction("openapp", "") }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Open",
                    color = NovaColors.Live,
                    fontSize = (14.5f * tk).sp,
                    fontWeight = FontWeight.SemiBold
                )
                NovaIcon("right", size = 14.dp, tint = NovaColors.Live)
            }
        }
    }

    if (n.text.isNotEmpty()) {
        Text(
            text = n.text,
            color = Color.White.copy(alpha = 0.92f),
            fontSize = (14.5f * tk).sp,
            lineHeight = (19f * tk).sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }

    val photoBmp = if (isRealOverlay && !hideContent && s.preview == NotifPreviewMode.FULL) d.realMessagePhoto else null
    if (photoBmp != null) {
        val photoImg = remember(photoBmp) { photoBmp.asImageBitmap() }
        Image(
            bitmap = photoImg,
            contentDescription = "Attached photo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 110.dp)
                .clip(RoundedCornerShape(14.dp))
        )
    }

    // The reply you just sent pops in as a bubble (LumaMotion springy slide + scale, 120 ms fade under Reduce Motion)
    AnimatedVisibility(
        visible = d.sentText.isNotEmpty(),
        enter = LumaMotion.replyBubbleEnter(s.reduce),
        exit = LumaMotion.replyBubbleExit(s.reduce)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.CenterEnd
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 260.dp)
                    .clip(RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp))
                    .background(Color.White.copy(alpha = 0.14f))
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            ) {
                Text(
                    text = d.sentText,
                    color = Color.White,
                    fontSize = (15f * tk).sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = (20f * tk).sp
                )
            }
        }
    }

    if (canReply && !notifRemoved) {
        ChatReplyBar(
            draft = d.draft,
            replying = d.replying,
            autoFocus = isRealOverlay,
            reduce = s.reduce,
            onDraftChange = onReplyDraftChange,
            onSend = { onAction("send", "") },
            onStart = { onAction("writereply", "") }
        )
    } else {
        IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
    }
}

@Composable
private fun RealCallerAvatar(initials: String?, size: Dp, ripple: Boolean = false) {
    if (!initials.isNullOrBlank()) {
        IslandAvatar(initials, size, ripple)
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(NovaColors.AvatarSlate)
                .then(if (ripple) Modifier.border(2.dp, NovaColors.AcceptGreen, CircleShape) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            NovaIcon("phone", size = size * 0.48f, tint = Color.White)
        }
    }
}

@Composable
internal fun ExpHeader(
    lead: @Composable () -> Unit,
    title: String,
    sub: String,
    tk: Float,
    subColor: Color = IslandDesignTokens.SecondaryText,
    tail: (@Composable () -> Unit)? = null
) {
    val fontScale = LocalDensity.current.fontScale
    val effSubColor = if (subColor == Color.White.copy(alpha = 0.58f) || subColor == Color.White.copy(alpha = 0.55f)) {
        IslandDesignTokens.SecondaryText
    } else subColor
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        lead()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                color = Color.White,
                fontSize = (15.5f * tk).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (fontScale > 1.35f) 2 else 1,
                overflow = TextOverflow.Ellipsis
            )
            if (sub.isNotEmpty()) {
                Text(
                    sub,
                    color = effSubColor,
                    fontSize = (12.5f * tk).sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = if (fontScale > 1.45f) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (tail != null) tail()
    }
}

@Composable
fun IslandAvatar(initials: String, size: Dp, ripple: Boolean = false) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(NovaColors.AvatarSlate)
            .then(if (ripple) Modifier.border(2.dp, NovaColors.AcceptGreen, CircleShape) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Text(initials, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.34f).sp)
    }
}

@Composable
internal fun IslandOrb(icon: String, size: Dp, tint: Color) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f)),
        contentAlignment = Alignment.Center
    ) {
        NovaIcon(icon, size = size * 0.55f, tint = tint)
    }
}

@Composable
internal fun IslandPillBtn(
    label: String,
    icon: String? = null,
    bg: Color = Color.White.copy(alpha = 0.14f),
    fg: Color = Color.White,
    enabled: Boolean = true,
    cornerRadius: Dp = 20.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val effBg = if (enabled) bg else bg.copy(alpha = bg.alpha * 0.35f)
    val effFg = if (enabled) fg else fg.copy(alpha = 0.45f)
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .lumaPressDip(interaction, enabled = enabled, squashButton = true)
            .clip(RoundedCornerShape(cornerRadius))
            .background(effBg)
            .semantics {
                role = Role.Button
                if (label.isNotEmpty()) contentDescription = label
            }
            .then(
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = LocalIndication.current,
                        onClick = onClick
                    )
                } else Modifier
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) NovaIcon(icon, size = 18.dp, tint = effFg)
        if (label.isNotEmpty()) {
            Text(label, color = effFg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun IslandCircleBtn(
    icon: String,
    contentDescription: String,
    bg: Color,
    fg: Color,
    size: Dp,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .lumaPressDip(interaction)
            .clip(CircleShape)
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
            }
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            NovaIcon(icon, size = size * 0.48f, tint = fg, contentDescription = null)
        }
    }
}

@Composable
internal fun IslandIconBtn(
    icon: String,
    contentDescription: String,
    iconSize: Dp,
    tint: Color = Color.White,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .lumaPressDip(interaction)
            .clip(CircleShape)
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
            }
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        NovaIcon(icon, size = iconSize, tint = tint, contentDescription = null)
    }
}

private fun formatTimerDisplay(totalSec: Float): String {
    val s = totalSec.toInt().coerceAtLeast(0)
    return if (s >= 3600) {
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        "$h:${m.toString().padStart(2, '0')}:${sec.toString().padStart(2, '0')}"
    } else {
        NovaData.formatMmSs(s.toFloat())
    }
}

private fun formatTimerDisplayPadded(totalSec: Float): String {
    val s = totalSec.toInt().coerceAtLeast(0)
    return if (s >= 3600) {
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        "$h:${m.toString().padStart(2, '0')}:${sec.toString().padStart(2, '0')}"
    } else {
        NovaData.formatMmSsPadded(s.toFloat())
    }
}

@Composable
private fun ExpandedTimerContent(
    d: ActivityData,
    ik: Float,
    tk: Float,
    fullControls: Boolean,
    isRealOverlay: Boolean,
    onAction: (String, String) -> Unit
) {
    if (isRealOverlay) {
        val subText = when {
            !d.running -> "Paused"
            d.realTimerHasDuration && d.timerLen > 0f -> "of ${formatTimerDisplay(d.timerLen)}"
            else -> ""
        }
        val headerMod = if (d.hasContentIntent) Modifier.clickable { onAction("openapp", "") } else Modifier
        Box(modifier = Modifier.fillMaxWidth().then(headerMod)) {
            ExpHeader(
                lead = { ProgressRing(d.timerLeft / d.timerLen.coerceAtLeast(1f), NovaColors.Warn, (56f * ik).dp, 4.dp) },
                title = "Timer",
                sub = subText,
                tk = tk,
                tail = { DotMatrixText(formatTimerDisplayPadded(ceil(d.timerLeft)), height = (26f * tk).dp, color = NovaColors.Warn) }
            )
        }
        if (fullControls && d.realTimerActions.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                d.realTimerActions.take(3).forEachIndexed { idx, label ->
                    val lower = label.lowercase()
                    val isToggle = lower.contains("pause") || lower.contains("resume") || lower.contains("start")
                    val icon = when {
                        lower.contains("pause") -> "pause"
                        lower.contains("resume") || lower.contains("start") -> "play"
                        lower.contains("cancel") || lower.contains("delete") || lower.contains("stop") -> "x"
                        lower.contains("reset") || lower.contains("repeat") -> "replay"
                        else -> null
                    }
                    IslandPillBtn(
                        label = label,
                        icon = icon,
                        bg = if (isToggle) NovaColors.Warn.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.12f),
                        fg = if (isToggle) NovaColors.Warn else Color.White,
                        modifier = Modifier.weight(1f)
                    ) { onAction("timer_action", idx.toString()) }
                }
            }
        }
    } else {
        ExpHeader(
            lead = { ProgressRing(d.timerLeft / d.timerLen.coerceAtLeast(1f), NovaColors.Warn, (56f * ik).dp, 4.dp) },
            title = "Timer",
            sub = if (d.running) "of ${NovaData.formatMmSs(d.timerLen)}" else "Paused",
            tk = tk,
            tail = { DotMatrixText(NovaData.formatMmSsPadded(ceil(d.timerLeft)), height = (26f * tk).dp, color = NovaColors.Warn) }
        )
        if (fullControls) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IslandPillBtn("Cancel", icon = "x", modifier = Modifier.weight(1f)) { onAction("cancel", "") }
                IslandPillBtn("+1 min", modifier = Modifier.weight(1f)) { onAction("add", "") }
                IslandPillBtn(
                    if (d.running) "Pause" else "Resume",
                    icon = if (d.running) "pause" else "play",
                    bg = NovaColors.Warn.copy(alpha = 0.2f),
                    fg = NovaColors.Warn,
                    modifier = Modifier.weight(1f)
                ) { onAction("toggle", "") }
            }
        }
    }
}

@Composable
private fun ExpandedTimerDoneContent(
    d: ActivityData,
    s: NovaSettings,
    ik: Float,
    tk: Float,
    isRealOverlay: Boolean,
    onAction: (String, String) -> Unit
) {
    if (isRealOverlay) {
        val subText = if (d.realTimerHasDuration && d.timerLen > 0f) {
            "${formatTimerDisplay(d.timerLen)} timer finished"
        } else {
            "Timer finished"
        }
        ExpHeader(
            lead = { DoneCheckmark(size = (42f * ik).dp, color = NovaColors.Warn, reduceMotion = s.reduce) },
            title = "Time’s up",
            sub = subText,
            tk = tk
        )
        if (d.realTimerActions.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                d.realTimerActions.take(2).forEachIndexed { idx, label ->
                    val isPrimary = idx == 0
                    IslandPillBtn(
                        label = label,
                        bg = if (isPrimary) Color.White else Color.White.copy(alpha = 0.12f),
                        fg = if (isPrimary) Color.Black else Color.White,
                        modifier = Modifier.weight(1f)
                    ) { onAction("timer_action", idx.toString()) }
                }
            }
        } else if (d.hasContentIntent) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IslandPillBtn("Open", bg = Color.White, fg = Color.Black, modifier = Modifier.weight(1f)) {
                    onAction("openapp", "")
                }
            }
        }
    } else {
        ExpHeader(
            lead = { DoneCheckmark(size = (42f * ik).dp, color = NovaColors.Warn, reduceMotion = s.reduce) },
            title = "Time’s up",
            sub = "${NovaData.formatMmSs(d.timerLen)} timer finished",
            tk = tk
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IslandPillBtn("Stop", bg = Color.White, fg = Color.Black, modifier = Modifier.weight(1f)) { onAction("dismiss", "") }
            IslandPillBtn("Repeat", icon = "replay", modifier = Modifier.weight(1f)) { onAction("repeat", "") }
        }
    }
}

@Composable
private fun ExpandedStopwatchContent(
    d: ActivityData,
    ik: Float,
    tk: Float,
    fullControls: Boolean,
    isRealOverlay: Boolean,
    onAction: (String, String) -> Unit
) {
    val headerMod = if (isRealOverlay && d.hasContentIntent) Modifier.clickable { onAction("openapp", "") } else Modifier
    Box(modifier = Modifier.fillMaxWidth().then(headerMod)) {
        ExpHeader(
            lead = { IslandOrb("stopwatch", (46f * ik).dp, NovaColors.Warn) },
            title = "Stopwatch",
            sub = if (d.running) "Running" else "Stopped",
            tk = tk,
            tail = { DotMatrixText(NovaData.formatMmSs(d.elapsed, centis = true), height = (20f * tk).dp, color = Color.White) }
        )
    }
    if (isRealOverlay) {
        if (fullControls) {
            if (d.realStopwatchActions.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    d.realStopwatchActions.take(3).forEachIndexed { idx, label ->
                        val lower = label.lowercase()
                        val isToggle = lower.contains("pause") || lower.contains("stop") || lower.contains("start") || lower.contains("resume")
                        val icon = when {
                            lower.contains("reset") -> "replay"
                            lower.contains("lap") -> "flag"
                            lower.contains("pause") || lower.contains("stop") -> "pause"
                            lower.contains("start") || lower.contains("resume") || lower.contains("play") -> "play"
                            else -> null
                        }
                        IslandPillBtn(
                            label = label,
                            icon = icon,
                            bg = if (isToggle) NovaColors.Warn.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.12f),
                            fg = if (isToggle) NovaColors.Warn else Color.White,
                            modifier = Modifier.weight(1f)
                        ) { onAction("act", idx.toString()) }
                    }
                }
            } else if (d.hasContentIntent) {
                IslandPillBtn("Open", modifier = Modifier.fillMaxWidth()) { onAction("openapp", "") }
            }
        }
    } else {
        if (fullControls && d.laps.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                d.laps.take(4).chunked(2).forEachIndexed { rowIdx, pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        pair.forEachIndexed { colIdx, lapVal ->
                            val lapNum = d.laps.size - (rowIdx * 2 + colIdx)
                            Text(
                                "Lap $lapNum · ${NovaData.formatMmSs(lapVal, centis = true)}",
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
        if (fullControls) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IslandPillBtn("Reset", icon = "replay", modifier = Modifier.weight(1f)) { onAction("reset", "") }
                IslandPillBtn("Lap", icon = "flag", modifier = Modifier.weight(1f)) { onAction("lap", "") }
                IslandPillBtn(
                    if (d.running) "Stop" else "Start",
                    icon = if (d.running) "pause" else "play",
                    bg = NovaColors.Warn.copy(alpha = 0.2f),
                    fg = NovaColors.Warn,
                    modifier = Modifier.weight(1f)
                ) { onAction("toggle", "") }
            }
        }
    }
}

@Composable
private fun ExpandedAlarmContent(
    d: ActivityData,
    ik: Float,
    tk: Float,
    isRealOverlay: Boolean,
    onAction: (String, String) -> Unit
) {
    if (isRealOverlay) {
        val ringing = d.alarmState == "ringing"
        val title = if (ringing) (d.realAlarmLabel ?: "Alarm") else "Snoozed"
        val sub = if (ringing) {
            if (d.realAlarmLabel != null) "Alarm" else ""
        } else {
            d.realAlarmLabel.orEmpty()
        }
        ExpHeader(
            lead = {
                Box(Modifier.size((42f * ik).dp), contentAlignment = Alignment.Center) {
                    NovaIcon(if (ringing) "alarm" else "snooze", size = (32f * ik).dp, tint = NovaColors.Warn)
                }
            },
            title = title,
            sub = sub,
            tk = tk,
            tail = if (!d.realAlarmTime.isNullOrBlank()) {
                { Text(d.realAlarmTime, color = NovaColors.Warn, fontSize = (30f * tk).sp, fontWeight = FontWeight.Normal) }
            } else null
        )
        if (d.realAlarmActions.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                d.realAlarmActions.take(2).forEachIndexed { idx, label ->
                    val lower = label.lowercase()
                    val isSnooze = lower.contains("snooze")
                    val isStop = lower.contains("stop") || lower.contains("dismiss") || lower.contains("off")
                    IslandPillBtn(
                        label = label,
                        icon = when {
                            isSnooze -> "snooze"
                            isStop -> "x"
                            else -> null
                        },
                        bg = when {
                            isSnooze -> NovaColors.Warn.copy(alpha = 0.2f)
                            isStop -> Color.White
                            else -> Color.White.copy(alpha = 0.12f)
                        },
                        fg = when {
                            isSnooze -> NovaColors.Warn
                            isStop -> Color.Black
                            else -> Color.White
                        },
                        modifier = Modifier.weight(1f)
                    ) { onAction("act", idx.toString()) }
                }
            }
        } else if (d.hasContentIntent) {
            IslandPillBtn("Open", modifier = Modifier.fillMaxWidth()) { onAction("openapp", "") }
        }
    } else {
        ExpHeader(
            lead = { Box(Modifier.size((42f * ik).dp), contentAlignment = Alignment.Center) { NovaIcon(if (d.alarmState == "ringing") "alarm" else "snooze", size = (32f * ik).dp, tint = NovaColors.Warn) } },
            title = if (d.alarmState == "ringing") d.alarmLabel else "Snoozed",
            sub = if (d.alarmState == "ringing") "Alarm" else "Rings again in ${NovaData.formatMmSs(ceil(d.alarmLeft))}",
            tk = tk,
            tail = { Text(d.alarmTime, color = NovaColors.Warn, fontSize = (30f * tk).sp, fontWeight = FontWeight.Normal) }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (d.alarmState == "ringing") {
                IslandPillBtn("Snooze", icon = "snooze", bg = NovaColors.Warn.copy(alpha = 0.2f), fg = NovaColors.Warn, modifier = Modifier.weight(1f)) { onAction("snooze", "") }
            }
            IslandPillBtn("Stop", icon = "x", bg = Color.White, fg = Color.Black, modifier = Modifier.weight(1f)) { onAction("alarmoff", "") }
        }
    }
}

@Composable
private fun ExpandedDownloadContent(
    d: ActivityData,
    s: NovaSettings,
    ik: Float,
    tk: Float,
    isRealOverlay: Boolean,
    onAction: (String, String) -> Unit
) {
    if (isRealOverlay) {
        val indet = d.realDlIndeterminate || !d.realDlHasPercent
        val headerMod = if (d.hasContentIntent) Modifier.clickable { onAction("openapp", "") } else Modifier
        Box(modifier = Modifier.fillMaxWidth().then(headerMod)) {
            ExpHeader(
                lead = {
                    if (indet) {
                        IndeterminateProgressRing(NovaColors.Link, (44f * ik).dp, 3.dp, reduceMotion = s.reduce) {
                            NovaIcon("download", size = (21f * ik).dp, tint = NovaColors.Link)
                        }
                    } else {
                        ProgressRing(d.dlProgress, NovaColors.Link, (44f * ik).dp, 3.dp) {
                            NovaIcon("download", size = (21f * ik).dp, tint = NovaColors.Link)
                        }
                    }
                },
                title = d.realDlTitle ?: "Downloading",
                sub = d.realDlSub.orEmpty(),
                tk = tk,
                tail = if (!indet) {
                    { RollingDigitsText("${(d.dlProgress * 100).toInt()}%", NovaColors.Link, (28f * tk).sp, FontWeight.Normal, s.reduce) }
                } else null
            )
        }
        if (indet) {
            IndeterminateProgressBar(
                color = NovaColors.Link,
                reduceMotion = s.reduce,
                modifier = Modifier.fillMaxWidth().height(6.dp)
            )
        } else {
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.14f))) {
                Box(Modifier.fillMaxWidth(d.dlProgress.coerceIn(0f, 1f)).fillMaxHeight().background(NovaColors.Link))
            }
        }
        if (d.realDlActions.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                d.realDlActions.take(2).forEachIndexed { idx, label ->
                    val lower = label.lowercase()
                    val isResumePause = lower.contains("pause") || lower.contains("resume") || lower.contains("retry")
                    val icon = when {
                        lower.contains("cancel") || lower.contains("stop") -> "x"
                        lower.contains("pause") -> "pause"
                        lower.contains("resume") || lower.contains("retry") -> "play"
                        else -> null
                    }
                    IslandPillBtn(
                        label = label,
                        icon = icon,
                        bg = if (isResumePause) Color.White else Color.White.copy(alpha = 0.12f),
                        fg = if (isResumePause) Color.Black else Color.White,
                        modifier = Modifier.weight(1f)
                    ) { onAction("act", idx.toString()) }
                }
            }
        } else if (d.hasContentIntent) {
            IslandPillBtn("Open", modifier = Modifier.fillMaxWidth()) { onAction("openapp", "") }
        }
    } else {
        val doneMb = (d.dlProgress * d.dlMb).roundToInt()
        val sub = if (d.paused) "Paused · $doneMb of ${d.dlMb} MB" else "$doneMb/${d.dlMb} MB · ${max(1, ceil((1f - d.dlProgress) * 24f).toInt())} s"
        ExpHeader(
            lead = {
                ProgressRing(d.dlProgress, NovaColors.Link, (44f * ik).dp, 3.dp) {
                    NovaIcon("download", size = (21f * ik).dp, tint = NovaColors.Link)
                }
            },
            title = d.dlName,
            sub = sub,
            tk = tk,
            tail = { RollingDigitsText("${(d.dlProgress * 100).toInt()}%", NovaColors.Link, (28f * tk).sp, FontWeight.Normal, s.reduce) }
        )
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.14f))) {
            Box(Modifier.fillMaxWidth(d.dlProgress.coerceIn(0f, 1f)).fillMaxHeight().background(NovaColors.Link))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IslandPillBtn("Cancel", icon = "x", modifier = Modifier.weight(1f)) { onAction("dlcancel", "") }
            IslandPillBtn(if (d.paused) "Resume" else "Pause", icon = if (d.paused) "play" else "pause", bg = Color.White, fg = Color.Black, modifier = Modifier.weight(1f)) { onAction("dlpause", "") }
        }
    }
}

@Composable
private fun ExpandedDeliveryContent(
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
    val appName = d.realAppName ?: "Delivery"
    val openMod = if (d.hasContentIntent) Modifier.clickable { onAction("openapp", "") } else Modifier

    Row(
        modifier = Modifier.fillMaxWidth().then(openMod),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RealArtworkTile(
            bitmap = d.realAppIcon,
            size = (36f * ik).dp,
            cornerRadius = 10.dp,
            fallbackLetter = appName.take(1),
            fallbackIcon = "bag"
        )
        Text(
            text = appName,
            color = Color.White,
            fontFamily = InterDisplayFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = (17f * tk).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!hidden) {
            if (d.realDeliveryDelivered) {
                Text(
                    text = "Delivered",
                    color = NovaColors.Live,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (14f * tk).sp,
                    maxLines = 1
                )
            } else if (!d.realDeliveryEta.isNullOrBlank()) {
                Text(
                    text = d.realDeliveryEta,
                    color = NovaColors.Live,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (14f * tk).sp,
                    maxLines = 1
                )
            }
        }
    }

    // Progress bar: real notification progress if reported, otherwise mapped step (1..4); never invented
    if (!hidden && (d.realDeliveryHasRealProgress && d.realDeliveryProgress != null || d.realDeliveryStep != null || d.realDeliveryProgress != null)) {
        if (d.realDeliveryHasRealProgress && d.realDeliveryProgress != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(NovaColors.DeliveryTrackOff)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(d.realDeliveryProgress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(7.dp))
                        .background(NovaColors.Live)
                )
            }
        } else if (d.realDeliveryStep != null) {
            val activeStep = if (d.realDeliveryDelivered) 4 else d.realDeliveryStep.coerceIn(1, 4)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (seg in 1..4) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(7.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (seg <= activeStep) NovaColors.Live else NovaColors.DeliveryTrackOff)
                    )
                }
            }
        } else if (d.realDeliveryProgress != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(NovaColors.DeliveryTrackOff)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(d.realDeliveryProgress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(7.dp))
                        .background(NovaColors.Live)
                )
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().then(openMod),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (hidden) {
            Text("Content hidden", color = Color.White.copy(alpha = 0.65f), fontSize = (14f * tk).sp)
        } else if (d.realDeliveryDelivered) {
            Text(
                text = "Delivered",
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = (15.5f * tk).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!d.realDeliveryText.isNullOrBlank() && !d.realDeliveryText.equals("Delivered", ignoreCase = true)) {
                Text(
                    text = d.realDeliveryText,
                    color = Color.White.copy(alpha = 0.80f),
                    fontSize = (13.5f * tk).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            if (!d.realDeliveryTitle.isNullOrBlank()) {
                Text(
                    text = d.realDeliveryTitle,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (15.5f * tk).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!d.realDeliveryText.isNullOrBlank() && d.realDeliveryText != d.realDeliveryTitle) {
                Text(
                    text = d.realDeliveryText,
                    color = Color.White.copy(alpha = 0.80f),
                    fontSize = (13.5f * tk).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    if (fullControls && !hidden && (d.realDeliveryActions.isNotEmpty() || d.hasContentIntent)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            d.realDeliveryActions.take(2).forEachIndexed { idx, label ->
                IslandPillBtn(label = label, modifier = Modifier.weight(1f)) {
                    onAction("act", idx.toString())
                }
            }
            if (d.hasContentIntent && d.realDeliveryActions.isEmpty()) {
                IslandPillBtn("Open", bg = Color.White, fg = Color.Black, modifier = Modifier.weight(1f)) {
                    onAction("openapp", "")
                }
            }
        }
    }
}


@Composable
private fun NavNormalCardContent(
    d: ActivityData,
    s: NovaSettings,
    ik: Float,
    tk: Float,
    locked: Boolean,
    isRealOverlay: Boolean,
    onAction: (String, String) -> Unit
) {
    val hidden = isRealOverlay && locked && s.lockHide
    val nav = resolveNavDisplay(d, isRealOverlay, locked, s)
    val hasRoad = !nav.road.isNullOrBlank()
    val primaryLine = when {
        hidden -> d.realAppName ?: "Navigation"
        hasRoad -> nav.road!!
        !nav.instruction.isNullOrBlank() -> nav.instruction
        else -> d.realAppName ?: "Navigation"
    }
    val verbLine = when {
        hidden -> null
        hasRoad && nav.maneuver != null -> nav.maneuver.verbWithRoad
        !hasRoad && nav.maneuver != null && nav.instruction.isNullOrBlank() -> nav.maneuver.verbStandalone
        else -> null
    }
    val secondaryInst = if (!hidden && hasRoad && !nav.instruction.isNullOrBlank() &&
        !nav.instruction.equals(nav.road, ignoreCase = true)
    ) {
        nav.instruction
    } else null
    val towardLine = if (!hidden) {
        if (isRealOverlay) d.realNavToward?.takeIf { it.isNotBlank() } else NovaData.DEST
    } else null
    val metaLine = if (hidden) {
        "Content hidden"
    } else {
        listOfNotNull(
            nav.distanceText,
            nav.arrival,
            if (isRealOverlay) d.realNavDistanceLeft?.takeIf { it.isNotBlank() } else null
        ).joinToString(" · ").takeIf { it.isNotBlank() }
    }
    val canPin = !hidden && (nav.maneuver != null || nav.iconBitmap != null)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (!verbLine.isNullOrBlank()) {
                    Text(
                        text = verbLine,
                        color = Color(0xFFFFD9C2).copy(alpha = 0.88f),
                        fontFamily = InterFontFamily,
                        fontSize = (10.5f * tk).coerceIn(9.5f, 13f).sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (nav.maneuver == null && nav.iconBitmap != null) {
                        RealArtworkTile(nav.iconBitmap, (22f * ik).dp, 6.dp, fallbackIcon = nav.turnIconName)
                    } else {
                        NovaIcon(nav.turnIconName, size = (20f * ik).dp, tint = NovaColors.NavTurnBlue)
                    }
                    Text(
                        text = primaryLine,
                        color = Color.White,
                        fontFamily = InterDisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = (16.5f * tk).coerceAtMost(20f).sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!secondaryInst.isNullOrBlank()) {
                    Text(
                        text = secondaryInst,
                        color = Color.White.copy(alpha = 0.82f),
                        fontSize = (12.5f * tk).sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (!towardLine.isNullOrBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("toward", color = Color.White.copy(alpha = 0.55f), fontSize = (12.5f * tk).sp)
                        Text(
                            text = towardLine,
                            color = Color.White.copy(alpha = 0.90f),
                            fontSize = (12.5f * tk).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!metaLine.isNullOrBlank()) {
                    Text(
                        text = metaLine,
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = (12f * tk).sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (canPin) {
                NavRouteWindowBox(
                    maneuver = nav.maneuver,
                    distanceMeters = nav.distanceMeters,
                    iconBitmap = nav.iconBitmap,
                    reduceMotion = s.reduce,
                    size = 86.dp,
                    cornerRadius = 22.dp,
                    onClick = { onAction("pin_route", "") }
                )
            }
        }

        if (!hidden) {
            NavActionRow(
                showMaps = nav.hasMaps,
                showShare = !nav.arrival.isNullOrBlank(),
                showExit = nav.hasExit,
                tk = tk,
                onAction = onAction
            )
        }
    }
}

@Composable
private fun ExpandedNavContent(
    d: ActivityData,
    s: NovaSettings,
    ik: Float,
    tk: Float,
    locked: Boolean,
    fullControls: Boolean,
    realMapState: String,
    realMapLat: Double?,
    realMapLng: Double?,
    realMapFailed: Boolean,
    realMapRetryKey: Int,
    onRealMapFailed: (String?) -> Unit,
    isRealOverlay: Boolean,
    onAction: (String, String) -> Unit
) {
    NavNormalCardContent(
        d = d,
        s = s,
        ik = ik,
        tk = tk,
        locked = locked,
        isRealOverlay = isRealOverlay,
        onAction = onAction
    )
}

private fun networkToneColor(tone: String): Color = when (tone) {
    "live" -> NovaColors.Live
    "link" -> NovaColors.Link
    "warn" -> NovaColors.Warn
    "crit" -> NovaColors.Crit
    else -> NovaColors.Fg2
}

@Composable
private fun PulsingPrivacyDot(color: Color, reduceMotion: Boolean) {
    val dotAlphaState: State<Float> = if (reduceMotion) {
        remember { mutableFloatStateOf(1f) }
    } else {
        val transition = rememberInfiniteTransition(label = "privacy_dot_pulse")
        transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.58f,
            animationSpec = LumaMotion.loopReverse(LumaMotion.LOOP_PRIVACY_PULSE_MS),
            label = "privacy_dot_alpha"
        )
    }
    Box(
        modifier = Modifier
            .size(10.dp)
            .graphicsLayer { alpha = dotAlphaState.value }
            .clip(CircleShape)
            .background(color)
    )
}

/** True for calls that come from a calling app's notification (not the phone's own dialer). */
private fun ActivityData.realCallHasContentIntentForVideo(): Boolean =
    hasContentIntent && !realCallInCallBound && !realCallIsPhoneApp

private data class CallActionVisual(
    val icon: String,
    val red: Boolean = false,
    val monogram: String? = null
)

/** Picks a matching icon (or first-letter monogram) from a call notification action title. */
private fun callActionVisualForTitle(rawTitle: String): CallActionVisual {
    val t = rawTitle.trim().lowercase()
    return when {
        listOf("hang up", "hangup", "end", "decline", "reject", "leave", "disconnect", "drop").any { t.contains(it) } ->
            CallActionVisual(icon = "hangup", red = true)
        listOf("speaker", "loudspeaker", "audio").any { t.contains(it) } ->
            CallActionVisual(icon = "speaker")
        listOf("unmute", "mic on").any { t.contains(it) } ->
            CallActionVisual(icon = "micfill")
        listOf("mute", "mic").any { t.contains(it) } ->
            CallActionVisual(icon = "micoff")
        listOf("resume", "unhold").any { t.contains(it) } ->
            CallActionVisual(icon = "play")
        listOf("hold", "pause").any { t.contains(it) } ->
            CallActionVisual(icon = "pause")
        listOf("video", "camera", "cam").any { t.contains(it) } ->
            CallActionVisual(icon = "video")
        else -> {
            val letter = rawTitle.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString()
            CallActionVisual(icon = "phone", monogram = letter)
        }
    }
}

@Composable
private fun AppCallBtn(
    label: String,
    icon: String,
    on: Boolean,
    red: Boolean = false,
    monogram: String? = null,
    testTag: String? = null,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    androidx.compose.foundation.layout.Column(
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        modifier = Modifier
            .lumaPressDip(interaction)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .padding(horizontal = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(
                    when {
                        red -> NovaColors.DeclineRed
                        on -> Color.White
                        else -> Color.White.copy(alpha = 0.14f)
                    }
                ),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            if (!monogram.isNullOrBlank()) {
                Text(
                    text = monogram,
                    color = if (on) Color.Black else Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            } else {
                NovaIcon(icon, size = 20.dp, tint = if (on) Color.Black else Color.White)
            }
        }
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.78f),
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 3.dp).widthIn(max = 64.dp)
        )
    }
}

/** Red when nearly empty, then orange, yellow and green as the phone fills up. */
internal fun chargeColor(level: Int): Color = when {
    level <= 15 -> Color(0xFFFF453A)
    level <= 35 -> Color(0xFFFF9F0A)
    level <= 60 -> Color(0xFFFFD60A)
    else -> Color(0xFF30D158)
}

/** Lightning bolt that fills from the bottom up with a liquid wave and rising bubbles (draw-phase loops). */
@Composable
internal fun ChargeBolt(level: Int, color: Color, size: Dp, reduce: Boolean) {
    val fracState = animateFloatAsState(
        targetValue = (level / 100f).coerceIn(0f, 1f),
        animationSpec = if (reduce) LumaMotion.instant() else LumaMotion.slow(),
        label = "chgFill"
    )
    val phaseState: State<Float> = if (reduce) {
        remember { mutableFloatStateOf(0f) }
    } else {
        rememberInfiniteTransition(label = "chgWave").animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = LumaMotion.loopLinear(LumaMotion.LOOP_CHARGE_WAVE_MS),
            label = "chgWaveP"
        )
    }
    val bubbleTState: State<Float> = if (reduce) {
        remember { mutableFloatStateOf(0f) }
    } else {
        rememberInfiniteTransition(label = "chgBub").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = LumaMotion.loopLinear(LumaMotion.LOOP_CHARGE_BUBBLE_MS),
            label = "chgBubT"
        )
    }
    androidx.compose.foundation.Canvas(modifier = Modifier.size(size)) {
        val frac = fracState.value
        val phase = phaseState.value
        val bubbleT = bubbleTState.value
        val w = this.size.width
        val h = this.size.height
        val bolt = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.58f, 0f); lineTo(w * 0.18f, h * 0.56f); lineTo(w * 0.46f, h * 0.56f)
            lineTo(w * 0.38f, h); lineTo(w * 0.82f, h * 0.40f); lineTo(w * 0.52f, h * 0.40f); close()
        }
        drawPath(bolt, color.copy(alpha = 0.25f))
        if (frac > 0.01f) {
            clipPath(bolt) {
                val baseY = h * (1f - frac)
                val amp = if (reduce || frac >= 0.99f) 0f else h * 0.055f
                val wave = androidx.compose.ui.graphics.Path().apply {
                    moveTo(0f, h)
                    lineTo(0f, baseY)
                    val steps = 12
                    for (i in 0..steps) {
                        val x = w * (i.toFloat() / steps)
                        val y = baseY + amp * sin((i.toFloat() / steps) * (2.0 * PI) + phase).toFloat()
                        lineTo(x, y)
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(wave, color)
                if (!reduce && frac > 0.15f) {
                    val b1 = (bubbleT + 0.0f) % 1f
                    val b2 = (bubbleT + 0.37f) % 1f
                    val b3 = (bubbleT + 0.68f) % 1f
                    val span = (h - baseY).coerceAtLeast(1f)
                    drawCircle(
                        Color.White.copy(alpha = 0.45f * (1f - b1)),
                        radius = w * 0.065f,
                        center = androidx.compose.ui.geometry.Offset(w * 0.42f, h - b1 * span)
                    )
                    drawCircle(
                        Color.White.copy(alpha = 0.38f * (1f - b2)),
                        radius = w * 0.05f,
                        center = androidx.compose.ui.geometry.Offset(w * 0.56f, h - b2 * span)
                    )
                    drawCircle(
                        Color.White.copy(alpha = 0.32f * (1f - b3)),
                        radius = w * 0.045f,
                        center = androidx.compose.ui.geometry.Offset(w * 0.49f, h - b3 * span)
                    )
                }
            }
        }
    }
}

/** iPhone-style flashlight: glowing beam, arc with a sun, torch at the bottom. Drag up/down = brightness, tap torch = off. */
@Composable
private fun TorchPanel(
    level: Int,
    maxLevel: Int,
    canAdjust: Boolean,
    canTurnOff: Boolean,
    reduce: Boolean,
    onLevel: (Float) -> Unit,
    onOff: () -> Unit
) {
    var target by remember {
        mutableFloatStateOf(if (maxLevel > 1) ((level - 1f) / (maxLevel - 1f)).coerceIn(0.05f, 1f) else 0.8f)
    }
    val frac by animateFloatAsState(
        targetValue = target,
        animationSpec = LumaMotion.settledSpring(reduce),
        label = "torchFrac"
    )
    val appear = remember { androidx.compose.animation.core.Animatable(if (reduce) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(reduce) {
        if (reduce) {
            appear.snapTo(1f)
        } else if (appear.value < 1f) {
            appear.animateTo(1f, LumaMotion.springSpec(reduce = false))
        }
    }
    var heightPx by remember { mutableFloatStateOf(1f) }
    var lastSent by remember { mutableFloatStateOf(-1f) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(190.dp)
            .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(canAdjust) {
                if (canAdjust) {
                    detectVerticalDragGestures { change, dy ->
                        change.consume()
                        target = (target - dy / (heightPx * 0.6f)).coerceIn(0.03f, 1f)
                        if (kotlin.math.abs(target - lastSent) > 0.03f) {
                            lastSent = target
                            onLevel(target)
                        }
                    }
                }
            }
            .pointerInput(canTurnOff) {
                detectTapGestures { off ->
                    if (canTurnOff && off.y > heightPx * 0.62f) onOff()
                }
            }
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val ap = appear.value
            val f = frac.coerceIn(0f, 1f)
            val cx = w / 2f
            val torchTop = h - 58.dp.toPx()
            val origin = androidx.compose.ui.geometry.Offset(cx, torchTop - 4.dp.toPx())
            val beamLen = origin.y * (0.40f + 0.52f * f) * ap
            val half = w * 0.30f * (0.55f + 0.45f * f) * ap
            val topL = androidx.compose.ui.geometry.Offset(cx - half, origin.y - beamLen)
            val topR = androidx.compose.ui.geometry.Offset(cx + half, origin.y - beamLen)
            val beam = androidx.compose.ui.graphics.Path().apply {
                moveTo(origin.x, origin.y); lineTo(topL.x, topL.y); lineTo(topR.x, topR.y); close()
            }
            drawPath(
                beam,
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.10f + 0.38f * f)),
                    startY = origin.y - beamLen,
                    endY = origin.y
                )
            )
            val glowR = 30.dp.toPx() + 54.dp.toPx() * f
            drawCircle(
                brush = androidx.compose.ui.graphics.Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = (0.35f + 0.6f * f) * ap), Color.Transparent),
                    center = origin,
                    radius = glowR
                ),
                radius = glowR,
                center = origin
            )
            // soft colour fringe on the beam edges, like light through glass
            drawLine(Color(0x44FF6B6B), origin, topL, strokeWidth = 3.dp.toPx())
            drawLine(Color(0x445BB5FF), origin, topR, strokeWidth = 3.dp.toPx())
            // arc (grows with brightness) and faint dotted arc at full brightness
            val r = beamLen * 0.92f
            val rMax = origin.y * 0.92f
            drawArc(
                color = Color.White.copy(alpha = 0.25f),
                startAngle = 235f, sweepAngle = 70f, useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(origin.x - rMax, origin.y - rMax),
                size = androidx.compose.ui.geometry.Size(2 * rMax, 2 * rMax),
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 1.8.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(0.1f, 9.dp.toPx()))
                )
            )
            drawArc(
                color = Color.White.copy(alpha = 0.9f),
                startAngle = 235f, sweepAngle = 70f, useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(origin.x - r, origin.y - r),
                size = androidx.compose.ui.geometry.Size(2 * r, 2 * r),
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 2.2.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
            )
            // little sun at the end of the arc
            val sunAng = Math.toRadians(305.0)
            val sun = androidx.compose.ui.geometry.Offset(
                origin.x + (r + 14.dp.toPx()) * kotlin.math.cos(sunAng).toFloat(),
                origin.y + (r + 14.dp.toPx()) * kotlin.math.sin(sunAng).toFloat()
            )
            drawCircle(Color.White.copy(alpha = 0.8f), 2.6.dp.toPx(), sun,
                style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0)
                val c = kotlin.math.cos(a).toFloat(); val sn = kotlin.math.sin(a).toFloat()
                drawLine(
                    Color.White.copy(alpha = 0.8f),
                    androidx.compose.ui.geometry.Offset(sun.x + c * 4.4.dp.toPx(), sun.y + sn * 4.4.dp.toPx()),
                    androidx.compose.ui.geometry.Offset(sun.x + c * 6.2.dp.toPx(), sun.y + sn * 6.2.dp.toPx()),
                    strokeWidth = 1.2.dp.toPx()
                )
            }
            // the torch itself
            val tc = Color.White.copy(alpha = 0.6f + 0.4f * f)
            val head = androidx.compose.ui.graphics.Path().apply {
                moveTo(cx - 12.dp.toPx(), torchTop); lineTo(cx + 12.dp.toPx(), torchTop)
                lineTo(cx + 9.dp.toPx(), torchTop + 13.dp.toPx()); lineTo(cx - 9.dp.toPx(), torchTop + 13.dp.toPx()); close()
            }
            drawPath(head, tc)
            drawRoundRect(
                tc,
                topLeft = androidx.compose.ui.geometry.Offset(cx - 9.dp.toPx(), torchTop + 16.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(18.dp.toPx(), 38.dp.toPx()),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx())
            )
        }
    }
}



