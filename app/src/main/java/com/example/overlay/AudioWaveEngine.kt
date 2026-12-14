package com.example.overlay

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.hypot
import kotlin.math.ln

/**
 * Optional audio-reactive Visualizer(0) engine + light haptic pulse helper.
 * Visualizer is ONLY initialized when the user explicitly selects Audio-reactive wave motion
 * AND has granted RECORD_AUDIO permission. It never records or saves audio and releases
 * immediately when playback pauses or the option is turned off.
 */
object AudioWaveEngine {
    private val _bands = MutableStateFlow(FloatArray(7) { 0.18f })
    val bands: StateFlow<FloatArray> = _bands.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private var visualizer: Visualizer? = null
    private val smoothed = FloatArray(7) { 0.18f }

    fun hasRecordAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    @Synchronized
    fun sync(context: Context, shouldRun: Boolean) {
        if (!shouldRun || !hasRecordAudioPermission(context)) {
            stopInternal()
            return
        }
        if (visualizer != null) return
        try {
            val vis = Visualizer(0).apply {
                val range = Visualizer.getCaptureSizeRange()
                captureSize = range[0].coerceAtLeast(128).coerceAtMost(range[1])
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, samplingRate: Int) = Unit

                        override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                            if (fft == null || fft.size < 16) return
                            val next = FloatArray(7)
                            val binsPerBand = ((fft.size / 2) / 7).coerceAtLeast(1)
                            for (b in 0 until 7) {
                                var sum = 0f
                                val start = (1 + b * binsPerBand).coerceAtMost(fft.size / 2 - 1)
                                val end = (start + binsPerBand).coerceAtMost(fft.size / 2)
                                for (k in start until end) {
                                    val re = fft[2 * k].toFloat()
                                    val im = fft.getOrElse(2 * k + 1) { 0 }.toFloat()
                                    sum += hypot(re, im)
                                }
                                val avg = sum / (end - start).coerceAtLeast(1)
                                val norm = (ln(1f + avg) / 4.2f).coerceIn(0.14f, 1f)
                                smoothed[b] = smoothed[b] * 0.55f + norm * 0.45f
                                next[b] = smoothed[b]
                            }
                            _bands.value = next
                        }
                    },
                    Visualizer.getMaxCaptureRate() / 2,
                    false,
                    true
                )
                enabled = true
            }
            visualizer = vis
            _isRunning.value = true
        } catch (_: Throwable) {
            stopInternal()
        }
    }

    @Synchronized
    fun stop() {
        stopInternal()
    }

    private fun stopInternal() {
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Throwable) {
        }
        visualizer = null
        _isRunning.value = false
        for (i in smoothed.indices) smoothed[i] = 0.18f
        _bands.value = FloatArray(7) { 0.18f }
    }

    fun triggerGentlePulse(context: Context, durationMs: Long = 16L, amplitude: Int = 72) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255)))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        } catch (_: Throwable) {
        }
    }
}
