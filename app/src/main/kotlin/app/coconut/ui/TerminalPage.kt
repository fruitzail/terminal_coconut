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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import android.content.res.Configuration
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalConfiguration
import kotlin.math.abs
import kotlin.math.roundToInt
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
internal class Modifiers {
    var ctrl by mutableStateOf(false)
    var alt by mutableStateOf(false)
    fun release() { ctrl = false; alt = false }
    val mask get() = (if (ctrl) KeyHandler.KEYMOD_CTRL else 0) or (if (alt) KeyHandler.KEYMOD_ALT else 0)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TerminalPage(app: CoconutApp, onOver: (Over) -> Unit, onPage: (Page) -> Unit, onAsk: (String) -> Unit) {
    val sessions = app.sessions
    val tab = sessions.current ?: return StartPage(app, onPage)
    val look = app.look
    val background = hex(look.palette.background)
    val ink = hex(look.palette.foreground)
    val mods = remember { Modifiers() }
    val typing = WindowInsets.isImeVisible
    val config = LocalConfiguration.current
    // A real keyboard has all these keys.
    val hardware = config.keyboard == Configuration.KEYBOARD_QWERTY && config.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO

    StatusBarFor(background)
    // Where the keyboard will end up, not where it is now: the programs inside are told their new size once, not on every frame.
    // A key pressed while a tab or button has the focus is still meant for the shell.
    fun toShell(e: KeyEvent) = app.sessions.view?.let { !it.isFocused && it.requestFocus() && it.dispatchKeyEvent(e) } == true
    Column(Modifier.fillMaxSize().onPreviewKeyEvent { toShell(it.nativeKeyEvent) }.background(background).statusBarsPadding().windowInsetsPadding(WindowInsets.imeAnimationTarget.union(WindowInsets.navigationBars))) {
        TabStrip(app, ink, onOver, onPage)
        TerminalSurface(app, mods, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp))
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
        voice.unheard?.let { Pane(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), 24f) { Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); IconButton({ voice.unheard = null }) { Icon(Glyphs.Close, "Dismiss", Modifier.size(18.dp)) } } } }
        if (voice.hears != Hears.NOTHING) Pane(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), 30f, MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)) {
                if (voice.saying.isNotEmpty()) Text(Dictation.command(voice.saying), Modifier.padding(horizontal = 8.dp, vertical = 6.dp), fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium, maxLines = 4)
                VoiceStrip({ voice.level }, { voice.beat }, voice.hears == Hears.WRITING, voice::stop, voice::finish, Modifier.fillMaxWidth())
            }
        }
        else if (look.extraKeys && (typing || !hardware)) Keys(sessions, mods, ink, hex(look.palette.cursor), config.orientation == Configuration.ORIENTATION_LANDSCAPE, typing, speak)
    }
}

fun why(b: Block) = "This command failed with code ${b.exit}. Say why in a sentence or two, then how to fix it.\n\n${b.command}\n\n${app.coconut.core.Agent.clip(b.output)}"

