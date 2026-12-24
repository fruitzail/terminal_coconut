package app.coconut

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.coconut.core.Agent
import app.coconut.core.Links
import app.coconut.core.Target
import app.coconut.llm.Assistant
import app.coconut.llm.Models
import app.coconut.shell.Access
import app.coconut.shell.AndroidShell
import app.coconut.shell.Distro
import app.coconut.shell.InstallState
import app.coconut.shell.Linux
import app.coconut.term.Look
import app.coconut.term.Sessions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.IOException

class CoconutApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs by lazy { getSharedPreferences("app", Context.MODE_PRIVATE) }

    val look by lazy { Look(this) }
    val linuxes by lazy { Distro.entries.associateWith { Linux(this, it, ::openLink) } }
    val shell by lazy { AndroidShell(this) }
    val models by lazy { Models(this) }
    val sessions by lazy { Sessions(this, look) { KeepAliveService.update(this, terminals = it) } }

    private val accessState by lazy { mutableStateOf(Access.entries.find { it.name == prefs.getString("access", null) } ?: Access.APP) }
    var access: Access
        get() = accessState.value
        set(v) { accessState.value = v; prefs.edit().putString("access", v.name).apply() }

    private val autoRunState by lazy { mutableStateOf(prefs.getBoolean("autoRun", false)) }
    var autoRun: Boolean
        get() = autoRunState.value
        set(v) { autoRunState.value = v; prefs.edit().putBoolean("autoRun", v).apply() }

    private val distroState by lazy { mutableStateOf(Distro.entries.find { it.name == prefs.getString("distro", null) } ?: Distro.UBUNTU) }
    /** The Linux the assistant uses: the preferred one, or whichever is installed. */
    var distro: Distro
        get() = distroState.value.takeIf { ready(it) } ?: Distro.entries.firstOrNull(::ready) ?: distroState.value
        set(v) { distroState.value = v; prefs.edit().putString("distro", v.name).apply() }

    private val wallpaperState by lazy { mutableStateOf(prefs.getBoolean("wallpaper", true)) }
    /** Material You colours, where Android offers them. */
    var wallpaper: Boolean
        get() = wallpaperState.value
        set(v) { wallpaperState.value = v; prefs.edit().putBoolean("wallpaper", v).apply() }

    private val stayAwakeState by lazy { mutableStateOf(prefs.getBoolean("stayAwake", false)) }
    /** Keeps the processor on with the screen off, so builds and agents do not pause. */
    var stayAwake: Boolean
        get() = stayAwakeState.value
        set(v) { stayAwakeState.value = v; prefs.edit().putBoolean("stayAwake", v).apply(); KeepAliveService.update(this) }

    /** Only web links: anything inside Linux can ask, and other schemes could trigger other apps. */
    fun openLink(link: String) {
        if (Links.isWeb(link)) runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun ready(d: Distro) = linuxes.getValue(d).state == InstallState.Ready

    val assistant by lazy {
        Assistant(
            scope = scope,
            backends = applicationInfo.nativeLibraryDir,
            modelPath = { models.selected?.let(models::path) },
            systemPrompt = { Agent.systemPrompt(distro.label, access.label) },
            autoRunReadOnly = { autoRun },
            execute = { p, onStart ->
                when (p.target) {
                    Target.LINUX -> {
                        if (!ready(distro)) throw IOException("No Linux is installed yet. Set one up in the Terminal tab.")
                        linuxes.getValue(distro).exec(p.command, TIMEOUT_SECONDS, onStart)
                    }
                    Target.ANDROID -> shell.exec(access, p.command, TIMEOUT_SECONDS, onStart)
                }
            },
        )
    }

    /** Long work that must outlive the screen: installs and model downloads. */
    fun background(block: suspend () -> Unit) {
        scope.launch {
            KeepAliveService.update(this@CoconutApp, jobs = +1)
            try { block() } finally { KeepAliveService.update(this@CoconutApp, jobs = -1) }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // A loaded model is by far the largest thing in memory and reloads by itself.
        if (level >= TRIM_MEMORY_BACKGROUND) assistant.unload()
    }

    private companion object { const val TIMEOUT_SECONDS = 180 }
}
