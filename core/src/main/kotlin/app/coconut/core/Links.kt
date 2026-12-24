package app.coconut.core

object Links {
    private val URL = Regex("""https?://[^\s"'<>`\u2500-\u257F]+""")

    /** Web links in terminal output, newest first. Sign-in links wrap across rows, so pass text with full rows joined. */
    fun find(text: String): List<String> = URL.findAll(text).map { m ->
        var link = m.value.trimEnd('.', ',', ';', ':', '!', '?', '*')
        // "(see https://x.y/)" but not "https://x.y/a_(b)".
        while (link.endsWith(')') && link.count { it == ')' } > link.count { it == '(' }) link = link.dropLast(1)
        while (link.endsWith(']') && link.count { it == ']' } > link.count { it == '[' }) link = link.dropLast(1)
        link
    }.filter { it.length > "https://".length + 2 }.toList().asReversed().distinct()

    fun isWeb(link: String) = Regex("""https?://[^\s/]+\S*""").matches(link)
}