/** After a failure, what one usually does next. The buttons move to a second line before they are cut off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Trouble(b: Block, onClose: () -> Unit, onAsk: () -> Unit) = Pane(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), 24f, MaterialTheme.colorScheme.errorContainer) {
    val copy = rememberCopy()
    FlowRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), Arrangement.End) {
        Text("Failed with code ${b.exit}", Modifier.weight(1f).align(Alignment.CenterVertically), style = MaterialTheme.typography.bodyMedium)
        TextButton(onAsk) { Text("Ask why") }
        TextButton({ copy(b.output.ifEmpty { b.command }) }) { Text("Copy") }
        IconButton(onClose) { Icon(Glyphs.Close, "Dismiss", Modifier.size(18.dp)) }
    }
}

/** The open tabs, always in sight. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TabStrip(app: CoconutApp, ink: Color, onOver: (Over) -> Unit, onPage: (Page) -> Unit) = Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    val sessions = app.sessions
    val state = rememberLazyListState()
    val at = sessions.tabs.indexOf(sessions.current)
    LaunchedEffect(at, sessions.tabs.size) { if (at >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == at && it.offset >= 0 && it.offset + it.size <= state.layoutInfo.viewportEndOffset }) state.animateScrollToItem(at) }
    LazyRow(Modifier.weight(1f), state, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        itemsIndexed(sessions.tabs, key = { _, t -> t.id }) { _, t -> TabChip(t, t == sessions.current, ink, { if (t == sessions.current) onOver(Over.TABS) else sessions.current = t }) { sessions.close(t) } }
    }
    CompositionLocalProvider(LocalContentColor provides ink) {
        Box(Modifier.size(48.dp).clip(CircleShape).combinedClickable(onClickLabel = "New tab", onLongClickLabel = "Choose what to open", onLongClick = { onOver(Over.TABS) }) {
            val kind = sessions.current?.kind
            if (kind == "android") sessions.openAndroid() else if (app.ready(app.distro)) app.openShell(app.linuxes.keys.find { it.id == kind } ?: app.distro) else onOver(Over.TABS)
        }, Alignment.Center) { Icon(Glyphs.Plus, "New tab") }
        IconButton({ onPage(Page.ASSISTANT) }) { Icon(Glyphs.Spark, "Assistant") }
        IconButton({ onOver(Over.MENU) }) { Icon(Glyphs.Menu, "Menu") }
    }
}

@Composable
private fun TabChip(t: Tab, on: Boolean, ink: Color, onOpen: () -> Unit, onClose: () -> Unit) = Row(
    Modifier.height(40.dp).clip(CircleShape).background(ink.copy(alpha = if (on) 0.14f else 0f)).clickable(onClickLabel = if (on) "All tabs" else "Show", onClick = onOpen).padding(start = 12.dp, end = if (on) 0.dp else 12.dp),
    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    val waiting = t.mood == Mood.WAITING
    if (waiting || t.mood == Mood.WORKING) Box(Modifier.size(8.dp).semantics { contentDescription = if (waiting) "Needs you" else "Working" }.background(if (waiting) MaterialTheme.colorScheme.primary else ink, CircleShape))
    Text(t.name, Modifier.widthIn(max = 140.dp), color = ink.copy(alpha = if (on) 1f else 0.7f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (on) Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Close", onClick = onClose), Alignment.Center) { Icon(Glyphs.Close, "Close ${t.name}", Modifier.size(16.dp), tint = ink) }
}

fun home(folder: String) = if (folder == "/root") "~" else if (folder.startsWith("/root/")) "~" + folder.drop(5) else folder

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
private fun TerminalSurface(app: CoconutApp, mods: Modifiers, modifier: Modifier) {
    val sessions = app.sessions; val look = app.look
    val session = sessions.current?.session ?: return
    val background = hex(look.palette.background).toArgb()
    val density = LocalContext.current.resources.displayMetrics.scaledDensity
    // Read here so a change recomposes and reaches update below.
    val version = look.fontVersion
    val typeface = look.typeface()
    val size = (look.size * density).roundToInt()
    val palette = look.palette
    val cursor = look.cursor
    val blink = look.blink
    // What the view was last told. A new renderer or new colors on every recomposition cost time and undo what programs set.
    val told = remember { arrayOfNulls<Any>(4) }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TerminalView(context, null).apply {
                isFocusable = true
                isFocusableInTouchMode = true
                setTextSize(size)
                told[0] = size
                setTerminalViewClient(ViewClient(this, app, mods, density))
                sessions.view = this
            }
        },
        onRelease = { if (sessions.view === it) sessions.view = null; it.setTerminalCursorBlinkerState(false, true) },
        update = { view ->
            val other = view.attachSession(session)
            // Posted: a view that is not on the screen yet can't take the focus, and keys would go to the tabs.
            if (other) view.post(view::requestFocus)
            view.setBackgroundColor(background)
            if (told[0] != size) { view.setTextSize(size); told[0] = size }
            if (told[1] != typeface) { view.setTypeface(typeface); told[1] = typeface }
            view.keepScreenOn = look.keepAwake
            view.mEmulator?.let {
                if (other || told[2] != palette.name) { it.mColors.reset(); told[2] = palette.name }
                if (other || told[3] != cursor) { it.setCursorStyle(); told[3] = cursor }
            }
            view.setTerminalCursorBlinkerRate(if (blink) 600 else 0)
            view.setTerminalCursorBlinkerState(blink, true)
            view.onScreenUpdated()
        },
    )
}

private class ViewClient(private val view: TerminalView, private val app: CoconutApp, private val mods: Modifiers, private val density: Float) : TerminalViewClient {
    private val look get() = app.look
    private val sessions get() = app.sessions
    /** Follows the fingers to the pixel. [scale] is what has not yet become a change of size. */
    override fun onScale(scale: Float): Float {
        val next = (look.size * scale).coerceIn(Look.SIZES.first.toFloat(), Look.SIZES.last.toFloat())
        if (abs(next - look.size) * density < 1f) return scale
        look.chooseSize(next)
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
    /** A program that has ended says "press Enter": this is what Enter then does. */
    private fun dismiss() = sessions.current?.takeIf { !it.running }?.let(sessions::close) != null
    override fun onKeyDown(keyCode: Int, e: KeyEvent, session: TerminalSession): Boolean {
        if (keyCode == KeyEvent.KEYCODE_ENTER && dismiss()) return true
        if (!e.isCtrlPressed) return false
        when {
            keyCode == KeyEvent.KEYCODE_TAB -> sessions.cycle(if (e.isShiftPressed) -1 else 1)
            e.isShiftPressed && keyCode == KeyEvent.KEYCODE_V -> sessions.paste()
            e.isShiftPressed && keyCode == KeyEvent.KEYCODE_T -> app.openShell()
            e.isShiftPressed && keyCode == KeyEvent.KEYCODE_W -> sessions.current?.let(sessions::close)
            keyCode == KeyEvent.KEYCODE_PLUS || keyCode == KeyEvent.KEYCODE_EQUALS -> look.chooseSize(look.size + 1)
            keyCode == KeyEvent.KEYCODE_MINUS -> look.chooseSize(look.size - 1)
            else -> return false
        }
        return true
    }
    override fun onKeyUp(keyCode: Int, e: KeyEvent) = false
    override fun onLongPress(event: MotionEvent) = false
    override fun readControlKey() = mods.ctrl
    override fun readAltKey() = mods.alt
    override fun readShiftKey() = false
    override fun readFnKey() = false
    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession): Boolean { mods.release(); return (codePoint == 13 || codePoint == 10) && dismiss() }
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

