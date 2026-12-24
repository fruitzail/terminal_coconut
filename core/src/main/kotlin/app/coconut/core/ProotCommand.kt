package app.coconut.core

/** Builds the argv and environment that enter the Ubuntu rootfs without root. */
class ProotCommand(private val nativeDir: String, private val rootfs: String, private val tmp: String, private val binds: List<String>) {
    val environment = listOf(
        "PROOT_LOADER=$nativeDir/libproot-loader.so",
        "PROOT_TMP_DIR=$tmp",
    )

    /** A login shell, optionally running [first] before handing over the prompt. */
    fun interactive(first: String? = null) =
        base() + if (first == null) listOf("/bin/bash", "--login") else listOf("/bin/bash", "-lc", "$first; exec /bin/bash --login")

    fun run(command: String) = base() + listOf("/bin/bash", "-lc", command)

    private fun base() = buildList {
        add("$nativeDir/libproot.so")
        // App data cannot hold hard links, which dpkg needs; proot emulates them with symlinks.
        add("--link2symlink"); add("--kill-on-exit"); add("--sysvipc"); add("-0")
        add("-r"); add(rootfs)
        (listOf("/dev", "/proc", "/sys") + binds).forEach { add("-b"); add(it) }
        add("-w"); add("/root")
        add("/usr/bin/env"); add("-i")
        add("HOME=/root"); add("USER=root"); add("TERM=xterm-256color"); add("COLORTERM=truecolor"); add("LANG=C.UTF-8"); add("TMPDIR=/tmp")
        add("PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin")
    }
}
