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

@Composable
fun swatch(space: Int): Color = if (space == WALLPAPER && Build.VERSION.SDK_INT >= 31) dynamicLightColorScheme(LocalContext.current).primary else if (space == SKY) Color(0xFF1FB870) else Color.hsl(hue(space), 0.72f, 0.56f)

/** Material You colours, arranged so the frame is the strongest surface, as in the built-in colours. */
@RequiresApi(31)
private fun wallpaperScheme(context: Context, dark: Boolean): ColorScheme =
    if (dark) dynamicDarkColorScheme(context).let { it.copy(background = it.surfaceContainer, onBackground = it.onSurface, surface = it.surfaceContainerLow, surfaceContainerLow = it.surfaceContainerHigh, surfaceContainer = it.surfaceContainerHigh, surfaceContainerHigh = it.surfaceContainerHighest) }
    else dynamicLightColorScheme(context).let { it.copy(background = it.primaryContainer, onBackground = it.onPrimaryContainer, surface = it.surfaceContainer, surfaceContainerLow = it.surfaceContainerLowest, surfaceContainer = it.surfaceContainerLowest, primaryContainer = it.secondaryContainer, onPrimaryContainer = it.onSecondaryContainer) }

/** The frame colour, animated between spaces. Read it while drawing so a change repaints without recomposing. */
val LocalFrame = staticCompositionLocalOf<State<Color>> { error("No theme") }

/** Figtree (SIL Open Font License), with the Latin letters and the weights we use. Other scripts are written in the phone's own font, and so is all of Vietnamese, as Figtree lacks some of its letters. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
internal val Sans: androidx.compose.ui.text.font.FontFamily = if (java.util.Locale.getDefault().language == "vi") androidx.compose.ui.text.font.FontFamily.Default else androidx.compose.ui.text.font.FontFamily(listOf(300, 400, 500, 600, 700).map { w -> androidx.compose.ui.text.font.Font(app.coconut.R.font.sans, androidx.compose.ui.text.font.FontWeight(w), variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(w))) })

/** Material spaces its small text widely. Closer letters read calmer in lists. */
private val Letters = androidx.compose.material3.Typography().run {
    fun androidx.compose.ui.text.TextStyle.close(by: Float = 0f) = copy(fontFamily = Sans, letterSpacing = by.sp)
    copy(displayLarge = displayLarge.close(), displayMedium = displayMedium.close(), displaySmall = displaySmall.close(), headlineLarge = headlineLarge.close(), headlineMedium = headlineMedium.close(), headlineSmall = headlineSmall.close(), titleLarge = titleLarge.close(), titleMedium = titleMedium.close(), titleSmall = titleSmall.close(),
        bodyLarge = bodyLarge.close(), bodyMedium = bodyMedium.close(), bodySmall = bodySmall.close(), labelLarge = labelLarge.close(), labelMedium = labelMedium.close(), labelSmall = labelSmall.close(0.1f))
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
        if (space == WALLPAPER && Build.VERSION.SDK_INT >= 31) wallpaperScheme(context, dark) else if (space == SKY) (if (dark) SkyNight else SkyDay) else if (dark) darkColorScheme(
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
    val frame = animateColorAsState(scheme.background, label = "frame")
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        typography = Letters,
        shapes = Shapes(medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp)),
    ) { CompositionLocalProvider(LocalFrame provides frame, androidx.compose.foundation.LocalIndication provides if (!Feel.light) androidx.compose.material3.ripple() else if (space == SKY) Bloom() else Bloom(listOf(scheme.tertiary, scheme.secondary)), LocalContentColor provides scheme.onBackground, content = content) }
}

@Composable
fun LargeTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp)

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
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
    below()
}

@Composable
fun hairline() = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)

fun hex(rgb: String) = Color(0xFF000000 or rgb.toLong(16))