/** Two rows that stay where they are, as on Termux, and the rest behind "more". Sideways it is one row, to leave room for text. */
@Composable
internal fun Keys(sessions: Sessions, mods: Modifiers, ink: Color, accent: Color, wide: Boolean, typing: Boolean, onSpeak: () -> Unit) {
    var more by rememberSaveable { mutableStateOf(false) }
    val host = LocalView.current
    @Composable fun key(label: String, modifier: Modifier, name: String = label, armed: Boolean = false, repeats: Boolean = false, onClick: () -> Unit) = KeyCap(label, name, armed, ink, accent, onClick, modifier, repeats)
    fun code(k: Int) { sessions.view?.handleKeyCode(k, mods.mask); mods.release() }
    fun char(c: Char) { sessions.view?.inputCodePoint(TerminalView.KEY_EVENT_SOURCE_SOFT_KEYBOARD, c.code, mods.ctrl, mods.alt); mods.release() }
    fun keyboard() { val v = sessions.view ?: return; val imm = v.context.getSystemService(InputMethodManager::class.java); v.requestFocus(); if (typing) imm.hideSoftInputFromWindow(host.windowToken, 0) else imm.showSoftInput(v, 0) }

    @Composable fun esc(m: Modifier) = key("esc", m, "Escape") { code(KeyEvent.KEYCODE_ESCAPE) }
    @Composable fun tab(m: Modifier) = key("tab", m, "Tab") { code(KeyEvent.KEYCODE_TAB) }
    @Composable fun ctrl(m: Modifier) = key("ctrl", m, "Control", mods.ctrl) { mods.ctrl = !mods.ctrl }
    @Composable fun alt(m: Modifier) = key("alt", m, "Alt", mods.alt) { mods.alt = !mods.alt }
    @Composable fun arrow(label: String, name: String, k: Int, m: Modifier) = key(label, m, name, repeats = true) { code(k) }
    @Composable fun extra(m: Modifier) = key("more", m, if (more) "Fewer keys" else "More keys", more) { more = !more }

    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), Arrangement.spacedBy(4.dp)) {
        if (more) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp)) {
            val m = Modifier.widthIn(min = 48.dp)
            key("^C", m, "Stop, Control C") { sessions.current?.session?.write("\u0003") }
            key("paste", m, "Paste") { sessions.paste() }
            if (wide) { key("/", m) { char('/') }; key("-", m) { char('-') } }
            "|~_*$&>\"'".forEach { c -> key("$c", m) { char(c) } }
            if (wide) { arrow("home", "Home", KeyEvent.KEYCODE_MOVE_HOME, m); arrow("end", "End", KeyEvent.KEYCODE_MOVE_END, m) }
            arrow("pgup", "Page up", KeyEvent.KEYCODE_PAGE_UP, m)
            arrow("pgdn", "Page down", KeyEvent.KEYCODE_PAGE_DOWN, m)
            key("speak", m, "Speak a command") { onSpeak() }
            if (wide) key("keyboard", m, "Show or hide the keyboard") { keyboard() }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
            val m = Modifier.weight(1f)
            if (wide) {
                esc(m); tab(m); ctrl(m); alt(m)
                arrow("←", "Left", KeyEvent.KEYCODE_DPAD_LEFT, m); arrow("↓", "Down", KeyEvent.KEYCODE_DPAD_DOWN, m); arrow("↑", "Up", KeyEvent.KEYCODE_DPAD_UP, m); arrow("→", "Right", KeyEvent.KEYCODE_DPAD_RIGHT, m)
                extra(m)
            } else {
                esc(m); key("/", m) { char('/') }; key("-", m) { char('-') }
                arrow("home", "Home", KeyEvent.KEYCODE_MOVE_HOME, m); arrow("↑", "Up", KeyEvent.KEYCODE_DPAD_UP, m); arrow("end", "End", KeyEvent.KEYCODE_MOVE_END, m)
                extra(m)
            }
        }
        if (!wide) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
            val m = Modifier.weight(1f)
            tab(m); ctrl(m); alt(m)
            arrow("←", "Left", KeyEvent.KEYCODE_DPAD_LEFT, m); arrow("↓", "Down", KeyEvent.KEYCODE_DPAD_DOWN, m); arrow("→", "Right", KeyEvent.KEYCODE_DPAD_RIGHT, m)
            key("⌨", m, "Show or hide the keyboard") { keyboard() }
        }
    }
}

