package com.example.model

import androidx.compose.ui.graphics.Color
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

enum class Screen(val label: String, val tab: Screen? = null) {
    SPLASH("Splash"),
    STORY("The Art & The Artist"),
    ONBOARDING("Onboarding"),
    HOME("Home", null),
    LIVE("Live preview", null),
    APPEARANCE("Appearance", null),
    CUSTOMIZE("Customize", null),
    POSITION("Position and size", null),
    MOTION("Animation", null),
    ACTIVITIES("Activities", null),
    NOTIFICATIONS("Notifications", null),
    STOP_DOUBLE_POPUPS("Stop double pop-ups", null),
    DELIVERY_APPS("Delivery apps", null),
    NOTIFICATION_REPORT("Notification report", null),
    APPS("App selection", null),
    PERMISSIONS("Permissions", null),
    DEMOS("Demo centre", null),
    PREFERENCES("Settings", null),
    ABOUT("About", null),
    PROBLEM_REPORT("Problem report", null),
    WHATS_NEW("What’s new", null);

    fun parentTab(): Screen? = when (this) {
        HOME, LIVE, DEMOS -> HOME
        ACTIVITIES, NOTIFICATIONS, STOP_DOUBLE_POPUPS, DELIVERY_APPS, NOTIFICATION_REPORT, APPS -> ACTIVITIES
        APPEARANCE, CUSTOMIZE, POSITION, MOTION -> APPEARANCE
        PREFERENCES, PERMISSIONS, ABOUT, PROBLEM_REPORT, WHATS_NEW -> PREFERENCES
        SPLASH, STORY, ONBOARDING -> null
    }

    fun isMainTab(): Boolean = this == HOME || this == ACTIVITIES || this == APPEARANCE || this == PREFERENCES
}

enum class ActivityKind(
    val actKey: String,
    val basePriority: Int,
    val label: String,
    val peek: Boolean = false,
    val dismissible: Boolean = false,
    val slim: Boolean = false,
    val settle: Boolean = false,
    val landscapeGlance: Boolean = false
) {
    INCOMING("incoming", 100, "Incoming call", landscapeGlance = true),
    FACEID("unlock", 98, "Unlock", peek = true, dismissible = true),
    LOCK("unlock", 97, "Locked", peek = true, dismissible = true, slim = true),
    ALARM("alarm", 96, "Alarm", landscapeGlance = true),
    TIMERDONE("timer", 95, "Timer finished", peek = true, landscapeGlance = true),
    MISSED("missed", 92, "Missed call", peek = true, dismissible = true, landscapeGlance = true),
    SOUND("sound", 91, "Sound mode", peek = true, dismissible = true, slim = true, landscapeGlance = true),
    NOTIF("notifications", 90, "Notification", peek = true, dismissible = true, landscapeGlance = true),
    LOWBAT("battery", 88, "Low battery", peek = true, dismissible = true, landscapeGlance = true),
    BLUETOOTH("bluetooth", 85, "Wireless device", peek = true, dismissible = true, settle = true),
    EARBUDS("earbuds", 86, "Earbud battery", peek = true, dismissible = true, settle = true, landscapeGlance = true),
    HEADPHONES("headphones", 84, "Headphones", peek = true, dismissible = true),
    WATCH("watch", 83, "Smartwatch", peek = true, dismissible = true, settle = true, landscapeGlance = true),
    NETWORK("network", 82, "Internet status", peek = true, dismissible = true, landscapeGlance = true),
    AIRPLANE("airplane", 80, "Airplane mode", peek = true, dismissible = true, landscapeGlance = true),
    FOCUS("focus", 79, "Focus mode", peek = true, dismissible = true, landscapeGlance = true),
    WIFI("wifi", 78, "Wi-Fi", peek = true, dismissible = true, landscapeGlance = true),
    NFC("nfc", 77, "NFC", peek = true, dismissible = true, landscapeGlance = true),
    ONGOING("ongoing", 70, "Ongoing call"),
    VIDEOCALL("videocall", 69, "Video call"),
    SCREENREC("screenrec", 68, "Screen recording"),
    CAR("car", 67, "Car", dismissible = true, landscapeGlance = true),
    VOICEREC("voicerec", 66, "Voice recording"),
    NAV("navigation", 65, "Navigation"),
    CASTING("casting", 64, "Casting", dismissible = true, landscapeGlance = true),
    WORKOUT("workout", 63, "Workout"),
    CAMERA("camera", 62, "Camera in use", dismissible = true, landscapeGlance = true),
    MIC("mic", 61, "Microphone in use", dismissible = true, landscapeGlance = true),
    TIMER("timer", 60, "Timer"),
    RIDE("ride", 59, "Taxi and ride", dismissible = true, landscapeGlance = true),
    FLIGHT("flight", 58, "Flight", dismissible = true, landscapeGlance = true),
    TRANSIT("transit", 57, "Train and bus", dismissible = true, landscapeGlance = true),
    TRANSFER("transfer", 56, "File transfer", dismissible = true, landscapeGlance = true),
    DELIVERY("delivery", 55, "Delivery", dismissible = true, landscapeGlance = true),
    DOWNLOAD("download", 54, "Download"),
    STOPWATCH("stopwatch", 53, "Stopwatch"),
    SCORE("sports", 52, "Live score", dismissible = true),
    MUSIC("music", 50, "Music", dismissible = true),
    RAIN("weather", 45, "Rain alert", dismissible = true),
    HOTSPOT("hotspot", 40, "Hotspot", dismissible = true),
    TORCH("flash", 35, "Flashlight", dismissible = true, landscapeGlance = true),
    CHARGING("charging", 30, "Charging", dismissible = true)
}

