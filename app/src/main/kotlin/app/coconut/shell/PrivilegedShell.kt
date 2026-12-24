package app.coconut.shell

import kotlin.system.exitProcess

/** Runs inside a process Shizuku starts with ADB (or root) identity. */
class PrivilegedShell : IPrivilegedShell.Stub() {
    override fun exec(command: String, timeoutSeconds: Int): String {
        val r = Exec.run(listOf("/system/bin/sh", "-c", command), timeoutSeconds = timeoutSeconds)
        return "${r.exitCode}\n${r.output}"
    }

    override fun destroy() = exitProcess(0)
}
