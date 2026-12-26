package app.coconut.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.coconut.CoconutApp
import app.coconut.core.Agent
import app.coconut.core.Block
import app.coconut.core.Blocks
import app.coconut.core.LinuxCommand
import app.coconut.core.Server
import app.coconut.shell.DeskState
import app.coconut.term.Mood
import app.coconut.term.Tab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun rememberCopy(): (String) -> Unit {
    val context = LocalContext.current
    // Longer than this can't be handed to another app at all.
    return remember { { text -> context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Coconut", text.takeLast(200_000))) } }
}

@Composable
fun Mark(icon: ImageVector) = Badge { Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer) }

@Composable
fun Sheets(app: CoconutApp, over: Over, go: (Over) -> Unit, onPage: (Page) -> Unit, onAsk: (String) -> Unit) {
    if (over == Over.NONE) return
    val close = { go(Over.NONE) }
    // Changing from one sheet to another starts a new one, at its own height.
    androidx.compose.runtime.key(over) {
        Drawer(close, most = if (over == Over.LOOK) 0.62f else 0.86f) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp), Arrangement.spacedBy(20.dp)) {
                when (over) {
                    Over.TABS -> Tabs(app, close) { go(Over.LINUX) }
                    Over.MENU -> Menu(app, go, onPage)
                    Over.BLOCKS -> BlockList(app.sessions.current?.blocks.orEmpty(), app.canThink, { app.sessions.type(it); close() }) { onAsk(if (it.failed) why(it) else "Explain what this printed.\n\n${it.command}\n\n${Agent.clip(it.output)}") }
                    Over.CODERS -> { Title("Coding agents"); if (app.ready(app.distro)) CodersGroup { app.sessions.openLinux(app.linuxes.getValue(app.distro), it.command, folder = app.sessions.current?.takeIf { t -> t.kind == app.distro.id }?.folder); close() } else NoLinux() }
                    Over.SERVERS -> Servers(app, close)
                    Over.KEPT -> Kept(app)
                    Over.LINKS -> Links(app, close)
                    Over.LOOK -> LookPanel(app.look)
                    Over.LINUX -> { Title("Linux"); LinuxGroup(app.linuxes.mapValues { it.value.state }, { app.sessions.openLinux(app.linuxes.getValue(it)); close() }, app::install) }
                    Over.DESKTOPS -> { Title("Desktop"); if (app.installed.isEmpty()) NoLinux() else { Inside(app.installed, app.distro) { app.distro = it }; Desktops(app, close) } }
                    Over.TOOLS -> { Title("Ready-made sets"); if (app.installed.isEmpty()) NoLinux() else { Inside(app.installed, app.distro) { app.distro = it }; ToolsGroup(app.distro) { app.sessions.openLinux(app.linuxes.getValue(app.distro), it.command); close() } } }
                    Over.NONE -> Unit
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, Modifier.padding(start = 4.dp, top = 4.dp), style = MaterialTheme.typography.headlineSmall)

@Composable
private fun NoLinux() = Text("Install a Linux first: under Linux in the menu.", Modifier.padding(4.dp))

@Composable
private fun Tabs(app: CoconutApp, close: () -> Unit, onLinux: () -> Unit) {
    val s = app.sessions
    if (s.tabs.isNotEmpty()) TabList(s.tabs, s.current, { s.current = it; close() }, s::close)
    Group("New") {
        app.installed.forEach { d -> Line(d.label, if (app.linuxes.getValue(d).realRoot) "With the phone's real root" else null, { s.openLinux(app.linuxes.getValue(d)); close() }) }
        Line("Android shell", null, { s.openAndroid(); close() })
        app.shell.su?.let { su -> Line("Root shell", "Full control of the phone, no safety net", { s.openRoot(su); close() }) }
        Line("Install another Linux", "Kali, Arch, Ubuntu, Debian, Parrot", onLinux)
    }
}

@Composable
fun TabList(tabs: List<Tab>, current: Tab?, onOpen: (Tab) -> Unit, onClose: (Tab) -> Unit) = Group("Open") {
    tabs.forEach { t ->
        Line(t.name, listOfNotNull(when (t.mood) { Mood.WAITING -> "Needs you"; Mood.WORKING -> "Working"; Mood.DONE -> "Done"; Mood.NONE -> null }, t.folder?.let(::home) ?: t.title).joinToString(" · "), { onOpen(t) }, on = t == current,
            leading = { Box(Modifier.size(10.dp).background(when (t.mood) { Mood.WAITING -> MaterialTheme.colorScheme.primary; Mood.WORKING -> MaterialTheme.colorScheme.tertiary; else -> Color.Transparent }, CircleShape)) }) {
            IconButton({ onClose(t) }) { Icon(Icons.Default.Close, "Close ${t.name}") }
        }
    }
}

@Composable
private fun Menu(app: CoconutApp, go: (Over) -> Unit, onPage: (Page) -> Unit) {
    val tab = app.sessions.current
    val copy = rememberCopy()
    Group {
        if (tab != null) Line("Commands", "Copy, use again or ask about what ran here", { go(Over.BLOCKS) }, leading = { Mark(Glyphs.Blocks) })
        Line("Coding agents", "Claude Code, Codex, OpenCode, Antigravity", { go(Over.CODERS) }, leading = { Mark(Glyphs.Spark) })
        Line("Desktop", app.desktop?.takeIf { it.state == DeskState.Running }?.let { "${it.kind.label} is running" } ?: "XFCE, LXQt or i3, inside this app", { go(Over.DESKTOPS) }, leading = { Mark(Glyphs.Screen) })
        Line("Ready-made sets", "Security tools, Python, Node.js and more", { go(Over.TOOLS) }, leading = { Mark(Glyphs.Box) })
        Line("Linux", app.installed.joinToString { it.label }.ifEmpty { "None installed yet" }, { go(Over.LINUX) }, leading = { Mark(Glyphs.Prompt) })
        Line("Servers", "SSH and mosh", { go(Over.SERVERS) }, leading = { Mark(Glyphs.Server) })
        if (tab != null) Line("Checkpoints", "Go back to how a project was", { go(Over.KEPT) }, leading = { Mark(Glyphs.Clock) })
    }
    Group {
        if (tab != null) {
            Line("Links", null, { go(Over.LINKS) }, leading = { Mark(Glyphs.Link) })
            Line("Copy the whole screen", null, { copy(app.sessions.recentOutput(200_000)); go(Over.NONE) }, leading = { Mark(Glyphs.Blocks) })
            Line("Reset terminal", "If the text looks scrambled", { tab.session.reset(); go(Over.NONE) }, leading = { Mark(Icons.Default.Refresh) })
        }
        Line("Appearance", "${app.look.font.label}, ${app.look.palette.name}", { go(Over.LOOK) }, leading = { Mark(Glyphs.Look) })
        Line("Settings", null, { go(Over.NONE); onPage(Page.SETTINGS) }, leading = { Mark(Icons.Default.Settings) })
    }
}

@Composable
fun BlockList(blocks: List<Block>, canAsk: Boolean, onUse: (String) -> Unit, onAsk: (Block) -> Unit) {
    val copy = rememberCopy()
    var open by remember { mutableStateOf(blocks.firstOrNull()) }
    Title("Commands")
    if (blocks.isEmpty()) return Text("Nothing has run in this tab yet. Commands in the Android and root shells, and on servers, don't appear here.", Modifier.padding(4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Group {
        blocks.forEach { b ->
            Line(b.command.lines().first().take(200) + if ('\n' in b.command) " …" else "", listOfNotNull(if (b.failed) "Failed with code ${b.exit}" else null, Blocks.took(b.millis).ifEmpty { null }).joinToString(" · ").ifEmpty { null }, { open = if (open == b) null else b }, on = open == b, below = {
                if (open == b) Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
                    val text = b.output
                    val shown = if (b.drew) "This program drew on the whole screen, so there is no text to keep." else text.ifEmpty { "It printed nothing." }.takeLast(12_000)
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).heightIn(max = 260.dp).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(12.dp)) {
                        SelectionContainer { Text(shown, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp) }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        if (canAsk && text.isNotEmpty()) TextButton({ onAsk(b) }) { Text(if (b.failed) "Ask why" else "Explain") }
                        if (text.isNotEmpty()) TextButton({ copy(text) }) { Text("Copy output") }
                        TextButton({ onUse(b.command) }) { Text("Use again") }
                        TextButton({ copy(b.command) }) { Text("Copy command") }
                    }
                }
            })
        }
    }
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, type: KeyboardType = KeyboardType.Uri, secret: Boolean = false) = TextField(
    value, onChange, modifier.fillMaxWidth(), placeholder = { Text(hint) }, singleLine = true, shape = RoundedCornerShape(22.dp),
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = if (secret) KeyboardType.Password else type),
    visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent, focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
)

