package app.coconut

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.util.Base64
import app.coconut.shell.Linux
import app.coconut.term.Mood
import app.coconut.term.Tab
import org.json.JSONObject
import java.io.File

/** Tells the user what happens in the terminals while they are elsewhere, and carries their answer back. All on the main thread. */
class Alerts(private val app: CoconutApp) {
    private class Question(val linux: Linux, val id: String, val tab: Int)
    private val questions = HashMap<String, Question>()
    private val read = HashMap<Linux, Long>()
    private val manager = app.getSystemService(NotificationManager::class.java)

    /** While our screen is in front nothing needs a notification, and questions belong in the terminal. */
    var visible = false
        set(v) {
            field = v
            if (v) { questions.values.toList().forEach { answer(it.id, "pass") }; manager.cancelAll2() }
        }

    /** Something was added to the `events` file of [linux]. */
    fun events(linux: Linux, file: File) {
        val from = read[linux]?.takeIf { it <= file.length() } ?: 0L
        val text = file.inputStream().use { it.skip(from); it.readBytes() }
        val whole = text.lastIndexOf('\n'.code.toByte()) + 1
        read[linux] = from + whole
        String(text, 0, whole).lines().filter { it.isNotEmpty() }.forEach { line ->
            val (kind, tab, id, said) = line.split(' ', limit = 4).takeIf { it.size == 4 } ?: return@forEach
            val json = runCatching { JSONObject(String(Base64.decode(said, Base64.DEFAULT))) }.getOrDefault(JSONObject())
            app.sessions.tabs.find { it.id == tab.toIntOrNull() }.let { happened(linux, kind, it, id, json) }
        }
    }

    private fun happened(linux: Linux, kind: String, tab: Tab?, id: String, said: JSONObject) {
        when (kind) {
            "prompt" -> tab?.mood = Mood.WORKING
            "stop" -> { tab?.mood = Mood.DONE; say(tab, "Claude Code is done", said.optString("last_assistant_message").trim().take(300)) }
            "notice" -> { tab?.mood = Mood.WAITING; if (questions.values.none { it.tab == tab?.id }) say(tab, "Claude Code needs you", said.optString("message")) }
            "permission" -> {
                tab?.mood = Mood.WAITING
                val q = Question(linux, id, tab?.id ?: 0)
                questions[id] = q
                if (visible) answer(id, "pass") else ask(q, said)
            }
        }
    }

    private fun ask(q: Question, said: JSONObject) {
        val input = said.optJSONObject("tool_input") ?: JSONObject()
        val what = listOf("command", "file_path", "url", "description").firstNotNullOfOrNull { input.optString(it).ifEmpty { null } } ?: input.toString()
        // Nobody can judge what they can't see. A long command is shown with its end missing, and then only the terminal offers the choice.
        val short = what.length <= 400 && '\n' !in what
        fun act(name: String, word: String) = Notification.Action.Builder(null as Icon?, name, PendingIntent.getBroadcast(app, (word + q.id).hashCode(), Intent(app, Answer::class.java).setAction("$word ${q.id}"), PendingIntent.FLAG_IMMUTABLE)).build()
        val n = card(q.tab, "Claude Code: ${said.optString("tool_name", "a tool")}?", if (short) what else what.take(400) + "…\nOpen the terminal to see all of it.")
        if (short) n.addAction(act("Approve", "allow")).addAction(act("Deny", "deny"))
        manager.notify(q.id, 2, n.build())
    }

    fun answer(id: String, word: String) {
        val q = questions.remove(id) ?: return
        manager.cancel(id, 2)
        app.sessions.tabs.find { it.id == q.tab }?.let { if (word != "pass") it.mood = Mood.WORKING }
        File(q.linux.box, "answers").appendText("$id $word\n")
    }

    /** A program asked for attention, or a long command ended. */
    fun say(tab: Tab?, title: String, text: String) {
        if (visible) return
        manager.notify("tab${tab?.id}", 2, card(tab?.id ?: 0, title, text.ifBlank { tab?.name.orEmpty() }).build())
    }

    private fun card(tab: Int, title: String, text: String): Notification.Builder {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "When a terminal needs you", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(app, 100 + tab, Intent(app, MainActivity::class.java).putExtra("tab", tab), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_note).setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true)
            // What an agent is about to run can hold secrets, so a locked screen shows only the title of the app.
            .setVisibility(Notification.VISIBILITY_PRIVATE)
    }

    private fun NotificationManager.cancelAll2() = activeNotifications.filter { it.id == 2 }.forEach { cancel(it.tag, it.id) }

    private companion object { const val CHANNEL = "needs-you" }

    class Answer : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val (word, id) = intent.action.orEmpty().split(' ', limit = 2).takeIf { it.size == 2 } ?: return
            if (word == "allow" || word == "deny") (context.applicationContext as CoconutApp).alerts.answer(id, word)
        }
    }
}
