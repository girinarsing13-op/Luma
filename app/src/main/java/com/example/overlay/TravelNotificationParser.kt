package com.example.overlay

import android.app.Notification
import android.content.Context
import android.os.Build
import android.service.notification.StatusBarNotification
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView

data class ParsedRideNotification(
    val driverName: String?,
    val carModel: String?,
    val plate: String?,
    val pickupMinutes: Int?,
    val arrived: Boolean,
    val progress: Float?,
    val destination: String?,
    val headline: String?,
    val detail: String?,
    val presentFields: List<String>
)

data class ParsedFlightNotification(
    val flightNumber: String?,
    val gate: String?,
    val boarding: String?,
    val departureTime: String?,
    val arrivalTime: String?,
    val progress: Float?,
    val presentFields: List<String>
)

data class ParsedTransitNotification(
    val name: String?,
    val platform: String?,
    val departureTime: String?,
    val status: String?,
    val isLate: Boolean,
    val progress: Float?,
    val presentFields: List<String>
)

sealed interface TravelParseOutcome<out T> {
    data object NotApplicable : TravelParseOutcome<Nothing>
    data class Unreadable(val reason: String) : TravelParseOutcome<Nothing>
    data class Parsed<T>(val data: T) : TravelParseOutcome<T>
}

/**
 * Parses Group 2 Rides & Travel notifications strictly from allowed apps' real notifications.
 * Zero new permissions, zero network calls, zero scraping, zero fabricated data.
 *
 * Rules:
 * - Taxi and ride: ongoing or category transport/status. Extracts only fields present
 *   (driver name, car, plate, pickup minutes, arrived, trip progress, destination).
 *   NEVER invents a PIN, rating, or plate.
 * - Flight: airline/live-flight ongoing or transport/status notifications only.
 *   NEVER guesses from tickets or calendar apps.
 * - Train and bus: railway/bus/metro ongoing or transport/status notifications only.
 *   Extracts only name, platform, departure time, status (on time/late), progress if stated.
 * - If a recognized app sends an eligible notification with no readable data, returns
 *   Unreadable so nothing is shown and metadata (never text) is logged to ProblemReportStore.
 */
object TravelNotificationParser {

    private val promoTokens = listOf(
        "% off", "discount", "coupon", "promo", "cashback", "flat rs", "flat ₹",
        "voucher", "sale ends", "limited offer", "refer & earn", "refer and earn",
        "rate your", "how was your", "leave a tip", "book now", "book your next"
    )

    private val calendarOrMailHints = listOf(
        "calendar", "gmail", "mail", "outlook", "yahoo.mobile", "protonmail",
        "wallet", "google.android.apps.walletnfcrel", "passbook", "samsungpay",
        "messaging", "mms", "whatsapp", "telegram", "signal", "snapchat", "instagram"
    )

    private val deliveryExclusionHints = listOf(
        "swiggy", "zomato", "blinkit", "zepto", "instamart", "doordash",
        "ubereats", "grubhub", "deliveroo", "amazon", "flipkart", "myntra", "dunzo"
    )

    private val ridePackageHints = listOf(
        "ubercab", "olacabs", "rapido", "me.lyft", "grabtaxi", "mtakso",
        "indriver", "blusmart", "nammayatri", "yatrisathi", "meru", "savaari",
        "didi", "careem", "freenow", "mytaxi", "cabify", "gojek", "yandex.taxi",
        "curb", "waymo", "gettaxi", "bolt", "taxi", "cab"
    )

    private val airlinePackageHints = listOf(
        "goindigo", "indigo", "airindia", "akasa", "spicejet", "vistara", "airasia",
        "emirates", "qatarairways", "etihad", "singaporeair", "lufthansa", "britishairways",
        "airfrance", "klm", "delta", "united", "aa.android", "southwest", "alaskaair",
        "jetblue", "ryanair", "easyjet", "qantas", "turkishairlines", "cathay", "ana.",
        "jal.", "flighty", "flightradar", "flightaware", "flightstats", "appintheair",
        "tripit", "airline", "airways"
    )

    private val transitPackageHints = listOf(
        "irctc", "whereismytrain", "ntes", "railyatri", "confirmtkt", "ixigo.train",
        "redbus", "abhibus", "zophop", "chalo", "tummoc", "dmrc", "mindicator",
        "thetransitapp", "tranzmate", "moovit", "citymapper", "hafas", "db.navigator",
        "trainline", "nationalrail", "sncf", "sbb.mobile", "amtrak", "flixbus",
        "greyhound", "tfl", "metlink", "onebusaway", "rail", "metro", "bus"
    )

