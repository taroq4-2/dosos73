package com.os73.dosos73

import android.content.Context
import java.io.File
import kotlinx.coroutines.*

/** Owns verification/publication and journal acknowledgement, independently of Service callbacks. */
internal class TransferProcessor(
    private val context: Context,
    private val publish: (TransferState) -> Unit,
    private val transfer: suspend (DownloadTask, File) -> File,
    private val isUserCancelled: () -> Boolean,
    private val onComplete: (TransferState) -> Unit,
    /** Terminal failure (not user cancel or pause); the service turns it into a notification. */
    private val onFailure: (TransferState) -> Unit = {},
) {
    companion object {
        @Volatile internal var failureObserverForTests: ((PipelineException) -> Unit)? = null
    }

    suspend fun run(task: DownloadTask, detail: String) = coroutineScope {
        val directory = TransferFiles.directory(context, task.id)
        var stage = Stage.TRANSFER
        var terminal = TransferState(Phase.CANCELLED, task.analysis.title)
        var failureCode: FailureCode? = null
        val store = OutputStore(context) { uri, mime ->
            terminal = TransferState(Phase.COMPLETE, task.analysis.title, uri = uri, mime = mime)
        }
        suspend fun trace(stage: Stage, result: TimelineResult, bytes: Long? = null, code: FailureCode? = null) {
            try { TaskTimeline.record(context, TimelineEvent(task.id, System.currentTimeMillis(), stage, result, bytes, code)) }
            catch (error: CancellationException) { throw error }
            catch (_: Exception) { Diagnostics.event(stage, "timeline_unavailable") }
        }
        try {
            trace(Stage.TRANSFER, TimelineResult.STARTED)
            val recovered = withContext(Dispatchers.IO) { store.recover(task) }
            if (recovered != null) {
                trace(Stage.PUBLISH, TimelineResult.RECOVERED)
                terminal =
                    TransferState(
                        Phase.COMPLETE,
                        task.analysis.title,
                        uri = recovered.first,
                        mime = recovered.second,
                    )
                return@coroutineScope Phase.COMPLETE
            }
            withContext(Dispatchers.IO) {
                store.preflight(task.tree)
                if (task.localSource != null) {
                    val parent = File(context.noBackupFilesDir, "transfers").canonicalFile
                    check(directory.canonicalFile == File(parent, task.id)) { "Local staging path changed" }
                    // Local conversions restart from their read-only source; a dead process's
                    // copied input must not consume space needed for the replacement attempt.
                    if (directory.exists() && !directory.deleteRecursively())
                        throw java.io.IOException("Local staging cannot be reclaimed")
                }
                check(directory.mkdirs() || directory.isDirectory)
                val partial = File(directory, "file.${task.choice.extension}")
                val checkpoint = if (task.analysis.direct) ResumeJournal(partial).read()?.takeIf {
                    it.sourceHash == ResumeCheckpoint.hash(Safety.url(task.analysis.url)) &&
                        partial.isFile && partial.length() >= it.offset
                } else null
                val expected = checkpoint?.total ?: task.analysis.sizeBytes ?: task.choice.estimatedBytes
                StoragePolicy.requireAvailable(
                    android.os.StatFs(context.cacheDir.absolutePath).availableBytes, expected,
                    if (task.tree == null) 2 else 1, checkpoint?.offset ?: 0,
                )
            }
            val output = transfer(task, directory)
            ensureActive()
            stage = Stage.VERIFY
            Diagnostics.event(stage, "started", output.length())
            trace(stage, TimelineResult.STARTED, output.length())
            publish(TransferState(Phase.PROCESSING, task.analysis.title))
            withContext(Dispatchers.IO) {
                store.validate(
                    output,
                    task.choice.kind,
                    task.choice.expectedHeight,
                    task.choice.expectsAudio,
                    // Only direct files are checked against their name; engine outputs are media.
                    extension = if (task.analysis.direct) task.choice.extension else null,
                )
            }
            Diagnostics.event(stage, "completed", output.length())
            withContext(NonCancellable) { trace(stage, TimelineResult.COMPLETED, output.length()) }
            stage = Stage.PUBLISH
            Diagnostics.event(stage, "started", output.length())
            trace(stage, TimelineResult.STARTED, output.length())
            publish(TransferState(Phase.SAVING, task.analysis.title))
            task.choice.subtitle?.let { lang ->
                val caption = File(directory, "media.$lang.srt")
                check(caption.isFile && caption.length() in 1..2_097_152L) { "Missing or oversized subtitle" }
                val companion = Captions.task(task, lang)
                val captionStore = OutputStore(context)
                if (captionStore.recover(companion) == null) {
                    val file = withContext(Dispatchers.IO) { Captions.forRange(caption, task.choice.clip) }
                    captionStore.save(file, companion)
                }
            }
            val (uri, mime) =
                store.save(output, task) { done, total ->
                    publish(
                        TransferState(
                            Phase.SAVING,
                            task.analysis.title,
                            done,
                            total,
                            Safety.progress(done, total),
                        )
                    )
                }
            Diagnostics.event(stage, "completed", output.length())
            withContext(NonCancellable) { trace(stage, TimelineResult.COMPLETED, output.length()) }
            // Publication is the commit point: do not turn a committed file into a cancellation.
            terminal =
                TransferState(
                    Phase.COMPLETE,
                    task.analysis.title,
                    output.length(),
                    output.length(),
                    1f,
                    uri = uri,
                    mime = mime,
                )
        } catch (_: CancellationException) {
            if (terminal.phase != Phase.COMPLETE) {
                withContext(NonCancellable) { trace(stage, TimelineResult.INTERRUPTED) }
                val cancelled = isUserCancelled()
                // A paused task keeps its last real progress so every surface can show "x / y".
                val last = Transfers.state.value.takeIf { !cancelled && it.title == task.analysis.title }
                terminal =
                    TransferState(
                        if (cancelled) Phase.CANCELLED else Phase.PAUSED,
                        task.analysis.title,
                        bytes = last?.bytes ?: 0,
                        total = last?.total,
                        percent = last?.percent,
                    )
            }
        } catch (e: Exception) {
            if (terminal.phase != Phase.COMPLETE) {
                val failure = FailureClassifier.classify(stage, e)
                if (BuildConfig.DEBUG) failureObserverForTests?.invoke(failure)
                failureCode = failure.code
                stage = failure.stage
                withContext(NonCancellable) { trace(failure.stage, TimelineResult.FAILED, code = failure.code) }
                Diagnostics.event(failure.stage, "failed", code = failure.code)
                terminal =
                    TransferState(Phase.FAILED, task.analysis.title,
                        error = if (failure.code == FailureCode.STORAGE_FULL) failure.messageResource()
                            else (e as? OfflineAudioException)?.messageResource ?: failure.messageResource())
            }
        } finally {
            // Keep every dispatcher return in finalization inside an active context. A
            // cancelled caller must not interrupt queue acknowledgement after a commit.
            withContext(NonCancellable) {
                val retain = task.localSource == null && terminal.phase != Phase.COMPLETE && !isUserCancelled()
                withContext(Dispatchers.IO) {
                    if (!retain) directory.deleteRecursively()
                    else if (!task.analysis.direct) runCatching { NativeStaging.retainCheckpoints(directory) }
                        .onFailure { Diagnostics.event(Stage.TRANSFER, "staging_cleanup_unavailable") }
                }
                var acknowledged = terminal.phase == Phase.COMPLETE
                if (terminal.phase == Phase.COMPLETE) {
                    try {
                        val uri = terminal.uri ?: error("Committed output URI missing")
                        task.choice.subtitle?.let { lang ->
                            val companion = Captions.task(task, lang)
                            val captionStore = OutputStore(context)
                            withContext(Dispatchers.IO) {
                                if (Captions.uri(context, uri) == null) {
                                    val caption = checkNotNull(captionStore.recover(companion)).first
                                    Captions.associate(context, uri, caption)
                                }
                            }
                        }
                        task.collection?.let { LibraryPreferences.setCollection(context, uri.toString(), it) }
                        val bytes = store.committedBytes ?: terminal.total
                            ?: LibraryRepository.files.value.firstOrNull { it.uri == uri.toString() }?.bytes
                        if (bytes != null) DownloadHistory.record(context, task, uri, terminal.mime, bytes)
                    } catch (_: Exception) { Diagnostics.event(Stage.PUBLISH, "history_unavailable") }
                }
                if (terminal.phase in setOf(Phase.FAILED, Phase.CANCELLED)) {
                    acknowledged =
                        runCatching {
                                FailureJournal.record(
                                    context,
                                    FailedDownload(task, failureCode, isUserCancelled(), stage),
                                )
                            }
                            .isSuccess
                }
                // A system stop retains its lease; failed journal writes must never discard the task.
                if (acknowledged) {
                    DownloadQueue.finish(context, task.id)
                    if (terminal.phase == Phase.COMPLETE)
                        withContext(Dispatchers.IO) {
                            task.choice.subtitle?.let { lang -> store.forget(Captions.task(task, lang).id) }
                            store.forget(task.id)
                        }
                }
                Transfers.update(terminal.copy(detail = detail))
                if (terminal.phase == Phase.COMPLETE) onComplete(terminal)
                if (terminal.phase == Phase.FAILED) onFailure(terminal)
            }
        }
        terminal.phase
    }

}
