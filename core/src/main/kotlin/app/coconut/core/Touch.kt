package app.coconut.core

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Turns fingers into a mouse. Places are in dots of the desktop.
 *
 * Under the finger: a tap clicks there, moving drags, holding is the right button.
 * As a touchpad ([pad]): moving moves the pointer, a tap clicks where it is, a tap and then moving drags, and so does holding.
 * Both: two fingers scroll, and a tap with two is the right button.
 */
class Touch(private val slop: Float, private val out: (x: Float, y: Float, buttons: Int) -> Unit) {
    var pad = false
    var x = 0f; private set
    var y = 0f; private set
    /** The pointer stays inside this. */
    var width = 0f
    var height = 0f

    private var fingers = 0; private var most = 0
    private var fromX = 0f; private var fromY = 0f; private var lastX = 0f; private var lastY = 0f
    private var moved = false; private var used = false; private var dragging = false; private var again = false
    private var tapped = -1000L; private var tapX = 0f; private var tapY = 0f
    private var restX = 0f; private var restY = 0f

    /** A finger was put down or lifted, and [n] are left with their middle at [px], [py]. */
    fun fingers(n: Int, px: Float, py: Float, time: Long) {
        if (fingers == 0 && n > 0) { fromX = px; fromY = py; moved = false; used = false; most = 0; again = time - tapped < 300 }
        if (n > 1 && dragging) release()
        most = maxOf(most, n)
        if (n == 0 && fingers > 0) lifted(time)
        fingers = n; lastX = px; lastY = py
        if (n == 1 && most == 1) { fromX = px; fromY = py }
    }

    fun move(px: Float, py: Float) {
        if (fingers == 0 || used) return
        val dx = px - lastX; val dy = py - lastY
        if (!moved) {
            if (hypot(px - fromX, py - fromY) < slop && fingers == most && !(fingers > 1 && hypot(dx, dy) >= slop)) return
            moved = true; restX = 0f; restY = 0f
            if (most == 1 && !pad) { go(fromX, fromY); press(1) } else if (most == 1 && again) press(1)
        }
        lastX = px; lastY = py
        when {
            most > 1 -> if (fingers > 1) scroll(dx, dy)
            pad -> { go(x + dx * SPEED, y + dy * SPEED); out(x, y, if (dragging) 1 else 0) }
            else -> { go(px, py); out(x, y, 1) }
        }
    }

    /** A finger has rested for a while. True if that did something, so that the phone can buzz. */
    fun held(): Boolean {
        if (fingers != 1 || most != 1 || moved || used) return false
        if (pad) { moved = true; press(1) } else { used = true; go(fromX, fromY); click(4) }
        return true
    }

    fun cancel() { release(); fingers = 0; used = true }

    private fun lifted(time: Long) {
        if (dragging) return release()
        if (moved || used) return
        if (!pad) {
            // Two taps never land on the same dot, but a double click must.
            val near = time - tapped < 400 && abs(fromX - tapX) < slop * 2 && abs(fromY - tapY) < slop * 2
            if (near) go(tapX, tapY) else go(fromX, fromY)
        }
        click(when (most) { 1 -> 1; 2 -> 4; else -> 2 })
        if (most == 1) { tapped = time; tapX = x; tapY = y }
    }

    private fun scroll(dx: Float, dy: Float) {
        restX += dx; restY += dy
        // The page follows the fingers, as everywhere on a phone.
        while (abs(restY) >= STEP) { click(if (restY > 0) 8 else 16); restY -= if (restY > 0) STEP else -STEP }
        while (abs(restX) >= STEP) { click(if (restX > 0) 32 else 64); restX -= if (restX > 0) STEP else -STEP }
    }

    private fun go(px: Float, py: Float) { x = px.coerceIn(0f, maxOf(0f, width - 1)); y = py.coerceIn(0f, maxOf(0f, height - 1)) }
    private fun press(button: Int) { out(x, y, 0); out(x, y, button); dragging = true }
    private fun release() { if (dragging) { dragging = false; out(x, y, 0) } }
    private fun click(button: Int) { out(x, y, 0); out(x, y, button); out(x, y, 0) }

    private companion object { const val SPEED = 1.4f; const val STEP = 24f }
}
