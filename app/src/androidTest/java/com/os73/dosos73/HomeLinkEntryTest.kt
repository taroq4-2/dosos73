package com.os73.dosos73

import android.app.UiAutomation
import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomeLinkEntryTest {
    @get:Rule val compose = createAndroidComposeRule<LandscapeReviewTestActivity>()

    @Test fun pasteActionIsVisibleBeforeScrollingInLandscape() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val host = compose.activity
        val resolver = host.contentResolver
        val autoRotate = Settings.System.getInt(resolver, Settings.System.ACCELEROMETER_ROTATION, 1)
        val userRotation = Settings.System.getInt(resolver, Settings.System.USER_ROTATION, 0)
        var pastes = 0
        try {
            compose.setContent { HomeFixture(onPaste = { pastes++ }) }
            assertTrue("Could not rotate the fixture window", automation.setRotation(UiAutomation.ROTATION_FREEZE_90))
            compose.waitUntil(15_000) {
                compose.runOnUiThread {
                    val view = host.window.decorView
                    host.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE && view.width > view.height
                }
            }
            compose.onNodeWithTag("paste").assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(1, pastes) }
        } finally {
            automation.setRotation(if (autoRotate != 0) UiAutomation.ROTATION_UNFREEZE else userRotation)
        }
    }

    @Test fun imeAndAnalyzeButtonShareTheSameEnableGate() {
        val enabled = mutableStateOf(false)
        var analyses = 0
        compose.setContent {
            HomeFixture(
                screen = ScreenState(url = "https://example.com/video.mp4"),
                enabled = enabled.value,
                onAnalyze = { analyses++ },
            )
        }
        compose.onNodeWithTag("analyze").assertIsNotEnabled()
        compose.onNodeWithTag("url").performClick().performImeAction()
        compose.runOnIdle {
            assertEquals(0, analyses)
            enabled.value = true
        }
        compose.onNodeWithTag("analyze").assertIsEnabled()
        compose.onNodeWithTag("url").performImeAction()
        compose.runOnIdle { assertEquals(1, analyses) }
    }
}

@Composable
private fun HomeFixture(
    screen: ScreenState = ScreenState(),
    enabled: Boolean = true,
    onAnalyze: () -> Unit = {},
    onPaste: () -> Unit = {},
) {
    DososTheme {
        Scaffold(bottomBar = { AppNavigation("home") {} }) { padding ->
            Box(Modifier.padding(padding)) {
                HomeScreen(
                    screen = screen,
                    customFolder = false,
                    onEdit = {},
                    onSelect = {},
                    onAnalyze = onAnalyze,
                    onCancelAnalysis = {},
                    onPaste = onPaste,
                    onFiles = {},
                    onAudio = {},
                    onFolder = {},
                    onDefaultFolder = {},
                    onStart = {},
                    onOffline = {},
                    onPreset = { _, _ -> },
                    startEnabled = enabled,
                )
            }
        }
    }
}
