package com.os73.dosos73

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class UiFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun capture(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        val folder =
            File(instrumentation.targetContext.getExternalFilesDir(null), "evidence").apply {
                mkdirs()
            }
        File(folder, name).outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        bitmap.recycle()
    }

    @Test
    fun restoredBatchDoesNotOverrideManualHomeNavigation() {
        val model = androidx.lifecycle.ViewModelProvider(compose.activity)[MainViewModel::class.java]
        // This scenario tests navigation after restoration, independently of initial disk I/O.
        // Cross-instance journal races have a separate concurrent-reader/writer regression test.
        compose.waitUntil(10000) { !model.batchSaving.value }
        org.junit.Assert.assertFalse("Draft restoration must succeed", model.batchStorageError.value)
        compose.runOnIdle { model.prepareBatch("https://example.com/a https://example.net/b") }
        compose.waitUntil(10000) { !model.batchSaving.value && !model.batchRequested.value && model.batch.value.size == 2 }
        compose.onNodeWithTag("nav_home").performClick()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("url").assertExists()
        compose.onNodeWithTag("nav_more").performClick()
        compose.onNodeWithTag("batch").performScrollTo().performClick()
        compose.onNodeWithTag("batch_rows").performScrollToNode(hasText("example.com"))
        compose.onNodeWithText("example.com").assertExists()
        compose.onNodeWithTag("batch_rows").performScrollToNode(hasText("example.net"))
        compose.onNodeWithText("example.net").assertExists()
    }

    @Test
    fun privacyAndBatchPagesAreReachableWithoutStartingDownloads() {
        compose.onNodeWithTag("nav_more").performClick()
        compose.onNodeWithTag("privacy").performScrollTo().performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.clear_history)).assertExists()
        compose.onNodeWithText(compose.activity.getString(R.string.timeline_title)).performScrollTo().performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.timeline_privacy)).assertExists()
        compose.waitUntil(10000) { compose.onAllNodesWithTag("timeline_loading").fetchSemanticsNodes().isEmpty() }
        android.os.SystemClock.sleep(500) // Wait for the platform dialog window animation.
        capture("07-task-timeline-ar.png")
        compose.onNodeWithText(compose.activity.getString(R.string.close)).performClick()
        compose.onNodeWithTag("nav_more").performClick()
        compose.onNodeWithTag("batch").performScrollTo().performClick()
        compose
            .onNodeWithText(compose.activity.getString(R.string.batch_queue))
            .assertIsNotEnabled()
    }

    @Test
    fun closingSearchRestoresUnfilteredLibrary() {
        compose.onNodeWithTag("nav_files").performClick()
        compose
            .onNodeWithContentDescription(compose.activity.getString(R.string.search))
            .performClick()
        compose.onNodeWithTag("search").performTextReplacement("no-matching-fixture")
        val noResults = compose.activity.getString(R.string.no_search_results)
        compose.onNodeWithTag("files_list").performScrollToNode(hasText(noResults))
        compose
            .onNodeWithText(noResults)
            .assertExists()
        compose
            .onNodeWithContentDescription(compose.activity.getString(R.string.search))
            .performClick()
        compose.onNodeWithTag("search").assertDoesNotExist()
        compose
            .onNodeWithText(compose.activity.getString(R.string.no_search_results))
            .assertDoesNotExist()
    }

    @Test
    fun sharedTextReturnsToHomeFromFileLibrary() {
        val activity = compose.activity
        val launchIntent = android.content.Intent(activity.intent)
        try {
            compose.onNodeWithTag("nav_files").performClick()
            compose.runOnIdle {
                InstrumentationRegistry.getInstrumentation()
                    .callActivityOnNewIntent(
                        activity,
                        android.content
                            .Intent(activity, MainActivity::class.java)
                            .setAction(android.content.Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(android.content.Intent.EXTRA_TEXT, "not a URL"),
                    )
            }
            compose.onNodeWithTag("url").assertExists()
            compose.onNodeWithText(activity.getString(R.string.error_url)).assertExists()
        } finally {
            // ActivityScenario identifies lifecycle events by the launch intent's action.
            // onNewIntent correctly updates the real Activity intent; restore the harness identity.
            compose.runOnIdle { activity.intent = launchIntent }
        }
    }

    @Test
    fun cancellingPendingShareKeepsCurrentAnalysisAndSelection() {
        val model = androidx.lifecycle.ViewModelProvider(compose.activity)[MainViewModel::class.java]
        compose.waitUntil(10000) { !model.batchSaving.value }
        assertFalse("Draft restoration must succeed", model.batchStorageError.value)
        val activeUrl = "https://example.com/current-review"
        val incomingUrl = "https://example.net/new-share"
        val choice = Choice("fixture", Kind.VIDEO, "mp4", "720p")
        val analysis = Analysis(activeUrl, "Current review", listOf(choice), false)
        val releaseAnalysis = CompletableDeferred<Unit>()
        val previousAnalysis = MainViewModel.analysisForTests
        try {
            MainViewModel.analysisForTests = { url ->
                assertEquals(activeUrl, url)
                releaseAnalysis.await()
                analysis
            }
            compose.runOnIdle {
                model.edit(activeUrl)
                model.analyze()
                model.receive(incomingUrl)
                assertEquals(incomingUrl, model.state.value.pendingShared)
            }
            releaseAnalysis.complete(Unit)
            compose.waitUntil(10000) { model.state.value.analysis == analysis && !model.state.value.busy }
            compose.onNodeWithTag("pending_share_discard").assertIsDisplayed().performClick()
            compose.onNodeWithTag("pending_share_dialog").assertDoesNotExist()
            compose.runOnIdle {
                assertEquals(activeUrl, model.state.value.url)
                assertEquals(analysis, model.state.value.analysis)
                assertEquals(choice, model.state.value.selected)
                assertNull(model.state.value.pendingShared)
            }
        } finally {
            releaseAnalysis.complete(Unit)
            MainViewModel.analysisForTests = previousAnalysis
            compose.runOnIdle { model.cancelAnalysis() }
        }
    }

    @Test
    fun primaryNavigationKeepsRealEmptyStatesAndInput() {
        compose.runOnIdle { Transfers.update(TransferState()) }
        compose.onNodeWithTag("url").performTextInput("https://example.com/saved-input")
        compose.onNodeWithTag("nav_downloads").performClick()
        compose
            .onNodeWithText(compose.activity.getString(R.string.no_active_downloads))
            .assertExists()
        capture("02-downloads-ar.png")
        compose.onNodeWithTag("nav_files").performClick()
        capture("03-files-ar.png")
        compose.onNodeWithTag("nav_home").performClick()
        compose.onNodeWithTag("url").assertTextContains("https://example.com/saved-input")
    }

    @Test
    fun aboutContactAndDraftSurviveNavigation() {
        compose.runOnIdle { Transfers.update(TransferState()) }
        compose.onNodeWithTag("url").assertExists()
        capture("01-main-ar.png")
        compose.onNodeWithTag("nav_more").performClick()
        compose.onNodeWithTag("about").performScrollTo().performClick()
        capture("05-about-ar.png")
        compose.waitUntil(10000) { compose.onAllNodesWithTag("contact").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("contact").performScrollTo().performClick()
        capture("06-contact-ar.png")
        compose.onNodeWithTag("compose_email").performScrollTo().performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.contact_invalid)).assertExists()
        compose
            .onNodeWithTag("contact_email")
            .performScrollTo()
            .performTextInput("tester@example.com")
        compose.onNodeWithTag("contact_subject").performScrollTo().performTextInput("Support")
        compose
            .onNodeWithTag("contact_message")
            .performScrollTo()
            .performTextInput("Please help with a download.")
        compose.onNodeWithTag("back").performScrollTo().performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithTag("contact").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("contact").performScrollTo().performClick()
        compose.onNodeWithTag("contact_email").assertTextContains("tester@example.com")
        compose.onNodeWithTag("contact_message").assertTextContains("Please help with a download.")
        // Never opens a mail composer or sends a message during automated tests.
    }
}
