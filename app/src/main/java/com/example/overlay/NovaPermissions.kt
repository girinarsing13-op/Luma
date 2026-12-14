package com.example.overlay

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object NovaPermissions {

    fun isOverlayGranted(context: Context): Boolean =
        try {
            Settings.canDrawOverlays(context)
        } catch (_: Throwable) {
            false
        }

    fun isAccessibilityEnabled(context: Context): Boolean {
        if (NovaAccessibilityService.isConnected) return true
        return try {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            if (am == null || !am.isEnabled) return false
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val target = ComponentName(context, NovaAccessibilityService::class.java)
            val flat = target.flattenToString()
            val shortFlat = target.flattenToShortString()
            enabled.split(':').any { it.equals(flat, ignoreCase = true) || it.equals(shortFlat, ignoreCase = true) }
        } catch (_: Throwable) {
            false
        }
    }

    fun isBatteryUnrestricted(context: Context): Boolean =
        try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        } catch (_: Throwable) {
            false
        }

    fun isPostNotificationsGranted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

    fun isNotificationListenerGranted(context: Context): Boolean =
        NovaNotificationListenerService.isConnected || try {
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        } catch (_: Throwable) {
            false
        }

    fun isNearbyDevicesGranted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun isPhoneStateGranted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    fun isAnswerCallsGranted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            false
        }

    fun isApproxLocationGranted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun readManageOngoingCallsAppOpMode(context: Context): Int {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return -1
            val opStr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                AppOpsManager.permissionToOp("android.permission.MANAGE_ONGOING_CALLS") ?: "android:manage_ongoing_calls"
            } else {
                "android:manage_ongoing_calls"
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(opStr, Process.myUid(), context.packageName)
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(opStr, Process.myUid(), context.packageName)
            }
        } catch (_: Throwable) {
            -1
        }
    }

    fun formatAppOpMode(mode: Int): String = when (mode) {
        AppOpsManager.MODE_ALLOWED -> "MODE_ALLOWED (0)"
        AppOpsManager.MODE_IGNORED -> "MODE_IGNORED (1)"
        AppOpsManager.MODE_ERRORED -> "MODE_ERRORED (2)"
        AppOpsManager.MODE_DEFAULT -> "MODE_DEFAULT (3)"
        4 -> "MODE_FOREGROUND (4)"
        else -> "UNKNOWN ($mode)"
    }

    fun readManageOngoingCallsPermissionGranted(context: Context): Boolean = try {
        ContextCompat.checkSelfPermission(context, "android.permission.MANAGE_ONGOING_CALLS") ==
            PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun isManageOngoingCallsGranted(context: Context): Boolean {
        if (readManageOngoingCallsAppOpMode(context) == AppOpsManager.MODE_ALLOWED) return true
        return readManageOngoingCallsPermissionGranted(context)
    }

    /**
     * Reads real Android permission statuses. Never simulates a grant.
     */
    fun readAllStatuses(context: Context): Map<String, Boolean> = mapOf(
        "overlay" to isOverlayGranted(context),
        "access" to isAccessibilityEnabled(context),
        "notif" to isNotificationListenerGranted(context),
        "battery" to isBatteryUnrestricted(context),
        "post" to isPostNotificationsGranted(context),
        "nearby" to isNearbyDevicesGranted(context),
        "phone" to isPhoneStateGranted(context),
        "answer" to isAnswerCallsGranted(context)
    )

    fun isPermissionConnected(id: String): Boolean =
        id == "overlay" || id == "access" || id == "notif" || id == "battery" ||
            id == "post" || id == "nearby" || id == "phone" || id == "answer"

    fun openOverlaySettings(context: Context): Boolean {
        val primary = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val fallback = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchSafely(context, primary, fallback)
    }

    fun openAccessibilitySettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchSafely(context, intent)
    }

    fun openNotificationListenerSettings(context: Context): Boolean {
        val direct = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(context, NovaNotificationListenerService::class.java).flattenToString()
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else null
        val list = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (direct != null) launchSafely(context, direct, list) else launchSafely(context, list)
    }

    @SuppressLint("BatteryLife")
    fun openBatteryOptimization(context: Context, alreadyGranted: Boolean): Boolean {
        val listSettings = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (alreadyGranted) {
            return launchSafely(context, listSettings, appInfoIntent(context))
        }
        val directPrompt = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchSafely(context, directPrompt, listSettings, appInfoIntent(context))
    }

    fun openAppNotificationSettings(context: Context): Boolean {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            appInfoIntent(context)
        }
        return launchSafely(context, intent, appInfoIntent(context))
    }

    fun openChannelNotificationSettings(
        context: Context,
        targetPackage: String,
        channelId: String?
    ): Boolean {
        val appNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, targetPackage)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else null

        val channelIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !channelId.isNullOrBlank()) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, targetPackage)
                .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else null

        val targetAppInfo = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", targetPackage, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        val candidates = listOfNotNull(channelIntent, appNotif, targetAppInfo).toTypedArray()
        return launchSafely(context, *candidates)
    }

    fun openAppInfoSettings(context: Context): Boolean =
        launchSafely(context, appInfoIntent(context))

    private fun appInfoIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun launchSafely(context: Context, vararg intents: Intent): Boolean {
        for (intent in intents) {
            try {
                context.startActivity(intent)
                return true
            } catch (_: Throwable) {
                // Try next fallback
            }
        }
        return false
    }
}
