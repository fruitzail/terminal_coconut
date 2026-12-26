package app.coconut.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.coconut.CoconutApp
import app.coconut.llm.Freedom
import app.coconut.llm.Hub
import app.coconut.llm.Maker
import app.coconut.llm.Model
import app.coconut.llm.Models
import app.coconut.llm.Remote
import app.coconut.llm.Repo
import app.coconut.shell.Access
import app.coconut.shell.Distro
import app.coconut.shell.InstallState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsPage(app: CoconutApp, onTerminal: () -> Unit) {
    var part by rememberSaveable { mutableStateOf("") }
    BackHandler(part.isNotEmpty()) { part = "" }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(16.dp), Arrangement.spacedBy(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (part.isEmpty()) onTerminal() else part = "" }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            LargeTitle(when (part) { "look" -> "Appearance"; "hub" -> "Find a model"; else -> "Settings" })
        }
        if (part == "look") { AppLook(app); LookPanel(app.look); return@Column }
        if (part == "hub") { HubSearch(app.models, { app.background { app.models.download(it) } }, { w -> Hub.search(w, app.models.billions) }, Hub::files); return@Column }
        Group {
            Line("Appearance", "${app.style.label}, ${app.look.font.label}, ${app.look.palette.name}", onClick = { part = "look" }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        MakerSection(app)
        ModelSection(app) { part = "hub" }
        FreedomSection(app)
        AccessSection(app)
        RootSection(app)
        PhoneSection(app)
        LinuxSection(app)
        Credits(app::openLink)
    }
}

