package io.github.umysy.cards.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import io.github.umysy.cards.core.Subject

/** 杂志感的纸张配色，颜色和 HTML 原型一致。 */
@Immutable
data class Palette(
    val paper: Color, val card: Color, val ink: Color, val soft: Color, val line: Color,
    val good: Color, val bad: Color, val meh: Color, val subjects: Map<Subject, Color>,
)

val LightPalette = Palette(
    paper = Color(0xFFF6F2EA), card = Color(0xFFFFFDF8), ink = Color(0xFF221F1A),
    soft = Color(0xFF6E665B), line = Color(0xFFE3DCCF),
    good = Color(0xFF3D7A55), bad = Color(0xFFB4483C), meh = Color(0xFF8F6819),
    subjects = mapOf(
        Subject.PSY to Color(0xFF8A4F7D), Subject.LOGIC to Color(0xFF2F5D8A), Subject.UX to Color(0xFF3D7A55),
        Subject.UI to Color(0xFF9E5522), Subject.EGG to Color(0xFF7A5E20), Subject.AI to Color(0xFF5B5B9A),
    ),
)

val DarkPalette = Palette(
    paper = Color(0xFF1D1B18), card = Color(0xFF26231F), ink = Color(0xFFECE6DA),
    soft = Color(0xFFA39A8B), line = Color(0xFF3A352E),
    good = Color(0xFF6BB388), bad = Color(0xFFE07A6D), meh = Color(0xFFD8A94F),
    subjects = mapOf(
        Subject.PSY to Color(0xFFC98BBB), Subject.LOGIC to Color(0xFF7FA8D6), Subject.UX to Color(0xFF6BB388),
        Subject.UI to Color(0xFFE09A62), Subject.EGG to Color(0xFFD1B46B), Subject.AI to Color(0xFFA9A9E0),
    ),
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

@Composable
fun CardsTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val p = if (dark) DarkPalette else LightPalette
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.ink, onPrimary = p.paper, background = p.paper, onBackground = p.ink,
        surface = p.card, onSurface = p.ink, onSurfaceVariant = p.soft, outline = p.line,
        surfaceContainer = p.card, surfaceContainerHigh = p.card,
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
