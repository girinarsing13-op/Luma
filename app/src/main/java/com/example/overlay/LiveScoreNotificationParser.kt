package com.example.overlay

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.service.notification.StatusBarNotification

data class ParsedLiveScore(
    val sport: String, // "cricket" | "football" | "general"
    val competition: String?,
    val teamA: String,
    val teamB: String,
    val scoreA: String,
    val scoreB: String,
    val oversOrPeriod: String?,
    val statusLine: String?,
    val scorers: String?,
    val eventWord: String?,
    val eventDetail: String?,
    val eventSignature: String?,
    val logoBitmap: Bitmap?
)

/**
 * Parses real live sports notifications from allowed sports apps (Cricket, Football, Basketball, etc.).
 * Strictly reads only fields the notification actually provides — never invents teams, logos, scores, or events.
 */
object LiveScoreNotificationParser {
    private val sportsPackageHints = listOf(
        "cricbuzz", "espncricinfo", "espn", "fotmob", "sofascore", "flashscore",
        "onefootball", "livescore", "googlequicksearchbox", "cricinfo", "fancode",
        "hotstar", "jio", "nba", "nfl", "mlb", "nhl", "thescore", "bleacherreport",
        "bbc.sport", "skysports", "yahoo.mobile.client.android.sportacular", "crex", "cricket"
    )

    // Matches cricket score like "IND 184/3 (18.4)" or "IND 184-3"
    private val cricketScoreRegex = Regex("""\b([A-Z]{2,5}|[A-Za-z][A-Za-z .]{1,16})\s+(\d{1,3}[/-]\d{1,2}|\d{1,3})(?:\s*\((\d{1,2}(?:\.\d)?(?:\s*ov)?)\))?""")
    // Matches football / general score like "ARS 2 - 1 LIV" or "Arsenal 2 - 1 Liverpool"
    private val footballVsRegex = Regex("""^(.{2,22}?)\s+(\d{1,3})\s*[-–:]\s*(\d{1,3})\s+(.{2,22})$""")
    private val minuteRegex = Regex("""\b(\d{1,3}(?:\+\d)?['′]|HT|FT|Half\s*Time|Full\s*Time|Live|Q[1-4]|OT|\d+(?:\.\d)?\s*ov(?:ers?)?)\b""", RegexOption.IGNORE_CASE)

    private val eventPatterns: List<Pair<String, Regex>> = listOf(
        "SIX!" to Regex("""\b(SIX!?|6 runs|maximum)\b""", RegexOption.IGNORE_CASE),
        "WICKET!" to Regex("""\b(WICKET!?|OUT!?|BOWLED|CAUGHT|LBW|RUN OUT)\b""", RegexOption.IGNORE_CASE),
        "GOAL!" to Regex("""\b(GOAL!?|SCORED|PENALTY GOAL)\b""", RegexOption.IGNORE_CASE),
        "WIN!" to Regex("""\b(WON BY|WINS BY|VICTORY|MATCH WON)\b""", RegexOption.IGNORE_CASE)
    )

