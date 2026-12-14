package com.example.overlay

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.service.notification.StatusBarNotification
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import com.example.model.NavManeuver

data class ParsedNavNotification(
    val distance: String?,
    val distanceMeters: Float?,
    val road: String?,
    val toward: String?,
    val instruction: String?,
    val maneuver: NavManeuver?,
    val arrival: String?,
    val distanceLeft: String?,
    val iconBitmap: Bitmap?,
    val turnIconName: String,
    val turnIconSource: String, // "largeIcon" | "customView" | "smallIcon" | "none"
    val usedRemoteViews: Boolean,
    val hasCustomView: Boolean,
    val remoteViewsError: String?,
    val titleLength: Int,
    val textLength: Int,
    val subTextLength: Int,
    val hasLargeIcon: Boolean
) {
    val hasReadableData: Boolean
        get() = !distance.isNullOrBlank() ||
            !road.isNullOrBlank() ||
            !toward.isNullOrBlank() ||
            !instruction.isNullOrBlank() ||
            !arrival.isNullOrBlank() ||
            !distanceLeft.isNullOrBlank()
}

private data class NavTextToken(
    val text: String,
    val source: String, // "short", "title", "titleBig", "text", "bigText", "sub", "info", "summary", "line", "rv"
    val viewIdHint: String = ""
)

/**
 * Extracts real turn-by-turn navigation fields strictly from the maps notification:
 * - Turn icon: largeIcon -> notification's own custom view ImageView -> smallIcon
 * - Distance to next turn: from EXTRA_TITLE / shortCriticalText / RemoteViews distance view
 * - Road name (and optional "toward <destination>"): from EXTRA_TEXT / RemoteViews road view
 * - Arrival time & remaining distance left: from EXTRA_SUB_TEXT / ETA summary line
 *
 * Rules:
 * - Never invents "Turn right", street names, destinations, or routes.
 * - Normalizes Unicode no-break spaces (\u00A0, \u202F) used by ICU/Google Maps formatters.
 * - Inflates RemoteViews strictly with Context.CONTEXT_IGNORE_SECURITY (never CONTEXT_INCLUDE_CODE).
 */
object NavigationNotificationParser {

    private const val UNIT_PATTERN = """(?:km|mi|yd|yds|ft|m|metres?|meters?|miles?|feet|foot|yards?)"""

    private val standaloneDistRegex = Regex(
        """^(?:in\s+)?(\d+(?:[.,]\d+)?\s*$UNIT_PATTERN)\.?$""",
        RegexOption.IGNORE_CASE
    )

    private val leadingDistRegex = Regex(
        """^(?:in\s+)?(\d+(?:[.,]\d+)?\s*$UNIT_PATTERN)(?:\b|(?=[\s·•,\-/|]))""",
        RegexOption.IGNORE_CASE
    )

    private val inlineInDistRegex = Regex(
        """\bin\s+(\d+(?:[.,]\d+)?\s*$UNIT_PATTERN)\b""",
        RegexOption.IGNORE_CASE
    )

    private val trailingDistRegex = Regex(
        """[·•\-/|]\s*(\d+(?:[.,]\d+)?\s*$UNIT_PATTERN)$""",
        RegexOption.IGNORE_CASE
    )

    private val anyDistRegex = Regex(
        """\b(\d+(?:[.,]\d+)?\s*$UNIT_PATTERN)\b""",
        RegexOption.IGNORE_CASE
    )

    private val clockTimeRegex = Regex("""\b\d{1,2}:\d{2}(?:\s*[AaPp][Mm])?\b""")

    private val durationRegex = Regex(
        """\b\d+\s*(?:hrs?|hours?|mins?|minutes?|h\s+\d+\s*m)\b""",
        RegexOption.IGNORE_CASE
    )

