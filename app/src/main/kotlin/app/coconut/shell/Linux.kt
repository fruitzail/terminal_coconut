package app.coconut.shell

import android.content.Context
import android.net.ConnectivityManager
import android.os.FileObserver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.coconut.Downloader
import app.coconut.core.Bind
import app.coconut.core.LinuxCommand
import app.coconut.core.TarExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream

sealed interface InstallState {
    data object Missing : InstallState
    data class Working(val step: String, val progress: Float?) : InstallState
    data class Failed(val reason: String) : InstallState
    data object Ready : InstallState
}

enum class Distro(val id: String, val label: String, val detail: String, internal val entries: Float) {
    UBUNTU("ubuntu", "Ubuntu 24.04", "General purpose, 30 MB download", 3413f),
    KALI("kali", "Kali Linux", "Security tools, 53 MB download", 5656f),
}

/** One Linux userland: real arm64 binaries on the phone's own kernel, with proot, or on a rooted phone a chroot. */
class Linux(private val context: Context, val distro: Distro, private val su: () -> String?, private val onBox: (String, File) -> Unit) {
    private val base = context.filesDir
    private val rootfs = File(base, distro.id)
    /** Files through which programs inside and the app talk. Made by the app, so that it can read them even if root wrote them. */
    val box = File(base, "box-${distro.id}")
    private var observer: FileObserver? = null
    private val marker = File(base, "${distro.id}.ready")
    /** Exists while the files belong to root. It is about the files, so it lives beside them and not in the settings. */
    private val rooted = File(base, "${distro.id}.root")
    private val tmp = File(context.cacheDir, "proot")
    private val archive = File(context.cacheDir, "${distro.id}.tar.gz")
    private val helper = File(context.applicationInfo.nativeLibraryDir, LinuxCommand.HELPER).path

    var state by mutableStateOf<InstallState>(if (marker.exists()) InstallState.Ready else InstallState.Missing)
        private set
    var realRoot by mutableStateOf(rooted.exists())
        private set
    val hasZsh get() = File(rootfs, "usr/bin/zsh").exists()

    fun command(): LinuxCommand {
        tmp.mkdirs()
        refresh()
        val binds = buildList {
            if (realRoot) (listOf("/storage/emulated/0", "/data/media/0").firstOrNull { File(it).exists() } ?: "/sdcard").let { add(Bind(it, "/sdcard")) }
            else listOf("/sdcard", "/storage/emulated/0").filter { File(it).canRead() }.forEach { add(Bind(it, it)) }
            add(Bind(box.path, "/run/coconut"))
            add(Bind(Share.dir(context).path, LinuxCommand.SHARE))
            add(Bind(File(box, "resolv.conf").path, "/etc/resolv.conf"))
            add(Bind(File(Share.dir(context), "profile.sh").path, "/etc/profile.d/coconut.sh"))
            add(Bind(File(Share.dir(context), "claude.json").path, "/etc/claude-code/managed-settings.d/coconut.json"))
        }
        return LinuxCommand(context.applicationInfo.nativeLibraryDir, rootfs.path, tmp.path, binds, hasZsh, if (realRoot) su() ?: "su" else null)
    }

    fun exec(command: String, timeoutSeconds: Int, cwd: String = "/root", onStart: (Process) -> Unit = {}): ExecResult {
        val c = command()
        val env = c.environment.associate { it.substringBefore('=') to it.substringAfter('=') }
        return Exec.run(c.run(command, cwd), env, timeoutSeconds, onStart)
    }

    /** Hands every file over to root, or back to the app. Nothing may be running inside. */
    suspend fun useRealRoot(on: Boolean) = withContext(Dispatchers.IO) {
        if (state != InstallState.Ready || on == realRoot) return@withContext
        state = InstallState.Working(if (on) "Switching to real root" else "Switching to proot", null)
        try {
            // Written first when going to root and removed last when coming back, so that a cut in the middle is mended by switching again.
            if (on) rooted.createNewFile()
            val id = if (on) 0 else android.os.Process.myUid()
            asRoot("own", rootfs.path, "$id", "$id", base.path)
            if (!on) rooted.delete()
            realRoot = on
            state = InstallState.Ready
        } catch (e: Exception) {
            realRoot = rooted.exists()
            state = InstallState.Ready
            throw e
        }
    }

    private fun asRoot(vararg args: String) {
        val r = Exec.run(listOf(su() ?: throw IOException("This phone is not rooted"), "-c", (listOf(helper) + args).joinToString(" ", transform = LinuxCommand::quote)), timeoutSeconds = 600)
        if (r.exitCode != 0) throw IOException(r.output.lines().lastOrNull { it.isNotBlank() } ?: "Root was refused")
    }

