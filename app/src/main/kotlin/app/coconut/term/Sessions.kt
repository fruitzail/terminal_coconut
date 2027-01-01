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
import android.os.Build
import android.os.SystemClock
import app.coconut.Alerts
import app.coconut.core.Block
import app.coconut.core.Blocks
import app.coconut.core.Links
import app.coconut.shell.Coder
import app.coconut.shell.InstallState
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import app.coconut.shell.Linux
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView

/** What an agent in a tab is doing. */
enum class Mood { NONE, WORKING, WAITING, DONE }

class Tab(val id: Int, val title: String, val session: TerminalSession, /** To open it again after Android closed the app. */ val kind: String) {
    var running by mutableStateOf(true)
        internal set
    var folder by mutableStateOf<String?>(null)
        internal set
    /** The command that is running now. */
    var now by mutableStateOf<String?>(null)
        internal set
    var mood by mutableStateOf(Mood.NONE)
    /** Newest first. */
    val blocks = mutableStateListOf<Block>()
    /** The last command, if it failed and nobody has dealt with it yet. */
    var trouble by mutableStateOf<Block?>(null)
    internal var command = ""
    internal var began = 0L
    val coder get() = Coder.entries.find { it.program == now?.substringBefore(' ')?.substringAfterLast('/') }
    val name get() = coder?.label ?: now?.take(40) ?: title
}

/** Open terminals. They belong to the app, not the screen, so they survive the activity. */
class Sessions(private val context: Context, private val look: Look, private val alerts: () -> Alerts, private val onCountChanged: (Int) -> Unit) {
    val tabs = mutableStateListOf<Tab>()
    var current by mutableStateOf<Tab?>(null)
    private var last = 0

    /** The view currently on screen, which needs telling when output arrives. */
    var view: TerminalView? = null

    fun openLinux(linux: Linux, first: String? = null, title: String = linux.distro.label.substringBefore(' '), folder: String? = null, old: String? = null) {
        val c = linux.command()
        val env = buildMap {
            put("COCONUT_TAB", "${last + 1}")
            if (old != null) { File(linux.box, "old-${last + 1}").writeText(old); put("COCONUT_OLD", "/run/coconut/old-${last + 1}") }
        }
        val argv = c.interactive(first, folder ?: "/root", env)
        open(title, argv.first(), argv, c.environment + inherited().filter { it.startsWith("PATH=") }, linux.distro.id).folder = folder ?: "/root"
    }

    fun openAndroid() = open("Android", "/system/bin/sh", listOf("sh"), inherited(), "android")

    fun openRoot(su: String) = open("Root", su, listOf(su), inherited(), "root")

    fun close(tab: Tab) {
        val at = tabs.indexOf(tab)
        tabs.remove(tab)
        tab.session.finishIfRunning()
        if (current == tab) current = tabs.getOrNull(at.coerceAtMost(tabs.lastIndex))
        onCountChanged(tabs.size)
        save()
    }

    fun cycle(by: Int) { if (tabs.isNotEmpty()) current = tabs[Math.floorMod(tabs.indexOf(current) + by, tabs.size)] }

    fun recentOutput(max: Int = 2500): String =
        current?.session?.emulator?.screen?.transcriptText?.trim()?.takeLast(max).orEmpty()

    fun links(): List<String> = Links.find(current?.session?.emulator?.screen?.transcriptTextWithFullLinesJoined.orEmpty()).take(8)

    fun paste() = client.onPasteTextFromClipboard(current?.session)

    /** Puts text on the prompt. It never presses Enter. */
    fun type(text: String) { current?.session?.emulator?.paste(text) }

    private val saved = File(context.filesDir, "tabs.json")

    /** What the tabs say now, for when Android closes the app. */
    fun save() {
        val all = JSONArray()
        // Full-screen programs hide the text; what is under them is not reachable, so those come back empty.
        tabs.forEach { t -> all.put(JSONObject().put("kind", t.kind).put("title", t.title).put("folder", t.folder).put("text", t.session.emulator?.takeIf { !it.isAlternateBufferActive }?.screen?.transcriptText?.trimEnd()?.lines()?.takeLast(200)?.joinToString("\n").orEmpty())) }
        runCatching { File(saved.path + ".new").let { it.writeText(all.toString()); it.renameTo(saved) } }
    }

