package app.coconut.core

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.net.UnixDomainSocketAddress
import java.nio.channels.Channels
import java.nio.channels.SocketChannel
import javax.imageio.ImageIO
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ScreenTest {
    /** What a server says, up to and including a screen of [w] by [h]. */
    private fun server(w: Int, h: Int, more: DataOutputStream.() -> Unit) = ByteArrayOutputStream().also { b ->
        DataOutputStream(b).apply { writeBytes("RFB 003.008\n"); write(1); write(1); writeInt(0); writeShort(w); writeShort(h); write(ByteArray(16)); writeInt(1); writeBytes("x"); more() }
    }.toByteArray()

    private fun DataOutputStream.rect(x: Int, y: Int, w: Int, h: Int, kind: Int) { writeShort(x); writeShort(y); writeShort(w); writeShort(h); writeInt(kind) }

    private fun open(bytes: ByteArray, sent: ByteArrayOutputStream = ByteArrayOutputStream()) = Screen(ByteArrayInputStream(bytes), sent)

    @Test fun drawsAndCopies() {
        val s = open(server(3, 2) {
            write(0); write(0); writeShort(2)
            rect(0, 0, 3, 1, 0); write(ByteArray(12) { it.toByte() })
            rect(1, 0, 2, 1, 1); writeShort(0); writeShort(0) // Overlaps itself.
        })
        assertTrue(s.next())
        assertEquals(listOf(0, 1, 2, 3, 0, 1, 2, 3, 4, 5, 6, 7), s.pixels.take(12).map { it.toInt() })
    }

    @Test fun newSize() {
        val sent = ByteArrayOutputStream()
        val s = open(server(4, 4) { write(0); write(0); writeShort(1); rect(1, 0, 8, 6, -308); write(1); write(ByteArray(3)); writeInt(7); write(ByteArray(12)) }, sent)
        s.resize(20, 10) // Before the server said that it can: kept until then.
        s.next()
        assertEquals(8 to 6, s.width to s.height)
        assertTrue(sent.toByteArray().toList().windowed(8).any { it == listOf<Byte>(-5, 0, 0, 20, 0, 10, 1, 0) })
    }

    @Test fun refusesNonsense() {
        assertFailsWith<IOException> { open(server(3, 2) { write(0); write(0); writeShort(1); rect(2, 0, 3, 1, 0) }).next() }
        assertFailsWith<IOException> { open(server(0, 9) {}) }
        assertFailsWith<IOException> { open(server(3, 3) { write(3); write(ByteArray(3)); writeInt(-5) }).next() }
        assertFailsWith<IOException> { open("HTTP/1.1 400".toByteArray()) }
    }

    @Test fun symbols() = assertEquals(listOf(0x61, 0xff0d, 0xe9, 0x1000905, 0x101f600), listOf('a'.code, 10, 0xe9, 0x905, 0x1f600).map(Screen::symbol))

    /** With SCREEN=socket,picture.png,steps: looks at a real desktop. A step is wait:ms, click:x:y, right:x:y, type:text, key:hex or size:w:h. */
    @Test fun realDesktop() {
        val (socket, picture, steps) = (System.getenv("SCREEN") ?: return).split(',', limit = 3)
        SocketChannel.open(UnixDomainSocketAddress.of(socket)).use { c ->
            val s = Screen(Channels.newInputStream(c), Channels.newOutputStream(c))
            var frames = 0
            thread(isDaemon = true) { runCatching { while (true) if (s.next()) frames++ }.onFailure { println("ended: $it") } }
            steps.split(',').forEach { step ->
                val p = step.split(':')
                when (p[0]) {
                    "wait" -> Thread.sleep(p[1].toLong())
                    "click", "right" -> { val (x, y) = p.drop(1).map(String::toInt); s.point(x, y, 0); s.point(x, y, if (p[0] == "click") 1 else 4); Thread.sleep(60); s.point(x, y, 0) }
                    "type" -> { s.type(p[1]); s.key(0xff0d, true); s.key(0xff0d, false) }
                    "key" -> { s.key(p[1].toInt(16), true); s.key(p[1].toInt(16), false) }
                    "size" -> s.resize(p[1].toInt(), p[2].toInt())
                }
            }
            val image = BufferedImage(s.width, s.height, BufferedImage.TYPE_INT_RGB)
            for (i in 0 until s.width * s.height) image.setRGB(i % s.width, i / s.width, (s.pixels[i * 4].toInt() and 255 shl 16) or (s.pixels[i * 4 + 1].toInt() and 255 shl 8) or (s.pixels[i * 4 + 2].toInt() and 255))
            ImageIO.write(image, "png", File(picture))
            println("LIVE $frames pictures, ${s.width} by ${s.height}")
        }
    }
}
