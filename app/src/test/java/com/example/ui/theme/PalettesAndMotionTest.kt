package com.example.ui.theme

import com.example.domain.model.ColorPalette
import com.example.domain.model.MotionStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PalettesAndMotionTest {

    @Test
    fun allColorPalettes_provideUniquePrimaryAccentsAndMatchingEnum() {
        val primariesDark = ColorPalette.entries.map { it.spec().darkScheme.primary }.toSet()
        val primariesLight = ColorPalette.entries.map { it.spec().lightScheme.primary }.toSet()
        assertEquals(ColorPalette.entries.size, primariesDark.size)
        assertEquals(ColorPalette.entries.size, primariesLight.size)

        ColorPalette.entries.forEach { palette ->
            val spec = palette.spec()
            assertEquals(palette, spec.palette)
            assertNotEquals(spec.darkScheme.background, spec.darkScheme.onBackground)
            assertNotEquals(spec.lightScheme.background, spec.lightScheme.onBackground)
        }
    }

    @Test
    fun allMotionStyles_haveCrispOrderingAndZeroCartoonOvershoot() {
        val precision = MotionStyle.PRECISION.profile()
        val fluid = MotionStyle.FLUID.profile()
        val cinema = MotionStyle.CINEMA.profile()

        // All springs stay well-damped (>= 0.84) for architectural precision
        MotionStyle.entries.forEach { style ->
            val p = style.profile()
            assertTrue("${style.name} pressDamping must stay well-damped", p.pressDamping >= 0.84f)
            assertTrue("${style.name} heroDamping must stay well-damped", p.heroDamping >= 0.84f)
        }

        assertTrue("Precision should settle faster than Fluid", precision.sheetCascadeDurationMs < fluid.sheetCascadeDurationMs)
        assertTrue("Fluid should settle faster than Cinema", fluid.sheetCascadeDurationMs < cinema.sheetCascadeDurationMs)
        assertTrue("Precision nav should be snappier than Fluid", precision.navDurationMultiplier < fluid.navDurationMultiplier)
        assertTrue("Fluid nav should be snappier than Cinema", fluid.navDurationMultiplier < cinema.navDurationMultiplier)
        assertTrue("Precision color transition should be faster than Cinema", precision.colorTransitionMs < cinema.colorTransitionMs)
    }

    @Test
    fun allColorPalettes_haveStrongContrastAndHarmonizedDualPolarityIcons() {
        ColorPalette.entries.forEach { palette ->
            val spec = palette.spec()
            // Every palette provides distinct dark vs light icon palettes & surfaces
            assertNotEquals("${palette.name} dark/light pdf icon must adapt", spec.darkIcons.glyphPdf, spec.lightIcons.glyphPdf)
            assertNotEquals("${palette.name} dark/light word icon must adapt", spec.darkIcons.glyphWord, spec.lightIcons.glyphWord)
            assertNotEquals("${palette.name} dark/light card fill must differ", spec.darkCardFill, spec.lightCardFill)
            assertNotEquals("${palette.name} dark/light bar fill must differ", spec.darkBarBg, spec.lightBarBg)

            // WCAG contrast checks (>= 4.5 for text/primary controls, >= 3.0 for secondary/icon accents)
            assertTrue(
                "${palette.name} light bg/onBg contrast too low",
                contrastRatio(spec.lightScheme.background, spec.lightScheme.onBackground) >= 7.0
            )
            assertTrue(
                "${palette.name} dark bg/onBg contrast too low",
                contrastRatio(spec.darkScheme.background, spec.darkScheme.onBackground) >= 7.0
            )
            assertTrue(
                "${palette.name} light primary/onPrimary contrast too low",
                contrastRatio(spec.lightScheme.primary, spec.lightScheme.onPrimary) >= 4.5
            )
            assertTrue(
                "${palette.name} dark primary/onPrimary contrast too low",
                contrastRatio(spec.darkScheme.primary, spec.darkScheme.onPrimary) >= 4.5
            )
            assertTrue(
                "${palette.name} light secondary/onSecondary contrast too low",
                contrastRatio(spec.lightScheme.secondary, spec.lightScheme.onSecondary) >= 4.5
            )
            assertTrue(
                "${palette.name} dark secondary/onSecondary contrast too low",
                contrastRatio(spec.darkScheme.secondary, spec.darkScheme.onSecondary) >= 4.5
            )
            assertTrue(
                "${palette.name} light orb content contrast too low",
                contrastRatio(spec.createOrbStartLight, spec.createOrbContentLight) >= 4.5
            )
            assertTrue(
                "${palette.name} dark orb content contrast too low",
                contrastRatio(spec.createOrbStartDark, spec.createOrbContentDark) >= 4.5 &&
                    contrastRatio(spec.createOrbEndDark, spec.createOrbContentDark) >= 4.5
            )
            // Ensure filled badge labels remain legible on every badge hue in both modes
            listOf(
                "pdf" to spec.lightIcons.pdf,
                "word" to spec.lightIcons.word,
                "slides" to spec.lightIcons.slides,
                "utility" to spec.lightIcons.utility,
                "teal" to spec.lightIcons.teal,
                "violet" to spec.lightIcons.violet
            ).forEach { (role, fill) ->
                assertTrue(
                    "${palette.name} light badge $role contrast too low",
                    contrastRatio(fill, spec.lightIcons.badgeContent) >= 4.5
                )
            }
            listOf(
                "pdf" to spec.darkIcons.pdf,
                "word" to spec.darkIcons.word,
                "slides" to spec.darkIcons.slides,
                "utility" to spec.darkIcons.utility,
                "teal" to spec.darkIcons.teal,
                "violet" to spec.darkIcons.violet
            ).forEach { (role, fill) ->
                assertTrue(
                    "${palette.name} dark badge $role contrast too low",
                    contrastRatio(fill, spec.darkIcons.badgeContent) >= 4.5
                )
            }
        }
    }

    private fun contrastRatio(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        val lighter = maxOf(la, lb)
        val darker = minOf(la, lb)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(c: androidx.compose.ui.graphics.Color): Double {
        fun channel(v: Float): Double =
            if (v <= 0.03928f) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    }
}
