package io.github.novicek000.shizutethering

import io.github.novicek000.shizutethering.access.AccessState
import io.github.novicek000.shizutethering.access.Backend
import io.github.novicek000.shizutethering.access.Commands
import io.github.novicek000.shizutethering.access.EXIT_TIMEOUT
import io.github.novicek000.shizutethering.access.ExecResult
import io.github.novicek000.shizutethering.access.RootStatus
import io.github.novicek000.shizutethering.access.ShizukuStatus
import io.github.novicek000.shizutethering.access.TetherResult
import io.github.novicek000.shizutethering.access.runProcess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessTest {
    private val both = AccessState(AccessMode.AUTO, RootStatus.GRANTED, ShizukuStatus.GRANTED)

    @Test
    fun `root wins, then Shizuku`() {
        assertEquals(Backend.ROOT, both.active)
        assertEquals(Backend.SHIZUKU, both.copy(root = RootStatus.NOT_GRANTED).active)
        assertNull(both.copy(root = RootStatus.NOT_FOUND, shizuku = ShizukuStatus.NOT_RUNNING).active)
    }

    @Test
    fun `a chosen backend is never replaced by the other`() {
        assertEquals(Backend.SHIZUKU, both.copy(mode = AccessMode.SHIZUKU).active)
        assertNull(both.copy(mode = AccessMode.ROOT, root = RootStatus.NOT_GRANTED).active)
        assertNull(both.copy(mode = AccessMode.SHIZUKU, shizuku = ShizukuStatus.NOT_GRANTED).active)
    }

    @Test
    fun `reads the result line among other output`() {
        assertTrue(TetherResult.parse(ExecResult(0, "WARNING: linker\nRESULT 0")).success)
        assertEquals(3, TetherResult.parse(ExecResult(1, "RESULT 3\n")).code)
        assertEquals(TetherResult.NO_RESULT, TetherResult.parse(ExecResult(1, "Permission denied")).code)
    }

    @Test
    fun `quotes paths for the shell`() {
        val path = "/data/app/~~a b=='x'/base.apk"
        assertEquals(path, runProcess(listOf("sh", "-c", "printf %s ${Commands.quote(path)}"), null, 5_000).output)
    }

    @Test
    fun `passes stdin and exit codes through`() {
        val data = ByteArray(300_000) { 'a'.code.toByte() }
        val result = runProcess(listOf("sh", "-c", "wc -c; exit 7"), data.inputStream(), 10_000)
        assertEquals(ExecResult(7, "300000"), result.copy(output = result.output.trim()))
    }

    @Test
    fun `stops commands that hang`() {
        assertEquals(EXIT_TIMEOUT, runProcess(listOf("sleep", "30"), null, 200).exitCode)
    }
}
