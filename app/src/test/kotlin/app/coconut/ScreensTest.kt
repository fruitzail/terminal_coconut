package app.coconut

import android.app.Application
import android.graphics.Bitmap
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.coconut.core.Proposal
import app.coconut.core.Risk
import app.coconut.core.Target
import app.coconut.llm.Item
import app.coconut.llm.Status
import app.coconut.shell.Distro
import app.coconut.shell.InstallState
import app.coconut.term.Look
import app.coconut.term.TermFont
import app.coconut.ui.AssistantContent
import app.coconut.ui.CoconutTheme
import app.coconut.ui.LookPanel
import app.coconut.ui.Page
import app.coconut.ui.Bar
import app.coconut.ui.BlockList
import app.coconut.core.Block
import app.coconut.llm.Freedom
import app.coconut.ui.StartContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Renders each screen on the JVM. Images land in build/screens for review. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h890dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun shot(name: String, dark: Boolean, page: Page?, hue: Int = 0, content: @Composable () -> Unit) {
        rule.setContent {
            CoconutTheme(hue, dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column { Box(Modifier.weight(1f)) { content() }; if (page != null) Bar(null, 0, false, {}, {}, {}) }
                }
            }
        }
        rule.waitForIdle()
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun startFresh() = shot("start-light", false, Page.TERMINAL) {
        StartContent(mapOf(Distro.UBUNTU to InstallState.Working("Unpacking", 0.62f), Distro.KALI to InstallState.Missing), false, {}, {}, {}, {}, {})
    }

    @Test fun startReady() {
        var opened: Distro? = null
        shot("start-dark", true, Page.TERMINAL) {
            StartContent(mapOf(Distro.UBUNTU to InstallState.Missing, Distro.KALI to InstallState.Ready), true, { opened = it }, {}, {}, {}, {})
        }
        rule.onNodeWithText("Claude Code").assertExists()
        rule.onAllNodes(androidx.compose.ui.test.hasText("Open"))[0].performClick()
        assertEquals(Distro.KALI, opened)
    }

    private val chat = listOf(
        Item.User("What is using my storage?"),
        Item.Bot("I'll check the largest folders first."),
        Item.Command(Proposal(Target.LINUX, "du -sh /sdcard/* | sort -h"), Risk.CHANGES, Status.DONE, "1.2G\t/sdcard/Download\n8.4G\t/sdcard/DCIM\n14G\t/sdcard/Movies"),
        Item.Bot("Movies is the largest at 14 GB. I can clear old downloads if you want."),
        Item.User("Yes"),
        Item.Command(Proposal(Target.LINUX, "rm -r /sdcard/Download/*.apk"), Risk.DESTRUCTIVE, Status.WAITING),
    )

    @Test fun assistantLight() {
        var ran = false
        shot("assistant-light", false, null) { AssistantContent(chat, null, false, true, "Ubuntu 24.04", {}, {}, { ran = true }, {}, {}, {}) }
        rule.onNodeWithText("Run anyway").performClick()
        assertTrue(ran)
    }

    @Test fun wallpaper() = shot("wallpaper", false, Page.TERMINAL, app.coconut.ui.WALLPAPER) {
        StartContent(mapOf(Distro.UBUNTU to InstallState.Working("Unpacking", 0.62f), Distro.KALI to InstallState.Ready), true, {}, {}, {}, {}, {})
    }

    @Test fun reading() = shot("reading", false, null) { AssistantContent(emptyList(), null, false, true, "Ubuntu 24.04", {}, {}, {}, {}, {}, {}, app.coconut.llm.SharedPage("Pineapple - Wikipedia", "text")) }

    @Test fun assistantDark() = shot("assistant-dark", true, null) { AssistantContent(chat, null, false, true, "Kali Linux", {}, {}, {}, {}, {}, {}, freedom = Freedom.FULL, who = "Foundation-Sec 1.1 8B, on this phone") }

    @Test fun blocks() {
        var used = ""
        shot("blocks", true, null) { Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { BlockList(listOf(Block("nmap -sT 10.0.0.5", "\u001b[31mFailed to resolve\u001b[0m\r\nQUITTING!\r\n", 1, 2300, false), Block("git status", "clean", 0, 40, false), Block("vim a", "\u001b[?1049h", 0, 61000, false)), true, { used = it }, {}) } }
        rule.onNodeWithText("Failed to resolve", substring = true).assertExists(); rule.onNodeWithText("Ask why").assertExists()
        rule.onNodeWithText("Use again").performClick(); assertEquals("nmap -sT 10.0.0.5", used)
    }

    @Test fun appearance() {
        val look = Look(rule.activity)
        shot("appearance-dark", true, null) { Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { LookPanel(look) } }
        rule.onNodeWithText("VT323").performClick()
        assertEquals(TermFont.VT323, look.font)
        assertEquals(TermFont.VT323, Look(rule.activity).font)
    }

    /** Every bundled font must load for real; a silent fallback would look like the setting does nothing. */
    @Test fun fontsLoad() {
        val look = Look(rule.activity)
        val bundled = TermFont.entries.filter { it.asset != null }
        assertEquals(bundled.size, bundled.map { look.typeface(it) }.filter { it != android.graphics.Typeface.MONOSPACE }.distinct().size)
        assertEquals(16, Look.PALETTES.map { it.colors.size }.distinct().single())
    }
}
