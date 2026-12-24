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
        setContent { CoconutTheme(wallpaper = app.wallpaper) { Home(app) } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); receive(intent) }

    /** Any app may share text here, so it only ever opens the assistant's command-free reading mode. */
    private fun receive(intent: Intent) {
        val text = intent.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() } ?: return
        (application as CoconutApp).assistant.read(SharedPage(intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: "Shared text", text))
    }
}