enum class SoundMode(val key: String, val label: String, val iconName: String) {
    SILENT("silent", "Silent", "belloff"),
    RING("ring", "Ring", "bell"),
    VIBRATE("vibrate", "Vibrate", "vibrate"),
    DND("dnd", "DND on", "moon")
}

data class Track(
    val title: String,
    val artist: String,
    val len: Float,
    val hue: Color,
    val artBg: Color,
    val artMid: Color,
    val artFg: Color
)

data class SampleApp(
    val id: String,
    val name: String,
    val kind: String,
    val color: Color
)

data class SampleNote(val from: String, val text: String)

data class DeliveryService(
    val key: String,
    val name: String,
    val word1: String,
    val word2: String,
    val kind: String,
    val accent: Color,
    val eta: List<Int>,
    val icons: List<String>,
    val steps: List<String>
)

enum class NavManeuver(
    val iconName: String,
    val verbWithRoad: String,
    val verbStandalone: String
) {
    STRAIGHT("navup", "CONTINUE ON", "CONTINUE STRAIGHT"),
    RIGHT("turnr", "TURN RIGHT ONTO", "TURN RIGHT"),
    LEFT("turnl", "TURN LEFT ONTO", "TURN LEFT"),
    SLIGHT_RIGHT("slightr", "SLIGHT RIGHT ONTO", "SLIGHT RIGHT"),
    SLIGHT_LEFT("slightl", "SLIGHT LEFT ONTO", "SLIGHT LEFT"),
    SHARP_RIGHT("sharpr", "SHARP RIGHT ONTO", "SHARP RIGHT"),
    SHARP_LEFT("sharpl", "SHARP LEFT ONTO", "SHARP LEFT"),
    U_TURN("uturn", "U-TURN ONTO", "MAKE A U-TURN"),
    ARRIVE("flag", "ARRIVE AT", "ARRIVE")
}

data class RouteLeg(
    val road: String,
    val len: Float,
    val heading: Float,
    val actionIcon: String,
    val maneuver: NavManeuver = NavManeuver.STRAIGHT
)

data class TeamInfo(val name: String, val letter: String, val colorA: Color, val colorB: Color)

data class ActivityListItem(
    val actKey: String,
    val kind: ActivityKind,
    val icon: String,
    val title: String,
    val subtitle: String
)

data class DemoItem(
    val id: String,
    val icon: String,
    val title: String,
    val subtitle: String
)

data class StackPreset(
    val key: String,
    val label: String,
    val items: List<Pair<ActivityKind, Map<String, Any>>>
)

data class PermissionSpec(
    val id: String,
    val name: String,
    val level: String,
    val icon: String,
    val androidConst: String,
    val askType: String,
    val why: String,
    val reads: String,
    val never: String
)

data class InfoSection(val title: String, val bullets: List<String>)

