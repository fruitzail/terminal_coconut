package app.coconut.core

/** A folder or file of the phone, and where it appears inside Linux. */
data class Bind(val from: String, val to: String)

/**
 * How to start a program inside Linux: through proot, which stands in for root, or on a rooted phone
 * through [su] and our small helper, which enters the same files with the real one.
 */
class LinuxCommand(
    private val nativeDir: String, private val rootfs: String, private val tmp: String, private val binds: List<Bind>,
    private val zsh: Boolean = false, private val su: String? = null,
) {
    val environment = listOf("PROOT_LOADER=$nativeDir/libproot-loader.so", "PROOT_TMP_DIR=$tmp")

    /** A login shell, optionally running [first] before handing over the prompt. */
    fun interactive(first: String? = null, cwd: String = "/root", env: Map<String, String> = emptyMap()): List<String> {
        val shell = if (zsh) listOf("/usr/bin/zsh", "-l") else listOf("/bin/bash", "--rcfile", "$SHARE/bashrc", "-i")
        return enter(cwd, env, if (first == null) shell else listOf("/bin/bash", "-lc", "$first; exec ${shell.joinToString(" ")}"))
    }

    fun run(command: String, cwd: String = "/root") = enter(cwd, emptyMap(), listOf("/bin/bash", "-lc", command))

    private fun enter(cwd: String, env: Map<String, String>, program: List<String>): List<String> {
        val inside = buildList {
            add("/usr/bin/env"); add("-i")
            add("HOME=/root"); add("USER=root"); add("TERM=xterm-256color"); add("COLORTERM=truecolor"); add("LANG=C.UTF-8"); add("TMPDIR=/tmp")
            add("PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"); add("ZDOTDIR=$SHARE/zsh")
            if (su != null) add("COCONUT_ROOT=1")
            env.forEach { (k, v) -> add("$k=$v") }
            addAll(program)
        }
        if (su != null) return listOf(su, "-c", (listOf("$nativeDir/$HELPER", "enter", rootfs, cwd) + binds.map { "${it.from}:${it.to}" } + "--" + inside).joinToString(" ", transform = ::quote))
        return buildList {
            add("$nativeDir/libproot.so")
            // App data cannot hold hard links, which dpkg needs; proot emulates them with symlinks.
            add("--link2symlink"); add("--kill-on-exit"); add("--sysvipc"); add("-0")
            add("-r"); add(rootfs)
            (listOf("/dev", "/proc", "/sys").map { Bind(it, it) } + Bind("$rootfs/tmp", "/dev/shm") + binds).forEach { add("-b"); add("${it.from}:${it.to}") }
            add("-w"); add(cwd)
            addAll(inside)
        }
    }

    companion object {
        const val SHARE = "/usr/local/share/coconut"
        const val HELPER = "libcoconut_root.so"
        /** For the shell that su starts: every character inside single quotes means itself. */
        fun quote(s: String) = if (s.isNotEmpty() && s.all { it.isLetterOrDigit() && it.code < 128 || it in "/._-=:,+@" }) s else "'" + s.replace("'", "'\\''") + "'"
    }
}
