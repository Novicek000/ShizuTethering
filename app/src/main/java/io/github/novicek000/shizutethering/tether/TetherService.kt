package io.github.novicek000.shizutethering.tether

import android.app.AlarmManager
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import io.github.novicek000.shizutethering.Notifications
import io.github.novicek000.shizutethering.R
import io.github.novicek000.shizutethering.app
import java.io.FileDescriptor
import java.io.PrintWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Lives while the tile is on: follows the cable, keeps the time limit, starts and stops tethering. */
class TetherService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val machine = TetherMachine(::perform)
    private val monitor by lazy { UsbMonitor(this, ::onUsbChanged) }
    private val alarms by lazy { getSystemService<AlarmManager>()!! }
    private val alarm = AlarmManager.OnAlarmListener { checkLimit() }

    /** Keeps privileged calls in the order the user asked for them. */
    private val commands = Mutex()
    private var settling: Job? = null
    private var limitJob: Job? = null
    private var disconnectedAt: Long? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        monitor.start()
        scope.launch {
            app.settings.flow.distinctUntilChangedBy { it.waitLimitMs }.collect { checkLimit() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        showNotification()
        // A null intent means Android restarted the service after killing the app.
        if (intent?.action == ACTION_OFF || (intent == null && !app.settings.armed)) {
            machine.turnOff()
        } else {
            hideNotification()
            machine.turnOn(UsbMonitor.current(this), now())
        }
        onStateChanged()
        return if (machine.state == TetherState.Off) START_NOT_STICKY else START_STICKY
    }

    override fun onDestroy() {
        monitor.stop()
        alarms.cancel(alarm)
        scope.cancel()
        _state.value = TetherState.Off
        super.onDestroy()
    }

    /**
     * Switching the USB function makes the port vanish for a moment, exactly like unplugging,
     * so a change only counts once it has lasted.
     */
    private fun onUsbChanged(usb: UsbStatus) {
        // The limit may have passed unnoticed while the phone was asleep.
        checkLimit()
        val changedAt = if (usb.connected) {
            disconnectedAt = null
            now()
        } else {
            disconnectedAt ?: now().also { disconnectedAt = it }
        }
        settling?.cancel()
        settling = scope.launch {
            when {
                usb.tethering -> Unit
                usb.connected -> delay(CONNECT_SETTLE_MS)
                else -> delay(DISCONNECT_SETTLE_MS)
            }
            machine.onUsb(usb, changedAt)
            onStateChanged()
        }
    }

    private fun perform(effect: TetherEffect) {
        when (effect) {
            TetherEffect.START -> start(delayMs = 0)
            TetherEffect.START_AFTER_DELAY -> start(delayMs = RETRY_DELAY_MS)
            TetherEffect.STOP -> stop()
            TetherEffect.REPORT_FAILURE -> stopSelf()
        }
    }

    private fun start(delayMs: Long) {
        scope.launch {
            delay(delayMs)
            val result = commands.withLock {
                if (machine.state !is TetherState.Starting) return@launch
                app.access.setTethering(true)
            }
            if (result?.answered == false) awaitTethering()
            machine.onStartResult(result?.success == true, retry = result != null)
            if (machine.state == TetherState.Off && result?.success != true) {
                reportFailure(
                    if (result == null) getString(R.string.error_no_access)
                    else getString(R.string.error_start, result.code),
                )
            }
            onStateChanged()
        }
    }

    /**
     * On some phones switching the USB function restarts adbd, which takes a Shizuku started
     * over adb down with it before it can answer. The USB port then tells whether it worked.
     */
    private suspend fun awaitTethering() {
        withTimeoutOrNull(ANSWER_LOST_WAIT_MS) {
            while (machine.state is TetherState.Starting) delay(POLL_MS)
        }
    }

    private fun stop() {
        scope.launch {
            commands.withLock {
                if (machine.state != TetherState.Off) return@launch
                val result = app.access.setTethering(false)
                if (result?.success != true) {
                    reportFailure(
                        getString(if (result == null) R.string.error_stop_no_access else R.string.error_stop),
                    )
                }
            }
            if (machine.state == TetherState.Off) stopSelf()
        }
    }

    private fun reportFailure(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        Notifications.tetherError(this, message)
    }

    private fun checkLimit() {
        if (machine.state == TetherState.Off) return
        machine.onTick(now(), app.settings.value.waitLimitMs)
        onStateChanged()
    }

    private fun onStateChanged() {
        val state = machine.state
        _state.value = state
        app.settings.armed = state != TetherState.Off
        alarms.cancel(alarm)
        limitJob?.cancel()
        val limit = app.settings.value.waitLimitMs
        if (state is TetherState.Waiting && limit != null) {
            // The coroutine is exact but stands still while the phone sleeps; the alarm is only
            // approximate, because exact ones need a permission, but it fires in sleep too.
            val deadline = state.since + limit
            limitJob = scope.launch {
                delay(deadline - now())
                checkLimit()
            }
            alarms.set(
                AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, "cable limit", alarm,
                Handler(Looper.getMainLooper()),
            )
        }
        if (state != TetherState.Off) showNotification()
    }

    private fun showNotification() {
        val type = if (Build.VERSION.SDK_INT >= 31) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        } else {
            0
        }
        val text = getString(machine.state.label)
        ServiceCompat.startForeground(
            this, Notifications.ID_TETHER, Notifications.tethering(this, text), type,
        )
    }

    /**
     * The tile already shows the state, but Android demands a notification from a service that
     * keeps running, and lets only the user or a privileged shell switch its channel off.
     * Done once, in case the user wants it back.
     */
    private fun hideNotification() {
        if (Notifications.isTetheringHidden(this)) app.settings.statusHidden = true
        if (app.settings.statusHidden) return
        scope.launch {
            // Before tethering starts, because switching USB may take Shizuku down.
            commands.withLock {
                app.access.blockChannel(
                    Notifications.CHANNEL_TETHER, getString(R.string.channel_tethering),
                )
            }
            if (Notifications.isTetheringHidden(this@TetherService)) app.settings.statusHidden = true
        }
    }

    /** For `dumpsys activity service`, which the device test reads. */
    override fun dump(fd: FileDescriptor?, writer: PrintWriter, args: Array<out String>?) {
        writer.println("state=" + getString(machine.state.label))
    }

    private fun now() = SystemClock.elapsedRealtime()

    companion object {
        private const val ACTION_OFF = "off"
        private const val CONNECT_SETTLE_MS = 1_500L
        private const val DISCONNECT_SETTLE_MS = 4_000L
        private const val RETRY_DELAY_MS = 3_000L
        private const val ANSWER_LOST_WAIT_MS = 10_000L
        private const val POLL_MS = 250L

        private val _state = MutableStateFlow<TetherState>(TetherState.Off)
        val state: StateFlow<TetherState> = _state.asStateFlow()

        fun offIntent(context: Context): Intent =
            Intent(context, TetherService::class.java).setAction(ACTION_OFF)

        /** False when Android refuses to start a service from the background. */
        fun setEnabled(context: Context, enabled: Boolean): Boolean {
            val intent =
                if (enabled) Intent(context, TetherService::class.java) else offIntent(context)
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: IllegalStateException) {
                if (Build.VERSION.SDK_INT >= 31 && e is ForegroundServiceStartNotAllowedException) {
                    false
                } else {
                    throw e
                }
            }
        }
    }
}

internal val TetherState.label: Int
    get() = when (this) {
        TetherState.Off -> R.string.tile_off
        is TetherState.Waiting -> R.string.tile_waiting
        is TetherState.Starting -> R.string.tile_starting
        is TetherState.On -> R.string.tile_on
    }
