package app.coconut.ui

import app.coconut.core.Dictation
import app.coconut.voice.Hears
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import app.coconut.CoconutApp
import app.coconut.core.Block
import app.coconut.core.Blocks
import app.coconut.shell.Coder
import app.coconut.shell.Desk
import app.coconut.shell.DeskState
import app.coconut.shell.Distro
import app.coconut.shell.InstallState
import app.coconut.shell.Tool
import app.coconut.term.Look
import app.coconut.term.Mood
import app.coconut.term.Sessions
import app.coconut.term.Tab
import com.termux.terminal.KeyHandler
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient

/** Ctrl and Alt from the on-screen row: they arm on tap and release after the next key. */
private class Modifiers {
    var ctrl by mutableStateOf(false)
    var alt by mutableStateOf(false)
    fun release() { ctrl = false; alt = false }
    val mask get() = (if (ctrl) KeyHandler.KEYMOD_CTRL else 0) or (if (alt) KeyHandler.KEYMOD_ALT else 0)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TerminalPage(app: CoconutApp, onOver: (Over) -> Unit, onPage: (Page) -> Unit, onAsk: (String) -> Unit) {
    val sessions = app.sessions
    val tab = sessions.current
    if (tab == null) return Box(Modifier.fillMaxSize()) { StartPage(app); Bar(null, 0, false, {}, onOver, onPage, Modifier.align(Alignment.BottomCenter)) }
    val look = app.look
    val background = hex(look.palette.background)
    val mods = remember { Modifiers() }
    val typing = WindowInsets.isImeVisible

    StatusBarFor(background)
    Column(Modifier.fillMaxSize().background(background).statusBarsPadding()) {
        TerminalSurface(sessions, look, mods, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp))
        // Everything below the text is its own row, so that nothing ever hides a line.
        val trouble = tab.trouble
        AnimatedVisibility(trouble != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            trouble?.let { Trouble(it, { tab.trouble = null }) { tab.trouble = null; if (app.canThink) onAsk(why(it)) else onPage(Page.SETTINGS) } }
        }
        val voice = app.listener
        // Typed without Enter: nothing runs until the user says so with the key.
        val speak = rememberMicrophone(voice, "Coconut") { voice.listen { heard, _ -> tab.session.write(Dictation.command(heard.first())) } }
        DisposableEffect(tab) { voice.unheard = null; onDispose { voice.stop() } }
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { voice.stop() }
        voice.unheard?.let { Pane(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), 24f) { Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); IconButton({ voice.unheard = null }) { Icon(Icons.Default.Close, "Dismiss", Modifier.size(18.dp)) } } } }
        if (voice.hears != Hears.NOTHING) Pane(Modifier.fillMaxWidth().then(if (typing) Modifier else Modifier.navigationBarsPadding()).padding(horizontal = 12.dp, vertical = 8.dp), 30f, MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)) {
                if (voice.saying.isNotEmpty()) Text(Dictation.command(voice.saying), Modifier.padding(horizontal = 8.dp, vertical = 6.dp), fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium, maxLines = 4)
                VoiceStrip({ voice.level }, { voice.beat }, voice.hears == Hears.WRITING, voice::stop, voice::finish, Modifier.fillMaxWidth())
            }
        }
        else if (look.extraKeys && typing) KeyRow(sessions, mods, hex(look.palette.foreground), hex(look.palette.cursor), speak)
        else Bar(tab, sessions.tabs.size, sessions.tabs.any { it != tab && it.mood == Mood.WAITING }, sessions::step, onOver, onPage, onSpeak = speak)
    }
}

fun why(b: Block) = "This command failed with code ${b.exit}. Say why in a sentence or two, then how to fix it.\n\n${b.command}\n\n${app.coconut.core.Agent.clip(b.output)}"

/** After a failure, what one usually does next. */
@Composable
private fun Trouble(b: Block, onClose: () -> Unit, onAsk: () -> Unit) = Pane(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), 24f, MaterialTheme.colorScheme.errorContainer) {
    val copy = rememberCopy()
    Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Failed with code ${b.exit}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        TextButton(onAsk) { Text("Ask why") }
        TextButton({ copy(b.output.ifEmpty { b.command }) }) { Text("Copy") }
        IconButton(onClose) { Icon(Icons.Default.Close, "Dismiss", Modifier.size(18.dp)) }
    }
}

