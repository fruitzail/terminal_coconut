package app.coconut.ui

import app.coconut.core.Dictation
import app.coconut.voice.Hears
import app.coconut.voice.Listener
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import ly.anoma.hex.speech.Tidy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import app.coconut.llm.Freedom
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
fun AssistantPage(app: CoconutApp, onBack: () -> Unit, onNeedModel: () -> Unit) {
    val a = app.assistant
    AssistantContent(a.items, a.draft, a.busy, app.canThink, app.distro.label, onNeedModel, a::send, a::approve, a::decline, a::stop, a::clear, a.page, onBack,
        app.freedom, { app.freedom = it }, app.remote()?.let { "${it.maker.label}, ${it.model.substringAfterLast('/')}" } ?: app.models.selected?.let { f -> app.models.all().find { it.file == f }?.name + ", on this phone" }.orEmpty(), app.remote() == null, a.waiting, { a.waiting = null }, app.listener)
}

@Composable
fun AssistantContent(
    items: List<Item>, draft: String?, busy: Boolean, hasModel: Boolean, linux: String, onNeedModel: () -> Unit,
    onSend: (String) -> Unit, onApprove: () -> Unit, onDecline: () -> Unit, onStop: () -> Unit, onClear: () -> Unit, page: SharedPage? = null,
    onBack: () -> Unit = {}, freedom: Freedom = Freedom.ASK, onFreedom: (Freedom) -> Unit = {}, who: String = "", here: Boolean = true, waiting: String? = null, onWaiting: () -> Unit = {}, voice: Listener? = null,
) = Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
    val list = rememberLazyListState()
    LaunchedEffect(items.size, draft?.length) { if (items.isNotEmpty()) list.scrollToItem(items.size + 1) }
    LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to the terminal") }; LargeTitle("Assistant") }
                if (items.isNotEmpty() || page != null) TextButton(onClear) { Text(if (page != null) "Done" else "Clear") }
            }
        }
        if (page != null) item { Reading(page, items.isEmpty(), hasModel, here, onNeedModel, onSend) } else if (items.isEmpty()) item { Intro(hasModel, here, freedom, onNeedModel, onSend) }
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
    if (hasModel) Composer(busy, onSend, onStop, waiting, onWaiting, freedom.takeIf { page == null }, onFreedom, who, onNeedModel, voice)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Draft(text: String) = Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    if (text.isEmpty()) LoadingIndicator() else Text(text, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun Reading(page: SharedPage, fresh: Boolean, hasModel: Boolean, here: Boolean, onNeedModel: () -> Unit, onSend: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
    Group(footer = "Reading only: commands are off while a page is open here. " + if (here) "The page stays on this phone." else "Asking sends the page to the service you chose.") { Line(page.title, "The first answer takes longest while the model reads") }
    if (!hasModel) Button(onNeedModel) { Text("Choose a model") } else if (fresh) Group("Ask") {
        listOf("Summarize this page", "What are the key facts and numbers?", "Explain this simply").forEachIndexed { i, s ->
            Line(s, onClick = { onSend(s) })
        }
    }
}

@Composable
private fun Intro(hasModel: Boolean, here: Boolean, freedom: Freedom, onNeedModel: () -> Unit, onSend: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
    Text(listOf(
        "Ask in plain words, or describe a task.",
        if (!hasModel) "It can use a model on this phone, or your own key for Claude, OpenAI, Gemini, Groq and others." else if (here) "The model runs on this phone, so nothing you type leaves it." else "What you type and what its commands print are sent to the service you chose.",
        when (freedom) { Freedom.ASK -> "You approve every command."; Freedom.READ -> "Commands that only look run at once. You approve the rest."; Freedom.FULL -> "It has full access: commands run without asking you." },
    ).joinToString(" "), color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (!hasModel) Button(onNeedModel) { Text("Set up the assistant") } else Group("Try") {
        listOf("Which devices are on my Wi-Fi, and what do they offer?", "Check this Linux for weak settings and explain each", "Set up Python and write a port scanner I can learn from", "What is using my storage?").forEach { s -> Line(s, onClick = { onSend(s) }) }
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
                    Button(onApprove, colors = if (danger) ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors()) { Text(if (danger) "Run anyway" else "Run") }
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
private fun Composer(busy: Boolean, onSend: (String) -> Unit, onStop: () -> Unit, waiting: String?, onWaiting: () -> Unit, freedom: Freedom?, onFreedom: (Freedom) -> Unit, who: String, onModel: () -> Unit, voice: Listener? = null) {
    var text by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(waiting) { if (waiting != null) { text = waiting; onWaiting() } }
    // Always in sight, because it decides what the next message can do.
    if (freedom != null) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
        var choosing by remember { mutableStateOf(false) }
        Box {
            AssistChip({ choosing = true }, { Text(freedom.label) }, colors = if (freedom == Freedom.FULL) AssistChipDefaults.assistChipColors(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer) else AssistChipDefaults.assistChipColors(), shape = CircleShape)
            DropdownMenu(choosing, { choosing = false }, shape = MaterialTheme.shapes.large) { Freedom.entries.forEach { f -> DropdownMenuItem({ Column(Modifier.padding(vertical = 6.dp)) { Text(f.label); Text(f.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }, { choosing = false; onFreedom(f) }) } }
        }
        AssistChip(onModel, { Text(who, maxLines = 1) }, shape = CircleShape)
    }
    val hears = voice?.hears ?: Hears.NOTHING
    // What was heard waits in the field to be checked.
    val listen = voice?.let { v -> rememberMicrophone(v, "Coconut") { val before = text.trim(); v.listen { heard, _ -> text = "$before ${Tidy.text(Dictation.clean(heard.first()), v.language, period = false)}".trim() } } }
    if (voice != null) { DisposableEffect(Unit) { voice.unheard = null; onDispose { voice.stop() } }; LifecycleEventEffect(Lifecycle.Event.ON_STOP) { voice.stop() } }
    voice?.unheard?.let { Text(it, Modifier.padding(horizontal = 28.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    if (voice != null && hears != Hears.NOTHING) Column(Modifier.fillMaxWidth().padding(12.dp, 8.dp)) {
        Text("$text ${voice.saying}".trim().ifEmpty { "Listening" }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 6)
        VoiceStrip({ voice.level }, { voice.beat }, hears == Hears.WRITING, voice::stop, voice::finish, Modifier.fillMaxWidth())
    } else Row(Modifier.fillMaxWidth().padding(12.dp, 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        TextField(
            text, { text = it }, Modifier.weight(1f).clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).then(if (MaterialTheme.colorScheme.sky) Modifier.tide(round = 26f) else Modifier), placeholder = { Text("Ask or describe a task") }, maxLines = 5, shape = RoundedCornerShape(26.dp),
            colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent),
        )
        if (busy) FilledIconButton(onStop) { Icon(Icons.Default.Close, "Stop") }
        else if (text.isBlank() && listen != null) FilledIconButton(listen) { Icon(Glyphs.Mic, "Speak") }
        else FilledIconButton({ onSend(text.trim()); text = "" }, enabled = text.isNotBlank()) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
    }
}
