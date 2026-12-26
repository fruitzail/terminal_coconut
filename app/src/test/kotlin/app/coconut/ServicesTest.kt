package app.coconut

import android.app.Application
import app.coconut.core.Server
import app.coconut.llm.Hub
import app.coconut.llm.Maker
import app.coconut.llm.Remote
import app.coconut.llm.Repo
import app.coconut.shell.Share
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ServicesTest {
    private fun read(m: Maker, text: String) = StringBuilder().also { b -> Remote(m, "", "x") { null }.read(text.lineSequence()) { b.append(it) } }.toString()

    @Test fun answersArriveInPieces() {
        assertEquals("Hello", read(Maker.GROQ, "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":null}}]}\n\ndata: {\"choices\":[{\"delta\":{\"content\":\"Hel\"}}]}\ndata: {\"choices\":[{\"delta\":{\"content\":\"lo\"},\"finish_reason\":null}]}\ndata: [DONE]"))
        assertEquals("Hi", read(Maker.CLAUDE, "event: x\ndata: {\"type\":\"message_start\"}\ndata: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"no\"}}\ndata: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"Hi\"}}\ndata: {\"type\":\"message_stop\"}"))
    }

    /** `rm -r /x/tmp` cut after `rm -r /x` is another command. */
    @Test fun aCutAnswerIsAnError() {
        listOf("data: {\"choices\":[{\"delta\":{\"content\":\"rm -r /x\"}}]}", "data: {\"error\":{\"message\":\"overloaded\"}}", "").forEach { t -> assertTrue(t, runCatching { read(Maker.OPENAI, t) }.isFailure) }
    }

    @Test fun requests() {
        val all = listOf("system" to "S", "user" to "a", "user" to "b")
        val c = Remote(Maker.CLAUDE, "", "m") { null }.body(all); assertEquals("S", c.getString("system")); assertEquals(2, c.getJSONArray("messages").length())
        assertEquals(3, Remote(Maker.GROQ, "", "m") { null }.body(all).getJSONArray("messages").length())
        assertTrue(runCatching { Remote(Maker.OWN, "http://example.com/v1", "") { "secret" }.models() }.exceptionOrNull()!!.message!!.contains("not sent"))
    }

    @Test fun huggingFace() {
        val sha = "a".repeat(64)
        assertEquals(listOf("a/B-GGUF"), Hub.repos("""[{"id":"a/B-GGUF","downloads":5,"gated":false},{"id":"a/C","gated":"manual"},{"id":"../x"}]""").map { it.id })
        fun f(p: String, mb: Int) = """{"path":"$p","size":${mb}000000,"lfs":{"oid":"$sha"}}"""
        val files = Hub.files(Repo("a/Bee-7B-GGUF", 0, 0), "[" + listOf(f("Bee-7B-Q2_K.gguf", 3000), f("Bee-7B.Q4_K_M.gguf", 4700), f("Bee-7B-IQ4_XS.gguf", 4200), f("Bee-Q8_0-00001-of-00002.gguf", 9000), f("mmproj-f16.gguf", 900), f("sub/unsloth.Q5_K_M.gguf", 5600), """{"path":"README.md","size":1}""").joinToString(",") + "]")
        assertEquals(listOf("Q2_K", "Q4_K_M", "IQ4_XS", "Q5_K_M"), files.map { it.detail })
        assertEquals("Bee-7B-unsloth.Q5_K_M.gguf", files.last().file); assertTrue(files.last().url!!.endsWith("/sub/unsloth.Q5_K_M.gguf"))
        assertEquals(listOf("IQ4_XS", "Q2_K", "Q4_K_M", "Q5_K_M"), Hub.sorted(files) { it.megabytes < 4500 }.map { it.detail })
    }

    /** Asks the real Hugging Face. Only with LIVE=1, so that a test never fails because of someone else's computer. */
    @Test fun huggingFaceLive() {
        org.junit.Assume.assumeTrue(System.getenv("LIVE") == "1")
        val found = Hub.search("cybersecurity", 6); assertTrue(found.size > 2)
        val files = found.take(4).map { r -> r.id to Hub.sorted(Hub.files(r)) { it.megabytes < 5500 }.map { "${it.detail} ${it.megabytes}" } }
        println("LIVE $files"); assertTrue(files.any { it.second.isNotEmpty() })
    }

    @Test fun serversAreKept() {
        val s = listOf(Server("a;b \"c\"", "me@x", 2222, true, false)); assertEquals(s, CoconutApp.readServers(CoconutApp.writeServers(s))); assertEquals(emptyList<Server>(), CoconutApp.readServers("nonsense"))
    }

    @Test fun shellSetupUnpacks() {
        val d = Share.dir(RuntimeEnvironment.getApplication())
        listOf("bin/checkpoint", "bin/coconut-hook", "bin/xdg-open").forEach { assertTrue(it, File(d, it).canExecute()) }
        listOf("zsh/.zshrc", "zsh/zsh-autosuggestions.zsh", "fsh/→chroma/-git.ch", "profile.sh", "claude.json").forEach { assertTrue(it, File(d, it).length() > 0) }
    }

    /** The marks reach the app, and what is kept is what the command printed. */
    @Test fun marksAndCapture() {
        val got = ArrayList<String>(); lateinit var e: TerminalEmulator; var raw = ""
        val out = object : TerminalOutput() {
            override fun write(data: ByteArray, offset: Int, count: Int) {}
            override fun titleChanged(oldTitle: String?, newTitle: String?) {}
            override fun onCopyTextToClipboard(text: String?) {}
            override fun onPasteTextFromClipboard() {}
            override fun onBell() {}
            override fun onColorsChanged() {}
            override fun onMark(code: Int, text: String) { got += "$code $text"; if (text == "C") e.startCapture(); if (text.startsWith("D")) raw = e.takeCapture().orEmpty() }
        }
        e = TerminalEmulator(out, 40, 10, 8, 16, 100, null)
        fun feed(s: String) = s.toByteArray().let { e.append(it, it.size) }
        feed("\u001b]133;A\u0007$ \u001b]633;E;ls é\u0007\u001b]133;C\u0007"); feed("\u001b[32mfé\u001b[0m\r\nb\r\n\u001b]133;D;2\u001b\\")
        assertEquals(listOf("133 A", "633 E;ls é", "133 C", "133 D;2"), got); assertEquals("fé\nb", app.coconut.core.Blocks.clean(raw))
        feed("\u001b]133;C\u0007" + "x".repeat(300_000)); assertTrue(e.isCaptureCut); assertTrue(e.takeCapture()!!.length <= 131_100)
    }
}
