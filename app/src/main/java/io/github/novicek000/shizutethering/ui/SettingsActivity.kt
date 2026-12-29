package io.github.novicek000.shizutethering.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.novicek000.shizutethering.AccessMode
import io.github.novicek000.shizutethering.BuildConfig
import io.github.novicek000.shizutethering.access.ShizukuShell
import io.github.novicek000.shizutethering.app
import io.github.novicek000.shizutethering.tether.TetherService
import io.github.novicek000.shizutethering.update.UpdateWorker
import kotlinx.coroutines.launch

class SettingsActivity : ComponentActivity(), SettingsActions {
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { continueTurnOn() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by app.settings.flow.collectAsStateWithLifecycle()
            val access by app.access.state.collectAsStateWithLifecycle()
            val update by app.updater.status.collectAsStateWithLifecycle()
            AppTheme { SettingsScreen(settings, access, update, BuildConfig.VERSION_NAME, this) }
        }
        val askForNotifications = savedInstanceState == null && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (askForNotifications) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            continueTurnOn()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        continueTurnOn()
    }

    override fun onResume() {
        super.onResume()
        // Root or Shizuku may have been set up while the user was away.
        app.scope.launch { app.access.resolve() }
    }

    /** The tile was tapped without access: ask for it, then do what the tap was for. */
    private fun continueTurnOn() {
        if (!turnOnAfterAccess) return
        turnOnAfterAccess = false
        app.scope.launch {
            if (app.access.request().active != null &&
                TetherService.setEnabled(this@SettingsActivity, true)
            ) {
                finish()
            }
        }
    }

    override fun requestAccess() {
        app.scope.launch { app.access.request() }
    }

    override fun openShizuku() {
        val intent = packageManager.getLaunchIntentForPackage(ShizukuShell.MANAGER_PACKAGE)
            ?: Intent(Intent.ACTION_VIEW, "https://shizuku.rikka.app/download/".toUri())
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // No browser: nothing useful to open.
        }
    }

    override fun setMode(mode: AccessMode) {
        app.settings.setMode(mode)
        app.access.publish()
        // Picking a backend by hand is a clear wish to use it, so ask for it right away.
        if (mode != AccessMode.AUTO) requestAccess()
    }

    override fun setWaitMinutes(minutes: Int) = app.settings.setWaitMinutes(minutes)

    override fun setNoTimeLimit(enabled: Boolean) = app.settings.setNoTimeLimit(enabled)

    override fun setAutoUpdate(enabled: Boolean) {
        app.settings.setAutoUpdate(enabled)
        UpdateWorker.schedule(this, app.settings.value, replace = true)
    }

    override fun setUpdateIntervalDays(days: Int) {
        app.settings.setUpdateIntervalDays(days)
        UpdateWorker.schedule(this, app.settings.value, replace = true)
    }

    override fun setToken(token: String) = app.settings.setToken(token)

    override fun checkForUpdate() {
        app.scope.launch { app.updater.checkAndInstall() }
    }

    companion object {
        /** In-process only, so that other apps cannot switch tethering on through an intent. */
        var turnOnAfterAccess = false
    }
}