object NovaData {
    const val CALLER_NAME = "Priya Nair"
    const val CALLER_INITIALS = "PN"
    const val CALLER_LINE = "Mobile"
    const val DEST = "3 Lantern Wharf"
    const val SAMPLE_PLACE_NAME = "India Gate, New Delhi"

    val VBARS = listOf(0.12f, 0.3f, 0.62f, 0.72f, 0.92f, 0.8f, 1.0f, 0.52f, 0.6f, 0.64f, 0.62f, 0.45f, 0.3f, 0.12f, 0.12f, 0.12f)
    val RAIN_BARS = listOf(4, 6, 10, 16, 28, 46, 64, 72, 58, 40, 24, 12)

    val TRACKS = listOf(
        Track("Low Tide", "Mara Vell", 214f, Color(0xFF5EE0C1), Color(0xFF0F3D3A), Color(0xFF5EE0C1), Color(0xFFF2EFE6)),
        Track("Glass Weather", "Ondine Park", 187f, Color(0xFFFF9D7A), Color(0xFF4A1F2D), Color(0xFFFF9D7A), Color(0xFFFFD9A8)),
        Track("Northbound", "The Quiet Relay", 241f, Color(0xFF9BB4FF), Color(0xFF17214A), Color(0xFF9BB4FF), Color(0xFFE7ECFF))
    )

    val AUDIO_OUTPUTS = listOf("Phone speaker", "Halo Buds 2", "Orbit Speaker")

    val APPS = listOf(
        SampleApp("pigeon", "Pigeon", "Chat", Color(0xFF1F9D63)),
        SampleApp("mail", "Letterbox", "Email", Color(0xFF3567D6)),
        SampleApp("cal", "Dayplan", "Calendar", Color(0xFFC4512F)),
        SampleApp("courier", "Parcelway", "Deliveries", Color(0xFFA2701A)),
        SampleApp("huddle", "Huddle", "Team chat", Color(0xFF7B4BC4)),
        SampleApp("bank", "Northvault", "Banking", Color(0xFF16697A)),
        SampleApp("photos", "Shoebox", "Photos", Color(0xFFB0366B)),
        SampleApp("news", "Morning Wire", "News", Color(0xFF55606E)),
        SampleApp("fit", "Stride", "Fitness", Color(0xFF4D7C1C)),
        SampleApp("home", "Hearth", "Smart home", Color(0xFF8A5A44)),
        SampleApp("shop", "Basket", "Shopping", Color(0xFF9C3A3A)),
        SampleApp("weather", "Cirrus", "Weather", Color(0xFF2F7FA8))
    )

    fun appById(id: String): SampleApp = APPS.find { it.id == id } ?: APPS[0]

    val NOTES: Map<String, List<SampleNote>> = mapOf(
        "mail" to listOf(
            SampleNote("Anika Rao", "The revised floor plan is attached. Can you check the kitchen wall before Friday?"),
            SampleNote("Studio Fern", "Your invoice for November is ready.")
        ),
        "pigeon" to listOf(
            SampleNote("Dev Mehta", "Running ten minutes late. Grab us the corner table?"),
            SampleNote("Sana", "Look what I found at the market 🌼"),
            SampleNote("Dev Mehta", "Parked. Walking over now.")
        ),
        "cal" to listOf(SampleNote("Design review", "Starts in 10 minutes · Room Banyan")),
        "courier" to listOf(SampleNote("Out for delivery", "Your parcel arrives between 2 and 4 pm. Code 4821.")),
        "huddle" to listOf(SampleNote("Rhea in #launch", "Build is green. Shipping the preview now.")),
        "bank" to listOf(SampleNote("Security code", "Use 730194 to confirm your sign-in. Don’t share it.")),
        "photos" to listOf(SampleNote("Shoebox", "12 new photos were added to Hill Trip.")),
        "news" to listOf(SampleNote("Morning Wire", "Your five-minute briefing is ready.")),
        "fit" to listOf(SampleNote("Stride", "You’re 600 steps from today’s goal.")),
        "home" to listOf(SampleNote("Front door", "Unlocked by Mum at 6:42 pm.")),
        "shop" to listOf(SampleNote("Basket", "An item on your list is back in stock.")),
        "weather" to listOf(SampleNote("Cirrus", "Light rain expected from 5 pm."))
    )

