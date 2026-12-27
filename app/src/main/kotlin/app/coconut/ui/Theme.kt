package app.coconut.ui

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The frame carries the color; everything else stays neutral so the terminal keeps the attention. */
val SPACE_HUES = listOf(214f, 8f, 342f, 285f, 222f, 192f, 150f, 85f)
val SPACE_COLORS = listOf("Coconut", "Coral", "Rose", "Grape", "Ocean", "Lagoon", "Palm", "Lime")

/** This one follows the phone's wallpaper (Material You). */
const val WALLPAPER = 8
val hasWallpaperColors = Build.VERSION.SDK_INT >= 31

private fun hue(space: Int) = if (space == OWN) 30f else SPACE_HUES[space.mod(SPACE_HUES.size)]
/** In the order they are offered. */
val COLOR_CHOICES = listOf(SKY, OWN) + SPACE_HUES.indices.drop(1) + if (hasWallpaperColors) listOf(WALLPAPER) else emptyList()
fun colorName(space: Int) = when (space) { OWN -> "Coconut, tinted"; WALLPAPER -> "From your wallpaper"; else -> SPACE_COLORS[space.mod(SPACE_COLORS.size)] }

/** The look everything starts with: white or black, quiet cards, and the fruit's own color. */
const val SKY = 0
/** The app's own color over the whole page. */
const val OWN = 9
internal val SkyDay = lightColorScheme(
    primary = Color(0xFF0A6C43), onPrimary = Color.White, primaryContainer = Color(0xFFCDEFDC), onPrimaryContainer = Color(0xFF002112),
    secondary = Color(0xFF0A6C43), onSecondary = Color.White, secondaryContainer = Color(0xFFCDEFDC), onSecondaryContainer = Color(0xFF002112),
    tertiary = Color(0xFF0A6C43), onTertiary = Color.White, tertiaryContainer = Color(0xFFCDEFDC), onTertiaryContainer = Color(0xFF002112),
    background = Color(0xFFFFFFFF), onBackground = Color(0xFF1F1F1F), surface = Color.White, onSurface = Color(0xFF1F1F1F),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF1F5F2), surfaceContainer = Color(0xFFF1F5F2), surfaceContainerHigh = Color(0xFFE5ECE7), surfaceContainerHighest = Color(0xFFDAE3DD),
    onSurfaceVariant = Color(0xFF444746), outline = Color(0xFF747775), outlineVariant = Color(0xFFDCE4DF), error = Color(0xFFB3261E), errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
)
internal val SkyNight = darkColorScheme(
    primary = Color(0xFF8FDDB2), onPrimary = Color(0xFF00391F), primaryContainer = Color(0xFF174A33), onPrimaryContainer = Color(0xFFCDEFDC),
    secondary = Color(0xFF8FDDB2), onSecondary = Color(0xFF00391F), secondaryContainer = Color(0xFF174A33), onSecondaryContainer = Color(0xFFCDEFDC),
    tertiary = Color(0xFF8FDDB2), onTertiary = Color(0xFF00391F), tertiaryContainer = Color(0xFF174A33), onTertiaryContainer = Color(0xFFCDEFDC),
    background = Color.Black, onBackground = Color(0xFFE3E3E3), surface = Color(0xFF17181B), onSurface = Color(0xFFE3E3E3),
    surfaceContainerLowest = Color(0xFF050506), surfaceContainerLow = Color(0xFF1E1F22), surfaceContainer = Color(0xFF1E1F22), surfaceContainerHigh = Color(0xFF2A2B2F), surfaceContainerHighest = Color(0xFF36373B),
    onSurfaceVariant = Color(0xFFB4B8BC), outline = Color(0xFF8E918F), outlineVariant = Color(0xFF34363A), error = Color(0xFFF2B8B5), errorContainer = Color(0xFF601410), onErrorContainer = Color(0xFFF9DEDC),
)

