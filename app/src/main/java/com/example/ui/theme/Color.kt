package com.example.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

object NovaColors {
    // Core surfaces & borders — LUMA design language v2 (app screens, nav, demo card only)
    var isDarkTheme: Boolean by mutableStateOf(true)
    var Bg: Color by mutableStateOf(Color(0xFF000000))
    var Screen: Color by mutableStateOf(Color(0xFF000000))
    var Surface1: Color by mutableStateOf(Color(0xFF1C1C1E))
    var Surface2: Color by mutableStateOf(Color(0xFF2C2C2E))
    var Surface3: Color by mutableStateOf(Color(0xFF3A3A3C))
    var Fill: Color by mutableStateOf(Color(0x3D787880))           // rgba(120,120,128,0.24)
    var SwitchTrackOff: Color by mutableStateOf(Color(0x52787880)) // rgba(120,120,128,0.32)
    var SegSelected: Color by mutableStateOf(Color(0xFF636366))
    var Line: Color by mutableStateOf(Color(0x80545458))           // rgba(84,84,88,0.50)
    var Line2: Color by mutableStateOf(Color(0xB3545458))          // rgba(84,84,88,0.70)

    // Text & ink
    var Fg: Color by mutableStateOf(Color(0xFFFFFFFF))
    var Fg2: Color by mutableStateOf(Color(0x9EEBEBF5))            // rgba(235,235,245,0.62)
    var Fg3: Color by mutableStateOf(Color(0x5CEBEBF5))            // rgba(235,235,245,0.36)
    val Ink = Color(0xFF050505)
    val Paper = Color(0xFFFFFFFF)

    // LUMA v2 App UI accent & semantic tokens (scoped to app screens, never alters Live Capsule)
    val AppAccent = Color(0xFF0A84FF)
    val AppAccentSoft = Color(0x290A84FF) // rgba(10,132,255,0.16)
    val AppGreen = Color(0xFF30D158)
    val AppWarn = Color(0xFFFF9F0A)
    val AppCrit = Color(0xFFFF453A)
    var NavPillBg: Color by mutableStateOf(Color(0xF0222224))      // rgba(34,34,36,0.94)
    var NavPillBorder: Color by mutableStateOf(Color(0x29FFFFFF))  // rgba(255,255,255,0.16)
    var NavActivePill: Color by mutableStateOf(Color(0x1FFFFFFF))
    var BackBtnBg: Color by mutableStateOf(Color(0x8C3A3A3C))      // rgba(58,58,60,0.55)
    var BackBtnBorder: Color by mutableStateOf(Color(0x24FFFFFF))  // rgba(255,255,255,0.14)

    // Semantic status colors (used by Live Capsule & activity views — preserved)
    val DefaultLive = Color(0xFF4ADE80)
    // Changing this recolours every "live" green element at once (Customize > Live Capsule accent)
    var Live: Color by mutableStateOf(DefaultLive)
    val Warn = Color(0xFFFFB020)
    val Crit = Color(0xFFFF4D4F)
    val Link = Color(0xFF6CB6FF)

    // Live Capsule backgrounds (always dark, unchanged by app light/dark theme)
    val IslandObsidian = Color(0xFF000000)
    val IslandGraphite = Color(0xFF1E2025)
    val IslandGlass = Color(0xFF161A22)

    // Stagebox & overlays
    val StageBg = Color(0xFF101215)
    val StageFace = Color(0xFF555C66)
    var NavGlass: Color by mutableStateOf(Color(0xF0222224))
    val SwitchThumbOff = Color(0xFFFFFFFF)
    var SliderThumbBorder: Color by mutableStateOf(Color(0xFF2A2E33))

