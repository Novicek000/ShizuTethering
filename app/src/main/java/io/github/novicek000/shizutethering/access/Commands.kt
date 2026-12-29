package io.github.novicek000.shizutethering.access

import android.os.Process
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

data class ExecResult(val exitCode: Int, val output: String) {
    val success get() = exitCode == 0
}

/** Something that runs commands with more rights than this app has. */
fun interface PrivilegedShell {
    suspend fun exec(command: String, stdin: File?, timeoutMs: Long): ExecResult
}

internal const val EXIT_TIMEOUT = 124

/** Runs [argv] to completion, feeding it [stdin] and collecting everything it prints. */
internal fun runProcess(argv: List<String>, stdin: InputStream?, timeoutMs: Long): ExecResult {
    val process = ProcessBuilder(argv).redirectErrorStream(true).start()
    val output = StringBuffer()
    val reader = thread {
        runCatching { process.inputStream.reader().forEachLine { output.append(it).append('\n') } }
    }
    val writer = thread {
        // The command may stop reading early; its exit code tells the story then.
        runCatching { process.outputStream.use { out -> stdin?.use { it.copyTo(out) } } }
    }
    if (!process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
        process.destroyForcibly()
        return ExecResult(EXIT_TIMEOUT, output.toString().trim())
    }
    reader.join(1_000)
    writer.join(1_000)
    return ExecResult(process.exitValue(), output.toString().trim())
}

/** Outcome of a tethering request: 0, a TetheringManager error code, or a negative local code. */
data class TetherResult(val code: Int, val detail: String) {
    val success get() = code == 0

    /** False when the command was cut off, so nobody knows how it went. */
    val answered get() = code != NO_RESULT

    companion object {
        const val NO_RESULT = -3

        fun parse(result: ExecResult): TetherResult {
            val code = result.output.lineSequence()
                .lastOrNull { it.startsWith(PrivilegedMain.RESULT_PREFIX) }
                ?.removePrefix(PrivilegedMain.RESULT_PREFIX)?.trim()?.toIntOrNull()
            return TetherResult(code ?: NO_RESULT, result.output)
        }
    }
}

internal object Commands {
    fun tether(apkPath: String, enable: Boolean) =
        privileged(apkPath, if (enable) "start" else "stop")

    fun blockChannel(apkPath: String, packageName: String, uid: Int, id: String, name: String) =
        privileged(apkPath, "block-channel $packageName $uid $id ${quote(name)}")

    private fun privileged(apkPath: String, arguments: String) =
        "CLASSPATH=${quote(apkPath)} /system/bin/app_process /system/bin " +
            "${PrivilegedMain::class.java.name} $arguments"

    /** The APK arrives on stdin, so neither shell nor root has to read this app's files. */
    fun install(sizeBytes: Long, userId: Int = Process.myUid() / 100_000) =
        "cat | pm install -r --user $userId -S $sizeBytes"

    fun quote(value: String) = "'" + value.replace("'", "'\\''") + "'"
}
