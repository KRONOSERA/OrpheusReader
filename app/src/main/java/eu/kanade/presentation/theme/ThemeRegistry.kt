package eu.kanade.presentation.theme

import android.content.Context
import android.os.Build
import androidx.annotation.StyleRes
import dev.icerock.moko.resources.StringResource
import eu.kanade.domain.ui.model.ThemeSelection
import eu.kanade.presentation.theme.colorscheme.MonetColorScheme
import eu.kanade.tachiyomi.R
import tachiyomi.i18n.MR

internal object ThemeRegistry {
    private data class Entry(val name: StringResource, val data: ThemeFile, val spec: Lazy<ThemeSpec>)

    private fun entry(
        id: String,
        title: StringResource,
        light: String,
        dark: String,
        effect: EffectType? = null,
    ): Pair<String, Entry> {
        val file = ThemeFile(
            id, Swatches.of(light.split(" ") + "BA1A1A"), Swatches.of(dark.split(" ") + "FFB4AB"),
            radius = when (id) {
                "ink-paper", "high-contrast" -> 4
                "sakura-night", "lavender", "green-apple" -> 18
                else -> 12
            },
            effect = effect?.name.orEmpty(),
            strict = id == "yin-yang" || id == "high-contrast",
        )
        return id to Entry(title, file, lazy { file.spec(id, title, custom = false) })
    }

    private val catalog = linkedMapOf(
        entry("default", MR.strings.omf_pal_default,
            "FFF6F8 FFFBFC 28131B B51242 834254", "150E13 23171F FFE9EF FF84A3 EBA7BE"),
        entry("green-apple", MR.strings.omf_pal_green_apple,
            "F3FAE7 FBFFF6 152B0B 356700 45663A", "10190C 1E2C14 E7F8DB A0DC50 BBDC94"),
        entry("lavender", MR.strings.omf_pal_lavender,
            "F8F4FF FFFBFF 251737 704399 864F79", "181123 2A2038 F1E8FF CBA8FF F1B2DD"),
        entry("midnight-dusk", MR.strings.omf_pal_midnight_dusk,
            "F1F1FF F8F8FF 161733 493FAB 994A75", "0D1027 1C2140 E1E8FF B6AEFF FF9DBB", EffectType.STARFIELD),
        entry("strawberry-daiquiri", MR.strings.omf_pal_strawberry_daiquiri,
            "FFF0F1 FFF9F9 39151F B3173A A33269", "260E1A 401526 FFE5ED FF7590 FCB2DE"),
        entry("tako", MR.strings.omf_pal_tako,
            "FFF5EF FFFBFA 322041 743F90 A64A21", "201730 342440 FCEAFF E2A7FF FFA673"),
        entry("teal-turquoise", MR.strings.omf_pal_teal_turquoise,
            "E8FCF7 F6FFFD 062D2B 006A68 006879", "061C1D 133234 D4FFF4 44E2CA 58CFE7"),
        entry("tidal-wave", MR.strings.omf_pal_tidal_wave,
            "EDF7FF FAFCFF 0E263E 075FA5 00687D", "071828 102B42 D9EEFF 67BFFF 63DFEF", EffectType.SLOW_TIDE),
        entry("yin-yang", MR.strings.omf_pal_yin_yang,
            "FFFFFF FFFFFF 000000 000000 000000", "000000 000000 FFFFFF FFFFFF FFFFFF"),
        entry("yotsuba", MR.strings.omf_pal_yotsuba,
            "FFF7E6 FFFCF0 372606 994400 366524", "1D1910 332918 FFF2CC FFAD56 B2DC79"),
        entry("catppuccin", MR.strings.omf_pal_catppuccin,
            "EFF1F5 CCD0DA 4C4F69 8839EF 1E66F5", "1E1E2E 313244 CDD6F4 CBA6F7 89B4FA"),
        entry("dracula", MR.strings.omf_pal_dracula,
            "F9F5FF F3EBFB 30253D 6236A0 9B216B", "282A36 44475A F8F8F2 BD93F9 FF79C6"),
        entry("nord", MR.strings.omf_pal_nord,
            "ECEFF4 E5E9F0 2E3440 305D75 405675", "2E3440 3B4252 ECEFF4 88C0D0 81A1C1"),
        entry("gruvbox", MR.strings.omf_pal_gruvbox,
            "FBF1C7 F2E5BC 3C3836 904500 386244", "282828 3C3836 EBDBB2 FABD2F 8EC07C"),
        entry("tokyo-night", MR.strings.omf_pal_tokyo_night,
            "EDF0FA E1E7FA 263252 254EAA 603D9F", "1A1B26 24283B C0CAF5 7AA2F7 BB9AF7"),
        entry("rose-pine", MR.strings.omf_pal_rose_pine,
            "FAF4ED FFFAF3 575279 A43664 694990", "191724 1F1D2E E0DEF4 EB6F92 C4A7E7"),
        entry("everforest", MR.strings.omf_pal_everforest,
            "FFFBEF F1F0DD 364740 486527 246449", "2D353B 343F44 D3C6AA A7C080 83C092"),
        entry("solarized", MR.strings.omf_pal_solarized,
            "FDF6E3 EEE8D5 657B83 268BD2 2AA198", "002B36 073642 839496 268BD2 2AA198"),
        entry("one-dark", MR.strings.omf_pal_one_dark,
            "F5F6FA E9ECF3 282C34 175C99 773C86", "282C34 353B45 ABB2BF 61AFEF C678DD"),
        entry("orpheus-gold", MR.strings.omf_pal_orpheus_gold,
            "FFF8E9 FFFCF4 291A07 845608 5C38A6", "0F0D14 201C29 F9EFDF E0B15A 8C6BD1", EffectType.GOLD_SHIMMER),
        entry("ink-paper", MR.strings.omf_pal_ink_paper,
            "F6F3EC FFFDF8 14110F C0392B 46413C", "14110F 24211F F6F3EC F38C80 E1D2BF"),
        entry("neon-tokyo", MR.strings.omf_pal_neon_tokyo,
            "EBFCFF F9FDFF 0B0B1A 00606C B0005E", "0B0B1A 18182D EAFBFF 00F0FF FF2E97", EffectType.NEON_DRIFT),
        entry("sakura-night", MR.strings.omf_pal_sakura_night,
            "FFF4F8 FFFAFE 361428 98426D 694780", "1B1220 302037 FFEFF8 F6A5C0 B39DDB", EffectType.PETAL_FALL),
        entry("majorelle-blue", MR.strings.omf_pal_majorelle_blue,
            "F5F4FF FCFAFF 201A44 6050DC 48408D", "12122B 212043 EDEAFF 6050DC C5BEFF", EffectType.SLOW_BLOOM),
        entry("reading-sepia", MR.strings.omf_pal_reading_sepia,
            "F4ECD8 F8F2E2 5B4636 7F4319 65502B", "251E16 342B21 F4ECD8 EAC087 DAC79B"),
        entry("high-contrast", MR.strings.omf_pal_high_contrast,
            "FFFFFF FFFFFF 000000 002E66 3B0050", "000000 000000 FFFFFF FFEB00 4CFFFF"),
    )