@Composable
private fun ColumnScope.Servers(app: CoconutApp, close: () -> Unit) {
    val copy = rememberCopy()
    val linux = app.linuxes.getValue(app.distro)
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var mosh by remember { mutableStateOf(false) }
    var tmux by remember { mutableStateOf(true) }
    var said by remember { mutableStateOf<String?>(null) }
    Title("Servers")
    if (!app.ready(app.distro)) return NoLinux()
    if (app.servers.isNotEmpty()) Group { app.servers.forEach { s ->
        Line(s.name, s.address + (if (s.port != 22) ":${s.port}" else "") + if (s.mosh) " · mosh" else "", { app.sessions.openLinux(linux, s.command, s.name); close() }, leading = { Mark(Glyphs.Server) }) { IconButton({ app.servers -= s }) { Icon(Icons.Default.Delete, "Remove ${s.name}") } }
    } }
    val new = Server.parse(address, name, mosh, tmux)
    Group("Add one", "The first time you sign in with the server's password. A key made on this phone is then added there and used from then on.") {
        Segment { Column(Modifier.padding(12.dp), Arrangement.spacedBy(8.dp)) { Field(address, { address = it }, "user@host, or user@host:2222"); Field(name, { name = it }, "Name, if you like", type = KeyboardType.Text) } }
        Toggle("mosh", "Survives changing networks and sleep. The server needs mosh too", mosh) { mosh = !mosh }
        Toggle("Keep the session", "Continues where you were, in tmux if the server has it", tmux) { tmux = !tmux }
        Line("Add", if (address.isNotBlank() && new == null) "That doesn't look like an address" else null, if (new == null) null else ({ app.servers = app.servers.filter { it.name != new.name } + new; address = ""; name = "" }))
    }
    Group { Line("Copy this phone's key", said ?: "To add to a server or GitHub by hand", {
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { linux.exec("cat ~/.ssh/id_ed25519.pub", 30) }.getOrNull() }
            said = if (r?.exitCode == 0) { copy(r.output.trim()); "Copied" } else "There is no key yet. It is made when you first connect."
        }
    }) }
}

