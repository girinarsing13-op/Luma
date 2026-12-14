package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.NovaColors

private sealed interface IconPrim {
    data class StrokePath(val d: String, val sw: Float = 1.7f) : IconPrim
    data class FillPath(val d: String, val evenOdd: Boolean = false) : IconPrim
    data class StrokeCircle(val cx: Float, val cy: Float, val r: Float, val sw: Float = 1.7f) : IconPrim
    data class FillCircle(val cx: Float, val cy: Float, val r: Float) : IconPrim
    data class StrokeRoundRect(val x: Float, val y: Float, val w: Float, val h: Float, val rx: Float, val sw: Float = 1.7f, val rotDeg: Float = 0f, val rotCx: Float = 0f, val rotCy: Float = 0f) : IconPrim
    data class FillRoundRect(val x: Float, val y: Float, val w: Float, val h: Float, val rx: Float) : IconPrim
}

private val ICON_PRIMS: Map<String, List<IconPrim>> = mapOf(
    "home" to listOf(IconPrim.StrokePath("M4 10.5 12 4l8 6.5V19a1 1 0 0 1-1 1h-4.5v-5.5h-5V20H5a1 1 0 0 1-1-1z")),
    "pulse" to listOf(IconPrim.StrokePath("M3 12h4l2.5-6.5 5 13L17 12h4")),
    "sliders" to listOf(
        IconPrim.StrokePath("M4 7h9m5 0h2M4 17h2m5 0h9"),
        IconPrim.StrokeCircle(15.5f, 7f, 2.5f),
        IconPrim.StrokeCircle(8.5f, 17f, 2.5f)
    ),
    "gear" to listOf(
        IconPrim.StrokeCircle(12f, 12f, 3f),
        IconPrim.StrokePath("M12 3v2.5M12 18.5V21M3 12h2.5M18.5 12H21M5.6 5.6l1.8 1.8M16.6 16.6l1.8 1.8M18.4 5.6l-1.8 1.8M7.4 16.6l-1.8 1.8"),
        IconPrim.StrokeCircle(12f, 12f, 6.6f)
    ),
    "bell" to listOf(IconPrim.StrokePath("M6 10a6 6 0 0 1 12 0c0 4.5 1.5 6 2 6.5H4c.5-.5 2-2 2-6.5M10 19.5a2.2 2.2 0 0 0 4 0")),
    "chat" to listOf(IconPrim.StrokePath("M4 6.5A2.5 2.5 0 0 1 6.5 4h11A2.5 2.5 0 0 1 20 6.5v7a2.5 2.5 0 0 1-2.5 2.5H10l-5 4v-4.2a2.5 2.5 0 0 1-1-2z")),
    "music" to listOf(
        IconPrim.StrokePath("M9 17.5V6l10-2v11.5"),
        IconPrim.StrokeCircle(6.5f, 17.5f, 2.5f),
        IconPrim.StrokeCircle(16.5f, 15.5f, 2.5f)
    ),
    "phone" to listOf(IconPrim.StrokePath("M6 4h3l1.8 4.5-2.3 1.7a12 12 0 0 0 5.3 5.3l1.7-2.3L20 15v3a2 2 0 0 1-2 2A14 14 0 0 1 4 6a2 2 0 0 1 2-2z")),
    "hangup" to listOf(IconPrim.StrokePath("M3 14.5c0-2 4-5 9-5s9 3 9 5l-1 2.5-4.5-1.2V13a12 12 0 0 0-7 0v2.800L4 17z")),
    "bolt" to listOf(IconPrim.FillPath("M13.5 2 5 13.500h5.5L9.500 22 19 9.8h-6z")),
    "battery" to listOf(
        IconPrim.StrokeRoundRect(3f, 8f, 16f, 9f, 2.5f),
        IconPrim.StrokePath("M21.500 11v3M6.500 11v3")
    ),
    "timer" to listOf(
        IconPrim.StrokeCircle(12f, 13.5f, 7.5f),
        IconPrim.StrokePath("M12 9.500v4l2.500 1.500M9.500 3h5")
    ),
    "stopwatch" to listOf(
        IconPrim.StrokeCircle(12f, 13.5f, 7.5f),
        IconPrim.StrokePath("M12 13.500 15 10M10 3h4M12 3v3M18 6.500 19.500 5")
    ),
    "wireless" to listOf(
        IconPrim.FillCircle(12f, 12f, 2f),
        IconPrim.StrokePath("M8.300 15.700a5.2 5.2 0 0 1 0-7.4M15.7 8.300a5.200 5.200 0 0 1 0 7.400M5.500 18.500a9.200 9.200 0 0 1 0-13M18.500 5.500a9.200 9.200 0 0 1 0 13")
    ),
    "headphones" to listOf(
        IconPrim.StrokePath("M4 17v-5a8 8 0 0 1 16 0v5"),
        IconPrim.StrokeRoundRect(4f, 14f, 4f, 6f, 1.8f),
        IconPrim.StrokeRoundRect(16f, 14f, 4f, 6f, 1.8f)
    ),
    "record" to listOf(
        IconPrim.StrokeCircle(12f, 12f, 8f),
        IconPrim.FillCircle(12f, 12f, 3.5f)
    ),
    "mic" to listOf(
        IconPrim.StrokeRoundRect(9f, 3f, 6f, 11f, 3f),
        IconPrim.StrokePath("M5.500 11a6.500 6.500 0 0 0 13 0M12 17.500V21")
    ),
    "micoff" to listOf(IconPrim.StrokePath("M9 9v2a3 3 0 0 0 4.500 2.600M15 10V6a3 3 0 0 0-5.800-1M5.500 11a6.500 6.500 0 0 0 10 5.500M12 17.500V21M4 4l16 16")),
    "speaker" to listOf(IconPrim.StrokePath("M4 9.500v5h3.500L12 19V5L7.500 9.500zM15.500 9a4 4 0 0 1 0 6M18 6.500a8 8 0 0 1 0 11")),
    "play" to listOf(IconPrim.FillPath("M7.500 5.200v13.600a1 1 0 0 0 1.500.9l10.600-6.800a1 1 0 0 0 0-1.700L9 4.300a1 1 0 0 0-1.500.9z")),
    "pause" to listOf(
        IconPrim.FillRoundRect(6.5f, 5f, 4f, 14f, 1.3f),
        IconPrim.FillRoundRect(13.5f, 5f, 4f, 14f, 1.3f)
    ),
    "next" to listOf(IconPrim.FillPath("M5 6.500v11l8-5.500zM12.500 6.500v11l8-5.500z")),
    "prev" to listOf(IconPrim.FillPath("M19 6.500v11L11 12zM11.500 6.500v11L3.500 12z")),
    "stop" to listOf(IconPrim.FillRoundRect(6.5f, 6.5f, 11f, 11f, 2.5f)),
    "right" to listOf(IconPrim.StrokePath("m9 5 7 7-7 7")),
    "left" to listOf(IconPrim.StrokePath("m15 5-7 7 7 7")),
    "check" to listOf(IconPrim.StrokePath("m5 12.500 4.500 4.500L19 7.500")),
    "x" to listOf(IconPrim.StrokePath("M6 6l12 12M18 6 6 18")),
    "plus" to listOf(IconPrim.StrokePath("M12 6v12M6 12h12", 2.2f)),
    "minus" to listOf(IconPrim.StrokePath("M6 12h12", 2.2f)),
    "layers" to listOf(IconPrim.StrokePath("m12 4 9 4.500-9 4.500-9-4.500zM4 13l8 4 8-4M4 17l8 4 8-4")),
    "shield" to listOf(IconPrim.StrokePath("M12 3 5 6v5c0 4.500 3 8.200 7 10 4-1.800 7-5.500 7-10V6z")),
    "search" to listOf(
        IconPrim.StrokeCircle(11f, 11f, 6.5f),
        IconPrim.StrokePath("m16 16 4.500 4.500")
    ),
    "eye" to listOf(
        IconPrim.StrokePath("M2.500 12S6 5.500 12 5.500 21.500 12 21.500 12 18 18.500 12 18.500 2.500 12 2.500 12z"),
        IconPrim.StrokeCircle(12f, 12f, 3f)
    ),
    "info" to listOf(
        IconPrim.StrokeCircle(12f, 12f, 8.5f),
        IconPrim.StrokePath("M12 11v5M12 7.800v.2")
    ),
    "replay" to listOf(IconPrim.StrokePath("M4.500 12a7.500 7.500 0 1 0 2.4-5.500M6.500 3v4h4")),
    "wrench" to listOf(IconPrim.StrokePath("M14.500 5.500a4.500 4.500 0 0 0-5.600 5.8L4 16.200 7.800 20l4.9-4.9a4.500 4.500 0 0 0 5.800-5.600l-3 3-3-.9-.9-3z")),
    "power" to listOf(IconPrim.StrokePath("M12 3.500v8M7 6.500a8 8 0 1 0 10 0")),
    "grid" to listOf(
        IconPrim.StrokeRoundRect(4f, 4f, 6.5f, 6.5f, 2f),
        IconPrim.StrokeRoundRect(13.5f, 4f, 6.5f, 6.5f, 2f),
        IconPrim.StrokeRoundRect(4f, 13.5f, 6.5f, 6.5f, 2f),
        IconPrim.StrokeRoundRect(13.5f, 13.5f, 6.5f, 6.5f, 2f)
    ),
    "expand" to listOf(IconPrim.StrokePath("M14 4h6v6M10 20H4v-6M20 4l-6.500 6.500M4 20l6.500-6.500")),
    "moon" to listOf(IconPrim.StrokePath("M19.500 14.500A8 8 0 0 1 9.500 4.500a8 8 0 1 0 10 10z")),
    "flag" to listOf(IconPrim.StrokePath("M6 21V4h11l-2.500 4L17 12H6")),
    "phonefill" to listOf(IconPrim.FillPath("M6.2 3h2.6c.5 0 .9.3 1.1.8l1.5 3.9c.2.5 0 1-.4 1.3l-1.9 1.5a12.4 12.4 0 0 0 4.4 4.4l1.5-1.9c.3-.4.8-.6 1.3-.4l3.9 1.5c.5.2.8.6.8 1.1v2.6c0 1.8-1.5 3.2-3.3 3.1C9.9 20.3 3.7 14.1 3.1 6.3 3 4.5 4.4 3 6.2 3z")),
    "stopfill" to listOf(IconPrim.FillRoundRect(5f, 5f, 14f, 14f, 4.5f)),
    "micfill" to listOf(
        IconPrim.FillRoundRect(8.5f, 2.5f, 7f, 12f, 3.5f),
        IconPrim.StrokePath("M5.500 11a6.500 6.500 0 0 0 13 0M12 17.500V21M9 21h6", 2.2f)
    ),
    "video" to listOf(
        IconPrim.FillRoundRect(2.5f, 6f, 13.5f, 12f, 3.5f),
        IconPrim.FillPath("m17.500 10.300 3-2.100a.7.7 0 0 1 1.100.6v6.4a.7.7 0 0 1-1.100.6l-3-2.100z")
    ),
    "videooff" to listOf(IconPrim.StrokePath("M4 4l16 16M10 6h3a3 3 0 0 1 3 3v3m0 5.500c-.4.300-.9.500-1.500.5h-9a3 3 0 0 1-3-3V9a3 3 0 0 1 1.700-2.700M17.500 10.500 21 8.500v7")),
    "pin" to listOf(IconPrim.FillPath("M12 2a7.500 7.500 0 0 0-7.500 7.500c0 5.200 5.700 10.800 6.900 11.900a.9.9 0 0 0 1.200 0c1.200-1.100 6.900-6.700 6.900-11.9A7.500 7.500 0 0 0 12 2zm0 4.600a2.900 2.900 0 1 1 0 5.800 2.900 2.900 0 0 1 0-5.800z", evenOdd = true)),
    "navup" to listOf(IconPrim.StrokePath("M12 20.500V4.500M5.500 11 12 4.500l6.500 6.500", 2.6f)),
    "turnr" to listOf(IconPrim.StrokePath("M6 20.500V12a3 3 0 0 1 3-3h9.500M13.500 3.500 19 9l-5.500 5.500", 2.6f)),
    "turnl" to listOf(IconPrim.StrokePath("M18 20.500V12a3 3 0 0 0-3-3H5.500M10.500 3.500 5 9l5.500 5.500", 2.6f)),
    "soundoff" to listOf(IconPrim.StrokePath("M4 9.500h3.500L12 5.500v13l-4.500-4H4zM16 9.500l5 5M21 9.500l-5 5", 2.0f)),
    "belloff" to listOf(IconPrim.StrokePath("M6 10a6 6 0 0 1 9.500-4.9M18 10.500c0 4 1.500 5.500 2 6H8M4 16.500c.5-.5 2-2 2-6.5M10 19.500a2.2 2.2 0 0 0 4 0M4 3.500l16 17")),
    "vibrate" to listOf(
        IconPrim.StrokeRoundRect(8f, 4f, 8f, 16f, 2.2f),
        IconPrim.StrokePath("M4.500 8.500 3 10l1.500 2L3 14l1.500 1.500M19.500 8.500 21 10l-1.500 2 1.500 2-1.500 1.500")
    ),
    "phonemissed" to listOf(IconPrim.StrokePath("M6 4h3l1.800 4.500-2.3 1.700a12 12 0 0 0 5.300 5.300l1.700-2.3L20 15v3a2 2 0 0 1-2 2A14 14 0 0 1 4 6a2 2 0 0 1 2-2zM14.500 4l5 5M19.500 4l-5 5")),
    "lock" to listOf(
        IconPrim.FillRoundRect(5f, 10.5f, 14f, 10.5f, 2.8f),
        IconPrim.StrokePath("M8 10.500V8a4 4 0 0 1 8 0v2.500", 2.4f)
    ),
    "face" to listOf(IconPrim.StrokePath("M4 8V6a2 2 0 0 1 2-2h2M16 4h2a2 2 0 0 1 2 2v2M20 16v2a2 2 0 0 1-2 2h-2M8 20H6a2 2 0 0 1-2-2v-2M9 9.500v1.500M15 9.500v1.500M12 9.500v3.500h-1M9 15.500q3 2.500 6 0")),
    "send" to listOf(IconPrim.StrokePath("M12 19.500V5M5.500 11.500 12 5l6.500 6.500", 2.6f)),
    "target" to listOf(
        IconPrim.StrokeCircle(12f, 12f, 7f),
        IconPrim.StrokeCircle(12f, 12f, 2f),
        IconPrim.StrokePath("M12 2v3M12 19v3M2 12h3M19 12h3")
    ),
    "list" to listOf(
        IconPrim.StrokeRoundRect(5f, 3.5f, 14f, 17f, 3f),
        IconPrim.StrokePath("M8.500 8.500h.1M11.500 8.500h4M8.500 12h.1M11.500 12h4M8.500 15.500h.1M11.500 15.500h4")
    ),
    "store" to listOf(IconPrim.StrokePath("M4 9.500 5.500 4h13L20 9.500a2.700 2.700 0 0 1-5.300 0 2.700 2.700 0 0 1-5.4 0 2.700 2.700 0 0 1-5.300 0zM5.500 12.500V20h13v-7.500M10 20v-4h4v4")),
    "car" to listOf(IconPrim.StrokePath("M5 17.500H4v-5l2-5.500a2 2 0 0 1 1.900-1.300h8.2A2 2 0 0 1 18 7l2 5.500v5h-1M4.500 12.500h15M8 17.500h8M7 15h1.500M15.500 15H17M6 17.500V20M18 17.500V20")),
    "bag" to listOf(IconPrim.StrokePath("M5.500 8h13l-1 12h-11zM9 10V7a3 3 0 0 1 6 0v3")),
    "rotate" to listOf(
        IconPrim.StrokeRoundRect(8f, 3f, 8f, 13f, 2.5f, rotDeg = 45f, rotCx = 12f, rotCy = 9.5f),
        IconPrim.StrokePath("M4 15a8 8 0 0 0 7 6m0 0-2.500-2.500M11 21l-2.500 1.500")
    ),
    "alarm" to listOf(
        IconPrim.StrokeCircle(12f, 13f, 7.5f),
        IconPrim.StrokePath("M12 9v4l2.800 1.800M3.500 6.500 7 3.500M20.500 6.500 17 3.500")
    ),
    "snooze" to listOf(IconPrim.StrokePath("M5 11h7l-7 8h7M14 5h5.500L14 11h5.500", 2.2f)),
    "download" to listOf(IconPrim.StrokePath("M12 4v12M6.500 11 12 16.500 17.500 11M5 20h14", 2.2f)),
    "hotspot" to listOf(
        IconPrim.FillCircle(12f, 12f, 2.2f),
        IconPrim.StrokePath("M8.500 15.800a5.200 5.200 0 0 1 0-7.600M15.500 8.200a5.200 5.200 0 0 1 0 7.600M5.200 19a9.700 9.700 0 0 1 0-14M18.800 5a9.700 9.700 0 0 1 0 14")
    ),
    "wifi" to listOf(
        IconPrim.FillCircle(12f, 18.5f, 1.8f),
        IconPrim.StrokePath("M8.500 14.800a5.200 5.200 0 0 1 7 0M5.200 11.400a9.800 9.800 0 0 1 13.600 0M2.500 8.200a14 14 0 0 1 19 0", 1.9f)
    ),
    "wifioff" to listOf(
        IconPrim.FillCircle(12f, 18.5f, 1.8f),
        IconPrim.StrokePath("M8.500 14.800a5.200 5.200 0 0 1 7 0M5.200 11.400a9.800 9.800 0 0 1 4.800-2.500M14.800 9.100a9.800 9.800 0 0 1 4 2.300M3.500 3.500l17 17", 1.9f)
    ),
    "nointernet" to listOf(
        IconPrim.StrokeCircle(12f, 12f, 8.5f, 1.8f),
        IconPrim.StrokePath("M3.800 12h16.400M12 3.500a12 12 0 0 1 0 17M12 3.500a12 12 0 0 0 0 17M4 4l16 16", 1.8f)
    ),
    "dumbbell" to listOf(IconPrim.StrokePath("M4 9v6M7 7v10M17 7v10M20 9v6M7 12h10", 2.3f)),
    "umbrella" to listOf(
        IconPrim.FillPath("M12 3a9.500 9.500 0 0 1 9.500 9.500h-19A9.500 9.500 0 0 1 12 3z"),
        IconPrim.StrokePath("M12 12v6.500a2 2 0 0 1-4 0", 1.9f)
    ),
    "ball" to listOf(
        IconPrim.StrokeCircle(12f, 12f, 8.5f),
        IconPrim.StrokePath("m12 8.500 3.300 2.400-1.300 3.900h-4l-1.300-3.900zM12 8.500V3.500M15.300 10.900l4.800-1.600M14 14.800l3 4.100M10 14.800l-3 4.100M8.700 10.900 3.900 9.300")
    ),
    "heart" to listOf(
        IconPrim.StrokePath("M12 20.2C12 20.2 4 14.9 4 9.2A4.5 4.5 0 0 1 12 6.4a4.5 4.5 0 0 1 8 2.8c0 5.7-8 11-8 11z", 1.9f)
    ),
    "heartfill" to listOf(
        IconPrim.FillPath("M12 20.2C12 20.2 4 14.9 4 9.2A4.5 4.5 0 0 1 12 6.4a4.5 4.5 0 0 1 8 2.8c0 5.7-8 11-8 11z")
    ),
    "lyrics" to listOf(
        IconPrim.StrokePath("M4 6h11M4 11h16M4 16h12M18 5v9.5", 1.8f),
        IconPrim.FillCircle(16.2f, 15.2f, 2.0f)
    ),
    "volume" to listOf(
        IconPrim.StrokePath("M4 9.500v5h3.500L12 19V5L7.500 9.500zM15.500 9a4 4 0 0 1 0 6M18 6.500a8 8 0 0 1 0 11", 1.85f)
    ),
    "arrowup" to listOf(
        IconPrim.StrokePath("m6 15 6-6 6 6", 2.0f)
    ),
    "arrowdown" to listOf(
        IconPrim.StrokePath("m6 9 6 6 6-6", 2.0f)
    ),
    "trophy" to listOf(
        IconPrim.StrokePath("M7 4h10v5a5 5 0 0 1-10 0V4zM7 6H4v2a3 3 0 0 0 3 3M17 6h3v2a3 3 0 0 1-3 3M12 14v4M8 20h8", 1.8f)
    ),
    "camera" to listOf(
        IconPrim.StrokePath("M4 8.500h3l1.500-2.500h7L17 8.500h3v10H4z"),
        IconPrim.StrokeCircle(12f, 13.5f, 3.3f)
    ),
    "torch" to listOf(
        IconPrim.StrokePath("M8 3h8l-1.500 6h-5zM10 9v3.500L9 20h6l-1-7.500V9")
    ),
    "plane" to listOf(
        IconPrim.FillPath("M21 15.500v-1.800L13.500 9V4.500a1.500 1.500 0 0 0-3 0V9L3 13.700v1.800l7.500-2.200V18l-2 1.500V21l3.500-1 3.500 1v-1.500l-2-1.500v-4.700z")
    ),
    "nfc" to listOf(
        IconPrim.StrokePath("M8 6.500a8 8 0 0 1 0 11M12 4.500a11.500 11.500 0 0 1 0 15M16 2.500a15 15 0 0 1 0 19"),
        IconPrim.FillCircle(4.5f, 12f, 1.3f)
    ),
    "train" to listOf(
        IconPrim.StrokeRoundRect(5.5f, 3.5f, 13f, 14f, 3f),
        IconPrim.StrokePath("M5.500 11h13M8.500 17.500 6.500 21M15.500 17.500 17.500 21M8 20h8"),
        IconPrim.FillCircle(9f, 14.3f, 1.1f),
        IconPrim.FillCircle(15f, 14.3f, 1.1f)
    ),
    "earbuds" to listOf(
        IconPrim.StrokeCircle(7.2f, 9f, 3.2f),
        IconPrim.StrokePath("M7.200 12.200V19.500", 2.0f),
        IconPrim.StrokeCircle(16.8f, 9f, 3.2f),
        IconPrim.StrokePath("M16.800 12.200V19.500", 2.0f)
    ),
    "transfer" to listOf(
        IconPrim.StrokePath("M7 16V4M4 7l3-3 3 3M17 8v12M14 17l3 3 3-3", 2.0f)
    ),
    "cast" to listOf(
        IconPrim.StrokePath("M3 8V6a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-5", 1.8f),
        IconPrim.FillCircle(4.2f, 19.2f, 1.3f),
        IconPrim.StrokePath("M3 15.500a5.200 5.200 0 0 1 5.200 5.200M3 11.800a9 9 0 0 1 9 9", 1.8f)
    ),
    "watch" to listOf(
        IconPrim.StrokeRoundRect(7f, 6.5f, 10f, 11f, 2.8f),
        IconPrim.StrokePath("M9.500 6.500V3h5v3.500M9.500 17.500V21h5v-3.500M12 10v2.500l1.800 1")
    ),
    "uturn" to listOf(
        IconPrim.StrokePath("M16.500 20V9.500a4.500 4.500 0 0 0-9 0V18M4 14.500 7.500 18 11 14.500", 2.5f)
    ),
    "slightr" to listOf(
        IconPrim.StrokePath("M9 20.500V13.500a4 4 0 0 1 1.2-2.8L16.500 4.500M11 4.500h5.500V10", 2.5f)
    ),
    "slightl" to listOf(
        IconPrim.StrokePath("M15 20.500V13.500a4 4 0 0 0-1.2-2.8L7.500 4.500M13 4.500H7.500V10", 2.5f)
    ),
    "sharpr" to listOf(
        IconPrim.StrokePath("M7.500 20.500V7.500a2.500 2.500 0 0 1 4.2-1.8L18 12.500M18 7.500v5h-5", 2.5f)
    ),
    "sharpl" to listOf(
        IconPrim.StrokePath("M16.500 20.500V7.500a2.500 2.500 0 0 0-4.2-1.8L6 12.500M6 7.500v5h5", 2.5f)
    ),
    "volumedown" to listOf(
        IconPrim.StrokePath("M4 9.500v5h3.500L12 19V5L7.500 9.500zM15.500 12h4.500", 1.9f)
    ),
    "volumeup" to listOf(
        IconPrim.StrokePath("M4 9.500v5h3.500L12 19V5L7.500 9.500zM15.500 12h5M18 9.500v5", 1.9f)
    ),
    "share" to listOf(
        IconPrim.StrokePath("M12 15V4M8 8l4-4 4 4M5 13v5a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-5", 1.9f)
    ),
    "map" to listOf(
        IconPrim.StrokePath("M3.500 6.500 9 4l6 2.500L20.500 4v13.500L15 20l-6-2.500L3.500 20zM9 4v13.500M15 6.500V20", 1.85f)
    )
)

