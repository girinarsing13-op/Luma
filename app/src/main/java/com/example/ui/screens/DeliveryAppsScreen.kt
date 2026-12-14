package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.overlay.DeliveryTracker
import com.example.overlay.DetectedDeliveryApp
import com.example.overlay.InstalledAppsLoader
import com.example.state.NovaUiState
import com.example.state.NovaViewModel
import com.example.ui.components.LocalReduceMotion
import com.example.ui.components.NovaButton
import com.example.ui.components.NovaCard
import com.example.ui.components.NovaDivider
import com.example.ui.components.NovaHeader
import com.example.ui.components.NovaRow
import com.example.ui.components.NovaSectionHeader
import com.example.ui.components.NovaSwitch
import com.example.ui.components.lumaHighlightAnchor
import com.example.ui.motion.LumaMotion
import com.example.ui.motion.lumaStaggerEnter
import com.example.ui.theme.InterDisplayFontFamily
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.NovaColors

@Composable
fun DeliveryAppsScreen(
    state: NovaUiState,
    vm: NovaViewModel
) {
    val context = LocalContext.current
    val reduceMotion = LocalReduceMotion.current
    val s = state.settings
    val detectedFromNotifs by DeliveryTracker.detectedApps.collectAsState()
    val rawSuggested by DeliveryTracker.suggestedApps.collectAsState()

    val foundApps = remember(state.installedApps, detectedFromNotifs, s.deliveryAddedPackages) {
        val byPkg = LinkedHashMap<String, DetectedDeliveryApp>()
        for (app in state.installedApps) {
            if (DeliveryTracker.isInDeliveryAppsList(app.packageName, app.label, s)) {
                byPkg[app.packageName] = DetectedDeliveryApp(app.packageName, app.label)
            }
        }
        for (det in detectedFromNotifs) {
            if (DeliveryTracker.isInDeliveryAppsList(det.packageName, det.label, s) && !byPkg.containsKey(det.packageName)) {
                byPkg[det.packageName] = det
            }
        }
        for (pkg in s.deliveryAddedPackages) {
            if (!byPkg.containsKey(pkg)) {
                val label = InstalledAppsLoader.getAppLabel(context, pkg)
                byPkg[pkg] = DetectedDeliveryApp(pkg, label)
            }
        }
        byPkg.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }

    val suggestedApps = remember(rawSuggested, foundApps, s.deliveryAddedPackages, s.deliveryIgnoredPackages) {
        val foundPkgs = foundApps.map { it.packageName }.toSet()
        rawSuggested.filter { item ->
            !foundPkgs.contains(item.packageName) &&
                !s.isDeliveryAppAdded(item.packageName) &&
                !s.isDeliveryAppIgnored(item.packageName)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(NovaColors.Screen)) {
        NovaHeader("Delivery apps", showBack = true, onBack = { vm.goBack() })
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = screenScrollPadding(state.isLandscape)
        ) {
            item(key = "delivery_intro") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .lumaStaggerEnter(0),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "LUMA picks out food, grocery, parcel and quick-delivery apps on this phone. When one of them shows an order notification, the Live Capsule shows its status. It reads only that notification, never the app itself.",
                        color = NovaColors.Fg2,
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NovaButton(
                            text = "Scan apps again",
                            iconName = "search",
                            primary = true,
                            small = true,
                            onClick = { vm.scanDeliveryApps() },
                            modifier = Modifier.testTag("delivery_apps_scan_btn")
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .lumaHighlightAnchor("delivery_detected", state.highlightAnchor)
                    ) {
                        NovaSectionHeader(
                            title = "Detected apps",
                            actionLabel = "${foundApps.size}"
                        )
                    }
                }
            }

            if (foundApps.isEmpty()) {
                item(key = "delivery_found_empty") {
                    NovaCard(modifier = Modifier.lumaStaggerEnter(1)) {
                        Text(
                            text = "No delivery apps found yet. Tap Scan apps again, or let LUMA detect one when an order notification arrives.",
                            color = NovaColors.Fg3,
                            fontFamily = InterFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(foundApps, key = { _, app -> "found_${app.packageName}" }) { idx, app ->
                    val isFirst = idx == 0
                    val isLast = idx == foundApps.lastIndex
                    val itemShape = RoundedCornerShape(
                        topStart = if (isFirst) 20.dp else 0.dp,
                        topEnd = if (isFirst) 20.dp else 0.dp,
                        bottomStart = if (isLast) 20.dp else 0.dp,
                        bottomEnd = if (isLast) 20.dp else 0.dp
                    )
                    val iconBmp = remember(app.packageName) {
                        InstalledAppsLoader.getAppIconBitmap(context, app.packageName, sizePx = 96)
                    }
                    val enabled = !s.isDeliveryAppDisabled(app.packageName)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = LumaMotion.itemFadeInSpec(reduceMotion),
                                placementSpec = LumaMotion.itemPlacementSpec(reduceMotion),
                                fadeOutSpec = LumaMotion.itemFadeOutSpec(reduceMotion)
                            )
                            .clip(itemShape)
                            .background(NovaColors.Surface1)
                    ) {
                        NovaRow(
                            lead = {
                                DeliveryAppIconTile(iconBmp = iconBmp, label = app.label)
                            },
                            title = app.label,
                            trailing = {
                                NovaSwitch(
                                    checked = enabled,
                                    onCheckedChange = { on -> vm.setDeliveryAppEnabled(app.packageName, on) },
                                    label = app.label,
                                    modifier = Modifier.testTag("delivery_app_switch_${app.packageName}")
                                )
                            },
                            onClick = { vm.setDeliveryAppEnabled(app.packageName, !enabled) }
                        )
                        if (!isLast) NovaDivider()
                    }
                }
            }

            item(key = "delivery_suggested_header") {
                Box(modifier = Modifier.padding(top = 12.dp, bottom = 12.dp)) {
                    NovaSectionHeader(
                        title = "Suggested",
                        actionLabel = "${suggestedApps.size}"
                    )
                }
            }

            if (suggestedApps.isEmpty()) {
                item(key = "delivery_suggested_empty") {
                    NovaCard(modifier = Modifier.lumaStaggerEnter(2)) {
                        Text(
                            text = "No suggested apps yet. When an unlisted app sends a notification that looks like a delivery, it appears here so you can add or ignore it.",
                            color = NovaColors.Fg3,
                            fontFamily = InterFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(suggestedApps, key = { _, app -> "sug_${app.packageName}" }) { idx, app ->
                    val isFirst = idx == 0
                    val isLast = idx == suggestedApps.lastIndex
                    val itemShape = RoundedCornerShape(
                        topStart = if (isFirst) 20.dp else 0.dp,
                        topEnd = if (isFirst) 20.dp else 0.dp,
                        bottomStart = if (isLast) 20.dp else 0.dp,
                        bottomEnd = if (isLast) 20.dp else 0.dp
                    )
                    val iconBmp = remember(app.packageName) {
                        InstalledAppsLoader.getAppIconBitmap(context, app.packageName, sizePx = 96)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = LumaMotion.itemFadeInSpec(reduceMotion),
                                placementSpec = LumaMotion.itemPlacementSpec(reduceMotion),
                                fadeOutSpec = LumaMotion.itemFadeOutSpec(reduceMotion)
                            )
                            .clip(itemShape)
                            .background(NovaColors.Surface1)
                    ) {
                        NovaRow(
                            lead = {
                                DeliveryAppIconTile(iconBmp = iconBmp, label = app.label)
                            },
                            title = app.label,
                            subtitle = "Sent a delivery-like notification",
                            trailing = {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    NovaButton(
                                        text = "Add",
                                        small = true,
                                        primary = true,
                                        onClick = { vm.addSuggestedDeliveryApp(app.packageName, app.label) },
                                        modifier = Modifier.testTag("delivery_suggest_add_${app.packageName}")
                                    )
                                    NovaButton(
                                        text = "Ignore",
                                        small = true,
                                        onClick = { vm.ignoreSuggestedDeliveryApp(app.packageName) },
                                        modifier = Modifier.testTag("delivery_suggest_ignore_${app.packageName}")
                                    )
                                }
                            }
                        )
                        if (!isLast) NovaDivider()
                    }
                }
            }

            item(key = "delivery_footer") {
                Text(
                    text = "LUMA cannot log in to Zomato, Swiggy, Amazon or any other app and cannot read their order screens. It only uses notifications those apps already post through Notification access. If an app posts no notification, nothing shows. Notification text is never stored or sent anywhere.",
                    color = NovaColors.Fg3,
                    fontFamily = InterFontFamily,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun DeliveryAppIconTile(
    iconBmp: android.graphics.Bitmap?,
    label: String
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(NovaColors.Surface2),
        contentAlignment = Alignment.Center
    ) {
        if (iconBmp != null) {
            Image(
                bitmap = iconBmp.asImageBitmap(),
                contentDescription = label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = label.take(1).uppercase(),
                color = NovaColors.Fg,
                fontFamily = InterDisplayFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
        }
    }
}