/** Any other color on the same quiet page. */
private fun quiet(h: Float, dark: Boolean): ColorScheme {
    val mark = if (dark) Color.hsl(h, .8f, .76f) else Color.hsl(h, .75f, .27f); val onMark = if (dark) Color.hsl(h, .6f, .13f) else Color.White
    val soft = if (dark) Color.hsl(h, .42f, .22f) else Color.hsl(h, .85f, .88f); val onSoft = if (dark) Color.hsl(h, .85f, .9f) else Color.hsl(h, .8f, .13f)
    return (if (dark) SkyNight else SkyDay).copy(primary = mark, onPrimary = onMark, primaryContainer = soft, onPrimaryContainer = onSoft, secondary = mark, onSecondary = onMark, secondaryContainer = soft, onSecondaryContainer = onSoft, tertiary = mark, onTertiary = onMark, tertiaryContainer = soft, onTertiaryContainer = onSoft)
        .let { if (dark) it else it.copy(surfaceContainerLow = Color.hsl(h, .22f, .96f), surfaceContainer = Color.hsl(h, .22f, .96f), surfaceContainerHigh = Color.hsl(h, .18f, .92f), surfaceContainerHighest = Color.hsl(h, .16f, .88f), outlineVariant = Color.hsl(h, .14f, .88f)) }
}

@Composable
fun swatch(space: Int): Color = if (space == WALLPAPER && Build.VERSION.SDK_INT >= 31) dynamicLightColorScheme(LocalContext.current).primary else if (space == SKY) Color(0xFF1FB870) else Color.hsl(hue(space), 0.72f, 0.56f)

/** Material You colours, on the same white or black page as the built-in ones. */
@RequiresApi(31)
private fun wallpaperScheme(context: Context, dark: Boolean): ColorScheme =
    if (dark) dynamicDarkColorScheme(context).let { it.copy(background = Color.Black, onBackground = it.onSurface, surface = it.surfaceContainerLow, surfaceContainerLow = it.surfaceContainer, surfaceContainerHigh = it.surfaceContainerHigh, tertiaryContainer = it.primaryContainer, onTertiaryContainer = it.onPrimaryContainer) }
    else dynamicLightColorScheme(context).let { it.copy(background = Color.White, onBackground = it.onSurface, surface = Color.White, surfaceContainerLow = it.surfaceContainer, surfaceContainerHigh = it.surfaceContainerHigh, tertiaryContainer = it.primaryContainer, onTertiaryContainer = it.onPrimaryContainer) }

/** The frame colour, animated between spaces. Read it while drawing so a change repaints without recomposing. */
val LocalFrame = staticCompositionLocalOf<State<Color>> { error("No theme") }

