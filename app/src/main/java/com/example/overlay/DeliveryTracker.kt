package com.example.overlay

import android.graphics.Bitmap
import com.example.model.NovaSettings
import com.example.state.ActivityData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DetectedDeliveryApp(
    val packageName: String,
    val label: String
)

data class ParsedEta(
    val displayText: String,
    val minutes: Int
)

data class ParsedDeliveryStatus(
    val step: Int?,
    val isDelivered: Boolean
)

data class DeliveryNotificationInput(
    val sbnKey: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val body: String,
    val subText: String = "",
    val isOngoing: Boolean = false,
    val isChatOrMessage: Boolean = false,
    val isPackageAllowed: Boolean = false,
    val realProgress: Float? = null,
    val actionTitles: List<String> = emptyList(),
    val hasContentIntent: Boolean = false
)

data class ParsedDeliveryNotification(
    val sbnKey: String,
    val packageName: String,
    val appName: String,
    val statusTitle: String,
    val statusDetail: String?,
    val step: Int?,
    val isDelivered: Boolean,
    val etaText: String?,
    val etaMinutes: Int?,
    val progress: Float?,
    val hasRealProgress: Boolean,
    val actionTitles: List<String>,
    val hasContentIntent: Boolean
)

sealed class DeliveryDecision {
    data class Accept(val parsed: ParsedDeliveryNotification) : DeliveryDecision()
    data object RejectDisabled : DeliveryDecision()
    data object RejectPromo : DeliveryDecision()
    data class Suggest(val packageName: String, val appLabel: String) : DeliveryDecision()
    data object Ignore : DeliveryDecision()
}

data class TrackedDeliveryOrder(
    val sbnKey: String,
    val packageName: String,
    val appName: String,
    val appIcon: Bitmap?,
    val statusTitle: String,
    val statusDetail: String?,
    val step: Int?,
    val isDelivered: Boolean,
    val deliveredAtElapsedMs: Long?,
    val etaText: String?,
    val etaMinutes: Int?,
    val progress: Float?,
    val hasRealProgress: Boolean,
    val actionTitles: List<String>,
    val hasContentIntent: Boolean,
    val handles: RealGenericHandles?,
    val updatedAtElapsedMs: Long
) {
    fun toActivityData(): ActivityData = ActivityData(
        realAppName = appName,
        realAppIcon = appIcon,
        realDeliveryTitle = if (isDelivered) "Delivered" else statusTitle,
        realDeliveryText = if (isDelivered) {
            statusDetail?.takeIf { !it.equals("Delivered", ignoreCase = true) }
        } else {
            statusDetail
        },
        realDeliveryStep = step,
        realDeliveryDelivered = isDelivered,
        realDeliveryEta = if (isDelivered) null else etaText,
        realDeliveryProgress = if (isDelivered) 1f else progress,
        realDeliveryHasRealProgress = !isDelivered && hasRealProgress,
        realDeliveryRemoveAtElapsedMs = if (isDelivered && deliveredAtElapsedMs != null) {
            deliveredAtElapsedMs + DeliveryTracker.DELIVERED_DISPLAY_MS
        } else {
            0L
        },
        realDeliveryActions = actionTitles.take(2),
        hasContentIntent = hasContentIntent
    )
}

/**
 * Pure delivery app detection, notification classification, multi-order tracking (soonest ETA wins),
 * and 5-second Delivered auto-expiry. Reads only the notification text and never stores notification
 * text on disk or sends it anywhere.
 */
object DeliveryTracker {
    const val DELIVERED_DISPLAY_MS: Long = 5_000L

    // Starter list + existing delivery app tokens (matched against package name or label)
    private val SUBSTRING_APP_TOKENS = listOf(
        // Starter list
        "zomato", "swiggy", "blinkit", "zepto", "instamart", "bigbasket", "jiomart", "dunzo",
        "amazon", "flipkart", "licious", "freshtohome", "countrydelight", "domino", "mcdonald",
        "pizzahut", "eatsure", "ubereats", "doordash", "deliveroo", "instacart", "gopuff",
        "grubhub", "justeat", "wolt", "glovo", "foodpanda", "fedex", "delhivery", "bluedart",
        "dtdc", "ecomexpress",
        // Existing list preserved
        "postmates", "grab", "rapido", "porter", "shipt", "usps",
        "ubercab", "lyft", "olacabs", "parcel", "courier", "delivery"
    )

