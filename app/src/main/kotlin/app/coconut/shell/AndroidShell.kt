package app.coconut.shell

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku
import java.io.File
import java.io.IOException

enum class Access(val label: String, val detail: String) {
    APP("App only", "Runs as this app, with normal Android limits"),
    SHIZUKU("Shizuku", "Runs with ADB rights: packages, settings, input"),
    ROOT("Root", "Runs as root on a rooted phone"),
}

/** Runs commands on Android itself at the access level the user picked. */
class AndroidShell(private val context: Context) {
    private var service: IPrivilegedShell? = null

    /** Root managers put it in different places, and not all of them are in the app's PATH. */
    val su: String? by lazy { (System.getenv("PATH").orEmpty().split(':') + listOf("/system/bin", "/system/xbin", "/sbin", "/debug_ramdisk", "/product/bin", "/su/bin", "/data/adb/ksu/bin", "/data/adb/ap/bin")).map { File(it, "su") }.firstOrNull { it.exists() }?.path }
    val rootAvailable get() = su != null

    fun shizukuRunning() = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun shizukuGranted() = shizukuRunning() && runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)

    fun requestShizuku() { runCatching { Shizuku.requestPermission(1) } }

    suspend fun exec(access: Access, command: String, timeoutSeconds: Int, onStart: (Process) -> Unit): ExecResult = when (access) {
        Access.APP -> Exec.run(listOf("/system/bin/sh", "-c", command), timeoutSeconds = timeoutSeconds, onStart = onStart)
        Access.ROOT -> Exec.run(listOf(su ?: "su", "-c", command), timeoutSeconds = timeoutSeconds, onStart = onStart)
        Access.SHIZUKU -> {
            val raw = connect().exec(command, timeoutSeconds)
            ExecResult(raw.substringBefore('\n').toInt(), raw.substringAfter('\n'))
        }
    }

    private suspend fun connect(): IPrivilegedShell {
        service?.takeIf { it.asBinder().pingBinder() }?.let { return it }
        if (!shizukuGranted()) throw IOException("Shizuku is not running or has not granted access. Open Settings to connect it.")
        val ready = CompletableDeferred<IPrivilegedShell>()
        val args = Shizuku.UserServiceArgs(ComponentName(context.packageName, PrivilegedShell::class.java.name))
            .daemon(false).processNameSuffix("shell").version(1)
        Shizuku.bindUserService(args, object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) { ready.complete(IPrivilegedShell.Stub.asInterface(binder)) }
            override fun onServiceDisconnected(name: ComponentName) { service = null }
        })
        return withTimeout(10_000) { ready.await() }.also { service = it }
    }
}
