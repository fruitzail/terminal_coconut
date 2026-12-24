package app.coconut.ui

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import app.coconut.CoconutApp
import app.coconut.shell.Distro
import app.coconut.shell.InstallState
import app.coconut.shell.Tool
import app.coconut.term.Look
import app.coconut.term.Sessions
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

@Composable
fun TerminalPage(app: CoconutApp, onExplain: (String) -> Unit) {
    val sessions = app.sessions
    if (sessions.current == null) return StartPage(app)
    val look = app.look
    val background = hex(look.palette.background)
    val mods = remember { Modifiers() }
    var styling by remember { mutableStateOf(false) }

    StatusBarFor(background)
    Column(Modifier.fillMaxSize().background(background)) {
        TabStrip(app, hex(look.palette.foreground), onStyle = { styling = true }, onExplain = { onExplain(sessions.recentOutput()) })
        TerminalSurface(sessions, look, mods, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp))
        if (look.extraKeys) KeyRow(sessions, mods, hex(look.palette.foreground), hex(look.palette.cursor))
    }
    if (styling) LookSheet(look) { styling = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LookSheet(look: Look, onClose: () -> Unit) =
    // No scrim: the point is to watch the terminal change.
    ModalBottomSheet(onClose, scrimColor = Color.Transparent, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) { LookPanel(look) }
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
private fun TabStrip(app: CoconutApp, ink: Color, onStyle: () -> Unit, onExplain: () -> Unit) {
    val sessions = app.sessions
    var adding by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var links by remember { mutableStateOf<List<String>?>(null) }
    links?.let { found -> LinkDialog(found, { links = null }) { links = null; app.openLink(it) } }
    Row(Modifier.statusBarsPadding().fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            sessions.tabs.forEach { tab ->
                val on = tab == sessions.current
                Row(
                    Modifier.clip(CircleShape).background(if (on) ink.copy(alpha = 0.14f) else Color.Transparent).clickable { sessions.current = tab }.padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tab.title, color = ink.copy(alpha = if (on) 1f else 0.65f), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = if (on) 0.dp else 14.dp, top = 12.dp, bottom = 12.dp))
                    if (on) IconButton({ sessions.close(tab) }, Modifier.size(40.dp)) { Icon(Icons.Default.Close, "Close ${tab.title}", Modifier.size(16.dp), tint = ink.copy(alpha = 0.7f)) }
                }
            }
        }
        Box {
            IconButton({ adding = true }) { Icon(Icons.Default.Add, "New terminal", tint = ink) }
            DropdownMenu(adding, { adding = false }) {
                Distro.entries.filter(app::ready).forEach { d -> DropdownMenuItem({ Text(d.label) }, { adding = false; sessions.openLinux(app.linuxes.getValue(d)) }) }
                DropdownMenuItem({ Text("Android shell") }, { adding = false; sessions.openAndroid() })
                if (app.shell.rootAvailable) DropdownMenuItem({ Text("Root shell") }, { adding = false; sessions.openRoot() })
            }
        }
        Box {
            IconButton({ more = true }) { Icon(Icons.Default.MoreVert, "More", tint = ink) }
            DropdownMenu(more, { more = false }) {
                DropdownMenuItem({ Text("Appearance") }, { more = false; onStyle() })
                DropdownMenuItem({ Text("Open a link") }, { more = false; links = sessions.links() })
                DropdownMenuItem({ Text("Explain output") }, { more = false; onExplain() }, enabled = app.models.selected != null)
                DropdownMenuItem({ Text("Reset terminal") }, { more = false; sessions.current?.session?.reset() })
            }
        }
    }
}

