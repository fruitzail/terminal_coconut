package app.coconut

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.coconut.llm.SharedPage
import app.coconut.ui.CoconutTheme
import app.coconut.ui.Home

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as CoconutApp
        if (savedInstanceState == null) receive(intent)
        app.sessions.restore(app.linuxes.values)
        // A terminal opens into a shell.
        if (savedInstanceState == null && app.autoShell && app.sessions.tabs.isEmpty() && intent.action != Intent.ACTION_SEND) app.openShell(app.distro.takeIf(app::ready) ?: app.installed.firstOrNull() ?: app.distro)
        setContent { CoconutTheme(app.hue) { Home(app) } }
    }

    override fun onStart() { super.onStart(); (application as CoconutApp).alerts.visible = true }

    override fun onStop() {
        super.onStop()
        val app = application as CoconutApp
        app.alerts.visible = false
        app.sessions.save()
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); receive(intent) }

    /** Any app may share text here, so it only ever opens the assistant's command-free reading mode. */
    private fun receive(intent: Intent) {
        val app = application as CoconutApp
        intent.getIntExtra("tab", 0).let { id -> app.sessions.tabs.find { it.id == id } }?.let { app.sessions.current = it }
        val text = intent.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() } ?: return
        (application as CoconutApp).assistant.read(SharedPage(intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: "Shared text", text))
    }
}
