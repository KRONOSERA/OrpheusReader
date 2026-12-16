package eu.kanade.presentation.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import eu.kanade.domain.ui.model.ThemeSelection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ThemeRegistryTest {
    @Test
    fun allExistingThemesMigrateToRegisteredIds() {
        val names = listOf(
            "DEFAULT", "MONET", "CATPPUCCIN", "GREEN_APPLE", "LAVENDER", "MIDNIGHT_DUSK",
            "NORD", "STRAWBERRY_DAIQUIRI", "TAKO", "TEALTURQUOISE", "TIDAL_WAVE", "YINYANG",
            "YOTSUBA", "MONOCHROME",
        )
        val ids = names.map(ThemeSelection::canonical)
        assertEquals(27, ThemeRegistry.ids(31).size)
        assertTrue(ids.all { ThemeRegistry.effectiveId(it, 31) in ThemeRegistry.ids(31) })
        assertEquals("yin-yang", ThemeRegistry.effectiveId("MONOCHROME", 31))
        assertEquals(ids.distinct(), ids)
        assertEquals("midnight-dusk", ThemeRegistry.effectiveId("DARK_BLUE", 31))
        assertEquals("strawberry-daiquiri", ThemeRegistry.effectiveId("HOT_PINK", 31))
        assertEquals("tidal-wave", ThemeRegistry.effectiveId("BLUE", 31))
    }

    @Test
    fun dynamicColorIsGatedAndUnknownIdsHaveAStableFallback() {
        assertFalse("dynamic" in ThemeRegistry.ids(30))
        assertEquals("default", ThemeRegistry.effectiveId("MONET", 30))
        assertEquals("dynamic", ThemeRegistry.effectiveId("MONET", 31))
        assertEquals("default", ThemeRegistry.effectiveId("unknown", 36))
    }

    @Test
    fun allMaterialRolesAndExtraTokensAreDefined() {
        for (id in ThemeRegistry.ids(30)) {
            val spec = ThemeRegistry.staticSpec(id)
            assertSame(spec, ThemeRegistry.staticSpec(id))
            assertEquals(id, spec.id)
            for (variant in listOf(spec.light, spec.dark, spec.variant(true, true))) {
                val roles = variant.colors.roles()
                assertEquals(48, roles.size)
                assertTrue((roles + listOf(variant.success, variant.warning, variant.readerBackground))
                    .all { it != Color.Unspecified && it.alpha == 1f }, id)
            }
        }
    }

    @Test
    fun allPairedTextRolesMeetAAInBothModesAndAmoled() {
        for (id in ThemeRegistry.ids(30)) {
            val spec = ThemeRegistry.staticSpec(id)
            for (variant in listOf(spec.light, spec.dark, spec.variant(true, true))) {
                with(variant.colors) {
                    val pairs = listOf(
                        onBackground to background, onSurface to surface, onSurfaceVariant to surfaceVariant,
                        inverseOnSurface to inverseSurface, onPrimary to primary, onSecondary to secondary,
                        onTertiary to tertiary, onPrimaryContainer to primaryContainer,
                        onSecondaryContainer to secondaryContainer, onTertiaryContainer to tertiaryContainer,
                        onError to error, onErrorContainer to errorContainer, variant.success to surface,
                        variant.warning to surface, onPrimaryFixed to primaryFixed, onPrimaryFixed to primaryFixedDim,
                        onPrimaryFixedVariant to primaryFixed, onPrimaryFixedVariant to primaryFixedDim,
                        onSecondaryFixed to secondaryFixed, onSecondaryFixed to secondaryFixedDim,
                        onSecondaryFixedVariant to secondaryFixed, onSecondaryFixedVariant to secondaryFixedDim,
                        onTertiaryFixed to tertiaryFixed, onTertiaryFixed to tertiaryFixedDim,
                        onTertiaryFixedVariant to tertiaryFixed, onTertiaryFixedVariant to tertiaryFixedDim,
                    )
                    pairs.forEachIndexed { index, (fg, bg) ->
                        assertTrue(contrast(fg, bg) >= 4.5f, "$id pair $index $fg on $bg")
                    }
                }
            }
        }
    }

    @Test
    fun amoledDoesNotMutateNormalPaletteOrLightMode() {
        for (id in ThemeRegistry.ids(30)) {
            val spec = ThemeRegistry.staticSpec(id)
            val black = spec.variant(true, true)
            assertSame(spec.light, spec.variant(false, true))
            assertSame(spec.dark, spec.variant(true, false))
            assertEquals(Color.Black, black.colors.background)
            assertEquals(Color.Black, black.colors.surface)
            assertEquals(Color.Black, black.readerBackground)
            assertEquals(Color.Black, black.colors.surfaceTint)
            assertEquals(Color.Black, black.colors.surfaceVariant)
            assertEquals(Color.Black, black.colors.surfaceContainerLow)
            assertEquals(Color.Black, black.colors.surfaceContainer)
            assertEquals(spec.dark.colors.primary, black.colors.primary)
        }
    }

    @Test
    fun rejectsUnusableEffectParameters() {
        val gradient = listOf(GradientStop(0f, Color.Black), GradientStop(1f, Color.White))
        assertThrows(IllegalArgumentException::class.java) {
            ThemeEffects(EffectType.SLOW_TIDE, gradient, gradient.reversed())
        }
        assertThrows(IllegalArgumentException::class.java) {
            ThemeEffects(EffectType.NEON_DRIFT, gradient, gradient, speed = Float.NaN)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ThemeEffects(EffectType.SLOW_BLOOM, gradient, gradient, intensity = -1f)
        }
    }

    private fun ColorScheme.roles() = listOf(
        primary, onPrimary, primaryContainer, onPrimaryContainer, inversePrimary,
        secondary, onSecondary, secondaryContainer, onSecondaryContainer,
        tertiary, onTertiary, tertiaryContainer, onTertiaryContainer,
        background, onBackground, surface, onSurface, surfaceVariant, onSurfaceVariant,
        surfaceTint, inverseSurface, inverseOnSurface, error, onError, errorContainer, onErrorContainer,
        outline, outlineVariant, scrim, surfaceBright, surfaceDim, surfaceContainer, surfaceContainerHigh,
        surfaceContainerHighest, surfaceContainerLow, surfaceContainerLowest,
        primaryFixed, primaryFixedDim, onPrimaryFixed, onPrimaryFixedVariant,
        secondaryFixed, secondaryFixedDim, onSecondaryFixed, onSecondaryFixedVariant,
        tertiaryFixed, tertiaryFixedDim, onTertiaryFixed, onTertiaryFixedVariant,
    )
}
