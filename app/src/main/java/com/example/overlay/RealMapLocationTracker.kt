package com.example.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class RealMapState(
    val mode: String = "off", // "off" | "mine" | "sample"
    val lat: Double? = null,
    val lng: Double? = null,
    val mapFailed: Boolean = false,
    val mapError: String? = null,
    val retryToken: Int = 0
) {
    /** True only when user opted into "Use my location" AND a real in-memory coordinate is available. */
    val hasRealLocationForOverlay: Boolean
        get() = mode == "mine" && lat != null && lng != null && !mapFailed
}

/**
 * Opt-in approximate location tracker for the Navigation map tile.
 * - Uses ACCESS_COARSE_LOCATION ONLY while the app is in use.
 * - Never requests ACCESS_FINE_LOCATION or ACCESS_BACKGROUND_LOCATION.
 * - Coordinates stay strictly in memory and are cleared immediately on stop().
 * - Automatically retries the OpenStreetMap panel once the first location fix arrives.
 */
object RealMapLocationTracker {
    private val _state = MutableStateFlow(RealMapState())
    val state: StateFlow<RealMapState> = _state.asStateFlow()

    private var locationManager: LocationManager? = null
    private var activeListener: LocationListener? = null
    private var isAppForeground: Boolean = false

    fun startSample() {
        stopListenerOnly()
        val nextRetry = _state.value.retryToken + 1
        _state.value = RealMapState(
            mode = "sample",
            lat = 28.6129,
            lng = 77.2295,
            mapFailed = false,
            mapError = null,
            retryToken = nextRetry
        )
        ProblemReportStore.updateMapDiag {
            it.copy(
                locationMode = "sample",
                hasLocationFix = true,
                realError = null
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun startMine(context: Context): Boolean {
        val appCtx = context.applicationContext
        if (!NovaPermissions.isApproxLocationGranted(appCtx)) {
            stop()
            return false
        }
        val lm = appCtx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null) {
            stop()
            return false
        }
        locationManager = lm
        val last = readCoarseLastKnown(lm)
        val nextRetry = _state.value.retryToken + 1
        _state.value = RealMapState(
            mode = "mine",
            lat = last?.latitude,
            lng = last?.longitude,
            mapFailed = false,
            mapError = null,
            retryToken = nextRetry
        )
        ProblemReportStore.updateMapDiag {
            it.copy(
                locationMode = "mine",
                hasLocationFix = last != null,
                realError = null
            )
        }
        if (isAppForeground) {
            startCoarseForegroundUpdates(lm)
        }
        return true
    }

    /**
     * Called when a new navigation notification starts so if "Use my location" is enabled
     * we pick up the latest cached coarse fix and retry MapLibre cleanly.
     */
    @SuppressLint("MissingPermission")
    fun tryRefreshLastKnownOnNavStart(context: Context) {
        val cur = _state.value
        if (cur.mode != "mine") return
        val appCtx = context.applicationContext
        if (!NovaPermissions.isApproxLocationGranted(appCtx)) return
        val lm = (appCtx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager) ?: return
        locationManager = lm
        val last = readCoarseLastKnown(lm)
        if (last != null) {
            val wasMissing = cur.lat == null || cur.lng == null
            _state.update {
                it.copy(
                    lat = last.latitude,
                    lng = last.longitude,
                    mapFailed = false,
                    mapError = null,
                    retryToken = if (wasMissing || it.mapFailed) it.retryToken + 1 else it.retryToken
                )
            }
            ProblemReportStore.updateMapDiag {
                it.copy(
                    locationMode = "mine",
                    hasLocationFix = true,
                    retriedAfterFirstFix = it.retriedAfterFirstFix || wasMissing,
                    realError = null
                )
            }
        }
    }

    fun onAppForegrounded(context: Context) {
        isAppForeground = true
        if (_state.value.mode != "mine") return
        val appCtx = context.applicationContext
        if (!NovaPermissions.isApproxLocationGranted(appCtx)) {
            stop()
            return
        }
        val lm = (appCtx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager) ?: return
        locationManager = lm
        val last = readCoarseLastKnown(lm)
        if (last != null) {
            val wasMissing = _state.value.lat == null || _state.value.lng == null
            _state.update {
                it.copy(
                    lat = last.latitude,
                    lng = last.longitude,
                    mapFailed = false,
                    mapError = null,
                    retryToken = if (wasMissing || it.mapFailed) it.retryToken + 1 else it.retryToken
                )
            }
            ProblemReportStore.updateMapDiag {
                it.copy(
                    locationMode = "mine",
                    hasLocationFix = true,
                    retriedAfterFirstFix = it.retriedAfterFirstFix || wasMissing,
                    realError = null
                )
            }
        }
        startCoarseForegroundUpdates(lm)
    }

    /**
     * Never keep requesting location updates in the background (while-in-use only).
     * Also clears location if permission was revoked.
     */
    fun onAppBackgrounded(context: Context? = null) {
        isAppForeground = false
        stopListenerOnly()
        if (context != null && _state.value.mode == "mine" && !NovaPermissions.isApproxLocationGranted(context.applicationContext)) {
            stop()
        }
    }

    fun markMapUnavailable(reason: String? = null) {
        val clean = reason?.take(160)
        _state.update { it.copy(mapFailed = true, mapError = clean) }
        ProblemReportStore.updateMapDiag {
            it.copy(
                tilesDrawn = false,
                panelVisible = false,
                realError = clean ?: it.realError ?: "Map unavailable"
            )
        }
        scheduleMapRetry()
    }

    // A failed map must never stay gone for the whole trip: try again with a growing wait (6s, 12s, 24s, 30s...)
    private val retryHandler = android.os.Handler(Looper.getMainLooper())
    private var retryAttempts = 0
    private fun scheduleMapRetry() {
        retryHandler.removeCallbacksAndMessages(null)
        val wait = (6_000L shl retryAttempts.coerceAtMost(3)).coerceAtMost(30_000L)
        retryAttempts++
        retryHandler.postDelayed({
            val st = _state.value
            if (st.mapFailed && st.mode != "off") {
                _state.update { it.copy(mapFailed = false, mapError = null, retryToken = it.retryToken + 1) }
            }
        }, wait)
    }

    /** Clears a previous map load failure when a brand-new navigation session begins. */
    fun clearMapFailureIfNeeded() {
        retryAttempts = 0
        retryHandler.removeCallbacksAndMessages(null)
        if (_state.value.mapFailed) {
            _state.update { it.copy(mapFailed = false, mapError = null, retryToken = it.retryToken + 1) }
            ProblemReportStore.updateMapDiag {
                it.copy(realError = null)
            }
        }
    }

    fun stop() {
        retryAttempts = 0
        retryHandler.removeCallbacksAndMessages(null)
        stopListenerOnly()
        _state.value = RealMapState(mode = "off", lat = null, lng = null, mapFailed = false, mapError = null)
        ProblemReportStore.updateMapDiag {
            it.copy(
                locationMode = "off",
                hasLocationFix = false,
                panelVisible = false,
                tilesDrawn = false
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun startCoarseForegroundUpdates(lm: LocationManager) {
        stopListenerOnly()
        val provider = pickCoarseProvider(lm) ?: return
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (_state.value.mode != "mine") return
                val wasFirstFix = _state.value.lat == null || _state.value.lng == null
                val wasFailed = _state.value.mapFailed
                _state.update {
                    it.copy(
                        lat = location.latitude,
                        lng = location.longitude,
                        mapFailed = false,
                        mapError = if (wasFirstFix || wasFailed) null else it.mapError,
                        retryToken = if (wasFirstFix || wasFailed) it.retryToken + 1 else it.retryToken
                    )
                }
                ProblemReportStore.updateMapDiag {
                    it.copy(
                        locationMode = "mine",
                        hasLocationFix = true,
                        retriedAfterFirstFix = it.retriedAfterFirstFix || wasFirstFix,
                        realError = if (wasFirstFix || wasFailed) null else it.realError
                    )
                }
            }

            @Deprecated("Deprecated in Android API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        try {
            lm.requestLocationUpdates(provider, 8_000L, 25f, listener, Looper.getMainLooper())
            activeListener = listener
        } catch (_: SecurityException) {
            activeListener = null
        } catch (_: Throwable) {
            activeListener = null
        }
    }

    private fun stopListenerOnly() {
        val listener = activeListener
        activeListener = null
        if (listener != null) {
            try {
                locationManager?.removeUpdates(listener)
            } catch (_: Throwable) {
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun readCoarseLastKnown(lm: LocationManager): Location? {
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }
        var best: Location? = null
        for (p in candidates) {
            val loc = try {
                if (lm.isProviderEnabled(p)) lm.getLastKnownLocation(p) else null
            } catch (_: SecurityException) {
                null
            } catch (_: Throwable) {
                null
            }
            if (loc != null && (best == null || loc.time > best.time)) {
                best = loc
            }
        }
        return best
    }

    private fun pickCoarseProvider(lm: LocationManager): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                if (lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
                    return LocationManager.FUSED_PROVIDER
                }
            } catch (_: Throwable) {
            }
        }
        return try {
            when {
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                lm.isProviderEnabled(LocationManager.PASSIVE_PROVIDER) -> LocationManager.PASSIVE_PROVIDER
                else -> null
            }
        } catch (_: Throwable) {
            null
        }
    }
}
