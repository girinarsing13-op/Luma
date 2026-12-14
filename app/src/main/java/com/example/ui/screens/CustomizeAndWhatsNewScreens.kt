package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.model.ActivityKind
import com.example.model.IslandBgStyle
import com.example.model.IslandBorderStyle
import com.example.model.IslandGlowStyle
import com.example.model.LandscapeMode
import com.example.model.LyricsTransitionStyle
import com.example.model.MusicBarColor
import com.example.model.MusicBgTint
import com.example.model.MusicPlayBtnStyle
import com.example.model.MusicWaveMotion
import com.example.model.MusicWaveStyle
import com.example.model.NotifBehaviour
import com.example.model.NotifPreviewMode
import com.example.model.NovaData
import com.example.model.ReleaseNotes
import com.example.overlay.AudioWaveEngine
import com.example.state.NovaUiState
import com.example.state.NovaViewModel
import androidx.compose.foundation.layout.defaultMinSize
import com.example.ui.components.DemoPhoneCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.NovaBadge
import com.example.ui.components.NovaButton
import com.example.ui.components.NovaCard
import com.example.ui.components.NovaDivider
import com.example.ui.components.NovaHeader
import com.example.ui.components.NovaIcon
import com.example.ui.components.NovaRow
import com.example.ui.components.NovaSectionHeader
import com.example.ui.components.NovaSegmented
import com.example.ui.components.NovaSlider
import com.example.ui.components.NovaStepper
import com.example.ui.components.NovaSubHeader
import com.example.ui.components.LocalReduceMotion
import com.example.ui.components.NovaSwitch
import com.example.ui.components.NovaSwitchRow
import com.example.ui.components.WhatsNewSectionsList
import com.example.ui.components.lumaHighlightAnchor
import com.example.ui.motion.LumaMotion
import com.example.ui.motion.lumaPressDip
import com.example.ui.motion.lumaStaggerEnter
import com.example.ui.theme.InterDisplayFontFamily
import com.example.ui.theme.InterFontFamily
import com.example.overlay.PrivacyAndSystemMonitor
import com.example.ui.theme.NovaColors
import kotlin.math.abs

