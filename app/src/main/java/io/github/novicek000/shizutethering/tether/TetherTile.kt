package io.github.novicek000.shizutethering.tether

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import io.github.novicek000.shizutethering.app
import io.github.novicek000.shizutethering.ui.SettingsActivity
import kotlinx.coroutines.launch

/** What Android binds to; [TileDisplay] outlives it and keeps the tile up to date. */
class TetherTile : TileService() {
    override fun onStartListening() {
        qsTile?.let(app.tile::show)
    }

    // Not called when Android only unbinds this service to make room for another app's tile.
    override fun onStopListening() = app.tile.hide()

    override fun onClick() {
        // Works on tethering switched on elsewhere too, such as in the system settings.
        if (app.tile.shownState() != TetherState.Off) {
            TetherService.setEnabled(this, false)
            return
        }
        app.scope.launch {
            val ready = app.access.resolve().active != null
            if (!ready || !TetherService.setEnabled(this@TetherTile, true)) openSettings()
        }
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
