package app.coconut.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.coconut.CoconutApp
import app.coconut.shell.Coder
import app.coconut.shell.Desk
import app.coconut.shell.DeskState
import app.coconut.shell.Distro
import app.coconut.shell.InstallState
import app.coconut.shell.Tool

/** Every Linux and what can be added to it. */
@Composable
fun SystemsPage(app: CoconutApp, onTerminal: () -> Unit) {
    var removing by remember { mutableStateOf<Distro?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(16.dp), Arrangement.spacedBy(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onTerminal) { Icon(Glyphs.Return, "Back") }; LargeTitle("Systems") }
        LinuxGroup(Distro.entries.associateWith { app.linuxes.getValue(it).state }, { app.openShell(it); onTerminal() }, app::install, app::cancelInstall, { removing = it })
        if (app.installed.isNotEmpty()) {
            Inside(app.installed, app.distro) { app.distro = it }
            ToolsGroup(app.distro) { app.sessions.openLinux(app.linuxes.getValue(app.distro), it.command); onTerminal() }
            Desktops(app, onTerminal)
        }
    }
    removing?.let { d ->
        AlertDialog(
            { removing = null },
            { TextButton({ removing = null; app.background { app.leave(d); app.linuxes.getValue(d).reset() } }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ removing = null }) { Text("Cancel") } },
            title = { Text("Remove ${d.label}?") },
            text = { Text("Everything inside it is deleted, including your files in /root. Files in /sdcard are not touched.") },
        )
    }
}

/** Which Linux the things below are for. There is nothing to choose with only one. */
@Composable
fun Inside(ready: Collection<Distro>, distro: Distro, onDistro: (Distro) -> Unit) {
    if (ready.size > 1) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Work in", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Connected(Distro.entries.filter { it in ready }, distro, { it.label }, Modifier.horizontalScroll(rememberScrollState()), onSelect = onDistro)
    }
}

/** The buttons lie under the name, so that large text never squeezes either. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LinuxGroup(states: Map<Distro, InstallState>, onOpen: (Distro) -> Unit, onInstall: (Distro) -> Unit, onCancel: (Distro) -> Unit, onRemove: (Distro) -> Unit) =
    Group("Linux", "Runs on the phone's own processor, without root. Only test systems you have permission to test.") {
        Distro.entries.filter { it in states }.forEach { d ->
            val s = states.getValue(d)
            Line(d.label, when (s) { is InstallState.Working -> s.step + s.progress?.let { " ${(it * 100).toInt()}%" }.orEmpty(); is InstallState.Failed -> s.reason; InstallState.Ready -> "Installed"; InstallState.Missing -> d.detail },
                below = {
                    if (s is InstallState.Working) {
                        val bar = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        if (s.progress == null) LinearWavyProgressIndicator(bar) else LinearWavyProgressIndicator({ s.progress }, bar)
                    }
                    FlowRow(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, bottom = 8.dp), Arrangement.End) {
                        when (s) {
                            InstallState.Ready -> { TextButton({ onRemove(d) }) { Text("Remove", color = MaterialTheme.colorScheme.error) }; Button({ onOpen(d) }) { Text("Open") } }
                            InstallState.Missing -> TextButton({ onInstall(d) }) { Text("Install") }
                            is InstallState.Failed -> { TextButton({ onRemove(d) }) { Text("Delete") }; TextButton({ onInstall(d) }) { Text("Try again") } }
                            is InstallState.Working -> if (s.step == "Downloading" || s.step == "Unpacking") TextButton({ onCancel(d) }) { Text("Cancel") }
                        }
                    }
                })
        }
    }

@Composable
fun Desktops(app: CoconutApp, onDone: () -> Unit) {
    val linux = app.linuxes.getValue(app.distro); val now = app.desktop?.takeIf { it.state !is DeskState.Ended }
    DesktopsGroup({ it.installed(linux) }, now?.takeIf { it.linux == linux }?.kind, { app.openDesktop(it); onDone() }, { app.installDesktop(it); onDone() }, app::closeDesktop)
}

@Composable
fun DesktopsGroup(installed: (Desk) -> Boolean, running: Desk?, onOpen: (Desk) -> Unit, onInstall: (Desk) -> Unit, onClose: () -> Unit) =
    Group("Desktop", "A Linux desktop inside this app. Drawn by the processor, without sound. One runs at a time.") {
        Desk.entries.forEach { d ->
            Line(d.label, if (running == d) "Running" else d.detail) {
                if (running == d) TextButton(onClose) { Text("Close") }
                if (installed(d)) Button({ onOpen(d) }) { Text(if (running == d) "Show" else "Open") } else TextButton({ onInstall(d) }) { Text("Install") }
            }
        }
    }

@Composable
fun ToolsGroup(distro: Distro, onTool: (Tool) -> Unit) = Group("Ready-made sets", "From ${distro.label} itself, installed in a terminal so you can see every step.") {
    Tool.of(distro).forEach { t -> Line(t.label, t.detail) { TextButton({ onTool(t) }) { Text("Set up") } } }
}

@Composable
fun CodersGroup(onCoder: (Coder) -> Unit) = Group("Coding agents", "Each comes from its own maker, needs an account or a key there, and is installed the first time.") {
    Coder.entries.forEach { c -> Line(c.label, c.detail) { TextButton({ onCoder(c) }) { Text("Open") } } }
}