    private val minRegex = Regex("""\b(\d{1,2})\s*(?:mins?|minutes?)\b""", RegexOption.IGNORE_CASE)
    private val clockRegex = Regex("""\b(\d{1,2}:\d{2}(?:\s*[AaPp][Mm])?)\b""")
    private val timeArrowRegex = Regex(
        """\b(\d{1,2}:\d{2}(?:\s*[AaPp][Mm])?)\s*(?:->|→|–|-|to)\s*(\d{1,2}:\d{2}(?:\s*[AaPp][Mm])?)\b""",
        RegexOption.IGNORE_CASE
    )

    // Plate patterns: Indian (KA 01 AB 1234 / DL01AB1234 / MH-12-DE-1433) or general plate near label / bullet
    private val indianPlateRegex = Regex("""\b([A-Z]{2}[\s-]?\d{1,2}[\s-]?[A-Z]{1,3}[\s-]?\d{3,4})\b""")
    private val labeledPlateRegex = Regex(
        """\b(?:plate|reg(?:istration)?|number\s*plate|license)\s*[:#-]?\s*([A-Z0-9][A-Z0-9\s-]{3,10}[A-Z0-9])\b""",
        RegexOption.IGNORE_CASE
    )
    private val bulletPlateRegex = Regex("""[·•|]\s*([A-Z]{1,3}\s?\d{2,4}\s?[A-Z]{0,3}|[0-9][A-Z]{2,3}[0-9]{2,4})\b""")

    private val driverPrefixRegex = Regex(
        """^([A-Z][a-z]{1,18}(?:\s+[A-Z][a-z]{1,14})?)\s+(?:is\s+(?:arriving|on\s+the\s+way|here|waiting|driving|approaching|nearby)|has\s+arrived|arrived)\b"""
    )
    private val labeledDriverRegex = Regex(
        """\bdriver\s*[:\-]\s*([A-Z][a-z]{1,18}(?:\s+[A-Z][a-z]{1,14})?)\b"""
    )
    private val destinationRegex = Regex(
        """\b(?:heading\s+to|on\s+(?:your|the)\s+way\s+to|en\s+route\s+to|drop(?:-|\s)?off\s+(?:at|to)?|dropping\s+(?:you\s+)?(?:at|off\s+at)|to)\s+([A-Za-z0-9][^·•|\n,]{2,40})""",
        RegexOption.IGNORE_CASE
    )
    private val vehicleRegex = Regex(
        """\b((?:White|Black|Silver|Grey|Gray|Blue|Red|Green|Yellow|Gold|Beige|Maroon|Brown)\s+[A-Za-z0-9]+(?:\s+[A-Za-z0-9]+)?|(?:Maruti|Suzuki|Swift|Dzire|WagonR|Hyundai|Aura|Xcent|Honda|City|Amaze|Toyota|Prius|Camry|Corolla|Innova|Etios|Tata|Tiago|Tigor|Nexon|Kia|Ford|Chevrolet|Nissan|Volkswagen|Skoda|Tesla|Mercedes|BMW|Audi|Auto|Tuk-?tuk|Rickshaw|Bike|Moto|Mini|Sedan|SUV|Premier|Uber\s*(?:Go|X|XL|Premier|Auto|Moto)|Ola\s*(?:Mini|Prime|Auto|Bike))(?:\s+[A-Za-z0-9]+){0,2})\b""",
        RegexOption.IGNORE_CASE
    )

