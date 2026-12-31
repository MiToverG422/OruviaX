package com.mi.couiopen17

import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Test

class PreferenceTypographyTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun nativeFontMetricsAtDifferentDensities() {
        instrumentation.runOnMainSync {
            for (density in listOf(Density(1.3125f), Density(2.625f), Density(3.5f), Density(3.5f, 1.3f))) {
                compare(density) { _, sp, spacing ->
                    TextView(context).apply {
                        typeface = Typeface.create(if (sp == 13) "sans-serif" else "sans-serif-medium", Typeface.NORMAL)
                        val px = with(density) { sp.sp.toPx().roundToInt().toFloat() }
                        setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
                        setLineSpacing(0f, spacing)
                        includeFontPadding = true
                    }
                }
            }
        }
    }

    // Opt in on a C17 device. Resolve the ROM's resources without loading Settings code.
    @Test fun installedColorOsSettings() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("compareSettings") == "true")
        val pkg = "com.android.settings"
        val remote = context.createPackageContext(pkg, 0)
        fun styleId(key: String) = remote.resources.getIdentifier(key, "style", pkg).also { check(it != 0) }
        instrumentation.runOnMainSync {
            val settings = ContextThemeWrapper(remote, styleId("Theme.Settings"))
            compare(Density(context)) { key, _, _ -> TextView(settings, null, 0, styleId(key)) }
        }
    }

    private fun compare(density: Density, viewFor: (String, Int, Float) -> TextView) {
        val resolver = createFontFamilyResolver(context)
        val locales = LocaleList(context.resources.configuration.locales.toLanguageTags())
        val measure = TextMeasurer(resolver, locales, density, LayoutDirection.Ltr)
        fun face(weight: FontWeight) = resolver.resolve(FontFamily.SansSerif, weight).value as Typeface
        val styles = preferenceTextStyles(density, face(FontWeight.Normal), face(FontWeight.Medium))
        val width = (235 * density.density).roundToInt()
        val report = StringBuilder()
        for ((name, style, spec) in listOf(
            Triple("COUIPreferenceTitleStyle", styles.title, 16 to 1.158f),
            Triple("COUIPreferenceSummaryStyle", styles.summary, 13 to 1.1739f),
            Triple("couiTextAppearanceSmallButton", styles.category, 12 to 1.143f),
        )) {
            val view = viewFor(name, spec.first, spec.second)
            view.layoutParams = ViewGroup.LayoutParams(width, -2)
            for (text in listOf("标准刷新率", "GitHub@Colorlaris\n酷安@Colorlaris", "屏幕".repeat(10), "屏幕".repeat(19))) {
                view.text = text
                view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                view.layout(0,0,view.measuredWidth,view.measuredHeight)
                val layout = measure.measure(text, style, constraints = Constraints(maxWidth = width))
                val native = view.layout
                val desc = "$name @ $density ${text.take(6)}"
                val end = native.getLineBaseline(native.lineCount - 1)
                report.appendLine("SAMPLE ${density.density}x${density.fontScale} $name ${text.take(4)} " +
                    "${view.height}/${view.baseline}/$end vs ${layout.size.height}/${layout.firstBaseline}/${layout.lastBaseline} lines ${native.lineCount}/${layout.lineCount} bottom ${native.getLineBottom(0)}/${layout.getLineBottom(0)}")
                assertEquals(desc, native.lineCount, layout.lineCount)
                assertEquals(desc, view.baseline.toFloat(), layout.firstBaseline, 1f)
                val tolerance = (native.lineCount - 1).toFloat()
                assertEquals(desc, end.toFloat(), layout.lastBaseline, tolerance)
                assertEquals(desc, view.height.toFloat(), layout.size.height.toFloat(), tolerance)
            }
        }
        instrumentation.sendStatus(0, Bundle().apply { putString("stream", report.toString()) })
    }
}
