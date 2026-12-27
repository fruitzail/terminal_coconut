package app.coconut.llm

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Who can answer, with the user's own key. */
enum class Maker(val label: String, val detail: String, val base: String, val keys: String = "") {
    GEMINI("Gemini", "Free to start. A key from Google, no card needed", "https://generativelanguage.googleapis.com/v1beta/openai", "https://aistudio.google.com/apikey"),
    GROQ("Groq", "Free to start, and quick", "https://api.groq.com/openai/v1", "https://console.groq.com/keys"),
    CLAUDE("Claude", "With an API key from Anthropic", "https://api.anthropic.com/v1", "https://platform.claude.com/settings/keys"),
    OPENAI("OpenAI", "With an API key. A ChatGPT plan doesn't include one", "https://api.openai.com/v1", "https://platform.openai.com/api-keys"),
    OPENROUTER("OpenRouter", "One key for many models", "https://openrouter.ai/api/v1", "https://openrouter.ai/settings/keys"),
    HUGGINGFACE("Hugging Face", "Open models on their computers", "https://router.huggingface.co/v1", "https://huggingface.co/settings/tokens"),
    GROK("Grok", "With an API key from xAI", "https://api.x.ai/v1", "https://console.x.ai"),
    DEEPSEEK("DeepSeek", "With an API key from DeepSeek", "https://api.deepseek.com", "https://platform.deepseek.com/api_keys"),
    MISTRAL("Mistral", "With an API key from Mistral", "https://api.mistral.ai/v1", "https://console.mistral.ai/api-keys"),
    OWN("Your own server", "Ollama, LM Studio, llama.cpp or anything that speaks like OpenAI", "http://127.0.0.1:11434/v1");
    /** Its model that turns speech into text. Gemini's own model does it. */
    val ears get() = when (this) { GROQ -> "whisper-large-v3"; OPENAI -> "gpt-4o-transcribe"; MISTRAL -> "voxtral-mini-latest"; else -> null }
}

/** Talks to a maker over the network. Blocking; [stop] may come from any thread. */
class Remote(val maker: Maker, private val base: String, val model: String, private val bearer: () -> String?) {
    @Volatile private var open: HttpURLConnection? = null
    fun stop() { runCatching { open?.disconnect() } }

