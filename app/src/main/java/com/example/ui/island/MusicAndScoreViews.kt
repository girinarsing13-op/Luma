package com.example.ui.island

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.LyricsTransitionStyle
import com.example.model.MusicBarColor
import com.example.model.MusicPlayBtnStyle
import com.example.model.MusicWaveMotion
import com.example.model.MusicWaveStyle
import com.example.model.NovaData
import com.example.model.NovaSettings
import com.example.overlay.AudioWaveEngine
import com.example.overlay.LyricLine
import com.example.overlay.LyricsRepository
import com.example.overlay.LyricsUiState
import com.example.overlay.OverlayStabilityGeometry
import com.example.state.ActivityData
import com.example.ui.components.NovaIcon
import com.example.ui.motion.LumaMotion
import com.example.ui.motion.lumaMotionBlur
import com.example.ui.motion.lumaPressDip
import com.example.ui.theme.NovaColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private val DEMO_SYNCED_LYRICS = listOf(
    LyricLine(0f, "Soft city lights across the rain"),
    LyricLine(8f, "Moving quiet through the midnight lane"),
    LyricLine(16f, "Every echo fades into the hum"),
    LyricLine(24f, "Waiting for the morning sun to come"),
    LyricLine(34f, "Hold the rhythm as the skyline glows"),
    LyricLine(44f, "Drifting farther than the river flows"),
    LyricLine(54f, "Every shadow turns to amber gold"),
    LyricLine(66f, "Stories written in the night unfold")
)

/**
 * Computes the animated bottom background colour for the expanded Music card
 * so ExpandedIslandContent can paint a seamless black-to-art-colour vertical gradient.
 */
@Composable
internal fun rememberMusicCardBgColor(d: ActivityData, isRealOverlay: Boolean, reduceMotion: Boolean = false): Color {
    val targetBg = if (isRealOverlay) {
        d.realTrackBgArgb?.let { Color(it.toInt()) }
            ?: d.realTrackAccentArgb?.let { Color(it.toInt()).copy(alpha = 0.28f) }
            ?: Color(0xFF141820)
    } else {
        val track = NovaData.TRACKS[d.trackIndex % NovaData.TRACKS.size]
        Color(
            red = track.hue.red * 0.28f,
            green = track.hue.green * 0.28f,
            blue = track.hue.blue * 0.28f,
            alpha = 1f
        )
    }
    val animated by animateColorAsState(
        targetValue = targetBg,
        animationSpec = LumaMotion.slow(reduceMotion),
        label = "music_bg_color"
    )
    return animated
}

@Composable
internal fun ExpandedMusicCard(
    d: ActivityData,
    s: NovaSettings,
    ik: Float,
    tk: Float,
    fullControls: Boolean,
    isRealOverlay: Boolean,
    onAction: (String, String) -> Unit,
    onSeekMusic: (Float) -> Unit,
    clearTopDp: Dp = 0.dp,
    camCenterYDp: Dp? = null,
    camOffsetXDp: Dp = 0.dp
) {
    ExpandedMusicCardBody(
        d = d,
        s = s,
        ik = ik,
        tk = tk,
        fullControls = fullControls,
        isRealOverlay = isRealOverlay,
        onAction = onAction,
        onSeekMusic = onSeekMusic,
        showLyrics = d.musicShowLyrics,
        clearTopDp = clearTopDp,
        camCenterYDp = camCenterYDp,
        camOffsetXDp = camOffsetXDp
    )
}