    fun applyTheme(darkTheme: Boolean) {
        if (isDarkTheme == darkTheme && Bg == if (darkTheme) Color(0xFF000000) else Color(0xFFFFFFFF)) return
        isDarkTheme = darkTheme
        if (darkTheme) {
            Bg = Color(0xFF000000)
            Screen = Color(0xFF000000)
            Surface1 = Color(0xFF1C1C1E)
            Surface2 = Color(0xFF2C2C2E)
            Surface3 = Color(0xFF3A3A3C)
            Fill = Color(0x3D787880)
            SwitchTrackOff = Color(0x52787880)
            SegSelected = Color(0xFF636366)
            Line = Color(0x80545458)
            Line2 = Color(0xB3545458)
            Fg = Color(0xFFFFFFFF)
            Fg2 = Color(0x9EEBEBF5)
            Fg3 = Color(0x5CEBEBF5)
            NavPillBg = Color(0xF0222224)
            NavPillBorder = Color(0x29FFFFFF)
            NavActivePill = Color(0x1FFFFFFF)
            BackBtnBg = Color(0x8C3A3A3C)
            BackBtnBorder = Color(0x24FFFFFF)
            NavGlass = Color(0xF0222224)
            SliderThumbBorder = Color(0xFF2A2E33)
        } else {
            Bg = Color(0xFFFFFFFF)
            Screen = Color(0xFFFFFFFF)
            Surface1 = Color(0xFFF2F2F7)
            Surface2 = Color(0xFFE5E5EA)
            Surface3 = Color(0xFFD1D1D6)
            Fill = Color(0x1F787880)
            SwitchTrackOff = Color(0x33787880)
            SegSelected = Color(0xFFFFFFFF)
            Line = Color(0x333C3C43)
            Line2 = Color(0x4D3C3C43)
            Fg = Color(0xFF000000)
            Fg2 = Color(0x993C3C43)
            Fg3 = Color(0x5C3C3C43)
            NavPillBg = Color(0xF2F9F9FB)
            NavPillBorder = Color(0x1F000000)
            NavActivePill = Color(0x14000000)
            BackBtnBg = Color(0x1F787880)
            BackBtnBorder = Color(0x14000000)
            NavGlass = Color(0xF2F9F9FB)
            SliderThumbBorder = Color(0xFFD1D1D6)
        }
    }

    // Activity-specific exact colors from HTML CSS
    val CallGreen = Color(0xFF3FF06F)
    val AcceptGreen = Color(0xFF22B455)
    val DeclineRed = Color(0xFFE5383B)
    val VideoEndRed = Color(0xFFFF3B30)
    val NavExitRed = Color(0xFFE5252A)
    val NavGreenNow = Color(0xFF12A345)
    val NavGreenThen = Color(0xFF08702C)
    val NavTurnBlue = Color(0xFF4DA3FF)
    val NavDistBlue = Color(0xFF6CBCFF)
    val PinCoral = Color(0xFFFF6B57)
    val DndPurple = Color(0xFFB4A2FF)
    val WorkoutLime = Color(0xFFA6F03A)
    val WorkoutCyan = Color(0xFF41B8FF)
    val WorkoutDialCyan = Color(0xFF17B6FF)
    val RainBlue = Color(0xFF4CC3FF)
    val RainBarTop = Color(0xFF6FD0FF)
    val RainBarBottom = Color(0xFF2566D8)
    val AvatarSlate = Color(0xFF35506B)
    val DarkBtn = Color(0xFF242427)
    val DeliveryTrackOff = Color(0xFF2A2A2D)
    val DeliveryInk = Color(0xFF14110F)
    val VoiceOrange = Color(0xFFFF9A3C)
    val VoiceGreen = Color(0xFF4CF07A)
    val BackdropHome = Color(0xFF24343C)
    val BackdropRead = Color(0xFFECE8DF)
    val BackdropReadInk = Color(0xFF1C1B18)
    val BackdropReadSub = Color(0xFF3B3933)
    val BackdropReadMuted = Color(0xFF77736A)

    // Group 1 privacy & system indicator colors from HTML CSS
    val CamGreen = Color(0xFF34C759)
    val MicOrange = Color(0xFFFF9F0A)
    val TorchYellow = Color(0xFFFFD60A)
    val AirOrange = Color(0xFFFF9F0A)
    val FocusViolet = Color(0xFFA78BFA)

    // Group 2 rides & travel indicator colors
    val RideAmber = Color(0xFFFFC83D)
    val FlightSky = Color(0xFF4CC3FF)
    val TransitMint = Color(0xFF34D399)

    // Group 3 accessories & sharing indicator colors
    val EarbudsCyan = Color(0xFF5EE0C1)
    val TransferBlue = Color(0xFF6CB6FF)
    val CastIndigo = Color(0xFF8B9CFF)
    val CarEmerald = Color(0xFF4ADE80)
    val WatchTeal = Color(0xFF38BDF8)
}
