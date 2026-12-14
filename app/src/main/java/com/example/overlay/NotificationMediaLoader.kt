package com.example.overlay

import android.app.Notification
import android.app.Person
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.os.BundleCompat
import kotlin.math.max
import kotlin.math.roundToInt

data class LoadedBitmapResult(
    val bitmap: Bitmap?,
    val source: String,
    val failureReason: String? = null
)

/**
 * Safely loads real sender/caller Person icons, notification large icons, and attached photos
 * from other apps' notifications without crashing Compose on hardware/cross-package bitmaps.
 *
 * Logs ONLY non-PII metadata (icon type, exception class, URI scheme/authority, sorted extras keys).
 * Never logs message text, sender names, or URI paths/queries.
 */
object NotificationMediaLoader {
    private const val TAG_ICON = "NovaIconLoad"
    private const val TAG_META = "NovaMediaMeta"

    fun loadSenderOrCallerAvatar(
        context: Context,
        n: Notification,
        sourcePkg: String,
        compatPerson: androidx.core.app.Person? = null,
        frameworkPerson: Person? = null,
        messagingStyle: NotificationCompat.MessagingStyle? = null,
        messageDataFallback: Bitmap? = null
    ): LoadedBitmapResult {
        val reasons = ArrayList<String>(4)

        // 1. MessagingStyle / compat Person icon (latest message, then any earlier message person)
        if (compatPerson != null) {
            val res = loadCompatPersonIcon(context, compatPerson, sourcePkg)
            if (res.bitmap != null) return res
            if (res.failureReason != null) reasons.add("compatPerson:${res.failureReason}")
        }
        if (messagingStyle != null) {
            for (msg in messagingStyle.messages.asReversed()) {
                val p = msg.person ?: continue
                if (p === compatPerson) continue
                val res = loadCompatPersonIcon(context, p, sourcePkg)
                if (res.bitmap != null) return res
                if (res.failureReason != null) reasons.add("msgPerson:${res.failureReason}")
            }
        }

        // 2. Framework Person icon (e.g., EXTRA_CALL_PERSON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && frameworkPerson != null) {
            val icon = try { frameworkPerson.icon } catch (_: Throwable) { null }
            if (icon != null) {
                val res = loadIconBitmap(context, icon, sourcePkg, maxSizePx = 192, label = "call_person_icon")
                if (res.bitmap != null) return res
                if (res.failureReason != null) reasons.add("callPerson:${res.failureReason}")
            }
        }

