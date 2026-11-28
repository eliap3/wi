package com.wifilogger.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

private val Blue40 = Color(0xFF1565C0)
private val Blue80 = Color(0xFFA9C7FF)
private val Teal40 = Color(0xFF006A60)
private val Teal80 = Color(0xFF53DBC9)

val LightColors = lightColorScheme(
    primary = Blue40,
    secondary = Teal40,
    tertiary = Color(0xFF6A5778),
)

val DarkColors = darkColorScheme(
    primary = Blue80,
    secondary = Teal80,
    tertiary = Color(0xFFD5BEE4),
)

/** Colori semantici per la qualità del segnale e gli avvisi di sicurezza. */
object SignalColors {
    val Excellent = Color(0xFF2E7D32)
    val Good = Color(0xFF7CB342)
    val Fair = Color(0xFFF9A825)
    val Weak = Color(0xFFEF6C00)
    val Bad = Color(0xFFC62828)
    val InRange = Color(0xFF00C853)

    fun forLevel(level: Int): Color = when (level) {
        4 -> Excellent
        3 -> Good
        2 -> Fair
        1 -> Weak
        else -> Bad
    }
}