@Composable
private fun LinkDialog(links: List<String>, onClose: () -> Unit, onOpen: (String) -> Unit) = AlertDialog(
    onClose, { TextButton(onClose) { Text("Close") } },
    title = { Text("Open a link") },
    text = {
        if (links.isEmpty()) Text("There are no web links in this terminal.")
        else Column(Modifier.verticalScroll(rememberScrollState())) { links.forEach { l -> Text(l, Modifier.fillMaxWidth().clickable { onOpen(l) }.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.primary, maxLines = 3, overflow = TextOverflow.Ellipsis) } }
    },
)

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
private fun KeyRow(sessions: Sessions, mods: Modifiers, ink: Color, accent: Color) {
    val host = LocalView.current
    @Composable fun key(label: String, name: String = label, armed: Boolean = false, onClick: () -> Unit) { val source = remember { MutableInteractionSource() }; Box(
        Modifier.clip(morph(source, 12.dp, 22.dp, armed)).background(if (armed) accent else ink.copy(alpha = 0.09f))
            .clickable(source, LocalIndication.current, onClickLabel = name) { host.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); onClick() }
            .widthIn(min = 44.dp).height(44.dp).padding(horizontal = 10.dp),
        Alignment.Center,
    ) { Text(label, color = if (armed) Color.Black else ink, fontSize = 14.sp, style = MaterialTheme.typography.labelLarge) } }
    fun code(k: Int) { sessions.view?.handleKeyCode(k, mods.mask); mods.release() }
    fun char(c: Char) { sessions.view?.inputCodePoint(TerminalView.KEY_EVENT_SOURCE_SOFT_KEYBOARD, c.code, mods.ctrl, mods.alt); mods.release() }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        key("esc", "Escape") { code(KeyEvent.KEYCODE_ESCAPE) }
        key("tab", "Tab") { code(KeyEvent.KEYCODE_TAB) }
        key("ctrl", "Control", mods.ctrl) { mods.ctrl = !mods.ctrl }
        key("alt", "Alt", mods.alt) { mods.alt = !mods.alt }
        key("↑", "Up") { code(KeyEvent.KEYCODE_DPAD_UP) }
        key("↓", "Down") { code(KeyEvent.KEYCODE_DPAD_DOWN) }
        key("←", "Left") { code(KeyEvent.KEYCODE_DPAD_LEFT) }
        key("→", "Right") { code(KeyEvent.KEYCODE_DPAD_RIGHT) }
        "/-|~".forEach { c -> key("$c") { char(c) } }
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
    onInstall = { d -> app.background { app.linuxes.getValue(d).install(); if (app.ready(d)) app.distro = d } },
    onAndroid = app.sessions::openAndroid,
    onRoot = app.sessions::openRoot,
    onTool = { app.sessions.openLinux(app.linuxes.getValue(app.distro), it.command) },
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StartContent(states: Map<Distro, InstallState>, root: Boolean, onOpen: (Distro) -> Unit, onInstall: (Distro) -> Unit, onAndroid: () -> Unit, onRoot: () -> Unit, onTool: (Tool) -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp), Arrangement.spacedBy(24.dp),
) {
    LargeTitle("Terminal", Modifier.padding(top = 24.dp))
    Group("Linux", "Runs directly on your phone's processor, with no emulation and no root needed. Kali tools that need raw sockets or Wi-Fi monitor mode still require a rooted phone. Only test systems you have permission to test.") {
        Distro.entries.forEachIndexed { i, d ->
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
    }
    if (states.values.any { it == InstallState.Ready }) ToolsGroup(onTool)
    Group("This phone") {
        Line("Android shell", "The phone's own commands") { TextButton(onAndroid) { Text("Open") } }
        if (root) { Line("Root shell", "Full control, no safety net") { TextButton(onRoot) { Text("Open") } } }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
fun ToolsGroup(onTool: (Tool) -> Unit) = Group("Developer tools", "Opens a terminal and runs the publisher's own installer, so you can see every step.") {
    Tool.entries.forEachIndexed { i, t ->
        Line(t.label, t.detail) { TextButton({ onTool(t) }) { Text("Set up") } }
    }
}
