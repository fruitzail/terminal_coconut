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
import androidx.compose.foundation.background
import app.coconut.shell.Desk
import app.coconut.shell.DeskState
import app.coconut.shell.Distro
import app.coconut.shell.Tool
import app.coconut.ui.page
import app.coconut.ui.DeskBar
import app.coconut.ui.DeskSize
import app.coconut.ui.DeskStatus
import app.coconut.ui.DesktopsGroup
import app.coconut.ui.Inside
import app.coconut.ui.ScreenView
import app.coconut.ui.ToolsGroup
import androidx.compose.foundation.layout.Arrangement
import app.coconut.shell.InstallState
import app.coconut.term.Look
import app.coconut.term.TermFont
import app.coconut.ui.AssistantContent
import app.coconut.ui.CoconutTheme
import app.coconut.ui.LookPanel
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

    private fun shot(name: String, dark: Boolean, hue: Int = 0, content: @Composable () -> Unit) {
        rule.setContent {
            CoconutTheme(hue, dark) {
                Surface(Modifier.fillMaxSize().page(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
                    content()
                }
            }
        }
        rule.waitForIdle()
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun start(states: Map<Distro, InstallState>, opened: (Distro) -> Unit = {}, cancelled: (Distro) -> Unit = {}): @Composable () -> Unit = { StartContent(states, Distro.KALI, opened, {}, cancelled, {}, {}, {}, {}) }

    @Test fun startFresh() {
        shot("start-light", false, content = start(mapOf(Distro.UBUNTU to InstallState.Missing, Distro.KALI to InstallState.Missing)))
        rule.onNodeWithText("Install").assertExists(); rule.onNodeWithText("Another Linux").assertExists()
    }

    @Test fun startInstalling() {
        var stopped: Distro? = null
        shot("start-installing", true, content = start(mapOf(Distro.UBUNTU to InstallState.Working("Unpacking", 0.62f), Distro.KALI to InstallState.Missing), cancelled = { stopped = it }))
        rule.onNodeWithText("Cancel").performClick(); assertEquals(Distro.UBUNTU, stopped)
    }

    @Test fun startReady() {
        var opened: Distro? = null
        shot("start-dark", true, content = start(mapOf(Distro.UBUNTU to InstallState.Missing, Distro.KALI to InstallState.Ready), { opened = it }))
        rule.onNodeWithText("New terminal").performClick()
        assertEquals(Distro.KALI, opened)
    }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi", fontScale = 2f) fun systemsLargeText() = shot("systems-large", false) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { app.coconut.ui.LinuxGroup(mapOf(Distro.KALI to InstallState.Ready, Distro.ARCH to InstallState.Failed("Stopped before it finished")), {}, {}, {}, {}) }
    }

    @Test fun desktopsAndSets() {
        var opened: Desk? = null; var chosen: Distro? = null
        shot("start-desktops", true) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(20.dp)) {
                Inside(listOf(Distro.KALI, Distro.ARCH, Distro.UBUNTU26), Distro.KALI) { chosen = it }
                DesktopsGroup({ it != Desk.LXQT }, Desk.XFCE, { opened = it }, {}, {})
                ToolsGroup(Distro.KALI) {}
            }
        }
        rule.onNodeWithText("Show").performClick(); assertEquals(Desk.XFCE, opened)
        rule.onNodeWithText("Arch Linux").performClick(); assertEquals(Distro.ARCH, chosen)
        rule.onNodeWithText("Kali's top 10").assertExists()
    }

    @Test fun setsFitTheLinux() {
        assertTrue(Tool.of(Distro.ARCH).none { "kali" in it.command }); assertTrue(Tool.BROWSER !in Tool.of(Distro.UBUNTU26))
        assertEquals(setOf("UBUNTU", "KALI"), Distro.entries.map { it.name }.toSet() intersect setOf("UBUNTU", "KALI"))
        assertEquals(1186 to 534, ScreenView.size(2400, 1080, 2.63f, 1.3f))
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xhdpi") fun deskBar() = shot("desk-bar", true) {
        Column(Modifier.fillMaxSize(), Arrangement.Bottom) { DeskBar(listOf(ScreenView.SUPER), DeskSize.NORMAL, false, true, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
    }

    @Test fun deskFailed() = shot("desk-failed", true) { Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) { DeskStatus(DeskState.Ended("The desktop did not start\nXvnc: command not found"), Desk.XFCE, {}, {}) } }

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
        shot("assistant-light", false) { AssistantContent(chat, null, false, true, "Ubuntu 24.04", {}, {}, { ran = true }, {}, {}, {}) }
        rule.onNodeWithText("Run anyway").performClick()
        assertTrue(ran)
    }

    @Test fun wallpaper() = shot("wallpaper", false, app.coconut.ui.WALLPAPER, start(mapOf(Distro.KALI to InstallState.Ready)))

    /** Every color must have its glow at the foot of the page. */
    private fun glows(hue: Int, dark: Boolean, name: String) {
        shot(name, dark, hue) {}; val b = android.graphics.BitmapFactory.decodeFile("build/screens/$name.png"); val foot = b.getPixel(b.width / 2 + 3, b.height - 6); val top = b.getPixel(b.width / 2 + 3, b.height / 4)
        val far = listOf(16, 8, 0).sumOf { kotlin.math.abs((foot shr it and 255) - (top shr it and 255)) }; org.junit.Assert.assertTrue("$name: $far", far > 40)
    }
    @Test fun glowOther() = glows(4, false, "glow-other")
    @Test fun glowOtherDark() = glows(2, true, "glow-other-dark")
    @Test fun glowWallpaper() = glows(app.coconut.ui.WALLPAPER, false, "glow-wallpaper")
    @Test fun glowWallpaperDark() = glows(app.coconut.ui.WALLPAPER, true, "glow-wallpaper-dark")
    @Test fun glowTinted() = glows(app.coconut.ui.OWN, false, "glow-tinted")

    @Test fun reading() = shot("reading", false) { AssistantContent(emptyList(), null, false, true, "Ubuntu 24.04", {}, {}, {}, {}, {}, {}, app.coconut.llm.SharedPage("Pineapple - Wikipedia", "text")) }

    @Test fun assistantDark() = shot("assistant-dark", true) { AssistantContent(chat, null, false, true, "Kali Linux", {}, {}, {}, {}, {}, {}, freedom = Freedom.FULL, who = "Foundation-Sec 1.1 8B, on this phone") }

    @Test fun blocks() {
        var used = ""
        shot("blocks", true) { Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { BlockList(listOf(Block("nmap -sT 10.0.0.5", "\u001b[31mFailed to resolve\u001b[0m\r\nQUITTING!\r\n", 1, 2300, false), Block("git status", "clean", 0, 40, false), Block("vim a", "\u001b[?1049h", 0, 61000, false)), true, { used = it }, {}) } }
        rule.onNodeWithText("Failed to resolve", substring = true).assertExists(); rule.onNodeWithText("Ask why").assertExists()
        rule.onNodeWithText("Use again").performClick(); assertEquals("nmap -sT 10.0.0.5", used)
    }

    @Test fun appearance() {
        val look = Look(rule.activity)
        shot("appearance-dark", true) { Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { LookPanel(look) } }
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

    private fun keys(name: String, wide: Boolean) {
        val sessions = app.coconut.term.Sessions(rule.activity, app.coconut.term.Look(rule.activity), { error("unused") }) {}
        shot(name, true) { Column { app.coconut.ui.Keys(sessions, app.coconut.ui.Modifiers(), androidx.compose.ui.graphics.Color.White, androidx.compose.ui.graphics.Color.Green, wide, false) {} } }
        listOf("esc", "tab", "ctrl", "more").forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithText("more").performClick(); rule.onNodeWithText("paste").assertExists()
    }

    @Test fun keysUpright() = keys("keys", false)

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2f) fun keysNarrowLargeText() = keys("keys-narrow-large", false)

    @Test @Config(qualifiers = "w800dp-h360dp-land-xhdpi") fun keysSideways() = keys("keys-land", true)

}
