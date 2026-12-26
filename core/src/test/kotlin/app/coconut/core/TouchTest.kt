package app.coconut.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TouchTest {
    private val did = mutableListOf<String>()
    private fun touch(pad: Boolean = false) = Touch(10f) { x, y, b -> did += "${x.toInt()},${y.toInt()},$b" }.also { it.width = 1000f; it.height = 500f; it.pad = pad }

    @Test fun tapClicksThereAndTwoMakeADoubleClick() {
        val t = touch()
        t.fingers(1, 50f, 60f, 0); t.fingers(0, 0f, 0f, 80)
        t.fingers(1, 57f, 64f, 200); t.fingers(0, 0f, 0f, 260)
        assertEquals(listOf("50,60,0", "50,60,1", "50,60,0", "50,60,0", "50,60,1", "50,60,0"), did)
    }

    @Test fun movingDragsFromWhereItBegan() {
        val t = touch()
        t.fingers(1, 50f, 60f, 0); t.move(55f, 60f); t.move(90f, 60f); t.move(2000f, 60f); t.fingers(0, 0f, 0f, 500)
        assertEquals(listOf("50,60,0", "50,60,1", "90,60,1", "999,60,1", "999,60,0"), did)
    }

    @Test fun holdingIsTheRightButtonOnce() {
        val t = touch()
        t.fingers(1, 50f, 60f, 0); assertTrue(t.held()); assertFalse(t.held()); t.move(200f, 60f); t.fingers(0, 0f, 0f, 900)
        assertEquals(listOf("50,60,0", "50,60,4", "50,60,0"), did)
    }

    @Test fun twoFingers() {
        val t = touch()
        t.fingers(1, 50f, 60f, 0); t.fingers(2, 100f, 100f, 20); t.fingers(1, 50f, 60f, 60); t.fingers(0, 0f, 0f, 70)
        assertEquals(1, did.count { it.endsWith(",4") }); did.clear()
        t.fingers(1, 50f, 60f, 1000); t.fingers(2, 100f, 100f, 1010); t.move(100f, 130f); t.move(100f, 150f); t.fingers(1, 50f, 60f, 1100); t.move(60f, 90f); t.fingers(0, 0f, 0f, 1200)
        assertEquals(2, did.count { it.endsWith(",8") }); assertEquals(0, did.count { it.endsWith(",1") || it.endsWith(",4") })
    }

    @Test fun touchpad() {
        val t = touch(true)
        t.fingers(1, 500f, 400f, 0); t.move(520f, 400f); t.fingers(0, 0f, 0f, 300)
        assertEquals(listOf("28,0,0"), did); did.clear()
        t.fingers(1, 10f, 10f, 1000); t.fingers(0, 0f, 0f, 1050)
        assertEquals(listOf("28,0,0", "28,0,1", "28,0,0"), did); did.clear()
        t.fingers(1, 10f, 10f, 1150); t.move(30f, 10f); t.fingers(0, 0f, 0f, 1500)
        assertEquals(listOf("28,0,0", "28,0,1", "56,0,1", "56,0,0"), did)
    }
}