@Composable
fun CustomizeScreen(
    state: NovaUiState,
    vm: NovaViewModel,
    onRequestAudioPerm: () -> Unit
) {
    val context = LocalContext.current
    val s = state.settings
    val curPreviewMode = state.preview?.mode ?: "expanded"
    val curPreviewKind = state.preview?.kind ?: ActivityKind.MUSIC
    var showLyricsConsent by remember { mutableStateOf(false) }
    var showAudioDisclosure by remember { mutableStateOf(false) }

    val previewOptions = remember {
        listOf(
            ActivityKind.MUSIC to "Music",
            ActivityKind.SCORE to "Live Score",
            ActivityKind.NAV to "Navigation",
            ActivityKind.ONGOING to "Call",
            ActivityKind.NOTIF to "Message",
            ActivityKind.TIMER to "Timer",
            ActivityKind.HOTSPOT to "Hotspot",
            ActivityKind.CHARGING to "Charging",
            ActivityKind.ALARM to "Alarm",
            ActivityKind.WORKOUT to "Workout"
        )
    }

    val hasNfc = remember(context) { PrivacyAndSystemMonitor.hasNfcHardware(context) }
    val orderedItems = remember(s.activityOrder, hasNfc) {
        val visibleItems = NovaData.ACTIVITY_ITEMS.filter { hasNfc || it.actKey != "nfc" }
        val byKey = visibleItems.associateBy { it.actKey }
        buildList {
            for (k in s.activityOrder) byKey[k]?.let { add(it) }
            for (item in visibleItems) {
                if (none { it.actKey == item.actKey }) add(item)
            }
        }
    }

    val demoLyricsOpen = state.dataFor(ActivityKind.MUSIC).musicShowLyrics

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaHeader(
            title = "Customize",
            showBack = true,
            onBack = { vm.goBack() }
        )

        DemoPhoneCard(
            state = state,
            vm = vm,
            compactCustomize = true,
            includeTopStatusSpace = false
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val reduceMotion = LocalReduceMotion.current
            // Preview picker row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                previewOptions.forEach { (kind, label) ->
                    val selected = curPreviewKind == kind
                    val chipShape = RoundedCornerShape(20.dp)
                    val chipInteraction = remember { MutableInteractionSource() }
                    val chipBg by animateColorAsState(
                        targetValue = if (selected) NovaColors.AppAccent else NovaColors.Fill,
                        animationSpec = LumaMotion.micro(reduceMotion),
                        label = "customizeChipBg"
                    )
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .lumaPressDip(chipInteraction)
                            .clip(chipShape)
                            .clickable(
                                interactionSource = chipInteraction,
                                indication = LocalIndication.current
                            ) {
                                vm.setPreviewActivity(kind)
                                vm.setPreviewMode(curPreviewMode)
                            }
                            .testTag("customize_preview_${kind.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(chipShape)
                                .background(chipBg)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (selected) Color.White else NovaColors.Fg,
                                fontFamily = InterFontFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    NovaSegmented(
                        options = listOf("compact" to "Compact", "medium" to "Medium", "expanded" to "Expanded"),
                        selectedKey = if (curPreviewMode in listOf("compact", "medium", "expanded")) curPreviewMode else "expanded",
                        onSelect = { mode ->
                            vm.setPreviewActivity(curPreviewKind)
                            vm.setPreviewMode(mode)
                        },
                        compactText = true
                    )
                }
                if (curPreviewKind == ActivityKind.MUSIC) {
                    NovaButton(
                        text = if (demoLyricsOpen) "CD view" else "Lyrics",
                        iconName = "lyrics",
                        small = true,
                        primary = demoLyricsOpen,
                        onClick = { vm.togglePreviewMusicLyrics() },
                        modifier = Modifier.testTag("customize_toggle_preview_lyrics")
                    )
                }
            }

            if (curPreviewKind == ActivityKind.MUSIC) {
            // Expanded Music Player customization (every visual element editable live)
            NovaSectionHeader("Expanded music player")
            NovaCard(
                modifier = Modifier
                    .lumaStaggerEnter(0)
                    .lumaHighlightAnchor("customize_music", state.highlightAnchor)
            ) {
                NovaSlider(
                    label = "CD cover size",
                    valueText = "${s.musicCdSize} dp",
                    value = s.musicCdSize,
                    min = 84,
                    max = 156,
                    step = 2,
                    onValueChange = { v ->
                        vm.setPreviewActivity(ActivityKind.MUSIC)
                        vm.setPreviewMode("expanded")
                        vm.updateSettings { it.copy(musicCdSize = v) }
                    }
                )
                NovaDivider()
                NovaSlider(
                    label = "CD centre hole size",
                    valueText = "${s.musicCdHolePct}%",
                    value = s.musicCdHolePct,
                    min = 16,
                    max = 38,
                    step = 1,
                    onValueChange = { v ->
                        vm.setPreviewActivity(ActivityKind.MUSIC)
                        vm.setPreviewMode("expanded")
                        vm.updateSettings { it.copy(musicCdHolePct = v) }
                    }
                )
                NovaDivider()
                val cdOffXLabel = when {
                    s.musicCdOffX == 0 -> "On camera"
                    s.musicCdOffX < 0 -> "${abs(s.musicCdOffX)} dp left"
                    else -> "${s.musicCdOffX} dp right"
                }
                NovaStepper(
                    label = "CD horizontal alignment",
                    valueText = cdOffXLabel,
                    value = s.musicCdOffX,
                    min = -30,
                    max = 30,
                    onValueChange = { v ->
                        vm.setPreviewActivity(ActivityKind.MUSIC)
                        vm.setPreviewMode("expanded")
                        vm.updateSettings { it.copy(musicCdOffX = v) }
                    }
                )
                NovaDivider()
                val cdOffYLabel = when {
                    s.musicCdOffY == 0 -> "On camera"
                    s.musicCdOffY < 0 -> "${abs(s.musicCdOffY)} dp up"
                    else -> "${s.musicCdOffY} dp down"
                }
                NovaStepper(
                    label = "CD vertical alignment",
                    valueText = cdOffYLabel,
                    value = s.musicCdOffY,
                    min = -20,
                    max = 20,
                    onValueChange = { v ->
                        vm.setPreviewActivity(ActivityKind.MUSIC)
                        vm.setPreviewMode("expanded")
                        vm.updateSettings { it.copy(musicCdOffY = v) }
                    }
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "music",
                    title = "Spin CD cover while playing",
                    subtitle = "Rotates the round album cover smoothly",
                    checked = s.musicCdSpin,
                    onCheckedChange = { v ->
                        vm.setPreviewActivity(ActivityKind.MUSIC)
                        vm.setPreviewMode("expanded")
                        vm.updateSettings { it.copy(musicCdSpin = v) }
                    },
                    modifier = Modifier.testTag("customize_music_cd_spin_switch")
                )
                if (s.musicCdSpin) {
                    NovaDivider()
                    NovaSlider(
                        label = "CD spin speed",
                        valueText = "${s.musicCdSpinSec} s/turn",
                        value = s.musicCdSpinSec,
                        min = 4,
                        max = 16,
                        step = 1,
                        onValueChange = { v ->
                            vm.setPreviewActivity(ActivityKind.MUSIC)
                            vm.setPreviewMode("expanded")
                            vm.updateSettings { it.copy(musicCdSpinSec = v) }
                        }
                    )
                }
                NovaDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("Card background tint", color = NovaColors.Fg, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                    NovaSegmented(
                        options = MusicBgTint.entries.map { it.key to it.label },
                        selectedKey = s.musicBgTint.key,
                        onSelect = { k ->
                            vm.setPreviewActivity(ActivityKind.MUSIC)
                            vm.setPreviewMode("expanded")
                            vm.updateSettings { it.copy(musicBgTint = MusicBgTint.fromKey(k)) }
                        },
                        compactText = true
                    )
                }
                NovaDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("Progress bar colour", color = NovaColors.Fg, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                    NovaSegmented(
                        options = MusicBarColor.entries.map { it.key to it.label },
                        selectedKey = s.musicBarColor.key,
                        onSelect = { k ->
                            vm.setPreviewActivity(ActivityKind.MUSIC)
                            vm.setPreviewMode("expanded")
                            vm.updateSettings { it.copy(musicBarColor = MusicBarColor.fromKey(k)) }
                        },
                        compactText = true
                    )
                }
                NovaDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("Play / pause button style", color = NovaColors.Fg, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                    NovaSegmented(
                        options = MusicPlayBtnStyle.entries.map { it.key to it.label },
                        selectedKey = s.musicPlayBtnStyle.key,
                        onSelect = { k ->
                            vm.setPreviewActivity(ActivityKind.MUSIC)
                            vm.setPreviewMode("expanded")
                            vm.updateSettings { it.copy(musicPlayBtnStyle = MusicPlayBtnStyle.fromKey(k)) }
                        },
                        compactText = true
                    )
                }
                NovaDivider()
                NovaSwitchRow(
                    iconName = "heart",
                    title = "Show favourite button",
                    subtitle = "Heart button on the left of playback controls",
                    checked = s.musicShowFavorite,
                    onCheckedChange = { v ->
                        vm.setPreviewActivity(ActivityKind.MUSIC)
                        vm.setPreviewMode("expanded")
                        vm.updateSettings { it.copy(musicShowFavorite = v) }
                    },
                    modifier = Modifier.testTag("customize_music_fav_switch")
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "volume",
                    title = "Show volume button",
                    subtitle = "Speaker shortcut on the right of playback controls",
                    checked = s.musicShowVolume,
                    onCheckedChange = { v ->
                        vm.setPreviewActivity(ActivityKind.MUSIC)
                        vm.setPreviewMode("expanded")
                        vm.updateSettings { it.copy(musicShowVolume = v) }
                    },
                    modifier = Modifier.testTag("customize_music_vol_switch")
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "pulse",
                    title = "Compact pill equalizer",
                    subtitle = "Animated waveform bars beside the compact music pill",
                    checked = s.compactShowEq,
                    onCheckedChange = { v ->
                        vm.setPreviewActivity(ActivityKind.MUSIC)
                        vm.setPreviewMode("compact")
                        vm.updateSettings { it.copy(compactShowEq = v) }
                    },
                    modifier = Modifier.testTag("customize_compact_eq_switch")
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "music",
                    title = "Compact pill spinning CD",
                    subtitle = "Spins the mini cover art in compact mode",
                    checked = s.compactShowCdSpin,
                    onCheckedChange = { v ->
                        vm.setPreviewActivity(ActivityKind.MUSIC)
                        vm.setPreviewMode("compact")
                        vm.updateSettings { it.copy(compactShowCdSpin = v) }
                    },
                    modifier = Modifier.testTag("customize_compact_cd_switch")
                )
            }

            // Music progress wave customization
            NovaSectionHeader("Music progress wave")
            NovaCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Wave style",
                        color = NovaColors.Fg,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp
                    )
                    NovaSegmented(
                        options = MusicWaveStyle.entries.map { it.key to it.label },
                        selectedKey = s.musicWaveStyle.key,
                        onSelect = { k ->
                            vm.setPreviewActivity(ActivityKind.MUSIC)
                            vm.setPreviewMode("expanded")
                            vm.updateSettings { it.copy(musicWaveStyle = MusicWaveStyle.fromKey(k)) }
                        },
                        compactText = true
                    )
                }
                NovaDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Wave motion",
                        color = NovaColors.Fg,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp
                    )
                    NovaSegmented(
                        options = MusicWaveMotion.entries.map { it.key to it.label },
                        selectedKey = s.musicWaveMotion.key,
                        onSelect = { k ->
                            val picked = MusicWaveMotion.fromKey(k)
                            if (picked == MusicWaveMotion.AUDIO_REACTIVE && !AudioWaveEngine.hasRecordAudioPermission(context)) {
                                showAudioDisclosure = true
                            } else {
                                showAudioDisclosure = false
                                vm.setPreviewActivity(ActivityKind.MUSIC)
                                vm.setPreviewMode("expanded")
                                vm.updateSettings { it.copy(musicWaveMotion = picked) }
                            }
                        },
                        compactText = true
                    )
                    val motionNote = when (s.musicWaveMotion) {
                        MusicWaveMotion.SIMPLE -> "Gentle decorative animation while music plays. Never uses microphone or audio capture."
                        MusicWaveMotion.FOLLOW_LYRICS -> "Stronger while a synced lyric line is being sung, calmer during instrumental gaps."
                        MusicWaveMotion.AUDIO_REACTIVE -> "Reacts to system playback audio via Android Visualizer while music plays. Stops immediately when paused."
                    }
                    Text(
                        text = motionNote,
                        color = NovaColors.Fg3,
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 17.5.sp
                    )

                    if (showAudioDisclosure) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(NovaColors.Surface2)
                                .border(1.dp, NovaColors.Line, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Allow audio-reactive wave?",
                                color = NovaColors.Fg,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp
                            )
                            Text(
                                text = "Android requires the Microphone permission (RECORD_AUDIO) to read the device audio visualizer spectrum. LUMA only reads volume bands for the wave while music is playing—it never records, stores, or uploads audio.",
                                color = NovaColors.Fg2,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NovaButton(
                                    text = "Agree & ask Android",
                                    small = true,
                                    primary = true,
                                    onClick = {
                                        showAudioDisclosure = false
                                        onRequestAudioPerm()
                                    },
                                    modifier = Modifier.testTag("customize_audio_perm_agree")
                                )
                                NovaButton(
                                    text = "Keep simple",
                                    small = true,
                                    onClick = { showAudioDisclosure = false }
                                )
                            }
                        }
                    }
                }
            }

            NovaSectionHeader("Lyrics, motion blur & gestures")
            NovaCard {
                NovaSwitchRow(
                    iconName = "lyrics",
                    title = "Live synced lyrics (LRCLIB)",
                    subtitle = if (s.lyricsEnabled) {
                        "On · tap CD or double-tap expanded music card"
                    } else {
                        "Off · sends song title, artist, album & duration to lrclib.net when enabled"
                    },
                    checked = s.lyricsEnabled,
                    onCheckedChange = { checked ->
                        if (checked && !s.lyricsEnabled) {
                            showLyricsConsent = true
                        } else {
                            showLyricsConsent = false
                            vm.updateSettings { it.copy(lyricsEnabled = false) }
                        }
                    },
                    modifier = Modifier.testTag("customize_lyrics_switch")
                )
                if (showLyricsConsent) {
                    NovaDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 15.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Confirm LRCLIB lyrics lookup",
                            color = NovaColors.Fg,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = "When enabled, LUMA sends the playing track’s title, artist, album name, and duration to lrclib.net to look up synced or plain lyrics. Lyrics are kept in memory only and never saved to disk.",
                            color = NovaColors.Fg2,
                            fontSize = 12.sp,
                            lineHeight = 17.5.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NovaButton(
                                text = "I agree, turn on",
                                small = true,
                                primary = true,
                                onClick = {
                                    showLyricsConsent = false
                                    vm.updateSettings { it.copy(lyricsEnabled = true) }
                                    vm.showToast("LRCLIB lyrics enabled")
                                },
                                modifier = Modifier.testTag("customize_lyrics_agree")
                            )
                            NovaButton(
                                text = "Cancel",
                                small = true,
                                onClick = { showLyricsConsent = false }
                            )
                        }
                    }
                }
                NovaDivider()
                NovaSwitchRow(
                    iconName = "eye",
                    title = "Lyrics motion blur",
                    subtitle = "Depth-of-field blur on inactive lines and kinetic blur during transitions",
                    checked = s.lyricsMotionBlur,
                    onCheckedChange = { v ->
                        vm.updateSettings { it.copy(lyricsMotionBlur = v) }
                    },
                    modifier = Modifier.testTag("customize_lyrics_blur_switch")
                )
                if (s.lyricsMotionBlur) {
                    NovaDivider()
                    NovaSlider(
                        label = "Motion blur strength",
                        valueText = "${s.lyricsBlurStrength} dp",
                        value = s.lyricsBlurStrength,
                        min = 0,
                        max = 16,
                        step = 1,
                        onValueChange = { v ->
                            vm.updateSettings { it.copy(lyricsBlurStrength = v) }
                        }
                    )
                }
                NovaDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("Lyrics transition animation", color = NovaColors.Fg, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                    NovaSegmented(
                        options = LyricsTransitionStyle.entries.map { it.key to it.label },
                        selectedKey = s.lyricsTransition.key,
                        onSelect = { k ->
                            vm.updateSettings { it.copy(lyricsTransition = LyricsTransitionStyle.fromKey(k)) }
                            vm.togglePreviewMusicLyrics()
                        },
                        compactText = true
                    )
                }
                NovaDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("Lyrics text alignment", color = NovaColors.Fg, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                    NovaSegmented(
                        options = listOf("left" to "Left", "center" to "Centre"),
                        selectedKey = if (s.lyricsAlignCenter) "center" else "left",
                        onSelect = { k ->
                            vm.updateSettings { it.copy(lyricsAlignCenter = k == "center") }
                        },
                        compactText = true
                    )
                }
                NovaDivider()
                NovaSwitchRow(
                    iconName = "vibrate",
                    title = "Subtle vibration on lyric line",
                    subtitle = "Gentle pulse when the next synced lyric line starts",
                    checked = s.lyricsHaptic,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(lyricsHaptic = v) } },
                    modifier = Modifier.testTag("customize_lyrics_haptic_switch")
                )
                NovaDivider()
                NovaRow(
                    iconName = "pulse",
                    title = "Test lyric vibration",
                    subtitle = "Feel the subtle pulse used on line changes",
                    trailing = {
                        NovaButton(
                            text = "Test",
                            small = true,
                            onClick = {
                                AudioWaveEngine.triggerGentlePulse(context)
                                vm.showToast("Gentle vibration sent")
                            },
                            modifier = Modifier.testTag("customize_test_vibration")
                        )
                    }
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "chevron",
                    title = "Tap the pill to open the app",
                    subtitle = "Off: a tap expands the capsule, press and hold also expands. On: a tap opens the app",
                    checked = s.tapOpensApp,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(tapOpensApp = v) } },
                    modifier = Modifier.testTag("customize_tap_opens_app_switch")
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "lyrics",
                    title = "Double-tap expanded card for lyrics",
                    subtitle = "Double-tap again to close lyrics · pill double-tap unchanged",
                    checked = s.musicDoubleTapLyrics,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(musicDoubleTapLyrics = v) } },
                    modifier = Modifier.testTag("customize_doubletap_lyrics_switch")
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "arrowdown",
                    title = "Pull down music pill to expand",
                    subtitle = "Swipe down on the compact music pill to open the player",
                    checked = s.pullDownOpenMusic,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(pullDownOpenMusic = v) } },
                    modifier = Modifier.testTag("customize_pulldown_music_switch")
                )
            }
            } else {
                // Every other activity: its own heading plus the look options that really exist
                val kindLabel = previewOptions.firstOrNull { it.first == curPreviewKind }?.second ?: "Activity"
                NovaSectionHeader("$kindLabel look")
                Text(
                    text = "Size options below apply to every activity so they always match. Use the Compact / Medium / Expanded tabs above to see the result live.",
                    color = NovaColors.Fg3,
                    fontFamily = InterFontFamily,
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                NovaCard {
                    NovaSlider(
                        label = "Text size",
                        valueText = "${s.textK}%",
                        value = s.textK,
                        min = 70,
                        max = 140,
                        step = 5,
                        onValueChange = { v -> vm.updateSettings { it.copy(textK = v) } }
                    )
                    NovaDivider()
                    NovaSlider(
                        label = "Icon size",
                        valueText = "${s.iconK}%",
                        value = s.iconK,
                        min = 70,
                        max = 140,
                        step = 5,
                        onValueChange = { v -> vm.updateSettings { it.copy(iconK = v) } }
                    )
                }
            }

            // Global Live Capsule Surface & Layout customization (applies to EVERY activity)
            NovaSectionHeader("All-capsule surface & layout")
            NovaCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("Background style", color = NovaColors.Fg, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                    NovaSegmented(
                        options = IslandBgStyle.entries.map { it.key to it.label },
                        selectedKey = s.bg.key,
                        onSelect = { k -> vm.updateSettings { it.copy(bg = IslandBgStyle.fromKey(k)) } },
                        compactText = true
                    )
                }
                NovaDivider()
                NovaSlider(
                    label = "Surface opacity",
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
                        onSelect = { k -> vm.updateSettings { it.copy(border = IslandBorderStyle.fromKey(k)) } },
                        compactText = true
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
                        onSelect = { k -> vm.updateSettings { it.copy(islandGlow = IslandGlowStyle.fromKey(k)) } },
                        compactText = true
                    )
                }
                NovaDivider()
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
                    label = "Expanded width",
                    valueText = "${s.popupW}%",
                    value = s.popupW,
                    min = 80,
                    max = 100,
                    onValueChange = { v -> vm.updateSettings { it.copy(popupW = v) } }
                )
                NovaDivider()
                NovaSlider(
                    label = "Active pill width",
                    valueText = "${s.compactW} dp",
                    value = s.compactW,
                    min = 128,
                    max = 240,
                    onValueChange = { v -> vm.updateSettings { it.copy(compactW = v) } }
                )
                NovaDivider()
                NovaSlider(
                    label = "Extra height when open",
                    valueText = "${s.expandedPad} dp",
                    value = s.expandedPad,
                    min = 0,
                    max = 40,
                    onValueChange = { v -> vm.updateSettings { it.copy(expandedPad = v) } }
                )
                NovaDivider()
                NovaSlider(
                    label = "Inner content padding",
                    valueText = "${s.expandedInset} dp",
                    value = s.expandedInset,
                    min = 12,
                    max = 28,
                    onValueChange = { v -> vm.updateSettings { it.copy(expandedInset = v) } }
                )
                NovaDivider()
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
                    onValueChange = { v -> vm.updateSettings { it.copy(textK = v) } }
                )
            }

            // Notifications & Landscape customization
            NovaSectionHeader("Notifications & landscape")
            NovaCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("Notification style", color = NovaColors.Fg, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                    NovaSegmented(
                        options = NotifBehaviour.entries.map { it.key to it.label },
                        selectedKey = s.behaviour.key,
                        onSelect = { k ->
                            vm.setPreviewActivity(ActivityKind.NOTIF)
                            vm.updateSettings { it.copy(behaviour = NotifBehaviour.fromKey(k)) }
                        },
                        compactText = true
                    )
                }
                NovaDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("Notification preview", color = NovaColors.Fg, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                    NovaSegmented(
                        options = NotifPreviewMode.entries.map { it.key to it.label },
                        selectedKey = s.preview.key,
                        onSelect = { k ->
                            vm.setPreviewActivity(ActivityKind.NOTIF)
                            vm.setPreviewMode("expanded")
                            vm.updateSettings { it.copy(preview = NotifPreviewMode.fromKey(k)) }
                        },
                        compactText = true
                    )
                }
                NovaDivider()
                NovaSlider(
                    label = "Pop-up duration",
                    valueText = "${s.duration} s",
                    value = s.duration,
                    min = 3,
                    max = 15,
                    onValueChange = { v -> vm.updateSettings { it.copy(duration = v) } }
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "shield",
                    title = "Mask verification codes",
                    subtitle = "Hides 4+ digit OTP codes in notification previews",
                    checked = s.hideCodes,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(hideCodes = v) } }
                )
                NovaDivider()
                NovaSwitchRow(
                    iconName = "lock",
                    title = "Hide content on lock screen",
                    subtitle = "Lock screen display depends on your phone and may not be available.",
                    checked = s.lockHide,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(lockHide = v) } }
                )
                NovaDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("Landscape position", color = NovaColors.Fg, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                    NovaSegmented(
                        options = LandscapeMode.entries.map { it.key to it.label },
                        selectedKey = s.land.key,
                        onSelect = { k -> vm.updateSettings { it.copy(land = LandscapeMode.fromKey(k)) } },
                        compactText = true
                    )
                }
                NovaDivider()
                NovaSwitchRow(
                    iconName = "bell",
                    title = "Landscape alert pill",
                    subtitle = "Slim vertical pill along the camera edge in landscape",
                    checked = s.landAlerts,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(landAlerts = v) } }
                )
                NovaDivider()
                NovaStepper(
                    label = "Sideways along edge",
                    valueText = if (s.landAlong == 0) "On camera" else "${kotlin.math.abs(s.landAlong)} dp ${if (s.landAlong < 0) "up" else "down"}",
                    value = s.landAlong,
                    min = -80,
                    max = 80,
                    onValueChange = { v -> vm.updateSettings { it.copy(landAlong = v) } },
                    modifier = Modifier.testTag("customize_land_along")
                )
                NovaDivider()
                NovaStepper(
                    label = "Sideways edge distance",
                    valueText = "${s.landInset} dp",
                    value = s.landInset,
                    min = -24,
                    max = 24,
                    onValueChange = { v -> vm.updateSettings { it.copy(landInset = v) } },
                    modifier = Modifier.testTag("customize_land_inset")
                )
                NovaDivider()
                Text(
                    text = "Size is the same as portrait, turned on its side. Only the position here is separate.",
                    color = NovaColors.Fg3,
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 10.dp)
                )
            }

            // Island accent colour
            androidx.compose.runtime.SideEffect {
                NovaColors.Live = if (s.accentArgb == 0) NovaColors.DefaultLive else Color(s.accentArgb)
            }
            NovaSectionHeader("Live Capsule accent")
            Text(
                text = "Colour of live highlights: call green, charging, hotspot, done ticks—or theme every activity below.",
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            NovaCard {
                val swatches = listOf(
                    0 to NovaColors.DefaultLive,
                    0xFF6CB6FF.toInt() to Color(0xFF6CB6FF),
                    0xFFBF5AF2.toInt() to Color(0xFFBF5AF2),
                    0xFFFF6482.toInt() to Color(0xFFFF6482),
                    0xFFFF9F0A.toInt() to Color(0xFFFF9F0A),
                    0xFFFFD60A.toInt() to Color(0xFFFFD60A),
                    0xFF5AC8FA.toInt() to Color(0xFF5AC8FA),
                    0xFFFFFFFF.toInt() to Color(0xFFFFFFFF)
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    swatches.forEach { (argb, col) ->
                        val picked = s.accentArgb == argb
                        val swInteraction = remember { MutableInteractionSource() }
                        val borderCol by animateColorAsState(
                            targetValue = if (picked) NovaColors.Fg else NovaColors.Line2,
                            animationSpec = LumaMotion.micro(reduceMotion),
                            label = "swatchBorder"
                        )
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .lumaPressDip(swInteraction)
                                .clip(CircleShape)
                                .background(col)
                                .border(if (picked) 3.dp else 1.dp, borderCol, CircleShape)
                                .clickable(
                                    interactionSource = swInteraction,
                                    indication = LocalIndication.current
                                ) { vm.updateSettings { it.copy(accentArgb = argb) } }
                        )
                    }
                }
                NovaDivider()
                NovaSwitchRow(
                    iconName = "sliders",
                    title = "Apply accent to all activities",
                    subtitle = "Uses this accent for luminous borders, ambient glow, and music highlights",
                    checked = s.accentOverrideAll,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(accentOverrideAll = v) } },
                    modifier = Modifier.testTag("customize_accent_override_all")
                )
            }

            // Activity visibility and order
            NovaSectionHeader("Activity order & visibility")
            Text(
                text = "Reorder how activities appear in LUMA’s list and switch any activity on or off.",
                color = NovaColors.Fg3,
                fontFamily = InterFontFamily,
                fontSize = 12.5.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            NovaCard {
                orderedItems.forEachIndexed { idx, item ->
                    val needsNearby = item.actKey == "bluetooth"
                    val needsNotif = NovaViewModel.NOTIF_PERMISSION_ACTIVITIES.contains(item.actKey)
                    val checked = s.isActivityEnabled(item.actKey) &&
                        (!needsNearby || state.isPermGranted("nearby")) &&
                        (!needsNotif || state.isPermGranted("notif"))

                    NovaRow(
                        iconName = item.icon,
                        title = item.title,
                        subtitle = item.subtitle,
                        trailing = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val upInteraction = remember { MutableInteractionSource() }
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .lumaPressDip(upInteraction, enabled = idx > 0)
                                        .clip(CircleShape)
                                        .background(NovaColors.Surface2)
                                        .clickable(
                                            interactionSource = upInteraction,
                                            indication = LocalIndication.current,
                                            enabled = idx > 0
                                        ) { vm.moveActivityOrder(item.actKey, -1) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    NovaIcon(
                                        "arrowup",
                                        size = 15.dp,
                                        tint = if (idx > 0) NovaColors.Fg else NovaColors.Fg3.copy(alpha = 0.35f),
                                        contentDescription = "Move ${item.title} up"
                                    )
                                }
                                val downInteraction = remember { MutableInteractionSource() }
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .lumaPressDip(downInteraction, enabled = idx < orderedItems.lastIndex)
                                        .clip(CircleShape)
                                        .background(NovaColors.Surface2)
                                        .clickable(
                                            interactionSource = downInteraction,
                                            indication = LocalIndication.current,
                                            enabled = idx < orderedItems.lastIndex
                                        ) { vm.moveActivityOrder(item.actKey, 1) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    NovaIcon(
                                        "arrowdown",
                                        size = 15.dp,
                                        tint = if (idx < orderedItems.lastIndex) NovaColors.Fg else NovaColors.Fg3.copy(alpha = 0.35f),
                                        contentDescription = "Move ${item.title} down"
                                    )
                                }
                                NovaSwitch(
                                    checked = checked,
                                    onCheckedChange = { v -> vm.onToggleActivity(item.actKey, v) },
                                    label = item.title
                                )
                            }
                        }
                    )
                    if (idx < orderedItems.lastIndex) NovaDivider()
                }
            }

            NovaSectionHeader("Reset customization")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NovaButton(
                    text = "Reset music",
                    iconName = "replay",
                    onClick = { vm.resetActivityCustomization("music") },
                    modifier = Modifier.weight(1f).testTag("customize_reset_music")
                )
                NovaButton(
                    text = "Reset all",
                    iconName = "replay",
                    onClick = { vm.resetAllCustomization() },
                    modifier = Modifier.weight(1f).testTag("customize_reset_all")
                )
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
fun WhatsNewScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val releases = ReleaseNotes.ENTRIES

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaHeader("What’s new", showBack = true, onBack = { vm.goBack() })
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(screenScrollPadding(state.isLandscape)),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            releases.forEachIndexed { idx, entry ->
                NovaCard(
                    padded = true,
                    modifier = if (idx < 3) Modifier.lumaStaggerEnter(idx) else Modifier
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "LUMA ${entry.versionName}",
                                color = NovaColors.Fg,
                                fontFamily = InterDisplayFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 18.sp
                            )
                            if (entry.headline.isNotBlank()) {
                                Text(
                                    text = entry.headline,
                                    color = NovaColors.Fg2,
                                    fontFamily = InterFontFamily,
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                        NovaBadge("v${entry.versionName}", state = "ok")
                    }

                    WhatsNewSectionsList(
                        entry = entry,
                        onSelectItem = { item -> vm.openReleaseNoteItem(item) }
                    )
                }
            }
        }
    }
}
