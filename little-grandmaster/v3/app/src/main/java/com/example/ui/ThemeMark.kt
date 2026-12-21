package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * A tiny board picture for a puzzle theme. Drawn, so it never depends on an emoji font.
 * Each theme uses a different mark so Forks, Pins and the mate patterns do not look the same.
 */
@Composable
fun ThemeMark(theme: String, modifier: Modifier = Modifier) {
    val ink = Color(0xFF1F2A44)
    val light = Color(0xFFF0D9B5)
    val dark = Color(0xFFB58863)
    val white = Color(0xFFFFF8EA)
    val mark = Color(0xFFC24E17)
    Canvas(modifier) {
        val n = 3
        val s = size.minDimension / n
        for (r in 0 until n) for (c in 0 until n) {
            drawRect(if ((r + c) % 2 == 0) light else dark, Offset(c * s, r * s), Size(s, s))
        }
        fun piece(c: Int, r: Int, color: Color) = drawCircle(color, s * 0.28f, Offset((c + 0.5f) * s, (r + 0.5f) * s))
        fun line(c1: Int, r1: Int, c2: Int, r2: Int) = drawLine(
            mark, Offset((c1 + 0.5f) * s, (r1 + 0.5f) * s), Offset((c2 + 0.5f) * s, (r2 + 0.5f) * s),
            strokeWidth = s * 0.12f, cap = StrokeCap.Round)
        when (theme) {
            "fork" -> { piece(1, 0, white); piece(0, 2, ink); piece(2, 2, ink); line(1, 0, 0, 2); line(1, 0, 2, 2) }
            "pin" -> { piece(1, 0, white); piece(1, 1, ink); piece(1, 2, Color(0xFFE5484D)); line(1, 0, 1, 2) }
            "skewer" -> { piece(0, 0, Color(0xFFE5484D)); piece(2, 2, ink); line(0, 0, 2, 2) }
            "discover" -> { piece(0, 2, white); piece(1, 1, ink); piece(2, 0, Color(0xFFE5484D)); line(0, 2, 2, 0) }
            "double" -> { piece(0, 2, white); piece(2, 2, white); piece(1, 0, Color(0xFFE5484D)); line(0, 2, 1, 0); line(2, 2, 1, 0) }
            "backrank" -> { piece(0, 2, ink); piece(1, 2, ink); piece(2, 2, ink); piece(2, 0, white) }
            "smothered" -> { piece(1, 1, Color(0xFFE5484D)); piece(0, 0, ink); piece(2, 0, ink); piece(0, 2, ink); piece(2, 2, ink) }
            "pattern" -> { piece(2, 0, white); piece(0, 2, ink); piece(2, 2, Color(0xFFE5484D)) }
            "endgame" -> { piece(0, 2, white); piece(2, 0, ink) }
            "opening" -> { piece(1, 1, white); piece(0, 2, white); piece(2, 2, white) }
            "attack" -> { piece(2, 0, Color(0xFFE5484D)); piece(1, 1, white); line(1, 1, 2, 0) }
            "promo" -> { piece(1, 0, white); drawCircle(mark, s * 0.38f, Offset(1.5f * s, 0.5f * s), style = Stroke(s * 0.08f)) }
            "mate" -> { piece(1, 0, Color(0xFFE5484D)); piece(0, 1, white); piece(2, 1, white) }
            "mate2" -> { piece(1, 0, Color(0xFFE5484D)); piece(0, 2, white); piece(2, 2, white); line(0, 2, 1, 0) }
            "trap" -> { piece(2, 1, ink); drawRect(mark, Offset(2 * s + s * 0.15f, s + s * 0.15f), Size(s * 0.7f, s * 0.7f), style = Stroke(s * 0.08f)) }
            "deflect" -> { piece(0, 1, ink); piece(2, 1, white); line(0, 1, 2, 1) }
            "attract" -> { piece(1, 2, ink); piece(1, 0, white); line(1, 2, 1, 0) }
            "guard" -> { piece(1, 1, ink); piece(2, 0, white); line(2, 0, 1, 1) }
            "xray" -> { piece(0, 1, white); piece(1, 1, ink); piece(2, 1, Color(0xFFE5484D)); line(0, 1, 2, 1) }
            "quiet" -> piece(1, 1, white)
            "candy" -> { piece(0, 2, ink); piece(2, 0, white) }
            else -> piece(1, 1, ink)
        }
    }
}
