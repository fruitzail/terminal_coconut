package app.coconut.shell

import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

data class ExecResult(val exitCode: Int, val output: String)

object Exec {
    private const val MAX_BYTES = 64 * 1024

    /** Runs to completion or [timeoutSeconds]; output beyond 64 KB is drained and dropped so the child never blocks. */
    fun run(argv: List<String>, env: Map<String, String> = emptyMap(), timeoutSeconds: Int, onStart: (Process) -> Unit = {}): ExecResult {
        val process = ProcessBuilder(argv).redirectErrorStream(true).apply { environment().putAll(env) }.start()
        onStart(process)
        process.outputStream.close()
        val out = ByteArrayOutputStream()
        val reader = thread(name = "exec-output") {
            val buf = ByteArray(8192)
            runCatching {
                while (true) {
                    val n = process.inputStream.read(buf)
                    if (n < 0) break
                    synchronized(out) { if (out.size() < MAX_BYTES) out.write(buf, 0, minOf(n, MAX_BYTES - out.size())) }
                }
            }
        }
        val finished = process.waitFor(timeoutSeconds.toLong(), TimeUnit.SECONDS)
        if (!finished) process.destroyForcibly()
        // A background child can keep the pipe open after the command itself has exited.
        reader.join(1000)
        val text = synchronized(out) { out.toString("UTF-8") }.trimEnd()
        return if (finished) ExecResult(process.exitValue(), text) else ExecResult(124, "$text\n(stopped after $timeoutSeconds s)")
    }
}
