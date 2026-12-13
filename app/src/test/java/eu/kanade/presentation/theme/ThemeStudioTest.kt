package eu.kanade.presentation.theme

import androidx.compose.ui.graphics.Color
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ThemeStudioTest {
    private val neon = ThemeRegistry.data("neon-tokyo")!!

    @Test
    fun importRejectsNonPublicDestinationsWithoutNetworkAccess() {
        listOf("::1", "fc00::1", "fe80::5", "10.1.2.3", "192.168.1.1", "127.0.0.1", "100.64.1.2", "169.254.1.1").forEach {
            assertFalse(ThemeTransfer.publicAddress(java.net.InetAddress.getByName(it)), it)
        }
        listOf("2520::1", "8.8.8.8").forEach {
            assertTrue(ThemeTransfer.publicAddress(java.net.InetAddress.getByName(it)), it)
        }
    }

    @Test
    fun communityAnchorsMatchTheSourceData() {
        val anchors = mapOf(
            "catppuccin" to "1E1E2E 313244 CDD6F4 CBA6F7 89B4FA",
            "dracula" to "282A36 44475A F8F8F2 BD93F9 FF79C6",
            "nord" to "2E3440 3B4252 ECEFF4 88C0D0 81A1C1",
            "gruvbox" to "282828 3C3836 EBDBB2 FABD2F 8EC07C",
            "tokyo-night" to "1A1B26 24283B C0CAF5 7AA2F7 BB9AF7",
            "rose-pine" to "191724 1F1D2E E0DEF4 EB6F92 C4A7E7",
            "everforest" to "2D353B 343F44 D3C6AA A7C080 83C092",
            "solarized" to "002B36 073642 839496 268BD2 2AA198",
            "one-dark" to "282C34 353B45 ABB2BF 61AFEF C678DD",
        )
        for ((id, row) in anchors) assertEquals(row.split(" "), ThemeRegistry.data(id)!!.dark.list().take(5))
        assertEquals("8839EF", ThemeRegistry.data("catppuccin")!!.light.primary)
        assertEquals("5B4636", ThemeRegistry.data("reading-sepia")!!.light.text)
    }

    @Test
    fun strictThemesAndAAAText() {
        val binary = setOf(Color.Black, Color.White)
        for (id in listOf("high-contrast", "yin-yang")) {
            val spec = ThemeRegistry.staticSpec(id)
            for (variant in listOf(spec.light, spec.dark, spec.variant(true, true))) {
                with(variant.colors) {
                    for ((fg, bg) in listOf(onSurface to surface, onBackground to background, primary to surface,
                        secondary to surface, onPrimary to primary, onSecondary to secondary, onError to error,
                        onSurfaceVariant to surfaceVariant, onTertiary to tertiary, onPrimaryContainer to primaryContainer)) {
                        assertTrue(contrast(fg, bg) >= 7, "$id $fg $bg")
                        if (id == "yin-yang") assertTrue(fg in binary && bg in binary)
                    }
                }
            }
        }
    }

    @Test
    fun everyCatalogFileRoundTrips() {
        for (id in ThemeRegistry.ids(30)) {
            val file = ThemeRegistry.data(id)!!
            assertEquals(file, ThemeTransfer.parse(ThemeTransfer.encode(file)))
        }
    }

    @Test
    fun customEffectsAndArabicSurvivePersistence() {
        val file = neon.copy(name = "أزرق ليلي", gradient = listOf("112233", "445566"), speed = 65, intensity = 85)
        val saved = listOf(SavedTheme("custom-9", file))
        assertEquals(saved, ThemeTransfer.saved(ThemeTransfer.save(saved)))
        assertThrows(IllegalArgumentException::class.java) { ThemeTransfer.save(saved + saved) }
        assertEquals(emptyList<SavedTheme>(), ThemeTransfer.saved("bad"))
    }

    @Test
    fun rejectsUntrustedAndOversizedInput() {
        val invalid = listOf(
            neon.copy(version = 9), neon.copy(radius = -1), neon.copy(name = "\u202etest"),
            neon.copy(speed = 300), neon.copy(effect = "script"), neon.copy(gradient = listOf("FFFFFF")),
            neon.copy(dark = neon.dark.copy(text = "#FFFFFF80")),
        )
        invalid.forEach { assertThrows(IllegalArgumentException::class.java) { it.validate() } }
        assertThrows(IllegalArgumentException::class.java) {
            ThemeTransfer.read(ByteArray(65537).inputStream())
        }
        assertThrows(IllegalArgumentException::class.java) { ThemeTransfer.parse("system: base16\nbase00: #445566") }
        assertThrows(IllegalArgumentException::class.java) { ThemeTransfer.repository("base16", "../private") }
        assertThrows(IllegalArgumentException::class.java) { ThemeTransfer.repository("test", "nord") }
        assertTrue(ThemeTransfer.repository("base16", "nord").endsWith("/base16/nord.yaml"))
    }

    @Test
    fun mapsBothTintedFamiliesIncludingBase24ExtendedKeys() {
        for (n in listOf(16, 24)) {
            val entries = (0 until n).joinToString("\n") {
                "  base" + it.toString(16).uppercase().padStart(2, '0') + ": \"#1234" + it.toString(16).padStart(2, '0') + "\""
            }
            val yaml = "system: base$n\nname: Test\nvariant: dark\npalette:\n$entries"
            val parsed = ThemeTransfer.parse(yaml)
            assertEquals(listOf("123400", "123401", "123405", "12340D", "12340E", "123408"), parsed.dark.list())
            assertNotEquals(parsed.dark, parsed.light)
            assertThrows(IllegalArgumentException::class.java) { ThemeTransfer.parse(yaml + "\nbase0a: '#dddddd'") }
        }
    }

    @Test
    fun seedGeneratorProducesDifferentModesAndIdenticalResultsForSameSeed() {
        val day = Swatches.seed("6050DC", false)
        assertEquals(day, Swatches.seed("#6050dc", false))
        assertNotEquals(day, Swatches.seed("6050dc", true))
    }

    @Test
    fun warnsAndCorrectsInsufficientContrast() {
        val unsafe = neon.dark.copy(text = neon.dark.surface)
        assertTrue(unsafe.minimumContrast() < 4.5)
        val output = neon.copy(dark = unsafe).spec("custom-1").dark.colors
        assertTrue(contrast(output.onSurface, output.surface) >= 4.5)
    }

    @Test
    fun staticFallbackIsUsedForPowerSaverLowMemoryAndReducedMotion() {
        val normal = MotionPolicy(foreground = true)
        assertTrue(normal.allowed)
        assertFalse(normal.copy(saving = true).allowed)
        assertFalse(normal.copy(scale = 0f).allowed)
        assertFalse(normal.copy(lowRam = true).allowed)
        assertFalse(normal.copy(interactive = false).allowed)
        assertFalse(normal.copy(foreground = false).allowed)
        assertTrue(normal.copy(scale = 2f).allowed)
    }

    @Test
    fun allSixEffectsHaveFallbacksAndShareOneBudget() {
        val art = ThemeRegistry.ids(30).mapNotNull { ThemeRegistry.staticSpec(it).effects }
        assertEquals(6, art.size)
        assertEquals(6, art.distinctBy { it.type }.size)
        assertTrue(art.all { it.fallback.size >= 2 })
        assertEquals(16, Strength.Low.count(40))
        assertEquals(60, Strength.High.count(40))
        assertEquals(0, Strength.Off.count(40))
        val requests = listOf(0, 27, 60, 18, 60, 18)
        val shares = particleShares(requests)
        assertEquals(60, shares.sum())
        for (i in requests.indices) assertTrue(shares[i] in 0..requests[i])
        assertEquals(18, particleShares(listOf(18)).single())
    }

    @Test
    fun anyGradientStopAtTheBackgroundLimitPreservesAA() {
        for (id in ThemeRegistry.ids(30)) {
            val spec = ThemeRegistry.staticSpec(id)
            for (variant in listOf(spec.light, spec.dark, spec.variant(true, true))) {
                val c = variant.colors
                val limit = maxOverlayAlpha(c.background, c.onBackground)
                val stops = listOf(Color.Black, Color.White, Color.Red, Color.Green, Color.Blue) +
                    spec.effects?.stops.orEmpty().map { it.color }
                for (color in stops) {
                    val fill = mix(c.background, color, limit)
                    assertTrue(contrast(fill, c.onBackground) >= 4.5f, "$id $color")
                }
                assertTrue(contrast(c.onSurface, c.surfaceContainerHighest) >= 4.5f, id)
            }
        }
    }
}
