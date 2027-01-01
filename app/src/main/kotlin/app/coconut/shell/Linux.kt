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
import app.coconut.core.Pacman
import app.coconut.core.TarExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.zip.GZIPInputStream

sealed interface InstallState {
    data object Missing : InstallState
    data class Working(val step: String, val progress: Float?) : InstallState
    data class Failed(val reason: String) : InstallState
    data object Ready : InstallState
}

/** [image] is on Docker Hub. The names are kept in the settings and [id] names the files, so neither may change. */
enum class Distro(val id: String, val label: String, val detail: String, val image: String, val pacman: Boolean = false, /** Shown before "More". */ val common: Boolean = false) {
    KALI("kali", "Kali Linux", "Security tools, 53 MB download", "kalilinux/kali-rolling:latest", common = true),
    ARCH("arch", "Arch Linux", "Always the newest, 201 MB download. Arch Linux ARM, packed by Menci", "menci/archlinuxarm:latest", pacman = true, common = true),
    UBUNTU26("ubuntu26", "Ubuntu 26.04", "The newest long-term version, 41 MB download", "library/ubuntu:26.04", common = true),
    UBUNTU("ubuntu", "Ubuntu 24.04", "The long-term version before it, 30 MB download", ""),
    DEBIAN("debian", "Debian", "Small and steady, 50 MB download", "library/debian:stable"),
    PARROT("parrot", "Parrot Security", "Security tools too, 190 MB download", "parrotsec/core:latest"),
    ;

    val installer get() = if (pacman) "pacman -S --noconfirm" else "apt-get install -y"
    val security get() = this == KALI || this == PARROT
}

