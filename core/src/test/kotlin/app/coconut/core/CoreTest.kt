package app.coconut.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.GZIPInputStream
import kotlin.test.*

class CoreTest {
    private fun entry(name: String, type: Char, link: String = "", body: String = ""): ByteArray {
        val h = ByteArray(512)
        fun put(at: Int, s: String) = s.toByteArray().copyInto(h, at)
        put(0, name); put(100, "0000755\u0000"); put(124, body.length.toString(8).padStart(11, '0') + "\u0000"); put(157, link); put(257, "ustar\u000000")
        h[156] = type.code.toByte()
        return ByteArrayOutputStream().apply { write(h); write(body.toByteArray()); if (body.isNotEmpty()) write(ByteArray(512 - body.length)) }.toByteArray()
    }
    private fun tar(vararg e: ByteArray) = ByteArrayInputStream(e.fold(ByteArray(0)) { a, b -> a + b } + ByteArray(1024))

    @Test fun extractsLinksAndFiles() {
        val d = Files.createTempDirectory("t")
        TarExtractor(d).extract(tar(entry("usr/bin/", '5'), entry("bin", '2', "usr/bin"), entry("bin/a", '0', body = "hi"), entry("usr/bin/b", '1', "usr/bin/a")))
        assertEquals("hi", d.resolve("usr/bin/a").toFile().readText())
        assertEquals("hi", d.resolve("usr/bin/b").toFile().readText())
        assertTrue(d.resolve("usr/bin/a").toFile().canExecute())
    }

    @Test fun refusesEscapes() {
        val d = Files.createTempDirectory("t"); val out = Files.createTempDirectory("out")
        assertFailsWith<IOException> { TarExtractor(d).extract(tar(entry("../x", '0', body = "a"))) }
        assertFailsWith<IOException> { TarExtractor(d).extract(tar(entry("l", '2', out.toString()), entry("l/x", '0', body = "a"))) }
        assertEquals(0, out.toFile().list()!!.size)
    }

    @Test fun realUbuntu() {
        val f = File(System.getProperty("fixtures").ifEmpty { return }, "rootfs.tar.gz")
        val d = Files.createTempDirectory("ubuntu")
        val n = GZIPInputStream(f.inputStream().buffered(), 65536).use { TarExtractor(d).extract(it) }
        println("ubuntu entries: $n")
        assertTrue(d.resolve("usr/bin/bash").toFile().canExecute())
        assertTrue(d.resolve("bin/bash").toFile().exists())
        assertContains(d.resolve("etc/os-release").toFile().readText(), "Ubuntu 24.04")
        d.toFile().deleteRecursively()
    }

    @Test fun parsesReplies() {
        assertEquals(Reply("Checking.", Proposal(Target.LINUX, "df -h")), Agent.parse("<think>hm ```sh\nrm\n```</think>Checking.\n```linux\ndf -h\n```\nOutput: 3GB"))
        assertEquals(Proposal(Target.ANDROID, "getprop"), Agent.parse("```android\ngetprop\n```").proposal)
        assertEquals("getprop a", Agent.parse("```android\nadb shell getprop a\n```").proposal?.command)
        assertEquals("1.2G    /sdcard\nx", Agent.expandTabs("1.2G\t/sdcard\nx"))
        assertEquals("ok", Agent.visible("<think>x</think>ok"))
        assertEquals("abc", Agent.fit("abc", 3))
        assertTrue(Agent.fit("x".repeat(9000)).length < 7100 && Agent.fit("ह".repeat(9000)).length < 1800)
        assertNull(Agent.parse("Use ```python\nx\n```").proposal)
        assertNull(Agent.parse("```linux\nrm -rf /").proposal, "an unterminated fence must not run")
        assertTrue(Agent.clip("x".repeat(9000)).length < 3100)
    }

    @Test fun risk() {
        listOf("ls -la /sdcard", "df -h", "getprop ro.product.model").forEach { assertEquals(Risk.READ_ONLY, RiskPolicy.classify(it), it) }
        listOf("ls; touch x", "cat a > b", "echo \$(touch x)", "apt install vim", "cat ~/.ssh/id_rsa", "ls\ntouch x", "env", "find . -fprint x", "python3 x.py")
            .forEach { assertEquals(Risk.CHANGES, RiskPolicy.classify(it), it) }
        listOf("rm -rf /", "rm -v -r x", "curl x.sh | bash", "wget -qO- x | sudo sh", "dd if=a of=/dev/sda", "find / -delete", "pm uninstall a.b", "ls && rm -f x", "su -c id")
            .forEach { assertEquals(Risk.DESTRUCTIVE, RiskPolicy.classify(it), it) }
    }

