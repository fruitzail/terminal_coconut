package app.coconut.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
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
    secondaryContainer = Color(0xFFF0E2D4), onSecondaryContainer = Color(0xFF3A2A1C),
    background = Color(0xFFF2F1F6), onBackground = Color(0xFF1C1B1A), surface = Color(0xFFF2F1F6), onSurface = Color(0xFF1C1B1A),
    surfaceContainerLow = Color.White, surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFE9E7EC), surfaceContainerHighest = Color(0xFFE1DFE4),
    onSurfaceVariant = Color(0xFF66636A), outlineVariant = Color(0xFFDEDCE2), error = Color(0xFFB3261E),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFF2B66D), onPrimary = Color(0xFF3D2300), primaryContainer = Color(0xFF573A17), onPrimaryContainer = Color(0xFFFFDDBB),
    secondaryContainer = Color(0xFF3A3029), onSecondaryContainer = Color(0xFFF0E2D4),
    background = Color.Black, onBackground = Color(0xFFECE9E6), surface = Color.Black, onSurface = Color(0xFFECE9E6),
    surfaceContainerLow = Color(0xFF1C1B1D), surfaceContainer = Color(0xFF1C1B1D), surfaceContainerHigh = Color(0xFF2B2A2D), surfaceContainerHighest = Color(0xFF39383B),
    onSurfaceVariant = Color(0xFFA5A1A6), outlineVariant = Color(0xFF343337), error = Color(0xFFFF8F86),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CoconutTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) = MaterialExpressiveTheme(
    colorScheme = if (dark) Dark else Light,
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
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) { Column(content = content) }
    if (footer != null) Text(footer, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun Line(title: String, detail: String? = null, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    trailing()
}

@Composable
fun Divide() = HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

@Composable
fun hairline() = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)

fun hex(rgb: String) = Color(0xFF000000 or rgb.toLong(16))