@Composable
private fun ExpandedMusicCardBody(
    d: ActivityData,
    s: NovaSettings,
    ik: Float,
    tk: Float,
    fullControls: Boolean,
    isRealOverlay: Boolean,
    onAction: (String, String) -> Unit,
    onSeekMusic: (Float) -> Unit,
    showLyrics: Boolean,
    clearTopDp: Dp,
    camCenterYDp: Dp?,
    camOffsetXDp: Dp
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val demoTrack = NovaData.TRACKS[d.trackIndex % NovaData.TRACKS.size]
    val targetAccent = when {
        s.accentOverrideAll -> NovaColors.Live
        isRealOverlay -> d.realTrackAccentArgb?.let { Color(it.toInt()) } ?: NovaColors.Link
        else -> demoTrack.hue
    }
    val accent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = LumaMotion.slow(s.reduce),
        label = "music_accent"
    )
    val barColor = when (s.musicBarColor) {
        MusicBarColor.WHITE -> Color.White
        MusicBarColor.ALBUM -> accent
        MusicBarColor.ACCENT -> NovaColors.Live
    }

    val title = if (isRealOverlay) d.realTrackTitle.orEmpty() else demoTrack.title
    val artist = if (isRealOverlay) d.realTrackArtist.orEmpty() else demoTrack.artist
    val duration = if (isRealOverlay) d.realTrackDurationSec else demoTrack.len
    val pos = if (duration > 0f) d.pos.coerceIn(0f, duration) else d.pos.coerceAtLeast(0f)
    val canSeek = !isRealOverlay || (d.realCanSeek && duration > 0f)
    val canFavorite = s.musicShowFavorite && (!isRealOverlay || d.realCanFavorite)
    val isFavorited = if (isRealOverlay) d.realIsFavorited else d.musicLikedDemo
    val canPrev = !isRealOverlay || d.realCanPrev
    val canPlay = !isRealOverlay || d.realCanPlayPause
    val canNext = !isRealOverlay || d.realCanNext

    val lyricsState by LyricsRepository.state.collectAsState()
    val audioBands by AudioWaveEngine.bands.collectAsState()

    val isSinging = remember(lyricsState, pos, isRealOverlay, d.playing) {
        if (!d.playing) false
        else if (isRealOverlay) LyricsRepository.isSingingAt(pos)
        else {
            val looped = pos % 76f
            val idx = LyricsRepository.activeLineIndex(DEMO_SYNCED_LYRICS, looped)
            idx >= 0 && (looped - DEMO_SYNCED_LYRICS[idx].timeSec) < 6.2f
        }
    }

    // Customizable CD spin animation — read strictly inside graphicsLayer draw phase (zero layout recomposition)
    // and stopped completely when paused, spin disabled, or Reduce Motion on (Rule 8).
    val cdSpinning = d.playing && s.musicCdSpin && !s.reduce
    val spinDurationMs = (s.musicCdSpinSec.coerceIn(4, 16) * 1000)
    val cdTurnState: State<Float> = if (cdSpinning) {
        rememberInfiniteTransition(label = "cd").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = LumaMotion.loopLinear(spinDurationMs),
            label = "cdTurn"
        )
    } else {
        remember { mutableStateOf(0f) }
    }

    // Spring / glide transition honoring user's Lyrics Transition Style + Animation Speed via LumaMotion
    val speedMul = (s.speed / 100f).coerceIn(0.5f, 2.0f)
    val bounceMul = (s.intensity / 100f).coerceIn(0f, 1.5f)
    val useSnap = s.reduce || s.lyricsTransition == LyricsTransitionStyle.SNAP
    val useSpringBlur = !useSnap && s.lyricsTransition == LyricsTransitionStyle.SPRING_BLUR

    val dpSpec = when {
        useSnap -> LumaMotion.instant<Dp>()
        useSpringBlur -> LumaMotion.lyricsSpring<Dp>(speedMul, bounceMul, s.reduce)
        else -> LumaMotion.lyricsTween<Dp>(speedMul, s.reduce)
    }
    val floatSpec = when {
        useSnap -> LumaMotion.instant<Float>()
        useSpringBlur -> LumaMotion.lyricsSpring<Float>(speedMul, bounceMul, s.reduce)
        else -> LumaMotion.lyricsTween<Float>(speedMul, s.reduce)
    }

    // Round CD flush with the top edge (its hole sits on the camera).
    // User fine-tune offset (musicCdOffY) still shifts it freely if desired.
    val bigCd = (s.musicCdSize.toFloat() * ik).coerceIn(72f, 180f).dp
    val baseCamY = camCenterYDp ?: (clearTopDp - 8.dp).coerceAtLeast(14.dp)
    val camY = (baseCamY + s.musicCdOffY.dp).coerceAtLeast(4.dp)
    val smallCd = (s.musicCdSize.toFloat() * 0.54f * ik).coerceIn(48f, 82f).dp
    val holeFrac = (s.musicCdHolePct / 100f).coerceIn(0.16f, 0.38f)
    val lyrZoneH = (140f + s.expandedPad * 0.6f).dp
    val normalZoneH = maxOf(76.dp, camY + bigCd / 2f + 6.dp) + (s.expandedPad * 0.25f).dp

    val zoneH by animateDpAsState(if (showLyrics) lyrZoneH else normalZoneH, dpSpec, label = "zoneH")
    val cdSz by animateDpAsState(if (showLyrics) smallCd else bigCd, dpSpec, label = "cdSz")
    val lyrAnim by animateFloatAsState(
        targetValue = if (showLyrics) 1f else 0f,
        animationSpec = floatSpec,
        label = "lyrAnim"
    )
    // Clamped 0..1 progress and mid-flight kinetic velocity bell curve (peaks at 1.0 mid-transition)
    val lyrP = lyrAnim.coerceIn(0f, 1f)
    val midVel = (4f * lyrP * (1f - lyrP)).coerceIn(0f, 1f)
    val blurMax = if (s.lyricsMotionBlur && !useSnap) s.lyricsBlurStrength.toFloat().coerceIn(0f, 16f) else 0f

    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(zoneH)
            .clipToBounds()
    ) {
        val rawCamX = (maxWidth / 2f) + camOffsetXDp + s.musicCdOffX.dp
        val minCdCenterX = bigCd * 0.32f
        val maxCdCenterX = (maxWidth - bigCd * 0.32f).coerceAtLeast(minCdCenterX)
        val camCenterX = rawCamX.coerceIn(minCdCenterX, maxCdCenterX)
        val cdIsLeftSide = camCenterX < maxWidth * 0.38f

        val targetCdX = if (showLyrics) maxWidth - smallCd else camCenterX - bigCd / 2f
        val targetCdY = if (showLyrics) (lyrZoneH - smallCd) / 2f else camY - bigCd / 2f
        val cdX by animateDpAsState(targetCdX, dpSpec, label = "cdX")
        val cdY by animateDpAsState(targetCdY, dpSpec, label = "cdY")

        // Outgoing Title & Artist — slides, scales, and blurs smoothly out as lyrics arrive
        if (lyrP < 0.99f) {
            val availTitleW = if (cdIsLeftSide) {
                (maxWidth - (camCenterX + bigCd / 2f) - 8.dp).coerceAtLeast(60.dp)
            } else {
                (camCenterX - bigCd / 2f - 8.dp).coerceAtLeast(60.dp)
            }
            val titleAlpha = (1f - lyrP * 1.35f).coerceIn(0f, 1f)
            val titleBlur = if (useSpringBlur) lyrP * blurMax else lyrP * blurMax * 0.6f
            val titleMarquee = if (s.reduce) Modifier else Modifier.basicMarquee(
                iterations = Int.MAX_VALUE,
                initialDelayMillis = 1800,
                repeatDelayMillis = 1800,
                velocity = 32.dp
            )
            Column(
                modifier = Modifier
                    .align(if (cdIsLeftSide) Alignment.BottomEnd else Alignment.BottomStart)
                    .padding(bottom = 2.dp)
                    .width(availTitleW)
                    .graphicsLayer {
                        alpha = titleAlpha
                        val sc = 1f - 0.10f * lyrP
                        scaleX = sc
                        scaleY = sc
                        translationX = (if (cdIsLeftSide) 24.dp else (-24).dp).toPx() * lyrP
                        translationY = 10.dp.toPx() * lyrP
                    }
                    .lumaMotionBlur(titleBlur),
                horizontalAlignment = if (cdIsLeftSide) Alignment.End else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title.ifBlank { "Music" },
                    color = Color.White,
                    fontSize = (19f * tk).sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.25).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (cdIsLeftSide) TextAlign.End else TextAlign.Start,
                    modifier = titleMarquee
                )
                if (artist.isNotBlank()) {
                    Text(
                        text = artist,
                        color = Color(0xFF9E9EA4),
                        fontSize = (13.5f * tk).sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = if (cdIsLeftSide) TextAlign.End else TextAlign.Start
                    )
                }
            }
        }

        // Incoming Synced Lyrics — de-blurs into razor focus while gliding upward with spring momentum
        if (lyrP > 0.01f) {
            val lyrAlpha = ((lyrP - 0.08f) / 0.92f).coerceIn(0f, 1f)
            val lyrEntryBlur = if (useSpringBlur) (1f - lyrP) * blurMax else (1f - lyrP) * blurMax * 0.55f
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width((maxWidth - smallCd - 14.dp).coerceAtLeast(96.dp))
                    .fillMaxHeight()
                    .graphicsLayer {
                        alpha = lyrAlpha
                        val sc = 0.90f + 0.10f * lyrP
                        scaleX = sc
                        scaleY = sc
                        translationY = (1f - lyrP) * 24.dp.toPx()
                        translationX = (1f - lyrP) * 10.dp.toPx()
                    }
                    .lumaMotionBlur(lyrEntryBlur)
            ) {
                MusicLyricsLines(
                    posSec = pos,
                    playing = d.playing,
                    s = s,
                    tk = tk,
                    isRealOverlay = isRealOverlay,
                    lyricsState = lyricsState,
                    onSeekToSec = if (canSeek && duration > 0f) { sec ->
                        onSeekMusic((sec / duration).coerceIn(0f, 1f))
                    } else null
                )
            }
        }

        // Perfectly circular CD disc measured with exact fixed square constraints (Rule 12: stays round while spinning)
        val cdFlightBlur = if (useSpringBlur) midVel * (blurMax * 0.42f) else 0f
        val cdFlightScale = if (useSpringBlur) 1f + 0.07f * midVel else 1f
        val cdArcY = if (useSpringBlur) (midVel * 10f).dp else 0.dp
        val cdBurstRot = if (useSpringBlur) lyrP * 110f else if (!useSnap) lyrP * 45f else 0f
        val cdInteraction = remember { MutableInteractionSource() }

        Box(
            modifier = Modifier
                .offset(x = cdX, y = cdY + cdArcY)
                .requiredSize(cdSz)
                .lumaPressDip(cdInteraction)
                .graphicsLayer {
                    scaleX = cdFlightScale
                    scaleY = cdFlightScale
                }
                .lumaMotionBlur(cdFlightBlur)
                .testTag("music_cd_disc")
                .clip(CircleShape)
                .semantics {
                    role = Role.Button
                    contentDescription = if (!isRealOverlay || s.lyricsEnabled) {
                        if (showLyrics) "Hide lyrics" else "Show synced lyrics"
                    } else {
                        "Open music app"
                    }
                }
                .clickable(
                    interactionSource = cdInteraction,
                    indication = null
                ) {
                    if (!isRealOverlay || s.lyricsEnabled) {
                        onAction("togglelyrics", "")
                    } else {
                        onAction("openapp", "")
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            // Rotating album art layer — reads cdTurnState.value strictly in graphicsLayer draw phase
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationZ = cdTurnState.value + cdBurstRot
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isRealOverlay) {
                    RealArtworkTile(d.realTrackArt ?: d.realAppIcon, cdSz, cdSz / 2f, fallbackIcon = "music")
                } else {
                    AlbumArt(d.trackIndex, cdSz, cdSz / 2f)
                }
            }
            // Subtle vinyl specular sheen & edge vignette
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                drawCircle(
                    brush = Brush.radialGradient(
                        0.55f to Color.Transparent,
                        0.88f to Color.Black.copy(alpha = 0.22f),
                        1.0f to Color.Black.copy(alpha = 0.52f),
                        center = Offset(r, r),
                        radius = r
                    ),
                    radius = r
                )
                drawCircle(
                    brush = Brush.linearGradient(
                        0f to Color.White.copy(alpha = 0.11f),
                        0.45f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.18f),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height)
                    ),
                    radius = r
                )
            }
            // Thin glass outer rim
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            )
            // Pure black center spindle hole framing the punch-hole camera
            Box(
                modifier = Modifier
                    .size(cdSz * holeFrac)
                    .clip(CircleShape)
                    .background(Color.Black)
                    .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
            )
        }
    }

    // Inline progress row: fixed height + tabular min-width time texts + draw-phase smooth wave (Glitch A fix)
    if (duration > 0f) {
        val frac = (pos / duration).coerceIn(0f, 1f)
        val progressRowH = OverlayStabilityGeometry.expandedMusicProgressRowHeightDp(tk, density.fontScale).dp
        var scrubW by remember { mutableFloatStateOf(1f) }
        val seekMod = if (canSeek) {
            Modifier
                .pointerInput(duration) {
                    detectTapGestures { offset -> onSeekMusic((offset.x / scrubW).coerceIn(0f, 1f)) }
                }
                .pointerInput(duration) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        onSeekMusic((change.position.x / scrubW).coerceIn(0f, 1f))
                    }
                }
        } else Modifier

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = (8f + s.expandedPad * 0.2f).dp)
                .height(progressRowH),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = NovaData.formatMmSs(pos),
                color = Color(0xFF8E8E93),
                fontSize = (12.5f * tk).sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Start,
                style = TextStyle(fontFeatureSettings = "tnum"),
                modifier = Modifier
                    .widthIn(min = (44f * tk).dp)
                    .testTag("music_elapsed_time")
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(26.dp)
                    .testTag("music_seek_bar")
                    .onSizeChanged { scrubW = it.width.toFloat().coerceAtLeast(1f) }
                    .then(seekMod),
                contentAlignment = Alignment.Center
            ) {
                InlineMusicProgressBar(
                    fraction = frac,
                    barColor = barColor,
                    playing = d.playing && !s.reduce,
                    reduceMotion = s.reduce,
                    style = s.musicWaveStyle,
                    motion = s.musicWaveMotion,
                    isSinging = isSinging,
                    audioBands = audioBands,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Text(
                text = "-${NovaData.formatMmSs((duration - pos).coerceAtLeast(0f))}",
                color = Color(0xFF8E8E93),
                fontSize = (12.5f * tk).sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.End,
                style = TextStyle(fontFeatureSettings = "tnum"),
                modifier = Modifier
                    .widthIn(min = (48f * tk).dp)
                    .testTag("music_remaining_time")
            )
        }
    }

    // Controls row: fixed height so control icons NEVER jump or clip during playback ticks (Glitch A fix)
    if (fullControls && (canPrev || canPlay || canNext)) {
        val controlsRowH = OverlayStabilityGeometry.expandedMusicControlsRowHeightDp(ik).dp
        val playPillColor = when (s.musicPlayBtnStyle) {
            MusicPlayBtnStyle.CLEAN -> Color.Transparent
            MusicPlayBtnStyle.CIRCLE -> Color.White.copy(alpha = 0.14f)
            MusicPlayBtnStyle.ACCENT -> barColor.copy(alpha = if (barColor == Color.White) 0.94f else 0.90f)
        }
        val playIconTint = when (s.musicPlayBtnStyle) {
            MusicPlayBtnStyle.ACCENT -> if (barColor == Color.White) Color.Black else Color.White
            else -> Color.White
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = (4f + s.expandedPad * 0.2f).dp)
                .height(controlsRowH),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (canFavorite) {
                IslandIconBtn(
                    icon = if (isFavorited) "heartfill" else "heart",
                    contentDescription = if (isFavorited) "Remove from favourites" else "Add to favourites",
                    iconSize = (23f * ik).dp,
                    tint = if (isFavorited) Color(0xFFFF375F) else Color.White,
                    modifier = Modifier.testTag("music_like_btn")
                ) { onAction("like", "") }
            }
            if (canPrev) {
                IslandIconBtn(
                    icon = "prev",
                    contentDescription = "Previous track",
                    iconSize = (26f * ik).dp,
                    tint = Color.White,
                    modifier = Modifier.testTag("music_prev_btn")
                ) { onAction("prev", "") }
            }
            if (canPlay) {
                if (s.musicPlayBtnStyle == MusicPlayBtnStyle.CLEAN) {
                    IslandIconBtn(
                        icon = if (d.playing) "pause" else "play",
                        contentDescription = if (d.playing) "Pause" else "Play",
                        iconSize = (32f * ik).dp,
                        tint = Color.White,
                        modifier = Modifier.testTag("music_play_pause_btn")
                    ) { onAction("play", "") }
                } else {
                    val playInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size((48f * ik).dp)
                            .lumaPressDip(playInteraction, squashButton = true)
                            .testTag("music_play_pause_btn")
                            .clip(CircleShape)
                            .background(playPillColor)
                            .semantics {
                                role = Role.Button
                                contentDescription = if (d.playing) "Pause" else "Play"
                            }
                            .clickable(
                                interactionSource = playInteraction,
                                indication = null
                            ) { onAction("play", "") },
                        contentAlignment = Alignment.Center
                    ) {
                        NovaIcon(
                            name = if (d.playing) "pause" else "play",
                            size = (24f * ik).dp,
                            tint = playIconTint,
                            contentDescription = null
                        )
                    }
                }
            }
            if (canNext) {
                IslandIconBtn(
                    icon = "next",
                    contentDescription = "Next track",
                    iconSize = (26f * ik).dp,
                    tint = Color.White,
                    modifier = Modifier.testTag("music_next_btn")
                ) { onAction("next", "") }
            }
            if (s.musicShowVolume) {
                IslandIconBtn(
                    icon = "volume",
                    contentDescription = "Volume",
                    iconSize = (23f * ik).dp,
                    tint = Color.White,
                    modifier = Modifier.testTag("music_volume_btn")
                ) { onAction("volume", "") }
            }
        }
    }

    // Optional light haptic when synced lyric line changes in background/player if enabled
    if (s.lyricsHaptic && s.lyricsEnabled && d.playing && !s.reduce && lyricsState is LyricsUiState.Synced) {
        val synced = lyricsState as LyricsUiState.Synced
        val activeIdx = LyricsRepository.activeLineIndex(synced.lines, pos)
        var lastPulsed by remember(synced.trackKey) { mutableIntStateOf(activeIdx) }
        LaunchedEffect(activeIdx) {
            if (activeIdx >= 0 && activeIdx != lastPulsed) {
                lastPulsed = activeIdx
                AudioWaveEngine.triggerGentlePulse(ctx)
            }
        }
    }
}

