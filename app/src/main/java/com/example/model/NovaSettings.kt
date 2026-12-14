package com.example.model

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.novaDataStore: DataStore<Preferences> by preferencesDataStore(name = "nova_island_settings")

enum class CameraPosition(val key: String, val label: String) {
    LEFT("left", "Left"),
    CENTER("center", "Centre"),
    RIGHT("right", "Right");

    companion object {
        fun fromKey(k: String?) = entries.find { it.key == k } ?: CENTER
    }
}

enum class IslandBgStyle(val key: String, val label: String) {
    OBSIDIAN("obsidian", "Obsidian"),
    GRAPHITE("graphite", "Graphite"),
    GLASS("glass", "Glass");

    companion object {
        fun fromKey(k: String?) = entries.find { it.key == k } ?: OBSIDIAN
    }
}

enum class IslandBorderStyle(val key: String, val label: String) {
    NONE("none", "None"),
    HAIRLINE("hairline", "Hairline"),
    LUMINOUS("luminous", "Luminous");

    companion object {
        fun fromKey(k: String?) = entries.find { it.key == k } ?: NONE
    }
}

enum class MotionPreset(
    val key: String,
    val title: String,
    val note: String,
    val response: Float,
    val damping: Float
) {
    IPHONE("iphone", "iPhone", "Critically damped, lively on flicks", 0.35f, 1.0f),
    FLUID("fluid", "Fluid", "Soft, gentle settle", 0.40f, 0.90f),
    CALM("calm", "Calm", "No overshoot at all", 0.44f, 1.0f),
    SNAPPY("snappy", "Snappy", "Quick and precise", 0.30f, 1.0f),
    ELASTIC("elastic", "Elastic", "Livelier, still tidy", 0.44f, 0.72f),
    JELLY("jelly", "Jelly", "Bouncy, rubbery, jiggly", 0.52f, 0.58f);

    companion object {
        fun fromKey(k: String?) = entries.find { it.key == k } ?: IPHONE
    }
}

enum class LandscapeMode(val key: String, val label: String) {
    CAMERA("camera", "At camera"),
    TOP("top", "At top"),
    HIDE("hide", "Hide");

    companion object {
        fun fromKey(k: String?) = entries.find { it.key == k } ?: CAMERA
    }
}

enum class NotifPreviewMode(val key: String, val label: String) {
    FULL("full", "Full"),
    SENDER("sender", "Sender only"),
    HIDDEN("hidden", "Hidden");

    companion object {
        fun fromKey(k: String?) = entries.find { it.key == k } ?: FULL
    }
}

enum class NotifBehaviour(val key: String, val label: String) {
    BANNER("banner", "Banner"),
    COMPACT("compact", "Compact"),
    SILENT("silent", "Silent");

    companion object {
        fun fromKey(k: String?) = entries.find { it.key == k } ?: COMPACT
    }
}

enum class MusicWaveStyle(val key: String, val label: String) {
    LINE("line", "Line"),
    SMOOTH("smooth", "Smooth"),
    BARS("bars", "Bars"),
    DOTS("dots", "Dots"),
    OFF("off", "Off");

    companion object {
        fun fromKey(k: String?) = entries.find { it.key == k } ?: LINE
    }
}

enum class MusicWaveMotion(val key: String, val label: String) {
    SIMPLE("simple", "Simple animation"),
    FOLLOW_LYRICS("lyrics", "Follow lyrics"),
    AUDIO_REACTIVE("audio", "Audio-reactive");

    companion object {
        fun fromKey(k: String?) = entries.find { it.key == k } ?: SIMPLE
    }
}

enum class MusicBgTint(val key: String, val label: String) {
    PURE("pure", "Pure"),
    SUBTLE("subtle", "Subtle"),
    VIVID("vivid", "Vivid");

    companion object {
        fun fromKey(k: String?) = entries.find { it.key == k } ?: PURE
    }
}

enum class MusicBarColor(val key: String, val label: String) {
    WHITE("white", "White"),
    ALBUM("album", "Album"),
    ACCENT("accent", "Accent");

    companion object {
        fun fromKey(k: String?) = entries.find { it.key == k } ?: WHITE
    }
}