    suspend fun install() {
        if (state is InstallState.Working) return
        try {
            state = InstallState.Working("Downloading", 0f)
            if (!archive.exists()) {
                val source = when (distro) {
                    Distro.UBUNTU -> ImageSource(UBUNTU_URL, UBUNTU_SHA256)
                    Distro.KALI -> DockerHub.rootfs("kalilinux/kali-rolling")
                }
                Downloader.fetch(source.url, archive, source.sha256, source.token) { state = InstallState.Working("Downloading", it) }
            }
            withContext(Dispatchers.IO) {
                state = InstallState.Working("Unpacking", 0f)
                remove(rootfs)
                GZIPInputStream(archive.inputStream().buffered(1 shl 16), 1 shl 16).use { input ->
                    TarExtractor(rootfs.toPath()).extract(input) { n ->
                        if (n % 50 == 0) state = InstallState.Working("Unpacking", (n / distro.entries).coerceAtMost(1f))
                    }
                }
                configure()
                archive.delete()
                marker.createNewFile()
                state = InstallState.Working("Setting up zsh", null)
                // Not worth failing over: without it there is bash, and the next tab tries again.
                runCatching { exec(ZSH, 300) }
            }
            state = InstallState.Ready
        } catch (e: CancellationException) {
            state = InstallState.Missing
            throw e
        } catch (e: Exception) {
            state = InstallState.Failed(e.message ?: "Installation failed")
        }
    }

    /** Before every use: the network may have changed. */
    private fun refresh() {
        box.mkdirs()
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val servers = cm.getLinkProperties(cm.activeNetwork)?.dnsServers.orEmpty().map { it.hostAddress!! }.filter { '%' !in it }
        File(box, "resolv.conf").writeText(servers.ifEmpty { listOf("1.1.1.1", "8.8.8.8") }.joinToString("") { "nameserver $it\n" })
        if (observer != null) return
        BOX.forEach { File(box, it).writeText("") }
        observer = @Suppress("DEPRECATION") object : FileObserver(box.path, CLOSE_WRITE) {
            override fun onEvent(event: Int, path: String?) { if (path in BOX) runCatching { onBox(path!!, File(box, path)) } }
        }.also { it.startWatching() }
    }

    suspend fun reset() = withContext(Dispatchers.IO) {
        marker.delete()
        observer?.stopWatching()
        observer = null
        state = InstallState.Working("Removing", null)
        try {
            if (rooted.exists()) { asRoot("remove", rootfs.path); rooted.delete(); realRoot = false } else remove(rootfs)
            state = InstallState.Missing
        } catch (e: Exception) {
            state = InstallState.Failed(e.message ?: "Could not remove it")
        }
    }

    private fun configure() {
        // Ships as a symlink into systemd's runtime directory, which does not exist here.
        File(rootfs, "etc/resolv.conf").let { it.delete(); it.writeText("") }
        File(rootfs, "etc/hosts").writeText("127.0.0.1 localhost\n::1 localhost\n")
        // apt normally drops to the _apt user, which needs real root.
        File(rootfs, "etc/apt/apt.conf.d/99coconut").writeText("APT::Sandbox::User \"root\";\n")
        File(rootfs, "root/.hushlogin").createNewFile()
        // Android's numeric groups have no names here, and tools print a warning for each.
        val gids = Regex("""\d+""").findAll(File("/proc/self/status").readLines().first { it.startsWith("Groups:") }).map { it.value }
        File(rootfs, "etc/group").appendText(gids.joinToString("") { "android_$it:x:$it:\n" })
    }

    /** Walks without following links: `File.deleteRecursively` would descend into symlinked directories. */
    private fun remove(dir: File) {
        if (!dir.exists()) return
        java.nio.file.Files.walk(dir.toPath()).use { s -> s.sorted(Comparator.reverseOrder()).forEach { java.nio.file.Files.delete(it) } }
    }

    companion object {
        const val ZSH = "export DEBIAN_FRONTEND=noninteractive; apt-get update && apt-get install -y --no-install-recommends zsh"
        /** `open`: a link. `ask`: words for the AI. `events`: what an agent is doing. `answers`: what the user decided. */
        private val BOX = listOf("open", "ask", "events", "answers")
        private const val UBUNTU_URL = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.5-base-arm64.tar.gz"
        private const val UBUNTU_SHA256 = "a91d5a93010193712d346d761372b7c9db6dfcf093893161c64ca107f05914f2"
    }
}
