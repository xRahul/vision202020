package `in`.rahulja.vision202020.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {

    @Test
    fun lightThemePrimaryAndRedPassWcagAaForNormalText() {
        assertContrast(SkyBlueDark, LightSurface, 4.5)
        assertContrast(SkyBlueDark, LightSurfaceVariant, 4.5)
        assertContrast(SkyBlueDark, LightBackground, 4.5)
        assertContrast(LightSurface, AlertRed, 4.5)
    }

    @Test
    fun breakScreenTokensPassOnDarkSurfaces() {
        assertContrast(SkyBluePrimary, Color(0xFF020617), 4.5)
        assertContrast(BreakMutedText, Color(0xFF020617), 4.5)
        assertContrast(BreakMutedText, Color(0xFF0F172A), 4.5)
        assertContrast(Color.White, AlertRed, 4.5)
    }

    private fun assertContrast(foreground: Color, background: Color, minimum: Double) {
        val ratio = contrast(foreground, background)
        assertTrue(
            "contrast ${"%.2f".format(ratio)} below $minimum",
            ratio >= minimum
        )
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun luminance(color: Color): Double {
        fun channel(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }
}