    val SERVICES: Map<String, DeliveryService> = mapOf(
        "food" to DeliveryService(
            "food", "lunchloop", "lunch", "loop", "Delivery", Color(0xFFFFC1D6),
            listOf(31, 24, 12, 3), listOf("list", "store", "car", "home"),
            listOf("Order confirmed", "Picking up your order", "On the way to you", "Arriving at your door")
        ),
        "grocery" to DeliveryService(
            "grocery", "quickcrate", "quick", "crate", "Groceries", Color(0xFFC8F169),
            listOf(10, 8, 5, 1), listOf("list", "bag", "car", "home"),
            listOf("Order received", "Packing your items", "Rider on the way", "Almost at your door")
        ),
        "parcel" to DeliveryService(
            "parcel", "parcelway", "parcel", "way", "Parcel", Color(0xFFFFC861),
            listOf(180, 95, 40, 6), listOf("list", "store", "car", "home"),
            listOf("Label created", "Collected from seller", "Out for delivery", "Arriving soon")
        )
    )

    fun serviceByKey(k: String): DeliveryService = SERVICES[k] ?: SERVICES["food"]!!

    val ROUTE = listOf(
        RouteLeg("Kestrel Avenue", 250f, 0f, "turnr", NavManeuver.RIGHT),
        RouteLeg("Juniper Hwy", 300f, 0f, "navup", NavManeuver.STRAIGHT),
        RouteLeg("Harbour View Rd", 380f, 90f, "turnl", NavManeuver.LEFT),
        RouteLeg("Lantern Street", 220f, 0f, "flag", NavManeuver.ARRIVE)
    )

    val TEAMS = listOf(
        TeamInfo("Harbour", "H", Color(0xFF2563C9), Color(0xFF14315F)),
        TeamInfo("Ridge", "R", Color(0xFFC63F4D), Color(0xFF5D1721))
    )