@Composable
private fun Kept(app: CoconutApp) {
    val tab = app.sessions.current ?: return
    val linux = app.linuxes.entries.find { it.key.id == tab.kind }?.value
    val folder = tab.folder
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<List<String>>?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val tool = "${LinuxCommand.SHARE}/bin/checkpoint"
    suspend fun run(args: String): Boolean {
        busy = true
        val r = withContext(Dispatchers.IO) { runCatching { linux!!.exec("$tool $args", 120, folder!!) } }
        busy = false
        said = r.fold({ it.output.trim().lines().lastOrNull().orEmpty() }, { it.message }).takeIf { args != "list" || r.getOrNull()?.exitCode != 0 }
        return r.getOrNull()?.exitCode == 0
    }
    suspend fun load() {
        val r = withContext(Dispatchers.IO) { runCatching { linux!!.exec("$tool list", 60, folder!!) } }
        r.getOrNull()?.takeIf { it.exitCode == 0 }?.let { list = it.output.lines().map { l -> l.split('\t') }.filter { l -> l.size == 3 } } ?: run { said = r.getOrNull()?.output?.trim() ?: r.exceptionOrNull()?.message }
    }
    Title("Checkpoints")
    if (linux == null || folder == null) return Text("Checkpoints work inside Linux.", Modifier.padding(4.dp))
    LaunchedEffect(folder) { load() }
    Group(null, "The files of the git project in ${home(folder)}, kept before each message to Claude Code and whenever you ask. Your branch and what you staged stay as they are.") {
        Line("Keep it as it is now", said, if (list == null || busy) null else ({ scope.launch { if (run("save")) load() } }))
        list?.forEach { (n, at, what) -> Line(what, at) { if (!busy) TextButton({ scope.launch { if (run("back $n")) load() } }) { Text("Go back") } } }
    }
}

@Composable
private fun Links(app: CoconutApp, close: () -> Unit) {
    val links = remember { app.sessions.links() }
    Title("Links")
    if (links.isEmpty()) Text("There are no web links in this terminal.", Modifier.padding(4.dp))
    else Group { links.forEach { l -> Segment { Text(l, Modifier.fillMaxWidth().clickable { close(); app.openLink(l) }.padding(16.dp), color = MaterialTheme.colorScheme.primary, maxLines = 3, overflow = TextOverflow.Ellipsis) } } }
}