    fun ids(sdk: Int = Build.VERSION.SDK_INT): List<String> = buildList {
        add(ThemeSelection.DEFAULT)
        if (sdk >= Build.VERSION_CODES.S) add(ThemeSelection.DYNAMIC)
        addAll(catalog.keys.drop(1))
    }

    fun effectiveId(raw: String, sdk: Int = Build.VERSION.SDK_INT): String {
        val id = ThemeSelection.canonical(raw)
        return when {
            id == ThemeSelection.DYNAMIC && sdk >= Build.VERSION_CODES.S -> id
            id == "monochrome" -> "yin-yang"
            id in catalog -> id
            else -> ThemeSelection.DEFAULT
        }
    }

    @StyleRes
    fun viewStyle(raw: String): Int = when (effectiveId(raw)) {
        ThemeSelection.DYNAMIC -> R.style.Theme_Tachiyomi_Monet
        else -> xmlStyle(effectiveId(raw))
    }

    fun staticSpec(id: String) = catalog.getValue(id).spec.value
    fun data(id: String) = catalog[id]?.data
    fun title(id: String) = if (id == ThemeSelection.DYNAMIC) MR.strings.theme_monet else catalog.getValue(id).name
    fun resolve(context: Context, raw: String, customs: List<SavedTheme> = emptyList()): ThemeSpec {
        customs.firstOrNull { it.id == raw }?.let { return it.file.spec(it.id) }
        val id = effectiveId(raw)
        if (id != ThemeSelection.DYNAMIC) return staticSpec(id)
        return try {
            val monet = MonetColorScheme(context)
            ThemeSpec(id, title(id), monet.lightScheme.toVariant(false), monet.darkScheme.toVariant(true))
        } catch (_: android.content.res.Resources.NotFoundException) {
            staticSpec(ThemeSelection.DEFAULT)
        }
    }
}