    val ACTIVITY_ITEMS = listOf(
        ActivityListItem("notifications", ActivityKind.NOTIF, "bell", "Notifications", "Banners from apps you allow"),
        ActivityListItem("music", ActivityKind.MUSIC, "music", "Music player", "Artwork, controls and progress"),
        ActivityListItem("incoming", ActivityKind.INCOMING, "phone", "Incoming calls", "Caller with accept and decline"),
        ActivityListItem("ongoing", ActivityKind.ONGOING, "phone", "Ongoing calls", "Duration and call controls"),
        ActivityListItem("battery", ActivityKind.LOWBAT, "battery", "Battery", "Low battery warning"),
        ActivityListItem("charging", ActivityKind.CHARGING, "bolt", "Charging", "Level and time to full"),
        ActivityListItem("timer", ActivityKind.TIMER, "timer", "Timers", "Countdown with progress ring"),
        ActivityListItem("stopwatch", ActivityKind.STOPWATCH, "stopwatch", "Stopwatch", "Elapsed time and laps"),
        ActivityListItem("bluetooth", ActivityKind.BLUETOOTH, "wireless", "Bluetooth", "Connect and disconnect"),
        ActivityListItem("earbuds", ActivityKind.EARBUDS, "earbuds", "Earbud battery", "Bluetooth audio name and reported battery"),
        ActivityListItem("headphones", ActivityKind.HEADPHONES, "headphones", "Headphones", "Wired audio plugged in"),
        ActivityListItem("transfer", ActivityKind.TRANSFER, "transfer", "File transfer", "Quick Share and Bluetooth file progress"),
        ActivityListItem("casting", ActivityKind.CASTING, "cast", "Casting", "Screen or remote media playback"),
        ActivityListItem("car", ActivityKind.CAR, "car", "Car", "Android Auto or car Bluetooth connected"),
        ActivityListItem("watch", ActivityKind.WATCH, "watch", "Smartwatch", "Connected wearable name and battery"),
        ActivityListItem("screenrec", ActivityKind.SCREENREC, "record", "Screen recording", "Only where Android reports it"),
        ActivityListItem("voicerec", ActivityKind.VOICEREC, "mic", "Voice recording", "Only where Android reports it"),
        ActivityListItem("videocall", ActivityKind.VIDEOCALL, "video", "Video calls", "Caller picture, timer and call actions"),
        ActivityListItem("navigation", ActivityKind.NAV, "pin", "Navigation", "Next turn, distance and route"),
        ActivityListItem("ride", ActivityKind.RIDE, "car", "Taxi and ride", "Driver, car, pickup time and trip progress"),
        ActivityListItem("flight", ActivityKind.FLIGHT, "plane", "Flight", "Flight number, gate, boarding and times"),
        ActivityListItem("transit", ActivityKind.TRANSIT, "train", "Train and bus", "Platform, departure time, status and progress"),
        ActivityListItem("delivery", ActivityKind.DELIVERY, "car", "Delivery tracking", "Food, grocery and parcel progress"),
        ActivityListItem("missed", ActivityKind.MISSED, "phonemissed", "Missed calls", "Call back or send a message"),
        ActivityListItem("sound", ActivityKind.SOUND, "bell", "Ring, vibrate, silent", "A quick flash when the mode changes"),
        ActivityListItem("unlock", ActivityKind.FACEID, "face", "Unlock animation", "Plays right after you unlock"),
        ActivityListItem("alarm", ActivityKind.ALARM, "alarm", "Alarms", "Snooze or stop from the Live Capsule"),
        ActivityListItem("download", ActivityKind.DOWNLOAD, "download", "Downloads", "Progress, pause and cancel"),
        ActivityListItem("hotspot", ActivityKind.HOTSPOT, "hotspot", "Hotspot", "Hotspot on/off and connected devices"),
        ActivityListItem("network", ActivityKind.NETWORK, "wifi", "Internet status", "Internet lost and restored"),
        ActivityListItem("camera", ActivityKind.CAMERA, "camera", "Camera in use", "A dot while an app uses the camera"),
        ActivityListItem("mic", ActivityKind.MIC, "mic", "Microphone in use", "A dot while an app records audio"),
        ActivityListItem("flash", ActivityKind.TORCH, "torch", "Flashlight", "On, with a quick turn-off"),
        ActivityListItem("airplane", ActivityKind.AIRPLANE, "plane", "Airplane mode", "When it turns on or off"),
        ActivityListItem("wifi", ActivityKind.WIFI, "wifi", "Wi-Fi", "Connected or disconnected"),
        ActivityListItem("nfc", ActivityKind.NFC, "nfc", "NFC", "When it turns on or off"),
        ActivityListItem("focus", ActivityKind.FOCUS, "moon", "Focus mode", "Do Not Disturb on or off"),
        ActivityListItem("workout", ActivityKind.WORKOUT, "dumbbell", "Workouts", "Shows a live workout from your fitness app. LUMA does not track exercise."),
        ActivityListItem("weather", ActivityKind.RAIN, "umbrella", "Rain alerts", "When rain is about to start"),
        ActivityListItem("sports", ActivityKind.SCORE, "ball", "Live scores", "Live matches from sports apps you allow")
    )

    const val MAIN_DEMOS_COUNT = 23

