package com.mohammadjafari.sortview.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test

class SortThemesSnackbarContrastTest {
    @Test
    fun inverseSnackbarTextRemainsReadableAcrossEveryAppTheme() {
        SortThemes.KEYS.forEach { key ->
            val scheme = SortThemes.colorSchemeFor(key)
            val messageContrast = contrastRatio(scheme.inverseOnSurface, scheme.inverseSurface)
            assertTrue("Snackbar message contrast for '$key' was only $messageContrast:1", messageContrast >= 4.5)
            val actionContrast = contrastRatio(scheme.inversePrimary, scheme.inverseSurface)
            assertTrue("Snackbar action contrast for '$key' was only $actionContrast:1", actionContrast >= 4.5)
        }
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val first = luminance(foreground)
        val second = luminance(background)
        val brighter = maxOf(first, second)
        val darker = minOf(first, second)
        return (brighter + 0.05) / (darker + 0.05)
    }

    private fun luminance(color: Color): Double {
        fun linear(channel: Float): Double {
            val value = channel.toDouble()
            return if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
    }
}
