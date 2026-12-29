package io.github.novicek000.shizutethering.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.novicek000.shizutethering.BuildConfig
import io.github.novicek000.shizutethering.Notifications
import io.github.novicek000.shizutethering.R
import io.github.novicek000.shizutethering.app
import io.github.novicek000.shizutethering.tether.TetherService

/** First code to run in a new version: reports the update and picks tethering up again. */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val settings = context.app.settings
        if (settings.pendingUpdate == BuildConfig.VERSION_NAME) {
            Notifications.update(
                context,
                context.getString(R.string.updated_title),
                context.getString(R.string.updated_text, BuildConfig.VERSION_NAME),
            )
        }
        settings.pendingUpdate = null
        if (settings.armed) TetherService.setEnabled(context, true)
    }
}
