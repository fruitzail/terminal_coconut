package app.coconut.llm

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.coconut.core.Agent
import app.coconut.core.Proposal
import app.coconut.core.Risk
import app.coconut.core.RiskPolicy
import app.coconut.shell.ExecResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

class SharedPage(val title: String, val text: String)

sealed interface Item {
    data class User(val text: String) : Item
    data class Bot(val text: String) : Item
    data class Command(val proposal: Proposal, val risk: Risk, val status: Status, val output: String = "", val exitCode: Int = 0) : Item
    data class Error(val text: String) : Item
}

enum class Status { WAITING, RUNNING, DONE, DECLINED }

/** How much the AI may do by itself. */
enum class Freedom(val label: String, val detail: String) {
    ASK("Ask every time", "Nothing runs until you tap Run"),
    READ("Only looking is free", "Commands such as ls and cat run at once, the rest asks"),
    FULL("Full access", "Works through a task by itself, with everything it can reach"),
}

/** One conversation. The model proposes, the user (or the read-only rule) approves, the app executes. */
class Assistant(
    private val scope: CoroutineScope,
    private val backends: String,
    private val modelPath: () -> String?,
    private val systemPrompt: () -> String,
    private val freedom: () -> Freedom,
    /** With full access: still ask before something that can destroy data. */
    private val careful: () -> Boolean,
    /** Null to use the model on this phone. */
    private val remote: () -> Remote?,
    private val execute: suspend (Proposal, (Process) -> Unit) -> ExecResult,
) {
    val items = mutableStateListOf<Item>()
    var busy by mutableStateOf(false)
        private set
    var draft by mutableStateOf<String?>(null)
        private set

    /** A web page being discussed. While set, replies are only ever text: a page must not be able to suggest commands. */
    var page by mutableStateOf<SharedPage?>(null)
        private set

    fun read(shared: SharedPage) {
        clear()
        page = shared
    }

    private val history = ArrayList<Pair<String, String>>()
    // The native engine is not thread-safe, so everything but stop() goes through one thread.
    private val engineThread = Executors.newSingleThreadExecutor { Thread(it, "llm") }.asCoroutineDispatcher()
    @Volatile private var handle = 0L
    private var loadedPath: String? = null
    private var job: Job? = null
    @Volatile private var process: Process? = null
    @Volatile private var asking: Remote? = null

    /** Words waiting in the box, put there by the `ask` command. Only the user sends them. */
    var waiting by mutableStateOf<String?>(null)

    fun send(text: String) {
        if (busy || text.isBlank()) return
        // Answering instead of tapping Run counts as declining the pending command.
        items.lastOrNull()?.let { if (it is Item.Command && it.status == Status.WAITING) items[items.lastIndex] = it.copy(status = Status.DECLINED) }
        items.add(Item.User(text))
        history.add("user" to text)
        work { think() }
    }

    fun approve() {
        val c = items.lastOrNull() as? Item.Command ?: return
        if (busy || c.status != Status.WAITING) return
        work { run(c); think() }
    }

    fun decline() {
        val c = items.lastOrNull() as? Item.Command ?: return
        if (c.status == Status.WAITING) items[items.lastIndex] = c.copy(status = Status.DECLINED)
    }

    fun stop() {
        if (handle != 0L && busy) NativeLlm.stop(handle)
        asking?.stop()
        process?.destroyForcibly()
        job?.cancel()
    }

    fun clear() {
        stop()
        items.clear()
        history.clear()
        draft = null
        page = null
    }

    /** Frees the model's memory; it reloads on the next message. */
    fun unload() {
        if (busy) return
        scope.launch(engineThread) { release() }
    }

    private fun work(block: suspend () -> Unit) {
        busy = true
        job = scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                items.add(Item.Error(e.message ?: "Something went wrong"))
            } finally {
                draft = null
                busy = false
                process = null
            }
        }
    }

    private suspend fun think() {
        if (page != null) {
            draft = ""
            val raw = generate()
            history.add("assistant" to raw)
            items.add(Item.Bot(Agent.visible(raw).ifEmpty { "The model gave an empty reply. Try asking another way." }))
            return
        }
        val steps = if (freedom() == Freedom.FULL) MAX_STEPS_FREE else MAX_STEPS
        repeat(steps) {
            draft = ""
            val raw = generate()
            draft = null
            history.add("assistant" to raw)
            val reply = Agent.parse(raw)
            if (reply.text.isNotEmpty()) items.add(Item.Bot(reply.text))
            val p = reply.proposal ?: run {
                if (reply.text.isEmpty()) items.add(Item.Error("The model gave an empty reply. Try rephrasing, or use a larger model."))
                return
            }
            val command = Item.Command(p, RiskPolicy.classify(p.command), Status.WAITING)
            items.add(command)
            if (!may(command.risk)) return
            run(command)
        }
        items.add(Item.Bot("I stopped after $steps steps. Send a message to continue."))
    }

    private fun may(risk: Risk) = when (freedom()) {
        Freedom.ASK -> false
        Freedom.READ -> risk == Risk.READ_ONLY
        Freedom.FULL -> risk != Risk.DESTRUCTIVE || !careful()
    }

    private suspend fun run(command: Item.Command) {
        val at = items.lastIndex
        items[at] = command.copy(status = Status.RUNNING)
        val result = try {
            withContext(Dispatchers.IO) { execute(command.proposal) { process = it } }
        } catch (e: CancellationException) {
            if (at < items.size) items[at] = command.copy(status = Status.DONE, output = "Stopped", exitCode = 130)
            throw e
        } catch (e: Exception) {
            ExecResult(127, e.message ?: "Could not run the command")
        }
        items[at] = command.copy(status = Status.DONE, output = result.output, exitCode = result.exitCode)
        history.add("user" to "Exit code ${result.exitCode}. Output:\n${Agent.clip(result.output).ifEmpty { "(none)" }}")
    }

    private suspend fun generate(): String {
        val far = remote()
        val messages = listOf("system" to (page?.let { Agent.readerPrompt(it.title, it.text) } ?: systemPrompt())) + trimmed(if (far != null) 120_000 else (CONTEXT - MAX_TOKENS) * 3)
        val raw = StringBuilder()
        if (far != null) return withContext(Dispatchers.IO) {
            asking = far
            try {
                far.ask(messages) { raw.append(it); draft = shown(raw.toString()) }
            } catch (e: Exception) {
                // Stopping closes the connection, which looks like a failure.
                coroutineContext.ensureActive()
                throw e
            } finally { asking = null }
            raw.toString()
        }
        val path = modelPath() ?: throw IllegalStateException("Choose a model in Settings first.")
        return withContext(engineThread) {
            if (loadedPath != path) {
                release()
                handle = NativeLlm.load(backends.toByteArray(), path.toByteArray(), CONTEXT, threads())
                loadedPath = path
            }
            runInterruptible {
                val error = NativeLlm.generate(
                    handle,
                    Array(messages.size) { messages[it].first.toByteArray() },
                    Array(messages.size) { messages[it].second.toByteArray() },
                    MAX_TOKENS,
                ) { bytes ->
                    raw.append(String(bytes))
                    draft = shown(raw.toString())
                }
                if (error.isNotEmpty()) throw IllegalStateException(String(error))
            }
            raw.toString()
        }
    }

    private fun shown(raw: String) = if (page != null) Agent.visible(raw) else Agent.parse(raw).text

    /** The fast cores only. A slow one would hold up all the others at every step. */
    private fun threads(): Int {
        val speeds = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull { runCatching { java.io.File("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq").readText().trim().toInt() }.getOrNull() }
        val fast = speeds.maxOrNull()?.let { top -> speeds.count { it >= top * 0.7 } } ?: (Runtime.getRuntime().availableProcessors() / 2)
        return fast.coerceIn(2, 6)
    }

    /** Drops the oldest turns once the conversation nears the context size (about 3 characters a token). */
    private fun trimmed(room: Int): List<Pair<String, String>> {
        var budget = room - if (page != null) 7500 else 2500
        val kept = history.takeLastWhile { budget -= it.second.length; budget > 0 }.ifEmpty { history.takeLast(1) }
        return kept.dropWhile { it.first == "assistant" }
    }

    private fun release() {
        if (handle != 0L) NativeLlm.free(handle)
        handle = 0L
        loadedPath = null
    }

    private companion object {
        const val CONTEXT = 8192
        const val MAX_TOKENS = 1024
        const val MAX_STEPS = 8
        const val MAX_STEPS_FREE = 25
    }
}
