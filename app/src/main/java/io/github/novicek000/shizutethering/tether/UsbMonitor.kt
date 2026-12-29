package io.github.novicek000.shizutethering.tether

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat

/** UsbManager.ACTION_USB_STATE, a protected sticky broadcast that is missing from the SDK. */
private const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"

internal fun Intent?.toUsbStatus(): UsbStatus {
    // A plain charger never enumerates, so it does not count as connected.
    val connected = this?.getBooleanExtra("connected", false) ?: false
    val configured = this?.getBooleanExtra("configured", false) ?: false
    val function = this != null &&
        (getBooleanExtra("rndis", false) || getBooleanExtra("ncm", false))
    return UsbStatus(connected, tethering = connected && configured && function)
}

class UsbMonitor(private val context: Context, private val onChange: (UsbStatus) -> Unit) {
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onChange(intent.toUsbStatus())
    }

    fun start() {
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(ACTION_USB_STATE), ContextCompat.RECEIVER_EXPORTED,
        )
    }

    fun stop() = context.unregisterReceiver(receiver)

    companion object {
        fun current(context: Context): UsbStatus = ContextCompat.registerReceiver(
            context, null, IntentFilter(ACTION_USB_STATE), ContextCompat.RECEIVER_EXPORTED,
        ).toUsbStatus()
    }
}
