package app.coconut.llm

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.coconut.Downloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class Model(val file: String, val name: String, val detail: String, val megabytes: Int, val url: String?, val sha256: String, val security: Boolean = false)

class Models(private val context: Context) {
    private val dir = File(context.filesDir, "models").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("models", Context.MODE_PRIVATE)

    val progress = mutableStateMapOf<String, Float>()
    var error by mutableStateOf<String?>(null)
    var installed by mutableStateOf(scan())
        private set
    var selected by mutableStateOf(prefs.getString("selected", null)?.takeIf { it in installed } ?: installed.firstOrNull())
        private set

    fun path(file: String) = File(dir, file).path

    fun all(): List<Model> = CATALOG + (installed.filter { f -> CATALOG.none { it.file == f } })
        .map { Model(it, it.removeSuffix(".gguf"), "Added by you", (File(dir, it).length() / 1_000_000).toInt(), null, "") }

    private val memory by lazy { ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem }

    /** The largest model that leaves the rest of the phone room to breathe. */
    fun recommended(): Model = CATALOG.lastOrNull { !it.security && it.megabytes * 1_000_000L * 4 < memory } ?: CATALOG.first()

    /** Whether it can run at all without Android closing the app: the file, its working memory, and what Android itself needs. */
    fun fits(m: Model) = m.megabytes * 1_200_000L + 700_000_000L < memory * 0.65

    /** The largest model worth looking for, in billions of numbers. At four bits each takes about 0.6 GB. */
    val billions get() = ((memory * 0.65 - 700_000_000) / 1.2 / 600_000_000).toInt().coerceIn(1, 40)

    fun select(file: String) { selected = file; prefs.edit().putString("selected", file).apply() }

    suspend fun download(model: Model) {
        if (model.file in progress) return
        error = null
        progress[model.file] = 0f
        try {
            Downloader.fetch(model.url!!, File(dir, model.file), model.sha256) { progress[model.file] = it }
            refresh()
            if (selected == null) select(model.file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "${model.name}: ${e.message}"
        } finally {
            progress.remove(model.file)
        }
    }

    suspend fun import(uri: Uri, displayName: String) = withContext(Dispatchers.IO) {
        error = null
        val name = displayName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_").removeSuffix(".gguf") + ".gguf"
        val part = File(dir, "$name.part")
        progress[name] = 0f
        try {
            context.contentResolver.openInputStream(uri)!!.use { input -> part.outputStream().use { input.copyTo(it, 1 shl 20) } }
            val magic = part.inputStream().use { s -> ByteArray(4).also { s.read(it) } }
            if (String(magic) != "GGUF") throw IOException("This is not a GGUF model file")
            part.renameTo(File(dir, name))
            refresh()
            select(name)
        } catch (e: Exception) {
            part.delete()
            error = e.message
        } finally {
            progress.remove(name)
        }
    }

    fun delete(file: String) {
        File(dir, file).delete()
        refresh()
        if (selected == file) { selected = installed.firstOrNull(); prefs.edit().putString("selected", selected).apply() }
    }

    private fun refresh() { installed = scan() }
    private fun scan() = dir.list().orEmpty().filter { it.endsWith(".gguf") }.sorted()

    private companion object {
        fun hf(repo: String, file: String) = "https://huggingface.co/$repo/resolve/main/$file"
        val CATALOG = listOf(
            Model("Qwen3.5-0.8B-Q4_K_M.gguf", "Qwen 3.5 0.8B", "Fastest, for simple commands", 533, hf("unsloth/Qwen3.5-0.8B-GGUF", "Qwen3.5-0.8B-Q4_K_M.gguf"), "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517"),
            Model("qwen2.5-coder-1.5b-instruct-q4_k_m.gguf", "Qwen 2.5 Coder 1.5B", "Small, trained on code", 1117, hf("Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF", "qwen2.5-coder-1.5b-instruct-q4_k_m.gguf"), "cc324af070c2ecbfd324a30884d2f951a7ff756aba85cb811a6ec436933bb046"),
            Model("Qwen3.5-2B-Q4_K_M.gguf", "Qwen 3.5 2B", "Best balance for most phones", 1281, hf("unsloth/Qwen3.5-2B-GGUF", "Qwen3.5-2B-Q4_K_M.gguf"), "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223"),
            Model("Qwen3.5-4B-Q4_K_M.gguf", "Qwen 3.5 4B", "Smartest, needs 12 GB of memory", 2741, hf("unsloth/Qwen3.5-4B-GGUF", "Qwen3.5-4B-Q4_K_M.gguf"), "00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4"),
            Model("foundation-sec-1.1-8b-instruct-q4_k_m.gguf", "Foundation-Sec 1.1 8B", "For security work, by Cisco's Foundation AI. Needs 12 GB of memory", 4921, hf("fdtn-ai/Foundation-Sec-1.1-8B-Instruct-Q4_K_M-GGUF", "foundation-sec-1.1-8b-instruct-q4_k_m.gguf"), "5813d725b38f0da1eac34486e44b70b0f728c2e2881c96873def69e76f8421ed", true),
        )
    }
}