    fun parse(context: Context, sbn: StatusBarNotification, n: Notification): ParsedLiveScore? {
        val pkgLower = sbn.packageName.lowercase()
        val extras = n.extras ?: return null
        val isOngoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val combined = listOf(title, text, bigText, subText).filter { it.isNotBlank() }.joinToString(" · ")
        if (combined.isBlank()) return null

        val isKnownSportsPkg = sportsPackageHints.any { pkgLower.contains(it) }
        val looksLikeScore = looksLikeSportsScore(combined, isKnownSportsPkg)
        if (!looksLikeScore) return null
        // For Google app (googlequicksearchbox), require ongoing or clear score pattern so general news isn't captured
        if (pkgLower.contains("googlequicksearchbox") && !isOngoing && !combined.contains(" vs ", ignoreCase = true) && footballVsRegex.find(title) == null) {
            return null
        }

        val largeIcon = NotificationMediaLoader.loadSenderOrCallerAvatar(
            context = context,
            n = n,
            sourcePkg = sbn.packageName,
            compatPerson = null,
            messagingStyle = null,
            messageDataFallback = null
        ).bitmap

        // Detect event strictly from notification content
        var eventWord: String? = null
        var eventDetail: String? = null
        var eventSig: String? = null
        for ((word, rx) in eventPatterns) {
            if (rx.containsMatchIn(combined)) {
                eventWord = word
                eventDetail = (bigText.ifBlank { text }).take(84).takeIf { it.isNotBlank() }
                eventSig = "${sbn.packageName}|$word|${title.take(30)}|${text.take(40)}"
                break
            }
        }

        // 1. Try Cricket format ("IND 184/3 (18.4)" / "need 24 runs" / "overs")
        val isCricket = combined.contains("ov", ignoreCase = true) ||
            combined.contains("wicket", ignoreCase = true) ||
            combined.contains("runs", ignoreCase = true) ||
            combined.contains("inning", ignoreCase = true) ||
            pkgLower.contains("cric") ||
            Regex("""\b\d{1,3}/\d{1,2}\b""").containsMatchIn(combined)

        if (isCricket) {
            val matches = cricketScoreRegex.findAll(listOf(title, text, bigText).joinToString("  ")).toList()
            if (matches.isNotEmpty()) {
                val first = matches[0]
                val second = matches.getOrNull(1)
                val teamA = first.groupValues[1].trim()
                val scoreA = first.groupValues[2].trim()
                val ovA = first.groupValues[3].trim().takeIf { it.isNotEmpty() }
                val teamB = second?.groupValues?.get(1)?.trim() ?: extractSecondTeamFromVs(title, teamA) ?: ""
                val scoreB = second?.groupValues?.get(2)?.trim() ?: ""
                val statusLine = listOf(text, bigText, subText)
                    .map { it.trim() }
                    .firstOrNull { line ->
                        line.isNotBlank() &&
                            !line.equals(title, ignoreCase = true) &&
                            (line.contains("need", ignoreCase = true) ||
                                line.contains("lead", ignoreCase = true) ||
                                line.contains("trail", ignoreCase = true) ||
                                line.contains("won", ignoreCase = true) ||
                                line.contains("opt", ignoreCase = true) ||
                                line.contains("ov", ignoreCase = true) ||
                                line.length <= 64)
                    }
                return ParsedLiveScore(
                    sport = "cricket",
                    competition = subText.takeIf { it.isNotBlank() && it != statusLine },
                    teamA = teamA,
                    teamB = teamB,
                    scoreA = scoreA,
                    scoreB = scoreB,
                    oversOrPeriod = ovA ?: minuteRegex.find(combined)?.groupValues?.get(1),
                    statusLine = statusLine,
                    scorers = null,
                    eventWord = eventWord,
                    eventDetail = eventDetail,
                    eventSignature = eventSig,
                    logoBitmap = largeIcon
                )
            }
        }

        // 2. Try Football / General "TeamA 2 - 1 TeamB" format
        val linesToCheck = listOf(title, text, bigText.lines().firstOrNull().orEmpty())
        for (candidate in linesToCheck) {
            val m = footballVsRegex.find(candidate.trim())
            if (m != null) {
                val teamA = m.groupValues[1].trim()
                val scoreA = m.groupValues[2].trim()
                val scoreB = m.groupValues[3].trim()
                val teamB = m.groupValues[4].trim()
                val period = minuteRegex.find(combined)?.groupValues?.get(1)
                val statusLine = listOf(text, bigText)
                    .firstOrNull { it.isNotBlank() && !it.equals(candidate, ignoreCase = true) }
                    ?.take(72)
                return ParsedLiveScore(
                    sport = "football",
                    competition = subText.takeIf { it.isNotBlank() },
                    teamA = teamA,
                    teamB = teamB,
                    scoreA = scoreA,
                    scoreB = scoreB,
                    oversOrPeriod = period,
                    statusLine = statusLine,
                    scorers = bigText.takeIf { it.isNotBlank() && it != statusLine && it != candidate }?.take(88),
                    eventWord = eventWord,
                    eventDetail = eventDetail,
                    eventSignature = eventSig,
                    logoBitmap = largeIcon
                )
            }
        }

        // 3. Fallback for known sports app ongoing score notification with custom phrasing
        if (isKnownSportsPkg && isOngoing && title.isNotBlank()) {
            val period = minuteRegex.find(combined)?.groupValues?.get(1)
            return ParsedLiveScore(
                sport = if (isCricket) "cricket" else "general",
                competition = subText.takeIf { it.isNotBlank() },
                teamA = title.take(28),
                teamB = "",
                scoreA = "",
                scoreB = "",
                oversOrPeriod = period,
                statusLine = (text.ifBlank { bigText }).take(72).takeIf { it.isNotBlank() },
                scorers = null,
                eventWord = eventWord,
                eventDetail = eventDetail,
                eventSignature = eventSig,
                logoBitmap = largeIcon
            )
        }
        return null
    }

    private fun looksLikeSportsScore(combined: String, isKnownSportsPkg: Boolean): Boolean {
        if (isKnownSportsPkg) {
            if (Regex("""\b\d{1,3}\s*[-–:/]\s*\d{1,3}\b""").containsMatchIn(combined)) return true
            if (combined.contains(" vs ", ignoreCase = true)) return true
            if (minuteRegex.containsMatchIn(combined)) return true
            if (combined.contains("runs", ignoreCase = true) || combined.contains("wicket", ignoreCase = true)) return true
        } else {
            val hasScoreNumbers = Regex("""\b\d{1,3}\s*[-–:]\s*\d{1,3}\b""").containsMatchIn(combined) ||
                Regex("""\b\d{1,3}/\d{1,2}\b""").containsMatchIn(combined)
            val hasSportsCue = minuteRegex.containsMatchIn(combined) ||
                combined.contains(" vs ", ignoreCase = true) ||
                combined.contains("runs", ignoreCase = true) ||
                combined.contains("wicket", ignoreCase = true) ||
                combined.contains("goal", ignoreCase = true)
            if (hasScoreNumbers && hasSportsCue) return true
        }
        return false
    }

    private fun extractSecondTeamFromVs(title: String, firstTeam: String): String? {
        val parts = title.split(Regex("""\s+(?:vs\.?|v)\s+""", RegexOption.IGNORE_CASE))
        if (parts.size < 2) return null
        val a = parts[0].trim()
        val b = parts[1].trim()
        return if (a.contains(firstTeam, ignoreCase = true)) b.take(18) else a.take(18)
    }
}