/** With nothing open: one clear thing to do. Everything else about systems is on its own page. */
@Composable
private fun StartPage(app: CoconutApp, onPage: (Page) -> Unit) = StartContent(
    states = Distro.entries.associateWith { app.linuxes.getValue(it).state },
    distro = app.distro,
    onOpen = app::openShell,
    onInstall = app::install,
    onCancel = app::cancelInstall,
    onDiscard = { app.background { app.linuxes.getValue(it).reset() } },
    onAndroid = app.sessions::openAndroid,
    onSystems = { onPage(Page.SYSTEMS) },
    onSettings = { onPage(Page.SETTINGS) },
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StartContent(states: Map<Distro, InstallState>, distro: Distro, onOpen: (Distro) -> Unit, onInstall: (Distro) -> Unit, onCancel: (Distro) -> Unit, onDiscard: (Distro) -> Unit, onAndroid: () -> Unit, onSystems: () -> Unit, onSettings: () -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(24.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    val ready = states.filterValues { it == InstallState.Ready }.keys
    // What is being installed or went wrong comes first, then what can be opened, and on the first start Kali.
    val d = states.entries.firstOrNull { it.value is InstallState.Working }?.key
        ?: distro.takeIf { states[it] == InstallState.Ready } ?: ready.firstOrNull()
        ?: states.entries.firstOrNull { it.value is InstallState.Failed }?.key ?: distro
    val wide = Modifier.widthIn(max = 420.dp).fillMaxWidth()
    LargeTitle(d.label)
    when (val s = states[d] ?: InstallState.Missing) {
        is InstallState.Working -> {
            Text(s.step + s.progress?.let { " ${(it * 100).toInt()}%" }.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (s.progress == null) LinearWavyProgressIndicator(wide) else LinearWavyProgressIndicator({ s.progress }, wide)
            TextButton({ onCancel(d) }) { Text("Cancel") }
        }
        is InstallState.Failed -> {
            Text(s.reason, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error)
            Button({ onInstall(d) }, wide) { Text("Try again") }
            TextButton({ onDiscard(d) }) { Text("Delete what was downloaded") }
        }
        InstallState.Ready -> Button({ onOpen(d) }, wide) { Text("New terminal") }
        InstallState.Missing -> {
            Text(d.detail, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button({ onInstall(d) }, wide) { Text("Install") }
        }
    }
    TextButton(onSystems) { Text(if (ready.isEmpty()) "Another Linux" else "Systems") }
    TextButton(onAndroid) { Text("Android shell") }
    TextButton(onSettings) { Text("Settings") }
}