private val parsedPathCache = mutableMapOf<String, Path>()

private fun parseCachedPath(d: String, evenOdd: Boolean = false): Path {
    val key = if (evenOdd) "EO:$d" else d
    return parsedPathCache.getOrPut(key) {
        PathParser().parsePathString(d).toPath().apply {
            if (evenOdd) fillType = PathFillType.EvenOdd
        }
    }
}

@Composable
fun NovaIcon(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = NovaColors.Fg,
    strokeWidthOverride: Float? = null,
    contentDescription: String? = null
) {
    val prims = remember(name) { ICON_PRIMS[name].orEmpty() }
    val semMod = if (contentDescription != null) {
        modifier.size(size).semantics { this.contentDescription = contentDescription }
    } else {
        modifier.size(size)
    }
    Canvas(modifier = semMod) {
        val k = this.size.minDimension / 24f
        scale(k, k, Offset.Zero) {
            drawIconPrims(prims, tint, strokeWidthOverride)
        }
    }
}

private fun DrawScope.drawIconPrims(prims: List<IconPrim>, tint: Color, swOverride: Float?) {
    for (p in prims) {
        when (p) {
            is IconPrim.StrokePath -> drawPath(
                path = parseCachedPath(p.d),
                color = tint,
                style = Stroke(width = swOverride ?: p.sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            is IconPrim.FillPath -> drawPath(
                path = parseCachedPath(p.d, p.evenOdd),
                color = tint,
                style = Fill
            )
            is IconPrim.StrokeCircle -> drawCircle(
                color = tint,
                radius = p.r,
                center = Offset(p.cx, p.cy),
                style = Stroke(width = swOverride ?: p.sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            is IconPrim.FillCircle -> drawCircle(
                color = tint,
                radius = p.r,
                center = Offset(p.cx, p.cy)
            )
            is IconPrim.StrokeRoundRect -> {
                if (p.rotDeg != 0f) {
                    rotate(p.rotDeg, Offset(p.rotCx, p.rotCy)) {
                        drawRoundRect(
                            color = tint,
                            topLeft = Offset(p.x, p.y),
                            size = Size(p.w, p.h),
                            cornerRadius = CornerRadius(p.rx, p.rx),
                            style = Stroke(width = swOverride ?: p.sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                } else {
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(p.x, p.y),
                        size = Size(p.w, p.h),
                        cornerRadius = CornerRadius(p.rx, p.rx),
                        style = Stroke(width = swOverride ?: p.sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
            is IconPrim.FillRoundRect -> drawRoundRect(
                color = tint,
                topLeft = Offset(p.x, p.y),
                size = Size(p.w, p.h),
                cornerRadius = CornerRadius(p.rx, p.rx)
            )
        }
    }
}

private val DOT_GLYPHS: Map<Char, List<String>> = mapOf(
    '0' to "01110 10001 10011 10101 11001 10001 01110",
    '1' to "00100 01100 00100 00100 00100 00100 01110",
    '2' to "01110 10001 00001 00010 00100 01000 11111",
    '3' to "11110 00001 00001 01110 00001 00001 11110",
    '4' to "00010 00110 01010 10010 11111 00010 00010",
    '5' to "11111 10000 11110 00001 00001 10001 01110",
    '6' to "00110 01000 10000 11110 10001 10001 01110",
    '7' to "11111 00001 00010 00100 01000 01000 01000",
    '8' to "01110 10001 10001 01110 10001 10001 01110",
    '9' to "01110 10001 10001 01111 00001 00010 01100",
    ':' to "0 0 1 0 1 0 0",
    '.' to "0 0 0 0 0 0 1",
    ' ' to "00 00 00 00 00 00 00",
    '%' to "11001 11010 00010 00100 01000 01011 10011",
    'N' to "10001 11001 11001 10101 10011 10011 10001",
    'O' to "01110 10001 10001 10001 10001 10001 01110",
    'V' to "10001 10001 10001 10001 10001 01010 00100",
    'A' to "01110 10001 10001 11111 10001 10001 10001",
    'I' to "111 010 010 010 010 010 111",
    'S' to "01111 10000 10000 01110 00001 00001 11110",
    'L' to "10000 10000 10000 10000 10000 10000 11111",
    'D' to "11110 10001 10001 10001 10001 10001 11110",
    'U' to "10001 10001 10001 10001 10001 10001 01110",
    'M' to "10001 11011 10101 10101 10001 10001 10001",
    'R' to "11110 10001 10001 11110 10100 10010 10001"
).mapValues { it.value.split(" ") }

@Composable
fun DotMatrixText(
    text: String,
    height: Dp,
    color: Color = NovaColors.Fg,
    modifier: Modifier = Modifier,
    contentDescription: String? = text
) {
    val totalUnitsWidth = remember(text) {
        var x = 0f
        for (ch in text) {
            val g = DOT_GLYPHS[ch] ?: DOT_GLYPHS[' ']!!
            x += g[0].length * 10f + 11f
        }
        (x - 11f).coerceAtLeast(1f)
    }
    val aspect = totalUnitsWidth / 70f
    val calcWidth = height * aspect
    Canvas(
        modifier = modifier
            .width(calcWidth)
            .height(height)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription }
    ) {
        val k = size.height / 70f
        var x = 0f
        for (ch in text) {
            val g = DOT_GLYPHS[ch] ?: DOT_GLYPHS[' ']!!
            for (r in g.indices) {
                val row = g[r]
                for (c in row.indices) {
                    if (row[c] == '1') {
                        drawCircle(
                            color = color,
                            radius = 4.1f * k,
                            center = Offset((x + c * 10f + 5f) * k, (r * 10f + 5f) * k)
                        )
                    }
                }
            }
            x += g[0].length * 10f + 11f
        }
    }
}