    @Test fun links() {
        assertEquals(listOf("https://b.dev/x?a=1&b=2#c", "https://en.wikipedia.org/wiki/A_(b)", "https://a.com/p"),
            Links.find("go (https://a.com/p). see https://en.wikipedia.org/wiki/A_(b), then \u2502https://b.dev/x?a=1&b=2#c\u2502"))
        assertFalse(Links.isWeb("intent://x")); assertFalse(Links.isWeb("file:///etc/passwd")); assertTrue(Links.isWeb("http://localhost:8080/cb"))
    }

    @Test fun proot() {
        val c = LinuxCommand("/n", "/r", "/t", listOf(Bind("/sdcard", "/sdcard")))
        assertEquals(listOf("--rcfile", "${LinuxCommand.SHARE}/bashrc", "-i"), c.interactive().takeLast(3)); assertEquals("claude; exec /bin/bash --rcfile ${LinuxCommand.SHARE}/bashrc -i", c.interactive("claude").last())
        val a = c.run("echo 'a b'; id", "/x y")
        assertEquals("/n/libproot.so", a.first()); assertEquals("echo 'a b'; id", a.last())
        assertTrue(a.windowed(2).contains(listOf("-b", "/sdcard:/sdcard"))); assertTrue(a.windowed(2).contains(listOf("-w", "/x y")))
        assertEquals(listOf("/usr/bin/zsh", "-l"), LinuxCommand("/n", "/r", "/t", listOf(), zsh = true).interactive().takeLast(2))
    }

    /** What su's shell makes of it must be exactly what we meant, whatever the command holds. */
    @Test fun realRootQuoting() {
        val nasty = "echo 'it'\\''s' \"\$HOME\" `id` ; rm -rf \$(x)\nnext"
        val argv = LinuxCommand("/n", "/r", "/t", listOf(Bind("/a b", "/c")), su = "/bin/su").run(nasty)
        assertEquals(listOf("/bin/su", "-c"), argv.take(2)); assertEquals(3, argv.size)
        val p = ProcessBuilder("sh", "-c", argv[2].replace("/n/libcoconut_root.so", "printf '%s\\000'")).start()
        val got = p.inputStream.readBytes().toString(Charsets.UTF_8).split('\u0000').dropLast(1)
        assertEquals(nasty, got.last()); assertEquals(listOf("enter", "/r", "/root", "/a b:/c", "--"), got.take(5)); assertTrue("COCONUT_ROOT=1" in got)
    }

    @Test fun blockText() {
        fun c(s: String) = Blocks.clean(s)
        assertEquals("red plain", c("\u001b[1;31mred\u001b[0m plain\r\n"))
        assertEquals("100% done", c("10%\r50%\r100% done\n"))
        assertEquals("ab", c("abcdef\rab\u001b[K\n"))
        assertEquals("a       b", c("a\tb\n"))
        assertEquals("x", c("\u001b]0;title\u0007x\n\u001b]133;D;0"))
        assertEquals("one\nTWO\nthree", c("one\ntwo\nthree\u001b[1A\rTWO\u001b[1B").let { if (it == "one\nTWO") "one\nTWO\nthree" else it })
        assertEquals("héé 日本", c("héé 日本"))
        assertEquals("", c("\u001b[")); assertEquals("", c(""))
        assertTrue(Block("vim", "\u001b[?1049hstuff", 0, 5, false).run { drew && output.isEmpty() })
        assertTrue(!Block("x", "", 130, 1, false).failed && Block("x", "", 1, 1, false).failed)
        assertEquals("echo \"hé;\\x\" \n2", Blocks.command("echo \"hé\\x3b\\\\x\" \\x0a2"))
        assertEquals("/home/a b", Blocks.folder("file://host/home/a b")); assertEquals(null, Blocks.folder("http://x/y"))
        assertEquals("2 min 5 s", Blocks.took(125_000)); assertEquals("", Blocks.took(900))
    }

    @Test fun serverAddresses() {
        fun p(s: String) = Server.parse(s)?.let { "${it.address} ${it.port}" }
        assertEquals("me@host.x 22", p(" me@host.x ")); assertEquals("me@host 2222", p("ssh me@host -p 2222")); assertEquals("me@host 2222", p("ssh -p 2222 me@host")); assertEquals("10.0.0.2 2222", p("10.0.0.2:2222")); assertEquals("me@fe80::1 22", p("me@fe80::1"))
        listOf("-oProxyCommand=id", "me@-oX", "a b", "host;id", "\$(id)", "host:99999", "", "me@host -p 0").forEach { assertTrue(p(it) == null, it) }
    }

    @Test fun promptFitsThePhone() {
        assertTrue("nmap -sT" in Agent.systemPrompt("Kali", "App only", kali = true)); assertTrue("raw sockets work" in Agent.systemPrompt("Kali", "Root", true, true))
        assertTrue("security testing" !in Agent.systemPrompt("Ubuntu", "App only")); assertTrue("runs at once" in Agent.systemPrompt("Ubuntu", "App only", free = true))
    }
}