    // Short tokens guarded by word/package-segment boundaries so unrelated words like "backups" or "groups" never match
    private val BOUNDARY_APP_REGEXES = listOf(
        Regex("""(^|[^a-z0-9])ups([^a-z0-9]|$)"""),
        Regex("""(^|[^a-z0-9])kfc([^a-z0-9]|$)"""),
        Regex("""(^|[^a-z0-9])dhl([^a-z0-9]|$)""")
    )

    private val GENERAL_SHOPPING_TOKENS = listOf("amazon", "flipkart")

    private val PROMO_SUBSTRINGS = listOf(
        "% off", "discount", "coupon", "promo", "cashback",
        "order now", "craving", "flat rs", "flat ₹", "deal of", "use code"
    )
    private val PROMO_FLAT_REGEX = Regex("""\bflat\b""")

    private val SHOPPING_OFFER_SUBSTRINGS = listOf(
        "recommended", "recommendation", "wishlist", "price drop", "back in stock",
        "shop now", "buy now", "lightning deal", "save up to", "based on your",
        "top picks", "trending", "flash sale", "mega sale", "big billion", "great indian",
        "special offer", "limited offer", "offers for you", "deals for you"
    )
    private val SHOPPING_OFFER_WORD_REGEXES = listOf(
        Regex("""\boffer(s)?\b"""),
        Regex("""\bsale\b"""),
        Regex("""\bdeal(s)?\b""")
    )

    private val DELIVERY_SIGNAL_KEYWORDS = listOf(
        "order", "deliver", "arriving", "preparing", "packing", "packed",
        "picked up", "on the way", "on its way", "out for delivery",
        "courier", "driver", "rider", "delivery partner", "parcel", "package",
        "en route", "shipment", "shipped", "dispatched", "confirmed",
        "placed", "accepted", "nearby", "at your door", "at the door",
        "doorstep", "reached", "pahunch", "tayyar", "ban raha", "nikal"
    )

    private val DELIVERED_NEGATIVE_REGEX = Regex(
        """\b(to be delivered|will be delivered|expected to be delivered|not delivered|undelivered|couldn['’]?t be delivered|could not be delivered)\b"""
    )
    private val DELIVERED_WORD_REGEX = Regex("""\bdelivered\b""")
    private val DELIVERED_PHRASES = listOf(
        "dropped off", "handed to you", "enjoy your meal", "enjoy your order",
        "pahunch gaya", "pahunch gayi", "pahunch chuka", "mil gaya"
    )

    private val STEP4_STRONG_PHRASES = listOf(
        "at your door", "at the door", "at your gate", "doorstep",
        "nearby", "near you", "near your", "reached",
        "almost there", "almost here", "just outside",
        "arriving now", "arriving soon", "arriving at",
        "pahunch", "darwaze", "paas hai"
    )

    private val STEP3_PHRASES = listOf(
        "picked up", "out for delivery", "on the way", "on its way", "en route",
        "rider", "driver", "delivery partner", "valet",
        "dispatched", "shipped", "in transit", "nikal"
    )

    private val STEP2_PHRASES = listOf(
        "preparing", "packing", "packed", "being prepared", "cooking",
        "kitchen", "getting your order ready", "making your",
        "tayyar", "ban raha"
    )

    private val STEP1_PHRASES = listOf(
        "confirmed", "placed", "accepted", "order received", "received your order", "got your order"
    )

