package com.example.overlay

import android.app.PendingIntent
import android.app.RemoteInput
import android.media.session.MediaController
import android.os.Bundle
import java.util.concurrent.ConcurrentHashMap

data class RealNotifHandles(
    val sbnKey: String,
    val packageName: String,
    val contentIntent: PendingIntent?,
    val replyIntent: PendingIntent?,
    val remoteInput: RemoteInput?,
    val clearable: Boolean
)

data class RealCallHandles(
    val sbnKey: String,
    val packageName: String,
    val contentIntent: PendingIntent?,
    val answerIntent: PendingIntent?,
    val declineIntent: PendingIntent?,
    val hangUpIntent: PendingIntent?,
    val isCallStyle: Boolean,
    val muteIntent: PendingIntent? = null,
    val speakerIntent: PendingIntent? = null,
    val holdIntent: PendingIntent? = null,
    val cameraIntent: PendingIntent? = null,
    val actions: List<RealGenericAction> = emptyList()
)

data class RealMissedCallAction(
    val title: String,
    val intent: PendingIntent
)

data class RealMissedCallHandles(
    val sbnKey: String,
    val packageName: String,
    val contentIntent: PendingIntent?,
    val actions: List<RealMissedCallAction>,
    val clearable: Boolean
)

data class RealTimerAction(
    val title: String,
    val intent: PendingIntent
)

data class RealTimerHandles(
    val sbnKey: String,
    val packageName: String,
    val contentIntent: PendingIntent?,
    val actions: List<RealTimerAction>,
    val clearable: Boolean
)

data class RealGenericAction(
    val title: String,
    val intent: PendingIntent
)

data class RealGenericHandles(
    val sbnKey: String,
    val packageName: String,
    val contentIntent: PendingIntent?,
    val actions: List<RealGenericAction>,
    val exitActionIntent: PendingIntent? = null,
    val voiceActionIntent: PendingIntent? = null,
    val clearable: Boolean = false
)

/**
 * Strictly in-memory store of live PendingIntents and active MediaController for the real overlay.
 * Nothing here is ever persisted to disk or logged. Cleared when disconnected or removed.
 */
object RealActionStore {
    @Volatile
    var notif: RealNotifHandles? = null

    @Volatile
    var incomingCall: RealCallHandles? = null

    @Volatile
    var ongoingCall: RealCallHandles? = null

    @Volatile
    var videoCall: RealCallHandles? = null

    @Volatile
    var missedCall: RealMissedCallHandles? = null

    @Volatile
    var activeMediaController: MediaController? = null

    @Volatile
    var activeFavoriteActionKey: String? = null

    @Volatile
    var activeFavoriteActionExtras: Bundle? = null

    @Volatile
    var timer: RealTimerHandles? = null

    @Volatile
    var stopwatch: RealGenericHandles? = null

    @Volatile
    var alarm: RealGenericHandles? = null

    @Volatile
    var download: RealGenericHandles? = null

    @Volatile
    var delivery: RealGenericHandles? = null

    @Volatile
    var navigation: RealGenericHandles? = null

    @Volatile
    var liveScore: RealGenericHandles? = null

    @Volatile
    var ride: RealGenericHandles? = null

    @Volatile
    var flight: RealGenericHandles? = null

    @Volatile
    var transit: RealGenericHandles? = null

    @Volatile
    var transfer: RealGenericHandles? = null

    @Volatile
    var hotspotContentIntent: PendingIntent? = null

    private val notifMap = ConcurrentHashMap<String, RealNotifHandles>()

    fun putNotif(handles: RealNotifHandles) {
        notifMap[handles.sbnKey] = handles
        notif = handles
    }

    fun removeNotif(sbnKey: String) {
        notifMap.remove(sbnKey)
        if (notif?.sbnKey == sbnKey) {
            notif = null
        }
    }

    fun clearAllNotificationBacked() {
        notifMap.clear()
        notif = null
        incomingCall = null
        ongoingCall = null
        videoCall = null
        missedCall = null
        activeMediaController = null
        activeFavoriteActionKey = null
        activeFavoriteActionExtras = null
        timer = null
        stopwatch = null
        alarm = null
        download = null
        delivery = null
        navigation = null
        liveScore = null
        ride = null
        flight = null
        transit = null
        transfer = null
        hotspotContentIntent = null
    }
}