/** The one bar: which tab this is, the AI and everything else. Swipe the name to go to the next tab. */
@Composable
fun Bar(tab: Tab?, count: Int, elsewhere: Boolean, onStep: (Int) -> Unit, onOver: (Over) -> Unit, onPage: (Page) -> Unit, modifier: Modifier = Modifier, onSpeak: (() -> Unit)? = null) = Box(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
    Pane(Modifier.fillMaxWidth(), 30f, MaterialTheme.colorScheme.surface, lift = if (tab == null) 3.dp else 0.dp, inner = if (MaterialTheme.colorScheme.sky) Modifier.tide(tab == null || tab.mood == Mood.WORKING) else Modifier) {
        Row(Modifier.height(60.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val step by rememberUpdatedState(onStep)
            var pull by remember { mutableFloatStateOf(0f) }
            Row(
                Modifier.weight(1f).height(48.dp).clip(CircleShape).clickable(onClickLabel = "Tabs") { onOver(Over.TABS) }
                    .pointerInput(Unit) { detectHorizontalDragGestures(onDragEnd = { if (pull < -60.dp.toPx()) step(1) else if (pull > 60.dp.toPx()) step(-1); pull = 0f }, onDragCancel = { pull = 0f }) { c, d -> c.consume(); pull += d } }
                    .padding(horizontal = 8.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Count(count, tab, elsewhere)
                Column(Modifier.offset { IntOffset((pull * 0.4f).toInt(), 0) }) {
                    Text(tab?.name ?: "New terminal", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val under = when (tab?.mood) { Mood.WAITING -> "Needs you"; Mood.WORKING -> "Working"; Mood.DONE -> "Done"; else -> tab?.folder?.let(::home) }
                    if (under != null) Text(under, style = MaterialTheme.typography.bodySmall, color = if (tab?.mood == Mood.WAITING) MaterialTheme.colorScheme.primary else LocalContentColor.current.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.StartEllipsis)
                }
            }
            if (onSpeak != null) IconButton(onSpeak) { Icon(Glyphs.Mic, "Speak a command") }
            IconButton({ onPage(Page.ASSISTANT) }) { Icon(Glyphs.Spark, "Assistant") }
            IconButton({ onOver(Over.MENU) }) { Icon(Icons.Default.Menu, "Menu") }
        }
    }
}

fun home(folder: String) = if (folder == "/root") "~" else if (folder.startsWith("/root/")) "~" + folder.drop(5) else folder

/** How many tabs there are. The ring turns while something in this one runs. */
@Composable
private fun Count(n: Int, tab: Tab?, elsewhere: Boolean) = Box(Modifier.size(36.dp).semantics { contentDescription = "$n tabs" + if (elsewhere) ". Another tab needs you" else "" }, Alignment.Center) {
    val waiting = tab?.mood == Mood.WAITING || elsewhere
    Box(Modifier.size(28.dp).clip(CircleShape).background(if (waiting) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)), Alignment.Center) {
        if (n == 0) Icon(Icons.Default.Add, null, Modifier.size(18.dp)) else Text("$n", color = if (waiting) MaterialTheme.colorScheme.onPrimary else LocalContentColor.current, style = MaterialTheme.typography.labelLarge)
    }
    if (tab != null && (tab.mood == Mood.WORKING || tab.now != null && tab.mood == Mood.NONE)) CircularProgressIndicator(Modifier.size(36.dp), strokeWidth = 2.dp)
}

@Composable
private fun StatusBarFor(background: Color) {
    val view = LocalView.current
    val window = (LocalContext.current as? android.app.Activity)?.window ?: return
    DisposableEffect(background) {
        val bars = WindowCompat.getInsetsController(window, view)
        val before = bars.isAppearanceLightStatusBars
        bars.isAppearanceLightStatusBars = background.luminance() > 0.5f
        onDispose { bars.isAppearanceLightStatusBars = before }
    }
}

@Composable
private fun TerminalSurface(sessions: Sessions, look: Look, mods: Modifiers, modifier: Modifier) {
    val session = sessions.current?.session ?: return
    val background = hex(look.palette.background).toArgb()
    val density = LocalContext.current.resources.displayMetrics.scaledDensity
    // Read here so a change recomposes and reaches update below.
    val typeface = look.fontVersion.let { look.typeface() }
    val palette = look.palette
    val cursor = look.cursor
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TerminalView(context, null).apply {
                isFocusable = true
                isFocusableInTouchMode = true
                setTextSize((look.size * density).toInt())
                setTerminalViewClient(ViewClient(this, look, mods, density))
                sessions.view = this
                requestFocus()
            }
        },
        onRelease = { if (sessions.view === it) sessions.view = null; it.setTerminalCursorBlinkerState(false, true) },
        update = { view ->
            view.attachSession(session)
            view.setBackgroundColor(background)
            view.setTextSize((look.size * density).toInt())
            view.setTypeface(typeface)
            view.keepScreenOn = look.keepAwake
            view.mEmulator?.let { if (palette.name.isNotEmpty()) it.mColors.reset(); if (cursor.ordinal >= 0) it.setCursorStyle() }
            view.setTerminalCursorBlinkerRate(if (look.blink) 600 else 0)
            view.setTerminalCursorBlinkerState(look.blink, true)
            view.onScreenUpdated()
        },
    )
}