    private val ETA_COMPOUND_REGEX = Regex(
        """\b(\d{1,2})\s?(?:hrs?|hours?)\s+(\d{1,2})\s?(?:mins?|minutes?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val ETA_SINGLE_REGEX = Regex(
        """\b(\d{1,3})\s?(mins?|minutes?|hrs?|hours?)\b""",
        RegexOption.IGNORE_CASE
    )

    private val lock = Any()
    private val activeOrders = LinkedHashMap<String, TrackedDeliveryOrder>()
    private val detectedMap = LinkedHashMap<String, DetectedDeliveryApp>()
    private val suggestedMap = LinkedHashMap<String, DetectedDeliveryApp>()

    private val _detectedApps = MutableStateFlow<List<DetectedDeliveryApp>>(emptyList())
    val detectedApps: StateFlow<List<DetectedDeliveryApp>> = _detectedApps.asStateFlow()

    private val _suggestedApps = MutableStateFlow<List<DetectedDeliveryApp>>(emptyList())
    val suggestedApps: StateFlow<List<DetectedDeliveryApp>> = _suggestedApps.asStateFlow()

    fun isKnownDeliveryApp(packageName: String, appLabel: String): Boolean {
        val rawHay = "${packageName.lowercase()} ${appLabel.lowercase()}"
        val compactHay = rawHay.replace(Regex("[^a-z0-9]"), "")
        if (SUBSTRING_APP_TOKENS.any { compactHay.contains(it) }) return true
        return BOUNDARY_APP_REGEXES.any { it.containsMatchIn(rawHay) }
    }

    fun isGeneralShoppingApp(packageName: String, appLabel: String): Boolean {
        val compact = "${packageName.lowercase()} ${appLabel.lowercase()}".replace(Regex("[^a-z0-9]"), "")
        return GENERAL_SHOPPING_TOKENS.any { compact.contains(it) }
    }

    fun isPromoText(combinedLower: String): Boolean {
        if (PROMO_SUBSTRINGS.any { combinedLower.contains(it) }) return true
        return PROMO_FLAT_REGEX.containsMatchIn(combinedLower)
    }

    fun isShoppingOfferText(combinedLower: String): Boolean {
        if (SHOPPING_OFFER_SUBSTRINGS.any { combinedLower.contains(it) }) return true
        return SHOPPING_OFFER_WORD_REGEXES.any { it.containsMatchIn(combinedLower) }
    }

    fun hasDeliverySignal(combinedLower: String): Boolean =
        DELIVERY_SIGNAL_KEYWORDS.any { combinedLower.contains(it) }

    fun parseEta(title: String, body: String, subText: String = ""): ParsedEta? {
        for (source in listOf(title, body, subText)) {
            if (source.isBlank()) continue
            ETA_COMPOUND_REGEX.find(source)?.let { m ->
                val hrs = m.groupValues[1].toIntOrNull() ?: 0
                val mins = m.groupValues[2].toIntOrNull() ?: 0
                val total = (hrs * 60 + mins).coerceAtLeast(1)
                return ParsedEta(displayText = m.value.trim(), minutes = total)
            }
            ETA_SINGLE_REGEX.find(source)?.let { m ->
                val num = m.groupValues[1].toIntOrNull() ?: return@let
                val unit = m.groupValues[2].lowercase()
                val total = if (unit.startsWith("h")) (num * 60).coerceAtLeast(1) else num.coerceAtLeast(1)
                return ParsedEta(displayText = m.value.trim(), minutes = total)
            }
        }
        return null
    }

    fun parseDeliveryStatus(combinedLower: String): ParsedDeliveryStatus {
        val isDelivered = !DELIVERED_NEGATIVE_REGEX.containsMatchIn(combinedLower) &&
            (DELIVERED_WORD_REGEX.containsMatchIn(combinedLower) ||
                DELIVERED_PHRASES.any { combinedLower.contains(it) })
        if (isDelivered) {
            return ParsedDeliveryStatus(step = 4, isDelivered = true)
        }
        if (STEP4_STRONG_PHRASES.any { combinedLower.contains(it) }) {
            return ParsedDeliveryStatus(step = 4, isDelivered = false)
        }
        if (STEP3_PHRASES.any { combinedLower.contains(it) }) {
            return ParsedDeliveryStatus(step = 3, isDelivered = false)
        }
        if (STEP2_PHRASES.any { combinedLower.contains(it) }) {
            return ParsedDeliveryStatus(step = 2, isDelivered = false)
        }
        if (STEP1_PHRASES.any { combinedLower.contains(it) }) {
            return ParsedDeliveryStatus(step = 1, isDelivered = false)
        }
        if (combinedLower.contains("arriving")) {
            return ParsedDeliveryStatus(step = 4, isDelivered = false)
        }
        return ParsedDeliveryStatus(step = null, isDelivered = false)
    }

    fun isInDeliveryAppsList(packageName: String, appLabel: String, settings: NovaSettings): Boolean =
        isKnownDeliveryApp(packageName, appLabel) || settings.isDeliveryAppAdded(packageName)

    fun evaluateNotification(
        input: DeliveryNotificationInput,
        settings: NovaSettings
    ): DeliveryDecision {
        if (!settings.isActivityEnabled("delivery")) {
            return DeliveryDecision.Ignore
        }

        val inDeliveryList = isInDeliveryAppsList(input.packageName, input.appLabel, settings)
        if (settings.isDeliveryAppDisabled(input.packageName)) {
            return DeliveryDecision.RejectDisabled
        }

        val title = input.title.trim()
        val body = input.body.trim()
        val sub = input.subText.trim()
        val combined = "$title $body $sub".lowercase()

        if (title.isBlank() && body.isBlank()) {
            return DeliveryDecision.Ignore
        }

        val isGeneralShopping = isGeneralShoppingApp(input.packageName, input.appLabel)
        if (isPromoText(combined)) {
            return if (inDeliveryList) DeliveryDecision.RejectPromo else DeliveryDecision.Ignore
        }

        val status = parseDeliveryStatus(combined)
        val eta = parseEta(title, body, sub)
        val hasStatusOrEta = status.isDelivered || status.step != null || eta != null

        if (isGeneralShopping) {
            if (isShoppingOfferText(combined) || !hasStatusOrEta) {
                return DeliveryDecision.RejectPromo
            }
        }

        val hasSignal = hasDeliverySignal(combined)
        val isTracked = hasActiveOrder(input.sbnKey)

        val accepted = when {
            inDeliveryList -> {
                val ongoingAllowed = input.isOngoing && (!isGeneralShopping || hasStatusOrEta)
                val plainAllowed = hasSignal && hasStatusOrEta
                val trackedUpdate = isTracked && (hasSignal || hasStatusOrEta)
                ongoingAllowed || plainAllowed || trackedUpdate
            }
            else -> {
                if (input.isChatOrMessage || settings.isDeliveryAppIgnored(input.packageName)) {
                    false
                } else if (input.isOngoing && input.isPackageAllowed && hasSignal) {
                    // Ongoing delivery from an allowed app not yet in the list: still suggest it (never auto-add)
                    true
                } else {
                    if (hasSignal && hasStatusOrEta) {
                        return DeliveryDecision.Suggest(input.packageName, input.appLabel)
                    }
                    false
                }
            }
        }

        if (!accepted) {
            return DeliveryDecision.Ignore
        }

        val statusTitle = when {
            status.isDelivered -> "Delivered"
            title.isNotBlank() -> title
            else -> body
        }
        val statusDetail = when {
            status.isDelivered -> body.takeIf { it.isNotBlank() && !it.equals("Delivered", ignoreCase = true) }
            body.isNotBlank() && body != statusTitle -> body
            sub.isNotBlank() && sub != statusTitle -> sub
            else -> null
        }
        val hasRealProgress = input.realProgress != null && !status.isDelivered
        val resolvedProgress: Float? = when {
            status.isDelivered -> 1f
            input.realProgress != null -> input.realProgress.coerceIn(0f, 1f)
            status.step != null -> (status.step.coerceIn(1, 4) / 4f)
            else -> null
        }

        return DeliveryDecision.Accept(
            ParsedDeliveryNotification(
                sbnKey = input.sbnKey,
                packageName = input.packageName,
                appName = input.appLabel.ifBlank { input.packageName },
                statusTitle = statusTitle,
                statusDetail = statusDetail,
                step = status.step,
                isDelivered = status.isDelivered,
                etaText = if (status.isDelivered) null else eta?.displayText,
                etaMinutes = if (status.isDelivered) null else eta?.minutes,
                progress = resolvedProgress,
                hasRealProgress = hasRealProgress,
                actionTitles = input.actionTitles.take(2),
                hasContentIntent = input.hasContentIntent
            )
        )
    }

    fun recordDetectedApp(packageName: String, label: String) {
        if (packageName.isBlank()) return
        val cleanLabel = label.ifBlank { packageName }
        synchronized(lock) {
            val prev = detectedMap[packageName]
            if (prev == null || prev.label != cleanLabel) {
                detectedMap[packageName] = DetectedDeliveryApp(packageName, cleanLabel)
                _detectedApps.value = detectedMap.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            }
            if (suggestedMap.remove(packageName) != null) {
                _suggestedApps.value = suggestedMap.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            }
        }
    }

    fun recordSuggestedApp(packageName: String, label: String, settings: NovaSettings) {
        if (packageName.isBlank()) return
        if (isInDeliveryAppsList(packageName, label, settings) ||
            settings.isDeliveryAppIgnored(packageName) ||
            settings.isDeliveryAppDisabled(packageName)
        ) return
        val cleanLabel = label.ifBlank { packageName }
        synchronized(lock) {
            val prev = suggestedMap[packageName]
            if (prev == null || prev.label != cleanLabel) {
                suggestedMap[packageName] = DetectedDeliveryApp(packageName, cleanLabel)
                _suggestedApps.value = suggestedMap.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            }
        }
    }

    fun removeSuggestedApp(packageName: String) {
        synchronized(lock) {
            if (suggestedMap.remove(packageName) != null) {
                _suggestedApps.value = suggestedMap.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            }
        }
    }

    fun hasActiveOrder(sbnKey: String): Boolean = synchronized(lock) {
        activeOrders.containsKey(sbnKey)
    }

    fun activeOrderCount(): Int = synchronized(lock) { activeOrders.size }

    fun activeKeys(): Set<String> = synchronized(lock) { activeOrders.keys.toSet() }

    /**
     * Upserts a parsed delivery notification and returns the primary order to display
     * (the one with the soonest ETA) plus whether this order key is newly tracked.
     */
    fun upsertOrder(
        parsed: ParsedDeliveryNotification,
        appIcon: Bitmap?,
        handles: RealGenericHandles?,
        nowElapsedMs: Long
    ): Pair<TrackedDeliveryOrder?, Boolean> = synchronized(lock) {
        val prev = activeOrders[parsed.sbnKey]
        val isNew = prev == null
        val deliveredAt = when {
            parsed.isDelivered -> prev?.deliveredAtElapsedMs ?: nowElapsedMs
            else -> null
        }
        val order = TrackedDeliveryOrder(
            sbnKey = parsed.sbnKey,
            packageName = parsed.packageName,
            appName = parsed.appName,
            appIcon = appIcon ?: prev?.appIcon,
            statusTitle = parsed.statusTitle,
            statusDetail = parsed.statusDetail,
            step = parsed.step,
            isDelivered = parsed.isDelivered,
            deliveredAtElapsedMs = deliveredAt,
            etaText = parsed.etaText,
            etaMinutes = parsed.etaMinutes,
            progress = parsed.progress,
            hasRealProgress = parsed.hasRealProgress,
            actionTitles = parsed.actionTitles,
            hasContentIntent = parsed.hasContentIntent,
            handles = handles,
            updatedAtElapsedMs = nowElapsedMs
        )
        activeOrders[parsed.sbnKey] = order
        selectPrimaryLocked(nowElapsedMs) to isNew
    }

    fun removeOrder(sbnKey: String, nowElapsedMs: Long): TrackedDeliveryOrder? = synchronized(lock) {
        activeOrders.remove(sbnKey)
        selectPrimaryLocked(nowElapsedMs)
    }

    fun removeOrdersForPackage(packageName: String, nowElapsedMs: Long): TrackedDeliveryOrder? = synchronized(lock) {
        activeOrders.entries.removeAll { it.value.packageName == packageName }
        selectPrimaryLocked(nowElapsedMs)
    }

    fun retainOnlyKeys(validKeys: Set<String>, nowElapsedMs: Long): TrackedDeliveryOrder? = synchronized(lock) {
        activeOrders.keys.retainAll(validKeys)
        selectPrimaryLocked(nowElapsedMs)
    }

    fun pruneExpiredDelivered(nowElapsedMs: Long): TrackedDeliveryOrder? = synchronized(lock) {
        activeOrders.entries.removeAll { (_, order) ->
            order.isDelivered &&
                order.deliveredAtElapsedMs != null &&
                (nowElapsedMs - order.deliveredAtElapsedMs) >= DELIVERED_DISPLAY_MS
        }
        selectPrimaryLocked(nowElapsedMs)
    }

    fun pruneForSettings(settings: NovaSettings, nowElapsedMs: Long): TrackedDeliveryOrder? = synchronized(lock) {
        if (!settings.isActivityEnabled("delivery")) {
            activeOrders.clear()
            return null
        }
        activeOrders.entries.removeAll { (_, order) ->
            settings.isDeliveryAppDisabled(order.packageName) ||
                settings.isDeliveryAppIgnored(order.packageName)
        }
        selectPrimaryLocked(nowElapsedMs)
    }

    fun selectPrimaryOrder(nowElapsedMs: Long): TrackedDeliveryOrder? = synchronized(lock) {
        selectPrimaryLocked(nowElapsedMs)
    }

    fun clearAll() = synchronized(lock) {
        activeOrders.clear()
    }

    fun resetForTest() = synchronized(lock) {
        activeOrders.clear()
        detectedMap.clear()
        suggestedMap.clear()
        _detectedApps.value = emptyList()
        _suggestedApps.value = emptyList()
    }

    private fun selectPrimaryLocked(nowElapsedMs: Long): TrackedDeliveryOrder? {
        activeOrders.entries.removeAll { (_, order) ->
            order.isDelivered &&
                order.deliveredAtElapsedMs != null &&
                (nowElapsedMs - order.deliveredAtElapsedMs) >= DELIVERED_DISPLAY_MS
        }
        if (activeOrders.isEmpty()) return null
        return activeOrders.values.minWithOrNull(
            compareBy<TrackedDeliveryOrder>(
                { it.etaMinutes ?: Int.MAX_VALUE },
                { if (it.isDelivered) 0 else 1 },
                { -it.updatedAtElapsedMs }
            )
        )
    }
}
