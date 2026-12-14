package com.example.overlay

import android.app.Notification
import android.app.Person
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.os.BundleCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Strictly in-memory metadata report for recent notifications to diagnose issues.
 * NEVER stores message text, sender/caller names, conversation titles, or URI paths.
 * NEVER writes to disk.
 */
data class NotificationReportEntry(
    val id: Long,
    internal val sbnKey: String,
    val packageName: String,
    val category: String,
    val flags: Int,
    val flagNames: List<String>,
    val extrasKeys: List<String>,
    val actionTitles: List<String>,
    val hasLargeIcon: Boolean,
    val hasPersonIcon: Boolean,
    val hasCustomView: Boolean,
    val postedAtMs: Long,
    val removedAtMs: Long? = null,
    val removedReason: String? = null,
    val outcome: String
)

object NotificationReportStore {
    private const val MAX_ENTRIES = 80
    private val seq = AtomicLong(1L)
    private val lock = Any()
    private val entries = ArrayDeque<NotificationReportEntry>(MAX_ENTRIES + 4)

    private val _report = MutableStateFlow<List<NotificationReportEntry>>(emptyList())
    val report: StateFlow<List<NotificationReportEntry>> = _report.asStateFlow()

    fun recordPosted(sbn: StatusBarNotification, outcome: String) {
        val n = sbn.notification
        val extrasKeys = try {
            n?.extras?.keySet()?.sorted().orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        val actionTitles = try {
            n?.actions?.mapNotNull { it.title?.toString()?.trim()?.takeIf { t -> t.isNotEmpty() } }.orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        val flags = n?.flags ?: 0
        val flagNames = decodeFlags(flags)

        val hasLargeIcon = detectLargeIcon(n)
        val hasPersonIcon = detectPersonIcon(n)
        val hasCustomView = detectCustomView(n)

        val entry = NotificationReportEntry(
            id = seq.getAndIncrement(),
            sbnKey = sbn.key,
            packageName = sbn.packageName.orEmpty(),
            category = n?.category?.takeIf { it.isNotBlank() } ?: "none",
            flags = flags,
            flagNames = flagNames,
            extrasKeys = extrasKeys,
            actionTitles = actionTitles,
            hasLargeIcon = hasLargeIcon,
            hasPersonIcon = hasPersonIcon,
            hasCustomView = hasCustomView,
            postedAtMs = System.currentTimeMillis(),
            outcome = outcome
        )

        synchronized(lock) {
            entries.addFirst(entry)
            while (entries.size > MAX_ENTRIES) {
                entries.removeLast()
            }
            _report.value = entries.toList()
        }
    }

    fun recordRemoved(sbn: StatusBarNotification, reason: Int) {
        val now = System.currentTimeMillis()
        val reasonText = decodeRemovalReason(reason)
        synchronized(lock) {
            val idx = entries.indexOfFirst { it.sbnKey == sbn.key && it.removedAtMs == null }
            if (idx >= 0) {
                val old = entries[idx]
                entries[idx] = old.copy(
                    removedAtMs = now,
                    removedReason = reasonText
                )
                _report.value = entries.toList()
            } else {
                // Notification was posted before report started; add a removal-only metadata entry
                val n = sbn.notification
                val entry = NotificationReportEntry(
                    id = seq.getAndIncrement(),
                    sbnKey = sbn.key,
                    packageName = sbn.packageName.orEmpty(),
                    category = n?.category?.takeIf { it.isNotBlank() } ?: "none",
                    flags = n?.flags ?: 0,
                    flagNames = decodeFlags(n?.flags ?: 0),
                    extrasKeys = try { n?.extras?.keySet()?.sorted().orEmpty() } catch (_: Throwable) { emptyList() },
                    actionTitles = try { n?.actions?.mapNotNull { it.title?.toString()?.trim()?.takeIf { t -> t.isNotEmpty() } }.orEmpty() } catch (_: Throwable) { emptyList() },
                    hasLargeIcon = detectLargeIcon(n),
                    hasPersonIcon = detectPersonIcon(n),
                    hasCustomView = detectCustomView(n),
                    postedAtMs = sbn.postTime,
                    removedAtMs = now,
                    removedReason = reasonText,
                    outcome = "Removed (posted earlier)"
                )
                entries.addFirst(entry)
                while (entries.size > MAX_ENTRIES) {
                    entries.removeLast()
                }
                _report.value = entries.toList()
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            _report.value = emptyList()
        }
    }

    fun formatReportText(): String {
        val snapshot = _report.value
        if (snapshot.isEmpty()) return "LUMA Notification Report (empty)"
        val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("LUMA Notification Report (${snapshot.size} recent entries, metadata only)")
        sb.appendLine("Android API: ${Build.VERSION.SDK_INT}")
        sb.appendLine("---")
        for (e in snapshot) {
            val posted = fmt.format(Date(e.postedAtMs))
            val removed = e.removedAtMs?.let { rm ->
                val dtMs = (rm - e.postedAtMs).coerceAtLeast(0L)
                "${fmt.format(Date(rm))} (+${dtMs}ms${e.removedReason?.let { ", $it" } ?: ""})"
            } ?: "still active / not removed"
            sb.appendLine("Package: ${e.packageName}")
            sb.appendLine("  Outcome: ${e.outcome}")
            sb.appendLine("  Category: ${e.category}")
            sb.appendLine("  Flags: 0x${e.flags.toString(16)} [${e.flagNames.joinToString(", ")}]")
            sb.appendLine("  Icons/Views: largeIcon=${e.hasLargeIcon}, personIcon=${e.hasPersonIcon}, customView=${e.hasCustomView}")
            sb.appendLine("  Actions: [${e.actionTitles.joinToString(", ")}]")
            sb.appendLine("  Extras keys: [${e.extrasKeys.joinToString(", ")}]")
            sb.appendLine("  Posted: $posted | Removed: $removed")
            sb.appendLine()
        }
        return sb.toString().trimEnd()
    }

    private fun detectLargeIcon(n: Notification?): Boolean {
        if (n == null) return false
        if (try { n.getLargeIcon() != null } catch (_: Throwable) { false }) return true
        val extras = n.extras ?: return false
        return try {
            @Suppress("DEPRECATION")
            extras.get(Notification.EXTRA_LARGE_ICON) != null ||
                extras.get(Notification.EXTRA_LARGE_ICON_BIG) != null
        } catch (_: Throwable) {
            false
        }
    }

    private fun detectPersonIcon(n: Notification?): Boolean {
        if (n == null) return false
        val msgStyle = try {
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        } catch (_: Throwable) {
            null
        }
        if (msgStyle != null) {
            if (msgStyle.messages.any { it.person?.icon != null }) return true
            if (msgStyle.user.icon != null) return true
        }
        val extras = n.extras ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val callPerson = try {
                BundleCompat.getParcelable(extras, Notification.EXTRA_CALL_PERSON, Person::class.java)
            } catch (_: Throwable) {
                null
            }
            if (callPerson?.icon != null) return true
            val people = try {
                BundleCompat.getParcelableArrayList(extras, Notification.EXTRA_PEOPLE_LIST, Person::class.java)
            } catch (_: Throwable) {
                null
            }
            if (people?.any { it.icon != null } == true) return true
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun detectCustomView(n: Notification?): Boolean {
        if (n == null) return false
        return n.contentView != null || n.bigContentView != null || n.headsUpContentView != null
    }

    private fun decodeFlags(flags: Int): List<String> {
        val out = ArrayList<String>(6)
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0) out.add("ONGOING")
        if ((flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) out.add("FOREGROUND_SERVICE")
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) out.add("GROUP_SUMMARY")
        if ((flags and Notification.FLAG_AUTO_CANCEL) != 0) out.add("AUTO_CANCEL")
        if ((flags and Notification.FLAG_NO_CLEAR) != 0) out.add("NO_CLEAR")
        if ((flags and Notification.FLAG_LOCAL_ONLY) != 0) out.add("LOCAL_ONLY")
        if ((flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0) out.add("ONLY_ALERT_ONCE")
        if ((flags and Notification.FLAG_HIGH_PRIORITY) != 0) out.add("HIGH_PRIORITY")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && (flags and Notification.FLAG_BUBBLE) != 0) {
            out.add("BUBBLE")
        }
        return out
    }

    private fun decodeRemovalReason(reason: Int): String? {
        if (reason < 0) return null
        return when (reason) {
            NotificationListenerService.REASON_CLICK -> "REASON_CLICK"
            NotificationListenerService.REASON_CANCEL -> "REASON_CANCEL"
            NotificationListenerService.REASON_CANCEL_ALL -> "REASON_CANCEL_ALL"
            NotificationListenerService.REASON_ERROR -> "REASON_ERROR"
            NotificationListenerService.REASON_PACKAGE_CHANGED -> "REASON_PACKAGE_CHANGED"
            NotificationListenerService.REASON_USER_STOPPED -> "REASON_USER_STOPPED"
            NotificationListenerService.REASON_PACKAGE_BANNED -> "REASON_PACKAGE_BANNED"
            NotificationListenerService.REASON_APP_CANCEL -> "REASON_APP_CANCEL"
            NotificationListenerService.REASON_APP_CANCEL_ALL -> "REASON_APP_CANCEL_ALL"
            NotificationListenerService.REASON_LISTENER_CANCEL -> "REASON_LISTENER_CANCEL"
            NotificationListenerService.REASON_LISTENER_CANCEL_ALL -> "REASON_LISTENER_CANCEL_ALL"
            NotificationListenerService.REASON_GROUP_SUMMARY_CANCELED -> "REASON_GROUP_SUMMARY_CANCELED"
            NotificationListenerService.REASON_GROUP_OPTIMIZATION -> "REASON_GROUP_OPTIMIZATION"
            NotificationListenerService.REASON_PACKAGE_SUSPENDED -> "REASON_PACKAGE_SUSPENDED"
            NotificationListenerService.REASON_PROFILE_TURNED_OFF -> "REASON_PROFILE_TURNED_OFF"
            NotificationListenerService.REASON_UNAUTOBUNDLED -> "REASON_UNAUTOBUNDLED"
            NotificationListenerService.REASON_CHANNEL_BANNED -> "REASON_CHANNEL_BANNED"
            NotificationListenerService.REASON_SNOOZED -> "REASON_SNOOZED"
            NotificationListenerService.REASON_TIMEOUT -> "REASON_TIMEOUT"
            else -> "REASON_$reason"
        }
    }
}