    /** After a new start. Only Linux tabs: the other two have no way to show what was there. */
    fun restore(linuxes: Collection<Linux>) {
        if (tabs.isNotEmpty() || !saved.exists()) return
        val all = runCatching { JSONArray(saved.readText()) }.getOrNull() ?: return
        saved.delete()
        for (i in 0 until all.length()) {
            val o = all.getJSONObject(i)
            val linux = linuxes.find { it.distro.id == o.optString("kind") && it.state == InstallState.Ready } ?: continue
            openLinux(linux, title = o.optString("title").substringBefore(" #"), folder = o.optString("folder").ifEmpty { null }, old = o.optString("text"))
        }
    }

    private fun open(title: String, path: String, argv: List<String>, env: List<String>, kind: String): Tab {
        val session = TerminalSession(path, context.filesDir.path, argv.toTypedArray(), env.toTypedArray(), 5000, client)
        val n = tabs.count { it.title.substringBefore(" #") == title }
        val tab = Tab(++last, if (n == 0) title else "$title #${n + 1}", session, kind)
        tabs.add(tab)
        current = tab
        onCountChanged(tabs.size)
        return tab
    }

    /** What the shell says about itself. See profile.sh and .zshrc. */
    private fun mark(tab: Tab, code: Int, text: String) {
        val emulator = tab.session.emulator ?: return
        when {
            code == 7 -> Blocks.folder(text)?.let { tab.folder = it }
            code == 633 && text.startsWith("E;") -> tab.command = Blocks.command(text.drop(2))
            code == 133 && text.startsWith("C") -> { tab.began = SystemClock.elapsedRealtime(); tab.now = tab.command.ifEmpty { "…" }; tab.trouble = null; tab.mood = Mood.NONE; emulator.startCapture() }
            code == 133 && text.startsWith("D") -> {
                val cut = emulator.isCaptureCut
                val raw = emulator.takeCapture() ?: return
                val block = Block(tab.command, raw, text.substringAfter(';', "0").toIntOrNull() ?: 0, SystemClock.elapsedRealtime() - tab.began, cut, System.currentTimeMillis())
                val name = tab.name
                tab.now = null; tab.command = ""; tab.mood = Mood.NONE
                if (block.command.isBlank()) return
                tab.blocks.add(0, block)
                if (tab.blocks.size > 50) tab.blocks.removeAt(50)
                tab.trouble = block.takeIf { it.failed && !it.drew }
                if (block.millis > 15_000) alerts().say(tab, if (block.failed) "Failed: $name" else "Finished: $name", "After ${Blocks.took(block.millis)}")
            }
            // 9;4 is a progress bar, not a message.
            code == 9 && !text.startsWith("4;") -> { if (tab.coder != null) tab.mood = Mood.WAITING; alerts().say(tab, tab.name, text.take(300)) }
            code == 777 && text.startsWith("notify;") -> text.split(';', limit = 3).let { alerts().say(tab, it.getOrElse(1) { "" }.take(100), it.getOrElse(2) { "" }.take(300)) }
        }
    }

    private fun inherited() = System.getenv().map { "${it.key}=${it.value}" }.filterNot { it.startsWith("TERM=") } +
        listOf("TERM=xterm-256color", "HOME=${context.filesDir.path}", "TMPDIR=${context.cacheDir.path}")

    private val client = object : TerminalSessionClient {
        override fun onTextChanged(s: TerminalSession) { if (view?.currentSession == s) view?.onScreenUpdated() }
        override fun onTitleChanged(s: TerminalSession) = Unit
        override fun onMark(s: TerminalSession, code: Int, text: String) { tabs.find { it.session == s }?.let { mark(it, code, text) } }
        override fun onSessionFinished(s: TerminalSession) {
            val tab = tabs.find { it.session == s } ?: return
            tab.running = false; tab.now = null
            // Signal 9 that nobody here sent is Android ending programs: say where to stop that.
            if (s.exitStatus == -9 && Build.VERSION.SDK_INT >= 31 && tab in tabs) "\r\nAndroid stopped it. Settings, Phone, Process limit.\r\n".toByteArray().let { s.emulator?.append(it, it.size); view?.onScreenUpdated() }
            // A clean exit closes the tab; a failure stays so its message can be read.
            if (s.exitStatus == 0) close(tab)
        }
        override fun onCopyTextToClipboard(s: TerminalSession, text: String?) { text?.let { clipboard.setPrimaryClip(ClipData.newPlainText("terminal", it.takeLast(100_000))) } }
        override fun onPasteTextFromClipboard(s: TerminalSession?) {
            val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString() ?: return
            (s ?: current?.session)?.emulator?.paste(text)
        }
        override fun onBell(s: TerminalSession) {
            // How most agents say they are waiting.
            tabs.find { it.session == s }?.let { if (it.coder != null) { it.mood = Mood.WAITING; alerts().say(it, "${it.name} needs you", "") } }
            view?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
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
