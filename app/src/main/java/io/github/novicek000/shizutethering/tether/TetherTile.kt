package io.github.novicek000.shizutethering.tether

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.novicek000.shizutethering.R
import io.github.novicek000.shizutethering.app
import io.github.novicek000.shizutethering.ui.SettingsActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class TetherTile : TileService() {
    private var listening: Job? = null
    private var monitor: UsbMonitor? = null

    override fun onStartListening() {
        monitor = UsbMonitor(this) { refresh() }.also { it.start() }
        listening = app.scope.launch {
            combine(TetherService.state, app.settings.flow) { state, _ -> state }
                .collectLatest { showWhileListening(it) }
        }
    }

    /** Counts down every second, but only while the panel is open. */
    private suspend fun showWhileListening(state: TetherState) {
        refresh()
        val limit = app.settings.value.waitLimitMs
        if (state !is TetherState.Waiting || limit == null) return
        while (true) {
            val left = state.timeLeft(SystemClock.elapsedRealtime(), limit)
            if (left == 0L) return
            // Up to the moment the rounded value changes.
            delay((left - 1) % 1_000 + 1)
            refresh()
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        monitor?.stop()
        monitor = null
    }

    override fun onClick() {
        // Works on tethering switched on elsewhere too, such as in the system settings.
        if (shownState() != TetherState.Off) {
            TetherService.setEnabled(this, false)
            return
        }
        app.scope.launch {
            val ready = app.access.resolve().active != null
            if (!ready || !TetherService.setEnabled(this@TetherTile, true)) openSettings()
        }
    }

    private fun shownState(): TetherState {
        val state = TetherService.state.value
        return if (state == TetherState.Off && UsbMonitor.current(this).tethering) {
            TetherState.On(confirmed = true)
        } else {
            state
        }
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val state = shownState()
        tile.state = if (state == TetherState.Off) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.icon = Icon.createWithResource(this, R.drawable.ic_plug)
        tile.label = getString(R.string.tile_label)
        tile.subtitle = subtitle(state)
        tile.updateTile()
    }

    private fun subtitle(state: TetherState): String {
        if (state !is TetherState.Waiting) return getString(state.label)
        val limit = app.settings.value.waitLimitMs ?: return getString(R.string.tile_no_limit)
        val left = state.timeLeft(SystemClock.elapsedRealtime(), limit)
        return getString(R.string.tile_time_left, formatTimeLeft(left))
    }

    /** Asks for access there, then switches tethering on. */
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openSettings() {
        SettingsActivity.turnOnAfterAccess = true
        val intent = Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
