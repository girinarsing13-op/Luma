package com.example.overlay

import android.app.Notification
import android.service.notification.StatusBarNotification
import kotlin.math.roundToInt

/**
 * Parses real file-transfer notifications from Quick Share, Nearby Share, Bluetooth sharing
 * (com.android.bluetooth), Samsung Quick Share, Mi Share, OShare, and other allowed apps.
 *
 * Strict real-data rules:
 * - Only shows fields that really appear in the notification (file name, sender/recipient, %, complete/failed).
 * - Never invents a file name, person, or progress percentage.
 * - Cancel button comes ONLY from the notification's own action buttons.
 */
object TransferNotificationParser {

    enum class TransferState {
        ACTIVE,
        COMPLETE,
        FAILED
    }

    data class ParsedTransfer(
        val fileName: String?,
        val peerName: String?,
        val directionLabel: String?, // "Sending" | "Receiving" | "Sharing" | null
        val percent: Int?,           // 0..100 or null if indeterminate / not provided
        val indeterminate: Boolean,
        val state: TransferState,
        val cancelActionIndex: Int?
    )

    private val KNOWN_SHARE_PACKAGES = setOf(
        "com.android.bluetooth",
        "com.google.android.gms",
        "com.samsung.android.app.sharelive",
        "com.samsung.android.aware.service",
        "com.xiaomi.midrop",
        "com.miui.mishare.connectivity",
        "com.oplus.oshare",
        "com.coloros.oshare",
        "com.oneplus.oshare",
        "com.vivo.easyshare",
        "com.huawei.android.instantshare",
        "com.lenovo.anyshare.gps"
    )

    private val SHARE_KEYWORDS = listOf(
        "quick share",
        "nearby share",
        "bluetooth share",
        "bluetooth transfer",
        "file transfer",
        "sending file",
        "receiving file",
        "sending to",
        "receiving from",
        "sharing file",
        "sharing with",
        "transfer complete",
        "transfer failed",
        "file received",
        "file sent",
        "files sent",
        "files received",
        "incoming file",
        "sent via bluetooth",
        "received via bluetooth"
    )

    private val COMPLETE_KEYWORDS = listOf(
        "complete",
        "completed",
        "finished",
        "file received",
        "files received",
        "file sent",
        "files sent",
        "received from",
        "sent to"
    )

    private val FAILED_KEYWORDS = listOf(
        "failed",
        "couldn't send",
        "could not send",
        "couldn't receive",
        "could not receive",
        "declined",
        "rejected",
        "cancelled",
        "canceled",
        "unsuccessful",
        "unable to send",
        "error"
    )

    private val PERCENT_REGEX = Regex("""\b(\d{1,3})\s*%""")
    private val FILE_EXT_REGEX = Regex("""([^\s/\\:*?"<>|]+\.(?:jpg|jpeg|png|webp|heic|gif|mp4|mov|mkv|mp3|wav|m4a|pdf|zip|rar|7z|apk|doc|docx|xls|xlsx|ppt|pptx|txt|csv))""", RegexOption.IGNORE_CASE)
    private val PEER_REGEX = Regex("""(?:to|from|with)\s+([A-Z][\w' -]{1,28})""", RegexOption.IGNORE_CASE)

