package io.github.novicek000.shizutethering.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.novicek000.shizutethering.AppSettings
import io.github.novicek000.shizutethering.Notifications
import io.github.novicek000.shizutethering.R
import io.github.novicek000.shizutethering.app
import java.util.concurrent.TimeUnit

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        when (val result = context.app.updater.checkAndInstall()) {
            UpdateResult.NetworkError -> return Result.retry()
            is UpdateResult.NoAccess -> Notifications.update(
                context,
                context.getString(R.string.update_available, result.version),
                context.getString(R.string.update_needs_access),
            )
            is UpdateResult.InstallFailed -> Notifications.update(
                context,
                context.getString(R.string.update_failed, result.version),
                result.reason,
            )
            // PackageReplacedReceiver announces a finished update; the rest shows in settings.
            else -> Unit
        }
        return Result.success()
    }

    companion object {
        private const val NAME = "update"

        /** [replace] applies a changed interval; otherwise the running schedule is kept. */
        fun schedule(context: Context, settings: AppSettings, replace: Boolean) {
            val work = WorkManager.getInstance(context)
            if (!settings.autoUpdate) {
                work.cancelUniqueWork(NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(
                settings.updateIntervalDays.toLong(), TimeUnit.DAYS,
            )
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
                )
                .build()
            val policy =
                if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP
            work.enqueueUniquePeriodicWork(NAME, policy, request)
        }
    }
}
