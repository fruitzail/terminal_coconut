package app.coconut.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Symbols missing from the small core set. */
object Glyphs {
    private fun glyph(path: String) = lazy { ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).addPath(addPathNodes(path), fill = SolidColor(Color.Black)).build() }
    val Spark by glyph("M12,2l2.2,6.6c0.2,0.6 0.6,1 1.2,1.2L22,12l-6.6,2.2c-0.6,0.2 -1,0.6 -1.2,1.2L12,22l-2.2,-6.6c-0.2,-0.6 -0.6,-1 -1.2,-1.2L2,12l6.6,-2.2c0.6,-0.2 1,-0.6 1.2,-1.2z")
    val Blocks by glyph("M5,4h14a2,2 0,0 1,2 2v3a2,2 0,0 1,-2 2H5a2,2 0,0 1,-2 -2V6a2,2 0,0 1,2 -2zM5,13h14a2,2 0,0 1,2 2v3a2,2 0,0 1,-2 2H5a2,2 0,0 1,-2 -2v-3a2,2 0,0 1,2 -2z")
    val Server by glyph("M4,3h16a1,1 0,0 1,1 1v6a1,1 0,0 1,-1 1H4a1,1 0,0 1,-1 -1V4a1,1 0,0 1,1 -1zM7,8.500a1.500,1.500 0,1 0,0 -3a1.500,1.500 0,0 0,0 3zM4,13h16a1,1 0,0 1,1 1v6a1,1 0,0 1,-1 1H4a1,1 0,0 1,-1 -1v-6a1,1 0,0 1,1 -1zM7,18.500a1.500,1.500 0,1 0,0 -3a1.500,1.500 0,0 0,0 3z")
    val Screen by glyph("M4,4h16a2,2 0,0 1,2 2v10a2,2 0,0 1,-2 2h-6v2h2v2H8v-2h2v-2H4a2,2 0,0 1,-2 -2V6a2,2 0,0 1,2 -2zM4,6v10h16V6z")
    val Box by glyph("M4,3h16a1,1 0,0 1,1 1v4a1,1 0,0 1,-1 1H4a1,1 0,0 1,-1 -1V4a1,1 0,0 1,1 -1zM4,11h16v9a1,1 0,0 1,-1 1H5a1,1 0,0 1,-1 -1zM9,13v2h6v-2z")
    val Prompt by glyph("M5.700,5.300L12.400,12l-6.700,6.700 -1.400,-1.400L9.600,12 4.300,6.700zM12,17h8v2h-8z")
    val Clock by glyph("M13,3a9,9 0,0 0,-9 9H1l3.900,3.900L9,12H6a7,7 0,1 1,2.050 4.950l-1.420,1.420A9,9 0,1 0,13 3zM12,8v5l4.280,2.540 0.720,-1.210 -3.500,-2.080V8z")
    val Link by glyph("M3.900,12c0,-1.710 1.390,-3.100 3.100,-3.100h4V7H7a5,5 0,0 0,0 10h4v-1.900H7c-1.710,0 -3.100,-1.390 -3.100,-3.100zM8,13h8v-2H8zM17,7h-4v1.900h4a3.100,3.100 0,0 1,0 6.200h-4V17h4a5,5 0,0 0,0 -10z")
    val Look by glyph("M12,3a9,9 0,0 0,0 18c0.830,0 1.500,-0.670 1.500,-1.500 0,-0.390 -0.150,-0.740 -0.390,-1.010 -0.230,-0.260 -0.380,-0.610 -0.380,-0.990 0,-0.830 0.670,-1.500 1.500,-1.500H16c2.760,0 5,-2.240 5,-5 0,-4.420 -4.030,-8 -9,-8zM6.500,12a1.500,1.500 0,1 1,0 -3 1.500,1.500 0,0 1,0 3zM9.500,8a1.500,1.500 0,1 1,0 -3 1.500,1.500 0,0 1,0 3zM14.500,8a1.500,1.500 0,1 1,0 -3 1.500,1.500 0,0 1,0 3zM17.500,12a1.500,1.500 0,1 1,0 -3 1.500,1.500 0,0 1,0 3z")
    private fun line(path: String) = lazy { ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).addPath(addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round).build() }
    val Mic by line("M12,3a3,3 0 0,1 3,3v5a3,3 0 0,1 -6,0v-5a3,3 0 0,1 3,-3zM5.75,11.25a6.25,6.25 0 0,0 12.5,0M12,17.5v3.5")
    // These two are Hex's.
    val Close by line("M6,6L18,18M18,6L6,18")
    val Check by line("M4.5,12.5L9.5,17.5L19.5,7.5")
}
