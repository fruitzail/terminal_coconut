package app.coconut.voice

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.coconut.core.Dictation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Hears { NOTHING, LISTENING, WRITING }

/**
 * Listens until someone has finished, and shows the words while they come. Heard by Mango on this phone if it can, else by the speech model of [online], else by the phone's own recognizer.
 * Recordings are never kept.
 */
class Listener(private val context: Context, private val scope: CoroutineScope, private val online: () -> ((wav: ByteArray, hint: String) -> String)?, private val explain: (Exception) -> String) {
    var hears by mutableStateOf(Hears.NOTHING); private set
    /** How loud it is, 0 to 1. */
    var level by mutableFloatStateOf(0f); private set
    /** Goes up each time [level] is new, about 12 times a second. */
    var beat by mutableIntStateOf(0); private set
    /** The words so far. */
    var saying by mutableStateOf(""); private set
    /** Why the last attempt gave nothing. */
    var unheard by mutableStateOf<String?>(null)
    private var job: Job? = null
    private var finishing: (() -> Unit)? = null
    private val locales get() = context.resources.configuration.locales.let { l -> (0 until l.size()).map(l::get) }
    /** Many phones are set to English (US) wherever they are, so the network's country counts too. */
    private val countries get() = locales.map { it.country } + runCatching { context.getSystemService(android.telephony.TelephonyManager::class.java)?.networkCountryIso }.getOrNull().orEmpty()
    val language get() = locales.first().language

    /** Needs the microphone permission. [then] gets what was heard, the likeliest first, and whether it came from a good model. */
    fun listen(then: suspend (List<String>, Boolean) -> Unit) {
        stop(); unheard = null; saying = ""; hears = Hears.LISTENING
        job = scope.launch {
            try {
                val (said, sure) = hear()
                hears = Hears.WRITING
                if (said == null || Dictation.noise(said.first())) unheard = "Nothing was heard. Tap the microphone and try again" else then(said, sure)
            } catch (x: CancellationException) { throw x } catch (x: Exception) { unheard = (x as? Unheard)?.message ?: explain(x) }
            level = 0f; finishing = null; saying = ""; hears = Hears.NOTHING
        }
    }
    private fun loud(v: Float) { level = v; beat++ }

    private suspend fun hear(): Pair<List<String>?, Boolean> {
        if (mangoHere(context)) try { return mangoHears(context, Dictation.names(countries), ::loud, { saying = it }) { finishing = it } to true } catch (_: NoMango) { }
        val write = online() ?: return phoneHears(context, Dictation.names(countries), ::loud, { saying = it }) { finishing = it } to false
        val e = Ears(context); finishing = e::finish
        // Written down piece by piece while the recording goes on, so the words appear early and the wait at the end is short.
        val pieces = Channel<ByteArray>(Channel.UNLIMITED)
        // Blocked on the microphone, it can't be interrupted, only told to stop.
        val sound = scope.async(Dispatchers.IO) { runCatching { e.listen(::loud) { pieces.trySend(it) } }.also { pieces.close() } }
        val over = scope.launch { if (sound.await().getOrDefault(false)) { level = 0f; hears = Hears.WRITING } }
        try {
            var all = ""; val hint = Dictation.words(countries, locales.map { it.language })
            for (wav in pieces) {
                val t = withContext(Dispatchers.IO) { write(wav, hint) }
                if (all.isEmpty() || !Dictation.noise(t)) all = if (Dictation.noise(all)) t else Dictation.join(all, t)
                saying = all
            }
            return (if (sound.await().getOrThrow()) listOf(all).filter { it.isNotBlank() }.ifEmpty { null } else null) to true
        } finally { over.cancel(); e.cancel() }
    }

    /** The user has said enough. */
    fun finish() { finishing?.invoke() }
    fun stop() { job?.cancel(); job = null; finishing = null; level = 0f; saying = ""; hears = Hears.NOTHING }
}
