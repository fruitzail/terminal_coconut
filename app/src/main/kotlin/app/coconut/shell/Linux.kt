package app.coconut.shell

import android.content.Context
import android.net.ConnectivityManager
import android.os.FileObserver
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.coconut.Downloader
import app.coconut.core.ProotCommand
import app.coconut.core.TarExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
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

/** One Linux userland: real arm64 binaries on the phone's own kernel, with proot standing in for root. */
class Linux(private val context: Context, val distro: Distro, private val onLink: (String) -> Unit) {
    private val base = context.filesDir
    private val rootfs = File(base, distro.id)
    private val inbox = File(rootfs, "run/coconut")
    private var observer: FileObserver? = null
    private val marker = File(base, "${distro.id}.ready")
    private val tmp = File(context.cacheDir, "proot")
    private val archive = File(context.cacheDir, "${distro.id}.tar.gz")

    var state by mutableStateOf<InstallState>(if (marker.exists()) InstallState.Ready else InstallState.Missing)
        private set

    fun command(): ProotCommand {
        tmp.mkdirs()
        refresh()
        val shm = File(rootfs, "tmp").path + ":/dev/shm"
        val binds = listOf(shm) + listOf("/sdcard", "/storage/emulated/0").filter { File(it).canRead() }
        return ProotCommand(context.applicationInfo.nativeLibraryDir, rootfs.path, tmp.path, binds)
    }

    fun exec(command: String, timeoutSeconds: Int, onStart: (Process) -> Unit): ExecResult {
        val c = command()
        val env = c.environment.associate { it.substringBefore('=') to it.substringAfter('=') }
        return Exec.run(c.run(command), env, timeoutSeconds, onStart)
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
            }
            state = InstallState.Ready
        } catch (e: CancellationException) {
            state = InstallState.Missing
            throw e
        } catch (e: Exception) {
            state = InstallState.Failed(e.message ?: "Installation failed")
        }
    }

    /** Rewritten before every use: the network may have changed, and app updates may change the scripts. */
    private fun refresh() {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val servers = cm.getLinkProperties(cm.activeNetwork)?.dnsServers.orEmpty().map { it.hostAddress!! }.filter { '%' !in it }
        // Ships as a symlink into systemd's runtime directory, which does not exist here.
        val resolv = File(rootfs, "etc/resolv.conf")
        if (java.nio.file.Files.isSymbolicLink(resolv.toPath())) resolv.delete()
        resolv.writeText(servers.ifEmpty { listOf("1.1.1.1", "8.8.8.8") }.joinToString("") { "nameserver $it\n" })

        inbox.mkdirs()
        File(rootfs, "usr/local/bin/xdg-open").apply {
            writeText("#!/bin/sh\n# Opens a web link in the phone's browser.\nprintf '%s' \"$1\" > /run/coconut/open\n")
            setExecutable(true)
        }
        // nmap: raw sockets need real root, so it must use ordinary connections instead.
        File(rootfs, "etc/profile.d/coconut.sh").writeText(
            "export PATH=\"\$HOME/.local/bin:\$PATH\"\nexport BROWSER=/usr/local/bin/xdg-open\nexport NMAP_UNPRIVILEGED=1\n",
        )
        if (observer == null) observer = @Suppress("DEPRECATION") object : FileObserver(inbox.path, CLOSE_WRITE) {
            override fun onEvent(event: Int, path: String?) {
                if (path == "open") runCatching { onLink(File(inbox, path).readText().trim()) }
            }
        }.also { it.startWatching() }
    }

    suspend fun reset() = withContext(Dispatchers.IO) {
        marker.delete()
        observer?.stopWatching()
        observer = null
        state = InstallState.Working("Removing", null)
        remove(rootfs)
        state = InstallState.Missing
    }

    private fun configure() {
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

    private companion object {
        const val UBUNTU_URL = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/ubuntu-base-24.04.5-base-arm64.tar.gz"
        const val UBUNTU_SHA256 = "a91d5a93010193712d346d761372b7c9db6dfcf093893161c64ca107f05914f2"
    }
}
