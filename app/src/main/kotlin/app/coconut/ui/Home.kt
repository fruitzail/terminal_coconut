package app.coconut.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import app.coconut.CoconutApp

enum class Page { TERMINAL, ASSISTANT, SETTINGS, DESKTOP, SYSTEMS }

/** What can lie over the terminal. */
enum class Over { NONE, TABS, MENU, BLOCKS, CODERS, SERVERS, KEPT, LINKS, LOOK, DESKTOPS, TOOLS }

@Composable
fun Home(app: CoconutApp) {
    var page by rememberSaveable { mutableStateOf(Page.TERMINAL) }
    var over by rememberSaveable { mutableStateOf(Over.NONE) }
    LaunchedEffect(app.assistant.page, app.assistant.waiting) { if (app.assistant.page != null || app.assistant.waiting != null) { over = Over.NONE; page = Page.ASSISTANT } }
    var shown by rememberSaveable { mutableStateOf(app.deskShown) }
    LaunchedEffect(app.deskShown) { if (app.deskShown > shown) { over = Over.NONE; page = Page.DESKTOP }; shown = app.deskShown }
    BackHandler(page != Page.TERMINAL) { page = Page.TERMINAL }
    // A program inside Linux asked for the network list, which needs this permission. Android's own question says no more.
    val location = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {}
    var asked by rememberSaveable { mutableStateOf(app.locationAsked) }
    LaunchedEffect(app.locationAsked) { if (app.locationAsked > asked) location.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)); asked = app.locationAsked }
    val slide = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>(); val fade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val glass = rememberGlass(app.style)
    CompositionLocalProvider(LocalGlass provides glass) {
        Box(Modifier.fillMaxSize().page()) {
            Box(Modifier.fillMaxSize().backdrop(glass).page()) {
                AnimatedContent(page, transitionSpec = {
                    // Pages lie to the right of the terminal, so going back is always the other way.
                    val to = if (targetState == Page.TERMINAL) -1 else 1
                    (slideInHorizontally(slide) { it / 6 * to } + fadeIn(fade)) togetherWith
                        (slideOutHorizontally(slide) { -it / 6 * to } + fadeOut(fade))
                }, label = "page") { p ->
                    Box(Modifier.fillMaxSize().then(if (p == Page.TERMINAL) Modifier else Modifier.imePadding())) { when (p) {
                        Page.TERMINAL -> TerminalPage(app, { over = it }, { page = it }) { q -> page = Page.ASSISTANT; if (app.assistant.page != null) app.assistant.clear(); app.assistant.send(q) }
                        Page.ASSISTANT -> AssistantPage(app, { page = Page.TERMINAL }) { page = Page.SETTINGS }
                        Page.SETTINGS -> SettingsPage(app) { page = Page.TERMINAL }
                        Page.DESKTOP -> DesktopPage(app) { page = Page.TERMINAL }
                        Page.SYSTEMS -> SystemsPage(app) { page = Page.TERMINAL }
                    } }
                }
            }
            Sheets(app, over, { over = it }, { page = it }) { q -> over = Over.NONE; page = Page.ASSISTANT; app.assistant.send(q) }
        }
    }
}