@Composable
private fun InlineMusicProgressBar(
    fraction: Float,
    barColor: Color,
    playing: Boolean,
    reduceMotion: Boolean,
    style: MusicWaveStyle,
    motion: MusicWaveMotion,
    isSinging: Boolean,
    audioBands: FloatArray,
    modifier: Modifier = Modifier
) {
    // Glitch A fix: smooth 1000 ms linear progress Animatable read strictly inside Canvas draw phase
    val clampedTarget = fraction.coerceIn(0f, 1f)
    val smoothFraction = remember { Animatable(clampedTarget) }
    LaunchedEffect(clampedTarget, playing, reduceMotion) {
        val cur = smoothFraction.value
        val jump = abs(clampedTarget - cur)
        if (reduceMotion || !playing || clampedTarget < cur || jump > 0.08f) {
            smoothFraction.snapTo(clampedTarget)
        } else if (jump > 0.0005f) {
            smoothFraction.animateTo(
                targetValue = clampedTarget,
                animationSpec = LumaMotion.progressLinear(LumaMotion.PROGRESS_TICK_MS, reduce = false)
            )
        }
    }

    // Glitch A + Rule 8: phase State read strictly in Canvas draw phase (zero recomposition); stopped when paused/reduce
    val animateWave = playing && !reduceMotion && (style == MusicWaveStyle.SMOOTH || style == MusicWaveStyle.BARS || style == MusicWaveStyle.DOTS)
    val phaseState: State<Float> = if (animateWave) {
        rememberInfiniteTransition(label = "inline_music_wave").animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = LumaMotion.loopLinear(LumaMotion.LOOP_WAVE_INLINE_MS),
            label = "phase"
        )
    } else {
        remember { mutableStateOf(0f) }
    }

    val energy = when {
        !playing -> 0.18f
        motion == MusicWaveMotion.FOLLOW_LYRICS -> if (isSinging) 1.0f else 0.25f
        motion == MusicWaveMotion.AUDIO_REACTIVE -> {
            val avg = if (audioBands.isNotEmpty()) audioBands.average().toFloat() else 0.25f
            (avg * 1.4f).coerceIn(0.22f, 1.15f)
        }
        else -> 0.85f
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val cy = size.height / 2f
        val drawFrac = smoothFraction.value.coerceIn(0f, 1f)
        val phase = phaseState.value
        val playedW = (w * drawFrac).coerceIn(0f, w)
        val trackColor = Color(0xFF3A3A3C)

        when (style) {
            MusicWaveStyle.LINE -> {
                val trackH = 5.5.dp.toPx()
                val r = trackH / 2f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(0f, cy - r),
                    size = Size(w, trackH),
                    cornerRadius = CornerRadius(r, r)
                )
                if (playedW > 0.5f) {
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(0f, cy - r),
                        size = Size(playedW.coerceAtLeast(trackH), trackH),
                        cornerRadius = CornerRadius(r, r)
                    )
                }
            }
            MusicWaveStyle.OFF -> {
                val trackH = 2.5.dp.toPx()
                val r = trackH / 2f
                drawRoundRect(
                    color = trackColor.copy(alpha = 0.75f),
                    topLeft = Offset(0f, cy - r),
                    size = Size(w, trackH),
                    cornerRadius = CornerRadius(r, r)
                )
                if (playedW > 0.5f) {
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(0f, cy - r),
                        size = Size(playedW.coerceAtLeast(trackH), trackH),
                        cornerRadius = CornerRadius(r, r)
                    )
                }
            }
            MusicWaveStyle.SMOOTH -> {
                // Unplayed flat track from playedW..w
                val trackH = 3.5.dp.toPx()
                val r = trackH / 2f
                if (playedW < w - 1f) {
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(playedW, cy - r),
                        size = Size((w - playedW).coerceAtLeast(0f), trackH),
                        cornerRadius = CornerRadius(r, r)
                    )
                }
                // Animated smooth squiggly wave along 0..playedW
                if (playedW > 2f) {
                    val path = Path()
                    val step = 2.5.dp.toPx()
                    val amp = (5.2.dp.toPx() * energy).coerceIn(1.2.dp.toPx(), 6.8.dp.toPx())
                    var x = 0f
                    var first = true
                    while (x <= playedW) {
                        val edgeTaper = sin((x / playedW.coerceAtLeast(1f)) * PI).toFloat().coerceIn(0f, 1f)
                        val wave = sin(x * 0.14f - phase * 1.4f)
                        val y = cy + wave * amp * (0.25f + 0.75f * edgeTaper)
                        if (first) {
                            path.moveTo(x, y)
                            first = false
                        } else {
                            path.lineTo(x, y)
                        }
                        x += step
                    }
                    drawPath(
                        path = path,
                        color = barColor,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
            MusicWaveStyle.BARS -> {
                val trackH = 3.dp.toPx()
                val r = trackH / 2f
                if (playedW < w - 1f) {
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(playedW, cy - r),
                        size = Size((w - playedW).coerceAtLeast(0f), trackH),
                        cornerRadius = CornerRadius(r, r)
                    )
                }
                val spacing = 5.5.dp.toPx()
                val barW = 2.6.dp.toPx()
                var x = 1.dp.toPx()
                var idx = 0
                while (x <= playedW - barW) {
                    val factor = if (motion == MusicWaveMotion.AUDIO_REACTIVE && audioBands.isNotEmpty()) {
                        audioBands[idx % audioBands.size]
                    } else {
                        (sin(idx * 0.85f - phase * 1.3f) * 0.5f + 0.5f)
                    }
                    val barH = (4.dp.toPx() + 11.dp.toPx() * energy * factor).coerceIn(3.5.dp.toPx(), 16.dp.toPx())
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(x, cy - barH / 2f),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                    x += spacing
                    idx++
                }
            }
            MusicWaveStyle.DOTS -> {
                val trackH = 3.dp.toPx()
                val r = trackH / 2f
                if (playedW < w - 1f) {
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(playedW, cy - r),
                        size = Size((w - playedW).coerceAtLeast(0f), trackH),
                        cornerRadius = CornerRadius(r, r)
                    )
                }
                val spacing = 7.dp.toPx()
                val dotR = 2.2.dp.toPx()
                var x = dotR + 1.dp.toPx()
                var idx = 0
                while (x <= playedW - dotR) {
                    val bounce = if (motion == MusicWaveMotion.AUDIO_REACTIVE && audioBands.isNotEmpty()) {
                        audioBands[idx % audioBands.size]
                    } else {
                        sin(idx * 0.75f - phase * 1.3f)
                    }
                    val dy = bounce * 4.8.dp.toPx() * energy
                    drawCircle(
                        color = barColor,
                        radius = dotR,
                        center = Offset(x, cy + dy)
                    )
                    x += spacing
                    idx++
                }
            }
        }
    }
}

