package com.example.overlay

import android.companion.AssociationRequest
import android.companion.CompanionDeviceManager
import android.companion.WifiDeviceFilter
import android.content.Context
import android.content.IntentSender
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Optional "Companion device" link. Android only lets a notification listener change OTHER apps' notification
 * channels (used by "Hide system pop-ups") when the app has a companion association. The person picks any
 * Wi-Fi network in Android's own chooser. Nothing is read from or sent to that network.
 */
object CompanionAccess {
    /** Set by MainActivity: launches Android's chooser. Null when no Activity is available. */
    @Volatile var launchChooser: ((IntentSender) -> Unit)? = null

    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= 26

    @Suppress("DEPRECATION")
    fun isAssociated(context: Context): Boolean {
        if (!isSupported()) return false
        return try {
            val cdm = context.applicationContext.getSystemService(Context.COMPANION_DEVICE_SERVICE) as? CompanionDeviceManager
                ?: return false
            if (Build.VERSION.SDK_INT >= 33) cdm.myAssociations.isNotEmpty() else cdm.associations.isNotEmpty()
        } catch (_: Throwable) {
            false
        }
    }

    /** Opens Android's "Choose a device" list. [onResult] gets null on success of starting, or a short error. */
    @Suppress("DEPRECATION")
    fun startAssociation(context: Context, onResult: (String?) -> Unit) {
        if (!isSupported()) {
            onResult("Needs Android 8 or newer")
            return
        }
        try {
            val cdm = context.applicationContext.getSystemService(Context.COMPANION_DEVICE_SERVICE) as? CompanionDeviceManager
            if (cdm == null) {
                onResult("This phone has no companion device support")
                return
            }
            val request = AssociationRequest.Builder()
                .addDeviceFilter(WifiDeviceFilter.Builder().build())
                .setSingleDevice(false)
                .build()
            var launched = false
            val callback = object : CompanionDeviceManager.Callback() {
                override fun onDeviceFound(chooserLauncher: IntentSender) {
                    launch(chooserLauncher)
                }

                override fun onAssociationPending(intentSender: IntentSender) {
                    launch(intentSender)
                }

                private fun launch(sender: IntentSender) {
                    if (launched) return
                    launched = true
                    val l = launchChooser
                    if (l == null) onResult("Open the LUMA app first, then try again")
                    else {
                        try { l(sender); onResult(null) } catch (t: Throwable) { onResult(t.message ?: "Could not open the list") }
                    }
                }

                override fun onFailure(error: CharSequence?) {
                    onResult(error?.toString() ?: "Android could not find a Wi-Fi network. Turn Wi-Fi and Location on, then try again.")
                }
            }
            cdm.associate(request, callback, Handler(Looper.getMainLooper()))
        } catch (t: Throwable) {
            onResult(t.message ?: "Could not start")
        }
    }
}
