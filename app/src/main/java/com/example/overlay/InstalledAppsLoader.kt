package com.example.overlay

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.telecom.TelecomManager
import java.util.concurrent.ConcurrentHashMap

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val category: String
)

/**
 * Discovers installed apps using Play-compliant <queries> intent filters (no QUERY_ALL_PACKAGES),
 * plus packages seen by the NotificationListenerService or MediaSessionManager.
 * Icons are cached strictly in memory.
 */
object InstalledAppsLoader {
    private val iconCache = ConcurrentHashMap<String, Bitmap>()
    private val seenPackages = ConcurrentHashMap.newKeySet<String>()
    private val clockPackages = ConcurrentHashMap.newKeySet<String>()
    private val mapPackages = ConcurrentHashMap.newKeySet<String>()
    private val browserPackages = ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var rolePackagesLoaded = false

    fun recordSeenPackage(packageName: String) {
        if (packageName.isNotBlank()) {
            seenPackages.add(packageName)
        }
    }

    fun isDialerPackage(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            if (tm?.defaultDialerPackage == packageName) return true
        } catch (_: Throwable) {
        }
        val lower = packageName.lowercase()
        return lower.contains("dialer") || lower.contains("incallui") || lower.contains("telecom") || lower.endsWith(".phone")
    }

    fun isClockPackage(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        ensureRolePackagesLoaded(context)
        if (clockPackages.contains(packageName)) return true
        val lower = packageName.lowercase()
        return lower.contains("deskclock") || lower.contains("clock") || lower.contains("timer")
    }

    fun isMapPackage(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        ensureRolePackagesLoaded(context)
        if (mapPackages.contains(packageName)) return true
        val lower = packageName.lowercase()
        return lower.contains("maps") || lower.contains("waze") || lower.contains("osmand") ||
            lower.contains("organicmaps") || lower.contains("here.app") || lower.contains("tomtom") ||
            lower.contains("sygic") || lower.contains("mapmyindia") || lower.contains("navit") ||
            lower.contains("navigation")
    }

    fun isBrowserOrDownloadPackage(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        ensureRolePackagesLoaded(context)
        if (packageName == "com.android.providers.downloads" ||
            packageName == "com.android.providers.downloads.ui" ||
            browserPackages.contains(packageName)
        ) return true
        val lower = packageName.lowercase()
        return lower.contains("browser") || lower.contains("chrome") || lower.contains("firefox") ||
            lower.contains("opera") || lower.contains("brave") || lower.contains("vivaldi") ||
            lower.contains("duckduckgo") || lower.contains("edge") || lower.contains("sbrowser") ||
            lower.contains("download")
    }

    fun isKnownDeliveryPackage(packageName: String, appLabel: String): Boolean =
        DeliveryTracker.isKnownDeliveryApp(packageName, appLabel)

    private fun ensureRolePackagesLoaded(context: Context) {
        if (rolePackagesLoaded) return
        val pm = context.packageManager
        val foundClocks = LinkedHashSet<String>()
        foundClocks.addAll(queryActivityPackages(pm, Intent(AlarmClock.ACTION_SET_ALARM)))
        foundClocks.addAll(queryActivityPackages(pm, Intent(AlarmClock.ACTION_SET_TIMER)))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            foundClocks.addAll(queryActivityPackages(pm, Intent(AlarmClock.ACTION_SHOW_TIMERS)))
        }
        foundClocks.addAll(queryActivityPackages(pm, Intent(AlarmClock.ACTION_SHOW_ALARMS)))
        clockPackages.addAll(foundClocks)

        val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=a"))
        mapPackages.addAll(queryActivityPackages(pm, geoIntent))

        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        browserPackages.addAll(queryActivityPackages(pm, webIntent))

        rolePackagesLoaded = true
    }

    fun loadInstalledApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val selfPkg = context.packageName
        val roleHints = LinkedHashMap<String, String>()

        fun addPackages(pkgs: Collection<String>, role: String?) {
            for (pkg in pkgs) {
                if (pkg.isBlank() || pkg == selfPkg) continue
                if (role != null && !roleHints.containsKey(pkg)) {
                    roleHints[pkg] = role
                } else if (!roleHints.containsKey(pkg)) {
                    roleHints[pkg] = ""
                }
            }
        }

        // Default dialer package
        try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            val dialer = tm?.defaultDialerPackage
            if (!dialer.isNullOrBlank()) addPackages(listOf(dialer), "Phone")
        } catch (_: Throwable) {
        }

        // Phone / Dialer & InCallService
        addPackages(queryActivityPackages(pm, Intent(Intent.ACTION_DIAL)), "Phone")
        addPackages(queryActivityPackages(pm, Intent(Intent.ACTION_CALL)), "Phone")
        addPackages(queryServicePackages(pm, Intent("android.telecom.InCallService")), "Phone")

        // Music / Media apps
        addPackages(queryServicePackages(pm, Intent("android.media.browse.MediaBrowserService")), "Music")
        addPackages(queryReceiverPackages(pm, Intent(Intent.ACTION_MEDIA_BUTTON)), "Music")

        // Messaging apps
        addPackages(queryActivityPackages(pm, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))), "Messaging")

        // Clock apps
        val clockPkgs = LinkedHashSet<String>().apply {
            addAll(queryActivityPackages(pm, Intent(AlarmClock.ACTION_SET_ALARM)))
            addAll(queryActivityPackages(pm, Intent(AlarmClock.ACTION_SET_TIMER)))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                addAll(queryActivityPackages(pm, Intent(AlarmClock.ACTION_SHOW_TIMERS)))
            }
            addAll(queryActivityPackages(pm, Intent(AlarmClock.ACTION_SHOW_ALARMS)))
        }
        clockPackages.addAll(clockPkgs)
        addPackages(clockPkgs, "Clock")

        // Map & Navigation apps
        val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=a"))
        val mapPkgs = queryActivityPackages(pm, geoIntent)
        mapPackages.addAll(mapPkgs)
        addPackages(mapPkgs, "Maps")

        // Browser & Download apps
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val webPkgs = queryActivityPackages(pm, webIntent)
        browserPackages.addAll(webPkgs)
        addPackages(webPkgs, "Browser")
        addPackages(
            listOf("com.android.providers.downloads", "com.android.providers.downloads.ui"),
            "Downloads"
        )
        rolePackagesLoaded = true

        // Recorder apps
        addPackages(queryActivityPackages(pm, Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION)), "Recorder")

        // Standard launchable apps
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        addPackages(queryActivityPackages(pm, launcherIntent), null)

        // Any package recently seen posting notifications or media sessions
        addPackages(seenPackages, null)

        val result = ArrayList<InstalledAppInfo>(roleHints.size)
        for ((pkg, hint) in roleHints) {
            val info = try {
                pm.getApplicationInfo(pkg, 0)
            } catch (_: Throwable) {
                continue
            }
            val label = try {
                pm.getApplicationLabel(info).toString().trim()
            } catch (_: Throwable) {
                ""
            }.ifBlank { pkg }

            val category = hint.ifBlank { categoryLabel(info) }
            result.add(InstalledAppInfo(packageName = pkg, label = label, category = category))
        }

        return result.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }

    fun getAppLabel(context: Context, packageName: String): String {
        return try {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString().trim().ifBlank { packageName }
        } catch (_: Throwable) {
            packageName
        }
    }

    fun getAppIconBitmap(context: Context, packageName: String, sizePx: Int = 96): Bitmap? {
        iconCache[packageName]?.let { return it }
        return try {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            val bmp = drawableToBitmap(drawable, sizePx)
            if (bmp != null) iconCache[packageName] = bmp
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    fun drawableToBitmap(drawable: Drawable?, sizePx: Int = 96): Bitmap? {
        if (drawable == null) return null
        return try {
            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                val src = drawable.bitmap
                if (src.width <= sizePx && src.height <= sizePx) {
                    return src
                }
                return Bitmap.createScaledBitmap(src, sizePx, sizePx, true)
            }
            val w = sizePx.coerceAtLeast(1)
            val h = sizePx.coerceAtLeast(1)
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            drawable.setBounds(0, 0, w, h)
            drawable.draw(canvas)
            out
        } catch (_: Throwable) {
            null
        }
    }

    private fun categoryLabel(info: ApplicationInfo): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return when (info.category) {
                ApplicationInfo.CATEGORY_AUDIO -> "Audio"
                ApplicationInfo.CATEGORY_VIDEO -> "Video"
                ApplicationInfo.CATEGORY_SOCIAL -> "Social"
                ApplicationInfo.CATEGORY_MAPS -> "Maps"
                ApplicationInfo.CATEGORY_NEWS -> "News"
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity"
                ApplicationInfo.CATEGORY_IMAGE -> "Photos"
                ApplicationInfo.CATEGORY_GAME -> "Games"
                else -> "App"
            }
        }
        return "App"
    }

    private fun queryActivityPackages(pm: PackageManager, intent: Intent): List<String> = try {
        pm.queryIntentActivities(intent, 0).mapNotNull { it.activityInfo?.packageName }
    } catch (_: Throwable) {
        emptyList()
    }

    private fun queryServicePackages(pm: PackageManager, intent: Intent): List<String> = try {
        pm.queryIntentServices(intent, 0).mapNotNull { it.serviceInfo?.packageName }
    } catch (_: Throwable) {
        emptyList()
    }

    private fun queryReceiverPackages(pm: PackageManager, intent: Intent): List<String> = try {
        pm.queryBroadcastReceivers(intent, 0).mapNotNull { it.activityInfo?.packageName }
    } catch (_: Throwable) {
        emptyList()
    }
}
