package io.github.novicek000.shizutethering

import android.app.Application
import android.content.Context
import io.github.novicek000.shizutethering.access.Access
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

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        UpdateWorker.schedule(this, settings.value, replace = false)
    }
}

val Context.app: App get() = applicationContext as App