enum class MusicPlayBtnStyle(val key: String, val label: String) {
    CLEAN("clean", "Clean"),
    CIRCLE("circle", "Circle"),
    ACCENT("accent", "Accent");

    companion object {
        fun fromKey(k: String?) = entries.find { it.key == k } ?: CLEAN
    }
}

enum class LyricsTransitionStyle(val key: String, val label: String) {
    SPRING_BLUR("spring_blur", "Spring Blur"),
    FLUID_GLIDE("fluid_glide", "Fluid Glide"),
    SNAP("snap", "Snap");

    companion object {
        fun fromKey(k: String?) = entries.find { it.key == k } ?: SPRING_BLUR
    }
}

enum class IslandGlowStyle(val key: String, val label: String) {
    NONE("none", "None"),
    SUBTLE("subtle", "Subtle"),
    VIVID("vivid", "Vivid");

    companion object {
        fun fromKey(k: String?) = entries.find { it.key == k } ?: NONE
    }
}

data class SpringParams(val response: Float, val damping: Float)

data class NovaSettings(
    val enabled: Boolean = true,
    val onboarded: Boolean = false,
    val storySeen: Boolean = false,
    val lastSeenVersionCode: Int = -1,
    // Appearance & position
    val idleW: Int = 112,
    val height: Int = 36,
    val compactW: Int = 156,
    val popupW: Int = 100,
    val expandedPad: Int = 0,
    val offX: Int = 0,
    val offY: Int = 8,
    val cam: CameraPosition = CameraPosition.CENTER,
    val reflow: Boolean = true,
    val radius: Int = 24,
    val bg: IslandBgStyle = IslandBgStyle.OBSIDIAN,
    val opacity: Int = 100,
    val border: IslandBorderStyle = IslandBorderStyle.NONE,
    val iconK: Int = 100,
    val textK: Int = 100,
    // Motion
    val style: MotionPreset = MotionPreset.IPHONE,
    val speed: Int = 100,
    val intensity: Int = 100,
    val liquid: Boolean = true,
    val blur: Boolean = true,
    val reduce: Boolean = false,
    val hapticsEnabled: Boolean = true,
    // Behaviour
    val autoExpand: Boolean = true,
    val autoCollapse: Int = 7,
    val showIdle: Boolean = true,
    val dnd: Boolean = false,
    val bootStart: Boolean = true,
    val sampleTag: Boolean = true,
    // Activities
    val act: Map<String, Boolean> = DEFAULT_ACTIVITY_TOGGLES,
    val maxLive: Int = 3,
    // Landscape
    val land: LandscapeMode = LandscapeMode.CAMERA,
    val landAlerts: Boolean = true,
    // Notifications
    val preview: NotifPreviewMode = NotifPreviewMode.FULL,
    val duration: Int = 5,
    val behaviour: NotifBehaviour = NotifBehaviour.COMPACT,
    val hideCodes: Boolean = true,
    val lockHide: Boolean = true,
    val onlyIslandPopups: Boolean = false,
    val hideCallPopup: Boolean = false,
    val apps: Map<String, Boolean> = DEFAULT_APP_TOGGLES,
    val allowedPackages: Set<String> = emptySet(),
    val deliveryDisabledPackages: Set<String> = emptySet(),
    val deliveryAddedPackages: Set<String> = emptySet(),
    val deliveryIgnoredPackages: Set<String> = emptySet(),
    // Music, Lyrics, Waves, Gestures, Customization & Updates
    val musicWaveStyle: MusicWaveStyle = MusicWaveStyle.LINE,
    val musicWaveMotion: MusicWaveMotion = MusicWaveMotion.SIMPLE,
    val musicCdSize: Int = 118,
    val musicCdHolePct: Int = 27,
    val musicCdOffX: Int = 0,
    val musicCdOffY: Int = 0,
    val musicCdSpin: Boolean = true,
    val musicCdSpinSec: Int = 9,
    val musicBgTint: MusicBgTint = MusicBgTint.PURE,
    val musicBarColor: MusicBarColor = MusicBarColor.WHITE,
    val musicPlayBtnStyle: MusicPlayBtnStyle = MusicPlayBtnStyle.CLEAN,
    val musicShowFavorite: Boolean = true,
    val musicShowVolume: Boolean = true,
    val compactShowEq: Boolean = true,
    val compactShowCdSpin: Boolean = true,
    val lyricsEnabled: Boolean = false,
    val lyricsMotionBlur: Boolean = true,
    val lyricsBlurStrength: Int = 8,
    val lyricsTransition: LyricsTransitionStyle = LyricsTransitionStyle.SPRING_BLUR,
    val lyricsAlignCenter: Boolean = false,
    val lyricsHaptic: Boolean = false,
    val musicDoubleTapLyrics: Boolean = true,
    val pullDownOpenMusic: Boolean = true,
    val tapOpensApp: Boolean = false,
    val expandedInset: Int = 20,
    val islandGlow: IslandGlowStyle = IslandGlowStyle.NONE,
    val accentArgb: Int = 0,
    val accentOverrideAll: Boolean = false,
    // Separate landscape (sideways) placement so portrait settings never move it
    val landAlong: Int = 0,
    val landInset: Int = 0,
    val landLength: Int = 140,
    val activityOrder: List<String> = emptyList(),
    val githubRepo: String = ""
) {
    fun springParams(closing: Boolean = false, isFlick: Boolean = false): SpringParams {
        val m = style
        var z = 1f - (1f - m.damping) * (intensity / 100f)
        if (isFlick && intensity > 0) {
            // Lively bounce only from gesture velocity / flicks (damping ~0.80)
            z = minOf(z, 1f - 0.20f * (intensity / 100f).coerceIn(0f, 1.2f))
        }
        if (closing && !isFlick) z += 0.06f
        val resp = (m.response / (speed / 100f)).coerceIn(0.18f, 0.65f)
        return SpringParams(
            response = resp,
            damping = z.coerceIn(0.55f, 1.0f)
        )
    }

    fun isActivityEnabled(actKey: String): Boolean = act[actKey] ?: true
    fun isAppAllowed(appId: String): Boolean = apps[appId] ?: false
    fun isPackageAllowed(packageName: String): Boolean = allowedPackages.contains(packageName)
    fun isDeliveryAppDisabled(packageName: String): Boolean = deliveryDisabledPackages.contains(packageName)
    fun isDeliveryAppAdded(packageName: String): Boolean = deliveryAddedPackages.contains(packageName)
    fun isDeliveryAppIgnored(packageName: String): Boolean = deliveryIgnoredPackages.contains(packageName)
}

