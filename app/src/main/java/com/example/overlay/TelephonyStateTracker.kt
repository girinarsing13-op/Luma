package com.example.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Optional call-state monitor (READ_PHONE_STATE) and fallback call actions (ANSWER_PHONE_CALLS).
 * Never requires these permissions; only activates if the user explicitly granted them.
 */
object TelephonyStateTracker {
    private val _callState = MutableStateFlow(TelephonyManager.CALL_STATE_IDLE)
    val callState: StateFlow<Int> = _callState.asStateFlow()

    private var registered = false
    private var appContext: Context? = null
    private var telephonyCallback: Any? = null
    @Suppress("DEPRECATION")
    private var legacyListener: PhoneStateListener? = null
    private var onStateChangedCallback: ((Int) -> Unit)? = null

    @SuppressLint("MissingPermission")
    fun start(context: Context, onStateChanged: (Int) -> Unit) {
        val ctx = context.applicationContext
        appContext = ctx
        onStateChangedCallback = onStateChanged

        if (!NovaPermissions.isPhoneStateGranted(ctx)) {
            stop()
            return
        }
        if (registered) return

        val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) {
                        handleState(state)
                    }
                }
                tm.registerTelephonyCallback(ContextCompat.getMainExecutor(ctx), cb)
                telephonyCallback = cb
                registered = true
            } else {
                @Suppress("DEPRECATION")
                val listener = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                        handleState(state)
                    }
                }
                @Suppress("DEPRECATION")
                tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                legacyListener = listener
                registered = true
            }
        } catch (_: Throwable) {
            registered = false
        }
    }

    fun stop() {
        val ctx = appContext
        if (registered && ctx != null) {
            val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val cb = telephonyCallback as? TelephonyCallback
                    if (cb != null) tm?.unregisterTelephonyCallback(cb)
                } else {
                    @Suppress("DEPRECATION")
                    val l = legacyListener
                    @Suppress("DEPRECATION")
                    if (l != null) tm?.listen(l, PhoneStateListener.LISTEN_NONE)
                }
            } catch (_: Throwable) {
            }
        }
        telephonyCallback = null
        legacyListener = null
        registered = false
        _callState.value = TelephonyManager.CALL_STATE_IDLE
    }

    private fun handleState(state: Int) {
        val prev = _callState.value
        _callState.value = state
        if (prev != state) {
            onStateChangedCallback?.invoke(state)
        }
    }

    /**
     * Fallback answer using ANSWER_PHONE_CALLS ONLY when CallStyle answerIntent is unavailable.
     */
    @SuppressLint("MissingPermission")
    fun fallbackAcceptRingingCall(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (!NovaPermissions.isAnswerCallsGranted(context)) return false
        return try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return false
            @Suppress("DEPRECATION")
            tm.acceptRingingCall()
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Fallback decline / hang up using ANSWER_PHONE_CALLS ONLY when CallStyle decline/hangUp intent is unavailable.
     */
    @SuppressLint("MissingPermission")
    fun fallbackEndCall(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        if (!NovaPermissions.isAnswerCallsGranted(context)) return false
        return try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return false
            @Suppress("DEPRECATION")
            tm.endCall()
        } catch (_: Throwable) {
            false
        }
    }

    fun canUseFallbackAnswer(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && NovaPermissions.isAnswerCallsGranted(context)

    fun canUseFallbackEnd(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && NovaPermissions.isAnswerCallsGranted(context)
}
