package app.coconut.core

import kotlin.test.Test
import kotlin.test.assertEquals

class HearingTest {
    @Test fun aSpokenCommandIsOneLineWithoutAFullStop() {
        assertEquals("list all files", Dictation.command("List all files."))
        assertEquals("git status", Dictation.command(" Git\n status. "))
        assertEquals("GRUB_TIMEOUT=5", Dictation.command("GRUB_TIMEOUT=5"))
    }
}