val DEFAULT_ACTIVITY_TOGGLES: Map<String, Boolean> = linkedMapOf(
    "notifications" to true,
    "music" to true,
    "incoming" to true,
    "ongoing" to true,
    "battery" to true,
    "charging" to true,
    "timer" to true,
    "stopwatch" to true,
    "bluetooth" to true,
    "headphones" to true,
    "screenrec" to true,
    "voicerec" to true,
    "videocall" to true,
    "delivery" to true,
    "navigation" to true,
    "missed" to true,
    "sound" to true,
    "unlock" to true,
    "alarm" to true,
    "workout" to true,
    "download" to true,
    "sports" to true,
    "weather" to true,
    "hotspot" to true,
    "network" to true,
    "camera" to true,
    "mic" to true,
    "flash" to true,
    "airplane" to true,
    "wifi" to true,
    "nfc" to true,
    "focus" to true,
    "ride" to true,
    "flight" to true,
    "transit" to true,
    "earbuds" to true,
    "transfer" to true,
    "casting" to true,
    "car" to true,
    "watch" to true
)

val DEFAULT_APP_TOGGLES: Map<String, Boolean> = linkedMapOf(
    "pigeon" to true,
    "mail" to true,
    "cal" to true,
    "courier" to true,
    "huddle" to true,
    "bank" to false,
    "photos" to true,
    "news" to false,
    "fit" to true,
    "home" to true,
    "shop" to false,
    "weather" to true
)

