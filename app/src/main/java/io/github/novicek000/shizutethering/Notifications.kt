package io.github.novicek000.shizutethering

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.novicek000.shizutethering.tether.TetherService
import io.github.novicek000.shizutethering.ui.SettingsActivity

object Notifications {
    const val ID_TETHER = 1
    const val ID_TETHER_ERROR = 2
    const val ID_UPDATE = 3

    const val CHANNEL_TETHER = "tethering"
    private const val CHANNEL_ERRORS = "errors"
    private const val CHANNEL_UPDATES = "updates"

    fun createChannels(context: Context) {
        fun channel(id: String, importance: Int, @StringRes name: Int) =
            NotificationChannelCompat.Builder(id, importance).setName(context.getString(name)).build()

        NotificationManagerCompat.from(context).createNotificationChannelsCompat(
            listOf(
                channel(CHANNEL_TETHER, NotificationManagerCompat.IMPORTANCE_LOW, R.string.channel_tethering),
                channel(CHANNEL_ERRORS, NotificationManagerCompat.IMPORTANCE_DEFAULT, R.string.channel_errors),
                channel(CHANNEL_UPDATES, NotificationManagerCompat.IMPORTANCE_DEFAULT, R.string.channel_updates),
            ),
        )
    }

    fun isTetheringHidden(context: Context) = NotificationManagerCompat.from(context)
        .getNotificationChannelCompat(CHANNEL_TETHER)?.importance ==
        NotificationManagerCompat.IMPORTANCE_NONE

    /** Android insists on this one while the service runs; [TetherService] hides it. */
    fun tethering(context: Context, text: String): Notification {
        val stop = PendingIntent.getForegroundService(
            context, 0, TetherService.offIntent(context), PendingIntent.FLAG_IMMUTABLE,
        )
        return builder(context, CHANNEL_TETHER, context.getString(R.string.tile_label), text)
            .setOngoing(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, context.getString(R.string.turn_off), stop)
            .build()
    }

    fun tetherError(context: Context, text: String) = show(
        context,
        ID_TETHER_ERROR,
        builder(context, CHANNEL_ERRORS, context.getString(R.string.tether_failed_title), text),
    )

    fun update(context: Context, title: String, text: String) =
        show(context, ID_UPDATE, builder(context, CHANNEL_UPDATES, title, text))

    private fun builder(context: Context, channel: String, title: String, text: String) =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_plug)
            .setColor(ContextCompat.getColor(context, R.color.icon_background))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, 0, Intent(context, SettingsActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )

    private fun show(context: Context, id: Int, builder: NotificationCompat.Builder) {
        // Without the permission, which only exists since Android 13, there is nobody to tell.
        val allowed = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (allowed) NotificationManagerCompat.from(context).notify(id, builder.build())
    }
}
