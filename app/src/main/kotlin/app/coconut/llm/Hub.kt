package app.coconut.llm

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A repository on Hugging Face that holds GGUF models. */
data class Repo(val id: String, val downloads: Int, val likes: Int) {
    val name get() = id.substringAfter('/').removeSuffix("-GGUF").removeSuffix("-gguf")
    val by get() = id.substringBefore('/')
}

/** Searches Hugging Face. Blocking. Nothing about the user is sent but the words they typed. */
object Hub {
    /** Only models of at most [billions] numbers: the most popular ones are made for computers and would never fit. */
    fun search(words: String, billions: Int): List<Repo> = repos(get("https://huggingface.co/api/models?filter=gguf&sort=downloads&limit=40&num_parameters=max:${billions}B&search=" + URLEncoder.encode(words.trim(), "UTF-8")))

    internal fun repos(json: String): List<Repo> = JSONArray(json).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        // Some ask to sign in and accept terms first, which can't be done here.
        .filter { it.opt("gated").let { g -> g == null || g == false || g == JSONObject.NULL } && Regex("\\w[\\w.-]*/\\w[\\w.-]*").matches(it.optString("id")) }
        .map { Repo(it.getString("id"), it.optInt("downloads"), it.optInt("likes")) }

    fun files(repo: Repo): List<Model> = files(repo, get("https://huggingface.co/api/models/${repo.id}/tree/main?recursive=true"))

    internal fun files(repo: Repo, json: String): List<Model> = JSONArray(json).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.mapNotNull { f ->
        val path = f.optString("path"); val sha = f.optJSONObject("lfs")?.optString("oid").orEmpty()
        val low = path.lowercase()
        // Parts of a split model, image readers and importance data are no use alone.
        if (!low.endsWith(".gguf") || Regex("-\\d{5}-of-\\d{5}|mmproj|imatrix").containsMatchIn(low) || sha.length != 64) return@mapNotNull null
        val file = path.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_").let { if (it.startsWith(repo.name.take(6), true)) it else "${repo.name}-$it" }
        val kind = kind(path)
        Model(file, repo.name, kind ?: "GGUF", (f.optLong("size") / 1_000_000).toInt(), "https://huggingface.co/${repo.id}/resolve/main/" + path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }, sha)
    }

    /** Q4_K_M and the like: how much was thrown away to make it small. */
    fun kind(file: String) = Regex("(IQ\\d_[A-Z0-9]+|Q\\d_K_[A-Z]+|Q\\d_K|Q\\d_\\d|BF16|F16|F32)", RegexOption.IGNORE_CASE).findAll(file).lastOrNull()?.value?.uppercase()

    /** Best first for a phone: the usual middle way, then what is a little better or smaller. */
    private val ORDER = listOf("Q4_K_M", "Q4_K", "Q5_K_M", "Q4_K_S", "Q4_0", "IQ4_XS", "Q5_K_S", "Q6_K", "Q3_K_M", "Q3_K_L", "Q8_0", "IQ3_M", "Q3_K_S", "Q2_K")
    fun sorted(files: List<Model>, fits: (Model) -> Boolean) = files.sortedWith(compareBy({ !fits(it) }, { ORDER.indexOf(it.detail).let { i -> if (i < 0) 99 else i } }, { it.megabytes }))

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 20_000
        try {
            if (c.responseCode != 200) throw IOException("Hugging Face answered ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }
}
