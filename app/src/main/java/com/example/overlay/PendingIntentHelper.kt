package com.example.overlay

import android.app.ActivityOptions
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle

/**
 * Safely invokes PendingIntents from the overlay window, enabling background activity
 * starts on Android 14+ (API 34+) when opening an app or firing notification actions.
 */
object PendingIntentHelper {

    fun sendActivityIntent(context: Context, pendingIntent: PendingIntent?): Boolean {
        if (pendingIntent == null) return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val opts = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                    .toBundle()
                pendingIntent.send(context, 0, null, null, null, null, opts)
            } else {
                pendingIntent.send()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun sendRemoteReply(
        context: Context,
        pendingIntent: PendingIntent?,
        remoteInput: RemoteInput?,
        replyText: String
    ): Boolean {
        if (pendingIntent == null || remoteInput == null || replyText.isBlank()) return false
        val fillIn = Intent()
        val results = Bundle().apply {
            putCharSequence(remoteInput.resultKey, replyText)
        }
        RemoteInput.addResultsToIntent(arrayOf(remoteInput), fillIn, results)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val opts = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                    .toBundle()
                pendingIntent.send(context, 0, fillIn, null, null, null, opts)
            } else {
                pendingIntent.send(context, 0, fillIn)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }
}
