package app.coconut.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.text.InputType
import android.view.HapticFeedbackConstants
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PointerIcon
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.coconut.core.Screen
import app.coconut.core.Touch
import app.coconut.shell.Desktop
import kotlin.math.roundToInt

/** Shows a [Desktop] and passes fingers, mouse and keys on. [times]: how many of its dots fit in one dp, so more means smaller things. */
@SuppressLint("ViewConstructor")
class ScreenView(context: Context, private val desk: Desktop, private val held: () -> List<Int>, private val release: () -> Unit) : View(context) {
    var times = 1.3f
        set(v) { if (field != v) { field = v; fit() } }
    var pad: Boolean
        get() = touch.pad
        set(v) { touch.pad = v }

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val at = Matrix()
    private var scale = 1f
    private var left = 0f
    private var top = 0f
    /** Without the keyboard. */
    private var whole = 0
    private val slop = 8 * resources.displayMetrics.density
    private val touch = Touch(slop / 2) { x, y, b -> desk.point(x, y, b); if (keyboard) invalidate() }
    private val hold = Runnable { if (touch.held()) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
    private val keyboard get() = ViewCompat.getRootWindowInsets(this)?.isVisible(WindowInsetsCompat.Type.ime()) == true

    init { isFocusable = true; isFocusableInTouchMode = true; pointerIcon = PointerIcon.getSystemIcon(context, PointerIcon.TYPE_NULL); contentDescription = "${desk.kind.label} desktop" }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); desk.onPicture = { postInvalidateOnAnimation() }; requestFocus() }
    override fun onDetachedFromWindow() { desk.onPicture = null; removeCallbacks(hold); touch.cancel(); super.onDetachedFromWindow() }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { if (w != oldw || !keyboard || whole == 0) { whole = h; fit() } }

    private fun fit() { if (width > 0 && whole > 0) size(width, whole, resources.displayMetrics.density, times).let { (w, h) -> desk.resize(w, h) } }

    override fun onDraw(canvas: Canvas) {
        val p = desk.picture ?: return
        scale = minOf(width / p.width.toFloat(), maxOf(whole, height) / p.height.toFloat())
        touch.width = p.width.toFloat(); touch.height = p.height.toFloat()
        left = (width - p.width * scale) / 2
        val tall = p.height * scale
        // With the keyboard open there is less room, so the part around the pointer is shown.
        top = if (tall <= height + 1) (height - tall) / 2 else (height / 2 - touch.y * scale).coerceIn(height - tall, 0f)
        at.setScale(scale, scale); at.postTranslate(left, top)
        canvas.drawBitmap(p, at, paint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) { mouse(e, e.buttonState); return true }
        val gone = when (e.actionMasked) { MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> e.actionIndex; else -> -1 }
        val n = e.pointerCount - if (gone >= 0) 1 else 0
        var x = 0f; var y = 0f
        for (i in 0 until e.pointerCount) if (i != gone) { x += e.getX(i) / n; y += e.getY(i) / n }
        x = (x - left) / scale; y = (y - top) / scale
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                removeCallbacks(hold)
                if (e.actionMasked == MotionEvent.ACTION_DOWN) { requestFocus(); postDelayed(hold, 420) }
                touch.fingers(n, x, y, e.eventTime)
            }
            MotionEvent.ACTION_MOVE -> touch.move(x, y)
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(hold); touch.cancel() }
        }
        return true
    }

    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (!e.isFromSource(InputDevice.SOURCE_MOUSE)) return super.onGenericMotionEvent(e)
        if (e.actionMasked == MotionEvent.ACTION_SCROLL) {
            val v = e.getAxisValue(MotionEvent.AXIS_VSCROLL); val h = e.getAxisValue(MotionEvent.AXIS_HSCROLL)
            if (v != 0f) { mouse(e, 0, if (v > 0) 8 else 16); mouse(e, 0) }
            if (h != 0f) { mouse(e, 0, if (h < 0) 32 else 64); mouse(e, 0) }
        } else mouse(e, e.buttonState)
        return true
    }

    private fun mouse(e: MotionEvent, state: Int, more: Int = 0) {
        fun on(b: Int, bit: Int) = if (state and b != 0) bit else 0
        desk.point((e.x - left) / scale, (e.y - top) / scale, on(MotionEvent.BUTTON_PRIMARY, 1) or on(MotionEvent.BUTTON_TERTIARY, 2) or on(MotionEvent.BUTTON_SECONDARY, 4) or more)
    }

    // ---- keys

    fun showKeyboard() { requestFocus(); context.getSystemService(InputMethodManager::class.java).showSoftInput(this, 0) }

    fun type(text: String) { desk.type(text, held()); release() }
    fun tap(symbol: Int) { desk.tap(symbol, held()); release() }

    private val pressed = HashMap<Int, Int>()

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        val symbol = symbol(e) ?: return super.onKeyDown(code, e)
        // From the keyboard on the screen, where Ctrl and the others are buttons of ours.
        if (e.deviceId == KeyCharacterMap.VIRTUAL_KEYBOARD || e.flags and KeyEvent.FLAG_SOFT_KEYBOARD != 0) { tap(symbol); return true }
        pressed[code] = symbol; desk.key(symbol, true)
        return true
    }

    override fun onKeyUp(code: Int, e: KeyEvent): Boolean { pressed.remove(code)?.let { desk.key(it, false); return true }; return symbol(e) != null || super.onKeyUp(code, e) }

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(info: EditorInfo): InputConnection {
        info.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        info.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        return object : BaseInputConnection(this, false) {
            /** A word that the keyboard may still change. Only the difference is typed. */
            private var word = ""
            private fun change(to: String) {
                val same = word.commonPrefixWith(to).length
                repeat(word.codePointCount(same, word.length)) { desk.tap(BACKSPACE) }
                if (to.length > same) type(to.substring(same))
                word = to
            }
            override fun setComposingText(text: CharSequence, cursor: Int): Boolean { change(text.toString()); return true }
            override fun commitText(text: CharSequence, cursor: Int): Boolean { change(text.toString()); word = ""; return true }
            override fun finishComposingText(): Boolean { word = ""; return true }
            override fun deleteSurroundingText(before: Int, after: Int): Boolean { repeat(before) { desk.tap(BACKSPACE) }; repeat(after) { desk.tap(DELETE) }; return true }
            override fun performEditorAction(action: Int): Boolean { tap(ENTER); return true }
        }
    }

    companion object {
        const val BACKSPACE = 0xff08; const val DELETE = 0xffff; const val ENTER = 0xff0d; const val ESCAPE = 0xff1b; const val TAB = 0xff09
        const val LEFT = 0xff51; const val UP = 0xff52; const val RIGHT = 0xff53; const val DOWN = 0xff54
        const val CTRL = 0xffe3; const val ALT = 0xffe9; const val SUPER = 0xffeb

        /** How large the desktop is for a view of [w] by [h]. */
        fun size(w: Int, h: Int, density: Float, times: Float): Pair<Int, Int> {
            fun even(v: Int) = (v / density * times).roundToInt().coerceIn(320, 4096) / 2 * 2
            return even(w) to even(h)
        }

        private val KEYS = mapOf(
            KeyEvent.KEYCODE_DEL to BACKSPACE, KeyEvent.KEYCODE_FORWARD_DEL to DELETE, KeyEvent.KEYCODE_ENTER to ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER to 0xff8d,
            KeyEvent.KEYCODE_ESCAPE to ESCAPE, KeyEvent.KEYCODE_TAB to TAB, KeyEvent.KEYCODE_DPAD_LEFT to LEFT, KeyEvent.KEYCODE_DPAD_UP to UP, KeyEvent.KEYCODE_DPAD_RIGHT to RIGHT, KeyEvent.KEYCODE_DPAD_DOWN to DOWN,
            KeyEvent.KEYCODE_MOVE_HOME to 0xff50, KeyEvent.KEYCODE_MOVE_END to 0xff57, KeyEvent.KEYCODE_PAGE_UP to 0xff55, KeyEvent.KEYCODE_PAGE_DOWN to 0xff56, KeyEvent.KEYCODE_INSERT to 0xff63, KeyEvent.KEYCODE_MENU to 0xff67,
            KeyEvent.KEYCODE_SHIFT_LEFT to 0xffe1, KeyEvent.KEYCODE_SHIFT_RIGHT to 0xffe2, KeyEvent.KEYCODE_CTRL_LEFT to CTRL, KeyEvent.KEYCODE_CTRL_RIGHT to 0xffe4, KeyEvent.KEYCODE_CAPS_LOCK to 0xffe5,
            KeyEvent.KEYCODE_ALT_LEFT to ALT, KeyEvent.KEYCODE_ALT_RIGHT to 0xffea, KeyEvent.KEYCODE_META_LEFT to SUPER, KeyEvent.KEYCODE_META_RIGHT to 0xffec,
        ) + (0..11).associate { KeyEvent.KEYCODE_F1 + it to 0xffbe + it }

        /** X's name for a key, or null for one that belongs to the phone, such as volume. */
        fun symbol(e: KeyEvent): Int? = KEYS[e.keyCode] ?: e.getUnicodeChar(e.metaState and (KeyEvent.META_CTRL_MASK or KeyEvent.META_ALT_LEFT_ON or KeyEvent.META_ALT_ON or KeyEvent.META_META_MASK).inv())
            .takeIf { it > 0 }?.let(Screen::symbol)
    }
}
