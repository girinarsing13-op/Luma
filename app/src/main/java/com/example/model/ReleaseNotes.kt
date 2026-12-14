package com.example.model

enum class ReleaseItemType(val label: String) {
    NEW("New"),
    IMPROVED("Improved"),
    FIXED("Fixed"),
    REMOVED("Removed")
}

data class ReleaseItem(
    val type: ReleaseItemType,
    val title: String,
    val detail: String,
    val destination: Screen? = null,
    val anchorKey: String? = null
)

data class ReleaseEntry(
    val versionName: String,
    val versionCode: Int,
    val headline: String,
    val items: List<ReleaseItem>,
    val isSamplePreview: Boolean = false
)

object ReleaseNotes {
    val ENTRIES: List<ReleaseEntry> = listOf(
        ReleaseEntry(
            versionName = "1.0.0",
            versionCode = 1,
            headline = "First public release of LUMA by NARVO STUDIO.",
            items = listOf(
                ReleaseItem(
                    type = ReleaseItemType.NEW,
                    title = "Live Capsule & 39 live activities",
                    detail = "Notifications, music, calls, charging, timers, rides, flights, deliveries, system indicators and more in one interactive capsule.",
                    destination = Screen.ACTIVITIES,
                    anchorKey = "activities_list"
                ),
                ReleaseItem(
                    type = ReleaseItemType.NEW,
                    title = "Music player, synced lyrics & live waves",
                    detail = "Spinning disc artwork, customizable wave styles, and optional opt-in LRCLIB lyrics with motion blur.",
                    destination = Screen.CUSTOMIZE,
                    anchorKey = "customize_music"
                ),
                ReleaseItem(
                    type = ReleaseItemType.NEW,
                    title = "Navigation route window",
                    detail = "Shows the next manoeuvre from your maps notification, plus an optional OpenFreeMap view.",
                    destination = Screen.LIVE,
                    anchorKey = "live_nav_map"
                ),
                ReleaseItem(
                    type = ReleaseItemType.NEW,
                    title = "Automatic delivery tracking",
                    detail = "Detects food, grocery and parcel apps on your phone and tracks live order progress from their notifications.",
                    destination = Screen.DELIVERY_APPS,
                    anchorKey = "delivery_detected"
                ),
                ReleaseItem(
                    type = ReleaseItemType.NEW,
                    title = "Hide system pop-ups",
                    detail = "Optional per-app companion control to avoid double notification banners while LUMA LIVE is active.",
                    destination = Screen.NOTIFICATIONS,
                    anchorKey = "notif_system_popups"
                ),
                ReleaseItem(
                    type = ReleaseItemType.NEW,
                    title = "Landscape water motion & placement",
                    detail = "Separate sideways placement with gentle fluid drift and optional landscape alerts.",
                    destination = Screen.POSITION,
                    anchorKey = "position_sideways"
                ),
                ReleaseItem(
                    type = ReleaseItemType.NEW,
                    title = "Fluid spring physics & Reduce Motion",
                    detail = "Critically damped motion presets, flick bounce, and full respect for Android’s Reduce Motion setting.",
                    destination = Screen.MOTION,
                    anchorKey = "motion_style"
                )
            )
        )
    )

    val LATEST: ReleaseEntry
        get() = ENTRIES.first()

    fun entryForVersionCode(versionCode: Int): ReleaseEntry? =
        ENTRIES.firstOrNull { it.versionCode == versionCode }

    /**
     * Debug-only preview entry so the owner can verify the What’s New pop-up,
     * all four groups (New / Improved / Fixed / Removed), and tap-to-highlight
     * routing in debug builds without shipping fake release notes to users.
     */
    val DEBUG_SAMPLE: ReleaseEntry = ReleaseEntry(
        versionName = "1.1.0",
        versionCode = 2,
        headline = "Debug preview of the update pop-up.",
        isSamplePreview = true,
        items = listOf(
            ReleaseItem(
                type = ReleaseItemType.NEW,
                title = "Music player customization",
                detail = "Tap to jump to Customize and highlight the Music section.",
                destination = Screen.CUSTOMIZE,
                anchorKey = "customize_music"
            ),
            ReleaseItem(
                type = ReleaseItemType.IMPROVED,
                title = "Landscape placement & water motion",
                detail = "Tap to jump to Position and size and highlight Sideways placement.",
                destination = Screen.POSITION,
                anchorKey = "position_sideways"
            ),
            ReleaseItem(
                type = ReleaseItemType.FIXED,
                title = "Spring settle & Reduce Motion",
                detail = "Tap to jump to Animation and highlight the Motion style section.",
                destination = Screen.MOTION,
                anchorKey = "motion_style"
            ),
            ReleaseItem(
                type = ReleaseItemType.REMOVED,
                title = "Legacy duplicate demo entries",
                detail = "Replaced by unified Delivery tracking (non-tappable example).",
                destination = null,
                anchorKey = null
            )
        )
    )
}