    val DEMOS = listOf(
        DemoItem("mail", "bell", "Notification", "Email preview"),
        DemoItem("chat", "chat", "Chat message", "With quick replies"),
        DemoItem("music", "music", "Music", "Playback and seek"),
        DemoItem("incoming", "phone", "Incoming call", "Accept or decline"),
        DemoItem("missed", "phonemissed", "Missed call", "Call back or message"),
        DemoItem("ongoing", "phone", "Ongoing call", "Live duration"),
        DemoItem("videocall", "video", "Video call", "Go back to see the Live Capsule"),
        DemoItem("nav", "pin", "Navigation", "Turn by turn"),
        DemoItem("nav_uturn", "uturn", "Navigation: U-turn", "Route window demo"),
        DemoItem("delivery", "bag", "Delivery", "Food, grocery or parcel on the way"),
        DemoItem("sound", "bell", "Sound mode", "Ring, vibrate, silent"),
        DemoItem("faceid", "face", "Face unlock", "The unlock animation"),
        DemoItem("charging", "bolt", "Charging", "Battery filling"),
        DemoItem("lowbat", "battery", "Low battery", "At 15 percent"),
        DemoItem("timer", "timer", "Timer", "Five minute countdown"),
        DemoItem("stopwatch", "stopwatch", "Stopwatch", "Start, lap, reset"),
        DemoItem("bluetooth", "wireless", "Device connected", "Wireless earbuds"),
        DemoItem("alarm", "alarm", "Alarm", "Snooze or stop"),
        DemoItem("download", "download", "Download", "Progress to finished"),
        DemoItem("workout", "dumbbell", "Workout", "Sets and rest"),
        DemoItem("hotspot", "hotspot", "Hotspot", "Sharing your data"),
        DemoItem("rain", "umbrella", "Rain alert", "Starts soon"),
        DemoItem("score", "ball", "Live score", "A goal on the way"),
        DemoItem("screenrec", "record", "Screen recording", "Red indicator"),
        DemoItem("btoff", "wireless", "Disconnected", "Wireless earbuds"),
        DemoItem("headphones", "headphones", "Headphones", "Wired"),
        DemoItem("timershort", "timer", "Timer finishing", "Five seconds left"),
        DemoItem("dlshort", "download", "Download finishing", "Almost complete"),
        DemoItem("voicerec", "mic", "Voice recording", "Live waveform"),
        DemoItem("camera", "camera", "Camera in use", "Green dot"),
        DemoItem("mic", "mic", "Microphone in use", "Orange dot"),
        DemoItem("torch", "torch", "Flashlight", "On, turn off"),
        DemoItem("airplane", "plane", "Airplane mode", "Radios off"),
        DemoItem("wifi", "wifi", "Wi-Fi", "Connected"),
        DemoItem("nfc", "nfc", "NFC", "Ready to tap"),
        DemoItem("focus", "moon", "Focus mode", "Do Not Disturb"),
        DemoItem("ride", "car", "Taxi and ride", "Driver on the way"),
        DemoItem("flight", "plane", "Flight", "Gate and boarding"),
        DemoItem("transit", "train", "Train and bus", "Platform and status"),
        DemoItem("earbuds", "earbuds", "Earbud battery", "Connected earbuds"),
        DemoItem("transfer", "transfer", "File transfer", "Quick Share progress"),
        DemoItem("casting", "cast", "Casting", "Playing on TV"),
        DemoItem("car", "car", "Car", "Connected to car"),
        DemoItem("watch", "watch", "Smartwatch", "Wearable connected")
    )

    fun demoKind(demoId: String): ActivityKind = when (demoId) {
        "mail", "chat" -> ActivityKind.NOTIF
        "btoff", "bluetooth" -> ActivityKind.BLUETOOTH
        "earbuds" -> ActivityKind.EARBUDS
        "transfer" -> ActivityKind.TRANSFER
        "casting", "cast" -> ActivityKind.CASTING
        "car" -> ActivityKind.CAR
        "watch" -> ActivityKind.WATCH
        "timershort", "timer" -> ActivityKind.TIMER
        "dlshort", "download" -> ActivityKind.DOWNLOAD
        "food", "grocery", "parcel", "delivery" -> ActivityKind.DELIVERY
        "music" -> ActivityKind.MUSIC
        "incoming" -> ActivityKind.INCOMING
        "missed" -> ActivityKind.MISSED
        "ongoing" -> ActivityKind.ONGOING
        "videocall" -> ActivityKind.VIDEOCALL
        "nav", "nav_uturn" -> ActivityKind.NAV
        "sound" -> ActivityKind.SOUND
        "faceid" -> ActivityKind.FACEID
        "charging" -> ActivityKind.CHARGING
        "lowbat" -> ActivityKind.LOWBAT
        "stopwatch" -> ActivityKind.STOPWATCH
        "alarm" -> ActivityKind.ALARM
        "workout" -> ActivityKind.WORKOUT
        "hotspot" -> ActivityKind.HOTSPOT
        "network" -> ActivityKind.NETWORK
        "camera" -> ActivityKind.CAMERA
        "mic" -> ActivityKind.MIC
        "torch", "flash" -> ActivityKind.TORCH
        "airplane" -> ActivityKind.AIRPLANE
        "wifi" -> ActivityKind.WIFI
        "nfc" -> ActivityKind.NFC
        "focus" -> ActivityKind.FOCUS
        "ride" -> ActivityKind.RIDE
        "flight" -> ActivityKind.FLIGHT
        "transit" -> ActivityKind.TRANSIT
        "rain" -> ActivityKind.RAIN
        "score" -> ActivityKind.SCORE
        "screenrec" -> ActivityKind.SCREENREC
        "headphones" -> ActivityKind.HEADPHONES
        "voicerec" -> ActivityKind.VOICEREC
        else -> ActivityKind.NOTIF
    }

