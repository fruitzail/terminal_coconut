package app.coconut.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.coconut.CoconutApp

enum class Page(val label: String) { TERMINAL("Terminal"), ASSISTANT("Assistant"), SETTINGS("Settings") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Home(app: CoconutApp) {
    var page by rememberSaveable { mutableStateOf(Page.TERMINAL) }
    LaunchedEffect(app.assistant.page) { if (app.assistant.page != null) page = Page.ASSISTANT }
    BackHandler(page != Page.TERMINAL) { page = Page.TERMINAL }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (page) {
                    Page.TERMINAL -> TerminalPage(app) { output ->
                        page = Page.ASSISTANT
                        if (app.assistant.page != null) app.assistant.clear()
                        app.assistant.send("Explain this terminal output and what to do next:\n$output")
                    }
                    Page.ASSISTANT -> AssistantPage(app) { page = Page.SETTINGS }
                    Page.SETTINGS -> SettingsPage(app) { page = Page.TERMINAL }
                }
            }
            // With the keyboard up, every row belongs to the content.
            AnimatedVisibility(!WindowInsets.isImeVisible) { PageBar(page) { page = it } }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PageBar(selected: Page, onSelect: (Page) -> Unit) = Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 8.dp), Alignment.Center) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow, border = hairline()) {
        Row(Modifier.padding(4.dp).selectableGroup()) {
            Page.entries.forEach { p ->
                val fill by animateColorAsState(if (p == selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.motionScheme.fastEffectsSpec(), label = "tab")
                Box(
                    Modifier.clip(CircleShape).background(fill).selectable(p == selected, role = Role.Tab) { onSelect(p) }
                        .widthIn(min = 96.dp).padding(horizontal = 16.dp, vertical = 14.dp),
                    Alignment.Center,
                ) {
                    Text(p.label, style = MaterialTheme.typography.labelLarge, color = if (p == selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
