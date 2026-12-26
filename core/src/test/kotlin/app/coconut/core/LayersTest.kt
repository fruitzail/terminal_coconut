package app.coconut.core

import java.io.ByteArrayOutputStream
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LayersTest {
    private fun tar(vararg files: Pair<String, String>, link: Pair<String, String>? = null) = ByteArrayOutputStream().also { out ->
        fun entry(name: String, type: Char, size: Int, target: String = "") = ByteArray(512).also { h ->
            name.toByteArray().copyInto(h); "0000755".toByteArray().copyInto(h, 100); size.toString(8).padStart(11, '0').toByteArray().copyInto(h, 124); h[156] = type.code.toByte(); target.toByteArray().copyInto(h, 157)
        }.let(out::write)
        link?.let { (n, t) -> entry(n, '2', 0, t) }
        files.forEach { (n, text) -> entry(n, '0', text.length); out.write(text.toByteArray()); out.write(ByteArray((512 - text.length % 512) % 512)) }
        out.write(ByteArray(1024))
    }.toByteArray().inputStream()

    @Test fun laterLayersReplaceAndTakeAway() {
        val root = Files.createTempDirectory("root")
        TarExtractor(root).extract(tar("etc/a" to "1", "etc/b" to "1", "var/x/1" to "1", "var/x/2" to "1"))
        TarExtractor(root).extract(tar("etc/.wh.a" to "", "etc/b" to "2", "var/x/.wh..wh..opq" to "", "var/x/3" to "3", "var/.wh.none" to ""))
        assertFalse(Files.exists(root.resolve("etc/a"))); assertEquals("2", Files.readString(root.resolve("etc/b")))
        assertEquals(listOf("3"), Files.list(root.resolve("var/x")).use { l -> l.map { it.fileName.toString() }.toList() })
    }

    @Test fun takingAwayStaysInside() {
        val outside = Files.createTempDirectory("outside"); Files.writeString(outside.resolve("keep"), "x")
        val root = Files.createTempDirectory("root")
        TarExtractor(root).extract(tar(link = "out" to outside.toString()))
        assertFailsWith<java.io.IOException> { TarExtractor(root).extract(tar("out/.wh.keep" to "")) }
        TarExtractor(root).extract(tar(".wh.out" to "", ".wh..." to ""))
        assertTrue(Files.exists(outside.resolve("keep"))); assertFalse(Files.exists(root.resolve("out"), java.nio.file.LinkOption.NOFOLLOW_LINKS))
    }

    @Test fun pacmanWithoutRoot() {
        val c = Pacman.configure("[options]\nHoldPkg = pacman\nCheckSpace\nDownloadUser = alpm\nSigLevel = Required\n[core]\nInclude = x\n")
        assertEquals("[options]\nDisableSandbox\nHoldPkg = pacman\nSigLevel = Required\n[core]\nInclude = x\n", c)
    }
}
