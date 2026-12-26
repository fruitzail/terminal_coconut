package app.coconut.core

/** One command and what it printed. */
class Block(val command: String, val raw: String, val exit: Int, val millis: Long, val cut: Boolean, val at: Long = 0) {
    /** Editors and other full-screen programs draw; what they send is not text to keep. */
    val drew get() = "\u001b[?1049h" in raw || "\u001b[?47h" in raw
    val output by lazy { if (drew) "" else (if (cut) "…\n" else "") + Blocks.clean(raw) }
    /** Ctrl+C (130), a closed pipe (141) and Ctrl+Z (148) are not failures. */
    val failed get() = exit != 0 && exit !in setOf(130, 141, 148)
}

object Blocks {
    /** Undoes how the shell writes a command into a mark. */
    fun command(text: String): String = Regex("""\\(\\|x[0-9a-fA-F]{2})""").replace(text) { m ->
        if (m.groupValues[1] == "\\") "\\" else m.groupValues[1].drop(1).toInt(16).toChar().toString()
    }.trimEnd()

    fun folder(uri: String): String? = uri.takeIf { it.startsWith("file://") }?.drop(7)?.let { it.drop(it.indexOf('/').coerceAtLeast(0)) }?.takeIf { it.startsWith("/") && it.none(Char::isISOControl) }

    /** What a reader would have seen at the end: colors gone, progress bars at their last state. */
    fun clean(raw: String): String {
        val out = StringBuilder()
        val line = StringBuilder()
        var col = 0
        var i = 0
        fun put(s: String) { for (c in s) { if (col < line.length) line.setCharAt(col, c) else line.append(c); col++ } }
        fun end() { out.append(line.trimEnd()).append('\n'); line.clear(); col = 0 }
        while (i < raw.length) {
            val c = raw[i++]
            when {
                c == '\n' -> end()
                c == '\r' -> col = 0
                c == '\b' -> if (col > 0) col--
                c == '\t' -> put(" ".repeat(8 - col % 8))
                c == '\u001b' && i < raw.length -> when (raw[i++]) {
                    '[' -> {
                        val from = i
                        while (i < raw.length && raw[i] !in '@'..'~') i++
                        if (i < raw.length) {
                            val n = raw.substring(from, i).toIntOrNull()
                            when (raw[i++]) {
                                'K' -> when (n ?: 0) { 0 -> if (col < line.length) line.setLength(col); 2 -> { line.clear(); line.append(" ".repeat(col)) } }
                                'G' -> { col = ((n ?: 1) - 1).coerceIn(0, 1000); while (line.length < col) line.append(' ') }
                                'C' -> { col = (col + (n ?: 1)).coerceAtMost(1000); while (line.length < col) line.append(' ') }
                                'D' -> col = (col - (n ?: 1)).coerceAtLeast(0)
                                'A', 'F' -> repeat((n ?: 1).coerceAtMost(200)) {
                                    // Programs that redraw several lines go up and write over them.
                                    if (out.isNotEmpty()) { out.setLength(out.length - 1); val s = out.lastIndexOf("\n") + 1; line.clear(); line.append(out, s, out.length); out.setLength(s) }
                                    while (line.length < col) line.append(' ')
                                }
                            }
                        }
                    }
                    ']', 'P', '_', '^', 'X' -> while (i < raw.length) {
                        val e = raw[i++]
                        if (e == '\u0007') break
                        if (e == '\u001b' && i < raw.length && raw[i] == '\\') { i++; break }
                    }
                    '(', ')', '#', '%' -> i++
                }
                c.isISOControl() -> Unit
                else -> put(c.toString())
            }
        }
        if (line.isNotBlank()) end()
        return out.toString().trim('\n')
    }

    fun took(millis: Long): String = when {
        millis < 1000 -> ""
        millis < 60_000 -> "%.1f s".format(java.util.Locale.ROOT, millis / 1000f)
        millis < 3_600_000 -> "${millis / 60_000} min ${millis / 1000 % 60} s"
        else -> "${millis / 3_600_000} h ${millis / 60_000 % 60} min"
    }
}

/** A computer reached over SSH. */
data class Server(val name: String, val address: String, val port: Int = 22, val mosh: Boolean = false, val tmux: Boolean = true) {
    /** What the terminal runs. Only a checked address gets here, and it is quoted all the same. */
    val command get() = "${LinuxCommand.SHARE}/bin/connect ${LinuxCommand.quote(address)} $port ${if (mosh) 1 else 0} ${if (tmux) 1 else 0}"

    companion object {
        /** `user@host`, `host:2222` or `ssh user@host -p 2222`. Null if it is none of them. */
        fun parse(typed: String, name: String = "", mosh: Boolean = false, tmux: Boolean = true): Server? {
            var t = typed.trim().removePrefix("ssh ").removePrefix("ssh://").trim()
            var port = 22
            Regex("""(^|\s)-p\s*(\d+)(\s|$)""").find(t)?.let { m -> port = m.groupValues[2].toIntOrNull() ?: return null; t = t.replace(m.value, " ").trim() }
            Regex("""^([^:]+):(\d+)$""").find(t)?.let { m -> t = m.groupValues[1]; port = m.groupValues[2].toIntOrNull() ?: return null }
            if (port !in 1..65535 || !Regex("""([A-Za-z0-9_][A-Za-z0-9_.-]*@)?[A-Za-z0-9][A-Za-z0-9.:-]*""").matches(t)) return null
            return Server(name.trim().ifEmpty { t.substringAfter('@') }, t, port, mosh, tmux)
        }
    }
}
