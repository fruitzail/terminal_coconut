package app.coconut.core

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer

/**
 * The app's side of a Linux desktop: the VNC protocol (RFC 6143), over a private socket on the same phone.
 * Pictures come uncompressed, because here copying is cheaper than packing and unpacking.
 */
class Screen(input: InputStream, output: OutputStream) {
    private val from = DataInputStream(BufferedInputStream(input, 1 shl 16))
    private val to = DataOutputStream(output.buffered(256))

    var width = 0; private set
    var height = 0; private set
    /** Four bytes for each dot: red, green, blue and nothing. */
    var pixels = ByteArray(0); private set
    private var layout = byteArrayOf()
    /** The server only takes a new size after it has said that it can. */
    private var wanted: Pair<Int, Int>? = null

    init {
        val version = ByteArray(12).also(from::readFully).decodeToString()
        if (!version.startsWith("RFB 003.")) throw IOException("That is not a desktop")
        to.write("RFB 003.008\n".toByteArray()); to.flush()
        val kinds = ByteArray(from.readUnsignedByte()).also(from::readFully)
        if (1.toByte() !in kinds) throw IOException("The desktop wants a password")
        to.write(1); to.flush()
        if (from.readInt() != 0) throw IOException("The desktop refused")
        to.write(1); to.flush() // Others may look at the same time.
        val w = from.readUnsignedShort(); val h = from.readUnsignedShort()
        from.skipFully(16); from.skipFully(from.readInt())
        size(w, h)
        // 32 bits, 24 used, little end first, true color, 255 of each; red in the first byte, like an Android bitmap.
        to.write(byteArrayOf(0, 0, 0, 0, 32, 24, 0, 1, 0, -1, 0, -1, 0, -1, 0, 8, 16, 0, 0, 0))
        to.write(2); to.write(0); to.writeShort(ENCODINGS.size); ENCODINGS.forEach(to::writeInt)
        to.flush()
        ask(false)
    }

    private fun size(w: Int, h: Int) {
        if (w !in 1..16384 || h !in 1..16384 || w.toLong() * h > 64_000_000) throw IOException("That screen is too large")
        if (w != width || h != height) { width = w; height = h; pixels = ByteArray(w * h * 4) }
    }

    /** Waits for the next message. [copied] is called with what the desktop put on its clipboard. True if the picture changed. */
    fun next(copied: (String) -> Unit = {}): Boolean {
        when (val kind = from.readUnsignedByte()) {
            0 -> {
                from.readByte()
                val before = pixels
                repeat(from.readUnsignedShort()) {
                    val x = from.readUnsignedShort(); val y = from.readUnsignedShort(); val w = from.readUnsignedShort(); val h = from.readUnsignedShort()
                    when (val encoding = from.readInt()) {
                        RAW -> { inside(x, y, w, h); for (row in y until y + h) from.readFully(pixels, (row * width + x) * 4, w * 4) }
                        COPY -> copy(from.readUnsignedShort(), from.readUnsignedShort(), x, y, w, h)
                        SIZE -> size(w, h)
                        SIZES -> {
                            layout = ByteArray(from.readUnsignedByte().also { from.skipFully(3) } * 16).also(from::readFully)
                            if (y == 0) size(w, h)
                            wanted?.let { (w, h) -> wanted = null; resize(w, h) }
                        }
                        else -> throw IOException("Unknown picture $encoding")
                    }
                }
                // Everything, only after a new size: the answer to that names the size again.
                ask(pixels === before)
                return true
            }
            1 -> { from.skipFully(3); from.skipFully(from.readUnsignedShort() * 6) }
            2 -> Unit
            3 -> {
                from.skipFully(3)
                val n = from.readInt()
                if (n !in 0..4_000_000) throw IOException("Too much was copied")
                copied(ByteArray(n).also(from::readFully).toString(Charsets.ISO_8859_1))
            }
            else -> throw IOException("Unknown message $kind")
        }
        return false
    }

    private fun inside(x: Int, y: Int, w: Int, h: Int) { if (x + w > width || y + h > height) throw IOException("The picture is outside the screen") }

    private fun copy(fx: Int, fy: Int, x: Int, y: Int, w: Int, h: Int) {
        inside(x, y, w, h); inside(fx, fy, w, h)
        // From the side that is overwritten last, because the two places may overlap.
        for (i in if (fy < y) h - 1 downTo 0 else 0 until h) System.arraycopy(pixels, ((fy + i) * width + fx) * 4, pixels, ((y + i) * width + x) * 4, w * 4)
    }

    private fun ask(onlyChanges: Boolean) = send { write(3); write(if (onlyChanges) 1 else 0); writeInt(0); writeShort(width); writeShort(height) }

    private fun send(what: DataOutputStream.() -> Unit) = synchronized(to) { to.what(); to.flush() }

    /** [buttons]: 1 left, 2 middle, 4 right, 8 and 16 the wheel up and down, 32 and 64 left and right. */
    fun point(x: Int, y: Int, buttons: Int) = send { write(5); write(buttons); writeShort(x.coerceIn(0, width - 1)); writeShort(y.coerceIn(0, height - 1)) }

    fun key(symbol: Int, down: Boolean) = send { write(4); write(if (down) 1 else 0); writeShort(0); writeInt(symbol) }

    /** Presses and lets go of what types [text]. */
    fun type(text: String) { var i = 0; while (i < text.length) { val c = text.codePointAt(i); i += Character.charCount(c); symbol(c).let { key(it, true); key(it, false) } } }

    fun resize(w: Int, h: Int) {
        if (w == width && h == height) return
        if (layout.size < 16) { wanted = w to h; return }
        val first = ByteBuffer.wrap(layout)
        send { write(251); write(0); writeShort(w); writeShort(h); write(1); write(0); writeInt(first.getInt(0)); writeInt(0); writeShort(w); writeShort(h); writeInt(first.getInt(12)) }
    }

    companion object {
        private const val RAW = 0; private const val COPY = 1; private const val SIZE = -223; private const val SIZES = -308
        private val ENCODINGS = intArrayOf(COPY, RAW, SIZES, SIZE)

        /** X's name for a character. */
        fun symbol(c: Int) = when (c) { '\n'.code, '\r'.code -> 0xff0d; '\t'.code -> 0xff09; 8, 127 -> 0xff08; 27 -> 0xff1b; in 32..126, in 160..255 -> c; else -> 0x1000000 or c }

        private fun DataInputStream.skipFully(n: Int) { if (n !in 0..1_000_000) throw IOException("That is not a desktop"); readFully(ByteArray(n)) }
    }
}