    val STACKS = listOf(
        StackPreset("musictimer", "Music + timer", listOf(ActivityKind.MUSIC to mapOf("quiet" to true), ActivityKind.TIMER to mapOf("quiet" to true))),
        StackPreset("callcharge", "Call while charging", listOf(ActivityKind.CHARGING to mapOf("quiet" to true), ActivityKind.ONGOING to mapOf("quiet" to true, "t" to 84f))),
        StackPreset("musicmsg", "Music, then a message", listOf(ActivityKind.MUSIC to mapOf("quiet" to true), ActivityKind.NOTIF to mapOf("app" to "pigeon"))),
        StackPreset("three", "Three at once", listOf(ActivityKind.CHARGING to mapOf("quiet" to true), ActivityKind.TIMER to mapOf("quiet" to true), ActivityKind.NAV to mapOf("quiet" to true))),
        StackPreset("everyday", "Music, timer and charging", listOf(ActivityKind.CHARGING to mapOf("quiet" to true), ActivityKind.TIMER to mapOf("quiet" to true), ActivityKind.MUSIC to mapOf("quiet" to true)))
    )

    val PERMS = listOf(
        PermissionSpec(
            "overlay", "Display over other apps", "Required", "layers", "SYSTEM_ALERT_WINDOW", "toggle",
            "LUMA LIVE is a small interactive capsule that floats above whatever you’re using. Android only allows that with this switch.",
            "Nothing. It only lets LUMA draw its own capsule.",
            "Capture your screen or tap on your behalf."
        ),
        PermissionSpec(
            "notif", "Notification access", "Required", "bell", "NotificationListenerService", "listener",
            "Needed to show messages in the Live Capsule and to find the media sessions behind your music controls.",
            "App name, sender and preview for apps you allow. Active media sessions.",
            "Store message history or send it off your phone."
        ),
        PermissionSpec(
            "media", "Media integration", "Included", "music", "MediaSessionManager", "none",
            "Android shares what’s playing with apps that have notification access, so there’s no separate switch.",
            "Title, artist, artwork, position and the controls the player offers.",
            "Record audio."
        ),
        PermissionSpec(
            "battery", "Unrestricted battery use", "Recommended", "battery", "Battery optimisation exemption", "battery",
            "Some phones stop background services to save power. Allowing this helps LUMA LIVE stay available.",
            "Nothing.",
            "Keep the screen or processor awake without a live activity."
        ),
        PermissionSpec(
            "access", "Accessibility overlay", "Optional", "target", "BIND_ACCESSIBILITY_SERVICE", "access",
            "Optionally draws the Live Capsule above the status bar and camera cutout area (and on the lock screen) so it can respond to touch there.",
            "Nothing. Window content reading is disabled (canRetrieveWindowContent=\"false\").",
            "Read screen content, capture passwords or text, type, or tap for you."
        ),
        PermissionSpec(
            "post", "Service notification", "Optional", "info", "POST_NOTIFICATIONS", "dialog",
            "Shows the ongoing notification that tells you LUMA LIVE is running.",
            "Nothing.",
            "Send marketing or reminders."
        ),
        PermissionSpec(
            "nearby", "Nearby devices", "Optional", "wireless", "BLUETOOTH_CONNECT", "dialog",
            "Used to show the name of a device when it connects or disconnects.",
            "Names and connection state of paired devices.",
            "Use them to work out where you are."
        ),
        PermissionSpec(
            "phone", "Phone call state", "Optional", "phone", "READ_PHONE_STATE", "dialog",
            "Tells the Live Capsule when a call starts and ends. Caller names come from the call notification where available.",
            "Whether a call is ringing, active or finished.",
            "Listen to or record calls."
        ),
        PermissionSpec(
            "answer", "Answer and end calls", "Optional", "hangup", "ANSWER_PHONE_CALLS", "dialog",
            "Makes the accept and end buttons work from the Live Capsule.",
            "Nothing extra.",
            "Answer a call unless you tap."
        )
    )

    val GRANTABLE_PERMS = PERMS.filter { it.askType != "none" }
    fun permById(id: String): PermissionSpec = PERMS.find { it.id == id } ?: PERMS[0]

