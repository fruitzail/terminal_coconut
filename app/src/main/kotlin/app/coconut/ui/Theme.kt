package app.coconut.ui

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.ColorScheme
import androidx.annotation.RequiresApi
import android.os.Build
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Grouped-list look: grey canvas with white cards in light, true black with raised cards in dark.
private val Light = lightColorScheme(
    primary = Color(0xFF7A4B1E), onPrimary = Color.White, primaryContainer = Color(0xFFFFDDBB), onPrimaryContainer = Color(0xFF2B1700),
    secondary = Color(0xFF6B5744), tertiary = Color(0xFF4F6535), tertiaryContainer = Color(0xFFD9EBB9), onTertiaryContainer = Color(0xFF131F00), outline = Color(0xFF837A72),
    secondaryContainer = Color(0xFFF0E2D4), onSecondaryContainer = Color(0xFF3A2A1C),
    background = Color(0xFFF2F1F6), onBackground = Color(0xFF1C1B1A), surface = Color(0xFFF2F1F6), onSurface = Color(0xFF1C1B1A),
    surfaceContainerLow = Color.White, surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFE9E7EC), surfaceContainerHighest = Color(0xFFE1DFE4),
    onSurfaceVariant = Color(0xFF66636A), outlineVariant = Color(0xFFDEDCE2), error = Color(0xFFB3261E),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFF2B66D), onPrimary = Color(0xFF3D2300), primaryContainer = Color(0xFF573A17), onPrimaryContainer = Color(0xFFFFDDBB),
    secondary = Color(0xFFDCC3AC), tertiary = Color(0xFFB9CF98), tertiaryContainer = Color(0xFF384D1F), onTertiaryContainer = Color(0xFFD9EBB9), outline = Color(0xFF8D857D),
    secondaryContainer = Color(0xFF3A3029), onSecondaryContainer = Color(0xFFF0E2D4),
    background = Color.Black, onBackground = Color(0xFFECE9E6), surface = Color.Black, onSurface = Color(0xFFECE9E6),
    surfaceContainerLow = Color(0xFF1C1B1D), surfaceContainer = Color(0xFF1C1B1D), surfaceContainerHigh = Color(0xFF2B2A2D), surfaceContainerHighest = Color(0xFF39383B),
    onSurfaceVariant = Color(0xFFA5A1A6), outlineVariant = Color(0xFF343337), error = Color(0xFFFF8F86),
)

/** Material You colours in the same arrangement: cards on a quieter canvas, true black in the dark. */
@RequiresApi(31)
private fun wallpaperScheme(context: Context, dark: Boolean): ColorScheme =
    if (dark) dynamicDarkColorScheme(context).let { it.copy(background = Color.Black, surface = Color.Black) }
    else dynamicLightColorScheme(context).let { it.copy(background = it.surfaceContainer, surface = it.surfaceContainer, surfaceContainerLow = it.surfaceContainerLowest, surfaceContainer = it.surfaceContainerLowest) }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CoconutTheme(dark: Boolean = isSystemInDarkTheme(), wallpaper: Boolean = false, content: @Composable () -> Unit) = MaterialExpressiveTheme(
    colorScheme = if (wallpaper && Build.VERSION.SDK_INT >= 31) wallpaperScheme(LocalContext.current, dark) else if (dark) Dark else Light,
    motionScheme = MotionScheme.expressive(),
    shapes = Shapes(medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp)),
    content = content,
)

@Composable
fun LargeTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)

/** Inset grouped section with an optional header and footnote. */
@Composable
fun Group(title: String? = null, footer: String? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth()) {
    if (title != null) Text(title, Modifier.padding(start = 16.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    CompositionLocalProvider(LocalInGroup provides true) { Column(Modifier.clip(MaterialTheme.shapes.large), Arrangement.spacedBy(2.dp), content = content) }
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
