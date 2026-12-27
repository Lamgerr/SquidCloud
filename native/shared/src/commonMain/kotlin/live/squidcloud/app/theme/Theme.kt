package live.squidcloud.app.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * SquidCloud design tokens, ported 1:1 from the web product so the native
 * apps cannot drift from it:
 *
 *  - Landing/auth/onboarding surface: pure black `#000`, panel `#0E0E0E`,
 *    ink white, mute `#A6A6A6`, faint `#6E6E6E`, hairlines at white 13%/8%,
 *    single brand accent `#FF571A` (see `.jp` in src/pages/Index.tsx and
 *    `AUTH_CSS` in src/pages/Auth.tsx).
 *  - Dashboard surface: opaque panel `#191C1A`, ink `#E8E7E1`
 *    (see `PAGES_CSS` in src/components/dashboard/tokens.ts).
 *  - Type: Geist Pixel for display headings, Geist Mono for labels/data,
 *    Geist Sans for UI text. The Geist files are not bundled yet — Mono is
 *    the closest system fallback for both pixel and mono duties.
 *    TODO(fonts): drop the three Geist cuts into composeResources and map
 *    them here; every screen already speaks in these roles.
 *  - Corners: square (0dp) on the public-direction surfaces, 12dp controls
 *    inside the app shell — the same split the web makes between `.jp` and
 *    the dashboard primitives.
 *  - One accent, one primary action per view. Hairlines, not shadows.
 */
object SquidColor {
    val Canvas = Color(0xFF000000)
    val Panel = Color(0xFF0E0E0E)
    val Surface = Color(0xFF191C1A)
    val SurfaceRaised = Color(0xFF1B201D)
    val Ink = Color(0xFFFFFFFF)
    val Bone = Color(0xFFE8E7E1)
    val Mute = Color(0xFFA6A6A6)
    val Faint = Color(0xFF6E6E6E)
    val DimInk = Color(0xFF5C5C58)
    val Brand = Color(0xFFFF571A)
    val BrandHover = Color(0xFFFF6B35)
    val Amber = Color(0xFFFFC423)
    val Ok = Color(0xFF86C3A1)
    val Danger = Color(0xFFE5796F)

    /** Hairline 13% — borders on the black surfaces. */
    val Line = Color(0x21FFFFFF)

    /** Hairline 8% — dividers inside lists. */
    val LineSoft = Color(0x14FFFFFF)

    /** Translucent fill used by web inputs/buttons (white 2–4%). */
    val FillTint = Color(0x08FFFFFF)
    val FillTintHi = Color(0x0FFFFFFF)
}

object SquidRadius {
    /** Marketing-direction surfaces are square-cornered. */
    val Square = 0.dp

    /** App controls (fields, buttons, cards). */
    val Control = 12.dp
    val Card = 12.dp
}

object SquidType {
    // TODO(fonts): GeistPixel / GeistMono / GeistSans from composeResources.
    val Display = FontFamily.Monospace
    val Mono = FontFamily.Monospace
    val Sans = FontFamily.Default

    val ScreenTitle = TextStyle(
        fontFamily = Display, fontWeight = FontWeight.Normal,
        fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.01).sp
    )
    val HeroClaim = TextStyle(
        fontFamily = Display, fontWeight = FontWeight.Normal,
        fontSize = 34.sp, lineHeight = 40.sp
    )
    val Body = TextStyle(
        fontFamily = Sans, fontWeight = FontWeight.Normal,
        fontSize = 15.sp, lineHeight = 24.sp
    )
    val BodySmall = TextStyle(
        fontFamily = Sans, fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp, lineHeight = 20.sp
    )

    /** Mono eyebrow: 10.5–11px, +0.16em tracking, uppercase. */
    val Eyebrow = TextStyle(
        fontFamily = Mono, fontWeight = FontWeight.Normal,
        fontSize = 10.5.sp, lineHeight = 14.sp, letterSpacing = 1.7.sp
    )
    val MonoData = TextStyle(
        fontFamily = Mono, fontWeight = FontWeight.Normal,
        fontSize = 12.sp, lineHeight = 16.sp
    )
    val Button = TextStyle(
        fontFamily = Sans, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 20.sp
    )
}

data class SquidPalette(
    val background: Color = SquidColor.Canvas,
    val panel: Color = SquidColor.Panel,
    val surface: Color = SquidColor.Surface,
    val ink: Color = SquidColor.Ink,
    val mute: Color = SquidColor.Mute,
    val faint: Color = SquidColor.Faint,
    val brand: Color = SquidColor.Brand,
    val line: Color = SquidColor.Line,
    val lineSoft: Color = SquidColor.LineSoft,
)

val LocalSquidPalette = staticCompositionLocalOf { SquidPalette() }

@Composable
fun SquidTheme(
    palette: SquidPalette = SquidPalette(),
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalSquidPalette provides palette) {
        Box(modifier = Modifier.fillMaxSize().background(palette.background)) {
            content()
        }
    }
}
