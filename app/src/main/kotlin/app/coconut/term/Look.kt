package app.coconut.term

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.termux.terminal.TerminalColors
import java.io.File
import java.util.Properties

/** 16 ANSI colours plus foreground, background and cursor, as RGB hex. */
class Palette(val name: String, val foreground: String, val background: String, val cursor: String, val ansi: String) {
    val colors: List<String> get() = ansi.split(' ')
}

enum class TermFont(val label: String, val asset: String?) {
    JETBRAINS("JetBrains Mono", "JetBrainsMono.ttf"),
    FIRA("Fira Code", "FiraCode.ttf"),
    PLEX("IBM Plex Mono", "IBMPlexMono.ttf"),
    SPACE("Space Mono", "SpaceMono.ttf"),
    VT323("VT323", "VT323.ttf"),
    SYSTEM("System", null),
    CUSTOM("Your font", null),
}

enum class CursorShape(val label: String) { BLOCK("Block"), UNDERLINE("Underline"), BAR("Bar") }

/** Everything about how the terminal looks. Compose state, so open terminals restyle as it changes. */
class Look(private val context: Context) {
    private val prefs = context.getSharedPreferences("look", Context.MODE_PRIVATE)
    private val customFile = File(context.filesDir, "custom-font")
    private val cache = HashMap<TermFont, Typeface>()

    var font by mutableStateOf(enumValues<TermFont>().find { it.name == prefs.getString("font", null) } ?: TermFont.JETBRAINS)
        private set
    var palette by mutableStateOf(PALETTES.find { it.name == prefs.getString("palette", null) } ?: PALETTES.first())
        private set
    /** In sp, and not a whole number: pinching is smooth. Older versions kept a whole one. */
    var size by mutableStateOf((prefs.all["size"] as? Number)?.toFloat() ?: 13f)
        private set
    var cursor by mutableStateOf(CursorShape.entries[prefs.getInt("cursor", 0)])
        private set
    var blink by mutableStateOf(prefs.getBoolean("blink", true))
        private set
    var extraKeys by mutableStateOf(prefs.getBoolean("keys", true))
        private set
    var keepAwake by mutableStateOf(prefs.getBoolean("awake", false))
        private set
    /** Bumped when a new custom font replaces the old one under the same enum value. */
    var fontVersion by mutableIntStateOf(0)
        private set

    init { publishColors() }

    val hasCustomFont get() = customFile.exists()

    fun typeface(f: TermFont = font): Typeface = cache.getOrPut(f) {
        when {
            f == TermFont.CUSTOM -> runCatching { Typeface.createFromFile(customFile) }.getOrDefault(Typeface.MONOSPACE)
            f.asset == null -> Typeface.MONOSPACE
            else -> Typeface.Builder(context.assets, "fonts/${f.asset}")
                .apply { if (f == TermFont.FIRA) setFontVariationSettings("'wght' 400") }.build() ?: Typeface.MONOSPACE
        }
    }

    fun chooseFont(f: TermFont) { font = f; prefs.edit().putString("font", f.name).apply() }
    fun choosePalette(p: Palette) { palette = p; publishColors(); prefs.edit().putString("palette", p.name).apply() }
    fun chooseSize(sp: Float) { size = sp.coerceIn(SIZES.first.toFloat(), SIZES.last.toFloat()); prefs.edit().putFloat("size", size).apply() }
    fun chooseCursor(c: CursorShape) { cursor = c; prefs.edit().putInt("cursor", c.ordinal).apply() }
    fun toggleBlink() { blink = !blink; prefs.edit().putBoolean("blink", blink).apply() }
    fun toggleKeys() { extraKeys = !extraKeys; prefs.edit().putBoolean("keys", extraKeys).apply() }
    fun toggleAwake() { keepAwake = !keepAwake; prefs.edit().putBoolean("awake", keepAwake).apply() }

    /** Returns false, leaving the current font alone, if the file is not a font Android can read. */
    fun importFont(uri: Uri): Boolean {
        val candidate = File(context.cacheDir, "font-import")
        val ok = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { i -> candidate.outputStream().use { i.copyTo(it) } }
            // Builder returns null for unreadable files, where createFromFile silently falls back.
            requireNotNull(Typeface.Builder(candidate).build())
            candidate.copyTo(customFile, overwrite = true)
        }.isSuccess
        candidate.delete()
        if (ok) { cache.remove(TermFont.CUSTOM); fontVersion++; chooseFont(TermFont.CUSTOM) }
        return ok
    }

    private fun publishColors() {
        TerminalColors.COLOR_SCHEME.updateWith(Properties().apply {
            palette.colors.forEachIndexed { i, c -> setProperty("color$i", "#$c") }
            setProperty("foreground", "#${palette.foreground}")
            setProperty("background", "#${palette.background}")
            setProperty("cursor", "#${palette.cursor}")
        })
    }

    companion object {
        val SIZES = 8..28
        val PALETTES = listOf(
            Palette("Coconut", "EFE6DC", "17110E", "F2B66D", "2B211C E5736B 9CC58A F2B66D 7FA9D6 C79BD2 7CC4BE D9CDC1 6E5D52 FF8F86 B4DDA1 FFCB8A 9CC3EE DFB4EA 98DDD7 FFF6E9"),
            Palette("Root", "C8D3CC", "050706", "E0312E", "101514 E0312E 5FB878 D7A13B 4E86B5 A5587C 4FA6A0 AEBBB3 4A5551 FF5A52 7FD897 F2C063 6EA8DA C97BA0 6FC9C2 F1F7F3"),
            Palette("Amber CRT", "FFB000", "120A00", "FFD37A", "1F1300 E06A00 D99A00 FFB000 B87800 E08A2E F0A830 FFC85A 6B4700 FF8A1F F2B21C FFC94D D99430 FFA64D FFC266 FFE3AD"),
            Palette("Dracula", "F8F8F2", "282A36", "F8F8F2", "21222C FF5555 50FA7B F1FA8C BD93F9 FF79C6 8BE9FD F8F8F2 6272A4 FF6E6E 69FF94 FFFFA5 D6ACFF FF92DF A4FFFF FFFFFF"),
            Palette("Nord", "D8DEE9", "2E3440", "D8DEE9", "3B4252 BF616A A3BE8C EBCB8B 81A1C1 B48EAD 88C0D0 E5E9F0 4C566A BF616A A3BE8C EBCB8B 81A1C1 B48EAD 8FBCBB ECEFF4"),
            Palette("Midnight", "E6E6E6", "000000", "0A84FF", "1C1C1E FF453A 32D74B FFD60A 0A84FF BF5AF2 64D2FF D1D1D6 636366 FF6961 5DE670 FFE04D 409CFF DA8FFF 8CE1FF FFFFFF"),
            Palette("Paper", "2B2B2F", "FAFAF7", "8A5A00", "2B2B2F B3261E 2E6B34 8A5A00 1F5FA8 7B3E98 0F6B70 6B6B70 55555A C93A31 3B8042 A06B00 2C72C4 9250B3 16808A 1C1C1E"),
        )
    }
}
