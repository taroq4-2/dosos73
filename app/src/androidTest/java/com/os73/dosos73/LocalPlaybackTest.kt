package com.os73.dosos73

import android.content.ContentValues
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.ContentUris
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class LocalPlaybackTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test fun acceptsOnlyOnDeviceProvidersAndRejectsPickersAndUrls() {
        val examples = listOf(
            "https://example.com/test.mp3",
            "file:///sdcard/Download/test.mp3",
            "content://cloud.example/document/123",
            "content://media/picker/0/com.android.providers.media.photopicker/media/123",
            "content://10@media/external_primary/downloads/123",
            "content://media/external_primary/downloads/123?redirect=true",
        )
        examples.forEach { assertFalse(it, LocalPlayback.allowed(context, Uri.parse(it))) }
        val record = ContentUris.withAppendedId(MediaStore.Downloads.getContentUri("external_primary"), 123)
        assertTrue(LocalPlayback.allowed(context, record))
    }

    @Test fun localAudioKeepsAdvancingAfterActivityStopsAndReleasesOnStop() {
        val resolver = context.contentResolver
        val name = "playback-${UUID.randomUUID()}.wav"
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/wav")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { it.write(wave()) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { assertTrue(LocalPlayback.start(it, SavedFile(uri.toString(), name, "audio/wav", 0, 0))) }
                await { LocalPlayback.state.value?.phase == PlaybackPhase.PLAYING }
                scenario.moveToState(Lifecycle.State.CREATED)
                val start = position()
                await { position() > start + 450 }
                instrumentation.runOnMainSync { LocalPlayback.stop() }
                await { LocalPlayback.state.value == null }
                assertEquals(0, position())
            }
        } finally {
            instrumentation.runOnMainSync { LocalPlayback.stop() }
            resolver.delete(uri, null, null)
        }
    }

    private fun position(): Int {
        var result = 0
        instrumentation.runOnMainSync { result = LocalPlayback.position() }
        return result
    }

    @Test fun idlePauseReleasesServiceAndResumesAtBookmark() {
        val resolver = context.contentResolver
        val name = "bookmark-${UUID.randomUUID()}.wav"
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/wav")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { it.write(wave()) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            LocalPlaybackService.pauseTimeoutMillisForTests = 200
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { assertTrue(LocalPlayback.start(it, SavedFile(uri.toString(), name, "audio/wav", 0, 0))) }
                await { LocalPlayback.state.value?.phase == PlaybackPhase.PLAYING }
                instrumentation.runOnMainSync { LocalPlayback.seek(4_000) }
                await { position() >= 4_000 }
                instrumentation.runOnMainSync { LocalPlayback.pause() }
                await { LocalPlayback.state.value?.phase == PlaybackPhase.SUSPENDED && !LocalPlayback.hasService() }
                val bookmark = position()
                assertTrue(bookmark >= 4_000)
                scenario.moveToState(Lifecycle.State.CREATED)
                // Suspension keeps metadata, not a running player or advancing clock.
                Thread.sleep(300)
                assertEquals(bookmark, position())
                scenario.moveToState(Lifecycle.State.RESUMED)
                scenario.onActivity { LocalPlayback.resume(it) }
                await { LocalPlayback.state.value?.phase == PlaybackPhase.PLAYING && position() > bookmark + 250 }
            }
        } finally {
            instrumentation.runOnMainSync { LocalPlayback.stop() }
            LocalPlaybackService.pauseTimeoutMillisForTests = null
            resolver.delete(uri, null, null)
        }
    }

    @Test fun bookmarksAreOptInBoundedPrivateAndClearable() {
        val testPrefs = "playback-test-${UUID.randomUUID()}"
        val isolated = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                baseContext.getSharedPreferences(testPrefs, mode)
        }
        val files = (1..25).map { index ->
            SavedFile("content://media/external_primary/downloads/$index", "private-$index.wav",
                "audio/wav", 48_000L, 9L)
        }
        val first = files.first()
        val last = files.last()
        try {
            assertFalse(PlaybackPreferences.enabled(isolated))
            PlaybackPreferences.save(isolated, first, 90_000, 10_000)
            assertEquals(0, PlaybackPreferences.position(isolated, first))
            PlaybackPreferences.setEnabled(isolated, true)
            assertEquals(0, PlaybackPreferences.position(isolated, first))
            for (file in files) PlaybackPreferences.save(isolated, file, 90_000, 25_000)
            assertEquals(0, PlaybackPreferences.position(isolated, first))
            assertEquals(25_000, PlaybackPreferences.position(isolated, last))
            assertEquals(0, PlaybackPreferences.position(isolated, last.copy(date = 10L)))
            val stored = isolated.getSharedPreferences(testPrefs, 0).all.values.filterIsInstance<String>().single()
            assertFalse(stored.contains(last.uri))
            assertFalse(stored.contains(last.name))
            PlaybackPreferences.clear(isolated)
            assertEquals(0, PlaybackPreferences.position(isolated, last))
            PlaybackPreferences.save(isolated, last, 90_000, 30_000)
            PlaybackPreferences.setEnabled(isolated, false)
            PlaybackPreferences.setEnabled(isolated, true)
            assertEquals(0, PlaybackPreferences.position(isolated, last))
        } finally {
            context.deleteSharedPreferences(testPrefs)
            PlaybackPreferences.changes(context)
        }
    }

    @Test fun sleepTimerCanBeCancelledAndExpirationReleasesThePlayer() {
        val resolver = context.contentResolver
        val name = "sleep-timer-${UUID.randomUUID()}.wav"
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/wav")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { it.write(wave()) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity {
                    assertTrue(LocalPlayback.start(it, SavedFile(uri.toString(), name, "audio/wav", 0, 0)))
                }
                await { LocalPlayback.state.value?.phase == PlaybackPhase.PLAYING }
                instrumentation.runOnMainSync {
                    LocalPlayback.setSleepTimer(15)
                    val deadline = checkNotNull(LocalPlayback.state.value?.sleepDeadline)
                    assertTrue(deadline - SystemClock.elapsedRealtime() in 890_000L..900_000L)
                    LocalPlayback.setSleepTimer(null)
                    assertNull(LocalPlayback.state.value?.sleepDeadline)
                    assertEquals(PlaybackPhase.PLAYING, LocalPlayback.state.value?.phase)
                    LocalPlaybackService.sleepTimeoutMillisForTests = 300
                    LocalPlayback.setSleepTimer(15)
                }
                await { LocalPlayback.state.value?.phase == PlaybackPhase.SUSPENDED && !LocalPlayback.hasService() }
                assertNull(LocalPlayback.state.value?.sleepDeadline)
            }
        } finally {
            instrumentation.runOnMainSync { LocalPlayback.stop() }
            LocalPlaybackService.sleepTimeoutMillisForTests = null
            resolver.delete(uri, null, null)
        }
    }

    private fun await(condition: () -> Boolean) = runBlocking {
        withTimeout(15_000) { while (!condition()) delay(100) }
    }

    private fun wave(): ByteArray {
        val samples = 16_000 * 15
        return ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(capacity() - 8).put("WAVEfmt ".toByteArray())
            putInt(16).putShort(1).putShort(1).putInt(16_000).putInt(32_000).putShort(2).putShort(16)
            put("data".toByteArray()).putInt(samples * 2)
        }.array()
    }
}
