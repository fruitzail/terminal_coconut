package app.coconut.shell

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class ImageSource(val url: String, val sha256: String, val token: String? = null, val size: Long = 0)

/** Finds the root filesystem of an image, as one or more archives to unpack over each other. The digest of each doubles as its checksum. */
object DockerHub {
    suspend fun rootfs(repo: String, tag: String): List<ImageSource> = withContext(Dispatchers.IO) {
        val token = JSONObject(get("https://auth.docker.io/token?service=registry.docker.io&scope=repository:$repo:pull")).getString("token")
        val base = "https://registry-1.docker.io/v2/$repo"
        val platforms = JSONObject(get("$base/manifests/$tag", token)).getJSONArray("manifests")
        val arm64 = (0 until platforms.length()).map(platforms::getJSONObject)
            .firstOrNull { it.getJSONObject("platform").getString("architecture") == ARCH } ?: throw IOException("No image for this phone is published")
        val layers = JSONObject(get("$base/manifests/${arm64.getString("digest")}", token)).getJSONArray("layers")
        (0 until layers.length()).map(layers::getJSONObject).map { l ->
            if (!l.getString("mediaType").endsWith("gzip")) throw IOException("The image layout has changed. Update Coconut.")
            val digest = l.getString("digest")
            ImageSource("$base/blobs/$digest", digest.removePrefix("sha256:"), token, l.getLong("size"))
        }
    }

    private fun get(url: String, token: String? = null): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 20_000
        conn.readTimeout = 20_000
        conn.setRequestProperty("Accept", TYPES)
        token?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
        try {
            if (conn.responseCode != 200) throw IOException("The image server answered ${conn.responseCode}")
            return conn.inputStream.reader().readText()
        } finally {
            conn.disconnect()
        }
    }

    private val ARCH = if (android.os.Build.SUPPORTED_ABIS.first() == "x86_64") "amd64" else "arm64"
    private const val TYPES = "application/vnd.oci.image.index.v1+json, application/vnd.docker.distribution.manifest.list.v2+json, " +
        "application/vnd.oci.image.manifest.v1+json, application/vnd.docker.distribution.manifest.v2+json, application/json"
}