    val INFO: Map<String, InfoSection> = mapOf(
        "privacy" to InfoSection(
            "Privacy",
            listOf(
                "Notification content is processed on your device in memory only and is never saved to disk or uploaded.",
                "Nothing appears from an app you haven’t allowed.",
                "No accounts, no analytics, no telemetry, no advertising and no payments.",
                "Optional synced lyrics (off by default): when you turn it on, LUMA sends only the track title, artist, album and duration to lrclib.net and caches lyrics in memory only.",
                "Optional street map (off by default): loads tiles from OpenFreeMap (tiles.openfreemap.org) and asks for approximate location only if you choose Your location — never saved.",
                "Optional GitHub update check: runs only when you tap Check for updates and queries api.github.com for the repository you entered.",
                "Optional Accessibility overlay: window content reading is disabled (canRetrieveWindowContent=\"false\"). LUMA never reads screen content, passwords or taps."
            )
        ),
        "demo" to InfoSection(
            "What demo mode shows",
            listOf(
                "Sample notifications, calls, music, battery and Bluetooth events inside the app.",
                "The home screen, reading and lock screen backdrops in Live preview.",
                "Sample music progress and waveform visuals.",
                "Route window shows the next manoeuvre from the navigation notification (it does not use a routing server or real road geometry).",
                "LUMA LIVE over other apps shows only real events from your phone."
            )
        ),
        "spec" to InfoSection(
            "Design reference",
            listOf(
                "Adaptive Dark (#000000 / #1C1C1E) and Light (#FFFFFF / #F2F2F7) app surfaces; Live Capsule stays high-contrast dark.",
                "Capsule text #F3F4F5 and secondary #C8CDD4 (> 9:1 contrast on pure black). Colour is reserved for live states.",
                "Green #4ADE80, amber #FFB020, red #FF4D4F, blue #0A84FF, plus 1 dp accent keyline on active capsules and side bubbles.",
                "Inter for text, Inter Display for titles, 5×7 dot matrix for large numbers. Medium weight minimum on capsule labels.",
                "Fluid spring: response 0.35 s, critically damped 1.00 by default — lively 0.80 damping only on flicks. Zero bounce on opacity.",
                "Compact height ≤ 37 dp, minimal bubble 37–45 dp (28 dp in landscape), open height 84–160 dp adaptive, concentric inner radii, 48 dp touch targets."
            )
        ),
        "credits" to InfoSection(
            "Open-source licences",
            listOf(
                "Inter typeface by Rasmus Andersson — SIL Open Font License 1.1.",
                "MapLibre Android SDK — BSD-2-Clause License.",
                "Optional street map: OpenFreeMap © OpenMapTiles; map data © OpenStreetMap contributors (ODbL).",
                "AndroidX, Jetpack Compose, Kotlin & Kotlinx Coroutines — Apache License 2.0.",
                "Optional synced lyrics lookup via LRCLIB (lrclib.net).",
                "Icons, artwork, names and sample apps in Demo centre are original demonstration content."
            )
        )
    )

    fun formatMmSs(secInput: Float, centis: Boolean = false): String {
        val sec = max(0f, secInput)
        val m = floor(sec / 60f).toInt()
        val s = floor(sec % 60f).toInt()
        return if (centis) {
            val cs = floor(sec * 100f).toInt() % 100
            "%02d:%02d.%02d".format(m, s, cs)
        } else {
            "$m:%02d".format(s)
        }
    }

    fun formatMmSsPadded(secInput: Float): String {
        val sec = max(0f, secInput)
        val m = floor(sec / 60f).toInt()
        val s = floor(sec % 60f).toInt()
        return "%02d:%02d".format(m, s)
    }

    fun navDistNumber(meters: Float): Int =
        if (meters >= 100f) (meters / 10f).roundToInt() * 10 else max(0, ceil(meters / 5f).toInt() * 5)

    fun navDistText(meters: Float): String = "${navDistNumber(meters)}m"

    fun deliveryEtaMin(svcKey: String, step: Int, progress: Float): Int {
        val s = serviceByKey(svcKey)
        val a = s.eta.getOrElse(step) { 1 }
        val b = s.eta.getOrElse(step + 1) { 0 }
        return max(1, ceil(a + (b - a) * progress.coerceIn(0f, 1f)).toInt())
    }

    fun deliveryEtaText(svcKey: String, step: Int, progress: Float): String {
        val m = deliveryEtaMin(svcKey, step, progress)
        return if (m >= 60) "${m / 60} h ${m % 60} min away" else "$m min away"
    }
}
