package com.example.overlay

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * While you drag a position slider the island gets a bright outline for a moment, so you can SEE where it is
 * (a black island on a dark screen is invisible). Nothing is stored or sent anywhere.
 */
object PositionGuide {
    var active by mutableStateOf(false)
        private set
    private val handler = Handler(Looper.getMainLooper())

    fun flash() {
        active = true
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ active = false }, 2500L)
    }
}
