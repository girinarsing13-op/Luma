package com.example.ui.island

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import com.example.overlay.LumaLog
import android.view.ContextThemeWrapper
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.overlay.ProblemReportStore
import com.example.ui.theme.NovaColors
import kotlinx.coroutines.delay
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG_REAL_MAP = "NovaRealMap"
private const val OPENFREEMAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
private const val MAP_LOAD_TIMEOUT_MS = 10_000L

private class MapViewLifecycleHolder(val mapView: MapView) {
    private val destroyed = AtomicBoolean(false)
    private var started = false
    private var resumed = false
    var map: MapLibreMap? = null

    fun ensureStartedAndResumed() {
        if (destroyed.get()) return
        try {
            if (!started) {
                mapView.onStart()
                started = true
            }
            if (!resumed) {
                mapView.onResume()
                resumed = true
            }
        } catch (t: Throwable) {
            LumaLog.w(TAG_REAL_MAP, "MapView start/resume error: ${t.javaClass.simpleName}")
        }
    }

    fun onStart() {
        if (destroyed.get() || started) return
        try {
            mapView.onStart()
            started = true
        } catch (_: Throwable) {
        }
    }

    fun onResume() {
        if (destroyed.get()) return
        if (!started) onStart()
        if (resumed) return
        try {
            mapView.onResume()
            resumed = true
        } catch (_: Throwable) {
        }
    }

    fun onPause() {
        if (destroyed.get() || !resumed) return
        resumed = false
        try {
            mapView.onPause()
        } catch (_: Throwable) {
        }
    }

    fun onStop() {
        if (destroyed.get()) return
        if (resumed) onPause()
        if (!started) return
        started = false
        try {
            mapView.onStop()
        } catch (_: Throwable) {
        }
    }

    fun destroyOnce() {
        if (!destroyed.compareAndSet(false, true)) return
        map = null
        try {
            if (resumed) {
                resumed = false
                mapView.onPause()
            }
        } catch (_: Throwable) {
        }
        try {
            if (started) {
                started = false
                mapView.onStop()
            }
        } catch (_: Throwable) {
        }
        try {
            mapView.onDestroy()
        } catch (_: Throwable) {
        }
    }
}

private fun hasInternetConnection(context: Context): Boolean {
    return try {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && (
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            )
    } catch (_: Throwable) {
        true
    }
}

/**
 * Opt-in OpenStreetMap (OpenFreeMap Liberty) tile using native MapLibre Android SDK in TextureView mode.
 *
 * Truthfulness rules:
 * - NEVER fakes a loaded state on a timer: marks loaded ONLY when MapLibre actually finishes
 *   loading the style AND finishes loading/rendering tiles (onDidFinishLoadingMap or
 *   onDidFinishRenderingMap(fully = true)).
 * - Reports every real MapLibre error string to ProblemReportStore so it is visible in Problem report.
 * - Retries cleanly when retryKey increments (e.g., right after the first location fix arrives).
 * - If tiles fail to draw or time out, calls onFailed(realError) so the caller removes the map
 *   panel completely and gives navigation text the full width.
 */
