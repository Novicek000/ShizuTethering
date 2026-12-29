package io.github.novicek000.shizutethering.access

import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object RootShell : PrivilegedShell {
    private const val EXIT_NOT_FOUND = 127
    private const val PROMPT_TIMEOUT_MS = 60_000L

    private val searchPath = System.getenv("PATH").orEmpty().split(':') +
        listOf("/system/bin", "/system/xbin", "/sbin", "/su/bin", "/debug_ramdisk", "/vendor/bin")

    /** KernelSU and APatch hide su until the user allows the app in their manager. */
    fun isInstalled() = searchPath.any { it.isNotEmpty() && File(it, "su").exists() }

    /** Shows the root manager's prompt unless the user has already answered it. */
    suspend fun requestAccess(): Boolean {
        val result = exec("id -u", null, PROMPT_TIMEOUT_MS)
        return result.success && result.output.lines().last().trim() == "0"
    }

    override suspend fun exec(command: String, stdin: File?, timeoutMs: Long) =
        withContext(Dispatchers.IO) {
            try {
                runProcess(listOf("su", "-c", command), stdin?.inputStream(), timeoutMs)
            } catch (e: IOException) {
                ExecResult(EXIT_NOT_FOUND, e.message.orEmpty())
            }
        }
}