@Composable
private fun MarqueeSoftEdgeText(
    text: String,
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight,
    color: Color,
    reduceMotion: Boolean
) {
    val marqueeMod = if (reduceMotion) {
        Modifier
    } else {
        Modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fadePx = 14.dp.toPx().coerceAtMost(size.width * 0.18f)
                if (fadePx > 1f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent,
                            (fadePx / size.width).coerceIn(0.01f, 0.25f) to Color.Black,
                            (1f - (fadePx / size.width).coerceIn(0.01f, 0.25f)) to Color.Black,
                            1f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
            .basicMarquee(
                iterations = Int.MAX_VALUE,
                initialDelayMillis = 1500,
                repeatDelayMillis = 1500,
                velocity = 34.dp
            )
    }
    Text(
        text = text,
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        maxLines = 1,
        overflow = if (reduceMotion) TextOverflow.Ellipsis else TextOverflow.Clip,
        modifier = Modifier
            .fillMaxWidth()
            .then(marqueeMod)
    )
}

@Composable
private fun AudioReactiveMiniEq(bands: FloatArray, color: Color) {
    Row(
        modifier = Modifier.height(18.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val count = minOf(6, bands.size)
        for (i in 0 until count) {
            val frac = bands[i].coerceIn(0.18f, 1f)
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height((4f + frac * 14f).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
    }
}

@Composable
internal fun MusicProgressWave(
    fraction: Float,
    accent: Color,
    playing: Boolean,
    style: MusicWaveStyle,
    motion: MusicWaveMotion,
    isSinging: Boolean,
    audioBands: FloatArray,
    modifier: Modifier = Modifier
) {
    val clampedTarget = fraction.coerceIn(0f, 1f)
    val smoothFraction = remember { Animatable(clampedTarget) }
    LaunchedEffect(clampedTarget, playing) {
        val cur = smoothFraction.value
        val jump = abs(clampedTarget - cur)
        if (!playing || clampedTarget < cur || jump > 0.08f) {
            smoothFraction.snapTo(clampedTarget)
        } else if (jump > 0.0005f) {
            smoothFraction.animateTo(
                targetValue = clampedTarget,
                animationSpec = LumaMotion.progressLinear(LumaMotion.PROGRESS_TICK_MS, reduce = false)
            )
        }
    }

    val phaseState: State<Float> = if (playing && style != MusicWaveStyle.OFF && style != MusicWaveStyle.LINE) {
        rememberInfiniteTransition(label = "music_wave_phase").animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = LumaMotion.loopLinear(LumaMotion.LOOP_WAVE_EXPANDED_MS),
            label = "phase"
        )
    } else {
        remember { mutableStateOf(0f) }
    }

    val energy = when {
        !playing -> 0f
        motion == MusicWaveMotion.FOLLOW_LYRICS -> if (isSinging) 1.0f else 0.24f
        motion == MusicWaveMotion.AUDIO_REACTIVE -> {
            val avg = if (audioBands.isNotEmpty()) audioBands.average().toFloat() else 0.2f
            (avg * 1.35f).coerceIn(0.20f, 1.15f)
        }
        else -> 0.78f
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val trackY = h - 6.dp.toPx()
        val trackH = 4.dp.toPx()
        val thumbR = 5.dp.toPx()
        val phase = phaseState.value
        val playedW = (w * smoothFraction.value.coerceIn(0f, 1f)).coerceIn(0f, w)

        // Base unplayed track
        drawRoundRect(
            color = Color.White.copy(alpha = 0.18f),
            topLeft = Offset(0f, trackY - trackH / 2f),
            size = Size(w, trackH),
            cornerRadius = CornerRadius(trackH, trackH)
        )

        // Played progress bar in accent colour
        if (playedW > 0.5f) {
            drawRoundRect(
                color = accent,
                topLeft = Offset(0f, trackY - trackH / 2f),
                size = Size(playedW, trackH),
                cornerRadius = CornerRadius(trackH, trackH)
            )
        }

        // Soft moving wave above the played portion
        if (playedW > 6.dp.toPx() && style != MusicWaveStyle.OFF && style != MusicWaveStyle.LINE) {
            val waveBaseY = trackY - 7.dp.toPx()
            val maxAmp = (6.5.dp.toPx() * energy).coerceAtLeast(if (playing) 1.2.dp.toPx() else 0.6.dp.toPx())

            when (style) {
                MusicWaveStyle.SMOOTH -> {
                    val path = Path()
                    val step = 3.dp.toPx()
                    var x = 0f
                    var first = true
                    while (x <= playedW) {
                        val edgeTaper = sin((x / playedW.coerceAtLeast(1f)) * PI).toFloat().coerceIn(0f, 1f)
                        val wave = sin(x * 0.09f - phase) * 0.65f + sin(x * 0.17f + phase * 1.4f) * 0.35f
                        val y = waveBaseY - (wave * 0.5f + 0.5f) * maxAmp * edgeTaper
                        if (first) {
                            path.moveTo(x, y)
                            first = false
                        } else {
                            path.lineTo(x, y)
                        }
                        x += step
                    }
                    drawPath(
                        path = path,
                        color = accent.copy(alpha = if (playing) 0.85f else 0.35f),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                MusicWaveStyle.BARS -> {
                    val spacing = 5.5.dp.toPx()
                    val barW = 2.4.dp.toPx()
                    var x = 2.dp.toPx()
                    var idx = 0
                    while (x < playedW - 4.dp.toPx()) {
                        val bandFactor = if (motion == MusicWaveMotion.AUDIO_REACTIVE && audioBands.isNotEmpty()) {
                            audioBands[idx % audioBands.size]
                        } else {
                            (sin(idx * 0.75f - phase) * 0.5f + 0.5f)
                        }
                        val barH = (2.dp.toPx() + maxAmp * 1.4f * bandFactor).coerceAtMost(12.dp.toPx())
                        drawRoundRect(
                            color = accent.copy(alpha = if (playing) 0.82f else 0.35f),
                            topLeft = Offset(x, trackY - 4.dp.toPx() - barH),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(barW, barW)
                        )
                        x += spacing
                        idx++
                    }
                }

                MusicWaveStyle.DOTS -> {
                    val spacing = 7.dp.toPx()
                    val dotR = 1.8.dp.toPx()
                    var x = 3.dp.toPx()
                    var idx = 0
                    while (x < playedW - 4.dp.toPx()) {
                        val bounce = if (motion == MusicWaveMotion.AUDIO_REACTIVE && audioBands.isNotEmpty()) {
                            audioBands[idx % audioBands.size]
                        } else {
                            (sin(idx * 0.65f - phase) * 0.5f + 0.5f)
                        }
                        val cy = waveBaseY - bounce * maxAmp
                        drawCircle(
                            color = accent.copy(alpha = if (playing) 0.88f else 0.38f),
                            radius = dotR,
                            center = Offset(x, cy)
                        )
                        x += spacing
                        idx++
                    }
                }

                else -> Unit
            }
        }

        // Round thumb
        val thumbX = playedW.coerceIn(thumbR, (w - thumbR).coerceAtLeast(thumbR))
        drawCircle(
            color = accent,
            radius = thumbR,
            center = Offset(thumbX, trackY)
        )
        drawCircle(
            color = Color.White,
            radius = thumbR * 0.45f,
            center = Offset(thumbX, trackY)
        )
    }
}

@Composable
private fun SyncedLyricsList(
    lines: List<LyricLine>,
    trackKey: String,
    posSec: Float,
    playing: Boolean,
    s: NovaSettings,
    tk: Float,
    onSeekToSec: ((Float) -> Unit)? = null
) {
    val ctx = LocalContext.current
    val activeIdx = LyricsRepository.activeLineIndex(lines, posSec)
    val listState = rememberLazyListState()
    var lastPulsed by remember(trackKey) { mutableIntStateOf(activeIdx) }
    val scrollBlurBurst = remember(trackKey) { Animatable(0f) }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0) {
            if (activeIdx != lastPulsed) {
                if (s.lyricsMotionBlur && !s.reduce) {
                    scrollBlurBurst.snapTo(1f)
                }
                if (s.lyricsHaptic && playing && !s.reduce) {
                    AudioWaveEngine.triggerGentlePulse(ctx)
                }
                lastPulsed = activeIdx
            }
            listState.animateScrollToItem((activeIdx - 1).coerceAtLeast(0))
            if (s.lyricsMotionBlur && !s.reduce && scrollBlurBurst.value > 0.01f) {
                scrollBlurBurst.animateTo(0f, LumaMotion.base(s.reduce))
            }
        }
    }

    val blurStrength = if (s.lyricsMotionBlur && !s.reduce) s.lyricsBlurStrength.toFloat().coerceIn(0f, 16f) else 0f
    val align = if (s.lyricsAlignCenter) TextAlign.Center else TextAlign.Start
    val pivotX = if (s.lyricsAlignCenter) 0.5f else 0f

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                // Soft vertical fade mask so lyrics melt smoothly at top & bottom edges
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.15f to Color.Black,
                        0.85f to Color.Black,
                        1f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        itemsIndexed(lines, key = { idx, line -> "${idx}_${line.timeSec}" }) { idx, line ->
            val isActive = idx == activeIdx
            val dist = if (activeIdx >= 0) kotlin.math.abs(idx - activeIdx).coerceAtMost(3) else 1
            val targetAlpha = when {
                isActive -> 1f
                dist == 1 -> 0.52f
                dist == 2 -> 0.30f
                else -> 0.18f
            }
            val targetBlur = when {
                blurStrength <= 0.1f -> 0f
                isActive -> scrollBlurBurst.value * (blurStrength * 0.18f)
                dist == 1 -> blurStrength * 0.24f + scrollBlurBurst.value * (blurStrength * 0.28f)
                else -> blurStrength * 0.52f + scrollBlurBurst.value * (blurStrength * 0.32f)
            }
            val alphaAnim by animateFloatAsState(
                targetValue = targetAlpha,
                animationSpec = if (s.reduce) LumaMotion.reduceFade() else LumaMotion.settledSpring(s.reduce),
                label = "lyricAlpha"
            )
            val scaleAnim by animateFloatAsState(
                targetValue = if (isActive) 1.06f else (0.98f - dist * 0.02f).coerceAtLeast(0.90f),
                animationSpec = LumaMotion.springSpec(s.reduce),
                label = "lyricScale"
            )
            val blurAnim by animateFloatAsState(
                targetValue = targetBlur,
                animationSpec = LumaMotion.base(s.reduce),
                label = "lyricBlur"
            )
            val liftAnim by animateFloatAsState(
                targetValue = if (isActive) -1.5f else 0f,
                animationSpec = LumaMotion.springSpec(s.reduce),
                label = "lyricLift"
            )
            Text(
                text = line.text.ifBlank { "♪" },
                color = Color.White.copy(alpha = alphaAnim),
                fontSize = (if (isActive) 16f else 14.5f).let { (it * tk).sp },
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                lineHeight = (21.5f * tk).sp,
                textAlign = align,
                modifier = Modifier
                    .fillMaxWidth()
                    .animateItem(
                        fadeInSpec = LumaMotion.itemFadeInSpec(s.reduce),
                        placementSpec = LumaMotion.itemPlacementSpec(s.reduce),
                        fadeOutSpec = LumaMotion.itemFadeOutSpec(s.reduce)
                    )
                    .clip(RoundedCornerShape(8.dp))
                    .then(
                        if (onSeekToSec != null) {
                            Modifier.clickable { onSeekToSec(line.timeSec) }
                        } else Modifier
                    )
                    .padding(horizontal = 4.dp, vertical = 1.dp)
                    .graphicsLayer {
                        scaleX = scaleAnim
                        scaleY = scaleAnim
                        translationY = liftAnim.dp.toPx()
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(pivotX, 0.5f)
                    }
                    .lumaMotionBlur(blurAnim)
            )
        }
    }
}

@Composable
private fun MusicLyricsLines(
    posSec: Float,
    playing: Boolean,
    s: NovaSettings,
    tk: Float,
    isRealOverlay: Boolean,
    lyricsState: LyricsUiState,
    onSeekToSec: ((Float) -> Unit)? = null
) {
    if (!isRealOverlay) {
        val loopedPos = posSec % 76f
        SyncedLyricsList(
            lines = DEMO_SYNCED_LYRICS,
            trackKey = "demo_lyrics",
            posSec = loopedPos,
            playing = playing,
            s = s,
            tk = tk,
            onSeekToSec = onSeekToSec
        )
    } else {
        when (lyricsState) {
            is LyricsUiState.Disabled -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    NovaIcon("lyrics", size = 24.dp, tint = Color.White.copy(alpha = 0.45f))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Live lyrics are turned off",
                        color = Color.White,
                        fontSize = (14f * tk).sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Enable Lyrics in LUMA → Customize to fetch synced lyrics from lrclib.net.",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = (12f * tk).sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
            is LyricsUiState.Idle, is LyricsUiState.Loading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Looking up lyrics on LRCLIB…",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = (13.5f * tk).sp
                    )
                }
            }
            is LyricsUiState.NotFound -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No lyrics found",
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = (14f * tk).sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            is LyricsUiState.Error -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No lyrics found (${lyricsState.message})",
                        color = Color.White.copy(alpha = 0.58f),
                        fontSize = (12.5f * tk).sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
            is LyricsUiState.Plain -> {
                val align = if (s.lyricsAlignCenter) TextAlign.Center else TextAlign.Start
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.14f to Color.Black,
                                    0.86f to Color.Black,
                                    1f to Color.Transparent
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        }
                ) {
                    itemsIndexed(lyricsState.lines) { _, line ->
                        Text(
                            text = line,
                            color = Color.White.copy(alpha = 0.86f),
                            fontSize = (14f * tk).sp,
                            lineHeight = (20f * tk).sp,
                            textAlign = align,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            is LyricsUiState.Synced -> {
                SyncedLyricsList(
                    lines = lyricsState.lines,
                    trackKey = lyricsState.trackKey,
                    posSec = posSec,
                    playing = playing,
                    s = s,
                    tk = tk,
                    onSeekToSec = onSeekToSec
                )
            }
        }
    }
}

/* ==================== LIVE SCORES (REAL + DEMO) ==================== */

private fun scoreEventBgColor(word: String): Color = when {
    word.contains("SIX", ignoreCase = true) -> Color(0xFF7B2CBF)
    word.contains("WICKET", ignoreCase = true) -> Color(0xFFD92D20)
    word.contains("WIN", ignoreCase = true) -> Color(0xFF15803D)
    else -> Color(0xFF0E9F6E) // GOAL!
}

@Composable
internal fun CompactLiveScoreRow(
    d: ActivityData,
    s: NovaSettings,
    h: Dp,
    padH: Dp,
    camGap: Dp,
    tk: Float,
    isRealOverlay: Boolean
) {
    if (isRealOverlay) {
        val eventWord = d.realScoreEventWord
        if (!eventWord.isNullOrBlank()) {
            val badgeCol = scoreEventBgColor(eventWord)
            CompactSplitRow(
                h = h,
                padH = padH,
                cameraGap = camGap,
                left = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        NovaIcon("trophy", size = (s.height * 0.46f).dp, tint = badgeCol)
                        Text(
                            text = eventWord,
                            color = badgeCol,
                            fontSize = (s.height * 0.34f * tk).sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                },
                right = {
                    Text(
                        text = d.realScoreEventDetail ?: d.realScoreTeamA.orEmpty(),
                        color = Color.White,
                        fontSize = (s.height * 0.30f * tk).sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
            return
        }

        val leftScore = listOfNotNull(
            d.realScoreTeamA?.take(6)?.takeIf { it.isNotBlank() },
            d.realScoreValA?.takeIf { it.isNotBlank() }
        ).joinToString(" ").ifBlank { "LIVE" }
        val rightKeyLine = d.realScoreStatus?.takeIf { it.isNotBlank() }
            ?: d.realScorePeriod?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(
                d.realScoreTeamB?.take(6)?.takeIf { it.isNotBlank() },
                d.realScoreValB?.takeIf { it.isNotBlank() }
            ).joinToString(" ")

        CompactSplitRow(
            h = h,
            padH = padH,
            cameraGap = camGap,
            left = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    val bmp = d.realScoreLogo ?: d.realAppIcon
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = d.realScoreTeamA ?: "Live score",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size((s.height * 0.56f).dp).clip(CircleShape)
                        )
                    } else {
                        NovaIcon("ball", size = (s.height * 0.46f).dp, tint = NovaColors.Live)
                    }
                    RollingDigitsText(
                        text = leftScore,
                        color = Color.White,
                        fontSize = (s.height * 0.34f * tk).sp,
                        fontWeight = FontWeight.SemiBold,
                        reduceMotion = s.reduce
                    )
                }
            },
            right = {
                if (rightKeyLine.isNotBlank()) {
                    Text(
                        text = rightKeyLine,
                        color = NovaColors.Live,
                        fontSize = (s.height * 0.30f * tk).sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        )
    } else {
        if (d.goal) {
            CompactSplitRow(
                h = h,
                padH = padH,
                cameraGap = camGap,
                left = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        NovaIcon("trophy", size = (s.height * 0.46f).dp, tint = NovaColors.Live)
                        Text("GOAL!", color = NovaColors.Live, fontSize = (s.height * 0.34f * tk).sp, fontWeight = FontWeight.ExtraBold)
                    }
                },
                right = {
                    Text(NovaData.TEAMS[0].name, color = Color.White, fontSize = (s.height * 0.32f * tk).sp, fontWeight = FontWeight.SemiBold)
                }
            )
        } else {
            CompactSplitRow(
                h = h,
                padH = padH,
                cameraGap = camGap,
                left = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TeamCrest(NovaData.TEAMS[0], (s.height * 0.54f).dp)
                        RollingDigitsText(
                            text = "${d.scoreA}–${d.scoreB}",
                            color = Color.White,
                            fontSize = (s.height * 0.38f * tk).sp,
                            fontWeight = FontWeight.SemiBold,
                            reduceMotion = s.reduce
                        )
                    }
                },
                right = {
                    Text(
                        text = "${d.matchMin}′ Live",
                        color = NovaColors.Live,
                        fontSize = (s.height * 0.32f * tk).sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            )
        }
    }
}

@Composable
internal fun MediumLiveScoreRow(
    d: ActivityData,
    s: NovaSettings,
    ik: Float,
    tk: Float,
    isRealOverlay: Boolean
) {
    val activeEvent = if (isRealOverlay) d.realScoreEventWord else if (d.goal) "GOAL!" else null
    if (!activeEvent.isNullOrBlank()) {
        val bg = scoreEventBgColor(activeEvent)
        val detail = if (isRealOverlay) {
            d.realScoreEventDetail ?: listOfNotNull(d.realScoreTeamA, d.realScoreValA).joinToString(" ")
        } else {
            "${NovaData.TEAMS[0].name} ${d.scoreA} : ${d.scoreB} ${NovaData.TEAMS[1].name} · ${d.matchMin}′"
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(bg)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size((38f * ik).dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                NovaIcon("trophy", size = (20f * ik).dp, tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeEvent,
                    color = Color.White,
                    fontSize = (16f * tk).sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
                if (detail.isNotBlank()) {
                    Text(
                        text = detail,
                        color = Color.White.copy(alpha = 0.90f),
                        fontSize = (12.5f * tk).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        return
    }

    if (isRealOverlay) {
        val title = buildString {
            append(d.realScoreTeamA.orEmpty())
            if (!d.realScoreValA.isNullOrBlank()) append(" ${d.realScoreValA}")
            if (!d.realScoreTeamB.isNullOrBlank()) {
                append(" · ${d.realScoreTeamB}")
                if (!d.realScoreValB.isNullOrBlank()) append(" ${d.realScoreValB}")
            }
        }.ifBlank { d.realAppName ?: "Live score" }
        val sub = d.realScoreStatus?.takeIf { it.isNotBlank() }
            ?: d.realScorePeriod?.takeIf { it.isNotBlank() }
            ?: d.realScoreCompetition.orEmpty()
        MediumRow(
            lead = {
                val bmp = d.realScoreLogo ?: d.realAppIcon
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = d.realAppName ?: "Score",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size((40f * ik).dp).clip(CircleShape)
                    )
                } else {
                    Box(Modifier.size((40f * ik).dp).clip(CircleShape).background(NovaColors.Live.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                        NovaIcon("ball", size = (20f * ik).dp, tint = NovaColors.Live)
                    }
                }
            },
            title = title,
            sub = sub,
            subColor = NovaColors.Live,
            tk = tk,
            tail = {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(NovaColors.Live.copy(alpha = 0.20f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("LIVE", color = NovaColors.Live, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    } else {
        MediumRow(
            lead = { TeamCrest(NovaData.TEAMS[0], (40f * ik).dp) },
            title = "${NovaData.TEAMS[0].name} ${d.scoreA} : ${d.scoreB} ${NovaData.TEAMS[1].name}",
            sub = "${d.matchMin}′ · Live",
            subColor = NovaColors.Live,
            tk = tk,
            tail = { TeamCrest(NovaData.TEAMS[1], (40f * ik).dp) }
        )
    }
}

@Composable
internal fun ExpandedLiveScoreCard(
    d: ActivityData,
    s: NovaSettings,
    ik: Float,
    tk: Float,
    isRealOverlay: Boolean,
    onAction: (String, String) -> Unit
) {
    // Full-colour event card for 3 seconds on real SIX/WICKET/GOAL/WIN (or demo goal)
    val eventWord = if (isRealOverlay) d.realScoreEventWord else if (d.goal) "GOAL!" else null
    if (!eventWord.isNullOrBlank()) {
        val bg = scoreEventBgColor(eventWord)
        val detail = if (isRealOverlay) {
            d.realScoreEventDetail ?: listOfNotNull(d.realScoreTeamA, d.realScoreValA).joinToString(" ")
        } else {
            "${NovaData.TEAMS[0].name} ${d.scoreA} : ${d.scoreB} ${NovaData.TEAMS[1].name}"
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(bg)
                .padding(horizontal = 18.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size((46f * ik).dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                NovaIcon("trophy", size = (24f * ik).dp, tint = Color.White)
            }
            Text(
                text = eventWord,
                color = Color.White,
                fontSize = (26f * tk).sp,
                fontWeight = FontWeight.ExtraBold
            )
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = (13.5f * tk).sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        return
    }

    if (isRealOverlay) {
        val isCricket = d.realScoreSport == "cricket"
        // Header: competition / match name + Live badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                val bmp = d.realScoreLogo ?: d.realAppIcon
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = d.realAppName ?: "Sports app",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(18.dp).clip(CircleShape)
                    )
                }
                Text(
                    text = d.realScoreCompetition?.takeIf { it.isNotBlank() } ?: d.realAppName ?: "Live match",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = (12f * tk).sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!d.realScorePeriod.isNullOrBlank()) {
                    Text(
                        text = d.realScorePeriod,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = (11.5f * tk).sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(NovaColors.Live.copy(alpha = 0.22f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text("LIVE", color = NovaColors.Live, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (isCricket) {
            // Cricket layout: both teams with large scores and overs when provided
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = d.realScoreTeamA.orEmpty(),
                        color = Color.White,
                        fontSize = (16f * tk).sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!d.realScoreValA.isNullOrBlank()) {
                        RollingDigitsText(
                            text = d.realScoreValA,
                            color = Color.White,
                            fontSize = (26f * tk).sp,
                            fontWeight = FontWeight.Bold,
                            reduceMotion = s.reduce
                        )
                    }
                }
                if (!d.realScoreTeamB.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = d.realScoreTeamB,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = (15f * tk).sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (!d.realScoreValB.isNullOrBlank()) {
                            RollingDigitsText(
                                text = d.realScoreValB,
                                color = Color.White.copy(alpha = 0.86f),
                                fontSize = (22f * tk).sp,
                                fontWeight = FontWeight.SemiBold,
                                reduceMotion = s.reduce
                            )
                        }
                    }
                }
            }
        } else {
            // Football / general layout: two teams + large center score
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = d.realScoreTeamA.orEmpty(),
                    color = Color.White,
                    fontSize = (14.5f * tk).sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    RollingDigitsText(
                        text = d.realScoreValA.orEmpty(),
                        color = Color.White,
                        fontSize = (32f * tk).sp,
                        fontWeight = FontWeight.Bold,
                        reduceMotion = s.reduce
                    )
                    if (!d.realScoreValB.isNullOrBlank()) {
                        Text(" : ", color = Color.White.copy(alpha = 0.42f), fontSize = (28f * tk).sp, fontWeight = FontWeight.SemiBold)
                        RollingDigitsText(
                            text = d.realScoreValB,
                            color = Color.White,
                            fontSize = (32f * tk).sp,
                            fontWeight = FontWeight.Bold,
                            reduceMotion = s.reduce
                        )
                    }
                }
                Text(
                    text = d.realScoreTeamB.orEmpty(),
                    color = Color.White,
                    fontSize = (14.5f * tk).sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (!d.realScoreStatus.isNullOrBlank()) {
            Text(
                text = d.realScoreStatus,
                color = NovaColors.Live,
                fontSize = (12.5f * tk).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!d.realScoreScorers.isNullOrBlank()) {
            Text(
                text = d.realScoreScorers,
                color = Color.White.copy(alpha = 0.62f),
                fontSize = (11.5f * tk).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (d.hasContentIntent) {
                IslandPillBtn("Open", modifier = Modifier.weight(1f)) { onAction("openapp", "") }
            }
            IslandPillBtn("Stop following", modifier = Modifier.weight(1f)) { onAction("unfollow", "") }
        }
    } else {
        // Demo match card
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Premier Match · Sample", color = Color.White.copy(alpha = 0.6f), fontSize = (11.5f * tk).sp)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(NovaColors.Live.copy(alpha = 0.22f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text("LIVE", color = NovaColors.Live, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.width(84.dp)) {
                TeamCrest(NovaData.TEAMS[0], (46f * ik).dp)
                Text(NovaData.TEAMS[0].name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = (13f * tk).sp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RollingDigitsText("${d.scoreA}", Color.White, (38f * tk).sp, FontWeight.SemiBold, s.reduce)
                    Text(" : ", color = Color.White.copy(alpha = 0.4f), fontSize = (36f * tk).sp, fontWeight = FontWeight.SemiBold)
                    RollingDigitsText("${d.scoreB}", Color.White, (38f * tk).sp, FontWeight.SemiBold, s.reduce)
                }
                Text("${d.matchMin}′", color = NovaColors.Live, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.width(84.dp)) {
                TeamCrest(NovaData.TEAMS[1], (46f * ik).dp)
                Text(NovaData.TEAMS[1].name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = (13f * tk).sp)
            }
        }
        IslandPillBtn("Stop following", modifier = Modifier.fillMaxWidth()) { onAction("unfollow", "") }
    }
}
