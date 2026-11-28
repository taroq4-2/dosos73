package com.os73.dosos73

import androidx.compose.ui.graphics.toArgb
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class AppResourcesTest {
    @Test
    fun systemSplashUsesTheSameDarkCanvas() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 31)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val theme = context.resources.newTheme().apply { applyStyle(R.style.AppTheme, true) }
        val value = android.util.TypedValue()
        assertTrue(theme.resolveAttribute(android.R.attr.windowSplashScreenBackground, value, true))
        // The launch window and dark app surface use the same canvas.
        assertEquals(DososPalettes.Dark.background.toArgb(), value.data)
    }
    @Test
    fun adaptiveForegroundHasDensityIndependentSize() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resources = context.resources
        val icon = resources.getDrawable(R.drawable.ic_brand_neon, context.theme)
        val widthDp = icon.intrinsicWidth / resources.displayMetrics.density
        assertEquals(108f, widthDp, 1f)
    }

    @Test
    fun launcherProvidesAThemedIconOnAndroid13() {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val icon = context.getDrawable(R.mipmap.ic_launcher)
        assertTrue(icon is android.graphics.drawable.AdaptiveIconDrawable)
        assertNotNull((icon as android.graphics.drawable.AdaptiveIconDrawable).monochrome)
    }

    @Test
    fun advertisedLanguagesMatchShippedTranslations() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val locales = mutableSetOf<String>()
        resources.getXml(R.xml.locales_config).use { parser ->
            while (parser.eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (
                    parser.eventType == org.xmlpull.v1.XmlPullParser.START_TAG &&
                        parser.name == "locale"
                ) {
                    locales.add(
                        parser.getAttributeValue(
                            "http://schemas.android.com/apk/res/android",
                            "name",
                        )
                    )
                }
                parser.next()
            }
        }
        assertEquals(setOf("ar", "en"), locales)
    }
}

