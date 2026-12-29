package io.github.novicek000.shizutethering.update

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import io.github.novicek000.shizutethering.BuildConfig
import io.github.novicek000.shizutethering.SettingsStore
import io.github.novicek000.shizutethering.access.Access
import io.github.novicek000.shizutethering.access.Commands
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONException

sealed interface UpdateResult {
    data object UpToDate : UpdateResult
    data class Installed(val version: String) : UpdateResult

    /** There is an update, but neither root nor Shizuku can install it now. */
    data class NoAccess(val version: String) : UpdateResult
    data object RateLimited : UpdateResult
    data object BadToken : UpdateResult
    data object NoRelease : UpdateResult
    data object NetworkError : UpdateResult
    data class InstallFailed(val version: String, val reason: String) : UpdateResult
}

sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    data class Installing(val version: String) : UpdateStatus
    data class Finished(val result: UpdateResult) : UpdateStatus

    val busy get() = this is Checking || this is Installing
}

class Updater(
    private val context: Context,
    private val settings: SettingsStore,
    private val access: Access,
) {
    private val lock = Mutex()
    private val _status = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val status: StateFlow<UpdateStatus> = _status.asStateFlow()

    /** Null when another check is already running. A successful install kills this process. */
    suspend fun checkAndInstall(): UpdateResult? {
        if (!lock.tryLock()) return null
        var result: UpdateResult = UpdateResult.NetworkError
        try {
            _status.value = UpdateStatus.Checking
            result = try {
                withContext(Dispatchers.IO) { run() }
            } catch (error: IOException) {
                Log.w("ShizuTethering", "Update check failed", error)
                UpdateResult.NetworkError
            } catch (_: JSONException) {
                UpdateResult.NoRelease
            }
            return result
        } finally {
            _status.value = UpdateStatus.Finished(result)
            lock.unlock()
        }
    }

    private suspend fun run(): UpdateResult {
        val release = when (val answer = fetchLatest()) {
            is Answer.Found -> answer.release
            is Answer.Failed -> return answer.result
        }
        settings.setLastCheckAt(System.currentTimeMillis())
        if (!isNewer(release.version, BuildConfig.VERSION_NAME)) return UpdateResult.UpToDate

        _status.value = UpdateStatus.Installing(release.version)
        val shell = access.shell() ?: return UpdateResult.NoAccess(release.version)
        val apk = File(context.cacheDir, "update.apk")
        try {
            download(release, apk)
            problemWith(apk)?.let { return UpdateResult.InstallFailed(release.version, it) }
            settings.pendingUpdate = release.version
            val outcome = shell.exec(Commands.install(apk.length()), apk, INSTALL_TIMEOUT_MS)
            if (outcome.success) return UpdateResult.Installed(release.version)
            settings.pendingUpdate = null
            return UpdateResult.InstallFailed(release.version, outcome.output.take(MAX_REASON))
        } finally {
            apk.delete()
        }
    }

    private sealed interface Answer {
        data class Found(val release: Release) : Answer
        data class Failed(val result: UpdateResult) : Answer
    }

    private fun fetchLatest(): Answer {
        val url = "https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest"
        val connection = open(url).apply {
            setRequestProperty("Accept", "application/vnd.github+json")
            // Only the API sees the token; the APK itself is a public download.
            settings.token()?.let { setRequestProperty("Authorization", "Bearer $it") }
        }
        try {
            return when (connection.responseCode) {
                200 -> Release.parse(connection.inputStream.bufferedReader().use { it.readText() })
                    ?.let(Answer::Found) ?: Answer.Failed(UpdateResult.NoRelease)
                401 -> Answer.Failed(UpdateResult.BadToken)
                403, 429 -> Answer.Failed(UpdateResult.RateLimited)
                404 -> Answer.Failed(UpdateResult.NoRelease)
                else -> Answer.Failed(UpdateResult.NetworkError)
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun download(release: Release, target: File) {
        val digest = MessageDigest.getInstance("SHA-256")
        val connection = open(release.apkUrl)
        try {
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            DigestInputStream(connection.inputStream, digest).use { input ->
                target.outputStream().use(input::copyTo)
            }
        } finally {
            connection.disconnect()
        }
        if (target.length() != release.apkSize) throw IOException("Incomplete download")
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (release.sha256 != null && !release.sha256.equals(actual, ignoreCase = true)) {
            throw IOException("Checksum mismatch")
        }
    }

    /**
     * Android refuses updates signed with another key anyway; this also makes sure that a release
     * can never install some different app silently.
     */
    @Suppress("DEPRECATION")
    private fun problemWith(apk: File): String? {
        val packages = context.packageManager
        val info = packages.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: return "Not a valid APK"
        if (info.packageName != context.packageName) return "Unexpected app ${info.packageName}"
        val expected = packages
            .getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            .signingInfo?.apkContentsSigners?.toSet()
        val actual = info.signingInfo?.apkContentsSigners?.toSet()
        return if (actual != null && actual != expected) "Signed with a different key" else null
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = NETWORK_TIMEOUT_MS
        readTimeout = NETWORK_TIMEOUT_MS
        setRequestProperty("User-Agent", "ShizuTethering/${BuildConfig.VERSION_NAME}")
    }

    private companion object {
        const val NETWORK_TIMEOUT_MS = 20_000
        const val INSTALL_TIMEOUT_MS = 120_000L
        const val MAX_REASON = 200
    }
}
