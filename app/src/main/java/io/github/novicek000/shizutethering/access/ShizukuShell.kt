package io.github.novicek000.shizutethering.access

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import io.github.novicek000.shizutethering.BuildConfig
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

class ShizukuShell(private val context: Context) : PrivilegedShell {
    private val bindLock = Mutex()
    private var service: IShellService? = null

    fun isInstalled() = try {
        context.packageManager.getPackageInfo(MANAGER_PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun isRunning() = Shizuku.pingBinder()

    fun isGranted() = isRunning() && runCatching {
        !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    /** Shizuku hands its binder over shortly after this process starts, not immediately. */
    suspend fun awaitRunning(timeoutMs: Long): Boolean {
        if (isRunning()) return true
        if (!isInstalled()) return false
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { continuation ->
                val listener = object : Shizuku.OnBinderReceivedListener {
                    override fun onBinderReceived() {
                        Shizuku.removeBinderReceivedListener(this)
                        if (continuation.isActive) continuation.resume(true)
                    }
                }
                continuation.invokeOnCancellation { Shizuku.removeBinderReceivedListener(listener) }
                Shizuku.addBinderReceivedListenerSticky(listener)
            }
        } ?: false
    }

    suspend fun requestAccess(): Boolean = withContext(Dispatchers.Main) {
        when {
            isGranted() -> true
            !isRunning() || Shizuku.isPreV11() -> false
            else -> suspendCancellableCoroutine { continuation ->
                val listener = object : Shizuku.OnRequestPermissionResultListener {
                    override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                        if (requestCode != REQUEST_CODE) return
                        Shizuku.removeRequestPermissionResultListener(this)
                        if (continuation.isActive) {
                            continuation.resume(grantResult == PackageManager.PERMISSION_GRANTED)
                        }
                    }
                }
                continuation.invokeOnCancellation {
                    Shizuku.removeRequestPermissionResultListener(listener)
                }
                Shizuku.addRequestPermissionResultListener(listener)
                Shizuku.requestPermission(REQUEST_CODE)
            }
        }
    }

    override suspend fun exec(command: String, stdin: File?, timeoutMs: Long): ExecResult {
        val shell = connect() ?: return ExecResult(EXIT_UNAVAILABLE, "Shizuku did not respond")
        return withContext(Dispatchers.IO) {
            try {
                val input = stdin?.let {
                    ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY)
                }
                val reply = input.use { shell.exec(command, it, timeoutMs) }
                ExecResult(reply.substringBefore('\n').toInt(), reply.substringAfter('\n'))
            } catch (e: RemoteException) {
                service = null
                ExecResult(EXIT_UNAVAILABLE, e.toString())
            }
        }
    }

    private suspend fun connect(): IShellService? = bindLock.withLock {
        service?.takeIf { it.asBinder().pingBinder() }?.let { return it }
        if (!awaitRunning(BINDER_TIMEOUT_MS) || !isGranted()) return null
        val args = Shizuku.UserServiceArgs(ComponentName(context, ShellService::class.java))
            .daemon(false)
            .processNameSuffix("shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
        service = withTimeoutOrNull(BIND_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                val connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName, binder: IBinder?) {
                        if (continuation.isActive) {
                            continuation.resume(IShellService.Stub.asInterface(binder))
                        }
                    }

                    override fun onServiceDisconnected(name: ComponentName) {
                        service = null
                    }
                }
                Shizuku.bindUserService(args, connection)
            }
        }
        service
    }

    companion object {
        const val MANAGER_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE = 1
        private const val EXIT_UNAVAILABLE = 126
        private const val BINDER_TIMEOUT_MS = 3_000L
        private const val BIND_TIMEOUT_MS = 20_000L
    }
}
