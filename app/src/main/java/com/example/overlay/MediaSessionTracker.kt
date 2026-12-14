package com.example.overlay

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.example.model.ActivityKind
import com.example.state.ActivityData
import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks real active MediaSessions via MediaSessionManager + NotificationListenerService component.
 * Prefers the actively playing session, updates live metadata/state/artwork, removes immediately on
 * session destroyed, and relies on LiveIslandEngine's 60-second paused timeout.
 */
object MediaSessionTracker {
    private val mainHandler = Handler(Looper.getMainLooper())

    private var appContext: Context? = null
    private var manager: MediaSessionManager? = null
    private var component: ComponentName? = null
    private var started = false

    private val tracked = LinkedHashMap<String, TrackedSession>()
    private val activePackages = ConcurrentHashMap.newKeySet<String>()

    private data class TrackedSession(
        val tokenKey: String,
        val controller: MediaController,
        val callback: MediaController.Callback,
        var lastActiveElapsedMs: Long = SystemClock.elapsedRealtime()
    )

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        mainHandler.post {
            syncControllers(controllers.orEmpty())
        }
    }

    fun isMediaSessionPackage(packageName: String): Boolean = activePackages.contains(packageName)

    fun start(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        component = ComponentName(ctx, NovaNotificationListenerService::class.java)
        manager = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        val mgr = manager ?: return
        val comp = component ?: return

        mainHandler.post {
            if (started) {
                refresh()
                return@post
            }
            try {
                mgr.addOnActiveSessionsChangedListener(sessionsListener, comp, mainHandler)
                started = true
                val current = mgr.getActiveSessions(comp)
                syncControllers(current)
            } catch (_: SecurityException) {
                started = false
            } catch (_: Throwable) {
                started = false
            }
        }
    }

    fun stop() {
        mainHandler.post {
            try {
                if (started) {
                    manager?.removeOnActiveSessionsChangedListener(sessionsListener)
                }
            } catch (_: Throwable) {
            }
            started = false
            tracked.values.forEach {
                try {
                    it.controller.unregisterCallback(it.callback)
                } catch (_: Throwable) {
                }
            }
            tracked.clear()
            activePackages.clear()
            RealActionStore.activeMediaController = null
            AccessoriesAndSharingMonitor.onRemoteMediaSessionsUpdated(null)
            LiveIslandEngine.removeBySource(ActivityKind.MUSIC)
        }
    }

    fun refresh() {
        mainHandler.post {
            val mgr = manager ?: return@post
            val comp = component ?: return@post
            if (!started) return@post
            try {
                val current = mgr.getActiveSessions(comp)
                syncControllers(current)
            } catch (_: Throwable) {
            }
        }
    }

    private fun syncControllers(controllers: List<MediaController>) {
        val incomingByKey = LinkedHashMap<String, MediaController>()
        for (c in controllers) {
            val key = c.sessionToken.toString()
            incomingByKey[key] = c
            InstalledAppsLoader.recordSeenPackage(c.packageName)
        }

        // Unregister controllers that disappeared
        val removedKeys = tracked.keys.filter { !incomingByKey.containsKey(it) }
        for (k in removedKeys) {
            val old = tracked.remove(k)
            if (old != null) {
                try {
                    old.controller.unregisterCallback(old.callback)
                } catch (_: Throwable) {
                }
            }
        }

        // Register new controllers
        for ((key, controller) in incomingByKey) {
            if (!tracked.containsKey(key)) {
                val cb = object : MediaController.Callback() {
                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        mainHandler.post {
                            tracked[key]?.lastActiveElapsedMs = SystemClock.elapsedRealtime()
                            publishPrimarySession()
                        }
                    }

                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        mainHandler.post {
                            if (isPlayingState(state?.state)) {
                                tracked[key]?.lastActiveElapsedMs = SystemClock.elapsedRealtime()
                            }
                            publishPrimarySession()
                        }
                    }

                    override fun onSessionDestroyed() {
                        mainHandler.post {
                            val dead = tracked.remove(key)
                            if (dead != null) {
                                try {
                                    dead.controller.unregisterCallback(dead.callback)
                                } catch (_: Throwable) {
                                }
                            }
                            publishPrimarySession()
                        }
                    }
                }
                try {
                    controller.registerCallback(cb, mainHandler)
                    tracked[key] = TrackedSession(key, controller, cb)
                } catch (_: Throwable) {
                }
            }
        }

        activePackages.clear()
        tracked.values.forEach { ts ->
            val st = ts.controller.playbackState?.state
            if (isPlayingState(st) || st == PlaybackState.STATE_PAUSED) {
                activePackages.add(ts.controller.packageName)
            }
        }

        publishRemoteCastingSession()
        publishPrimarySession()
    }

    private fun publishRemoteCastingSession() {
        val ctx = appContext ?: return
        val remoteSession = tracked.values.firstOrNull { ts ->
            val pbType = try {
                ts.controller.playbackInfo?.playbackType
            } catch (_: Throwable) {
                null
            }
            val st = ts.controller.playbackState?.state ?: PlaybackState.STATE_NONE
            pbType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE &&
                (isPlayingState(st) || st == PlaybackState.STATE_PAUSED)
        }
        if (remoteSession == null) {
            AccessoriesAndSharingMonitor.onRemoteMediaSessionsUpdated(null)
            return
        }
        val ctrl = remoteSession.controller
        val actions = ctrl.playbackState?.actions ?: 0L
        val canStop = (actions and PlaybackState.ACTION_STOP) != 0L
        val appLabel = InstalledAppsLoader.getAppLabel(ctx, ctrl.packageName)
        val title = readTitle(ctrl.metadata)
        AccessoriesAndSharingMonitor.onRemoteMediaSessionsUpdated(
            AccessoriesAndSharingMonitor.RemoteMediaCastInfo(
                packageName = ctrl.packageName,
                appName = appLabel,
                title = title,
                canStop = canStop,
                controller = ctrl
            )
        )
    }

    fun publishPrimarySession() {
        val ctx = appContext ?: return
        val settings = LiveIslandEngine.state.value.settings

        if (!settings.enabled || !settings.isActivityEnabled("music")) {
            RealActionStore.activeMediaController = null
            LiveIslandEngine.removeBySource(ActivityKind.MUSIC)
            return
        }

        val eligible = tracked.values.filter { ts ->
            val pkg = ts.controller.packageName
            if (!settings.isPackageAllowed(pkg)) return@filter false
            val st = ts.controller.playbackState?.state ?: PlaybackState.STATE_NONE
            val playing = isPlayingState(st)
            val paused = st == PlaybackState.STATE_PAUSED
            if (!playing && !paused) return@filter false
            // Must have real title or be actively playing
            val title = readTitle(ts.controller.metadata)
            playing || !title.isNullOrBlank()
        }

        if (eligible.isEmpty()) {
            RealActionStore.activeMediaController = null
            LiveIslandEngine.removeBySource(ActivityKind.MUSIC)
            return
        }

        // Prefer actively playing session; otherwise most recently active paused session
        val chosen = eligible
            .sortedWith(
                compareByDescending<TrackedSession> { isPlayingState(it.controller.playbackState?.state) }
                    .thenByDescending { it.lastActiveElapsedMs }
            )
            .first()

        val controller = chosen.controller
        val pb = controller.playbackState
        val meta = controller.metadata
        val playing = isPlayingState(pb?.state)
        val title = readTitle(meta) ?: InstalledAppsLoader.getAppLabel(ctx, controller.packageName)
        val artist = readArtist(meta) ?: ""
        val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim().orEmpty()
        val durationMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L } ?: 0L
        val durationSec = durationMs / 1000f

        val rawPosMs = pb?.position?.takeIf { it >= 0L } ?: 0L
        val speed = pb?.playbackSpeed?.takeIf { it > 0f } ?: 1f
        val lastUpdateMs = pb?.lastPositionUpdateTime?.takeIf { it > 0L } ?: SystemClock.elapsedRealtime()
        val livePosMs = if (playing) {
            (rawPosMs + ((SystemClock.elapsedRealtime() - lastUpdateMs) * speed).toLong()).coerceAtLeast(0L)
        } else {
            rawPosMs
        }
        val clampedPosSec = if (durationSec > 0f) {
            (livePosMs / 1000f).coerceIn(0f, durationSec)
        } else {
            (livePosMs / 1000f).coerceAtLeast(0f)
        }

        val art = readArtwork(meta)
        val accentArgb = if (art != null) extractAccentArgb(art) else 0xFFFFFFFFL
        val bgArgb = if (art != null) extractDarkBgArgb(art) else 0xFF141820L
        val actions = pb?.actions ?: 0L
        val canPrev = (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L
        val canPlayPause = (actions and (
            PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE
            )) != 0L
        val canNext = (actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L
        val canSeek = durationMs > 0L && (actions and PlaybackState.ACTION_SEEK_TO) != 0L

        // Detect real Favourite / Like custom action exposed by the MediaSession
        val favAction = findFavoriteCustomAction(pb)
        val canFavorite = favAction != null
        val isFavorited = favAction?.let { isActionFavorited(it) } ?: false

        val prevData = LiveIslandEngine.state.value.activities[ActivityKind.MUSIC]
        val prevSourceKey = LiveIslandEngine.state.value.sourceKeys[ActivityKind.MUSIC]
        val sourceKey = "media:${chosen.tokenKey}"
        val isNewTrack = prevSourceKey != sourceKey || prevData?.realTrackTitle != title
        val pausedStillSec = if (playing) 0f else (prevData?.pausedStillSec ?: 0f)
        val showLyrics = if (isNewTrack) (prevData?.musicShowLyrics == true) else (prevData?.musicShowLyrics == true)

        RealActionStore.activeMediaController = controller
        RealActionStore.activeFavoriteActionKey = favAction?.action
        RealActionStore.activeFavoriteActionExtras = favAction?.extras

        // Fetch lyrics ONLY when the user explicitly agreed and enabled lyrics
        LyricsRepository.onTrackChanged(
            title = title,
            artist = artist,
            album = album,
            durationSec = durationSec,
            enabled = settings.lyricsEnabled
        )

        LiveIslandEngine.upsertActivity(
            kind = ActivityKind.MUSIC,
            sourceKey = sourceKey,
            data = ActivityData(
                playing = playing,
                pos = clampedPosSec,
                pausedStillSec = pausedStillSec,
                musicShowLyrics = showLyrics,
                realTrackTitle = title,
                realTrackArtist = artist,
                realTrackAlbum = album.takeIf { it.isNotEmpty() },
                realTrackDurationSec = durationSec,
                realTrackArt = art,
                realTrackAccentArgb = accentArgb,
                realTrackBgArgb = bgArgb,
                realTrackBasePosSec = rawPosMs / 1000f,
                realTrackLastUpdateElapsedMs = lastUpdateMs,
                realTrackSpeed = speed,
                realCanPrev = canPrev,
                realCanPlayPause = canPlayPause,
                realCanNext = canNext,
                realCanSeek = canSeek,
                realCanFavorite = canFavorite,
                realIsFavorited = isFavorited,
                realAppIcon = InstalledAppsLoader.getAppIconBitmap(ctx, controller.packageName),
                hasContentIntent = controller.sessionActivity != null
            ),
            triggerPeek = isNewTrack && playing,
            quiet = !(isNewTrack && playing)
        )
    }

    private fun isPlayingState(state: Int?): Boolean =
        state == PlaybackState.STATE_PLAYING ||
            state == PlaybackState.STATE_BUFFERING ||
            state == PlaybackState.STATE_FAST_FORWARDING ||
            state == PlaybackState.STATE_REWINDING

    private fun readTitle(meta: MediaMetadata?): String? {
        if (meta == null) return null
        val t = meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: meta.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim()?.takeIf { it.isNotEmpty() }
        return t
    }

    private fun readArtist(meta: MediaMetadata?): String? {
        if (meta == null) return null
        return meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)?.trim()?.takeIf { it.isNotEmpty() }
            ?: meta.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim()?.takeIf { it.isNotEmpty() }
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun readArtwork(meta: MediaMetadata?): Bitmap? {
        if (meta == null) return null
        val raw = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: return null
        return try {
            val maxDim = 192
            if (raw.width <= maxDim && raw.height <= maxDim) {
                raw
            } else {
                val scale = maxDim.toFloat() / maxOf(raw.width, raw.height).toFloat()
                Bitmap.createScaledBitmap(
                    raw,
                    (raw.width * scale).toInt().coerceAtLeast(1),
                    (raw.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            }
        } catch (_: Throwable) {
            raw
        }
    }

    private fun extractAccentArgb(bmp: Bitmap): Long {
        return try {
            val hsv = FloatArray(3)
            var bestColor = 0xFFFFFFFF.toInt()
            var bestScore = -1f
            val stepX = (bmp.width / 8).coerceAtLeast(1)
            val stepY = (bmp.height / 8).coerceAtLeast(1)
            var y = stepY / 2
            while (y < bmp.height) {
                var x = stepX / 2
                while (x < bmp.width) {
                    val px = bmp.getPixel(x, y)
                    AndroidColor.colorToHSV(px, hsv)
                    val sat = hsv[1]
                    val bri = hsv[2]
                    val score = sat * bri
                    if (bri > 0.35f && sat > 0.25f && score > bestScore) {
                        bestScore = score
                        hsv[2] = bri.coerceAtLeast(0.75f)
                        bestColor = AndroidColor.HSVToColor(hsv)
                    }
                    x += stepX
                }
                y += stepY
            }
            bestColor.toLong() and 0xFFFFFFFFL
        } catch (_: Throwable) {
            0xFFFFFFFFL
        }
    }

    private fun extractDarkBgArgb(bmp: Bitmap): Long {
        return try {
            val hsv = FloatArray(3)
            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            var count = 0L
            var bestSatColor = 0
            var bestSatScore = -1f
            val stepX = (bmp.width / 8).coerceAtLeast(1)
            val stepY = (bmp.height / 8).coerceAtLeast(1)
            var y = stepY / 2
            while (y < bmp.height) {
                var x = stepX / 2
                while (x < bmp.width) {
                    val px = bmp.getPixel(x, y)
                    sumR += AndroidColor.red(px)
                    sumG += AndroidColor.green(px)
                    sumB += AndroidColor.blue(px)
                    count++
                    AndroidColor.colorToHSV(px, hsv)
                    val score = hsv[1] * (0.3f + hsv[2])
                    if (hsv[1] > 0.22f && hsv[2] > 0.18f && score > bestSatScore) {
                        bestSatScore = score
                        bestSatColor = px
                    }
                    x += stepX
                }
                y += stepY
            }
            val base = if (bestSatScore > 0f) {
                bestSatColor
            } else if (count > 0L) {
                AndroidColor.rgb((sumR / count).toInt(), (sumG / count).toInt(), (sumB / count).toInt())
            } else {
                0xFF1A2230.toInt()
            }
            AndroidColor.colorToHSV(base, hsv)
            hsv[1] = hsv[1].coerceIn(0.28f, 0.72f)
            hsv[2] = hsv[2].coerceIn(0.22f, 0.42f)
            (AndroidColor.HSVToColor(hsv).toLong() and 0xFFFFFFFFL)
        } catch (_: Throwable) {
            0xFF1A2230L
        }
    }

    private fun findFavoriteCustomAction(pb: PlaybackState?): PlaybackState.CustomAction? {
        val list = pb?.customActions ?: return null
        return list.firstOrNull { act ->
            val key = "${act.action} ${act.name}".lowercase()
            key.contains("like") ||
                key.contains("fav") ||
                key.contains("heart") ||
                key.contains("thumb_up") ||
                key.contains("add_to_collection") ||
                key.contains("save") ||
                key.contains("unlove") ||
                key.contains("love")
        }
    }

    private fun isActionFavorited(act: PlaybackState.CustomAction): Boolean {
        val key = "${act.action} ${act.name}".lowercase()
        return key.contains("remove") ||
            key.contains("unlike") ||
            key.contains("unfav") ||
            key.contains("unlove") ||
            key.contains("saved") ||
            key.contains("liked") ||
            key.contains("filled") ||
            key.contains("checked")
    }
}
