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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontFamily
import io.github.umysy.cards.core.Subject

/** 杂志感的纸张配色：浅色像暖白书页，深色像墨纸。改色值要重跑 ContrastTest。 */
@Immutable
data class Palette(
    val paper: Color, val card: Color, val ink: Color, val soft: Color, val line: Color,
    val good: Color, val bad: Color, val meh: Color, val subjects: Map<Subject, Color>,
    /** 卡片里的「怎么用」栏，比卡片深（深色模式下亮）一层。 */
    val inset: Color,
    /** 卡片落在桌面上的影子；深色模式靠明暗分层，不画影子。 */
    val shadow: Color,
)

/** 把强调色淡淡铺在卡片上，用作选中、对错的底色。 */
internal fun Palette.wash(c: Color): Color = c.copy(alpha = 0.10f).compositeOver(card)

internal val Serif = FontFamily.Serif

val LightPalette = Palette(
    paper = Color(0xFFF2ECE0), card = Color(0xFFFFFCF5), ink = Color(0xFF25211B),
    soft = Color(0xFF665E52), line = Color(0xFFDDD4C4),
    good = Color(0xFF2F6B49), bad = Color(0xFFA53E33), meh = Color(0xFF7D5A12),
    subjects = mapOf(
        Subject.PSY to Color(0xFF7F4672), Subject.LOGIC to Color(0xFF2C5782), Subject.UX to Color(0xFF2F6B49),
        Subject.UI to Color(0xFF8F4A1B), Subject.EGG to Color(0xFF72571B), Subject.AI to Color(0xFF545493),
    ),
    inset = Color(0xFFF6F0E4), shadow = Color(0xFF5A4A30),
)

val DarkPalette = Palette(
    paper = Color(0xFF161512), card = Color(0xFF201E1A), ink = Color(0xFFE6DFD1),
    soft = Color(0xFFA89F8F), line = Color(0xFF3B372F),
    good = Color(0xFF78B892), bad = Color(0xFFE5877A), meh = Color(0xFFD6AB59),
    subjects = mapOf(
        Subject.PSY to Color(0xFFCB92BE), Subject.LOGIC to Color(0xFF88ADD7), Subject.UX to Color(0xFF78B892),
        Subject.UI to Color(0xFFDF9D69), Subject.EGG to Color(0xFFCFB472), Subject.AI to Color(0xFFADADE0),
    ),
    inset = Color(0xFF2A2722), shadow = Color.Transparent,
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
