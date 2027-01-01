package app.coconut.ui

import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.ActivityInfo
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.coconut.CoconutApp
import app.coconut.shell.DeskState
import app.coconut.shell.Desk

/** How much fits on the desktop. */
enum class DeskSize(val label: String, val times: Float) { LARGE("Large", 1f), NORMAL("Normal", 1.3f), SMALL("Small", 1.75f) }

/** Hides the phone's own bars and keeps the screen on for as long as this is shown. */
@Composable
private fun Immersive(landscape: Boolean) {
    val activity = LocalView.current.context as? Activity ?: return
    DisposableEffect(activity) {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        val before = activity.requestedOrientation
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()); activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); activity.requestedOrientation = before }
    }
    LaunchedEffect(landscape) { activity.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT }
}

@Composable
fun DesktopPage(app: CoconutApp, onBack: () -> Unit) {
    val desk = app.desktop ?: return LaunchedEffect(Unit) { onBack() }
    val held = remember { mutableStateListOf<Int>() }
    var view by remember { mutableStateOf<ScreenView?>(null) }
    var bar by remember { mutableStateOf(false) }
    val context = LocalView.current.context
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
    BackHandler(onBack = onBack)
    Immersive(app.deskWide)
    DisposableEffect(desk) {
        // Only while it is looked at: a program in the background has no business with the phone's clipboard.
        desk.onCopied = { t -> if (t.isNotEmpty()) app.mainExecutor.execute { clipboard.setPrimaryClip(ClipData.newPlainText("desktop", t.take(200_000))) } }
        onDispose { desk.onCopied = null }
    }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            key(desk) {
                AndroidView({ ScreenView(it, desk, { held.toList() }) { held.clear() }.also { v -> view = v } }, Modifier.fillMaxSize()) { it.times = app.deskSize.times; it.pad = app.deskPad }
            }
            DeskStatus(desk.state, desk.kind, { app.openDesktop(desk.kind) }, { app.closeDesktop(); onBack() })
            if (desk.state == DeskState.Running) Box(Modifier.align(Alignment.BottomCenter)) { Handle(bar) { bar = !bar } }
        }
        // It takes its room at once and only then slides in, so the desktop changes its size once.
        AnimatedVisibility(bar && desk.state == DeskState.Running, enter = slideInVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it } + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()), exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())) {
            DeskBar(held, app.deskSize, app.deskPad, app.deskWide,
                onKey = { view?.tap(it) }, onHold = { k -> if (!held.remove(k)) held += k }, onKeyboard = { view?.showKeyboard() },
                onPaste = { clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.let { view?.type(it.take(10_000).toString()) } },
                onSize = { app.deskSize = DeskSize.entries[(app.deskSize.ordinal + 1) % DeskSize.entries.size] }, onPad = { app.deskPad = !app.deskPad }, onTurn = { app.deskWide = !app.deskWide },
                onLeave = onBack, onClose = { app.closeDesktop(); onBack() })
        }
    }
}

/** Small and see-through, because it lies over the desktop. The part that can be touched is larger. */
@Composable
private fun Handle(open: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(Modifier.size(72.dp, 32.dp).clickable(source, null, onClickLabel = if (open) "Hide the keys" else "Show the keys", onClick = onClick), Alignment.BottomCenter) {
        Box(Modifier.size(56.dp, 20.dp).clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)).background(Color.Black.copy(alpha = 0.55f)), Alignment.Center) {
            Icon(if (open) Glyphs.Down else Glyphs.Up, if (open) "Hide the keys" else "Show the keys", Modifier.size(18.dp), tint = Color.White)
        }
    }
}