    private val flightNumRegex = Regex(
        """\b((?:[A-Z]{2}|[A-Z]\d|\d[A-Z])[\s-]?\d{2,4})\b"""
    )
    private val gateRegex = Regex("""\b(?:gate|gt)\s*[:#-]?\s*([A-Z]?\d{1,3}[A-Z]?)\b""", RegexOption.IGNORE_CASE)
    private val depTimeRegex = Regex(
        """\b(?:dep(?:art(?:s|ure|ing)?)?|take\s*off|etd|std)\s*[:\-@]?\s*(\d{1,2}:\d{2}(?:\s*[AaPp][Mm])?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val arrTimeRegex = Regex(
        """\b(?:arr(?:iv(?:es|al|ing))?|land(?:s|ing)?|eta|sta)\s*[:\-@]?\s*(\d{1,2}:\d{2}(?:\s*[AaPp][Mm])?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val boardingRegex = Regex(
        """\b(boarding\s+now|now\s+boarding|final\s+call|gate\s+closing|gate\s+closed|gate\s+open|boarding\s+(?:at\s+)?\d{1,2}:\d{2}(?:\s*[AaPp][Mm])?|boarding\s+in\s+\d+\s*(?:mins?|minutes?)|boarding|departed|in\s+flight|in\s+the\s+air|landed|delayed(?:\s+by\s+\d+\s*(?:mins?|m|hrs?|h))?|on\s+time|cancelled)\b""",
        RegexOption.IGNORE_CASE
    )

    private val platformRegex = Regex(
        """\b(?:platform|plat\.?|pf|bay|stand|track)\s*[:#-]?\s*([A-Z]?\d{1,3}[A-Z]?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val transitStatusRegex = Regex(
        """\b(on\s+time|right\s+time|delayed(?:\s+(?:by\s+)?\d+\s*(?:mins?|minutes?|m|hrs?|hours?|h))?|late(?:\s+by\s+\d+\s*(?:mins?|minutes?|m))?|\d+\s*(?:mins?|minutes?|m)\s+late|\d+\s*(?:mins?|minutes?|m)\s+delayed|running\s+late|early(?:\s+by\s+\d+\s*(?:mins?|m))?|cancelled|arriving\s+now|approaching|boarding|departed)\b""",
        RegexOption.IGNORE_CASE
    )
    private val trainOrBusNameRegex = Regex(
        """\b((?:train|bus|route|line|metro|tram|coach|express|ice|tgv|eurostar|amtrak)\s+[A-Za-z0-9#-]+(?:\s+[A-Za-z0-9]+){0,3}|\d{4,5}\s+[A-Za-z][A-Za-z\s-]{2,26})\b""",
        RegexOption.IGNORE_CASE
    )

    private fun isEligibleFlagsOrCategory(n: Notification): Boolean {
        val ongoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val cat = n.category
        return ongoing ||
            cat == Notification.CATEGORY_TRANSPORT ||
            cat == Notification.CATEGORY_STATUS
    }

    private fun extractRealProgress(n: Notification): Float? {
        val extras = n.extras ?: return null
        val progress = extras.getInt(Notification.EXTRA_PROGRESS, 0)
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val indet = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        if (indet || max <= 0) return null
        return (progress.toFloat() / max.toFloat()).coerceIn(0f, 1f)
    }

    private fun collectLines(context: Context, sbn: StatusBarNotification, n: Notification): List<String> {
        val extras = n.extras
        val out = ArrayList<String>()
        fun addText(cs: CharSequence?) {
            val clean = cs?.toString()
                ?.replace('\u00A0', ' ')
                ?.replace('\u202F', ' ')
                ?.trim()
                .orEmpty()
            if (clean.isNotBlank() && out.none { it.equals(clean, ignoreCase = true) }) {
                out.add(clean)
            }
        }
        if (extras != null) {
            addText(extras.getCharSequence(Notification.EXTRA_TITLE))
            addText(extras.getCharSequence(Notification.EXTRA_TITLE_BIG))
            addText(extras.getCharSequence(Notification.EXTRA_TEXT))
            addText(extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
            addText(extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
            addText(extras.getCharSequence(Notification.EXTRA_INFO_TEXT))
            addText(extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT))
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { addText(it) }
        }
        if (out.isEmpty()) {
            // Fallback to reading text from custom RemoteViews safely without executing external code
            val rv = extractRemoteViews(n)
            for (r in rv) {
                extractTextFromRemoteViews(context, sbn.packageName, r).forEach { addText(it) }
            }
        }
        return out
    }

    @Suppress("DEPRECATION")
    private fun extractRemoteViews(n: Notification): List<RemoteViews> {
        val res = ArrayList<RemoteViews>(2)
        n.bigContentView?.let { res.add(it) }
        n.contentView?.let { res.add(it) }
        return res
    }

    private fun extractTextFromRemoteViews(context: Context, pkg: String, rv: RemoteViews): List<String> {
        val out = ArrayList<String>()
        try {
            val pkgCtx = context.createPackageContext(pkg, Context.CONTEXT_IGNORE_SECURITY)
            val themed = ContextThemeWrapper(pkgCtx, android.R.style.Theme_DeviceDefault)
            val parent = FrameLayout(themed)
            val root = rv.apply(themed, parent)
            fun walk(v: View) {
                if (v is TextView && v !is Button) {
                    val t = v.text?.toString()?.trim().orEmpty()
                    if (t.isNotBlank()) out.add(t)
                } else if (v is ViewGroup) {
                    for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
            }
            walk(root)
        } catch (_: Throwable) {
        }
        return out
    }

    private fun isPromo(lowerCombined: String): Boolean = promoTokens.any { lowerCombined.contains(it) }

    fun parseRide(
        context: Context,
        sbn: StatusBarNotification,
        n: Notification,
        appName: String,
        isTrackedKey: Boolean
    ): TravelParseOutcome<ParsedRideNotification> {
        if (!isEligibleFlagsOrCategory(n)) return TravelParseOutcome.NotApplicable
        val pkgLower = sbn.packageName.lowercase()
        val appLower = appName.lowercase()
        if (deliveryExclusionHints.any { pkgLower.contains(it) || appLower.contains(it) }) {
            return TravelParseOutcome.NotApplicable
        }

        val lines = collectLines(context, sbn, n)
        val combined = lines.joinToString(" · ")
        val lower = combined.lowercase()
        if (combined.isNotBlank() && isPromo(lower)) return TravelParseOutcome.NotApplicable

        val isKnownRideApp = ridePackageHints.any { pkgLower.contains(it) || appLower.contains(it) }
        val rideKeywords = listOf(
            "your driver", "driver is", "driver arrived", "driver has arrived",
            "pickup", "pick-up", "pick up", "drop-off", "dropoff",
            "your ride", "your cab", "your taxi", "your auto", "cab arriving", "ride arriving",
            "arriving in", "heading to", "on your way to", "trip in progress"
        )
        val hasRideSignal = rideKeywords.any { lower.contains(it) }
        if (!isTrackedKey && !isKnownRideApp && !hasRideSignal) {
            return TravelParseOutcome.NotApplicable
        }

        val progress = extractRealProgress(n)
        if (lines.isEmpty() && progress == null) {
            return TravelParseOutcome.Unreadable("no readable ride text or progress in notification extras/views")
        }

        val arrived = Regex("""\b(has\s+arrived|driver\s+arrived|driver\s+is\s+here|arrived\s+at\s+pick-?up|waiting\s+(?:for\s+you\s+)?at\s+pick-?up|is\s+here|at\s+pick-?up)\b""", RegexOption.IGNORE_CASE)
            .containsMatchIn(combined) ||
            lines.any { it.equals("Arrived", ignoreCase = true) || it.startsWith("Arrived ", ignoreCase = true) }

        val pickupMinutes: Int? = if (arrived) {
            null
        } else {
            minRegex.find(combined)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..180 }
        }

        val plate: String? = (
            indianPlateRegex.find(combined)?.groupValues?.get(1)
                ?: labeledPlateRegex.find(combined)?.groupValues?.get(1)
                ?: bulletPlateRegex.find(combined)?.groupValues?.get(1)
            )?.trim()?.uppercase()?.takeIf { candidate ->
                candidate.any { it.isDigit() } &&
                    candidate.any { it.isLetter() } &&
                    candidate.length in 5..15 &&
                    !candidate.contains("MIN") &&
                    !candidate.contains("OTP") &&
                    !candidate.contains("PIN")
            }

        val rawDriver = lines.firstNotNullOfOrNull { line ->
            driverPrefixRegex.find(line)?.groupValues?.get(1)
                ?: labeledDriverRegex.find(line)?.groupValues?.get(1)
        }?.trim()
        val bannedDriverWords = setOf("your", "the", "a", "driver", "cab", "taxi", "ride", "auto", "car", "trip", "pickup", "uber", "ola", "lyft", "rapido", "bolt", "grab")
        val driverName = rawDriver?.takeIf { name ->
            val firstWord = name.substringBefore(' ').lowercase()
            firstWord !in bannedDriverWords && name.length in 2..28
        }

        val carModel = vehicleRegex.find(combined)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.length in 3..32 && !it.equals(plate, ignoreCase = true) }

        val destination = destinationRegex.find(combined)?.groupValues?.get(1)
            ?.trim()
            ?.trimEnd('.', ',', ';')
            ?.takeIf { dest ->
                dest.length in 2..42 &&
                    !dest.lowercase().startsWith("pick") &&
                    !dest.lowercase().startsWith("meet") &&
                    !dest.lowercase().startsWith("your driver")
            }

        val headline = lines.firstOrNull()?.take(64)
        val detail = lines.drop(1).firstOrNull()?.take(80)

        val present = buildList {
            if (driverName != null) add("driver")
            if (carModel != null) add("car")
            if (plate != null) add("plate")
            if (pickupMinutes != null) add("pickup_min")
            if (arrived) add("arrived")
            if (progress != null) add("progress")
            if (destination != null) add("destination")
        }

        if (present.isEmpty() && headline.isNullOrBlank()) {
            return TravelParseOutcome.Unreadable("ride notification had no readable fields")
        }

        return TravelParseOutcome.Parsed(
            ParsedRideNotification(
                driverName = driverName,
                carModel = carModel,
                plate = plate,
                pickupMinutes = pickupMinutes,
                arrived = arrived,
                progress = progress,
                destination = destination,
                headline = headline,
                detail = detail,
                presentFields = present.ifEmpty { listOf("status_text") }
            )
        )
    }

    fun parseFlight(
        context: Context,
        sbn: StatusBarNotification,
        n: Notification,
        appName: String,
        isTrackedKey: Boolean
    ): TravelParseOutcome<ParsedFlightNotification> {
        if (!isEligibleFlagsOrCategory(n)) return TravelParseOutcome.NotApplicable
        val pkgLower = sbn.packageName.lowercase()
        val appLower = appName.lowercase()
        // Never guess flights from calendar, email, messaging, or generic wallet/ticket apps
        if (calendarOrMailHints.any { pkgLower.contains(it) || appLower.contains(it) }) {
            return TravelParseOutcome.NotApplicable
        }

        val lines = collectLines(context, sbn, n)
        val combined = lines.joinToString(" · ")
        val lower = combined.lowercase()
        if (combined.isNotBlank() && isPromo(lower)) return TravelParseOutcome.NotApplicable

        val isKnownAirlineApp = airlinePackageHints.any { pkgLower.contains(it) || appLower.contains(it) }
        val hasFlightKeyword = listOf("flight", "boarding", "gate ", "terminal", "takeoff", "in flight", "landed", "departed")
            .any { lower.contains(it) }
        if (!isTrackedKey && !isKnownAirlineApp && !hasFlightKeyword) {
            return TravelParseOutcome.NotApplicable
        }

        val progress = extractRealProgress(n)
        if (lines.isEmpty() && progress == null) {
            return if (isKnownAirlineApp || isTrackedKey) {
                TravelParseOutcome.Unreadable("no readable flight text or progress in notification extras/views")
            } else {
                TravelParseOutcome.NotApplicable
            }
        }

        // Strict flight number: must be accompanied by airline app or flight context
        val flightNumber = flightNumRegex.findAll(combined).map { it.groupValues[1].trim() }.firstOrNull { cand ->
            val compact = cand.replace(" ", "").replace("-", "")
            val prefix = compact.take(2)
            // Exclude common non-flight patterns like PM12, AM10, 5G, 4G, 3D, etc.
            prefix !in setOf("AM", "PM", "KM", "MI", "RS", "IN", "ON", "AT", "TO", "BY", "PF", "GT", "NO") &&
                compact.length in 4..7
        }

        val gate = gateRegex.find(combined)?.groupValues?.get(1)?.trim()?.uppercase()
        val boarding = boardingRegex.find(combined)?.groupValues?.get(1)?.trim()
            ?.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

        var depTime = depTimeRegex.find(combined)?.groupValues?.get(1)?.trim()
        var arrTime = arrTimeRegex.find(combined)?.groupValues?.get(1)?.trim()
        if (depTime == null && arrTime == null) {
            val pair = timeArrowRegex.find(combined)
            if (pair != null) {
                depTime = pair.groupValues[1].trim()
                arrTime = pair.groupValues[2].trim()
            }
        }

        val present = buildList {
            if (flightNumber != null) add("flight_number")
            if (gate != null) add("gate")
            if (boarding != null) add("boarding")
            if (depTime != null) add("departure")
            if (arrTime != null) add("arrival")
            if (progress != null) add("progress")
        }

        // Require at least one explicit flight field (and if not a known airline app, require flightNumber or gate/boarding)
        if (present.isEmpty()) {
            return if (isKnownAirlineApp || isTrackedKey) {
                TravelParseOutcome.Unreadable("airline notification did not state flight number, gate, boarding, or times")
            } else {
                TravelParseOutcome.NotApplicable
            }
        }
        if (!isKnownAirlineApp && !isTrackedKey && flightNumber == null && gate == null) {
            return TravelParseOutcome.NotApplicable
        }

        return TravelParseOutcome.Parsed(
            ParsedFlightNotification(
                flightNumber = flightNumber,
                gate = gate,
                boarding = boarding,
                departureTime = depTime,
                arrivalTime = arrTime,
                progress = progress,
                presentFields = present
            )
        )
    }

    fun parseTransit(
        context: Context,
        sbn: StatusBarNotification,
        n: Notification,
        appName: String,
        isTrackedKey: Boolean
    ): TravelParseOutcome<ParsedTransitNotification> {
        if (!isEligibleFlagsOrCategory(n)) return TravelParseOutcome.NotApplicable
        val pkgLower = sbn.packageName.lowercase()
        val appLower = appName.lowercase()
        if (calendarOrMailHints.any { pkgLower.contains(it) || appLower.contains(it) }) {
            return TravelParseOutcome.NotApplicable
        }

        val lines = collectLines(context, sbn, n)
        val combined = lines.joinToString(" · ")
        val lower = combined.lowercase()
        if (combined.isNotBlank() && isPromo(lower)) return TravelParseOutcome.NotApplicable

        val isKnownTransitApp = transitPackageHints.any { pkgLower.contains(it) || appLower.contains(it) }
        val transitKeywords = listOf(
            "train", "platform", "pf ", "pf.", "express", "shatabdi", "rajdhani",
            "vande bharat", "metro", "subway", "tram", "bus ", "next stop", "station", "coach"
        )
        val hasTransitSignal = transitKeywords.any { lower.contains(it) }
        if (!isTrackedKey && !isKnownTransitApp && !hasTransitSignal) {
            return TravelParseOutcome.NotApplicable
        }

        val progress = extractRealProgress(n)
        if (lines.isEmpty() && progress == null) {
            return if (isKnownTransitApp || isTrackedKey) {
                TravelParseOutcome.Unreadable("no readable train/bus text or progress in notification extras/views")
            } else {
                TravelParseOutcome.NotApplicable
            }
        }

        val platform = platformRegex.find(combined)?.groupValues?.get(1)?.trim()?.uppercase()
        val statusRaw = transitStatusRegex.find(combined)?.groupValues?.get(1)?.trim()
        val status = statusRaw?.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        val isLate = status?.lowercase()?.let {
            it.contains("late") || it.contains("delay") || it.contains("cancel")
        } == true

        val depTime = depTimeRegex.find(combined)?.groupValues?.get(1)?.trim()
            ?: clockRegex.find(combined)?.groupValues?.get(1)?.trim()
            ?: minRegex.find(combined)?.let { "in ${it.groupValues[1]} min" }

        val matchedLineName = trainOrBusNameRegex.find(combined)?.groupValues?.get(1)?.trim()
        val name = matchedLineName
            ?: lines.firstOrNull()?.takeIf { it.isNotBlank() }?.take(48)

        val present = buildList {
            if (name != null) add("name")
            if (platform != null) add("platform")
            if (depTime != null) add("departure")
            if (status != null) add("status")
            if (progress != null) add("progress")
        }

        // For non-known apps, require at least platform or status or explicit train/bus line name
        val hasConcreteTransitField = platform != null || status != null || matchedLineName != null || progress != null
        if (!hasConcreteTransitField && !isKnownTransitApp && !isTrackedKey) {
            return TravelParseOutcome.NotApplicable
        }
        if (present.isEmpty() || (present.size == 1 && present[0] == "name" && !isKnownTransitApp && !isTrackedKey)) {
            return if (isKnownTransitApp || isTrackedKey) {
                TravelParseOutcome.Unreadable("rail/bus notification had no readable platform, departure, status, or progress")
            } else {
                TravelParseOutcome.NotApplicable
            }
        }

        return TravelParseOutcome.Parsed(
            ParsedTransitNotification(
                name = name,
                platform = platform,
                departureTime = depTime,
                status = status,
                isLate = isLate,
                progress = progress,
                presentFields = present
            )
        )
    }

    fun extractExtrasKeys(n: Notification): List<String> {
        return try {
            n.extras?.keySet()?.toList()?.sorted().orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
    }
}