private class ViewClient(private val view: TerminalView, private val look: Look, private val mods: Modifiers, private val density: Float) : TerminalViewClient {
    override fun onScale(scale: Float): Float {
        if (scale in 0.9f..1.1f) return scale
        look.chooseSize(look.size + if (scale > 1) 1 else -1)
        return 1f
    }
    override fun onSingleTapUp(e: MotionEvent) {
        view.requestFocus()
        view.context.getSystemService(InputMethodManager::class.java).showSoftInput(view, 0)
    }
    override fun shouldBackButtonBeMappedToEscape() = false
    override fun shouldEnforceCharBasedInput() = true
    override fun shouldUseCtrlSpaceWorkaround() = false
    override fun isTerminalViewSelected() = true
    override fun copyModeChanged(copyMode: Boolean) = Unit
    override fun onKeyDown(keyCode: Int, e: KeyEvent, session: TerminalSession) = false
    override fun onKeyUp(keyCode: Int, e: KeyEvent) = false
    override fun onLongPress(event: MotionEvent) = false
    override fun readControlKey() = mods.ctrl
    override fun readAltKey() = mods.alt
    override fun readShiftKey() = false
    override fun readFnKey() = false
    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession): Boolean { mods.release(); return false }
    override fun onEmulatorSet() {
        view.setTerminalCursorBlinkerRate(if (look.blink) 600 else 0)
        view.setTerminalCursorBlinkerState(look.blink, true)
    }
    override fun logError(tag: String?, message: String?) = Unit
    override fun logWarn(tag: String?, message: String?) = Unit
    override fun logInfo(tag: String?, message: String?) = Unit
    override fun logDebug(tag: String?, message: String?) = Unit
    override fun logVerbose(tag: String?, message: String?) = Unit
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit
    override fun logStackTrace(tag: String?, e: Exception?) = Unit
}

@Composable
private fun KeyRow(sessions: Sessions, mods: Modifiers, ink: Color, accent: Color, onSpeak: () -> Unit) {
    @Composable fun key(label: String, name: String = label, armed: Boolean = false, onClick: () -> Unit) = KeyCap(label, name, armed, ink, accent, onClick)
    fun code(k: Int) { sessions.view?.handleKeyCode(k, mods.mask); mods.release() }
    fun char(c: Char) { sessions.view?.inputCodePoint(TerminalView.KEY_EVENT_SOURCE_SOFT_KEYBOARD, c.code, mods.ctrl, mods.alt); mods.release() }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        key("esc", "Escape") { code(KeyEvent.KEYCODE_ESCAPE) }
        key("speak", "Speak a command") { onSpeak() }
        key("tab", "Tab") { code(KeyEvent.KEYCODE_TAB) }
        key("ctrl", "Control", mods.ctrl) { mods.ctrl = !mods.ctrl }
        key("alt", "Alt", mods.alt) { mods.alt = !mods.alt }
        key("↑", "Up") { code(KeyEvent.KEYCODE_DPAD_UP) }
        key("↓", "Down") { code(KeyEvent.KEYCODE_DPAD_DOWN) }
        key("←", "Left") { code(KeyEvent.KEYCODE_DPAD_LEFT) }
        key("→", "Right") { code(KeyEvent.KEYCODE_DPAD_RIGHT) }
        "/-|~".forEach { c -> key("$c") { char(c) } }
        key("^C", "Stop, Control C") { sessions.current?.session?.write("\u0003") }
        key("paste", "Paste") { sessions.paste() }
        key("home", "Home") { code(KeyEvent.KEYCODE_MOVE_HOME) }
        key("end", "End") { code(KeyEvent.KEYCODE_MOVE_END) }
        key("pgup", "Page up") { code(KeyEvent.KEYCODE_PAGE_UP) }
        key("pgdn", "Page down") { code(KeyEvent.KEYCODE_PAGE_DOWN) }
    }
}

@Composable
private fun StartPage(app: CoconutApp) = StartContent(
    states = Distro.entries.associateWith { app.linuxes.getValue(it).state },
    root = app.shell.rootAvailable,
    onOpen = { app.sessions.openLinux(app.linuxes.getValue(it)) },
    onInstall = app::install,
    onAndroid = app.sessions::openAndroid,
    onRoot = { app.shell.su?.let(app.sessions::openRoot) },
    onTool = { app.sessions.openLinux(app.linuxes.getValue(app.distro), it.command) },
    onCoder = { app.sessions.openLinux(app.linuxes.getValue(app.distro), it.command) },
    distro = app.distro,
    onDistro = { app.distro = it },
    desktops = { Desktops(app) {} },
)