@Composable
fun RealOpenFreeMapTile(
    lat: Double,
    lng: Double,
    isMine: Boolean,
    showPlaceChip: Boolean,
    retryKey: Int = 0,
    onLoaded: () -> Unit = {},
    onFailed: (String?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    key(retryKey) {
        RealOpenFreeMapTileInner(
            lat = lat,
            lng = lng,
            isMine = isMine,
            showPlaceChip = showPlaceChip,
            onLoaded = onLoaded,
            onFailed = onFailed,
            modifier = modifier
        )
    }
}

@Composable
private fun RealOpenFreeMapTileInner(
    lat: Double,
    lng: Double,
    isMine: Boolean,
    showPlaceChip: Boolean,
    onLoaded: () -> Unit,
    onFailed: (String?) -> Unit,
    modifier: Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var loaded by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var styleLoadedState by remember { mutableStateOf(false) }
    var lastCallbackName by remember { mutableStateOf("init") }
    val latestOnLoaded by rememberUpdatedState(onLoaded)
    val latestOnFailed by rememberUpdatedState(onFailed)
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var holderRef by remember { mutableStateOf<MapViewLifecycleHolder?>(null) }

    val safeLat = lat.coerceIn(-85.0, 85.0)
    val safeLng = lng.coerceIn(-180.0, 180.0)
    val initialLat = remember { safeLat }
    val initialLng = remember { safeLng }

    val triggerFailed: (String) -> Unit = remember {
        { reason ->
            mainHandler.post {
                if (!failed) {
                    failed = true
                    loaded = false
                    LumaLog.w(TAG_REAL_MAP, "Real map unavailable: $reason")
                    ProblemReportStore.updateMapDiag {
                        it.copy(
                            tilesDrawn = false,
                            panelVisible = false,
                            realError = reason
                        )
                    }
                    latestOnFailed(reason)
                }
            }
        }
    }

    val triggerLoaded: (String) -> Unit = remember {
        { cbName ->
            mainHandler.post {
                if (!failed && !loaded) {
                    loaded = true
                    lastCallbackName = cbName
                    ProblemReportStore.updateMapDiag {
                        it.copy(
                            styleLoaded = true,
                            tilesDrawn = true,
                            panelVisible = true,
                            lastCallback = cbName,
                            realError = null
                        )
                    }
                    latestOnLoaded()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        val online = hasInternetConnection(context)
        ProblemReportStore.updateMapDiag {
            it.copy(
                hasInternet = online,
                attemptCount = it.attemptCount + 1,
                styleLoaded = false,
                tilesDrawn = false,
                panelVisible = false,
                lastCallback = "mounted",
                realError = null
            )
        }
        if (!online) {
            triggerFailed("No internet connection")
            return@LaunchedEffect
        }
        delay(MAP_LOAD_TIMEOUT_MS)
        if (!loaded && !failed) {
            triggerFailed(
                "Timed out after ${MAP_LOAD_TIMEOUT_MS / 1000}s with no tiles rendered " +
                    "(styleLoaded=$styleLoadedState, lastCallback=$lastCallbackName)"
            )
        }
    }

    // Smoothly re-center map when approximate coordinates update
    LaunchedEffect(safeLat, safeLng, loaded) {
        if (loaded && !failed) {
            val map = holderRef?.map ?: return@LaunchedEffect
            try {
                val cam = CameraPosition.Builder()
                    .target(LatLng(safeLat, safeLng))
                    .zoom(15.6)
                    .tilt(40.0)
                    .build()
                map.animateCamera(CameraUpdateFactory.newCameraPosition(cam), 800)
            } catch (_: Throwable) {
            }
        }
    }

    // Forward Activity/Overlay lifecycle events to MapView and guarantee clean teardown
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val h = holderRef ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_START -> h.onStart()
                Lifecycle.Event.ON_RESUME -> h.onResume()
                Lifecycle.Event.ON_PAUSE -> h.onPause()
                Lifecycle.Event.ON_STOP -> h.onStop()
                Lifecycle.Event.ON_DESTROY -> h.destroyOnce()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            val h = holderRef
            holderRef = null
            h?.destroyOnce()
        }
    }

    if (failed) return

    Box(
        modifier = modifier.background(Color(0xFF1B1F23))
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                if (!hasInternetConnection(ctx)) {
                    triggerFailed("No internet connection")
                    return@AndroidView View(ctx)
                }
                try {
                    MapLibre.getInstance(ctx.applicationContext)
                    val themedCtx = ContextThemeWrapper(ctx, R.style.Theme_MyApplication)
                    val options = MapLibreMapOptions.createFromAttributes(themedCtx, null).apply {
                        textureMode(true)
                        compassEnabled(false)
                        logoEnabled(false)
                        attributionEnabled(false)
                        scrollGesturesEnabled(false)
                        zoomGesturesEnabled(false)
                        rotateGesturesEnabled(false)
                        tiltGesturesEnabled(false)
                        doubleTapGesturesEnabled(false)
                        quickZoomGesturesEnabled(false)
                    }
                    val mapView = MapView(themedCtx, options).apply {
                        isClickable = false
                        isFocusable = false
                        isFocusableInTouchMode = false
                        isLongClickable = false
                    }
                    val holder = MapViewLifecycleHolder(mapView)
                    holderRef = holder

                    var styleLoaded = false

                    mapView.addOnDidFailLoadingMapListener { errorMessage ->
                        val msg = errorMessage.takeIf { it.isNotBlank() } ?: "onDidFailLoadingMap (empty reason)"
                        lastCallbackName = "onDidFailLoadingMap"
                        triggerFailed(msg)
                    }
                    mapView.addOnDidFinishLoadingStyleListener {
                        styleLoaded = true
                        styleLoadedState = true
                        lastCallbackName = "onDidFinishLoadingStyle"
                        ProblemReportStore.updateMapDiag {
                            it.copy(styleLoaded = true, lastCallback = "onDidFinishLoadingStyle")
                        }
                    }
                    mapView.addOnDidFinishLoadingMapListener {
                        lastCallbackName = "onDidFinishLoadingMap"
                        if (styleLoaded) {
                            triggerLoaded("onDidFinishLoadingMap")
                        }
                    }
                    mapView.addOnDidFinishRenderingMapListener { fully ->
                        lastCallbackName = if (fully) "onDidFinishRenderingMap(fully=true)" else "onDidFinishRenderingMap(fully=false)"
                        ProblemReportStore.updateMapDiag {
                            it.copy(lastCallback = lastCallbackName)
                        }
                        if (styleLoaded && fully) {
                            triggerLoaded("onDidFinishRenderingMap(fully=true)")
                        }
                    }

                    mapView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: View) {
                            holder.ensureStartedAndResumed()
                            v.requestLayout()
                        }

                        override fun onViewDetachedFromWindow(v: View) {
                            holder.onPause()
                        }
                    })

                    mapView.onCreate(null)
                    holder.ensureStartedAndResumed()

                    mapView.getMapAsync { map ->
                        if (failed) return@getMapAsync
                        holder.map = map
                        lastCallbackName = "getMapAsync"
                        ProblemReportStore.updateMapDiag { it.copy(lastCallback = "getMapAsync") }
                        try {
                            map.uiSettings.apply {
                                isCompassEnabled = false
                                isLogoEnabled = false
                                isAttributionEnabled = false
                                setAllGesturesEnabled(false)
                            }
                            val initialCam = CameraPosition.Builder()
                                .target(LatLng(initialLat, initialLng))
                                .zoom(15.6)
                                .tilt(40.0)
                                .build()
                            map.moveCamera(CameraUpdateFactory.newCameraPosition(initialCam))
                            map.setStyle(Style.Builder().fromUri(OPENFREEMAP_STYLE_URL)) { _ ->
                                styleLoaded = true
                                styleLoadedState = true
                                lastCallbackName = "onStyleLoaded"
                                ProblemReportStore.updateMapDiag {
                                    it.copy(styleLoaded = true, lastCallback = "onStyleLoaded")
                                }
                                // Wait for genuine onDidFinishLoadingMap / onDidFinishRenderingMap(fully=true);
                                // NEVER fake loaded on a blind timer.
                            }
                        } catch (t: Throwable) {
                            triggerFailed("Map setup error: ${t.javaClass.simpleName}: ${t.message?.take(80) ?: ""}")
                        }
                    }

                    mapView
                } catch (t: Throwable) {
                    triggerFailed("MapView init error: ${t.javaClass.simpleName}: ${t.message?.take(80) ?: ""}")
                    View(ctx)
                }
            },
            onRelease = { view ->
                val h = holderRef
                if (h != null && h.mapView === view) {
                    holderRef = null
                    h.destroyOnce()
                }
            }
        )

        // Center position dot ONLY after tiles have genuinely drawn
        if (loaded && !failed) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(if (isMine) 14.dp else 12.dp)
                    .clip(CircleShape)
                    .background(if (isMine) NovaColors.NavTurnBlue else NovaColors.PinCoral)
                    .border(2.dp, Color.White, CircleShape)
            )
        }

        // Loading indicator while tiles genuinely load
        if (!loaded && !failed) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "Loading",
                    color = Color.White,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Sample place badge (in-app India Gate preview only; never shown on real overlay)
        if (showPlaceChip && !isMine && loaded && !failed) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White.copy(alpha = 0.90f))
                    .padding(horizontal = 7.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "India Gate",
                    color = Color(0xFF23272B),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Required OpenStreetMap attribution whenever tiles actually drew
        if (loaded && !failed) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.56f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "© OpenStreetMap",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