@Composable
fun DeskBar(held: List<Int>, size: DeskSize, pad: Boolean, wide: Boolean, onKey: (Int) -> Unit, onHold: (Int) -> Unit, onKeyboard: () -> Unit, onPaste: () -> Unit, onSize: () -> Unit, onPad: () -> Unit, onTurn: () -> Unit, onLeave: () -> Unit, onClose: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface; val accent = MaterialTheme.colorScheme.primary
    @Composable fun k(label: String, name: String = label, on: Boolean = false, does: () -> Unit) = KeyCap(label, name, on, ink, accent, does)
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp), Arrangement.spacedBy(6.dp)) {
        k("keyboard", "Show the keyboard", does = onKeyboard)
        k("esc", "Escape") { onKey(ScreenView.ESCAPE) }
        k("tab", "Tab") { onKey(ScreenView.TAB) }
        k("ctrl", "Control", ScreenView.CTRL in held) { onHold(ScreenView.CTRL) }
        k("alt", "Alt", ScreenView.ALT in held) { onHold(ScreenView.ALT) }
        k("super", "Super", ScreenView.SUPER in held) { onHold(ScreenView.SUPER) }
        k("enter", "Enter") { onKey(ScreenView.ENTER) }
        k("←", "Left") { onKey(ScreenView.LEFT) }
        k("↑", "Up") { onKey(ScreenView.UP) }
        k("↓", "Down") { onKey(ScreenView.DOWN) }
        k("→", "Right") { onKey(ScreenView.RIGHT) }
        k("paste", "Type what was copied", does = onPaste)
        k(if (pad) "touchpad" else "direct touch", if (pad) "Fingers work like a touchpad. Change" else "Fingers click where they touch. Change", does = onPad)
        k("size: ${size.label.lowercase()}", "Size of things: ${size.label}. Change", does = onSize)
        k(if (wide) "upright" else "sideways", if (wide) "Turn upright" else "Turn sideways", does = onTurn)
        k("terminal", "Back to the terminal. The desktop keeps running", does = onLeave)
        k("close", "Close the desktop", does = onClose)
    }
}

/** One key of a keys bar. */
@Composable
fun KeyCap(label: String, name: String, armed: Boolean, ink: Color, accent: Color, onClick: () -> Unit, modifier: Modifier = Modifier, /** Held down, it goes on, as a real key does. */ repeats: Boolean = false) {
    val host = LocalView.current; val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState(); val does by rememberUpdatedState(onClick)
    var repeated by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) { if (pressed && repeats) { repeated = false; delay(400); while (true) { repeated = true; does(); delay(60) } } }
    // Large text must not break the letters of a key apart.
    val scale = LocalDensity.current.fontScale
    Box(
        modifier.clip(morph(source, 12.dp, 22.dp, armed)).background(if (armed) accent else ink.copy(alpha = 0.09f))
            .clickable(source, LocalIndication.current, onClickLabel = name) { if (repeated) repeated = false else { host.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); onClick() } }
            .widthIn(min = 44.dp).height(48.dp).padding(horizontal = 2.dp),
        Alignment.Center,
    ) { Text(label, color = if (armed) (if (accent.luminance() > 0.4f) Color.Black else Color.White) else ink, fontSize = ((if (label.length > 3) 13f else 15f) * minOf(scale, 1.1f) / scale).sp, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DeskStatus(state: DeskState, kind: Desk, onAgain: () -> Unit, onClose: () -> Unit) {
    if (state == DeskState.Running) return
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        if (state is DeskState.Ended) {
            Text(if (state.reason == null) "The desktop has ended" else "${kind.label} could not start", color = Color.White, style = MaterialTheme.typography.headlineSmall)
            state.reason?.let { Text(it, Modifier.widthIn(max = 560.dp), color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center, maxLines = 6) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Button(onAgain) { Text("Start again") }; TextButton(onClose) { Text("Back", color = Color.White) } }
        } else {
            LoadingIndicator(Modifier.size(64.dp))
            Text("Starting ${kind.label}", color = Color.White, style = MaterialTheme.typography.titleMedium)
            Text("The first start takes longer.", color = Color.White.copy(alpha = 0.7f))
        }
    }
}
