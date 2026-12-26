package app.coconut

import android.app.Application
import app.coconut.core.TarExtractor
import app.coconut.shell.Distro
import app.coconut.shell.DockerHub
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.zip.GZIPInputStream

/** With LIVE=1: every image still exists, and those named in IMAGES (ids with commas between) are fetched and unpacked with all their layers. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ImagesTest {
    @Test fun images() = runBlocking {
        assumeTrue(System.getenv("LIVE") == "1")
        val whole = System.getenv("IMAGES").orEmpty().split(',')
        Distro.entries.filter { it.image.isNotEmpty() }.forEach { d ->
            val (repo, tag) = d.image.split(':')
            val layers = DockerHub.rootfs(repo, tag)
            println("LIVE ${d.id}: ${layers.size} layers, ${layers.sumOf { it.size } / 1_000_000} MB")
            assertTrue(layers.isNotEmpty() && layers.sumOf { it.size } > 10_000_000)
            if (d.id !in whole) return@forEach
            val root = Files.createTempDirectory(d.id)
            layers.forEach { l ->
                val file = File(root.toString() + ".tar.gz")
                Downloader.fetch(l.url, file, l.sha256, l.token) {}
                GZIPInputStream(file.inputStream().buffered(), 1 shl 16).use { TarExtractor(root).extract(it) }
                file.delete()
            }
            listOf("usr/bin/bash", "usr/bin/env", "etc/os-release", if (d.pacman) "usr/bin/pacman" else "usr/bin/apt-get").forEach { assertTrue("$it in ${d.id}", Files.exists(root.resolve(it), NOFOLLOW_LINKS)) }
            println("LIVE ${d.id}: " + Files.readAllLines(root.resolve("usr/lib/os-release")).first { it.startsWith("PRETTY") } + ", bash is " + if (Files.readAllBytes(root.resolve("usr/bin/bash").toRealPath())[18] == 0xb7.toByte()) "arm64" else "other")
            Files.walk(root).use { s -> s.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
        }
    }
}
