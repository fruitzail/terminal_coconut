package app.coconut.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.coconut.term.CursorShape
import app.coconut.term.Look
import app.coconut.term.TermFont

/** Appearance controls, used both in Settings and as a sheet over a live terminal. */
@Composable
fun LookPanel(look: Look) = Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
    Preview(look)
    Fonts(look)
    Themes(look)
    Group("Text and cursor") {
        Line("Text size", trailing = { Text("${look.size}", color = MaterialTheme.colorScheme.onSurfaceVariant) }, below = { Slider(look.size.toFloat(), { look.chooseSize(it.toInt()) }, Modifier.padding(horizontal = 16.dp).semantics { contentDescription = "Text size" }, valueRange = Look.SIZES.first.toFloat()..Look.SIZES.last.toFloat()) })
        Segment { Box(Modifier.fillMaxWidth().padding(12.dp), Alignment.Center) { Connected(CursorShape.entries, look.cursor, { it.label }, onSelect = look::chooseCursor) } }
        Toggle("Blinking cursor", null, look.blink) { look.toggleBlink() }
        Toggle("Extra keys", "Esc, Tab, Ctrl and arrows above the keyboard", look.extraKeys) { look.toggleKeys() }
        Toggle("Keep screen on", "While a terminal is open", look.keepAwake) { look.toggleAwake() }
    }
}

@Composable
fun Toggle(title: String, detail: String?, on: Boolean, onChange: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Line(title, detail, source = source, action = Modifier.toggleable(on, source, LocalIndication.current, role = Role.Switch) { onChange() }) { Switch(on, null) }
}

@Composable
private fun Preview(look: Look) {
    val p = look.palette
    val c = p.colors
    val family = remember(look.font, look.fontVersion) { FontFamily(look.typeface()) }
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(hex(c[2]))) { append("root@coconut") }
            append(":")
            withStyle(SpanStyle(hex(c[4]))) { append("~") }
            append("# uname -m\naarch64\n")
            withStyle(SpanStyle(hex(c[1]))) { append("error") }
            withStyle(SpanStyle(hex(c[3]))) { append(" warning") }
            withStyle(SpanStyle(hex(c[5]))) { append(" 0O 1lI") }
            withStyle(SpanStyle(hex(c[6]))) { append(" {}[]()") }
        },
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(hex(p.background)).padding(18.dp),
        color = hex(p.foreground), fontFamily = family, fontSize = look.size.sp, lineHeight = (look.size * 1.35f).sp,
    )
}

@Composable
private fun Fonts(look: Look) {
    var failed by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) failed = !look.importFont(uri) }
    Group("Font", if (failed) "That file is not a font Android can read. Choose a .ttf or .otf file." else null) {
        TermFont.entries.filter { it != TermFont.CUSTOM || look.hasCustomFont }.forEach { f ->
            val source = remember(f) { MutableInteractionSource() }
            Segment(source, Modifier.selectable(look.font == f, source, LocalIndication.current, role = Role.RadioButton) { look.chooseFont(f) }, look.font == f) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(f.label, fontFamily = remember(f, look.fontVersion) { FontFamily(look.typeface(f)) }, fontSize = 17.sp)
                    if (look.font == f) Text("✓", color = MaterialTheme.colorScheme.primary, fontSize = 18.sp)
                }
            }
        }
        Line("Add your own font", "A .ttf or .otf file", onClick = { pick.launch(arrayOf("font/*", "application/x-font-ttf", "application/octet-stream")) })
    }
}

@Composable
private fun Themes(look: Look) = Column {
    Text("Theme", Modifier.padding(start = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
        Look.PALETTES.forEach { p ->
            val on = p.name == look.palette.name
            Column(
                Modifier.clip(RoundedCornerShape(18.dp)).selectable(on, role = Role.RadioButton) { look.choosePalette(p) }
                    .border(if (on) 2.5.dp else 0.5.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                    .background(hex(p.background)).width(116.dp).padding(14.dp),
                Arrangement.spacedBy(14.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { (1..5).forEach { Box(Modifier.size(12.dp).background(hex(p.colors[it]), CircleShape)) } }
                Text(p.name, color = hex(p.foreground), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