@Composable
private fun AppLook(app: CoconutApp) = Group("App") {
    GlassLook.entries.forEach { l -> Choice(l.label, when (l) { GlassLook.MATERIAL -> "Solid and calm. The fastest"; GlassLook.CLEAR -> "Shows the most of what is behind"; GlassLook.TINTED -> "Easier to read over busy text" }, app.style == l) { app.style = l } }
    Segment {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(14.dp), Arrangement.spacedBy(12.dp)) {
            (SPACE_COLORS.indices + if (hasWallpaperColors) listOf(WALLPAPER) else emptyList()).forEach { i ->
                val name = SPACE_COLORS.getOrElse(i) { "Wallpaper" }
                Column(Modifier.clip(RoundedCornerShape(16.dp)).selectable(app.hue == i, role = Role.RadioButton) { app.hue = i }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(44.dp).border(if (app.hue == i) 3.dp else 0.dp, if (app.hue == i) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape).padding(5.dp).background(swatch(i), CircleShape))
                    Text(name, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** Who thinks: this phone, or a service with the user's own key. */
@Composable
private fun MakerSection(app: CoconutApp) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Group("Who answers", if (app.maker.isEmpty()) "Nothing you type leaves the phone." else "What you type, and what the AI's commands print, is sent to the service you chose. Keys stay on this phone, locked by its secure hardware.") {
        Choice("A model on this phone", app.models.selected?.let { f -> app.models.all().find { it.file == f }?.name } ?: "Choose one below", app.maker.isEmpty()) { app.maker = "" }
        Maker.entries.forEach { m ->
            val on = app.maker == m.name
            Line(m.label, if (on) app.makerModel else m.detail, { open = if (open == m.name) null else m.name }, on = on, below = {
                if (open == m.name) {
                    var key by remember { mutableStateOf("") }
                    var base by remember { mutableStateOf(app.makerBase) }
                    var models by remember { mutableStateOf<List<String>?>(null) }
                    var said by remember { mutableStateOf<String?>(null) }
                    var busy by remember { mutableStateOf(false) }
                    val has = app.safe.has(m.name)
                    fun tryIt() {
                        busy = true; said = null
                        val typed = key.trim(); val at = if (m == Maker.OWN) Remote.address(base) else m.base
                        scope.launch {
                            // Kept only once it has worked.
                            val r = withContext(Dispatchers.IO) { runCatching { Remote(m, at, "") { typed.ifEmpty { app.safe.secret(m.name) } }.models() } }
                            busy = false
                            r.onSuccess { if (typed.isNotEmpty()) app.safe.keep(m.name, typed); if (m == Maker.OWN) app.makerBase = at; key = ""; models = it; if (it.isEmpty()) said = "It has no models" }.onFailure { said = it.message ?: "No answer" }
                        }
                    }
                    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
                        if (m == Maker.OWN) Field(base, { base = it }, "Address")
                        Field(key, { key = it }, if (has) "A key is saved. Type to replace it" else if (m == Maker.OWN) "Key, if it needs one" else "Paste your key", secret = true)
                        said?.let { Text(it, Modifier.padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.error) }
                        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                            if (key.isNotBlank() || has || m == Maker.OWN) Button({ if (!busy) tryIt() }) { Text(if (busy) "Asking…" else "Choose a model") }
                            if (m.keys.isNotEmpty()) TextButton({ app.openLink(m.keys) }) { Text("Get a key") }
                            if (has) TextButton({ app.safe.keep(m.name, null); if (on) app.maker = ""; models = null; open = null }) { Text("Delete key") }
                        }
                        var filter by remember { mutableStateOf("") }
                        models?.let { all ->
                            if (all.size > 12) Field(filter, { filter = it }, "Search ${all.size} models", type = KeyboardType.Text)
                            all.filter { it.contains(filter.trim(), true) }.take(30).forEach { id -> Text(id, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { app.makerModel = id; app.maker = m.name; open = null }.padding(12.dp)) }
                        }
                    }
                }
            }) { if (on) Icon(Icons.Default.Check, "In use", tint = MaterialTheme.colorScheme.primary) }
        }
    }
}

@Composable
private fun FreedomSection(app: CoconutApp) = Group("What the AI may do", if (app.freedom == Freedom.FULL) "It can change and delete anything it reaches, and text it reads, such as a web page or a file from someone else, may mislead it. Small models make more mistakes." else null) {
    Freedom.entries.forEach { f -> Choice(f.label, f.detail, app.freedom == f) { app.freedom = f } }
    if (app.freedom == Freedom.FULL) Toggle("Stop before destructive commands", "Such as rm -r, dd and removing apps. It knows many of them, not all", app.careful) { app.careful = !app.careful }
    if (Distro.entries.all(app::ready)) Distro.entries.forEach { d -> Choice("Work in ${d.label}", null, app.distro == d) { app.distro = d } }
}

@Composable
private fun RootSection(app: CoconutApp) {
    if (!app.shell.rootAvailable) return
    val ready = Distro.entries.filter { app.linuxes.getValue(it).state.let { s -> s == InstallState.Ready || s is InstallState.Working } }
    if (ready.isEmpty()) return
    val scope = rememberCoroutineScope()
    var said by remember { mutableStateOf<String?>(null) }
    Group("Real root", said ?: "Linux runs with the phone's own root instead of proot: faster, and tools can use raw sockets. Monitor mode also needs a Wi-Fi chip and driver that allow it. Inside, root can damage the phone.") {
        ready.forEach { d ->
            val linux = app.linuxes.getValue(d)
            val working = (linux.state as? InstallState.Working)?.step
            Toggle(d.label, working ?: "Changing this closes its tabs", linux.realRoot) {
                if (working == null) scope.launch {
                    said = null
                    app.sessions.tabs.filter { it.kind == d.id }.forEach(app.sessions::close)
                    runCatching { linux.useRealRoot(!linux.realRoot) }.onFailure { said = it.message }
                }
            }
        }
    }
}

/** Searching Hugging Face for a model. */
@Composable
fun HubSearch(models: Models, onGet: (Model) -> Unit, search: (String) -> List<Repo>, files: (Repo) -> List<Model>) {
    var words by rememberSaveable { mutableStateOf("cybersecurity") }
    var found by remember { mutableStateOf<List<Repo>?>(null) }
    var open by remember { mutableStateOf<Repo?>(null) }
    var inside by remember { mutableStateOf<List<Model>?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(words) {
        if (words.isBlank()) return@LaunchedEffect
        delay(400)
        try { found = withContext(Dispatchers.IO) { search(words) }; said = null } catch (e: CancellationException) { throw e } catch (e: Exception) { said = e.message ?: "No connection" }
    }
    LaunchedEffect(open) {
        inside = null
        val r = open ?: return@LaunchedEffect
        try { inside = Hub.sorted(withContext(Dispatchers.IO) { files(r) }, models::fits) } catch (e: CancellationException) { throw e } catch (e: Exception) { said = e.message ?: "No connection" }
    }
    Field(words, { words = it }, "Search Hugging Face", type = KeyboardType.Text)
    Group(null, said ?: "Only what this phone has the memory for, most downloaded first. Anyone can publish a model there, and nobody has checked these. The first file in each is the one that suits this phone best.") {
        val all = found ?: return@Group
        if (all.isEmpty()) Line("Nothing found")
        all.forEach { r ->
            Line(r.name, "${r.by} · ${"%,d".format(r.downloads)} downloads", { open = if (open == r) null else r }, on = open == r, below = {
                if (open == r) Column(Modifier.padding(start = 16.dp, end = 8.dp, bottom = 8.dp)) {
                    val list = inside
                    if (list == null) Text("Looking…") else if (list.isEmpty()) Text("It has no file that works here on its own.")
                    list?.take(8)?.forEach { m ->
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text("${m.detail}, ${"%.1f".format(m.megabytes / 1000f)} GB" + if (models.fits(m)) "" else ". Too large for this phone's memory", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            val p = models.progress[m.file]
                            if (m.file in models.installed) Text("Here", Modifier.padding(14.dp)) else if (p != null) Text("${(p * 100).toInt()}%", Modifier.padding(14.dp)) else TextButton({ onGet(m) }) { Text("Get") }
                        }
                    }
                }
            })
        }
    }
}

@Composable
private fun Choice(title: String, detail: String?, on: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Line(title, detail, source = source, action = Modifier.selectable(on, source, LocalIndication.current, role = Role.RadioButton, onClick = onClick), on = on) { RadioButton(on, null) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModelSection(app: CoconutApp, onHub: () -> Unit) {
    val models = app.models
    val context = LocalContext.current
    val best = remember { models.recommended().file }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            app.background { models.import(uri, name ?: "model.gguf") }
        }
    }
    Group("Models on this phone", models.error ?: "Models are downloaded from Hugging Face once, then work offline.") {
        models.all().forEachIndexed { i, m ->
            val progress = models.progress[m.file]
            val detail = "${m.detail}, ${"%.1f".format(m.megabytes / 1000f)} GB" + if (m.file == best) ". Best for this phone" else if (!models.fits(m)) ". Too large for this phone's memory" else ""
            val source = remember(m.file) { MutableInteractionSource() }
            val on = models.selected == m.file
            if (m.file in models.installed) Line(m.name, detail, source = source, action = Modifier.selectable(on, source, LocalIndication.current, role = Role.RadioButton) { models.select(m.file); app.maker = "" }, on = on) {
                RadioButton(on, null)
                IconButton({ app.assistant.unload(); models.delete(m.file) }, enabled = !app.assistant.busy) { Icon(Icons.Default.Delete, "Delete ${m.name}") }
            } else Line(m.name, detail, below = { if (progress != null) LinearWavyProgressIndicator({ progress }, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) }) {
                if (progress == null) TextButton({ app.background { models.download(m) } }) { Text("Get") } else Text("${(progress * 100).toInt()}%", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Line("Find more on Hugging Face", "Thousands, many made for security", onClick = onHub)
        Line("Import a GGUF file", "From this phone's storage", onClick = { pick.launch(arrayOf("*/*")) })
    }
}

@Composable
private fun AccessSection(app: CoconutApp) {
    val shell = app.shell
    val hint = when {
        app.access == Access.SHIZUKU && !shell.shizukuRunning() -> "Shizuku is not running. Install and start the Shizuku app, then come back."
        app.access == Access.SHIZUKU && !shell.shizukuGranted() -> "Allow Coconut in the Shizuku prompt."
        else -> "How much of Android itself the AI's commands can reach."
    }
    Group("Phone access", hint) {
        Access.entries.filter { it != Access.ROOT || shell.rootAvailable }.forEachIndexed { i, a ->
            Choice(a.label, a.detail, app.access == a) { app.access = a; if (a == Access.SHIZUKU && !shell.shizukuGranted()) shell.requestShizuku() }
        }
    }
}

@Composable
private fun PhoneSection(app: CoconutApp) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val storage = remember(refresh) { context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED }
    val unrestricted = remember(refresh) { context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    val battery = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }
    Group("Phone") {
        Line("File access", if (storage) "Your files appear in /sdcard" else "Let terminals read and write your files") {
            if (!storage) TextButton({ ask.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)) }) { Text("Allow") }
        }
        Toggle("Keep working with screen off", "For long builds and agents. Uses more battery", app.stayAwake) { app.stayAwake = !app.stayAwake }
        if (Build.VERSION.SDK_INT >= 31) { ProcessLimit(app) }
        Line("Background use", if (unrestricted) "Terminals keep running in the background" else "Android may close terminals to save battery") {
            if (!unrestricted) TextButton({ battery.launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }) { Text("Change") }
        }
    }
}

/** Android 12+ kills an app's child processes beyond 32, which agents and builds reach easily. */
@Composable
private fun ProcessLimit(app: CoconutApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun lifted() = Settings.Global.getString(context.contentResolver, KEY) == "false"
    var off by remember { mutableStateOf(lifted()) }
    val access = when { app.shell.shizukuGranted() -> Access.SHIZUKU; app.shell.rootAvailable -> Access.ROOT; else -> null }
    val detail = when {
        off -> "Lifted. Restart the phone if you just changed it"
        access != null -> "Android stops apps that run many programs at once"
        else -> "In Developer options, turn on “Disable child process restrictions”"
    }
    Line("Process limit", detail) {
        if (!off) TextButton({
            if (access == null) runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            else scope.launch { withContext(Dispatchers.IO) { runCatching { app.shell.exec(access, "settings put global $KEY false", 15) {} } }; off = lifted() }
        }) { Text(if (access == null) "Open" else "Lift") }
    }
}

private const val KEY = "settings_enable_monitor_phantom_procs"

@Composable
private fun LinuxSection(app: CoconutApp) {
    var removing by remember { mutableStateOf<Distro?>(null) }
    val installed = Distro.entries.filter { app.linuxes.getValue(it).state == InstallState.Ready }
    if (installed.isNotEmpty()) Group("Linux storage") {
        installed.forEachIndexed { i, d ->
            Line(d.label, "Deletes its files and installed packages") { TextButton({ removing = d }) { Text("Remove", color = MaterialTheme.colorScheme.error) } }
        }
    }
    removing?.let { d ->
        AlertDialog(
            { removing = null },
            { TextButton({ removing = null; app.sessions.tabs.filter { it.kind == d.id }.forEach(app.sessions::close); app.background { app.linuxes.getValue(d).reset() } }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ removing = null }) { Text("Cancel") } },
            title = { Text("Remove ${d.label}?") },
            text = { Text("Everything inside it is deleted, including your files in /root. Files in /sdcard are not touched.") },
        )
    }
}
