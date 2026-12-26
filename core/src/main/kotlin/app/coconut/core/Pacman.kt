package app.coconut.core

/** What Arch's package manager needs changed to work without real root. */
object Pacman {
    fun configure(conf: String): String {
        val kept = conf.lines().filterNot { l -> l.trim().let { it.startsWith("CheckSpace") || it.startsWith("DownloadUser") || it.startsWith("DisableSandbox") } }
        // Settings of the image that leave out manuals and languages stay as they are.
        return kept.joinToString("\n").replaceFirst("[options]", "[options]\nDisableSandbox")
    }
}