/** Inter (SIL Open Font License), with Latin, Greek and Cyrillic letters and the weights we use. Other scripts are written in the phone's own font. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
internal val Sans: androidx.compose.ui.text.font.FontFamily = androidx.compose.ui.text.font.FontFamily(listOf(400, 500, 600, 700).map { w -> androidx.compose.ui.text.font.Font(app.coconut.R.font.sans, androidx.compose.ui.text.font.FontWeight(w), variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(w))) })

/** Material spaces its small text widely. Closer letters read calmer in lists. */
private val Letters = androidx.compose.material3.Typography().run {
    fun androidx.compose.ui.text.TextStyle.close(by: Float = 0f) = copy(fontFamily = Sans, letterSpacing = by.sp)
    fun androidx.compose.ui.text.TextStyle.bold(by: Float = 0f) = close(by).copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    copy(displayLarge = displayLarge.bold(-0.4f), displayMedium = displayMedium.bold(-0.4f), displaySmall = displaySmall.bold(-0.4f), headlineLarge = headlineLarge.bold(-0.4f), headlineMedium = headlineMedium.bold(-0.4f), headlineSmall = headlineSmall.bold(-0.4f), titleLarge = titleLarge.bold(-0.4f), titleMedium = titleMedium.bold(), titleSmall = titleSmall.bold(),
        bodyLarge = bodyLarge.close(), bodyMedium = bodyMedium.close(), bodySmall = bodySmall.close(), labelLarge = labelLarge.bold(), labelMedium = labelMedium.close(), labelSmall = labelSmall.close(0.1f))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CoconutTheme(space: Int, dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val h = hue(space)
    val t = (h + 70f) % 360f
    val context = LocalContext.current
    Feel.load(context)
    val configuration = LocalConfiguration.current // Changes when the wallpaper colours do.
    val scheme = remember(space, dark, configuration) {
        if (space == WALLPAPER && Build.VERSION.SDK_INT >= 31) wallpaperScheme(context, dark) else if (space == SKY) (if (dark) SkyNight else SkyDay) else if (space != OWN) quiet(h, dark) else if (dark) darkColorScheme(
            secondary = Color.hsl(h, 0.35f, 0.75f), onSecondary = Color.hsl(h, 0.4f, 0.14f), tertiary = Color.hsl(t, 0.5f, 0.75f), onTertiary = Color.hsl(t, 0.5f, 0.12f),
            tertiaryContainer = Color.hsl(t, 0.35f, 0.24f), onTertiaryContainer = Color.hsl(t, 0.6f, 0.9f), outline = Color.hsl(h, 0.12f, 0.55f),
            primary = Color.hsl(h, 0.72f, 0.72f), onPrimary = Color.hsl(h, 0.6f, 0.12f), primaryContainer = Color.hsl(h, 0.42f, 0.24f), onPrimaryContainer = Color.hsl(h, 0.8f, 0.9f),
            secondaryContainer = Color.hsl(h, 0.24f, 0.22f), onSecondaryContainer = Color.hsl(h, 0.3f, 0.92f),
            background = Color.hsl(h, 0.36f, 0.11f), onBackground = Color(0xFFF1EFEC), surface = Color.hsl(h, 0.24f, 0.13f), onSurface = Color(0xFFF1EFEC),
            surfaceContainerLow = Color.hsl(h, 0.18f, 0.18f), surfaceContainer = Color.hsl(h, 0.18f, 0.18f), surfaceContainerHigh = Color.hsl(h, 0.16f, 0.22f), surfaceContainerHighest = Color.hsl(h, 0.15f, 0.27f),
            onSurfaceVariant = Color.hsl(h, 0.12f, 0.72f), outlineVariant = Color.hsl(h, 0.14f, 0.28f), error = Color(0xFFFF8F86),
        ) else lightColorScheme(
            secondary = Color.hsl(h, 0.35f, 0.32f), onSecondary = Color.White, tertiary = Color.hsl(t, 0.5f, 0.3f), onTertiary = Color.White,
            tertiaryContainer = Color.hsl(t, 0.65f, 0.86f), onTertiaryContainer = Color.hsl(t, 0.6f, 0.14f), outline = Color.hsl(h, 0.18f, 0.45f),
            primary = Color.hsl(h, 0.75f, 0.27f), onPrimary = Color.White, primaryContainer = Color.hsl(h, 0.9f, 0.76f), onPrimaryContainer = Color.hsl(h, 0.8f, 0.14f),
            secondaryContainer = Color.hsl(h, 0.45f, 0.88f), onSecondaryContainer = Color.hsl(h, 0.6f, 0.16f),
            background = Color.hsl(h, 0.92f, 0.8f), onBackground = Color.hsl(h, 0.35f, 0.11f), surface = Color.hsl(h, 0.55f, 0.94f), onSurface = Color.hsl(h, 0.35f, 0.11f),
            surfaceContainerLow = Color.hsl(h, 0.9f, 0.975f), surfaceContainer = Color.hsl(h, 0.9f, 0.975f), surfaceContainerHigh = Color.hsl(h, 0.4f, 0.91f), surfaceContainerHighest = Color.hsl(h, 0.35f, 0.87f),
            onSurfaceVariant = Color.hsl(h, 0.22f, 0.32f), outlineVariant = Color.hsl(h, 0.3f, 0.84f), error = Color(0xFFB3261E),
        )
    }
    val shine = remember(scheme) { shine(scheme) }
    val frame = animateColorAsState(scheme.background, label = "frame")
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        typography = Letters,
        shapes = Shapes(medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp)),
    ) { CompositionLocalProvider(LocalFrame provides frame, LocalShine provides shine, androidx.compose.foundation.LocalIndication provides if (!Feel.light) androidx.compose.material3.ripple() else Bloom(shine.lights), LocalContentColor provides scheme.onBackground, content = content) }
}

@Composable
fun LargeTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp)

/** Inset grouped section with an optional header and footnote. */
@Composable
fun Group(title: String? = null, footer: String? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth()) {
    if (title != null) Text(title, Modifier.padding(start = 16.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    CompositionLocalProvider(LocalInGroup provides true) { Column(Modifier.clip(MaterialTheme.shapes.large).card(MaterialTheme.shapes.large), content = content) }
    if (footer != null) Text(footer, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun Line(
    title: String, detail: String? = null, onClick: (() -> Unit)? = null, leading: (@Composable () -> Unit)? = null, below: @Composable ColumnScope.() -> Unit = {},
    source: MutableInteractionSource = remember { MutableInteractionSource() }, action: Modifier = Modifier, on: Boolean = false, trailing: @Composable () -> Unit = {},
) = Segment(source, if (onClick != null) Modifier.tap(source, onClick) else action, on) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
    below()
}

@Composable
fun hairline() = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)

fun hex(rgb: String) = Color(0xFF000000 or rgb.toLong(16))
