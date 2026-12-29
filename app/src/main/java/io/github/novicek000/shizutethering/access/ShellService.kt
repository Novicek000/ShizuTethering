package io.github.novicek000.shizutethering.access

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.annotation.Keep
import kotlin.system.exitProcess

/** Runs in a process that Shizuku starts as shell (or root) and executes commands there. */
class ShellService() : IShellService.Stub() {
    /** Shizuku 13 prefers this constructor. */
    @Keep
    constructor(@Suppress("UNUSED_PARAMETER") context: Context) : this()

    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(command: String, stdin: ParcelFileDescriptor?, timeoutMs: Long): String {
        val input = stdin?.let { ParcelFileDescriptor.AutoCloseInputStream(it) }
        val result = runProcess(listOf("sh", "-c", command), input, timeoutMs)
        return "${result.exitCode}\n${result.output}"
    }
}