    /** Gives each piece of the answer to [onText] as it comes. Fails if the answer is cut: half a command must never run. */
    fun ask(messages: List<Pair<String, String>>, onText: (String) -> Unit) {
        val c = connect(if (maker == Maker.CLAUDE) "$base/messages" else "$base/chat/completions")
        try {
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body(messages).toString().toByteArray()) }
            check(c)
            c.inputStream.bufferedReader().useLines { read(it, onText) }
        } finally { c.disconnect(); open = null }
    }

    /** Blocking. What was said in a WAV file. The model given to this brain must be one that hears. */
    fun hear(wav: ByteArray, words: String = ""): String {
        if (maker == Maker.GEMINI) return listenTo(wav)
        val line = "coconut" + java.util.UUID.randomUUID().toString().replace("-", "")
        fun field(name: String, value: String) = "--$line\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n"
        val head = (field("model", model) + (if (words.isEmpty() || maker == Maker.MISTRAL) "" else field("prompt", words)) + "--$line\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\nContent-Type: audio/wav\r\n\r\n").toByteArray()
        val tail = "\r\n--$line--\r\n".toByteArray()
        val c = connect("$base/audio/transcriptions")
        try {
            c.requestMethod = "POST"; c.doOutput = true; c.readTimeout = 40_000
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$line")
            c.setFixedLengthStreamingMode(head.size + wav.size + tail.size)
            c.outputStream.use { it.write(head); it.write(wav); it.write(tail) }
            check(c)
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optString("text").trim()
        } finally { c.disconnect(); open = null }
    }

    private fun listenTo(wav: ByteArray): String {
        val c = connect("$base/chat/completions")
        try {
            c.requestMethod = "POST"; c.doOutput = true; c.readTimeout = 40_000
            c.setRequestProperty("Content-Type", "application/json")
            val parts = JSONArray().put(JSONObject().put("type", "text").put("text", app.coconut.core.Dictation.LISTEN)).put(JSONObject().put("type", "input_audio").put("input_audio", JSONObject().put("data", android.util.Base64.encodeToString(wav, android.util.Base64.NO_WRAP)).put("format", "wav")))
            c.outputStream.use { it.write(JSONObject().put("model", model).put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", parts))).toString().toByteArray()) }
            check(c)
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty().trim()
        } finally { c.disconnect(); open = null }
    }

    internal fun body(messages: List<Pair<String, String>>): JSONObject {
        fun list(all: List<Pair<String, String>>) = JSONArray().apply { all.forEach { (role, text) -> put(JSONObject().put("role", role).put("content", text)) } }
        val o = JSONObject().put("model", model).put("stream", true)
        if (maker == Maker.CLAUDE) return o.put("system", messages.filter { it.first == "system" }.joinToString("\n") { it.second }).put("max_tokens", 4000).put("messages", list(messages.filter { it.first != "system" }))
        // OpenRouter sets aside money for the longest answer allowed, and refuses if a small balance can't cover it.
        if (maker == Maker.OPENROUTER) o.put("max_tokens", 4000)
        return o.put("messages", list(messages))
    }

    internal fun read(lines: Sequence<String>, onText: (String) -> Unit) {
        for (line in lines) {
            val data = line.takeIf { it.startsWith("data:") }?.drop(5)?.trim() ?: continue
            if (data == "[DONE]") return
            val e = runCatching { JSONObject(data) }.getOrNull() ?: continue
            e.optJSONObject("error")?.let { throw IOException(it.optString("message").ifEmpty { "${maker.label} stopped halfway" }) }
            if (maker == Maker.CLAUDE) when (e.optString("type")) {
                "content_block_delta" -> e.optJSONObject("delta")?.let { if (it.optString("type") == "text_delta") onText(it.optString("text")) }
                "message_stop" -> return
            } else {
                val choice = e.optJSONArray("choices")?.optJSONObject(0) ?: continue
                choice.optJSONObject("delta")?.let { if (!it.isNull("content")) onText(it.optString("content")) }
                // Some servers close the line without saying [DONE].
                if (!choice.isNull("finish_reason") && choice.optString("finish_reason").isNotEmpty()) return
            }
        }
        throw IOException("The connection to ${maker.label} was cut")
    }

    /** Blocking. What can be chosen. Also the way to try a key. */
    fun models(): List<String> {
        // OpenRouter shows its list to anyone, so the key is tried on its own.
        if (maker == Maker.OPENROUTER) { val k = connect("$base/key"); try { check(k) } finally { k.disconnect(); open = null } }
        val c = connect("$base/models")
        try {
            check(c)
            return listed(JSONObject(c.inputStream.bufferedReader().use { it.readText() }))
        } finally { c.disconnect(); open = null }
    }

    internal fun listed(r: JSONObject): List<String> {
        val a = r.optJSONArray("data") ?: return emptyList()
        val silent = Regex("embed|whisper|tts|audio|voxtral|image|imagen|video|veo|sora|dall|ocr|moderation|guard|orpheus|realtime|transcri|lyria|aqa|native", RegexOption.IGNORE_CASE)
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.sortedByDescending { it.optLong("created") }.map { it.optString("id").removePrefix("models/") }
            .filter { it.isNotEmpty() && (maker == Maker.OWN || !silent.containsMatchIn(it)) && (maker != Maker.OPENAI || it.startsWith("gpt") || it.startsWith("o")) }.distinct()
    }

    private fun connect(to: String): HttpURLConnection {
        val url = URL(to)
        val key = bearer()
        // A key must never cross the network in the open. A model at home usually has none.
        if (url.protocol != "https" && !key.isNullOrEmpty() && !near(url.host)) throw IOException("That address isn't encrypted, so the key was not sent")
        return (url.openConnection() as HttpURLConnection).apply {
            open = this
            instanceFollowRedirects = false; connectTimeout = 10_000; readTimeout = 90_000
            setRequestProperty("Accept", "text/event-stream, application/json")
            if (!key.isNullOrEmpty()) if (maker == Maker.CLAUDE) setRequestProperty("x-api-key", key) else setRequestProperty("Authorization", "Bearer $key")
            if (maker == Maker.CLAUDE) setRequestProperty("anthropic-version", "2023-06-01")
        }
    }

    private fun check(c: HttpURLConnection) {
        val code = c.responseCode
        if (code == 200) return
        val said = runCatching { c.errorStream?.bufferedReader()?.use { it.readText().take(20_000) } }.getOrNull().orEmpty()
        val why = runCatching { JSONObject(said.trim().removeSurrounding("[", "]")).let { o -> o.optJSONObject("error")?.optString("message") ?: listOf("error", "message", "detail").firstNotNullOfOrNull { o.opt(it) as? String } } }.getOrNull().orEmpty().take(300)
        throw when (code) {
            401 -> IOException("${maker.label} didn't accept the key")
            403 -> IOException(why.ifEmpty { "${maker.label} doesn't allow this" })
            404 -> IOException(why.ifEmpty { "${maker.label} doesn't know the model $model" })
            429 -> IOException("${maker.label}: ${why.ifEmpty { "you have reached your limit for now" }}")
            in 500..599 -> IOException("${maker.label} is having trouble. Try again in a moment")
            else -> IOException(why.ifEmpty { "${maker.label} answered with an error ($code)" })
        }
    }

    companion object {
        fun near(host: String) = host == "127.0.0.1" || host == "localhost" || host == "::1"
        /** What someone typed, as an address. Names on the internet get https, a bare server gets the usual /v1. */
        fun address(typed: String): String {
            val t = typed.trim().trimEnd('/').removeSuffix("/chat/completions")
            val host = t.substringBefore('/').substringBefore(':')
            val url = if ("://" in t) t else if ('.' !in host || host.endsWith(".local") || host.matches(Regex("[\\d.]+"))) "http://$t" else "https://$t"
            return if ('/' in url.substringAfter("://")) url else "$url/v1"
        }
    }
}