    fun isCandidate(sbn: StatusBarNotification, n: Notification): Boolean {
        val pkg = sbn.packageName.lowercase()
        val extras = n.extras ?: return false
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val sub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val combined = "$title $text $sub $big".lowercase()

        val hasProgress = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0 ||
            extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false) ||
            n.category == Notification.CATEGORY_PROGRESS
        val isOngoing = (n.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
            (n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0 ||
            sbn.isOngoing

        if (pkg == "com.android.bluetooth") {
            return hasProgress || isOngoing || SHARE_KEYWORDS.any { combined.contains(it) } ||
                combined.contains("bluetooth") && (combined.contains("file") || combined.contains("send") || combined.contains("receiv") || combined.contains("transfer"))
        }

        if (pkg == "com.google.android.gms") {
            // Only Quick Share / Nearby Share inside Google Play Services, never unrelated GMS notifications
            return combined.contains("quick share") || combined.contains("nearby share")
        }

        if (KNOWN_SHARE_PACKAGES.contains(pkg)) {
            return hasProgress || isOngoing || SHARE_KEYWORDS.any { combined.contains(it) } ||
                COMPLETE_KEYWORDS.any { combined.contains(it) } ||
                FAILED_KEYWORDS.any { combined.contains(it) }
        }

        // Any other allowed app: require clear file-transfer wording + progress/ongoing/completion
        val hasTransferWord = SHARE_KEYWORDS.any { combined.contains(it) }
        return hasTransferWord && (hasProgress || isOngoing || COMPLETE_KEYWORDS.any { combined.contains(it) } || FAILED_KEYWORDS.any { combined.contains(it) })
    }

    fun parse(sbn: StatusBarNotification, n: Notification): ParsedTransfer? {
        val extras = n.extras ?: return null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val sub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val combined = listOf(title, text, sub, big).filter { it.isNotBlank() }.joinToString(" · ")
        val low = combined.lowercase()

        val prog = extras.getInt(Notification.EXTRA_PROGRESS, -1)
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val indet = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)

        val progressPct: Int? = when {
            max > 0 && prog >= 0 -> ((prog.toFloat() / max.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
            else -> PERCENT_REGEX.find(combined)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 100)
        }

        val state = when {
            FAILED_KEYWORDS.any { low.contains(it) } -> TransferState.FAILED
            (max > 0 && prog >= max) || (progressPct == 100 && !indet) -> TransferState.COMPLETE
            COMPLETE_KEYWORDS.any { low.contains(it) } && !low.contains("sending") && !low.contains("receiving") -> TransferState.COMPLETE
            else -> TransferState.ACTIVE
        }

        val direction = when {
            low.contains("sending") || low.contains("sent") -> "Sending"
            low.contains("receiving") || low.contains("received") || low.contains("incoming") -> "Receiving"
            low.contains("sharing") || low.contains("quick share") || low.contains("nearby share") -> "Sharing"
            else -> null
        }

        // File name: prefer explicit filename with extension, otherwise clean title/text if it isn't just a status label
        val extFile = FILE_EXT_REGEX.find(combined)?.groupValues?.getOrNull(1)?.trim()
        val fileName = extFile ?: extractFallbackFileName(title, text)

        // Peer (sender / recipient) if explicitly mentioned ("to Alex", "from Maya", "with Pixel")
        val peerName = extractPeerName(title, text, sub)

        // Cancel action index ONLY from notification's own actions
        val actions = n.actions.orEmpty()
        val cancelIdx = actions.indexOfFirst { act ->
            val lbl = act.title?.toString()?.lowercase().orEmpty()
            lbl.contains("cancel") || lbl.contains("stop") || lbl.contains("decline") || lbl.contains("reject")
        }.takeIf { it >= 0 }

        // Require at least one real readable field (filename, peer, progress, or explicit complete/failed state)
        if (fileName == null && peerName == null && progressPct == null && !indet && state == TransferState.ACTIVE) {
            return null
        }

        return ParsedTransfer(
            fileName = fileName,
            peerName = peerName,
            directionLabel = direction,
            percent = if (state == TransferState.COMPLETE) 100 else progressPct,
            indeterminate = indet && progressPct == null && state == TransferState.ACTIVE,
            state = state,
            cancelActionIndex = cancelIdx
        )
    }

    private fun extractFallbackFileName(title: String, text: String): String? {
        val genericTitles = setOf(
            "quick share", "nearby share", "bluetooth share", "file transfer",
            "sending", "receiving", "sharing", "transfer complete", "transfer failed",
            "sending file", "receiving file", "sending files", "receiving files"
        )
        val cleanText = text.replace(PERCENT_REGEX, "").trim().trim('·', '-', ' ')
        if (cleanText.isNotEmpty() && cleanText.lowercase() !in genericTitles && !cleanText.lowercase().startsWith("sending to") && !cleanText.lowercase().startsWith("receiving from")) {
            return cleanText.take(44)
        }
        val cleanTitle = title.replace(PERCENT_REGEX, "").trim().trim('·', '-', ' ')
        if (cleanTitle.isNotEmpty() && cleanTitle.lowercase() !in genericTitles) {
            return cleanTitle.take(44)
        }
        return null
    }

    private fun extractPeerName(title: String, text: String, sub: String): String? {
        for (line in listOf(title, text, sub)) {
            val m = PEER_REGEX.find(line) ?: continue
            val candidate = m.groupValues.getOrNull(1)?.trim()?.trimEnd('.', ',', '·')
            if (!candidate.isNullOrBlank()) {
                val low = candidate.lowercase()
                if (low !in setOf("bluetooth", "quick share", "nearby share", "device", "your phone")) {
                    return candidate.take(28)
                }
            }
        }
        return null
    }
}