class NovaSettingsRepository(private val dataStore: DataStore<Preferences>) {
    private object Keys {
        val enabled = booleanPreferencesKey("enabled")
        val onboarded = booleanPreferencesKey("onboarded")
        val storySeen = booleanPreferencesKey("story_seen")
        val lastSeenVersionCode = intPreferencesKey("last_seen_version_code")
        val idleW = intPreferencesKey("idleW")
        val height = intPreferencesKey("height")
        val compactW = intPreferencesKey("compactW")
        val popupW = intPreferencesKey("popupW")
        val expandedPad = intPreferencesKey("expandedPad")
        val offX = intPreferencesKey("offX")
        val offY = intPreferencesKey("offY")
        val cam = stringPreferencesKey("cam")
        val reflow = booleanPreferencesKey("reflow")
        val radius = intPreferencesKey("radius")
        val bg = stringPreferencesKey("bg")
        val opacity = intPreferencesKey("opacity")
        val border = stringPreferencesKey("border")
        val iconK = intPreferencesKey("iconK")
        val textK = intPreferencesKey("textK")
        val style = stringPreferencesKey("style")
        val speed = intPreferencesKey("speed")
        val intensity = intPreferencesKey("intensity")
        val liquid = booleanPreferencesKey("liquid")
        val blur = booleanPreferencesKey("blur")
        val reduce = booleanPreferencesKey("reduce")
        val hapticsEnabled = booleanPreferencesKey("haptics_enabled")
        val autoExpand = booleanPreferencesKey("autoExpand")
        val autoCollapse = intPreferencesKey("autoCollapse")
        val showIdle = booleanPreferencesKey("showIdle")
        val dnd = booleanPreferencesKey("dnd")
        val bootStart = booleanPreferencesKey("bootStart")
        val sampleTag = booleanPreferencesKey("sampleTag")
        val maxLive = intPreferencesKey("maxLive")
        val land = stringPreferencesKey("land")
        val landAlerts = booleanPreferencesKey("landAlerts")
        val preview = stringPreferencesKey("preview")
        val duration = intPreferencesKey("duration")
        val behaviour = stringPreferencesKey("behaviour")
        val defaultsV2 = booleanPreferencesKey("defaults_v2_applied")
        val hideCodes = booleanPreferencesKey("hideCodes")
        val lockHide = booleanPreferencesKey("lockHide")
        val onlyIslandPopups = booleanPreferencesKey("onlyIslandPopups")
        val hideCallPopup = booleanPreferencesKey("hideCallPopup")
        val allowedPackages = stringSetPreferencesKey("allowed_packages")
        val deliveryDisabledPackages = stringSetPreferencesKey("delivery_disabled_packages")
        val deliveryAddedPackages = stringSetPreferencesKey("delivery_added_packages")
        val deliveryIgnoredPackages = stringSetPreferencesKey("delivery_ignored_packages")
        val compactWMigratedV2 = booleanPreferencesKey("compactW_migrated_v2")
        val musicWaveStyle = stringPreferencesKey("music_wave_style")
        val musicWaveMotion = stringPreferencesKey("music_wave_motion")
        val musicCdSize = intPreferencesKey("music_cd_size")
        val musicCdHolePct = intPreferencesKey("music_cd_hole_pct")
        val musicCdOffX = intPreferencesKey("music_cd_off_x")
        val musicCdOffY = intPreferencesKey("music_cd_off_y")
        val musicCdSpin = booleanPreferencesKey("music_cd_spin")
        val musicCdSpinSec = intPreferencesKey("music_cd_spin_sec")
        val musicBgTint = stringPreferencesKey("music_bg_tint")
        val musicBarColor = stringPreferencesKey("music_bar_color")
        val musicPlayBtnStyle = stringPreferencesKey("music_play_btn_style")
        val musicShowFavorite = booleanPreferencesKey("music_show_favorite")
        val musicShowVolume = booleanPreferencesKey("music_show_volume")
        val compactShowEq = booleanPreferencesKey("compact_show_eq")
        val compactShowCdSpin = booleanPreferencesKey("compact_show_cd_spin")
        val lyricsEnabled = booleanPreferencesKey("lyrics_enabled")
        val lyricsMotionBlur = booleanPreferencesKey("lyrics_motion_blur")
        val lyricsBlurStrength = intPreferencesKey("lyrics_blur_strength")
        val lyricsTransition = stringPreferencesKey("lyrics_transition")
        val lyricsAlignCenter = booleanPreferencesKey("lyrics_align_center")
        val lyricsHaptic = booleanPreferencesKey("lyrics_haptic")
        val musicDoubleTapLyrics = booleanPreferencesKey("music_double_tap_lyrics")
        val pullDownOpenMusic = booleanPreferencesKey("pull_down_open_music")
        val tapOpensApp = booleanPreferencesKey("tap_opens_app")
        val expandedInset = intPreferencesKey("expanded_inset")
        val islandGlow = stringPreferencesKey("island_glow")
        val accentArgb = intPreferencesKey("accent_argb")
        val accentOverrideAll = booleanPreferencesKey("accent_override_all")
        val landAlong = intPreferencesKey("land_along")
        val landInset = intPreferencesKey("land_inset")
        val landLength = intPreferencesKey("land_length")
        val activityOrder = stringPreferencesKey("activity_order")
        val githubRepo = stringPreferencesKey("github_repo")
        fun act(k: String) = booleanPreferencesKey("act_$k")
        fun app(k: String) = booleanPreferencesKey("app_$k")
    }

