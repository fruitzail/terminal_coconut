package app.coconut.core

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/**
 * Unpacks a rootfs tarball into app storage.
 *
 * Not delegated to the system `tar`: Android's SELinux policy denies link(2) in app data, so hard
 * links have to become copies, and device nodes have to be skipped.
 */
class TarExtractor(private val root: Path) {
    private val realRoot: Path = Files.createDirectories(root).toRealPath()

    /** Returns the number of entries written. [input] must already be decompressed. */
    fun extract(input: InputStream, onEntry: (Int) -> Unit = {}): Int {
        val header = ByteArray(512)
        var count = 0
        var longName: String? = null
        var longLink: String? = null
        while (readFully(input, header)) {
            if (header.all { it == 0.toByte() }) break
            var size = number(header, 124, 12)
            val type = header[156].toInt().toChar()
            when (type) {
                'L' -> { longName = payloadText(input, size); continue }
                'K' -> { longLink = payloadText(input, size); continue }
                'x' -> {
                    val pax = parsePax(payload(input, size))
                    longName = pax["path"] ?: longName
                    longLink = pax["linkpath"] ?: longLink
                    continue
                }
                'g' -> { payload(input, size); continue }
            }
            val prefix = if (text(header, 257, 5) == "ustar" && header[262] == 0.toByte()) text(header, 345, 155) else ""
            val name = longName ?: (if (prefix.isEmpty()) "" else "$prefix/") + text(header, 0, 100)
            val link = longLink ?: text(header, 157, 100)
            longName = null
            longLink = null
            val mode = number(header, 100, 8).toInt()
            val target = resolve(name)
            // A later layer of an image takes a file of an earlier one away by naming it, or empties a whole folder.
            val leaf = name.trimEnd('/').substringAfterLast('/')
            if (leaf.startsWith(".wh.")) {
                if (leaf == ".wh..wh..opq") Files.list(target.parent).use { l -> l.toList().forEach(::remove) }
                else leaf.removePrefix(".wh.").takeIf { it.isNotEmpty() && it != "." && it != ".." }?.let { remove(target.resolveSibling(it)) }
                skip(input, size + padding(size))
                continue
            }
            when (type) {
                '0', '\u0000', '7' -> {
                    replaceable(target)
                    Files.newOutputStream(target).use { copy(input, it, size) }
                    skip(input, padding(size))
                    size = 0
                    chmod(target, mode)
                }
                '5' -> {
                    if (!Files.isDirectory(target)) { replaceable(target); Files.createDirectories(target) }
                    chmod(target, mode or 0b111_000_000)
                }
                '2' -> { replaceable(target); Files.createSymbolicLink(target, target.fileSystem.getPath(link)) }
                '1' -> {
                    val source = resolve(link)
                    replaceable(target)
                    Files.copy(source, target, REPLACE_EXISTING, NOFOLLOW_LINKS)
                }
                else -> Unit
            }
            skip(input, size + padding(size))
            onEntry(++count)
        }
        return count
    }

    /** Without following links, which could lead anywhere. */
    private fun remove(what: Path) {
        if (Files.exists(what, NOFOLLOW_LINKS)) Files.walk(what).use { s -> s.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
    }

    /** Rejects `..` and any parent that a previously extracted symlink points outside the root. */
    private fun resolve(name: String): Path {
        val clean = name.split('/').filter { it.isNotEmpty() && it != "." }
        if (".." in clean) throw IOException("Unsafe path in archive: $name")
        if (clean.isEmpty()) return realRoot
        val target = clean.fold(realRoot) { p, part -> p.resolve(part) }
        Files.createDirectories(target.parent)
        if (!target.parent.toRealPath().startsWith(realRoot)) throw IOException("Archive escapes the rootfs: $name")
        return target
    }

    private fun replaceable(p: Path) {
        if (Files.isSymbolicLink(p) || Files.isRegularFile(p, NOFOLLOW_LINKS)) Files.delete(p)
    }

    /** The image's own permissions, which matter to programs that do not run as root. The owner always keeps access, or nothing could be updated. */
    private fun chmod(p: Path, mode: Int) {
        val all = PosixFilePermission.entries // From the owner's read down to everyone's execute, like the bits.
        Files.setPosixFilePermissions(p, all.filterTo(HashSet()) { (mode or 0b110_000_000) shr (8 - it.ordinal) and 1 != 0 })
    }

    private fun parsePax(data: ByteArray): Map<String, String> {
        val out = HashMap<String, String>()
        var at = 0
        while (at < data.size) {
            var space = at
            while (data[space] != ' '.code.toByte()) space++
            val length = String(data, at, space - at, Charsets.US_ASCII).toInt()
            val record = String(data, space + 1, at + length - space - 2, Charsets.UTF_8)
            out[record.substringBefore('=')] = record.substringAfter('=')
            at += length
        }
        return out
    }

    private fun payloadText(input: InputStream, size: Long) = String(payload(input, size), Charsets.UTF_8).trimEnd('\u0000')

    private fun payload(input: InputStream, size: Long): ByteArray {
        if (size > 1 shl 20) throw IOException("Oversized tar metadata")
        val data = ByteArray(size.toInt())
        if (size > 0 && !readFully(input, data)) throw EOFException()
        skip(input, padding(size))
        return data
    }

    private fun padding(size: Long) = (512 - size % 512) % 512

    private fun text(b: ByteArray, at: Int, len: Int): String {
        var end = at
        while (end < at + len && b[end] != 0.toByte()) end++
        return String(b, at, end - at, Charsets.UTF_8)
    }

    private fun number(b: ByteArray, at: Int, len: Int): Long {
        if (b[at].toInt() and 0x80 != 0) return (at + 1 until at + len).fold(0L) { n, i -> (n shl 8) or (b[i].toLong() and 0xff) }
        return text(b, at, len).trim().ifEmpty { "0" }.toLong(8)
    }

    private fun copy(input: InputStream, out: java.io.OutputStream, size: Long) {
        val buf = ByteArray(64 * 1024)
        var left = size
        while (left > 0) {
            val n = input.read(buf, 0, minOf(left, buf.size.toLong()).toInt())
            if (n < 0) throw EOFException()
            out.write(buf, 0, n)
            left -= n
        }
    }

    private fun skip(input: InputStream, bytes: Long) = copy(input, Sink, bytes)

    private object Sink : java.io.OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }

    private fun readFully(input: InputStream, into: ByteArray): Boolean {
        var at = 0
        while (at < into.size) {
            val n = input.read(into, at, into.size - at)
            if (n < 0) { if (at == 0) return false else throw EOFException() }
            at += n
        }
        return true
    }
}