        // 3. EXTRA_PEOPLE_LIST person icon (API 28+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && n.extras != null) {
            val people = try {
                BundleCompat.getParcelableArrayList(n.extras, Notification.EXTRA_PEOPLE_LIST, Person::class.java)
            } catch (_: Throwable) {
                null
            }
            if (!people.isNullOrEmpty()) {
                for (p in people) {
                    val pIcon = try { p.icon } catch (_: Throwable) { null } ?: continue
                    val res = loadIconBitmap(context, pIcon, sourcePkg, maxSizePx = 192, label = "people_list_icon")
                    if (res.bitmap != null) return res
                    if (res.failureReason != null) reasons.add("peopleList:${res.failureReason}")
                }
            }
        }

        // 4. Notification large icon (Icon or legacy Bitmap)
        val largeRes = loadLargeIconBitmap(context, n, sourcePkg)
        if (largeRes.bitmap != null) return largeRes
        if (largeRes.failureReason != null) reasons.add("largeIcon:${largeRes.failureReason}")

        // 5. Message data image fallback (when app sends image data without a Person or large icon)
        if (messageDataFallback != null) {
            val safe = toSafeSoftwareBitmap(messageDataFallback, 192)
            if (safe != null) return LoadedBitmapResult(safe, "message_data")
        }

        return LoadedBitmapResult(
            bitmap = null,
            source = "none",
            failureReason = reasons.joinToString(";").ifBlank { null }
        )
    }

    fun loadAttachedPhoto(
        context: Context,
        n: Notification,
        messagingStyle: NotificationCompat.MessagingStyle?,
        sourcePkg: String
    ): LoadedBitmapResult {
        val reasons = ArrayList<String>(3)

        // 1. MessagingStyle latest message image URI
        val latest = messagingStyle?.messages?.lastOrNull()
        val mime = latest?.dataMimeType?.lowercase()
        val dataUri = latest?.dataUri
        if (dataUri != null && (mime == null || mime.startsWith("image/"))) {
            val res = loadBitmapFromUri(context, dataUri, maxSizePx = 720, label = "msg_data_uri")
            if (res.bitmap != null) return res
            if (res.failureReason != null) reasons.add("msgUri:${res.failureReason}")
        }

        val extras = n.extras
        if (extras != null) {
            // 2. API 31+ EXTRA_PICTURE_ICON
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val picIcon = try {
                    BundleCompat.getParcelable(extras, Notification.EXTRA_PICTURE_ICON, Icon::class.java)
                } catch (_: Throwable) {
                    null
                }
                if (picIcon != null) {
                    val res = loadIconBitmap(context, picIcon, sourcePkg, maxSizePx = 720, label = "extra_picture_icon")
                    if (res.bitmap != null) return res
                    if (res.failureReason != null) reasons.add("picIcon:${res.failureReason}")
                }
            }

            // 3. BigPictureStyle EXTRA_PICTURE (Bitmap)
            val picBmp = try {
                @Suppress("DEPRECATION")
                extras.get(Notification.EXTRA_PICTURE) as? Bitmap
            } catch (_: Throwable) {
                null
            }
            if (picBmp != null) {
                val safe = toSafeSoftwareBitmap(picBmp, 720)
                if (safe != null) return LoadedBitmapResult(safe, "extra_picture")
                reasons.add("extraPic:recycled_or_empty")
            }
        }

        return LoadedBitmapResult(
            bitmap = null,
            source = "none",
            failureReason = reasons.joinToString(";").ifBlank { null }
        )
    }

    private fun loadCompatPersonIcon(
        context: Context,
        person: androidx.core.app.Person,
        sourcePkg: String
    ): LoadedBitmapResult {
        val iconCompat = person.icon ?: return LoadedBitmapResult(null, "none")
        val frameworkIcon = try {
            iconCompat.toIcon(context)
        } catch (t: Throwable) {
            LumaLog.d(TAG_ICON, "pkg=$sourcePkg label=compat_person_toIcon failed=${t.javaClass.simpleName}")
            return LoadedBitmapResult(null, "none", "toIcon_${t.javaClass.simpleName}")
        }
        return loadIconBitmap(context, frameworkIcon, sourcePkg, maxSizePx = 192, label = "compat_person_icon")
    }

    fun loadLargeIconBitmap(
        context: Context,
        n: Notification,
        sourcePkg: String
    ): LoadedBitmapResult {
        val reasons = ArrayList<String>(2)

        val largeIcon = try { n.getLargeIcon() } catch (_: Throwable) { null }
        if (largeIcon != null) {
            val res = loadIconBitmap(context, largeIcon, sourcePkg, maxSizePx = 192, label = "large_icon")
            if (res.bitmap != null) return res
            if (res.failureReason != null) reasons.add(res.failureReason)
        }

        val extras = n.extras
        if (extras != null) {
            for (extraKey in arrayOf(Notification.EXTRA_LARGE_ICON_BIG, Notification.EXTRA_LARGE_ICON)) {
                @Suppress("DEPRECATION")
                val raw = try { extras.get(extraKey) } catch (_: Throwable) { null } ?: continue
                when (raw) {
                    is Icon -> {
                        val res = loadIconBitmap(context, raw, sourcePkg, maxSizePx = 192, label = extraKey)
                        if (res.bitmap != null) return res
                        if (res.failureReason != null) reasons.add(res.failureReason)
                    }
                    is Bitmap -> {
                        val safe = toSafeSoftwareBitmap(raw, 192)
                        if (safe != null) return LoadedBitmapResult(safe, "large_icon_bitmap")
                        reasons.add("bitmap_recycled_or_empty")
                    }
                }
            }
        }

        return LoadedBitmapResult(null, "none", reasons.joinToString(";").ifBlank { null })
    }

    fun loadIconBitmap(
        context: Context,
        icon: Icon,
        sourcePkg: String,
        maxSizePx: Int,
        label: String
    ): LoadedBitmapResult {
        val typeName = iconTypeName(icon)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                when (icon.type) {
                    Icon.TYPE_URI, Icon.TYPE_URI_ADAPTIVE_BITMAP -> {
                        val uri = try { icon.uri } catch (_: Throwable) { null }
                        if (uri != null) {
                            val uriRes = loadBitmapFromUri(context, uri, maxSizePx, "$label($typeName)")
                            if (uriRes.bitmap != null) return uriRes
                            // Fall through to loadDrawable as secondary attempt
                            val fallback = loadViaDrawable(context, icon, maxSizePx)
                            if (fallback != null) return LoadedBitmapResult(fallback, "$label($typeName)")
                            return uriRes
                        }
                    }
                    Icon.TYPE_RESOURCE -> {
                        val resPkg = try { icon.resPackage } catch (_: Throwable) { null }
                            ?.takeIf { it.isNotBlank() } ?: sourcePkg
                        val resId = try { icon.resId } catch (_: Throwable) { 0 }
                        if (resId != 0) {
                            try {
                                val pkgCtx = if (resPkg == context.packageName) context
                                else context.createPackageContext(resPkg, 0)
                                val d = pkgCtx.resources.getDrawable(resId, null)
                                val bmp = drawableToSafeBitmap(d, maxSizePx)
                                if (bmp != null) return LoadedBitmapResult(bmp, "$label(res)")
                            } catch (_: Throwable) {
                                // Fall through to standard icon.loadDrawable
                            }
                        }
                    }
                }
            }

            val bmp = loadViaDrawable(context, icon, maxSizePx)
            if (bmp != null) {
                return LoadedBitmapResult(bmp, "$label($typeName)")
            }
            val reason = "${typeName}_null_drawable"
            LumaLog.d(TAG_ICON, "pkg=$sourcePkg label=$label type=$typeName failed=$reason")
            return LoadedBitmapResult(null, "none", reason)
        } catch (t: Throwable) {
            val reason = "${typeName}_${t.javaClass.simpleName}"
            LumaLog.d(TAG_ICON, "pkg=$sourcePkg label=$label type=$typeName failed=$reason")
            return LoadedBitmapResult(null, "none", reason)
        }
    }

    private fun loadViaDrawable(context: Context, icon: Icon, maxSizePx: Int): Bitmap? {
        val drawable = icon.loadDrawable(context) ?: return null
        return drawableToSafeBitmap(drawable, maxSizePx)
    }

    private fun loadBitmapFromUri(
        context: Context,
        uri: Uri,
        maxSizePx: Int,
        label: String
    ): LoadedBitmapResult {
        val uriTag = "${uri.scheme ?: "none"}:${uri.authority ?: "none"}"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val longest = max(w, h)
                    if (longest > maxSizePx && longest > 0) {
                        val scale = maxSizePx.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * scale).roundToInt().coerceAtLeast(1),
                            (h * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
                val safe = toSafeSoftwareBitmap(decoded, maxSizePx)
                if (safe != null) {
                    LoadedBitmapResult(safe, label)
                } else {
                    LumaLog.d(TAG_ICON, "label=$label uri=$uriTag failed=empty_decoded")
                    LoadedBitmapResult(null, "none", "uri_empty($uriTag)")
                }
            } else {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, boundsOpts)
                }
                val longest = max(boundsOpts.outWidth, boundsOpts.outHeight)
                var sample = 1
                while (longest / sample > maxSizePx * 2) sample *= 2
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
                val safe = decoded?.let { toSafeSoftwareBitmap(it, maxSizePx) }
                if (safe != null) {
                    LoadedBitmapResult(safe, label)
                } else {
                    LumaLog.d(TAG_ICON, "label=$label uri=$uriTag failed=stream_null")
                    LoadedBitmapResult(null, "none", "uri_null($uriTag)")
                }
            }
        } catch (t: Throwable) {
            val reason = "${t.javaClass.simpleName}($uriTag)"
            LumaLog.d(TAG_ICON, "label=$label uri=$uriTag failed=$reason")
            LoadedBitmapResult(null, "none", reason)
        }
    }

    private fun drawableToSafeBitmap(drawable: Drawable, maxSizePx: Int): Bitmap? {
        if (drawable is BitmapDrawable) {
            val b = drawable.bitmap
            if (b != null) return toSafeSoftwareBitmap(b, maxSizePx)
        }
        val rawW = drawable.intrinsicWidth.takeIf { it > 0 } ?: 128
        val rawH = drawable.intrinsicHeight.takeIf { it > 0 } ?: 128
        val longest = max(rawW, rawH)
        val scale = if (longest > maxSizePx) maxSizePx.toFloat() / longest.toFloat() else 1f
        val w = (rawW * scale).roundToInt().coerceIn(1, maxSizePx)
        val h = (rawH * scale).roundToInt().coerceIn(1, maxSizePx)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(canvas)
        return bmp
    }

    fun toSafeSoftwareBitmap(src: Bitmap, maxSizePx: Int): Bitmap? {
        if (src.isRecycled || src.width <= 0 || src.height <= 0) return null
        val soft = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && src.config == Bitmap.Config.HARDWARE) {
            try {
                src.copy(Bitmap.Config.ARGB_8888, false)
            } catch (_: Throwable) {
                null
            }
        } else {
            src
        } ?: return null

        val longest = max(soft.width, soft.height)
        if (longest <= maxSizePx) return soft
        val scale = maxSizePx.toFloat() / longest.toFloat()
        val w = (soft.width * scale).roundToInt().coerceAtLeast(1)
        val h = (soft.height * scale).roundToInt().coerceAtLeast(1)
        return try {
            Bitmap.createScaledBitmap(soft, w, h, true)
        } catch (_: Throwable) {
            soft
        }
    }

    private fun iconTypeName(icon: Icon): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return "legacy"
        return try {
            when (icon.type) {
                Icon.TYPE_BITMAP -> "BITMAP"
                Icon.TYPE_RESOURCE -> "RESOURCE"
                Icon.TYPE_DATA -> "DATA"
                Icon.TYPE_URI -> "URI"
                Icon.TYPE_ADAPTIVE_BITMAP -> "ADAPTIVE_BITMAP"
                Icon.TYPE_URI_ADAPTIVE_BITMAP -> "URI_ADAPTIVE"
                else -> "TYPE_${icon.type}"
            }
        } catch (_: Throwable) {
            "unknown"
        }
    }

    /**
     * Metadata-only log for messages/calls (strictly NO sender names, NO message text, NO URI paths).
     */
    fun logMediaMetadata(
        kind: String,
        pkg: String,
        n: Notification,
        hasName: Boolean,
        hasText: Boolean,
        avatarRes: LoadedBitmapResult,
        photoRes: LoadedBitmapResult? = null
    ) {
        val extrasKeys = try {
            n.extras?.keySet()?.sorted()?.joinToString(",") ?: ""
        } catch (_: Throwable) {
            ""
        }
        val template = try {
            n.extras?.getString(Notification.EXTRA_TEMPLATE) ?: "none"
        } catch (_: Throwable) {
            "none"
        }
        LumaLog.d(
            TAG_META,
            "kind=$kind pkg=$pkg cat=${n.category} template=$template " +
                "hasName=$hasName hasText=$hasText " +
                "avatar=${avatarRes.source} avatarFail=${avatarRes.failureReason ?: "none"} " +
                "photo=${photoRes?.source ?: "na"} photoFail=${photoRes?.failureReason ?: "none"} " +
                "extrasKeys=[$extrasKeys]"
        )
    }
}
