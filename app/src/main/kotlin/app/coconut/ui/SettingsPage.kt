package app.coconut.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.coconut.CoconutApp
import app.coconut.shell.Access
import app.coconut.shell.Distro
import app.coconut.shell.InstallState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsPage(app: CoconutApp, onTerminal: () -> Unit) {
    var appearance by rememberSaveable { mutableStateOf(false) }
    BackHandler(appearance) { appearance = false }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp), Arrangement.spacedBy(24.dp)) {
        if (appearance) {
            Column { TextButton({ appearance = false }) { Text("‹ Settings") }; LargeTitle("Appearance") }
            LookPanel(app.look)
            return@Column
        }
        LargeTitle("Settings", Modifier.padding(top = 24.dp))
        if (Build.VERSION.SDK_INT >= 31) Group("App") { Toggle("Wallpaper colors", "Material You. The terminal keeps its own theme", app.wallpaper) { app.wallpaper = !app.wallpaper } }
        Group("Terminal") {
            Line("Appearance", "${app.look.font.label}, ${app.look.palette.name}", onClick = { appearance = true }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        ModelSection(app)
        AccessSection(app)
        Group("Assistant") {
            Toggle("Run read-only commands without asking", "Such as ls, df and cat. Everything else still asks.", app.autoRun) { app.autoRun = !app.autoRun }
            if (Distro.entries.all(app::ready)) Distro.entries.forEach { d -> Choice("Use ${d.label}", null, app.distro == d) { app.distro = d } }
        }
        if (app.ready(app.distro)) ToolsGroup { app.sessions.openLinux(app.linuxes.getValue(app.distro), it.command); onTerminal() }
        PhoneSection(app)
        LinuxSection(app)
    }
}

@Composable
private fun Choice(title: String, detail: String?, on: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Line(title, detail, source = source, action = Modifier.selectable(on, source, LocalIndication.current, role = Role.RadioButton, onClick = onClick), on = on) { RadioButton(on, null) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModelSection(app: CoconutApp) {
    val models = app.models
    val context = LocalContext.current
    val best = remember { models.recommended().file }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            app.background { models.import(uri, name ?: "model.gguf") }
        }
    }
    Group("Model", models.error ?: "Models are downloaded from Hugging Face once, then work offline.") {
        models.all().forEachIndexed { i, m ->
            val progress = models.progress[m.file]
            val detail = "${m.detail}, ${"%.1f".format(m.megabytes / 1000f)} GB" + if (m.file == best) ". Recommended for this phone" else ""
            val source = remember(m.file) { MutableInteractionSource() }
            val on = models.selected == m.file
            if (m.file in models.installed) Line(m.name, detail, source = source, action = Modifier.selectable(on, source, LocalIndication.current, role = Role.RadioButton) { models.select(m.file) }, on = on) {
                RadioButton(on, null)
                IconButton({ app.assistant.unload(); models.delete(m.file) }, enabled = !app.assistant.busy) { Icon(Icons.Default.Delete, "Delete ${m.name}") }
            } else Line(m.name, detail, below = { if (progress != null) LinearWavyProgressIndicator({ progress }, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) }) {
                if (progress == null) TextButton({ app.background { models.download(m) } }) { Text("Get") } else Text("${(progress * 100).toInt()}%", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Line("Import a GGUF file", "From this phone's storage", onClick = { pick.launch(arrayOf("*/*")) })
    }
}

@Composable
private fun AccessSection(app: CoconutApp) {
    val shell = app.shell
    val hint = when {
        app.access == Access.SHIZUKU && !shell.shizukuRunning() -> "Shizuku is not running. Install and start the Shizuku app, then come back."
        app.access == Access.SHIZUKU && !shell.shizukuGranted() -> "Allow Coconut in the Shizuku prompt."
        else -> "How much of Android the assistant's commands can reach. You still approve each one."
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
            { TextButton({ removing = null; app.sessions.tabs.filter { it.title.startsWith(d.label.substringBefore(' ')) }.forEach(app.sessions::close); app.background { app.linuxes.getValue(d).reset() } }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ removing = null }) { Text("Cancel") } },
            title = { Text("Remove ${d.label}?") },
            text = { Text("Everything inside it is deleted, including your files in /root. Files in /sdcard are not touched.") },
        )
    }
}
