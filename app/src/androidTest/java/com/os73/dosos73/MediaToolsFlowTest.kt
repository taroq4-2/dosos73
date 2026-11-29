package com.os73.dosos73

import android.Manifest
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Real Activity flows with app-owned outputs; analysis is injected and transfers are policy-blocked. */
class MediaToolsFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context get() = compose.activity
    private lateinit var model: MainViewModel
    private lateinit var destination: SharedPreferences
    private lateinit var network: SharedPreferences
    private lateinit var quick: SharedPreferences
    private var oldTree: String? = null
    private var oldCleartext: Boolean? = null
    private var oldQuick: Boolean? = null
    private var oldLauncherPaste: Boolean? = null
    private var oldAlias = PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
    private var oldClipboard: ClipData? = null
    private var oldIntent: Intent? = null
    private var prepared = false
    private val ownUrls = mutableSetOf<String>()
    private val ownOutputUris = mutableSetOf<String>()
    private val ownPublicationIds = mutableSetOf<String>()
    private val ownPresets = mutableSetOf<String>()
    private val ownCacheFiles = mutableListOf<File>()
    private val entry get() = ComponentName(context, "com.os73.dosos73.QuickDownloadEntry")

    @Before fun prepareIdleHarness() {
        model = ViewModelProvider(context)[MainViewModel::class.java]
        compose.waitUntil(10000) { !model.batchSaving.value && context.hasWindowFocus() }
        assertFalse("Draft restoration must succeed", model.batchStorageError.value)
        runBlocking { DownloadQueue.initialize(context); FailureJournal.initialize(context) }
        assumeTrue("The flow test does not interrupt existing downloads", !Transfers.state.value.active &&
            DownloadQueue.tasks.value.isEmpty() && runBlocking { DownloadQueue.interrupted(context) == null })
        assumeTrue("On API33+, grant notification permission in the test harness first",
            Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        compose.runOnIdle {
            destination = context.getSharedPreferences("destination", Context.MODE_PRIVATE)
            network = context.getSharedPreferences("network", Context.MODE_PRIVATE)
            quick = context.getSharedPreferences("quick_launch", Context.MODE_PRIVATE)
            oldTree = destination.getString("tree", null)
            oldCleartext = network.booleanOrAbsent("allow_cleartext")
            oldQuick = quick.booleanOrAbsent("enabled")
            oldLauncherPaste = quick.booleanOrAbsent("launcher_paste")
            oldAlias = context.packageManager.getComponentEnabledSetting(entry)
            oldClipboard = context.getSystemService(ClipboardManager::class.java).primaryClip
            oldIntent = Intent(context.intent)
            prepared = true
            check(destination.edit().remove("tree").commit())
            NetworkSettings.setAllowCleartext(context, false)
            QuickLaunch.setLauncherPaste(context, false)
            model.closeQuick()
            model.edit("")
        }
        // Reload the destination remembered by AppScreen, preserving the ActivityScenario identity.
        compose.activityRule.scenario.recreate()
        model = ViewModelProvider(context)[MainViewModel::class.java]
        compose.waitUntil(10000) { !model.batchSaving.value && context.hasWindowFocus() }
    }

    @After fun restoreOnlyOwnedState() {
        MainViewModel.analysisForTests = null
        if (!prepared) return
        compose.runOnIdle {
            model.closeQuick()
            model.cancelAnalysis()
            oldIntent?.let { context.intent = it }
        }
        try {
            runBlocking {
                if (Transfers.currentTask?.analysis?.url in ownUrls && Transfers.state.value.active) {
                    context.stopService(Intent(context, DownloadService::class.java))
                    withTimeout(10000) { while (serviceRunning()) delay(20) }
                }
                val ownedTasks = (DownloadQueue.tasks.value + listOfNotNull(DownloadQueue.interrupted(context)) +
                    FailureJournal.failures.value.map { it.task }).filter { it.analysis.url in ownUrls }.distinctBy { it.id }
                ownedTasks.forEach { task ->
                    DownloadQueue.finish(context, task.id)
                    DownloadQueue.remove(context, task.id)
                    FailureJournal.remove(context, task.id)
                    TransferFiles.discard(context, task.id)
                }
                ownOutputUris.forEach { uri ->
                    DownloadHistory.remove(context, uri)
                    val file = LibraryRepository.files.value.firstOrNull { it.uri == uri }
                    if (file != null) LibraryRepository.delete(context, file)
                    else context.contentResolver.delete(Uri.parse(uri), null, null)
                }
                ownPublicationIds.forEach { OutputStore(context).forget(it) }
            }
            ownPresets.forEach { DownloadPresets(context).delete(it) }
        } finally {
            ownCacheFiles.forEach { it.delete() }
            compose.runOnIdle {
                val editor = destination.edit()
                if (oldTree == null) editor.remove("tree") else editor.putString("tree", oldTree)
                check(editor.commit())
                network.restoreBoolean("allow_cleartext", oldCleartext)
                quick.restoreBoolean("enabled", oldQuick)
                quick.restoreBoolean("launcher_paste", oldLauncherPaste)
                context.packageManager.setComponentEnabledSetting(entry, oldAlias, PackageManager.DONT_KILL_APP)
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                oldClipboard?.let(clipboard::setPrimaryClip) ?: clipboard.clearPrimaryClip()
                if (Transfers.currentTask?.analysis?.url in ownUrls) Transfers.update(TransferState())
            }
        }
    }
    @Suppress("DEPRECATION")
    private fun serviceRunning() = context.getSystemService(ActivityManager::class.java).getRunningServices(100)
        .any { it.service.className == DownloadService::class.java.name }

    private fun SharedPreferences.booleanOrAbsent(key: String) = if (contains(key)) getBoolean(key, false) else null
    private fun SharedPreferences.restoreBoolean(key: String, value: Boolean?) {
        val editor = edit()
        if (value == null) editor.remove(key) else editor.putBoolean(key, value)
        check(editor.commit())
    }

    private fun analysis(vararg choices: Choice): Analysis {
        val id = UUID.randomUUID().toString()
        // Even if a download is explicitly confirmed, cleartext policy rejects it before DNS/network I/O.
        val url = "http://example.com/media-tools-$id"
        ownUrls += url
        return Analysis(url, "Media tools fixture $id", choices.toList(), true)
    }

    private fun publishReceipt(analysis: Analysis, choice: Choice): SavedFile = runBlocking {
        val source = File(context.cacheDir, "media-tools-${UUID.randomUUID()}").also {
            ownCacheFiles += it
            it.writeText("Small app-owned media tools fixture", Charsets.UTF_8)
        }
        val task = DownloadTask(analysis, choice, null)
        ownPublicationIds += task.id
        val output = OutputStore(context, { uri, _ -> ownOutputUris += uri.toString() }).save(source, task)
        DownloadHistory.record(context, task, output.first, output.second, source.length())
        LibraryRepository.refresh(context)
        assertNotNull("The published receipt must resolve before exercising the UI", DownloadHistory.find(context, task))
        LibraryRepository.files.value.single { it.uri == output.first.toString() }
    }

    private fun installAnalysis(analysis: Analysis) {
        MainViewModel.analysisForTests = { url ->
            check(url == analysis.url) { "Unexpected source must not reach a network analyzer" }
            analysis
        }
    }

    private fun openHome(analysis: Analysis) {
        installAnalysis(analysis)
        compose.onNodeWithTag("nav_home").performClick()
        compose.onNodeWithTag("url").performTextReplacement(analysis.url)
        compose.waitUntil(10000) { model.state.value.url == analysis.url }
        compose.onNodeWithTag("analyze").assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick) { action -> assertTrue(action()) }
        awaitAnalysis(analysis, quick = false)
    }

    private fun openQuick(analysis: Analysis) {
        installAnalysis(analysis)
        compose.waitUntil(10000) { context.hasWindowFocus() && !model.state.value.quick }
        compose.runOnIdle {
            model.edit("")
            QuickLaunch.setEnabled(context, true)
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("media tools fixture", analysis.url))
            val harnessIntent = Intent(context.intent)
            try {
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(context, QuickLaunch.intent(context))
            } finally { context.intent = harnessIntent }
        }
        compose.waitUntil(10000) { model.state.value.quickNeedsConfirmation }
        compose.onNodeWithTag("quick_analyze").performClick()
        awaitAnalysis(analysis, quick = true)
        compose.onNodeWithTag("quick_dialog").assertIsDisplayed()
    }

    private fun awaitAnalysis(analysis: Analysis, quick: Boolean) {
        compose.waitUntil(10000) {
            val state = model.state.value
            !state.busy && (state.analysis == analysis || state.error != null)
        }
        val state = model.state.value
        assertNull("The fixture analysis failed", state.error)
        assertEquals(analysis, state.analysis)
        assertEquals(quick, state.quick)
    }

    private fun startAndAwaitDuplicate(quick: Boolean) {
        val start = if (quick) "quick_start" else "download"
        // A dismissed Dialog can leave its Android window intercepting the next tap
        // after Compose has removed its nodes. Await the owning window, not a fixed delay.
        if (!quick) compose.waitUntil(10000) { context.hasWindowFocus() }
        compose.waitUntil(10000) { runCatching { compose.onNodeWithTag(start).assertIsEnabled(); true }.getOrDefault(false) }
        val button = compose.onNodeWithTag(start)
        if (!quick) button.performScrollTo()
        button.assertIsDisplayed().performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithTag("history_dialog").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("history_dialog").assertIsDisplayed()
    }

    private fun assertNoOwnedEnqueue() {
        runBlocking {
            assertFalse(DownloadQueue.tasks.value.any { it.analysis.url in ownUrls })
            assertFalse(DownloadQueue.interrupted(context)?.analysis?.url in ownUrls)
            assertFalse(FailureJournal.failures.value.any { it.task.analysis.url in ownUrls })
        }
    }

    private fun duplicateChoices(quick: Boolean) {
        val choice = Choice("fixture", Kind.FILE, "txt", "Original")
        val analysis = analysis(choice)
        val published = publishReceipt(analysis, choice)
        if (quick) openQuick(analysis) else openHome(analysis)
        startAndAwaitDuplicate(quick)
        compose.onNode(hasText(context.getString(R.string.cancel)) and hasClickAction() and hasAnyAncestor(hasTestTag("history_dialog"))).performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithTag("history_dialog").fetchSemanticsNodes().isEmpty() }
        assertNoOwnedEnqueue()

        startAndAwaitDuplicate(quick)
        compose.onNodeWithTag("history_open").performClick()
        compose.onNodeWithText(context.getString(R.string.preview_local)).assertIsDisplayed()
        compose.onNodeWithText(published.name).assertExists()
        assertNoOwnedEnqueue()
        compose.onNodeWithText(context.getString(R.string.close)).performClick()
        if (quick) openQuick(analysis)
        startAndAwaitDuplicate(quick)
        compose.onNodeWithTag("history_again").performClick()
        compose.waitUntil(15000) {
            FailureJournal.failures.value.any { it.task.analysis.url == analysis.url } && !Transfers.state.value.active
        }
        val failures = FailureJournal.failures.value.filter { it.task.analysis.url == analysis.url }
        assertEquals("One confirmation must create exactly one task", 1, failures.size)
        assertEquals(FailureCode.CLEARTEXT_DISABLED, failures.single().code)
        assertEquals(choice, failures.single().task.choice)
        assertNull(failures.single().task.tree)
        assertFalse(DownloadQueue.tasks.value.any { it.analysis.url == analysis.url })
        assertNull(runBlocking { DownloadQueue.interrupted(context) })
    }

    @Test fun homeDuplicateCancelAndOpenDoNotEnqueueAndAgainEnqueuesOnce() = duplicateChoices(quick = false)

    @Test fun failedDownloadDoesNotInvalidateAnIndependentHomeReview() {
        val choice = Choice("fixture", Kind.FILE, "bin", "Original")
        val review = analysis(choice)
        openHome(review)
        compose.runOnIdle { Transfers.update(TransferState(Phase.FAILED, "Other task", error = R.string.error_start)) }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(review, model.state.value.analysis)
            assertEquals(choice, model.state.value.selected)
            Transfers.update(TransferState())
        }
    }

    @Test fun sharedLinkNeedsExplicitReviewWhenAutoAnalysisIsDisabled() {
        val old = LinkPreferences.autoAnalyzeShared(context)
        try {
            LinkPreferences.setAutoAnalyzeShared(context, false)
            val choice = Choice("fixture", Kind.FILE, "bin", "Original")
            val review = analysis(choice)
            openHome(review)
            val shared = "https://example.com/shared.mp4"
            compose.runOnIdle { model.receiveShared(shared) }
            compose.runOnIdle {
                assertEquals(shared, model.state.value.pendingShared)
                assertEquals(review, model.state.value.analysis)
                assertFalse(model.state.value.busy)
                model.discardPending()
            }
        } finally { LinkPreferences.setAutoAnalyzeShared(context, old) }
    }

    @Test fun quickDuplicateCancelAndOpenDoNotEnqueueAndAgainEnqueuesOnce() = duplicateChoices(quick = true)

    @Test fun appliedPresetChangesExactChoiceAndDestinationBeforeHistoryReview() {
        val original = Choice("fixture-txt", Kind.FILE, "txt", "Original")
        val saved = Choice("fixture-bin", Kind.FILE, "bin", "Original")
        val analysis = analysis(original, saved)
        publishReceipt(analysis, saved)
        // This test owns this temporary preference; no provider is opened for the default-folder preset.
        check(destination.edit().putString("tree", "content://unregistered.media.tools/tree/fixture").commit())
        compose.activityRule.scenario.recreate()
        model = ViewModelProvider(context)[MainViewModel::class.java]
        compose.waitUntil(10000) { !model.batchSaving.value && context.hasWindowFocus() }
        val name = "Flow ${UUID.randomUUID()}"
        assumeTrue("The test does not evict existing presets", DownloadPresets(context).read().size < DownloadPresets.MAX_PRESETS)
        openHome(analysis)
        compose.runOnIdle { assertEquals(original, model.state.value.selected) }
        compose.waitUntil(10000) { runCatching { compose.onNodeWithTag("preset_list").assertIsEnabled(); true }.getOrDefault(false) }
        // Commit after Home has loaded its first snapshot, as another quick/Home instance can do.
        val preset = DownloadPresets(context).save(name, saved, null).single { it.name == name }
        ownPresets += preset.id
        compose.onNodeWithTag("preset_list").performScrollTo().performClick()
        // The modal opens before its fresh encrypted read completes; wait for that exact snapshot.
        try {
            compose.waitUntil(10000) {
                compose.onAllNodesWithTag("preset_list_dialog").fetchSemanticsNodes().size == 1 &&
                    compose.onAllNodesWithTag("preset_loading").fetchSemanticsNodes().isEmpty() &&
                    compose.onAllNodesWithTag("preset_row_${preset.id}").fetchSemanticsNodes().size == 1
            }
        } catch (error: Throwable) {
            // Preserve the failing state before @After removes the owned fixture.
            val diagnostic = buildString {
                appendLine("Preset modal did not expose the freshly committed row ${preset.id} / $name")
                appendLine("model=${model.state.value}")
                appendLine("configuration=${context.resources.configuration}")
                appendLine("filesDir=${context.filesDir.absolutePath}; noBackupFilesDir=${context.noBackupFilesDir.absolutePath}; cacheDir=${context.cacheDir.absolutePath}")
                val journal = File(context.filesDir, DownloadPresets.FILE_NAME)
                appendLine("presetJournal=${journal.absolutePath}; exists=${journal.exists()}; bytes=${journal.length()}")
                appendLine("committedPresets=" + runCatching { DownloadPresets(context).read().map { it.id to it.name } })
                compose.runOnUiThread {
                    val decor = context.window.decorView
                    val visible = android.graphics.Rect().also(decor::getWindowVisibleDisplayFrame)
                    val insets = androidx.core.view.ViewCompat.getRootWindowInsets(decor)
                    appendLine("windowFocus=${context.hasWindowFocus()}; focusedView=${context.currentFocus}; visibleFrame=$visible; imeVisible=${insets?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())}")
                }
                val trees = runCatching {
                    val roots = compose.onAllNodes(isRoot(), useUnmergedTree = true)
                    roots.fetchSemanticsNodes().indices.joinToString("\n") { index ->
                        "ROOT $index\n" + roots[index].printToString(maxDepth = Int.MAX_VALUE)
                    }
                }
                appendLine("allUnmergedRoots=$trees")
            }
            android.util.Log.e("MediaToolsFlowTest", diagnostic, error)
            throw AssertionError(diagnostic, error)
        }
        compose.onNodeWithText(name).assertExists()
        compose.onNode(hasText(context.getString(R.string.preset_apply)) and hasClickAction() and
            hasAnyAncestor(hasTestTag("preset_row_${preset.id}"))).performScrollTo().performClick()
        compose.waitUntil(10000) { model.state.value.selected == saved && !destination.contains("tree") }
        compose.runOnIdle { assertEquals(saved, model.state.value.selected); assertFalse(destination.contains("tree")) }
        val applied = context.getString(R.string.tools_preset_applied)
        compose.waitUntil(10000) { compose.onAllNodesWithText(applied).fetchSemanticsNodes().isEmpty() }
        startAndAwaitDuplicate(quick = false)
        compose.onNode(hasText(context.getString(R.string.cancel)) and hasClickAction() and hasAnyAncestor(hasTestTag("history_dialog"))).performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithTag("history_dialog").fetchSemanticsNodes().isEmpty() }
        assertNoOwnedEnqueue()
    }
}