@Composable
fun StartContent(states: Map<Distro, InstallState>, root: Boolean, onOpen: (Distro) -> Unit, onInstall: (Distro) -> Unit, onAndroid: () -> Unit, onRoot: () -> Unit, onTool: (Tool) -> Unit, onCoder: (Coder) -> Unit = {}, distro: Distro = Distro.KALI, onDistro: (Distro) -> Unit = {}, desktops: @Composable () -> Unit = {}) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp), Arrangement.spacedBy(24.dp),
) {
    LargeTitle("Terminal", Modifier.padding(top = 24.dp))
    LinuxGroup(states, onOpen, onInstall)
    val ready = states.filterValues { it == InstallState.Ready }.keys
    if (ready.isNotEmpty()) {
        Inside(ready, distro, onDistro)
        desktops()
        CodersGroup(onCoder)
        ToolsGroup(distro, onTool)
    }
    Group("This phone") {
        Line("Android shell", "The phone's own commands") { TextButton(onAndroid) { Text("Open") } }
        if (root) { Line("Root shell", "Full control, no safety net") { TextButton(onRoot) { Text("Open") } } }
    }
    Spacer(Modifier.navigationBarsPadding().height(72.dp))
}

/** Which Linux the things below are for. There is nothing to choose with only one. */
@Composable
fun Inside(ready: Collection<Distro>, distro: Distro, onDistro: (Distro) -> Unit) {
    if (ready.size > 1) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Work in", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Connected(Distro.entries.filter { it in ready }, distro, { it.label }, Modifier.horizontalScroll(rememberScrollState()), onSelect = onDistro)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LinuxGroup(states: Map<Distro, InstallState>, onOpen: (Distro) -> Unit, onInstall: (Distro) -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    val shown = Distro.entries.filter { it in states && (all || it.common || states[it] != InstallState.Missing) }
    Group("Linux", "Runs directly on your phone's processor, with no emulation and no root needed. Several can live side by side. Only test systems you have permission to test.") {
        shown.forEach { d ->
            val s = states.getValue(d)
            Line(d.label, when (s) { is InstallState.Working -> s.step; is InstallState.Failed -> s.reason; InstallState.Ready -> "Installed"; InstallState.Missing -> d.detail },
                leading = { Badge { Text(d.label.take(1), Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer) } },
                below = {
                    if (s is InstallState.Working) {
                        val bar = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                        if (s.progress == null) LinearWavyProgressIndicator(bar) else LinearWavyProgressIndicator({ s.progress }, bar)
                    }
                }) {
                when (s) {
                    InstallState.Ready -> Button({ onOpen(d) }) { Text("Open") }
                    InstallState.Missing -> TextButton({ onInstall(d) }) { Text("Install") }
                    is InstallState.Failed -> TextButton({ onInstall(d) }) { Text("Retry") }
                    is InstallState.Working -> s.progress?.let { Text("${(it * 100).toInt()}%", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        val more = states.keys - shown.toSet()
        if (more.isNotEmpty()) Line("More", more.joinToString { it.label }, { all = true })
    }
}

@Composable
fun Desktops(app: CoconutApp, onDone: () -> Unit) {
    val linux = app.linuxes.getValue(app.distro); val now = app.desktop?.takeIf { it.state !is DeskState.Ended }
    DesktopsGroup({ it.installed(linux) }, now?.takeIf { it.linux == linux }?.kind, { app.openDesktop(it); onDone() }, { app.installDesktop(it); onDone() }, app::closeDesktop)
}

@Composable
fun DesktopsGroup(installed: (Desk) -> Boolean, running: Desk?, onOpen: (Desk) -> Unit, onInstall: (Desk) -> Unit, onClose: () -> Unit) =
    Group("Desktop", "A whole Linux desktop inside this app, with no other app needed. Drawn by the processor, so it is not for games, and it has no sound. One runs at a time.") {
        Desk.entries.forEach { d ->
            Line(d.label, if (running == d) "Running" else d.detail) {
                if (running == d) TextButton(onClose) { Text("Close") }
                if (installed(d)) Button({ onOpen(d) }) { Text(if (running == d) "Show" else "Open") } else TextButton({ onInstall(d) }) { Text("Install") }
            }
        }
    }

@Composable
fun ToolsGroup(distro: Distro, onTool: (Tool) -> Unit) = Group("Ready-made sets", "From ${distro.label} itself, installed in a terminal so you can see every step. They take two to four times as much space as the download.") {
    Tool.of(distro).forEach { t -> Line(t.label, t.detail) { TextButton({ onTool(t) }) { Text("Set up") } } }
}

@Composable
fun CodersGroup(onCoder: (Coder) -> Unit) = Group("Coding agents", "Each comes from its own maker, needs an account or a key there, and is installed the first time.") {
    Coder.entries.forEach { c -> Line(c.label, c.detail) { TextButton({ onCoder(c) }) { Text("Open") } } }
}