/** Counts what has been read, to show how far unpacking is. */
private class Counted(input: InputStream, private val onRead: (Int) -> Unit) : FilterInputStream(input) {
    override fun read() = super.read().also { if (it >= 0) onRead(1) }
    override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, len).also { if (it > 0) onRead(it) }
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
    private val helper = File(context.applicationInfo.nativeLibraryDir, LinuxCommand.HELPER).path

    private val archivesLeft get() = context.cacheDir.listFiles { f -> f.name.startsWith("${distro.id}.") }.orEmpty()
    /** Exists while zsh is being installed, so that a half-installed one is not started. */
    private val zshing = File(base, "${distro.id}.zshing")
    private val settingUp = java.util.concurrent.atomic.AtomicBoolean()

    var state by mutableStateOf<InstallState>(when { marker.exists() -> InstallState.Ready; rootfs.exists() || archivesLeft.isNotEmpty() -> InstallState.Failed("Stopped before it finished"); else -> InstallState.Missing })
        private set
    var realRoot by mutableStateOf(rooted.exists())
        private set
    val hasZsh get() = File(rootfs, "usr/bin/zsh").exists() && !zshing.exists()

    /** Behind the prompt, never in front of it. Without a network it just fails, and the next new tab tries again. */
    suspend fun setUpZsh() = withContext(Dispatchers.IO) {
        if (hasZsh || state != InstallState.Ready || !settingUp.compareAndSet(false, true)) return@withContext
        try {
            // Cut off last time, apt refuses everything until this has run.
            val mend = if (zshing.exists() && !distro.pacman) "dpkg --configure -a; " else ""
            zshing.createNewFile()
            if (exec("{ $mend$ZSH; } >/tmp/zsh-setup.log 2>&1", 900).exitCode == 0) zshing.delete()
        } finally { settingUp.set(false) }
    }

    /** Whether a program is there. Links inside point to places that only exist inside, so they are not followed. */
    fun has(program: String) = Files.exists(File(rootfs, "usr/bin/$program").toPath(), LinkOption.NOFOLLOW_LINKS)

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

    /** Lets the app use something in the box that root made. */
    fun openUp(file: File) { if (realRoot) runCatching { asRoot("label", file.path, box.path) } }

    private fun asRoot(vararg args: String) {
        val r = Exec.run(listOf(su() ?: throw IOException("This phone is not rooted"), "-c", (listOf(helper) + args).joinToString(" ", transform = LinuxCommand::quote)), timeoutSeconds = 600)
        if (r.exitCode != 0) throw IOException(r.output.lines().lastOrNull { it.isNotBlank() } ?: "Root was refused")
    }

    suspend fun install() {
        if (state is InstallState.Working) return
        try {
            state = InstallState.Working("Downloading", 0f)
            val layers = if (distro == Distro.UBUNTU) listOf(ImageSource(UBUNTU_URL, UBUNTU_SHA256, size = 1)) else distro.image.split(':').let { (repo, tag) -> DockerHub.rootfs(repo, tag) }
            val archives = layers.map { File(context.cacheDir, "${distro.id}.${it.sha256.take(16)}.tar.gz") }
            val all = layers.sumOf { it.size }.toFloat(); var before = 0L
            // The download and the unpacked files side by side take several times the download.
            val need = layers.sumOf { it.size } * 5 - archives.sumOf { it.length() }
            if (base.usableSpace < need) throw IOException("Not enough free space. Free at least ${need / 1_000_000 + 1} MB and try again.")
            layers.zip(archives).forEach { (l, file) ->
                if (!file.exists()) Downloader.fetch(l.url, file, l.sha256, l.token) { state = InstallState.Working("Downloading", (before + it * l.size) / all) }
                before += l.size
            }
            withContext(Dispatchers.IO) {
                state = InstallState.Working("Unpacking", 0f)
                remove(rootfs)
                val bytes = archives.sumOf { it.length() }.toFloat(); var read = 0L
                archives.forEach { a ->
                    GZIPInputStream(Counted(a.inputStream()) { read += it }, 1 shl 16).use { input ->
                        TarExtractor(rootfs.toPath()).extract(input) { n -> coroutineContext.ensureActive(); if (n % 50 == 0) state = InstallState.Working("Unpacking", read / bytes) }
                    }
                }
                configure()
                // Also what is left of older downloads.
                archivesLeft.forEach { it.delete() }
                zshing.delete()
                marker.createNewFile()
            }
            state = InstallState.Ready
        } catch (e: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) { discard() }
            state = InstallState.Missing
            throw e
        } catch (e: Exception) {
            // Half a system is no use and takes space. What was downloaded stays, and Retry goes on from there.
            withContext(Dispatchers.IO) { runCatching { remove(rootfs) } }
            val full = e.message?.contains("ENOSPC") == true || e.message?.contains("No space left") == true
            state = InstallState.Failed(if (full) "The phone ran out of space. Free some and try again." else e.message ?: "Installation failed")
        }
    }

    private fun discard() { runCatching { remove(rootfs) }; archivesLeft.forEach { it.delete() }; zshing.delete() }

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
            archivesLeft.forEach { it.delete() }
            zshing.delete()
            state = InstallState.Missing
        } catch (e: Exception) {
            state = InstallState.Failed(e.message ?: "Could not remove it")
        }
    }

    private fun configure() {
        // Ships as a symlink into systemd's runtime directory, which does not exist here.
        File(rootfs, "etc/resolv.conf").let { it.delete(); it.writeText("") }
        File(rootfs, "etc/hosts").writeText("127.0.0.1 localhost\n::1 localhost\n")
        // Both normally drop to a user of their own, which needs real root. pacman's look at free space needs the list of real mounts.
        if (distro.pacman) File(rootfs, "etc/pacman.conf").let { it.writeText(Pacman.configure(it.readText())) }
        else File(rootfs, "etc/apt/apt.conf.d").apply { mkdirs() }.resolve("99coconut").writeText("APT::Sandbox::User \"root\";\n")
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
        /** Installs packages by whichever way this Linux has. */
        const val ADD = "${LinuxCommand.SHARE}/bin/add"
        const val ZSH = "$ADD zsh"
        /** `open`: a link. `ask`: words for the AI. `events`: what an agent is doing. `answers`: what the user decided. `desktop`: one has been installed. `net`: a network command wants an answer. */
        private val BOX = listOf("open", "ask", "events", "answers", "desktop", "net")
        private const val UBUNTU_URL = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.5-base-arm64.tar.gz"
        private const val UBUNTU_SHA256 = "a91d5a93010193712d346d761372b7c9db6dfcf093893161c64ca107f05914f2"
    }
}
