package com.mi.oruviax.ui

import android.app.LocaleManager
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.graphics.withSave
import com.mi.oruviax.R
import java.util.Locale

internal data class HomeRegion(val summary: String, val flag: String? = null)

private val nvRegions = mapOf(
    "10010111" to "CN", "00011010" to "TW", "00110111" to "RU",
    "01000100" to "GDPR_EU", "10001101" to "GDPR_EUROPE",
    "00011011" to "IN", "00110011" to "ID", "00111000" to "MY",
    "00111001" to "TH", "00111110" to "PH", "10000011" to "SA",
    "10011010" to "LATAM", "10011110" to "BR", "10100110" to "MEA",
)

private val regionProperties = listOf(
    "ro.oplus.regionmark", "ro.oplus.region", "ro.vendor.oplus.regionmark",
    "persist.sys.oplus.region", "ro.product.locale.region",
)

// ONextBox's firmware identifiers take priority over the current UI language.
internal fun homeRegionCode(locale: Locale, property: (String) -> String?): String {
    val nv = property("ro.build.oplus_nv_id")?.trim()
        ?.takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }
    if (nv != null) nvRegions[nv]?.let { return it }
    for (key in regionProperties) {
        val raw = property(key)?.trim()?.uppercase(Locale.ROOT)?.replace('-', '_') ?: continue
        when (raw) {
            "HONG_KONG" -> return "HK"
            "GDPR_EU", "GDPR_EUROPE", "LATAM" -> return raw
        }
        when (val code = raw.substringAfterLast('_')) {
            "INDIA" -> return "IN"
            "CHINA" -> return "CN"
            "HONGKONG" -> return "HK"
            "TAIWAN" -> return "TW"
            "GLOBAL", "ROW", "WW", "EUEX" -> return "GLO"
            else -> if (code.length in 2..3 && code.all { it in 'A'..'Z' }) return code
        }
    }
    return if (nv != null) "NV $nv" else locale.country.ifBlank { "XX" }.uppercase(Locale.ROOT)
}

private val isoCountries = Locale.getISOCountries().toSet()
// The original COLRv1 font also includes these non-ISO regional indicator pairs.
private val flagRegions = isoCountries + setOf("AC", "CP", "CQ", "DG", "EA", "EU", "IC", "TA", "UN", "XK")

internal fun formatHomeRegion(code: String, locale: Locale, label: (Int) -> String): HomeRegion {
    val language = if (locale.language == "ja" && locale.country == "CN") Locale.TRADITIONAL_CHINESE else locale
    fun country(region: String) = Locale.Builder().setRegion(region).build().getDisplayCountry(language)
    return when (code) {
        "EU", "GDPR_EU" -> HomeRegion("GDPR ${country("EU")}", "🇪🇺")
        "GDPR_EUROPE" -> HomeRegion("GDPR ${label(R.string.home_region_europe)}", "🇪🇺")
        "LATAM" -> HomeRegion("LATAM ${label(R.string.home_region_latam)}")
        "ME", "MEA" -> HomeRegion("MEA ${label(R.string.home_region_mea)}")
        "GLO" -> HomeRegion("GLO ${label(R.string.home_region_global)} 🌐")
        else -> {
            val name = if (code in isoCountries) country(code) else ""
            val flag = if (code in flagRegions) buildString {
                for (letter in code) appendCodePoint(0x1F1E6 + (letter - 'A'))
            } else null
            HomeRegion("$code $name".trimEnd(), flag)
        }
    }
}

@Composable
internal fun rememberHomeRegion(): HomeRegion {
    val locale = LocalConfiguration.current.locales[0]
    val resources = LocalResources.current
    val context = LocalContext.current
    return remember(context, resources, locale) {
        // Changing the app language translates the name, never the device's fallback region.
        val system = context.getSystemService(LocaleManager::class.java)?.systemLocales?.get(0) ?: locale
        formatHomeRegion(homeRegionCode(system, ::deviceSystemProperty), locale, resources::getString)
    }
}

@Composable
internal fun HomeRegionFlag(region: HomeRegion, modifier: Modifier = Modifier) {
    val flag = region.flag ?: return
    val resources = LocalResources.current
    val paint = remember(resources) {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = resources.getFont(R.font.discord_twemoji_flags)
            textSize = 128f
            color = android.graphics.Color.WHITE
        }
    }
    // Size the visible ink to the Android artwork slot, excluding the font's line metrics.
    val bounds = remember(paint, flag) {
        Rect().also { paint.getTextBounds(flag, 0, flag.length, it) }
    }
    if (bounds.isEmpty) return
    Box(modifier.size(40.dp), contentAlignment = Alignment.CenterEnd) {
        Canvas(
            Modifier.aspectRatio(bounds.width().toFloat() / bounds.height())
                .testTag("homeRegionFlag").semantics { text = AnnotatedString(flag) },
        ) {
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.withSave {
                    scale(size.width / bounds.width(), size.height / bounds.height())
                    drawText(flag, -bounds.left.toFloat(), -bounds.top.toFloat(), paint)
                }
            }
        }
    }
}
