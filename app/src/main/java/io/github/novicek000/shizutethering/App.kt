package io.github.novicek000.shizutethering

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import androidx.core.content.getSystemService
import io.github.novicek000.shizutethering.access.Access
import io.github.novicek000.shizutethering.tether.TetherService
import io.github.novicek000.shizutethering.tether.TileDisplay
import io.github.novicek000.shizutethering.update.UpdateWorker
import io.github.novicek000.shizutethering.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class App : Application() {
    /** For work that has to outlive the screen or tile that started it. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings by lazy { SettingsStore(this) }
    val access by lazy { Access(this, settings) }
    val updater by lazy { Updater(this, settings, access) }
    val tile by lazy { TileDisplay(this, scope) }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        UpdateWorker.schedule(this, settings.value, replace = false)
        // Android usually restarts a killed service, but may drop it when the app was not used
        // lately. If it does not allow this either, the tile simply shows that it is off.
        if (settings.armed && !wasForceStopped()) TetherService.setEnabled(this, true)
    }

    private fun wasForceStopped() = getSystemService<ActivityManager>()!!
        .getHistoricalProcessExitReasons(null, 0, 1)
        .firstOrNull()?.reason == ApplicationExitInfo.REASON_USER_REQUESTED
}

val Context.app: App get() = applicationContext as App
