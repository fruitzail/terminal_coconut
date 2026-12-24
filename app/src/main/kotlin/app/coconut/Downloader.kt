package app.coconut

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

object Downloader {
    /** Resumes a partial file, verifies SHA-256, and only then moves it to [dest]. */
    suspend fun fetch(url: String, dest: File, sha256: String, token: String? = null, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        dest.parentFile!!.mkdirs()
        val part = File(dest.path + ".part")
        val conn = open(url, token).apply {
            if (part.length() > 0) setRequestProperty("Range", "bytes=${part.length()}-")
        }
        try {
            val code = conn.responseCode
            // 416 means the partial file already holds everything; the hash check decides.
            if (code != 416) {
                if (code != 200 && code != 206) throw IOException("The server answered $code")
                val resumed = code == 206
                var done = if (resumed) part.length() else 0L
                val total = done + conn.contentLengthLong
                if (conn.contentLengthLong > dest.parentFile!!.usableSpace) throw IOException("Not enough free storage")
                FileOutputStream(part, resumed).use { out ->
                    conn.inputStream.use { input ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) onProgress(done.toFloat() / total)
                        }
                    }
                }
                if (total > 0 && done < total) throw IOException("The connection dropped. Try again to resume.")
            }
        } finally {
            conn.disconnect()
        }
        if (hash(part) != sha256) { part.delete(); throw IOException("The download was corrupted. Try again.") }
        if (!part.renameTo(dest)) throw IOException("Could not save the file")
    }

    /** Follows redirects by hand so [token] goes only to the first host, never to the CDN behind it. */
    private fun open(url: String, token: String?): HttpURLConnection {
        fun connect(u: String) = (URL(u).openConnection() as HttpURLConnection).apply { connectTimeout = 20_000; readTimeout = 30_000 }
        if (token == null) return connect(url)
        val first = connect(url)
        first.instanceFollowRedirects = false
        first.setRequestProperty("Authorization", "Bearer $token")
        val location = first.getHeaderField("Location")
        first.disconnect()
        return connect(location ?: throw IOException("The image server answered ${first.responseCode}"))
    }

    private fun hash(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(1 shl 20)
        file.inputStream().use { while (true) { val n = it.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
