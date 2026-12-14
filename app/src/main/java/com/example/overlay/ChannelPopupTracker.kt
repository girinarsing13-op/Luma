package com.example.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory tracker of notification channels observed by [NovaNotificationListenerService]
 * via [NotificationListenerService.RankingMap].
 *
 * - Lists an app/category ONLY after Nova has seen a notification from it.
 * - Never writes to disk, never modifies system settings, never cancels/snoozes notifications.
 */
data class ObservedChannelInfo(
    val packageName: String,
    val appLabel: String,
    val channelId: String,
    val channelName: String,
    val importance: Int,
    val isCallChannel: Boolean,
    val hasActiveNotificationNow: Boolean,
    val lastSeenMs: Long
) {
    val key: String get() = "$packageName::$channelId"

    val canPopOnScreen: Boolean
        get() = importance >= NotificationManager.IMPORTANCE_HIGH

    fun importanceLabel(): String = when {
        importance >= NotificationManager.IMPORTANCE_HIGH -> "High · pops on screen"
        importance == NotificationManager.IMPORTANCE_DEFAULT -> "Default · Live Capsule only"
        importance == NotificationManager.IMPORTANCE_LOW -> "Low · Live Capsule only"
        importance == NotificationManager.IMPORTANCE_MIN -> "Min · Live Capsule only"
        importance == NotificationManager.IMPORTANCE_NONE -> "Off"
        else -> "Unknown"
    }
}

object ChannelPopupTracker {
    private val map = ConcurrentHashMap<String, ObservedChannelInfo>()
    private val _channels = MutableStateFlow<List<ObservedChannelInfo>>(emptyList())
    val channels: StateFlow<List<ObservedChannelInfo>> = _channels.asStateFlow()

    fun recordNotification(
        context: Context,
        sbn: StatusBarNotification,
        rankingMap: NotificationListenerService.RankingMap?
    ) {
        if (sbn.packageName == context.packageName) return
        val n = sbn.notification ?: return
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val ranking = if (rankingMap != null) {
            NotificationListenerService.Ranking().also { r ->
                try {
                    rankingMap.getRanking(sbn.key, r)
                } catch (_: Throwable) {
                }
            }
        } else null

        upsertEntry(context, sbn, n, ranking, isActiveNow = true)
        publish()
    }

    fun refreshFromSystem(
        context: Context,
        activeNotifications: Array<StatusBarNotification>?,
        rankingMap: NotificationListenerService.RankingMap?,
        tryReadSystemChannels: ((String) -> List<NotificationChannel>?)? = null
    ) {
        val activeKeys = HashSet<String>()
        val active = activeNotifications ?: emptyArray()
        for (sbn in active) {
            if (sbn.packageName == context.packageName) continue
            val n = sbn.notification ?: continue
            if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue

            val ranking = if (rankingMap != null) {
                NotificationListenerService.Ranking().also { r ->
                    try {
                        rankingMap.getRanking(sbn.key, r)
                    } catch (_: Throwable) {
                    }
                }
            } else null

            val entryKey = upsertEntry(context, sbn, n, ranking, isActiveNow = true)
            if (entryKey != null) activeKeys.add(entryKey)
        }

        // For previously seen channels without an active notification right now, mark inactive
        // and opportunistically refresh via NotificationListenerService.getNotificationChannels if allowed.
        val inactivePackages = HashSet<String>()
        for ((k, existing) in map) {
            if (!activeKeys.contains(k)) {
                map[k] = existing.copy(hasActiveNotificationNow = false)
                inactivePackages.add(existing.packageName)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && tryReadSystemChannels != null) {
            for (pkg in inactivePackages) {
                val sysChannels = try {
                    tryReadSystemChannels(pkg)
                } catch (_: Throwable) {
                    null
                } ?: continue
                for (ch in sysChannels) {
                    val chId = ch.id ?: continue
                    val key = "$pkg::$chId"
                    val existing = map[key] ?: continue
                    val chName = ch.name?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: existing.channelName
                    map[key] = existing.copy(
                        channelName = chName,
                        importance = ch.importance
                    )
                }
            }
        }

        publish()
    }

    fun clear() {
        map.clear()
        _channels.value = emptyList()
    }

    private fun upsertEntry(
        context: Context,
        sbn: StatusBarNotification,
        n: Notification,
        ranking: NotificationListenerService.Ranking?,
        isActiveNow: Boolean
    ): String? {
        val pkg = sbn.packageName ?: return null
        val channel: NotificationChannel? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                ranking?.channel
            } catch (_: Throwable) {
                null
            }
        } else null

        val channelId = channel?.id
            ?: (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) n.channelId else null)
            ?: ""

        val channelName = channel?.name?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            ?: channelId.ifBlank { "Notifications" }

        val importance = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && channel != null -> channel.importance
            ranking != null && ranking.importance != NotificationManager.IMPORTANCE_UNSPECIFIED -> ranking.importance
            else -> {
                @Suppress("DEPRECATION")
                when {
                    n.priority >= Notification.PRIORITY_HIGH -> NotificationManager.IMPORTANCE_HIGH
                    n.priority == Notification.PRIORITY_DEFAULT -> NotificationManager.IMPORTANCE_DEFAULT
                    n.priority == Notification.PRIORITY_LOW -> NotificationManager.IMPORTANCE_LOW
                    else -> NotificationManager.IMPORTANCE_MIN
                }
            }
        }

        val lowerCh = "${channelId.lowercase()} ${channelName.lowercase()}"
        val isCall = n.category == Notification.CATEGORY_CALL ||
            n.category == Notification.CATEGORY_MISSED_CALL ||
            lowerCh.contains("call") ||
            lowerCh.contains("ring") ||
            InstalledAppsLoader.isDialerPackage(context, pkg)

        val key = "$pkg::$channelId"
        val prev = map[key]
        val appLabel = prev?.appLabel?.takeIf { it.isNotBlank() }
            ?: InstalledAppsLoader.getAppLabel(context, pkg)

        map[key] = ObservedChannelInfo(
            packageName = pkg,
            appLabel = appLabel,
            channelId = channelId,
            channelName = channelName,
            importance = importance,
            isCallChannel = (prev?.isCallChannel == true) || isCall,
            hasActiveNotificationNow = isActiveNow,
            lastSeenMs = System.currentTimeMillis()
        )
        return key
    }

    private fun publish() {
        _channels.value = map.values
            .sortedWith(
                compareByDescending<ObservedChannelInfo> { it.canPopOnScreen }
                    .thenBy { it.appLabel.lowercase() }
                    .thenBy { it.channelName.lowercase() }
            )
    }
}
