package com.example.overlay

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Collections

data class LyricLine(
    val timeSec: Float,
    val text: String
)

sealed interface LyricsUiState {
    data object Disabled : LyricsUiState
    data object Idle : LyricsUiState
    data class Loading(val trackKey: String) : LyricsUiState
    data class Synced(val trackKey: String, val lines: List<LyricLine>) : LyricsUiState
    data class Plain(val trackKey: String, val lines: List<String>) : LyricsUiState
    data class NotFound(val trackKey: String) : LyricsUiState
    data class Error(val trackKey: String, val message: String) : LyricsUiState
}

/**
 * Strictly opt-in LRCLIB (https://lrclib.net) lyrics fetcher.
 * Only sends track title, artist, album, and duration AFTER the user explicitly agrees.
 * Queries /api/get first, falling back to /api/search if not found.
 * Keeps a small in-memory LRU cache (max 20 songs) and never writes lyrics to disk.
 */
object LyricsRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, LyricsUiState>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LyricsUiState>?): Boolean = size > 20
    }

    private val _state = MutableStateFlow<LyricsUiState>(LyricsUiState.Disabled)
    val state: StateFlow<LyricsUiState> = _state.asStateFlow()

    @Volatile
    private var currentTrackKey: String? = null
    private var fetchJob: Job? = null

    private val lrcLineRegex = Regex("""^((?:\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?])+)\s*(.*)$""")
    private val timestampRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun onTrackChanged(
        title: String?,
        artist: String?,
        album: String?,
        durationSec: Float,
        enabled: Boolean
    ) {
        if (!enabled) {
            fetchJob?.cancel()
            currentTrackKey = null
            _state.value = LyricsUiState.Disabled
            return
        }
        val cleanTitle = title?.trim().orEmpty()
        val cleanArtist = artist?.trim().orEmpty()
        val cleanAlbum = album?.trim().orEmpty()
        if (cleanTitle.isEmpty()) {
            fetchJob?.cancel()
            currentTrackKey = null
            _state.value = LyricsUiState.Idle
            return
        }

        val durInt = durationSec.toInt().coerceAtLeast(0)
        val key = "${cleanTitle.lowercase()}|${cleanArtist.lowercase()}|${durInt / 5}"
        if (key == currentTrackKey && _state.value !is LyricsUiState.Disabled && _state.value !is LyricsUiState.Error) {
            return
        }
        currentTrackKey = key

        val cached = synchronized(cacheLock) { cache[key] }
        if (cached != null) {
            _state.value = cached
            return
        }

        fetchJob?.cancel()
        _state.value = LyricsUiState.Loading(key)
        fetchJob = scope.launch {
            val result = fetchFromLrcLib(key, cleanTitle, cleanArtist, cleanAlbum, durInt)
            if (currentTrackKey == key) {
                if (result is LyricsUiState.Synced || result is LyricsUiState.Plain || result is LyricsUiState.NotFound) {
                    synchronized(cacheLock) { cache[key] = result }
                }
                _state.value = result
            }
        }
    }

    fun clearIfDisabled(enabled: Boolean) {
        if (!enabled) {
            fetchJob?.cancel()
            currentTrackKey = null
            _state.value = LyricsUiState.Disabled
        }
    }

    fun activeLineIndex(lines: List<LyricLine>, posSec: Float): Int {
        if (lines.isEmpty()) return -1
        var active = -1
        for (i in lines.indices) {
            if (lines[i].timeSec <= posSec + 0.15f) {
                active = i
            } else {
                break
            }
        }
        return active
    }

    /**
     * Returns true when a real synced lyric line is actively being sung (used for "Follow lyrics" wave motion).
     * Calm in instrumental gaps (>5s after a line or blank lyric lines).
     */
    fun isSingingAt(posSec: Float): Boolean {
        val st = _state.value
        if (st !is LyricsUiState.Synced) return false
        val idx = activeLineIndex(st.lines, posSec)
        if (idx < 0) return false
        val cur = st.lines[idx]
        if (cur.text.isBlank()) return false
        val next = st.lines.getOrNull(idx + 1)
        val gapToNext = if (next != null) next.timeSec - cur.timeSec else 5.0f
        val elapsedInLine = (posSec - cur.timeSec).coerceAtLeast(0f)
        val activeWindow = gapToNext.coerceIn(1.2f, 5.5f)
        return elapsedInLine <= activeWindow
    }

    private fun fetchFromLrcLib(
        key: String,
        title: String,
        artist: String,
        album: String,
        durationSec: Int
    ): LyricsUiState {
        return try {
            val getParams = buildString {
                append("track_name=").append(URLEncoder.encode(title, "UTF-8"))
                if (artist.isNotEmpty()) {
                    append("&artist_name=").append(URLEncoder.encode(artist, "UTF-8"))
                }
                if (album.isNotEmpty()) {
                    append("&album_name=").append(URLEncoder.encode(album, "UTF-8"))
                }
                if (durationSec > 0) {
                    append("&duration=").append(durationSec)
                }
            }
            val getResp = httpGet("https://lrclib.net/api/get?$getParams")
            if (getResp.code == 200 && !getResp.body.isNullOrBlank()) {
                parseLrcObject(key, JSONObject(getResp.body))?.let { return it }
            }

            // Fallback to /api/search if /api/get returns 404 or empty
            val searchParams = buildString {
                append("track_name=").append(URLEncoder.encode(title, "UTF-8"))
                if (artist.isNotEmpty()) {
                    append("&artist_name=").append(URLEncoder.encode(artist, "UTF-8"))
                }
            }
            val searchResp = httpGet("https://lrclib.net/api/search?$searchParams")
            if (searchResp.code == 200 && !searchResp.body.isNullOrBlank()) {
                val arr = JSONArray(searchResp.body)
                var bestPlain: LyricsUiState.Plain? = null
                for (i in 0 until arr.length().coerceAtMost(8)) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val parsed = parseLrcObject(key, obj)
                    if (parsed is LyricsUiState.Synced) return parsed
                    if (parsed is LyricsUiState.Plain && bestPlain == null) bestPlain = parsed
                }
                if (bestPlain != null) return bestPlain
            }
            LyricsUiState.NotFound(key)
        } catch (t: Throwable) {
            LyricsUiState.Error(key, t.message ?: "Could not reach lrclib.net")
        }
    }

    private fun parseLrcObject(key: String, obj: JSONObject): LyricsUiState? {
        val synced = obj.optString("syncedLyrics", "").trim()
        if (synced.isNotEmpty() && synced != "null") {
            val parsed = parseLrcText(synced)
            if (parsed.isNotEmpty()) return LyricsUiState.Synced(key, parsed)
        }
        val plain = obj.optString("plainLyrics", "").trim()
        if (plain.isNotEmpty() && plain != "null") {
            val lines = plain.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isNotEmpty()) return LyricsUiState.Plain(key, lines)
        }
        return null
    }

    internal fun parseLrcText(raw: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        for (line in raw.lines()) {
            val match = lrcLineRegex.find(line.trim()) ?: continue
            val tags = match.groupValues[1]
            val text = match.groupValues[2].trim()
            for (tm in timestampRegex.findAll(tags)) {
                val mins = tm.groupValues[1].toIntOrNull() ?: continue
                val secs = tm.groupValues[2].toIntOrNull() ?: continue
                val fracStr = tm.groupValues[3]
                val frac = when (fracStr.length) {
                    1 -> (fracStr.toIntOrNull() ?: 0) / 10f
                    2 -> (fracStr.toIntOrNull() ?: 0) / 100f
                    3 -> (fracStr.toIntOrNull() ?: 0) / 1000f
                    else -> 0f
                }
                val tSec = mins * 60f + secs + frac
                result.add(LyricLine(tSec, text))
            }
        }
        result.sortBy { it.timeSec }
        return result
    }

    private data class HttpResult(val code: Int, val body: String?)

    private fun httpGet(urlStr: String): HttpResult {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6_000
            readTimeout = 6_000
            setRequestProperty("User-Agent", "NovaIsland/1.0 (Android)")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }
            HttpResult(code, body)
        } finally {
            conn.disconnect()
        }
    }
}