    val settingsFlow: Flow<NovaSettings> = dataStore.data.map { p ->
        val rawCompactW = p[Keys.compactW]
        val migratedCompactW = if (p[Keys.compactWMigratedV2] == true) {
            (rawCompactW ?: 156).coerceIn(128, 240)
        } else {
            if (rawCompactW == null || rawCompactW == 214) 156 else rawCompactW.coerceIn(128, 240)
        }
        NovaSettings(
            enabled = p[Keys.enabled] ?: true,
            onboarded = p[Keys.onboarded] ?: false,
            storySeen = p[Keys.storySeen] ?: false,
            lastSeenVersionCode = p[Keys.lastSeenVersionCode] ?: -1,
            idleW = p[Keys.idleW] ?: 112,
            height = p[Keys.height] ?: 36,
            compactW = migratedCompactW,
            popupW = p[Keys.popupW] ?: 100,
            expandedPad = p[Keys.expandedPad] ?: 0,
            offX = p[Keys.offX] ?: 0,
            offY = p[Keys.offY] ?: 8,
            cam = CameraPosition.fromKey(p[Keys.cam]),
            reflow = p[Keys.reflow] ?: true,
            radius = p[Keys.radius] ?: 24,
            bg = IslandBgStyle.fromKey(p[Keys.bg]),
            opacity = p[Keys.opacity] ?: 100,
            border = if (p[Keys.defaultsV2] == true) IslandBorderStyle.fromKey(p[Keys.border]) else IslandBorderStyle.NONE,
            iconK = p[Keys.iconK] ?: 100,
            textK = p[Keys.textK] ?: 100,
            style = MotionPreset.fromKey(p[Keys.style]),
            speed = p[Keys.speed] ?: 100,
            intensity = p[Keys.intensity] ?: 100,
            liquid = p[Keys.liquid] ?: true,
            blur = p[Keys.blur] ?: true,
            reduce = p[Keys.reduce] ?: false,
            hapticsEnabled = p[Keys.hapticsEnabled] ?: true,
            autoExpand = p[Keys.autoExpand] ?: true,
            autoCollapse = p[Keys.autoCollapse] ?: 7,
            showIdle = p[Keys.showIdle] ?: true,
            dnd = p[Keys.dnd] ?: false,
            bootStart = p[Keys.bootStart] ?: true,
            sampleTag = p[Keys.sampleTag] ?: true,
            act = DEFAULT_ACTIVITY_TOGGLES.mapValues { (k, def) -> p[Keys.act(k)] ?: def },
            maxLive = p[Keys.maxLive] ?: 3,
            land = LandscapeMode.fromKey(p[Keys.land]),
            landAlerts = p[Keys.landAlerts] ?: true,
            preview = NotifPreviewMode.fromKey(p[Keys.preview]),
            duration = p[Keys.duration] ?: 5,
            // One-time reset so older saved choices (big pop-ups, coloured outline) move to the new small-pill defaults
            behaviour = if (p[Keys.defaultsV2] == true) NotifBehaviour.fromKey(p[Keys.behaviour]) else NotifBehaviour.COMPACT,
            hideCodes = p[Keys.hideCodes] ?: true,
            lockHide = p[Keys.lockHide] ?: true,
            onlyIslandPopups = p[Keys.onlyIslandPopups] ?: false,
            hideCallPopup = p[Keys.hideCallPopup] ?: false,
            apps = DEFAULT_APP_TOGGLES.mapValues { (k, def) -> p[Keys.app(k)] ?: def },
            allowedPackages = p[Keys.allowedPackages] ?: emptySet(),
            deliveryDisabledPackages = p[Keys.deliveryDisabledPackages] ?: emptySet(),
            deliveryAddedPackages = p[Keys.deliveryAddedPackages] ?: emptySet(),
            deliveryIgnoredPackages = p[Keys.deliveryIgnoredPackages] ?: emptySet(),
            musicWaveStyle = MusicWaveStyle.fromKey(p[Keys.musicWaveStyle]),
            musicWaveMotion = MusicWaveMotion.fromKey(p[Keys.musicWaveMotion]),
            musicCdSize = (p[Keys.musicCdSize] ?: 118).coerceIn(84, 156),
            musicCdHolePct = (p[Keys.musicCdHolePct] ?: 27).coerceIn(16, 38),
            musicCdOffX = (p[Keys.musicCdOffX] ?: 0).coerceIn(-30, 30),
            musicCdOffY = (p[Keys.musicCdOffY] ?: 0).coerceIn(-20, 20),
            musicCdSpin = p[Keys.musicCdSpin] ?: true,
            musicCdSpinSec = (p[Keys.musicCdSpinSec] ?: 9).coerceIn(4, 16),
            musicBgTint = MusicBgTint.fromKey(p[Keys.musicBgTint]),
            musicBarColor = MusicBarColor.fromKey(p[Keys.musicBarColor]),
            musicPlayBtnStyle = MusicPlayBtnStyle.fromKey(p[Keys.musicPlayBtnStyle]),
            musicShowFavorite = p[Keys.musicShowFavorite] ?: true,
            musicShowVolume = p[Keys.musicShowVolume] ?: true,
            compactShowEq = p[Keys.compactShowEq] ?: true,
            compactShowCdSpin = p[Keys.compactShowCdSpin] ?: true,
            lyricsEnabled = p[Keys.lyricsEnabled] ?: false,
            lyricsMotionBlur = p[Keys.lyricsMotionBlur] ?: true,
            lyricsBlurStrength = (p[Keys.lyricsBlurStrength] ?: 8).coerceIn(0, 16),
            lyricsTransition = LyricsTransitionStyle.fromKey(p[Keys.lyricsTransition]),
            lyricsAlignCenter = p[Keys.lyricsAlignCenter] ?: false,
            lyricsHaptic = p[Keys.lyricsHaptic] ?: false,
            musicDoubleTapLyrics = p[Keys.musicDoubleTapLyrics] ?: true,
            pullDownOpenMusic = p[Keys.pullDownOpenMusic] ?: true,
            tapOpensApp = p[Keys.tapOpensApp] ?: false,
            expandedInset = (p[Keys.expandedInset] ?: 20).coerceIn(12, 28),
            islandGlow = IslandGlowStyle.fromKey(p[Keys.islandGlow]),
            accentArgb = p[Keys.accentArgb] ?: 0,
            accentOverrideAll = p[Keys.accentOverrideAll] ?: false,
            landAlong = (p[Keys.landAlong] ?: 0).coerceIn(-80, 80),
            landInset = (p[Keys.landInset] ?: 0).coerceIn(-24, 24),
            landLength = (p[Keys.landLength] ?: 140).coerceIn(90, 220),
            activityOrder = p[Keys.activityOrder]?.split(",")?.filter { it.isNotBlank() } ?: emptyList(),
            githubRepo = p[Keys.githubRepo] ?: ""
        )
    }

