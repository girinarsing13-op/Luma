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
import com.example.ui.theme.InterDisplayFontFamily
import com.example.ui.theme.NovaColors

/* ==================== GROUP 2: TAXI AND RIDE ==================== */

@Composable
internal fun CompactRideContent(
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
    val arrived = if (isRealOverlay) d.realRideArrived else d.realRideArrived
    val accent = if (arrived) NovaColors.Live else NovaColors.RideAmber
    CompactSplitRow(
        h = h,
        padH = padH,
        cameraGap = camGap,
        left = {
            if (isRealOverlay && d.realAppIcon != null) {
                RealArtworkTile(d.realAppIcon, artSz, artSz * 0.32f, fallbackIcon = "car")
            } else {
                NovaIcon("car", size = iconSz, tint = accent)
            }
        },
        right = {
            if (isRealOverlay && locked && s.lockHide) {
                Text("Ride", color = accent, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            } else {
                val badge = when {
                    arrived -> "Arrived"
                    d.realRideMinutes != null -> "${d.realRideMinutes} min"
                    d.realRideProgress != null -> "${(d.realRideProgress * 100).toInt()}%"
                    !d.realRidePlate.isNullOrBlank() -> d.realRidePlate
                    !isRealOverlay -> "4 min"
                    else -> "Ride"
                }
                Text(
                    text = badge,
                    color = accent,
                    fontSize = txtSp.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    )
}

@Composable
internal fun RowScope.GlanceRideContent(
    d: ActivityData,
    s: NovaSettings,
    locked: Boolean,
    isRealOverlay: Boolean
) {
    val arrived = d.realRideArrived
    val accent = if (arrived) NovaColors.Live else NovaColors.RideAmber
    val iconSz = IslandDesignTokens.capsuleSafeArea(LocalGlanceHeightDp.current).maxIconSizeDp.dp
    if (isRealOverlay && d.realAppIcon != null) {
        RealArtworkTile(d.realAppIcon, iconSz, iconSz / 2f, fallbackIcon = "car")
    } else {
        IslandOrb("car", iconSz, accent)
    }
    if (isRealOverlay && locked && s.lockHide) {
        GlanceTexts(d.realAppName ?: "Taxi and ride", "Content hidden", Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
    } else {
        val title = ridePrimaryTitle(d, isRealOverlay)
        val sub = rideSecondaryLine(d, isRealOverlay)
        GlanceTexts(title, sub, Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
        val tailText = rideEtaPillText(d, isRealOverlay)
        if (tailText != null) {
            Text(tailText, color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun MediumRideContent(
    d: ActivityData,
    s: NovaSettings,
    ik: Float,
    tk: Float,
    locked: Boolean,
    isRealOverlay: Boolean
) {
    val arrived = d.realRideArrived
    val accent = if (arrived) NovaColors.Live else NovaColors.RideAmber
    val hidden = isRealOverlay && locked && s.lockHide
    val title = if (hidden) (d.realAppName ?: "Taxi and ride") else ridePrimaryTitle(d, isRealOverlay)
    val sub = if (hidden) "Content hidden" else rideSecondaryLine(d, isRealOverlay)
    val etaPill = if (hidden) null else rideEtaPillText(d, isRealOverlay)
    MediumRow(
        lead = {
            if (isRealOverlay && d.realAppIcon != null) {
                RealArtworkTile(d.realAppIcon, (44f * ik).dp, (13f * ik).dp, fallbackIcon = "car")
            } else {
                IslandOrb("car", (46f * ik).dp, accent)
            }
        },
        title = title,
        sub = sub,
        tk = tk,
        tail = etaPill?.let { pill ->
            {
                TravelStatusPill(text = pill, accent = accent, tk = tk)
            }
        }
    )
}

@Composable
internal fun ExpandedRideContent(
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
    val arrived = d.realRideArrived
    val accent = if (arrived) NovaColors.Live else NovaColors.RideAmber

    val driver = if (isRealOverlay) d.realRideDriver else (d.realRideDriver ?: "Aarav")
    val car = if (isRealOverlay) d.realRideCar else (d.realRideCar ?: "White Swift Dzire")
    val plate = if (isRealOverlay) d.realRidePlate else d.realRidePlate
    val minutes = if (isRealOverlay) d.realRideMinutes else (d.realRideMinutes ?: 4)
    val destination = if (isRealOverlay) d.realRideDestination else (d.realRideDestination ?: "Central Station")
    val progress = if (isRealOverlay) d.realRideProgress else (d.realRideProgress ?: 0.58f)

    val title = when {
        hidden -> d.realAppName ?: "Taxi and ride"
        arrived -> driver?.let { "$it arrived" } ?: "Driver arrived"
        minutes != null -> "Pickup in $minutes min"
        driver != null -> driver
        !d.realRideHeadline.isNullOrBlank() -> d.realRideHeadline
        else -> d.realAppName ?: "Taxi and ride"
    }
    val sub = when {
        hidden -> "Content hidden"
        else -> listOfNotNull(
            driver?.takeIf { !title.contains(it, ignoreCase = true) },
            car
        ).joinToString(" · ").ifBlank {
            d.realRideDetail?.takeIf { it != title } ?: d.realAppName.orEmpty()
        }
    }

    ExpHeader(
        lead = {
            if (isRealOverlay && d.realAppIcon != null) {
                RealArtworkTile(d.realAppIcon, (44f * ik).dp, (13f * ik).dp, fallbackIcon = "car")
            } else {
                IslandOrb("car", (46f * ik).dp, accent)
            }
        },
        title = title,
        sub = sub,
        tk = tk,
        tail = if (!hidden) {
            when {
                !plate.isNullOrBlank() -> {
                    { TravelPlateBadge(plate = plate, tk = tk) }
                }
                arrived -> {
                    { TravelStatusPill(text = "Arrived", accent = NovaColors.Live, tk = tk) }
                }
                minutes != null -> {
                    { TravelStatusPill(text = "$minutes min", accent = NovaColors.RideAmber, tk = tk) }
                }
                else -> null
            }
        } else null
    )

    if (!hidden) {
        if (progress != null) {
            TravelProgressBar(progress = progress, accent = accent)
        }
        val chips = buildList {
            if (arrived && !plate.isNullOrBlank()) add("Status" to "Arrived")
            else if (minutes != null && !plate.isNullOrBlank()) add("Pickup" to "$minutes min")
            if (!destination.isNullOrBlank()) add("Destination" to destination)
        }
        if (chips.isNotEmpty()) {
            TravelMetaRow(items = chips, accent = accent, tk = tk)
        }
    }

    if (fullControls && !hidden) {
        if (isRealOverlay) {
            TravelRealActionRow(
                actions = d.realRideActions,
                hasContentIntent = d.hasContentIntent,
                onAction = onAction
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IslandPillBtn(
                    label = if (arrived) "Reset ETA" else "Mark arrived",
                    modifier = Modifier.weight(1f)
                ) { onAction("ridetoggle", "") }
                IslandPillBtn("Dismiss", modifier = Modifier.weight(1f)) { onAction("dismiss", "") }
            }
        }
    }
}

private fun ridePrimaryTitle(d: ActivityData, isRealOverlay: Boolean): String {
    if (!isRealOverlay) {
        return if (d.realRideArrived) "Aarav arrived" else "Pickup in ${d.realRideMinutes ?: 4} min"
    }
    return when {
        d.realRideArrived -> d.realRideDriver?.let { "$it arrived" } ?: "Driver arrived"
        d.realRideMinutes != null -> "Pickup in ${d.realRideMinutes} min"
        !d.realRideDriver.isNullOrBlank() -> d.realRideDriver
        !d.realRideHeadline.isNullOrBlank() -> d.realRideHeadline
        else -> d.realAppName ?: "Taxi and ride"
    }
}

private fun rideSecondaryLine(d: ActivityData, isRealOverlay: Boolean): String {
    if (!isRealOverlay) {
        val parts = listOfNotNull(d.realRideCar ?: "White Swift Dzire", d.realRideDestination ?: "Central Station")
        return parts.joinToString(" · ")
    }
    return listOfNotNull(
        d.realRideCar,
        d.realRidePlate,
        d.realRideDestination?.let { "To $it" }
    ).joinToString(" · ").ifBlank {
        d.realRideDetail ?: d.realAppName.orEmpty()
    }
}

private fun rideEtaPillText(d: ActivityData, isRealOverlay: Boolean): String? = when {
    d.realRideArrived -> "Arrived"
    d.realRideMinutes != null -> "${d.realRideMinutes} min"
    !isRealOverlay -> "4 min"
    else -> null
}

/* ==================== GROUP 2: FLIGHT ==================== */

@Composable
internal fun CompactFlightContent(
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
    CompactSplitRow(
        h = h,
        padH = padH,
        cameraGap = camGap,
        left = {
            if (isRealOverlay && d.realAppIcon != null) {
                RealArtworkTile(d.realAppIcon, artSz, artSz * 0.32f, fallbackIcon = "plane")
            } else {
                NovaIcon("plane", size = iconSz, tint = NovaColors.FlightSky)
            }
        },
        right = {
            if (isRealOverlay && locked && s.lockHide) {
                Text("Flight", color = NovaColors.FlightSky, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            } else {
                val label = when {
                    !d.realFlightNumber.isNullOrBlank() -> d.realFlightNumber
                    !d.realFlightGate.isNullOrBlank() -> "Gate ${d.realFlightGate}"
                    !d.realFlightBoarding.isNullOrBlank() -> d.realFlightBoarding
                    !d.realFlightDeparture.isNullOrBlank() -> d.realFlightDeparture
                    !isRealOverlay -> "6E 204"
                    else -> "Flight"
                }
                Text(
                    text = label,
                    color = NovaColors.FlightSky,
                    fontSize = txtSp.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    )
}

@Composable
internal fun RowScope.GlanceFlightContent(
    d: ActivityData,
    s: NovaSettings,
    locked: Boolean,
    isRealOverlay: Boolean
) {
    val iconSz = IslandDesignTokens.capsuleSafeArea(LocalGlanceHeightDp.current).maxIconSizeDp.dp
    if (isRealOverlay && d.realAppIcon != null) {
        RealArtworkTile(d.realAppIcon, iconSz, iconSz / 2f, fallbackIcon = "plane")
    } else {
        IslandOrb("plane", iconSz, NovaColors.FlightSky)
    }
    if (isRealOverlay && locked && s.lockHide) {
        GlanceTexts(d.realAppName ?: "Flight", "Content hidden", Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
    } else {
        val title = flightPrimaryTitle(d, isRealOverlay)
        val sub = flightSecondaryLine(d, isRealOverlay)
        GlanceTexts(title, sub, Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
        val gate = if (isRealOverlay) d.realFlightGate else (d.realFlightGate ?: "A12")
        if (!gate.isNullOrBlank()) {
            Text("Gate $gate", color = NovaColors.FlightSky, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun MediumFlightContent(
    d: ActivityData,
    s: NovaSettings,
    ik: Float,
    tk: Float,
    locked: Boolean,
    isRealOverlay: Boolean
) {
    val hidden = isRealOverlay && locked && s.lockHide
    val title = if (hidden) (d.realAppName ?: "Flight") else flightPrimaryTitle(d, isRealOverlay)
    val sub = if (hidden) "Content hidden" else flightSecondaryLine(d, isRealOverlay)
    val boarding = if (hidden) null else (if (isRealOverlay) d.realFlightBoarding else (d.realFlightBoarding ?: "Boarding"))
    val pillAccent = flightBoardingColor(boarding)
    MediumRow(
        lead = {
            if (isRealOverlay && d.realAppIcon != null) {
                RealArtworkTile(d.realAppIcon, (44f * ik).dp, (13f * ik).dp, fallbackIcon = "plane")
            } else {
                IslandOrb("plane", (46f * ik).dp, NovaColors.FlightSky)
            }
        },
        title = title,
        sub = sub,
        tk = tk,
        tail = boarding?.let { b ->
            { TravelStatusPill(text = b, accent = pillAccent, tk = tk) }
        }
    )
}

@Composable
internal fun ExpandedFlightContent(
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
    val flightNum = if (isRealOverlay) d.realFlightNumber else (d.realFlightNumber ?: "6E 204")
    val gate = if (isRealOverlay) d.realFlightGate else (d.realFlightGate ?: "A12")
    val boarding = if (isRealOverlay) d.realFlightBoarding else (d.realFlightBoarding ?: "Boarding now")
    val dep = if (isRealOverlay) d.realFlightDeparture else (d.realFlightDeparture ?: "14:45")
    val arr = if (isRealOverlay) d.realFlightArrival else (d.realFlightArrival ?: "17:20")
    val progress = if (isRealOverlay) d.realFlightProgress else d.realFlightProgress

    val title = if (hidden) (d.realAppName ?: "Flight") else (flightNum ?: d.realAppName ?: "Flight")
    val sub = if (hidden) "Content hidden" else (d.realAppName ?: "Airline update")
    val pillAccent = flightBoardingColor(boarding)

    ExpHeader(
        lead = {
            if (isRealOverlay && d.realAppIcon != null) {
                RealArtworkTile(d.realAppIcon, (44f * ik).dp, (13f * ik).dp, fallbackIcon = "plane")
            } else {
                IslandOrb("plane", (46f * ik).dp, NovaColors.FlightSky)
            }
        },
        title = title,
        sub = sub,
        tk = tk,
        tail = if (!hidden && !boarding.isNullOrBlank()) {
            { TravelStatusPill(text = boarding, accent = pillAccent, tk = tk) }
        } else null
    )

    if (!hidden) {
        val cells = buildList {
            if (!gate.isNullOrBlank()) add("Gate" to gate)
            if (!dep.isNullOrBlank()) add("Departure" to dep)
            if (!arr.isNullOrBlank()) add("Arrival" to arr)
        }
        if (cells.isNotEmpty()) {
            TravelMetaRow(items = cells, accent = NovaColors.FlightSky, tk = tk)
        }
        if (progress != null) {
            TravelProgressBar(progress = progress, accent = NovaColors.FlightSky)
        }
    }

    if (fullControls && !hidden) {
        if (isRealOverlay) {
            TravelRealActionRow(
                actions = d.realFlightActions,
                hasContentIntent = d.hasContentIntent,
                onAction = onAction
            )
        } else {
            IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
        }
    }
}

private fun flightPrimaryTitle(d: ActivityData, isRealOverlay: Boolean): String {
    if (!isRealOverlay) return d.realFlightNumber ?: "6E 204"
    return d.realFlightNumber
        ?: d.realFlightBoarding
        ?: d.realFlightGate?.let { "Gate $it" }
        ?: d.realAppName
        ?: "Flight"
}

private fun flightSecondaryLine(d: ActivityData, isRealOverlay: Boolean): String {
    val gate = if (isRealOverlay) d.realFlightGate else (d.realFlightGate ?: "A12")
    val dep = if (isRealOverlay) d.realFlightDeparture else (d.realFlightDeparture ?: "14:45")
    val arr = if (isRealOverlay) d.realFlightArrival else (d.realFlightArrival ?: "17:20")
    return listOfNotNull(
        gate?.let { "Gate $it" },
        when {
            dep != null && arr != null -> "$dep → $arr"
            dep != null -> "Dep $dep"
            arr != null -> "Arr $arr"
            else -> null
        }
    ).joinToString(" · ").ifBlank { d.realAppName.orEmpty() }
}

private fun flightBoardingColor(boarding: String?): Color {
    val low = boarding?.lowercase().orEmpty()
    return when {
        low.contains("delay") || low.contains("final") || low.contains("closing") -> NovaColors.Warn
        low.contains("cancel") || low.contains("closed") -> NovaColors.Crit
        low.contains("board") || low.contains("landed") || low.contains("on time") -> NovaColors.Live
        else -> NovaColors.FlightSky
    }
}

/* ==================== GROUP 2: TRAIN AND BUS ==================== */

@Composable
internal fun CompactTransitContent(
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
    val accent = if (d.realTransitLate) NovaColors.Warn else NovaColors.TransitMint
    CompactSplitRow(
        h = h,
        padH = padH,
        cameraGap = camGap,
        left = {
            if (isRealOverlay && d.realAppIcon != null) {
                RealArtworkTile(d.realAppIcon, artSz, artSz * 0.32f, fallbackIcon = "train")
            } else {
                NovaIcon("train", size = iconSz, tint = accent)
            }
        },
        right = {
            if (isRealOverlay && locked && s.lockHide) {
                Text("Transit", color = accent, fontSize = txtSp.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            } else {
                val label = when {
                    !d.realTransitPlatform.isNullOrBlank() -> "PF ${d.realTransitPlatform}"
                    !d.realTransitDeparture.isNullOrBlank() -> d.realTransitDeparture
                    !d.realTransitStatus.isNullOrBlank() -> d.realTransitStatus
                    !isRealOverlay -> "PF 4"
                    else -> "Transit"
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
        }
    )
}

@Composable
internal fun RowScope.GlanceTransitContent(
    d: ActivityData,
    s: NovaSettings,
    locked: Boolean,
    isRealOverlay: Boolean
) {
    val accent = if (d.realTransitLate) NovaColors.Warn else NovaColors.TransitMint
    val iconSz = IslandDesignTokens.capsuleSafeArea(LocalGlanceHeightDp.current).maxIconSizeDp.dp
    if (isRealOverlay && d.realAppIcon != null) {
        RealArtworkTile(d.realAppIcon, iconSz, iconSz / 2f, fallbackIcon = "train")
    } else {
        IslandOrb("train", iconSz, accent)
    }
    if (isRealOverlay && locked && s.lockHide) {
        GlanceTexts(d.realAppName ?: "Train and bus", "Content hidden", Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
    } else {
        val title = transitPrimaryTitle(d, isRealOverlay)
        val sub = transitSecondaryLine(d, isRealOverlay)
        GlanceTexts(title, sub, Color.White.copy(alpha = 0.62f), Modifier.weight(1f))
        val status = if (isRealOverlay) d.realTransitStatus else (d.realTransitStatus ?: "On time")
        if (!status.isNullOrBlank()) {
            Text(status, color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun MediumTransitContent(
    d: ActivityData,
    s: NovaSettings,
    ik: Float,
    tk: Float,
    locked: Boolean,
    isRealOverlay: Boolean
) {
    val hidden = isRealOverlay && locked && s.lockHide
    val accent = if (d.realTransitLate) NovaColors.Warn else NovaColors.TransitMint
    val title = if (hidden) (d.realAppName ?: "Train and bus") else transitPrimaryTitle(d, isRealOverlay)
    val sub = if (hidden) "Content hidden" else transitSecondaryLine(d, isRealOverlay)
    val status = if (hidden) null else (if (isRealOverlay) d.realTransitStatus else (d.realTransitStatus ?: "On time"))
    MediumRow(
        lead = {
            if (isRealOverlay && d.realAppIcon != null) {
                RealArtworkTile(d.realAppIcon, (44f * ik).dp, (13f * ik).dp, fallbackIcon = "train")
            } else {
                IslandOrb("train", (46f * ik).dp, accent)
            }
        },
        title = title,
        sub = sub,
        tk = tk,
        tail = status?.let { st ->
            { TravelStatusPill(text = st, accent = accent, tk = tk) }
        }
    )
}

@Composable
internal fun ExpandedTransitContent(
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
    val late = d.realTransitLate
    val accent = if (late) NovaColors.Warn else NovaColors.TransitMint
    val name = if (isRealOverlay) d.realTransitName else (d.realTransitName ?: "12951 Rajdhani Exp")
    val platform = if (isRealOverlay) d.realTransitPlatform else (d.realTransitPlatform ?: "4")
    val dep = if (isRealOverlay) d.realTransitDeparture else (d.realTransitDeparture ?: "08:15")
    val status = if (isRealOverlay) d.realTransitStatus else (d.realTransitStatus ?: if (late) "Late 8 min" else "On time")
    val progress = if (isRealOverlay) d.realTransitProgress else (d.realTransitProgress ?: 0.42f)

    ExpHeader(
        lead = {
            if (isRealOverlay && d.realAppIcon != null) {
                RealArtworkTile(d.realAppIcon, (44f * ik).dp, (13f * ik).dp, fallbackIcon = "train")
            } else {
                IslandOrb("train", (46f * ik).dp, accent)
            }
        },
        title = if (hidden) (d.realAppName ?: "Train and bus") else (name ?: d.realAppName ?: "Train and bus"),
        sub = if (hidden) "Content hidden" else (d.realAppName ?: "Live transit"),
        tk = tk,
        tail = if (!hidden && !status.isNullOrBlank()) {
            { TravelStatusPill(text = status, accent = accent, tk = tk) }
        } else null
    )

    if (!hidden) {
        val cells = buildList {
            if (!platform.isNullOrBlank()) add("Platform" to platform)
            if (!dep.isNullOrBlank()) add("Departure" to dep)
        }
        if (cells.isNotEmpty()) {
            TravelMetaRow(items = cells, accent = accent, tk = tk)
        }
        if (progress != null) {
            TravelProgressBar(progress = progress, accent = accent)
        }
    }

    if (fullControls && !hidden) {
        if (isRealOverlay) {
            TravelRealActionRow(
                actions = d.realTransitActions,
                hasContentIntent = d.hasContentIntent,
                onAction = onAction
            )
        } else {
            IslandPillBtn("Dismiss", modifier = Modifier.fillMaxWidth()) { onAction("dismiss", "") }
        }
    }
}

private fun transitPrimaryTitle(d: ActivityData, isRealOverlay: Boolean): String {
    if (!isRealOverlay) return d.realTransitName ?: "12951 Rajdhani Exp"
    return d.realTransitName ?: d.realAppName ?: "Train and bus"
}

private fun transitSecondaryLine(d: ActivityData, isRealOverlay: Boolean): String {
    val pf = if (isRealOverlay) d.realTransitPlatform else (d.realTransitPlatform ?: "4")
    val dep = if (isRealOverlay) d.realTransitDeparture else (d.realTransitDeparture ?: "08:15")
    return listOfNotNull(
        pf?.let { "Platform $it" },
        dep?.let { "Dep $it" }
    ).joinToString(" · ").ifBlank { d.realAppName.orEmpty() }
}

/* ==================== SHARED TRAVEL SUB-COMPONENTS ==================== */

@Composable
private fun TravelStatusPill(text: String, accent: Color, tk: Float) {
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
private fun TravelPlateBadge(plate: String, tk: Float) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = plate,
            color = Color.White,
            fontFamily = InterDisplayFontFamily,
            fontSize = (12f * tk).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TravelProgressBar(progress: Float, accent: Color) {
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
private fun TravelMetaRow(items: List<Pair<String, String>>, accent: Color, tk: Float) {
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
                    color = Color.White,
                    fontSize = (14f * tk).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TravelRealActionRow(
    actions: List<String>,
    hasContentIntent: Boolean,
    onAction: (String, String) -> Unit
) {
    if (actions.isEmpty() && !hasContentIntent) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.take(2).forEachIndexed { idx, label ->
            IslandPillBtn(label = label, modifier = Modifier.weight(1f)) {
                onAction("act", idx.toString())
            }
        }
        if (hasContentIntent) {
            IslandPillBtn("Open", bg = Color.White, fg = Color.Black, modifier = Modifier.weight(1f)) {
                onAction("openapp", "")
            }
        }
    }
}
