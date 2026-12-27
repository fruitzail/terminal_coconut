#!/usr/bin/env python3
"""Writes ui/Glyphs.kt. Usage: glyphs.py <unpacked lucide-static>"""
import re, sys
import xml.etree.ElementTree as X
from pathlib import Path

LUCIDE = Path(sys.argv[1])
OUT = Path(__file__).resolve().parent.parent / "app/src/main/kotlin/app/coconut/ui"
GLYPHS = """Blocks blocks|Box box|Check check|Clock clock|Close x|Down chevron-down|Link link|Look palette|Menu menu|Mic mic|Next chevron-right <|Plus plus|Prompt square-terminal|Reload rotate-cw|Return chevron-left <|Screen monitor|Send arrow-up|Server server|Settings settings|Spark sparkles|Trash trash-2|Up chevron-up"""

n = lambda v: f"{float(v):.4f}".rstrip("0").rstrip(".") or "0"
def oval(cx, cy, rx, ry): return f"M{n(cx-rx)} {n(cy)}a{n(rx)} {n(ry)} 0 1 0 {n(2*rx)} 0a{n(rx)} {n(ry)} 0 1 0 {n(-2*rx)} 0Z"
def path(e):
    t = e.tag.split("}")[-1]; g = lambda k, d=0: float(e.get(k, d))
    if t == "path": return e.get("d")
    if t == "circle": return oval(g("cx"), g("cy"), g("r"), g("r"))
    if t == "ellipse": return oval(g("cx"), g("cy"), g("rx"), g("ry"))
    if t == "line": return f"M{n(g('x1'))} {n(g('y1'))}L{n(g('x2'))} {n(g('y2'))}"
    if t in ("polyline", "polygon"):
        p = re.findall(r"-?[\d.]+", e.get("points")); return "M" + "L".join(f"{a} {b}" for a, b in zip(p[::2], p[1::2])) + ("Z" if t == "polygon" else "")
    if t == "rect":
        x, y, w, h = g("x"), g("y"), g("width"), g("height"); r = g("rx", e.get("ry", 0)); a = lambda dx, dy: f"a{n(r)} {n(r)} 0 0 1 {n(dx)} {n(dy)}" if r else ""
        return f"M{n(x+r)} {n(y)}h{n(w-2*r)}{a(r,r)}v{n(h-2*r)}{a(-r,r)}h{n(2*r-w)}{a(-r,-r)}v{n(2*r-h)}{a(r,-r)}Z"
    raise SystemExit(f"{t}?")

def absolute(d):
    """The first point of a path stands on its own, as another path may come before it. What follows it without a letter stays relative."""
    m = re.match(r"m\s*(-?\d*\.?\d+)[\s,]*(-?\d*\.?\d+)\s*(.*)", d, re.S)
    return d if not m else f"M{m[1]} {m[2]}" + ("l" if re.match(r"[-.\d]", m[3]) else "") + m[3]

rows = []
for g in GLYPHS.split("|"):
    name, icon, *flip = g.split(); d = "".join(absolute(path(e)) for e in X.parse(LUCIDE / f"icons/{icon}.svg").getroot())
    rows.append(f'    val {name} by glyph("{d}"{", true" if "<" in flip else ", solid = true" if "*" in flip else ""})')
(OUT / "Glyphs.kt").write_text('''package app.coconut.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Lucide (ISC License), one line of one width. Written by tools/glyphs.py. [mirror]: points the other way in languages written from right to left. */
object Glyphs {
    private fun glyph(path: String, mirror: Boolean = false, solid: Boolean = false) = lazy { ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f, autoMirror = mirror)
        .addPath(addPathNodes(path), fill = if (solid) SolidColor(Color.Black) else null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.75f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build() }
''' + "\n".join(rows) + "\n}\n")
print(len(rows), "glyphs")