    suspend fun save(s: NovaSettings) {
        dataStore.edit { p ->
            p[Keys.enabled] = s.enabled
            p[Keys.onboarded] = s.onboarded
            p[Keys.storySeen] = s.storySeen
            p[Keys.lastSeenVersionCode] = s.lastSeenVersionCode
            p[Keys.idleW] = s.idleW
            p[Keys.height] = s.height
            p[Keys.compactW] = s.compactW
            p[Keys.compactWMigratedV2] = true
            p[Keys.popupW] = s.popupW
            p[Keys.expandedPad] = s.expandedPad
            p[Keys.offX] = s.offX
            p[Keys.offY] = s.offY
            p[Keys.cam] = s.cam.key
            p[Keys.reflow] = s.reflow
            p[Keys.radius] = s.radius
            p[Keys.bg] = s.bg.key
            p[Keys.opacity] = s.opacity
            p[Keys.border] = s.border.key
            p[Keys.iconK] = s.iconK
            p[Keys.textK] = s.textK
            p[Keys.style] = s.style.key
            p[Keys.speed] = s.speed
            p[Keys.intensity] = s.intensity
            p[Keys.liquid] = s.liquid
            p[Keys.blur] = s.blur
            p[Keys.reduce] = s.reduce
            p[Keys.hapticsEnabled] = s.hapticsEnabled
            p[Keys.autoExpand] = s.autoExpand
            p[Keys.autoCollapse] = s.autoCollapse
            p[Keys.showIdle] = s.showIdle
            p[Keys.dnd] = s.dnd
            p[Keys.bootStart] = s.bootStart
            p[Keys.sampleTag] = s.sampleTag
            p[Keys.maxLive] = s.maxLive
            p[Keys.land] = s.land.key
            p[Keys.landAlerts] = s.landAlerts
            p[Keys.preview] = s.preview.key
            p[Keys.duration] = s.duration
            p[Keys.behaviour] = s.behaviour.key
            p[Keys.defaultsV2] = true
            p[Keys.hideCodes] = s.hideCodes
            p[Keys.lockHide] = s.lockHide
            p[Keys.onlyIslandPopups] = s.onlyIslandPopups
            p[Keys.hideCallPopup] = s.hideCallPopup
            s.act.forEach { (k, v) -> p[Keys.act(k)] = v }
            s.apps.forEach { (k, v) -> p[Keys.app(k)] = v }
            p[Keys.allowedPackages] = s.allowedPackages
            p[Keys.deliveryDisabledPackages] = s.deliveryDisabledPackages
            p[Keys.deliveryAddedPackages] = s.deliveryAddedPackages
            p[Keys.deliveryIgnoredPackages] = s.deliveryIgnoredPackages
            p[Keys.musicWaveStyle] = s.musicWaveStyle.key
            p[Keys.musicWaveMotion] = s.musicWaveMotion.key
            p[Keys.musicCdSize] = s.musicCdSize
            p[Keys.musicCdHolePct] = s.musicCdHolePct
            p[Keys.musicCdOffX] = s.musicCdOffX
            p[Keys.musicCdOffY] = s.musicCdOffY
            p[Keys.musicCdSpin] = s.musicCdSpin
            p[Keys.musicCdSpinSec] = s.musicCdSpinSec
            p[Keys.musicBgTint] = s.musicBgTint.key
            p[Keys.musicBarColor] = s.musicBarColor.key
            p[Keys.musicPlayBtnStyle] = s.musicPlayBtnStyle.key
            p[Keys.musicShowFavorite] = s.musicShowFavorite
            p[Keys.musicShowVolume] = s.musicShowVolume
            p[Keys.compactShowEq] = s.compactShowEq
            p[Keys.compactShowCdSpin] = s.compactShowCdSpin
            p[Keys.lyricsEnabled] = s.lyricsEnabled
            p[Keys.lyricsMotionBlur] = s.lyricsMotionBlur
            p[Keys.lyricsBlurStrength] = s.lyricsBlurStrength
            p[Keys.lyricsTransition] = s.lyricsTransition.key
            p[Keys.lyricsAlignCenter] = s.lyricsAlignCenter
            p[Keys.lyricsHaptic] = s.lyricsHaptic
            p[Keys.musicDoubleTapLyrics] = s.musicDoubleTapLyrics
            p[Keys.pullDownOpenMusic] = s.pullDownOpenMusic
            p[Keys.tapOpensApp] = s.tapOpensApp
            p[Keys.expandedInset] = s.expandedInset
            p[Keys.islandGlow] = s.islandGlow.key
            p[Keys.accentArgb] = s.accentArgb
            p[Keys.accentOverrideAll] = s.accentOverrideAll
            p[Keys.landAlong] = s.landAlong
            p[Keys.landInset] = s.landInset
            p[Keys.landLength] = s.landLength
            p[Keys.activityOrder] = s.activityOrder.joinToString(",")
            p[Keys.githubRepo] = s.githubRepo
        }
    }
}
