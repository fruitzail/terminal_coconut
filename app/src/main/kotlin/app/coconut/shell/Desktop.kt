package app.coconut.shell

import android.graphics.Bitmap
import android.net.LocalSocket
import android.net.LocalSocketAddress
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.coconut.core.LinuxCommand
import app.coconut.core.Screen
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

sealed interface DeskState {
    data object Starting : DeskState
    data object Running : DeskState
    /** [reason] is null if it was closed on purpose. */
    data class Ended(val reason: String?) : DeskState
}

/** One desktop, from starting it inside Linux to its picture and its keys. Lives as long as the app, not the page that shows it. */
class Desktop(val linux: Linux, val kind: Desk, size: Pair<Int, Int>, cache: File, private val onEnd: (Desktop) -> Unit) {
    var state by mutableStateOf<DeskState>(DeskState.Starting)
        private set
    /** Three take turns, so the one on the phone's screen is never being written to. */
    @Volatile var picture: Bitmap? = null
        private set
    private var turns = arrayOf<Bitmap>()
    @Volatile var onPicture: (() -> Unit)? = null
    @Volatile var onCopied: ((String) -> Unit)? = null
    @Volatile private var screen: Screen? = null
    @Volatile private var wanted = size
    @Volatile private var stopped = false
    private var process: Process? = null
    private val log = File(cache, "desktop.log")
    /** Writing can wait for the other side, so it never happens on the main thread. */
    private val sender = Executors.newSingleThreadExecutor { Thread(it, "desktop-out") }

    init { thread(name = "desktop") { live() } }

    private fun live() {
        var reason: String? = null
        val socket = LocalSocket()
        try {
            val file = File(linux.box, "screen")
            val c = linux.command()
            file.delete()
            val (w, h) = wanted
            val p = ProcessBuilder(c.run("exec ${LinuxCommand.SHARE}/bin/desktop ${kind.id} ${w}x$h 96")).redirectErrorStream(true).redirectOutput(log)
                .apply { c.environment.forEach { environment()[it.substringBefore('=')] = it.substringAfter('=') } }.start()
            process = p
            if (stopped) p.outputStream.close()
            // The file is there a moment before anyone listens.
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(90)
            while (true) {
                if (file.exists()) linux.openUp(file)
                if (file.exists() && runCatching { socket.connect(LocalSocketAddress(file.path, LocalSocketAddress.Namespace.FILESYSTEM)) }.isSuccess) break
                if (p.waitFor(150, TimeUnit.MILLISECONDS)) throw IOException("The desktop did not start")
                if (System.nanoTime() > until) throw IOException("The desktop took too long to start")
            }
            val s = Screen(socket.inputStream, socket.outputStream)
            screen = s
            wanted.let { (w, h) -> send { it.resize(w, h) } }
            var turn = 0
            while (true) {
                if (!s.next { onCopied?.invoke(it) }) continue
                if (turns.isEmpty() || turns[0].width != s.width || turns[0].height != s.height) turns = Array(3) { Bitmap.createBitmap(s.width, s.height, Bitmap.Config.ARGB_8888).apply { setHasAlpha(false) } }
                turn = (turn + 1) % 3
                turns[turn].copyPixelsFromBuffer(ByteBuffer.wrap(s.pixels))
                picture = turns[turn]
                if (state != DeskState.Running) state = DeskState.Running
                onPicture?.invoke()
            }
        } catch (e: Exception) {
            // Logging out of the desktop also ends here, and is not a fault.
            if (!stopped && screen == null) reason = listOfNotNull(e.message, lastWords()).joinToString("\n")
        } finally {
            runCatching { socket.close() }
            screen = null
            sender.shutdownNow()
            process?.let { p -> runCatching { p.outputStream.close() }; if (!p.waitFor(5, TimeUnit.SECONDS)) p.destroy() }
            state = DeskState.Ended(reason)
            onEnd(this)
        }
    }

    private fun lastWords() = runCatching { log.readLines().filter { it.isNotBlank() }.takeLast(4).joinToString("\n").take(400) }.getOrNull()?.ifEmpty { null }

    private fun send(what: (Screen) -> Unit) { try { sender.execute { screen?.let { runCatching { what(it) } } } } catch (_: RejectedExecutionException) { } }

    fun point(x: Float, y: Float, buttons: Int) = send { it.point(x.toInt(), y.toInt(), buttons) }
    fun key(symbol: Int, down: Boolean) = send { it.key(symbol, down) }
    fun resize(w: Int, h: Int) { wanted = w to h; send { it.resize(w, h) } }

    /** Types it, with [held] keys pressed around it. */
    fun type(text: String, held: List<Int> = emptyList()) = send { s -> held.forEach { s.key(it, true) }; s.type(text); held.asReversed().forEach { s.key(it, false) } }
    fun tap(symbol: Int, held: List<Int> = emptyList()) = send { s -> held.forEach { s.key(it, true) }; s.key(symbol, true); s.key(symbol, false); held.asReversed().forEach { s.key(it, false) } }

    /** Its programs end when their input does. */
    fun stop() { stopped = true; thread { runCatching { process?.outputStream?.close() } } }
}
