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
import app.coconut.core.Server
import app.coconut.llm.Assistant
import app.coconut.llm.Freedom
import app.coconut.llm.Maker
import app.coconut.llm.Models
import app.coconut.llm.Remote
import app.coconut.llm.Safe
import app.coconut.shell.Access
import app.coconut.shell.AndroidShell
import app.coconut.shell.Desk
import app.coconut.shell.DeskState
import app.coconut.shell.Desktop
import app.coconut.shell.Distro
import app.coconut.shell.InstallState
import app.coconut.shell.Linux
import app.coconut.shell.NetBridge
import kotlinx.coroutines.Job
import app.coconut.term.Look
import app.coconut.term.Sessions
import app.coconut.ui.DeskSize
import app.coconut.ui.GlassLook
import app.coconut.ui.ScreenView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

class CoconutApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs by lazy { getSharedPreferences("app", Context.MODE_PRIVATE) }

    val look by lazy { Look(this) }
    val linuxes by lazy { Distro.entries.associateWith { d -> Linux(this, d, { shell.su }) { name, file -> heard(d, name, file) } } }
    val alerts by lazy { Alerts(this) }
    val safe by lazy { Safe(this) }
    val shell by lazy { AndroidShell(this) }
    val models by lazy { Models(this) }
    val sessions by lazy { Sessions(this, look, { alerts }) { KeepAliveService.update(this, terminals = it) } }

    private val accessState by lazy { mutableStateOf(Access.entries.find { it.name == prefs.getString("access", null) } ?: Access.APP) }
    var access: Access
        get() = accessState.value
        set(v) { accessState.value = v; prefs.edit().putString("access", v.name).apply() }

    private fun <T> kept(name: String, start: T, read: (String) -> T?, write: (T) -> String = { it.toString() }) = object : ReadWriteProperty<Any?, T> {
        private val state by lazy { mutableStateOf(prefs.getString(name, null)?.let(read) ?: start) }
        override fun getValue(thisRef: Any?, property: KProperty<*>) = state.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) { state.value = value; prefs.edit().putString(name, write(value)).apply() }
    }

    var freedom by kept("freedom", Freedom.ASK, { n -> Freedom.entries.find { it.name == n } }, { it.name })
    var careful by kept("careful", true, String::toBooleanStrictOrNull)
    /** Empty for the model on this phone. */
    var maker by kept("maker", "", { it })
    var makerModel by kept("makerModel", "", { it })
    var makerBase by kept("makerBase", Maker.OWN.base, { it })
    var hue by kept("hue", 0, String::toIntOrNull)
    var style by kept("style", GlassLook.MATERIAL, { n -> GlassLook.entries.find { it.name == n } }, { it.name })
    var servers by kept("servers", emptyList<Server>(), ::readServers, ::writeServers)

    fun remote(): Remote? = Maker.entries.find { it.name == maker }?.takeIf { makerModel.isNotEmpty() }?.let { Remote(it, if (it == Maker.OWN) makerBase else it.base, makerModel) { safe.secret(it.name) } }
    /** Who hears, when Mango doesn't: the service in use if it can, or another whose key is kept. */
    private fun hearer(): Remote? = remote()?.takeIf { it.maker.ears != null || it.maker == Maker.GEMINI }
        ?: listOf(Maker.GROQ, Maker.OPENAI, Maker.MISTRAL).firstOrNull { safe.has(it.name) }?.let { m -> Remote(m, m.base, "") { safe.secret(m.name) } }
    val listener by lazy { app.coconut.voice.Listener(this, scope, { hearer()?.let { r -> { wav, hint -> Remote(r.maker, r.maker.base, r.maker.ears ?: r.model) { safe.secret(r.maker.name) }.hear(wav, hint) } } }) { it.message ?: "The speech service can't be reached" } }
    val canThink get() = models.selected != null || maker.isNotEmpty() && makerModel.isNotEmpty()

    var autoShell by kept("autoShell", true, String::toBooleanStrictOrNull)
    var autoZsh by kept("autoZsh", true, String::toBooleanStrictOrNull)
    var netCommands by kept("netCommands", true, String::toBooleanStrictOrNull)
    /** Goes up when a network command needs the location permission. */
    var locationAsked by mutableStateOf(0)
    val net by lazy { NetBridge(this, scope, { netCommands }) { locationAsked++ } }

    /** A shell in [d], or in the Linux used last. zsh is fetched behind it if it is not there yet. */
    fun openShell(d: Distro = distro) {
        if (!ready(d)) return
        distro = d
        val linux = linuxes.getValue(d)
        sessions.openLinux(linux)
        if (autoZsh && !linux.hasZsh) background { runCatching { linux.setUpZsh() } }
    }

    private val installing = mutableMapOf<Distro, Job>()

    /** A program inside Linux wrote to one of the files in its box. Comes on another thread. */
    private fun heard(d: Distro, name: String, file: File) {
        val text = if (name == "open" || name == "ask" || name == "desktop") file.readText().trim() else ""
        scope.launch {
            when (name) {
                "open" -> openLink(text)
                "net" -> net.heard(linuxes.getValue(d).box, file)
                // Only put in the box: whatever runs inside Linux must not be able to give the AI orders.
                "ask" -> if (text.isNotEmpty()) assistant.waiting = text.take(4000)
                "events" -> alerts.events(linuxes.getValue(d), file)
                // Only the one that was asked for with a tap, and only once.
                "desktop" -> awaited?.takeIf { it == d to text }?.let { (_, id) -> awaited = null; distro = d; openDesktop(Desk.entries.first { it.id == id }) }
            }
        }
    }

    var deskSize by kept("deskSize", DeskSize.NORMAL, { n -> DeskSize.entries.find { it.name == n } }, { it.name })
    /** Fingers work like a touchpad, and not where they touch. */
    var deskPad by kept("deskPad", false, String::toBooleanStrictOrNull)
    var deskWide by kept("deskWide", true, String::toBooleanStrictOrNull)
    /** One at a time: they are heavy. */
    var desktop by mutableStateOf<Desktop?>(null)
        private set
    /** Goes up each time a desktop should be shown. */
    var deskShown by mutableStateOf(0)
        private set
    private var awaited: Pair<Distro, String>? = null

    fun openDesktop(kind: Desk) {
        val linux = linuxes.getValue(distro)
        val now = desktop
        if (now != null && now.linux == linux && now.kind == kind && now.state !is DeskState.Ended) { deskShown++; return }
        now?.stop()
        val m = resources.displayMetrics
        val long = maxOf(m.widthPixels, m.heightPixels); val short = minOf(m.widthPixels, m.heightPixels)
        val size = ScreenView.size(if (deskWide) long else short, if (deskWide) short else long, m.density, deskSize.times)
        // Only one can use the socket of a Linux, so the next waits until the last is gone.
        val start = { desktop = Desktop(linux, kind, size, cacheDir) { mainExecutor.execute { KeepAliveService.update(this, desktop = desktop?.state.let { it != null && it !is DeskState.Ended }) } }; deskShown++; KeepAliveService.update(this, desktop = true) }
        if (now == null || now.state is DeskState.Ended) start() else scope.launch { now.ended(); start() }
    }

    private suspend fun Desktop.ended() = withTimeoutOrNull(8000) { while (state !is DeskState.Ended) delay(100) }

    /** Before its files are removed or change hands, nothing may run in a Linux. */
    suspend fun leave(d: Distro) {
        sessions.tabs.filter { it.kind == d.id }.forEach(sessions::close)
        net.forget(linuxes.getValue(d).box)
        desktop?.takeIf { it.linux.distro == d }?.let { closeDesktop(); it.ended() }
    }

    fun closeDesktop() { desktop?.stop(); desktop = null }

    /** In a terminal, where it can be watched. It opens by itself afterwards. */
    fun installDesktop(kind: Desk) { awaited = distro to kind.id; sessions.openLinux(linuxes.getValue(distro), kind.command, "Setup") }

    fun install(d: Distro) {
        if (installing[d]?.isActive == true) return
        installing[d] = background { linuxes.getValue(d).install(); if (ready(d)) { distro = d; if (autoShell && sessions.tabs.isEmpty()) openShell(d) } }
    }

    fun cancelInstall(d: Distro) { installing[d]?.cancel() }

    val installed get() = Distro.entries.filter(::ready)

    private val distroState by lazy { mutableStateOf(Distro.entries.find { it.name == prefs.getString("distro", null) } ?: Distro.KALI) }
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
            systemPrompt = { Agent.systemPrompt(distro.label, access.label, linuxes.getValue(distro).realRoot, distro.security, freedom == Freedom.FULL, distro.installer) },
            freedom = { freedom },
            careful = { careful },
            remote = ::remote,
            execute = { p, onStart ->
                when (p.target) {
                    Target.LINUX -> {
                        if (!ready(distro)) throw IOException("No Linux is installed yet. Set one up in the Terminal tab.")
                        linuxes.getValue(distro).exec(p.command, TIMEOUT_SECONDS, onStart = onStart)
                    }
                    Target.ANDROID -> shell.exec(access, p.command, TIMEOUT_SECONDS, onStart)
                }
            },
        )
    }

    /** Long work that must outlive the screen: installs and model downloads. */
    fun background(block: suspend () -> Unit): Job {
        return scope.launch {
            KeepAliveService.update(this@CoconutApp, jobs = +1)
            try { block() } finally { KeepAliveService.update(this@CoconutApp, jobs = -1) }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // A loaded model is by far the largest thing in memory and reloads by itself.
        if (level >= TRIM_MEMORY_BACKGROUND) assistant.unload()
    }

    internal companion object {
        /** A scan or a build can take long. Stop is always there. */
        const val TIMEOUT_SECONDS = 900

        fun readServers(text: String): List<Server> = runCatching { JSONArray(text).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.map { Server(it.getString("name"), it.getString("address"), it.getInt("port"), it.getBoolean("mosh"), it.getBoolean("tmux")) } }.getOrDefault(emptyList())
        fun writeServers(all: List<Server>) = JSONArray().apply { all.forEach { put(JSONObject().put("name", it.name).put("address", it.address).put("port", it.port).put("mosh", it.mosh).put("tmux", it.tmux)) } }.toString()
    }
}
