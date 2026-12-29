package io.github.novicek000.shizutethering.tether

/** What the phone reports about its USB port. */
data class UsbStatus(val connected: Boolean, val tethering: Boolean)

sealed interface TetherState {
    data object Off : TetherState

    /** Switched on, but no cable since [since] (elapsed realtime). */
    data class Waiting(val since: Long) : TetherState {
        fun timeLeft(now: Long, limitMs: Long) = (since + limitMs - now).coerceAtLeast(0)
    }

    /** Cable present, asking the system to tether. */
    data class Starting(val attempt: Int) : TetherState

    /** [confirmed] once the USB port itself reported a tethering function. */
    data class On(val confirmed: Boolean) : TetherState
}

/** Minutes and seconds, rounded up so that 0:00 means over. */
fun formatTimeLeft(ms: Long): String {
    val seconds = (ms + 999) / 1_000
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

enum class TetherEffect { START, START_AFTER_DELAY, STOP, REPORT_FAILURE }

/**
 * The tile's rules, free of Android so they can be tested: with a cable tethering starts at once,
 * without one it waits, and only time spent without a cable counts towards the limit.
 */
class TetherMachine(private val emit: (TetherEffect) -> Unit) {
    var state: TetherState = TetherState.Off
        private set

    fun turnOn(usb: UsbStatus, now: Long) {
        if (state == TetherState.Off) follow(usb, now)
    }

    fun turnOff() {
        state = TetherState.Off
        emit(TetherEffect.STOP)
    }

    /** [usb] has settled; [since] is when it changed. */
    fun onUsb(usb: UsbStatus, since: Long) {
        when (val current = state) {
            TetherState.Off -> Unit
            is TetherState.Waiting -> if (usb.connected) follow(usb, since)
            is TetherState.Starting -> if (!usb.connected || usb.tethering) follow(usb, since)
            is TetherState.On -> when {
                !usb.connected -> follow(usb, since)
                usb.tethering -> state = TetherState.On(confirmed = true)
                // A quick replug resets USB. Without earlier confirmation this phone simply does
                // not report tethering, and starting again would loop forever.
                current.confirmed -> follow(usb, since)
            }
        }
    }

    fun onStartResult(success: Boolean, retry: Boolean = true) {
        val current = state as? TetherState.Starting ?: return
        when {
            success -> state = TetherState.On(confirmed = false)
            retry && current.attempt < MAX_ATTEMPTS -> {
                state = TetherState.Starting(current.attempt + 1)
                emit(TetherEffect.START_AFTER_DELAY)
            }
            else -> {
                state = TetherState.Off
                emit(TetherEffect.REPORT_FAILURE)
            }
        }
    }

    /** Switches off if the cable has been missing for [limitMs]. */
    fun onTick(now: Long, limitMs: Long?) {
        val waiting = state as? TetherState.Waiting ?: return
        if (limitMs != null && now - waiting.since >= limitMs) turnOff()
    }

    private fun follow(usb: UsbStatus, now: Long) {
        state = when {
            usb.tethering -> TetherState.On(confirmed = true)
            usb.connected -> TetherState.Starting(attempt = 1)
            else -> TetherState.Waiting(now)
        }
        if (state is TetherState.Starting) emit(TetherEffect.START)
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
