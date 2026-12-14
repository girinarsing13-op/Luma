package com.example.overlay

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import com.example.model.ActivityKind
import com.example.model.NovaSettings

enum class IslandHapticEvent {
    PRESS,
    EXPAND,
    COLLAPSE,
    SWITCH,
    ALERT,
    ACTION
}

/**
 * Centralized motion-accessibility and haptic-feedback helper.
 * - Honors both Nova Island's Reduce Motion toggle AND Android's system "Remove animations"
 *   (Settings.Global.ANIMATOR_DURATION_SCALE == 0f).
 * - Uses consistent short tactile patterns per event type.
 * - Strictly mutes vibration whenever the camera or microphone is active.
 * - Debounces rapid calls so frequent UI ticks never vibrate.
 */
object IslandMotionAndHaptics {
    @Volatile
    private var lastHapticElapsedMs: Long = 0L

    fun isSystemRemoveAnimations(context: Context): Boolean {
        return try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        } catch (_: Throwable) {
            false
        }
    }

    fun effectiveReduceMotion(context: Context, settings: NovaSettings): Boolean {
        return settings.reduce || isSystemRemoveAnimations(context)
    }

    fun isCameraOrMicActive(): Boolean {
        val acts = LiveIslandEngine.state.value.activities
        return acts.containsKey(ActivityKind.CAMERA) ||
            acts.containsKey(ActivityKind.MIC) ||
            acts.containsKey(ActivityKind.VOICEREC)
    }

    fun trigger(
        context: Context?,
        settings: NovaSettings,
        event: IslandHapticEvent
    ) {
        if (context == null || !settings.hapticsEnabled) return
        // Strictly suppress vibration while camera or microphone is in use
        if (isCameraOrMicActive()) return

        val now = SystemClock.elapsedRealtime()
        val minGapMs = if (event == IslandHapticEvent.PRESS) 60L else 120L
        if (now - lastHapticElapsedMs < minGapMs) return
        lastHapticElapsedMs = now

        val vibrator = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Throwable) {
            null
        } ?: return

        if (!vibrator.hasVibrator()) return

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val effect = when (event) {
                    IslandHapticEvent.PRESS -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                    IslandHapticEvent.EXPAND -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                    IslandHapticEvent.COLLAPSE -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                    IslandHapticEvent.SWITCH -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                    IslandHapticEvent.ACTION -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                    IslandHapticEvent.ALERT -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)
                }
                vibrator.vibrate(effect)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val (ms, amp) = when (event) {
                    IslandHapticEvent.PRESS -> 8L to 70
                    IslandHapticEvent.EXPAND -> 14L to 120
                    IslandHapticEvent.COLLAPSE -> 10L to 85
                    IslandHapticEvent.SWITCH -> 10L to 95
                    IslandHapticEvent.ACTION -> 12L to 110
                    IslandHapticEvent.ALERT -> 20L to 150
                }
                vibrator.vibrate(VibrationEffect.createOneShot(ms, amp))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(if (event == IslandHapticEvent.ALERT) 18L else 10L)
            }
        } catch (_: Throwable) {
        }
    }
}