    private val towardSplitRegex = Regex(
        """^(.*?)\s*\b(?:toward|towards)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val ontoRoadSplitRegex = Regex(
        """^(.+?)\s+(?:onto|on\s+to|into|on)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val maneuverPrefixes = listOf(
        "turn ", "slight ", "sharp ", "keep ", "merge", "take ", "exit ",
        "continue", "head ", "go ", "stay ", "make ", "u-turn", "uturn",
        "enter ", "at the roundabout", "roundabout", "traffic circle",
        "arrive", "destination", "fork", "ramp", "bear ", "follow ",
        "proceed", "recalculating", "rerouting", "searching for gps"
    )

    fun parse(
        context: Context,
        sbn: StatusBarNotification,
        n: Notification,
        actionTitles: List<String>
    ): ParsedNavNotification {
        val actionLabels = actionTitles.map { normalizeText(it).lowercase() }.toSet()
        val extras = n.extras

        val rawTitle = normalizeText(
            (extras?.getCharSequence(Notification.EXTRA_TITLE)
                ?: extras?.getCharSequence(Notification.EXTRA_TITLE_BIG))?.toString().orEmpty()
        )
        val rawText = normalizeText(
            (extras?.getCharSequence(Notification.EXTRA_TEXT)
                ?: extras?.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty()
        )
        val rawSubText = normalizeText(
            (extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)
                ?: extras?.getCharSequence(Notification.EXTRA_INFO_TEXT)
                ?: extras?.getCharSequence(Notification.EXTRA_SUMMARY_TEXT))?.toString().orEmpty()
        )
        val rawShort = normalizeText(
            extras?.getCharSequence("android.shortCriticalText")?.toString().orEmpty()
        )

        val titleLength = rawTitle.length
        val textLength = rawText.length
        val subTextLength = rawSubText.length
        @Suppress("DEPRECATION")
        val hasCustomView = n.contentView != null || n.bigContentView != null || n.headsUpContentView != null

        var distance: String? = null
        var road: String? = null
        var toward: String? = null
        var instruction: String? = null
        var arrival: String? = null
        var distanceLeft: String? = null

        // --- Step A: Explicit field mapping from standard extras ---

        // A1. subText -> arrival time & remaining distance left
        if (rawSubText.isNotBlank() && rawSubText.lowercase() !in actionLabels) {
            val (arr, left) = parseEtaAndDistanceLeft(rawSubText)
            arrival = arr
            distanceLeft = left
        }

        // A2. shortCriticalText -> distance if present
        if (rawShort.isNotBlank()) {
            standaloneDistRegex.find(rawShort)?.let {
                distance = formatDistance(it.groupValues[1])
            }
        }

        // A3. title -> distance (and optional road/maneuver if combined in title)
        if (rawTitle.isNotBlank() && rawTitle.lowercase() !in actionLabels) {
            val titleLines = rawTitle.split('\n').map { it.trim() }.filter { it.isNotBlank() }
            for (line in titleLines) {
                if (isArrivalSummary(line, "title") && arrival == null) {
                    val (arr, left) = parseEtaAndDistanceLeft(line)
                    arrival = arr
                    if (distanceLeft == null) distanceLeft = left
                    continue
                }
                val (distFound, rest) = extractDistanceFromLine(line)
                if (distFound != null && distance == null) {
                    distance = distFound
                }
                if (rest.isNotBlank()) {
                    assignRoadTowardOrInstruction(
                        rawLine = rest,
                        preferRoad = false,
                        currentRoad = road,
                        currentToward = toward,
                        currentInstruction = instruction,
                        onRoad = { road = it },
                        onToward = { toward = it },
                        onInstruction = { instruction = it }
                    )
                }
            }
        }

        // A4. text -> road (and optional "toward <dest>" or maneuver/ETA)
        if (rawText.isNotBlank() && rawText.lowercase() !in actionLabels) {
            val textLines = rawText.split('\n').map { it.trim() }.filter { it.isNotBlank() }
            for (line in textLines) {
                if (isArrivalSummary(line, "text")) {
                    val (arr, left) = parseEtaAndDistanceLeft(line)
                    if (arrival == null || (arr != null && arr.length > arrival!!.length)) arrival = arr
                    if (distanceLeft == null) distanceLeft = left
                    continue
                }
                val (distFound, rest) = if (distance == null) extractDistanceFromLine(line) else (null to line)
                if (distFound != null && distance == null) {
                    distance = distFound
                }
                if (rest.isNotBlank()) {
                    assignRoadTowardOrInstruction(
                        rawLine = rest,
                        preferRoad = true,
                        currentRoad = road,
                        currentToward = toward,
                        currentInstruction = instruction,
                        onRoad = { road = it },
                        onToward = { toward = it },
                        onInstruction = { instruction = it }
                    )
                }
            }
        }

        // --- Step B: RemoteViews & additional extra lines (fills any missing fields + custom turn icon) ---
        val extraTokens = ArrayList<NavTextToken>(8)
        if (extras != null) {
            val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            if (textLines != null) {
                for (l in textLines) {
                    val clean = normalizeText(l?.toString().orEmpty())
                    if (clean.isNotBlank() && clean.lowercase() !in actionLabels) {
                        extraTokens.add(NavTextToken(clean, "line"))
                    }
                }
            }
        }

        val rvExtract = extractFromRemoteViews(context, sbn.packageName, n, actionLabels)
        extraTokens.addAll(rvExtract.tokens)

        val dedupedExtra = deduplicateTokens(extraTokens)
        val consumed = HashSet<Int>()

        // B1. ETA / arrival lines from RemoteViews / textLines
        for ((idx, tok) in dedupedExtra.withIndex()) {
            val id = tok.viewIdHint
            val isEtaById = id.contains("eta") || id.contains("arrival") || id.contains("duration") ||
                id.contains("trip") || id.contains("remaining")
            if (isEtaById || isArrivalSummary(tok.text, tok.source)) {
                val (arr, left) = parseEtaAndDistanceLeft(tok.text)
                if (arrival == null && arr != null) arrival = arr
                if (distanceLeft == null && left != null) distanceLeft = left
                consumed.add(idx)
            }
        }

        // B2. Distance from RemoteViews
        if (distance == null) {
            for ((idx, tok) in dedupedExtra.withIndex()) {
                if (idx in consumed) continue
                val id = tok.viewIdHint
                val isDistId = id.contains("dist") || id.contains("distance") || id.contains("cue_distance")
                val standalone = standaloneDistRegex.find(tok.text)
                if (standalone != null) {
                    distance = formatDistance(standalone.groupValues[1])
                    consumed.add(idx)
                    break
                } else if (isDistId) {
                    val m = leadingDistRegex.find(tok.text) ?: inlineInDistRegex.find(tok.text)
                    if (m != null) {
                        distance = formatDistance(m.groupValues[1])
                        consumed.add(idx)
                        break
                    }
                }
            }
        }

        // B3. Remaining RemoteViews lines -> road / toward / instruction / distance
        for ((idx, tok) in dedupedExtra.withIndex()) {
            if (idx in consumed) continue
            val text = tok.text
            if (text.equals(rawTitle, ignoreCase = true) ||
                text.equals(rawText, ignoreCase = true) ||
                text.equals(rawSubText, ignoreCase = true)
            ) {
                continue
            }
            val (distFound, rest) = if (distance == null) extractDistanceFromLine(text) else (null to text)
            if (distFound != null && distance == null) {
                distance = distFound
            }
            if (rest.isNotBlank()) {
                val id = tok.viewIdHint
                val preferRoad = id.contains("road") || id.contains("street") ||
                    id.contains("primary_text") || id.contains("cue_text") || id.contains("destination")
                val preferTurn = id.contains("maneuver") || id.contains("turn") ||
                    id.contains("direction") || id.contains("instruction")
                if (preferTurn && instruction == null) {
                    instruction = rest
                } else {
                    assignRoadTowardOrInstruction(
                        rawLine = rest,
                        preferRoad = preferRoad || !preferTurn,
                        currentRoad = road,
                        currentToward = toward,
                        currentInstruction = instruction,
                        onRoad = { road = it },
                        onToward = { toward = it },
                        onInstruction = { instruction = it }
                    )
                }
            }
        }

        // Clean up leading "onto " if road came separately from instruction
        if (road != null && instruction != null) {
            val stripped = road!!.replace(Regex("""^(?:onto|on\s+to)\s+""", RegexOption.IGNORE_CASE), "").trim()
            if (stripped.isNotBlank()) road = stripped
        }
        if (road != null && road.equals(instruction, ignoreCase = true)) {
            road = null
        }
        if (toward != null && toward.equals(road, ignoreCase = true)) {
            toward = null
        }

        // Load real turn icon bitmap: largeIcon -> RemoteViews ImageView -> smallIcon
        val largeRes = NotificationMediaLoader.loadLargeIconBitmap(context, n, sbn.packageName)
        val hasLargeIcon = largeRes.bitmap != null || n.getLargeIcon() != null
        val (iconBitmap, turnIconSource) = when {
            largeRes.bitmap != null -> largeRes.bitmap to "largeIcon"
            rvExtract.turnBitmap != null -> rvExtract.turnBitmap to "customView"
            else -> {
                val smallBmp = try {
                    val smallDrawable = n.smallIcon?.loadDrawable(context)
                    if (smallDrawable != null) InstalledAppsLoader.drawableToBitmap(smallDrawable, 96) else null
                } catch (_: Throwable) {
                    null
                }
                if (smallBmp != null) smallBmp to "smallIcon" else null to "none"
            }
        }

        val maneuver = parseManeuver(instruction)
        val distanceMeters = parseDistanceMeters(distance)
        val turnIconName = maneuver?.iconName ?: inferTurnIconName(instruction, road)

        return ParsedNavNotification(
            distance = distance,
            distanceMeters = distanceMeters,
            road = road,
            toward = toward,
            instruction = instruction,
            maneuver = maneuver,
            arrival = arrival,
            distanceLeft = distanceLeft,
            iconBitmap = iconBitmap,
            turnIconName = turnIconName,
            turnIconSource = turnIconSource,
            usedRemoteViews = rvExtract.usedRemoteViews,
            hasCustomView = hasCustomView,
            remoteViewsError = rvExtract.error,
            titleLength = titleLength,
            textLength = textLength,
            subTextLength = subTextLength,
            hasLargeIcon = hasLargeIcon
        )
    }

    private fun extractDistanceFromLine(line: String): Pair<String?, String> {
        val standalone = standaloneDistRegex.find(line)
        if (standalone != null) {
            return formatDistance(standalone.groupValues[1]) to ""
        }
        val lead = leadingDistRegex.find(line)
        if (lead != null) {
            val rest = line.removeRange(lead.range).trim(' ', '-', '·', '•', ',', '/', '|')
            return formatDistance(lead.groupValues[1]) to rest
        }
        val inline = inlineInDistRegex.find(line)
        if (inline != null) {
            val rest = line.removeRange(inline.range)
                .replace(Regex("""\s{2,}"""), " ")
                .trim(' ', '-', '·', '•', ',')
            return formatDistance(inline.groupValues[1]) to rest
        }
        val trail = trailingDistRegex.find(line)
        if (trail != null) {
            val rest = line.removeRange(trail.range).trim(' ', '-', '·', '•', ',', '/', '|')
            return formatDistance(trail.groupValues[1]) to rest
        }
        return null to line
    }

    private fun parseEtaAndDistanceLeft(raw: String): Pair<String?, String?> {
        val parts = raw.split(Regex("""\s*[·•|]\s*"""))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (parts.size <= 1) {
            val clean = raw.trim()
            val standalone = standaloneDistRegex.find(clean)
            if (standalone != null) {
                return null to formatDistance(standalone.groupValues[1])
            }
            val distInEta = anyDistRegex.find(clean)
            if (distInEta != null && (clockTimeRegex.containsMatchIn(clean) || durationRegex.containsMatchIn(clean))) {
                val left = formatDistance(distInEta.groupValues[1])
                val arrPart = clean.removeRange(distInEta.range)
                    .replace(Regex("""\s*[·•\-/,]+\s*$"""), "")
                    .replace(Regex("""^\s*[·•\-/,]+\s*"""), "")
                    .replace(Regex("""\s{2,}"""), " ")
                    .trim()
                return arrPart.ifBlank { clean } to left
            }
            return clean.ifBlank { null } to null
        }

        var distLeft: String? = null
        val etaParts = ArrayList<String>(parts.size)
        for (p in parts) {
            val m = standaloneDistRegex.find(p)
            if (m != null && distLeft == null) {
                distLeft = formatDistance(m.groupValues[1])
            } else {
                etaParts.add(p)
            }
        }
        val arrStr = etaParts.joinToString(" · ").ifBlank { null }
        return arrStr to distLeft
    }

    private fun assignRoadTowardOrInstruction(
        rawLine: String,
        preferRoad: Boolean,
        currentRoad: String?,
        currentToward: String?,
        currentInstruction: String?,
        onRoad: (String) -> Unit,
        onToward: (String) -> Unit,
        onInstruction: (String) -> Unit
    ) {
        val parts = rawLine.split(Regex("""\s*[·•]\s*""")).map { it.trim() }.filter { it.isNotBlank() }
        var roadNow = currentRoad
        var towardNow = currentToward
        var instNow = currentInstruction

        for (p in parts) {
            // Check for explicit "toward <dest>" / "towards <dest>"
            val towardMatch = towardSplitRegex.find(p)
            if (towardMatch != null) {
                val before = towardMatch.groupValues[1].trim(' ', '-', ',', '/', '·', '•')
                val dest = towardMatch.groupValues[2].trim()
                if (dest.isNotBlank() && towardNow == null) {
                    towardNow = dest
                    onToward(dest)
                }
                if (before.isNotBlank()) {
                    if (looksLikeManeuver(before) && instNow == null) {
                        val onto = ontoRoadSplitRegex.find(before)
                        if (onto != null && looksLikeManeuver(onto.groupValues[1])) {
                            instNow = onto.groupValues[1].trim()
                            onInstruction(instNow)
                            val r = onto.groupValues[2].trim()
                            if (r.isNotBlank() && roadNow == null) {
                                roadNow = r
                                onRoad(r)
                            }
                        } else {
                            instNow = before
                            onInstruction(before)
                        }
                    } else if (roadNow == null && !looksLikePureManeuver(before)) {
                        roadNow = before
                        onRoad(before)
                    }
                }
                continue
            }

            // Check for combined "Turn right onto Main St"
            val ontoMatch = ontoRoadSplitRegex.find(p)
            if (ontoMatch != null && looksLikeManeuver(ontoMatch.groupValues[1])) {
                val left = ontoMatch.groupValues[1].trim()
                val right = ontoMatch.groupValues[2].trim()
                if (instNow == null) {
                    instNow = left
                    onInstruction(left)
                }
                if (roadNow == null && right.isNotBlank()) {
                    roadNow = right
                    onRoad(right)
                }
                continue
            }

            when {
                looksLikePureManeuver(p) -> {
                    if (instNow == null) {
                        instNow = p
                        onInstruction(p)
                    }
                }
                preferRoad && roadNow == null && !looksLikeManeuver(p) -> {
                    roadNow = p
                    onRoad(p)
                }
                looksLikeManeuver(p) && instNow == null -> {
                    instNow = p
                    onInstruction(p)
                }
                roadNow == null && p != instNow -> {
                    roadNow = p
                    onRoad(p)
                }
                instNow == null && p != roadNow -> {
                    instNow = p
                    onInstruction(p)
                }
            }
        }
    }

    private data class RemoteViewsExtract(
        val tokens: List<NavTextToken>,
        val turnBitmap: Bitmap?,
        val usedRemoteViews: Boolean,
        val error: String?
    )

    private fun extractFromRemoteViews(
        context: Context,
        pkg: String,
        n: Notification,
        actionLabels: Set<String>
    ): RemoteViewsExtract {
        val candidates = ArrayList<RemoteViews>(3)
        @Suppress("DEPRECATION")
        n.bigContentView?.let { candidates.add(it) }
        @Suppress("DEPRECATION")
        n.contentView?.let { candidates.add(it) }
        @Suppress("DEPRECATION")
        n.headsUpContentView?.let { candidates.add(it) }

        if (candidates.isEmpty()) {
            try {
                val builder = Notification.Builder.recoverBuilder(context, n)
                builder.createBigContentView()?.let { candidates.add(it) }
                builder.createContentView()?.let { candidates.add(it) }
            } catch (_: Throwable) {
            }
        }
        if (candidates.isEmpty()) {
            return RemoteViewsExtract(emptyList(), null, false, null)
        }

        val remoteCtx = try {
            // Strictly CONTEXT_IGNORE_SECURITY only — never load executable code from another app
            context.createPackageContext(pkg, Context.CONTEXT_IGNORE_SECURITY)
        } catch (_: Throwable) {
            context
        }

        val inflateContexts = listOf(
            ContextThemeWrapper(remoteCtx, android.R.style.Theme_DeviceDefault_NoActionBar),
            remoteCtx,
            context
        )

        val outTokens = ArrayList<NavTextToken>(8)
        var bestTurnBmp: Bitmap? = null
        var fallbackBmp: Bitmap? = null
        var inflatedAny = false
        var lastError: String? = null

        for (rv in candidates) {
            var root: View? = null
            for (ctx in inflateContexts) {
                root = try {
                    rv.apply(ctx, FrameLayout(ctx))
                } catch (t: Throwable) {
                    lastError = "${t.javaClass.simpleName}: ${t.message?.take(60) ?: "inflate failed"}"
                    null
                }
                if (root != null) break
            }
            if (root == null) continue
            inflatedAny = true
            lastError = null
            collectFromViewTree(
                view = root,
                remoteCtx = remoteCtx,
                actionLabels = actionLabels,
                outTokens = outTokens,
                onPreferredTurnBitmap = { bmp -> if (bestTurnBmp == null) bestTurnBmp = bmp },
                onFallbackBitmap = { bmp -> if (fallbackBmp == null) fallbackBmp = bmp }
            )
        }

        return RemoteViewsExtract(
            tokens = outTokens,
            turnBitmap = bestTurnBmp ?: fallbackBmp,
            usedRemoteViews = inflatedAny,
            error = if (inflatedAny) null else lastError
        )
    }

    private fun collectFromViewTree(
        view: View,
        remoteCtx: Context,
        actionLabels: Set<String>,
        outTokens: MutableList<NavTextToken>,
        onPreferredTurnBitmap: (Bitmap) -> Unit,
        onFallbackBitmap: (Bitmap) -> Unit
    ) {
        if (view.visibility != View.VISIBLE) return
        val idHint = if (view.id != View.NO_ID) {
            try {
                remoteCtx.resources.getResourceEntryName(view.id).lowercase()
            } catch (_: Throwable) {
                ""
            }
        } else {
            ""
        }

        when (view) {
            is Button -> return
            is TextView -> {
                if (idHint.contains("action") || idHint.contains("button") || idHint == "app_name_text" || idHint == "time") {
                    return
                }
                val raw = normalizeText(view.text?.toString().orEmpty())
                if (raw.isNotBlank()) {
                    for (line in raw.split('\n')) {
                        val clean = line.trim()
                        if (clean.isNotBlank() && clean.lowercase() !in actionLabels) {
                            outTokens.add(NavTextToken(clean, "rv", idHint))
                        }
                    }
                }
            }
            is ImageView -> {
                val isAppOrActionIcon = idHint.contains("app_icon") || idHint.contains("badge") ||
                    idHint.contains("action") || idHint.contains("profile")
                if (!isAppOrActionIcon) {
                    val d = view.drawable
                    if (d != null) {
                        val bmp = InstalledAppsLoader.drawableToBitmap(d, 96)
                        if (bmp != null) {
                            val looksLikeTurn = idHint.contains("turn") || idHint.contains("maneuver") ||
                                idHint.contains("cue") || idHint.contains("nav") || idHint.contains("icon") || idHint.contains("arrow")
                            if (looksLikeTurn) {
                                onPreferredTurnBitmap(bmp)
                            } else {
                                onFallbackBitmap(bmp)
                            }
                        }
                    }
                }
            }
            is ViewGroup -> {
                for (i in 0 until view.childCount) {
                    collectFromViewTree(
                        view.getChildAt(i),
                        remoteCtx,
                        actionLabels,
                        outTokens,
                        onPreferredTurnBitmap,
                        onFallbackBitmap
                    )
                }
            }
        }
    }

    private fun deduplicateTokens(tokens: List<NavTextToken>): List<NavTextToken> {
        val byKey = LinkedHashMap<String, NavTextToken>()
        for (tok in tokens) {
            val key = tok.text.lowercase()
            val existing = byKey[key]
            if (existing == null) {
                byKey[key] = tok
            } else if (existing.viewIdHint.isBlank() && tok.viewIdHint.isNotBlank()) {
                byKey[key] = existing.copy(viewIdHint = tok.viewIdHint)
            }
        }
        return byKey.values.toList()
    }

    private fun normalizeText(raw: String): String {
        return raw
            .replace('\u00A0', ' ')
            .replace('\u202F', ' ')
            .replace('\u2009', ' ')
            .replace('\u2007', ' ')
            .replace(Regex("""[ \t]+"""), " ")
            .trim()
    }

    private fun formatDistance(raw: String): String {
        val clean = normalizeText(raw)
        val m = Regex("""^(\d+(?:[.,]\d+)?)\s*([A-Za-z]+)$""").find(clean) ?: return clean
        val num = m.groupValues[1]
        val unit = when (m.groupValues[2].lowercase()) {
            "meter", "meters", "metre", "metres" -> "m"
            "mile", "miles" -> "mi"
            "foot", "feet" -> "ft"
            "yard", "yards", "yds" -> "yd"
            else -> m.groupValues[2].lowercase()
        }
        return "$num $unit"
    }

    private fun isArrivalSummary(text: String, source: String): Boolean {
        val l = text.lowercase()
        val hasClock = clockTimeRegex.containsMatchIn(text)
        val hasDur = durationRegex.containsMatchIn(text)
        val hasEtaWord = l.contains("eta") || l.contains("arrival") || l.contains("arriving") || l.contains("arrive")
        if (hasEtaWord) return true
        if (hasClock && (hasDur || text.contains('·') || text.contains('•') || source == "sub")) return true
        if (hasDur && (text.contains('·') || text.contains('•') || text.contains('(') || source == "sub")) return true
        if (hasDur && !looksLikeManeuver(text)) return true
        return false
    }

    private fun looksLikeManeuver(text: String): Boolean {
        val l = text.lowercase().trim()
        return maneuverPrefixes.any { l.startsWith(it) } ||
            l.contains("turn right") || l.contains("turn left") ||
            l.contains("keep right") || l.contains("keep left") ||
            l.contains("slight right") || l.contains("slight left") ||
            l.contains("sharp right") || l.contains("sharp left") ||
            l.contains("u-turn") || l.contains("roundabout") ||
            l.contains("take exit") || l.contains("take the exit")
    }

    private fun looksLikePureManeuver(text: String): Boolean {
        val l = text.lowercase().trim()
        return l == "turn right" || l == "turn left" ||
            l == "slight right" || l == "slight left" ||
            l == "sharp right" || l == "sharp left" ||
            l == "keep right" || l == "keep left" ||
            l == "continue" || l == "go straight" || l == "continue straight" ||
            l == "make a u-turn" || l == "u-turn" ||
            l == "merge" || l == "merge left" || l == "merge right" ||
            l.startsWith("take exit") || l.startsWith("take the exit") ||
            (l.startsWith("head ") && !l.contains(" on ") && !l.contains(" toward "))
    }

    /**
     * Parses a schematic NavManeuver strictly from the navigation instruction text.
     * Never guesses or invents a turn; returns null when the instruction cannot be understood.
     * Roundabout and merge map to STRAIGHT only when the text explicitly says straight.
     */
    fun parseManeuver(instruction: String?): NavManeuver? {
        val raw = instruction?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val l = raw.lowercase()

        val isRoundaboutOrMerge = l.contains("roundabout") || l.contains("traffic circle") ||
            l.contains("rotary") || l.contains("merge") || l.contains("kreisverkehr") ||
            l.contains("rond-point") || l.contains("rotonda") || l.contains("glorieta")
        if (isRoundaboutOrMerge) {
            val explicitStraight = l.contains("straight") || l.contains("geradeaus") ||
                l.contains("tout droit") || l.contains("recto") || l.contains("dritto") || l.contains("सीधे")
            return if (explicitStraight) NavManeuver.STRAIGHT else null
        }

        return when {
            l.contains("u-turn") || l.contains("u turn") || l.contains("uturn") ||
                l.contains("wenden") || l.contains("demi-tour") || l.contains("cambio de sentido") ||
                l.contains("inversione a u") || l.contains("retorno") || l.contains("यू-टर्न") ->
                NavManeuver.U_TURN

            l.contains("arrive") || l.contains("arrived") || l.contains("destination") ||
                l.contains("ziel") || l.contains("ankunft") || l.contains("arrivée") ||
                l.contains("llegada") || l.contains("destinazione") || l.contains("destino") ||
                l.contains("पहुँच") ->
                NavManeuver.ARRIVE

            l.contains("sharp right") || l.contains("scharf rechts") ||
                l.contains("complètement à droite") || l.contains("giro cerrado a la derecha") ||
                l.contains("svolta a gomito a destra") || l.contains("तेज़ दाएँ") ->
                NavManeuver.SHARP_RIGHT

            l.contains("sharp left") || l.contains("scharf links") ||
                l.contains("complètement à gauche") || l.contains("giro cerrado a la izquierda") ||
                l.contains("svolta a gomito a sinistra") || l.contains("तेज़ बाएँ") ->
                NavManeuver.SHARP_LEFT

            l.contains("slight right") || l.contains("slightly right") || l.contains("bear right") ||
                l.contains("keep right") || l.contains("stay right") || l.contains("leicht rechts") ||
                l.contains("halb rechts") || l.contains("rechts halten") || l.contains("serrer à droite") ||
                l.contains("légèrement à droite") || l.contains("ligeramente a la derecha") ||
                l.contains("mantente a la derecha") || l.contains("tieni la destra") ||
                l.contains("हल्का दाएँ") || l.contains("दाएँ रहें") ->
                NavManeuver.SLIGHT_RIGHT

            l.contains("slight left") || l.contains("slightly left") || l.contains("bear left") ||
                l.contains("keep left") || l.contains("stay left") || l.contains("leicht links") ||
                l.contains("halb links") || l.contains("links halten") || l.contains("serrer à gauche") ||
                l.contains("légèrement à gauche") || l.contains("ligeramente a la izquierda") ||
                l.contains("mantente a la izquierda") || l.contains("tieni la sinistra") ||
                l.contains("हल्का बाएँ") || l.contains("बाएँ रहें") ->
                NavManeuver.SLIGHT_LEFT

            l.contains("turn right") || l.contains("right onto") || l.contains("right on ") ||
                l.contains("right toward") || l.contains("take right") || l == "right" ||
                l.contains("rechts abbiegen") || l.contains("nach rechts") ||
                l.contains("tourner à droite") || l.contains("à droite") ||
                l.contains("a la derecha") || l.contains("a destra") ||
                l.contains("à direita") || l.contains("दाएँ मुड़ें") || l.contains("दाहिने") ->
                NavManeuver.RIGHT

            l.contains("turn left") || l.contains("left onto") || l.contains("left on ") ||
                l.contains("left toward") || l.contains("take left") || l == "left" ||
                l.contains("links abbiegen") || l.contains("nach links") ||
                l.contains("tourner à gauche") || l.contains("à gauche") ||
                l.contains("a la izquierda") || l.contains("a sinistra") ||
                l.contains("à esquerda") || l.contains("बाएँ मुड़ें") || l.contains("बाएँ") ->
                NavManeuver.LEFT

            l.contains("continue") || l.contains("go straight") || l.contains("straight") ||
                l.startsWith("head ") || l.startsWith("follow ") || l.startsWith("stay on") ||
                l.contains("geradeaus") || l.contains("weiter") || l.contains("continuer") ||
                l.contains("tout droit") || l.contains("continúa") || l.contains("recto") ||
                l.contains("prosegui") || l.contains("dritto") || l.contains("siga") ||
                l.contains("सीधे") ->
                NavManeuver.STRAIGHT

            else -> null
        }
    }

    /**
     * Converts a formatted notification distance (e.g. "250 m", "1.2 km", "500 ft", "0.3 mi") into meters.
     * Returns null if no distance is present or cannot be parsed.
     */
    fun parseDistanceMeters(distance: String?): Float? {
        val raw = distance?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val m = Regex("""^(\d+(?:[.,]\d+)?)\s*([A-Za-z]+)$""").find(raw) ?: return null
        val value = m.groupValues[1].replace(',', '.').toFloatOrNull() ?: return null
        val unit = m.groupValues[2].lowercase()
        val meters = when (unit) {
            "m", "meter", "meters", "metre", "metres" -> value
            "km" -> value * 1000f
            "ft", "foot", "feet" -> value * 0.3048f
            "yd", "yds", "yard", "yards" -> value * 0.9144f
            "mi", "mile", "miles" -> value * 1609.344f
            else -> return null
        }
        return meters.coerceAtLeast(0f)
    }

    private fun inferTurnIconName(instruction: String?, road: String?): String {
        val combined = listOfNotNull(instruction, road).joinToString(" ").lowercase()
        return when {
            combined.contains("arrive") || combined.contains("destination") -> "flag"
            combined.contains("right") -> "turnr"
            combined.contains("left") -> "turnl"
            else -> "navup"
        }
    }
}
