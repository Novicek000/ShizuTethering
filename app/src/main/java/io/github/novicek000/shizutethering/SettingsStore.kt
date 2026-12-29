package io.github.novicek000.shizutethering

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AccessMode { AUTO, ROOT, SHIZUKU }

data class AppSettings(
    val mode: AccessMode = AccessMode.AUTO,
    val waitMinutes: Int = 10,
    val noTimeLimit: Boolean = false,
    val autoUpdate: Boolean = true,
    val updateIntervalDays: Int = 7,
    val hasToken: Boolean = false,
    val lastCheckAt: Long = 0,
    val rootGranted: Boolean = false,
) {
    /** How long to keep going without a cable; null means until switched off. */
    val waitLimitMs: Long? get() = if (noTimeLimit) null else waitMinutes * 60_000L

    companion object {
        val WAIT_MINUTES = 1..60
        val INTERVAL_DAYS = 1..30
    }
}

class SettingsStore(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<AppSettings> = _flow.asStateFlow()
    val value: AppSettings get() = _flow.value

    fun setMode(mode: AccessMode) = update { putString(MODE, mode.name) }
    fun setWaitMinutes(minutes: Int) = update { putInt(WAIT_MINUTES, minutes) }
    fun setNoTimeLimit(enabled: Boolean) = update { putBoolean(NO_LIMIT, enabled) }
    fun setAutoUpdate(enabled: Boolean) = update { putBoolean(AUTO_UPDATE, enabled) }
    fun setUpdateIntervalDays(days: Int) = update { putInt(INTERVAL_DAYS, days) }
    fun setLastCheckAt(time: Long) = update { putLong(LAST_CHECK, time) }
    fun setRootGranted(granted: Boolean) = update { putBoolean(ROOT_GRANTED, granted) }

    /** Blank removes the token. */
    fun setToken(token: String) {
        val encrypted = token.trim().takeIf { it.isNotEmpty() }?.let(TokenCipher::encrypt)
        update { if (encrypted == null) remove(TOKEN) else putString(TOKEN, encrypted) }
    }

    /** Null when unset, or when the key that protects it is gone. */
    fun token(): String? = prefs.getString(TOKEN, null)?.let(TokenCipher::decrypt)

    /** The version being installed, so that the replaced app can say what happened. */
    var pendingUpdate: String?
        get() = prefs.getString(PENDING_UPDATE, null)
        // Written synchronously: installing kills this process.
        set(value) = prefs.edit(commit = true) { putString(PENDING_UPDATE, value) }

    /** Set once the notification of the running service was hidden, so that is done only once. */
    var statusHidden: Boolean
        get() = prefs.getBoolean(STATUS_HIDDEN, false)
        set(value) = prefs.edit { putBoolean(STATUS_HIDDEN, value) }

    /** Whether tethering was switched on during the current boot. */
    var armed: Boolean
        get() = prefs.getInt(ARMED_BOOT, NOT_ARMED) == bootCount()
        set(value) = prefs.edit { putInt(ARMED_BOOT, if (value) bootCount() else NOT_ARMED) }

    private fun bootCount() =
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    private fun update(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit(action = block)
        _flow.value = load()
    }

    private fun load(): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            mode = AccessMode.entries.firstOrNull { it.name == prefs.getString(MODE, null) }
                ?: defaults.mode,
            waitMinutes = prefs.getInt(WAIT_MINUTES, defaults.waitMinutes)
                .coerceIn(AppSettings.WAIT_MINUTES),
            noTimeLimit = prefs.getBoolean(NO_LIMIT, defaults.noTimeLimit),
            autoUpdate = prefs.getBoolean(AUTO_UPDATE, defaults.autoUpdate),
            updateIntervalDays = prefs.getInt(INTERVAL_DAYS, defaults.updateIntervalDays)
                .coerceIn(AppSettings.INTERVAL_DAYS),
            hasToken = prefs.contains(TOKEN),
            lastCheckAt = prefs.getLong(LAST_CHECK, 0),
            rootGranted = prefs.getBoolean(ROOT_GRANTED, false),
        )
    }

    private companion object {
        const val MODE = "mode"
        const val WAIT_MINUTES = "wait_minutes"
        const val NO_LIMIT = "no_time_limit"
        const val AUTO_UPDATE = "auto_update"
        const val INTERVAL_DAYS = "update_interval_days"
        const val TOKEN = "github_token"
        const val LAST_CHECK = "last_check_at"
        const val ROOT_GRANTED = "root_granted"
        const val PENDING_UPDATE = "pending_update"
        const val STATUS_HIDDEN = "status_hidden"
        const val ARMED_BOOT = "armed_boot"
        const val NOT_ARMED = -1
    }
}
