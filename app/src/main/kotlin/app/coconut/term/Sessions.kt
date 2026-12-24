package app.coconut.term

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.coconut.core.Links
import app.coconut.shell.Linux
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView

class Tab(val title: String, val session: TerminalSession) {
    var running by mutableStateOf(true)
        internal set
}

/** Open terminals. They belong to the app, not the screen, so they survive the activity. */
class Sessions(private val context: Context, private val look: Look, private val onCountChanged: (Int) -> Unit) {
    val tabs = mutableStateListOf<Tab>()
    var current by mutableStateOf<Tab?>(null)

    /** The view currently on screen, which needs telling when output arrives. */
    var view: TerminalView? = null

    fun openLinux(linux: Linux, first: String? = null) {
        val c = linux.command()
        val argv = c.interactive(first)
        open(linux.distro.label.substringBefore(' '), argv.first(), argv, c.environment)
    }

    fun openAndroid() = open("Android", "/system/bin/sh", listOf("sh"), inherited())

    fun openRoot() = open("Root", "/system/bin/sh", listOf("sh", "-c", "exec su"), inherited())

    fun close(tab: Tab) {
        val at = tabs.indexOf(tab)
        tabs.remove(tab)
        tab.session.finishIfRunning()
        if (current == tab) current = tabs.getOrNull(at.coerceAtMost(tabs.lastIndex))
        onCountChanged(tabs.size)
    }

    fun recentOutput(max: Int = 2500): String =
        current?.session?.emulator?.screen?.transcriptText?.trim()?.takeLast(max).orEmpty()

    fun links(): List<String> = Links.find(current?.session?.emulator?.screen?.transcriptTextWithFullLinesJoined.orEmpty()).take(8)

    private fun open(title: String, path: String, argv: List<String>, env: List<String>) {
        val session = TerminalSession(path, context.filesDir.path, argv.toTypedArray(), env.toTypedArray(), 5000, client)
        val n = tabs.count { it.title.substringBefore(" #") == title }
        val tab = Tab(if (n == 0) title else "$title #${n + 1}", session)
        tabs.add(tab)
        current = tab
        onCountChanged(tabs.size)
    }

    private fun inherited() = System.getenv().map { "${it.key}=${it.value}" }.filterNot { it.startsWith("TERM=") } +
        listOf("TERM=xterm-256color", "HOME=${context.filesDir.path}", "TMPDIR=${context.cacheDir.path}")

    private val client = object : TerminalSessionClient {
        override fun onTextChanged(s: TerminalSession) { if (view?.currentSession == s) view?.onScreenUpdated() }
        override fun onTitleChanged(s: TerminalSession) = Unit
        override fun onSessionFinished(s: TerminalSession) {
            val tab = tabs.find { it.session == s } ?: return
            tab.running = false
            // A clean exit closes the tab; a failure stays so its message can be read.
            if (s.exitStatus == 0) close(tab)
        }
        override fun onCopyTextToClipboard(s: TerminalSession, text: String?) { clipboard.setPrimaryClip(ClipData.newPlainText("terminal", text)) }
        override fun onPasteTextFromClipboard(s: TerminalSession?) {
            val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString() ?: return
            (s ?: current?.session)?.emulator?.paste(text)
        }
        override fun onBell(s: TerminalSession) { view?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
        override fun onColorsChanged(s: TerminalSession) { view?.invalidate() }
        override fun onTerminalCursorStateChange(state: Boolean) = Unit
        override fun setTerminalShellPid(s: TerminalSession, pid: Int) = Unit
        override fun getTerminalCursorStyle(): Int = look.cursor.ordinal
        override fun logError(tag: String?, message: String?) { Log.e(tag, message.orEmpty()) }
        override fun logWarn(tag: String?, message: String?) { Log.w(tag, message.orEmpty()) }
        override fun logInfo(tag: String?, message: String?) = Unit
        override fun logDebug(tag: String?, message: String?) = Unit
        override fun logVerbose(tag: String?, message: String?) = Unit
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) { Log.e(tag, message, e) }
        override fun hasLogLevelDebug() = false
        override fun hasLogLevelVerbose() = false
        override fun logStackTrace(tag: String?, e: Exception?) { Log.e(tag, "", e) }
    }
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
}
