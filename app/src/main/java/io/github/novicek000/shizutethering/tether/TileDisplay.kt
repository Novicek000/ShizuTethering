package io.github.novicek000.shizutethering.tether

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.os.PowerManager
import android.os.SystemClock
import android.service.quicksettings.Tile
import androidx.core.content.getSystemService
import io.github.novicek000.shizutethering.R
import io.github.novicek000.shizutethering.app
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Draws the tile, also while its service is not bound.
 *
 * Android keeps only three tile services of other apps bound at a time and prefers those that
 * updated longest ago. In a panel with more of them, a tile that counts down is therefore soon
 * unbound, and may not be bound at all when the panel opens. The [Tile] keeps working without
 * the service, so this holds on to it for as long as tethering is switched on.
 */
class TileDisplay(private val context: Context, private val scope: CoroutineScope) {
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn.value = intent.action == Intent.ACTION_SCREEN_ON
        }
    }
    private val screenOn = MutableStateFlow(true)
    private val monitor = UsbMonitor(context) { refresh() }
    private var tile: Tile? = null
    private var updates: Job? = null

    /** What Android said last; it says nothing when it merely unbinds the service. */
    private var panelOpen = false

    fun onPanelOpened(tile: Tile) {
        panelOpen = true
        val following = this.tile != null
        this.tile = tile
        if (following) refresh() else follow()
    }

    fun onPanelClosed() {
        panelOpen = false
        if (TetherService.state.value == TetherState.Off) release()
    }

    private fun follow() {
        monitor.start()
        screenOn.value = context.getSystemService<PowerManager>()!!.isInteractive
        context.registerReceiver(
            screen,
            IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) },
        )
        updates = scope.launch {
            combine(TetherService.state, context.app.settings.flow, screenOn) { state, _, _ -> state }
                .collectLatest { state ->
                    refresh()
                    if (state is TetherState.Waiting) countDown(state)
                    if (state == TetherState.Off && !panelOpen) release()
                }
        }
    }

    private fun release() {
        if (tile == null) return
        tile = null
        updates?.cancel()
        monitor.stop()
        context.unregisterReceiver(screen)
    }

    fun shownState(): TetherState {
        val state = TetherService.state.value
        return if (state == TetherState.Off && UsbMonitor.current(context).tethering) {
            TetherState.On(confirmed = true)
        } else {
            state
        }
    }

    /** Every second, but not while nobody can see it. */
    private suspend fun countDown(state: TetherState.Waiting) {
        val limit = context.app.settings.value.waitLimitMs ?: return
        while (screenOn.value) {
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
