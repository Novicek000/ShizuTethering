package io.github.novicek000.shizutethering.tether

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.os.SystemClock
import android.service.quicksettings.Tile
import io.github.novicek000.shizutethering.R
import io.github.novicek000.shizutethering.app
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Draws the tile while the panel is open.
 *
 * Android keeps only three tile services of other apps bound at a time. In a panel with more of
 * them it unbinds the one that updated last, so a countdown tied to the service would stop every
 * few seconds. The [Tile] itself keeps working without the service, so this holds on to it until
 * the panel closes. Being unbound also means not hearing about that, hence the screen-off check.
 */
class TileDisplay(private val context: Context, private val scope: CoroutineScope) {
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = hide()
    }
    private val monitor = UsbMonitor(context) { refresh() }
    private var tile: Tile? = null
    private var updates: Job? = null

    fun show(tile: Tile) {
        val visible = this.tile != null
        this.tile = tile
        if (visible) {
            refresh()
            return
        }
        monitor.start()
        context.registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        updates = scope.launch {
            combine(TetherService.state, context.app.settings.flow) { state, _ -> state }
                .collectLatest { follow(it) }
        }
    }

    fun hide() {
        if (tile == null) return
        tile = null
        updates?.cancel()
        monitor.stop()
        context.unregisterReceiver(screenOff)
    }

    fun shownState(): TetherState {
        val state = TetherService.state.value
        return if (state == TetherState.Off && UsbMonitor.current(context).tethering) {
            TetherState.On(confirmed = true)
        } else {
            state
        }
    }

    /** Counts down every second. */
    private suspend fun follow(state: TetherState) {
        refresh()
        val limit = context.app.settings.value.waitLimitMs
        if (state !is TetherState.Waiting || limit == null) return
        while (true) {
            val left = state.timeLeft(SystemClock.elapsedRealtime(), limit)
            if (left == 0L) return
            // Up to the moment the rounded value changes.
            delay((left - 1) % 1_000 + 1)
            refresh()
        }
    }

    private fun refresh() {
        val tile = tile ?: return
        val state = shownState()
        tile.state = if (state == TetherState.Off) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.icon = Icon.createWithResource(context, R.drawable.ic_plug)
        tile.label = context.getString(R.string.tile_label)
        tile.subtitle = subtitle(state)
        tile.updateTile()
    }

    private fun subtitle(state: TetherState): String {
        if (state !is TetherState.Waiting) return context.getString(state.label)
        val limit = context.app.settings.value.waitLimitMs
            ?: return context.getString(R.string.tile_no_limit)
        return formatTimeLeft(state.timeLeft(SystemClock.elapsedRealtime(), limit))
    }
}
