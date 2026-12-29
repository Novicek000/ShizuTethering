package io.github.novicek000.shizutethering.access

import android.content.Context
import android.util.Log
import io.github.novicek000.shizutethering.AccessMode
import io.github.novicek000.shizutethering.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

enum class Backend { ROOT, SHIZUKU }

enum class RootStatus { NOT_FOUND, NOT_GRANTED, GRANTED }

enum class ShizukuStatus { NOT_INSTALLED, NOT_RUNNING, NOT_GRANTED, GRANTED }

data class AccessState(
    val mode: AccessMode = AccessMode.AUTO,
    val root: RootStatus = RootStatus.NOT_FOUND,
    val shizuku: ShizukuStatus = ShizukuStatus.NOT_INSTALLED,
) {
    /** What will be used right now; root wins when both work. */
    val active: Backend?
        get() = when {
            mode != AccessMode.SHIZUKU && root == RootStatus.GRANTED -> Backend.ROOT
            mode != AccessMode.ROOT && shizuku == ShizukuStatus.GRANTED -> Backend.SHIZUKU
            else -> null
        }
}

/** Finds out which privileged backend works and asks the user for it when none does. */
class Access(private val context: Context, private val settings: SettingsStore) {
    private val shizuku = ShizukuShell(context)

    private val _state = MutableStateFlow(snapshot())
    val state: StateFlow<AccessState> = _state.asStateFlow()

    init {
        Shizuku.addBinderReceivedListenerSticky { publish() }
        Shizuku.addBinderDeadListener { publish() }
    }

    fun publish() {
        _state.value = snapshot()
    }

    /** Like [state], but gives Shizuku a moment to connect to a freshly started process. */
    suspend fun resolve(): AccessState {
        publish()
        if (state.value.active == null && settings.value.mode != AccessMode.ROOT) {
            shizuku.awaitRunning(SHIZUKU_WAIT_MS)
            publish()
        }
        return state.value
    }

    /** May show the root manager's or Shizuku's own permission prompt. */
    suspend fun request(): AccessState {
        val current = resolve()
        if (current.active != null) return current
        if (current.mode != AccessMode.SHIZUKU && RootShell.isInstalled()) {
            settings.setRootGranted(RootShell.requestAccess())
            publish()
            if (state.value.active != null) return state.value
        }
        if (current.mode != AccessMode.ROOT && current.shizuku == ShizukuStatus.NOT_GRANTED) {
            shizuku.requestAccess()
            publish()
        }
        return state.value
    }

    /** The shell to use now, or null without access. Never shows a prompt. */
    suspend fun shell(): PrivilegedShell? = when (resolve().active) {
        Backend.ROOT -> RootShell
        Backend.SHIZUKU -> shizuku
        null -> null
    }

    suspend fun setTethering(enable: Boolean): TetherResult? {
        val shell = shell() ?: return null
        val command = Commands.tether(context.applicationInfo.sourceDir, enable)
        val result = TetherResult.parse(shell.exec(command, null, TETHER_TIMEOUT_MS))
        if (shell === RootShell && result.code == TetherResult.NO_RESULT) forgetRootIfRevoked()
        return result
    }

    /** Switches one of this app's own notification channels off. */
    suspend fun blockChannel(id: String, name: String) {
        val info = context.applicationInfo
        val command = Commands.blockChannel(info.sourceDir, info.packageName, info.uid, id, name)
        val result = shell()?.exec(command, null, BLOCK_TIMEOUT_MS) ?: return
        if (!result.success) Log.w("ShizuTethering", "Hiding the notification failed: ${result.output}")
    }

    /** Root was allowed once, but the command never ran: the user may have taken it back. */
    private suspend fun forgetRootIfRevoked() {
        settings.setRootGranted(RootShell.requestAccess())
        publish()
    }

    private fun snapshot() = AccessState(
        mode = settings.value.mode,
        root = when {
            // Checking for real would pop up a root manager toast every time.
            settings.value.rootGranted && RootShell.isInstalled() -> RootStatus.GRANTED
            RootShell.isInstalled() -> RootStatus.NOT_GRANTED
            else -> RootStatus.NOT_FOUND
        },
        shizuku = when {
            shizuku.isGranted() -> ShizukuStatus.GRANTED
            shizuku.isRunning() -> ShizukuStatus.NOT_GRANTED
            shizuku.isInstalled() -> ShizukuStatus.NOT_RUNNING
            else -> ShizukuStatus.NOT_INSTALLED
        },
    )

    private companion object {
        const val SHIZUKU_WAIT_MS = 3_000L
        const val TETHER_TIMEOUT_MS = 25_000L
        const val BLOCK_TIMEOUT_MS = 10_000L
    }
}
