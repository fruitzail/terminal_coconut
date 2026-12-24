package app.coconut.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.coconut.CoconutApp
import app.coconut.core.Agent
import app.coconut.core.Risk
import app.coconut.core.Target
import app.coconut.llm.Item
import app.coconut.llm.SharedPage
import app.coconut.llm.Status

@Composable
fun AssistantPage(app: CoconutApp, onNeedModel: () -> Unit) {
    val a = app.assistant
    AssistantContent(a.items, a.draft, a.busy, app.models.selected != null, app.distro.label, onNeedModel, a::send, a::approve, a::decline, a::stop, a::clear, a.page)
}

@Composable
fun AssistantContent(
    items: List<Item>, draft: String?, busy: Boolean, hasModel: Boolean, linux: String, onNeedModel: () -> Unit,
    onSend: (String) -> Unit, onApprove: () -> Unit, onDecline: () -> Unit, onStop: () -> Unit, onClear: () -> Unit, page: SharedPage? = null,
) = Column(Modifier.fillMaxSize().statusBarsPadding()) {
    val list = rememberLazyListState()
    LaunchedEffect(items.size, draft?.length) { if (items.isNotEmpty()) list.scrollToItem(items.size + 1) }
    LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                LargeTitle("Assistant")
                if (items.isNotEmpty() || page != null) TextButton(onClear) { Text(if (page != null) "Done" else "Clear") }
            }
        }
        if (page != null) item { Reading(page, items.isEmpty(), hasModel, onNeedModel, onSend) } else if (items.isEmpty()) item { Intro(hasModel, onNeedModel, onSend) }
        itemsIndexed(items) { i, item ->
            when (item) {
                is Item.User -> Box(Modifier.fillMaxWidth(), Alignment.CenterEnd) {
                    Text(item.text, Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(14.dp, 10.dp), color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 12)
                }
                is Item.Bot -> SelectionContainer { Text(item.text, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge) }
                is Item.Error -> Text(item.text, Modifier.padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.error)
                is Item.Command -> CommandCard(item, linux, i == items.lastIndex, onApprove, onDecline)
            }
        }
        item { if (draft != null) Draft(draft) }
    }
    if (hasModel) Composer(busy, onSend, onStop)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Draft(text: String) = Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    if (text.isEmpty()) LoadingIndicator() else Text(text, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun Reading(page: SharedPage, fresh: Boolean, hasModel: Boolean, onNeedModel: () -> Unit, onSend: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
    Group(footer = "Reading only: commands are off while a page is open here. The page stays on this phone.") { Line(page.title, "The first answer takes longest while the model reads") }
    if (!hasModel) Button(onNeedModel) { Text("Choose a model") } else if (fresh) Group("Ask") {
        listOf("Summarize this page", "What are the key facts and numbers?", "Explain this simply").forEachIndexed { i, s ->
            if (i > 0) Divide()
            Line(s, onClick = { onSend(s) })
        }
    }
}

@Composable
private fun Intro(hasModel: Boolean, onNeedModel: () -> Unit, onSend: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
    Text("Ask in plain words. The model runs on this phone, so nothing you type leaves it. You approve commands before they run.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (!hasModel) Button(onNeedModel) { Text("Choose a model") } else Group("Try") {
        listOf("What is using my storage?", "Set up Python and write a hello world script", "Show my phone's CPU and memory").forEachIndexed { i, s ->
            if (i > 0) Divide()
            Line(s, onClick = { onSend(s) })
        }
    }
}

@Composable
private fun CommandCard(c: Item.Command, linux: String, last: Boolean, onApprove: () -> Unit, onDecline: () -> Unit) {
    val danger = c.risk == Risk.DESTRUCTIVE
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Text(if (c.proposal.target == Target.LINUX) linux else "Android", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SelectionContainer { Text(c.proposal.command, fontFamily = FontFamily.Monospace, fontSize = 15.sp) }
            if (c.status == Status.WAITING && danger) Text("This can delete data or change the system permanently.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            if (c.status == Status.DONE) Output(c)
            when (c.status) {
                Status.WAITING -> if (last) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onApprove, colors = if (danger) ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, if (MaterialTheme.colorScheme.background == Color.Black) Color.Black else Color.White) else ButtonDefaults.buttonColors()) { Text(if (danger) "Run anyway" else "Run") }
                    TextButton(onDecline) { Text("Don't run") }
                }
                Status.RUNNING -> Text("Running…", color = MaterialTheme.colorScheme.primary)
                Status.DECLINED -> Text("Not run", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Status.DONE -> if (c.exitCode != 0) Text("Failed with code ${c.exitCode}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Output(c: Item.Command) = Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).heightIn(max = 220.dp).verticalScroll(rememberScrollState()).padding(12.dp)) {
    SelectionContainer { Text(remember(c.output) { Agent.expandTabs(c.output) }.ifEmpty { "No output" }, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp) }
}

@Composable
private fun Composer(busy: Boolean, onSend: (String) -> Unit, onStop: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().padding(12.dp, 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        TextField(
            text, { text = it }, Modifier.weight(1f), placeholder = { Text("Ask or describe a task") }, maxLines = 5, shape = RoundedCornerShape(26.dp),
            colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        )
        if (busy) FilledIconButton(onStop) { Icon(Icons.Default.Close, "Stop") }
        else FilledIconButton({ onSend(text.trim()); text = "" }, enabled = text.isNotBlank()) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
    }
}
