package com.os73.dosos73

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

private enum class DownloadFilter(val label: Int, val statuses: Set<BoardStatus>) {
    ALL(R.string.filter_all, BoardStatus.entries.toSet()),
    DOWNLOADING(R.string.filter_downloading, setOf(BoardStatus.ACTIVE, BoardStatus.QUEUED)),
    COMPLETED(R.string.filter_completed, setOf(BoardStatus.COMPLETED)),
    STOPPED(R.string.filter_stopped, setOf(BoardStatus.PAUSED, BoardStatus.FAILED)),
}

internal sealed interface QueueAvailability {
    data object None : QueueAvailability
    data object Ready : QueueAvailability
    data object Paused : QueueAvailability
    data object WaitingForNetwork : QueueAvailability
    data class Scheduled(val notBefore: Long) : QueueAvailability
}

/** Observe the network only while a due network transfer is visible. One timer updates future eligibility. */
@Composable
internal fun rememberQueueAvailability(queue: List<DownloadTask>, phase: Phase): QueueAvailability {
    val leased by DownloadQueue.leased.collectAsState()
    if (phase == Phase.DOWNLOADING || phase == Phase.PROCESSING || phase == Phase.SAVING)
        return QueueAvailability.None
    if (queue.isEmpty() && leased == null) return QueueAvailability.None
    if (phase == Phase.PAUSED) return QueueAvailability.Paused

    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember(queue, leased, phase) { mutableLongStateOf(System.currentTimeMillis()) }
    val candidate = DownloadQueue.nextDeferredCandidate(queue, leased, now) ?: return QueueAvailability.Paused
    val deadline = candidate.notBefore.takeIf { it > now }
    LaunchedEffect(lifecycle, candidate.id, deadline) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            now = System.currentTimeMillis()
            if (deadline != null) {
                delay((deadline - now).coerceAtLeast(0))
                now = System.currentTimeMillis()
            }
        }
    }
    if (deadline != null) return QueueAvailability.Scheduled(deadline)
    if (candidate.localSource != null) return QueueAvailability.Ready

    var permitted by remember(context) { mutableStateOf(false) }
    LaunchedEffect(context, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            NetworkSettings.changes(context).catch { emit(false) }.collect { permitted = it }
        }
    }
    return if (permitted) QueueAvailability.Ready else QueueAvailability.WaitingForNetwork
}

/** A single view of transfers, waiting work, and the history in [DownloadBoard]. */
@Composable
internal fun DownloadsScreen(
    state: TransferState,
    queue: List<DownloadTask>,
    files: List<SavedFile>,
    query: String,
    onCancel: () -> Unit,
    onPause: () -> Unit,
    onDetails: () -> Unit,
    onRemove: (DownloadTask) -> Unit,
    onRunQueue: () -> Unit,
    onAction: (SavedFile, String) -> Unit,
    onRetryFailed: (FailedDownload) -> Unit,
    onForgetFailure: (FailedDownload) -> Unit,
    queueAvailability: QueueAvailability = rememberQueueAvailability(queue, state.phase),
) {
    val failures by FailureJournal.failures.collectAsState()
    val leased by DownloadQueue.leased.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var filter by rememberSaveable { mutableStateOf(DownloadFilter.ALL) }
    var collapsed by rememberSaveable { mutableStateOf(setOf<String>()) }
    var storageError by remember { mutableStateOf(false) }
    val board = remember(state, queue, failures, files, leased) {
        DownloadBoard.build(state, Transfers.currentTask, queue, failures, files, leased)
    }
    val visible = remember(board, query) { board.filter { it.title.contains(query, ignoreCase = true) } }
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val number = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val stackActions = configuration.screenWidthDp < 340 || LocalDensity.current.fontScale > 1.3f
    fun changeQueue(change: suspend () -> Unit) {
        scope.launch {
            try {
                change()
                storageError = false
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                storageError = true
            }
        }
    }
    fun setQueuedPaused(task: DownloadTask, paused: Boolean) {
        changeQueue {
            DownloadQueue.setPaused(context, task.id, paused)
            if (!paused) {
                val candidate = DownloadQueue.deferredCandidate(context)
                if (candidate != null && candidate.notBefore <= System.currentTimeMillis() &&
                    (candidate.localSource != null || NetworkSettings.permitted(context))) {
                    onRunQueue()
                }
            }
        }
    }
    fun move(task: DownloadTask, delta: Int) {
        changeQueue { DownloadQueue.move(context, task.id, delta) }
    }
    val handlers = RowHandlers(
        onCancel = onCancel, onPause = onPause,
        onDetails = onDetails, onRemove = onRemove, onQueuedPaused = ::setQueuedPaused, onMove = ::move,
        onAction = onAction, onRetryFailed = onRetryFailed, onForgetFailure = onForgetFailure,
        queueAvailability = queueAvailability,
    )

    Column(
        Modifier.fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 760.dp)
            .fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().selectableGroup().horizontalScroll(rememberScrollState()),
        ) {
            DownloadFilter.entries.forEach { option ->
                val count = visible.count { it.status in option.statuses }
                val selected = filter == option
                val accent = Neon.Cyan
                Text(
                    "${stringResource(option.label)} (${number.format(count)})",
                    Modifier.heightIn(min = 48.dp).testTag("filter_${option.name.lowercase()}")
                        .selectable(selected, role = Role.Tab) { filter = option }
                        .drawBehind {
                            if (selected) {
                                val inset = 12.dp.toPx()
                                val height = 2.dp.toPx()
                                drawRect(accent, Offset(inset, size.height - height), Size(size.width - 2 * inset, height))
                            }
                        }
                        .wrapContentHeight()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    color = if (selected) accent else Neon.Secondary,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        HorizontalDivider(color = Neon.Line)
        if (storageError) Text(
            stringResource(R.string.error_storage),
            Modifier.padding(top = 12.dp),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
        val shown = visible.filter { it.status in filter.statuses }
        val sections = listOf(
            // Sections mirror the filter chips, so a count never disagrees with its section.
            "progress" to R.string.section_in_progress to shown.filter {
                it.status in DownloadFilter.DOWNLOADING.statuses },
            "failed" to R.string.filter_stopped to shown.filter { it.status in DownloadFilter.STOPPED.statuses },
            "completed" to R.string.section_completed to shown.filter { it.status == BoardStatus.COMPLETED },
        ).filter { it.second.isNotEmpty() }
        LazyColumn(
            Modifier.fillMaxSize().testTag("downloads_list"),
            contentPadding = PaddingValues(top = 12.dp, bottom = 20.dp),
        ) {
            val running = board.any { it.status in DownloadFilter.DOWNLOADING.statuses }
            if (query.isNotBlank() && shown.isEmpty())
                item { Text(stringResource(R.string.no_search_results), Modifier.padding(24.dp)) }
            else if (board.isEmpty())
                item { EmptyState(Glyph.DOWNLOAD, R.string.no_active_downloads, R.string.downloads_empty_body) }
            else if (!running && filter in setOf(DownloadFilter.ALL, DownloadFilter.DOWNLOADING))
                item {
                    Text(
                        stringResource(R.string.no_active_downloads),
                        Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                        color = Neon.Secondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            else if (shown.isEmpty())
                item {
                    Text(stringResource(R.string.downloads_empty_filter), Modifier.fillMaxWidth().padding(24.dp),
                        color = Neon.Secondary, style = MaterialTheme.typography.bodyMedium)
                }
            if (queueAvailability != QueueAvailability.None && filter != DownloadFilter.COMPLETED) {
                item(key = "queue-availability") {
                    QueueAvailabilityHint(queueAvailability, state.phase, locale, onRunQueue)
                }
            }
            sections.forEach { (head, rows) ->
                val (key, title) = head
                val open = key !in collapsed
                item(key = "section-$key") {
                    SectionHeader(stringResource(title), rows.size, open, number) {
                        collapsed = if (open) collapsed + key else collapsed - key
                    }
                }
                if (open) itemsIndexed(rows, key = { _, item -> item.key }) { index, item ->
                    BoardRow(item, locale, stackActions, handlers)
                    if (index < rows.lastIndex) HorizontalDivider(
                        Modifier.padding(start = 52.dp),
                        color = Neon.Line.copy(alpha = 0.65f),
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueAvailabilityHint(
    availability: QueueAvailability,
    phase: Phase,
    locale: Locale,
    onRunQueue: () -> Unit,
) {
    val label = when (availability) {
        QueueAvailability.None -> return
        QueueAvailability.Ready -> stringResource(R.string.queue_ready)
        QueueAvailability.Paused -> stringResource(R.string.queue_paused)
        QueueAvailability.WaitingForNetwork -> stringResource(R.string.waiting_for_network)
        is QueueAvailability.Scheduled -> {
            val formatted = remember(availability.notBefore, locale) {
                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
                    .format(Date(availability.notBefore))
            }
            stringResource(R.string.queue_scheduled, formatted)
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp)) {
        Text(
            label,
            Modifier.testTag("queue_availability"),
            style = MaterialTheme.typography.bodyMedium,
            color = Neon.Secondary,
        )
        if (availability == QueueAvailability.Ready) {
            GradientButton(
                stringResource(if (phase == Phase.WAITING) R.string.resume else R.string.start_queue),
                onRunQueue, Modifier.padding(top = 6.dp).testTag("start_queue"), icon = Glyph.PLAY,
            )
        }
    }
}

private class RowHandlers(
    val onCancel: () -> Unit,
    val onPause: () -> Unit,
    val onDetails: () -> Unit,
    val onRemove: (DownloadTask) -> Unit,
    val onQueuedPaused: (DownloadTask, Boolean) -> Unit,
    val onMove: (DownloadTask, Int) -> Unit,
    val onAction: (SavedFile, String) -> Unit,
    val onRetryFailed: (FailedDownload) -> Unit,
    val onForgetFailure: (FailedDownload) -> Unit,
    val queueAvailability: QueueAvailability,
)

@Composable
private fun SectionHeader(title: String, count: Int, open: Boolean, number: NumberFormat, onToggle: () -> Unit) {
    val label = stringResource(R.string.section_toggle, title)
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
            .clickable(onClickLabel = label, role = Role.Button, onClick = onToggle)
            .semantics {
                heading()
                if (open) collapse { onToggle(); true } else expand { onToggle(); true }
            }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(number.format(count), color = Neon.Secondary, style = MaterialTheme.typography.labelLarge)
        Symbol(Glyph.EXPAND, modifier = Modifier.size(18.dp).rotate(if (open) 180f else 0f), color = Neon.Muted)
    }
}

@Composable
private fun BoardRow(item: BoardItem, locale: Locale, stackActions: Boolean, h: RowHandlers) {
    val palette = LocalPalette.current
    val current = item.task != null && item.task.id == Transfers.currentTask?.id && item.phase != null
    val showProgress = item.status == BoardStatus.ACTIVE || (item.status == BoardStatus.PAUSED && current)
    val waiting = item.phase == Phase.WAITING || item.status == BoardStatus.PAUSED
    Surface(
        modifier = Modifier.fillMaxWidth().then(if (current) Modifier.padding(vertical = 4.dp).testTag("transfer") else Modifier),
        shape = if (current) CardShape else RectangleShape,
        color = if (current) palette.surface else Color.Transparent,
        contentColor = palette.text,
        border = if (current) BorderStroke(1.dp, palette.line) else null,
    ) {
        Column(
            Modifier.padding(horizontal = if (current) 12.dp else 6.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconTile(item.category.glyph(), if (current) palette.accent else palette.secondary, 36.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        breakableName(item.title),
                        maxLines = if (stackActions) 4 else 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.ContentOrLtr),
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (!showProgress) TransferMetadata(item, locale, h.queueAvailability)
                }
                if (!stackActions) TransferActions(item, current, h)
            }
            if (showProgress) {
                if (item.percent != null || !waiting) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ProgressTrack(item.percent, Modifier.weight(1f),
                            color = if (waiting) palette.muted else palette.accent)
                        item.percent?.let {
                            Text(percentLabel(it, locale), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                TransferMetadata(item, locale, h.queueAvailability)
            }
            if (stackActions) {
                Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    TransferActions(item, current, h)
                }
            }
        }
    }
}

@Composable
private fun TransferActions(item: BoardItem, current: Boolean, handlers: RowHandlers) {
    PrimaryAction(item, current, handlers)
    RowMenu(item, current, handlers)
}

@Composable
private fun TransferMetadata(item: BoardItem, locale: Locale, queueAvailability: QueueAvailability) {
    val failed = item.status == BoardStatus.FAILED && item.failure?.cancelled != true
    Text(
        subtitle(item, locale, queueAvailability),
        style = MaterialTheme.typography.bodySmall,
        color = if (failed) MaterialTheme.colorScheme.error else Neon.Secondary,
    )
}

@Composable
private fun subtitle(item: BoardItem, locale: Locale, queueAvailability: QueueAvailability): String {
    val sizes = when {
        item.bytes != null && item.total != null && item.status != BoardStatus.COMPLETED ->
            "${bytesLabel(item.bytes, locale)} / ${bytesLabel(item.total, locale)}"
        item.total != null -> bytesLabel(item.total, locale)
        item.bytes != null -> bytesLabel(item.bytes, locale)
        else -> null
    }
    val status = when (item.status) {
        BoardStatus.ACTIVE -> when (item.phase) {
            Phase.WAITING -> stringResource(
                if (queueAvailability == QueueAvailability.Ready) R.string.queue_ready
                else R.string.waiting_for_network,
            )
            Phase.PROCESSING -> stringResource(R.string.processing)
            Phase.SAVING -> stringResource(R.string.saving)
            else -> item.bytesPerSecond?.let { stringResource(R.string.speed_value, bytesLabel(it, locale)) }
        }
        BoardStatus.QUEUED -> stringResource(R.string.status_queued)
        BoardStatus.PAUSED -> stringResource(R.string.status_paused)
        BoardStatus.FAILED -> stringResource(DownloadBoard.failureLabel(item))
        BoardStatus.COMPLETED -> stringResource(R.string.status_completed)
    }
    val eta = item.secondsLeft?.takeIf { item.status == BoardStatus.ACTIVE }?.let {
        stringResource(R.string.time_left, durationLabel(it))
    }
    return listOfNotNull(sizes, status, eta).joinToString("  •  ")
}

@Composable
private fun PrimaryAction(item: BoardItem, current: Boolean, h: RowHandlers) {
    val task = item.task
    when {
        item.status == BoardStatus.ACTIVE && item.phase == Phase.DOWNLOADING ->
            RoundAction(Glyph.PAUSE, stringResource(R.string.pause), onClick = h.onPause)
        // Deferred for the network (as in 1.3.2): the same toggle continues the retained lease
        // once the user is back; while the service still waits on its own it is a no-op.
        item.status == BoardStatus.ACTIVE && item.phase == Phase.WAITING && current ->
            RoundAction(Glyph.PLAY, stringResource(R.string.resume),
                enabled = h.queueAvailability == QueueAvailability.Ready, onClick = h.onPause)
        // The service treats "pause" as a toggle: with no running job it resumes the paused lease
        // from its durable checkpoint (cold resume). Same contract as the 1.3.2 transfer card.
        item.status == BoardStatus.PAUSED && current ->
            RoundAction(Glyph.PLAY, stringResource(R.string.resume), onClick = h.onPause)
        item.status == BoardStatus.PAUSED && task != null ->
            RoundAction(Glyph.PLAY, stringResource(R.string.resume)) { h.onQueuedPaused(task, false) }
        item.status == BoardStatus.QUEUED && task != null ->
            RoundAction(Glyph.PAUSE, stringResource(R.string.pause)) { h.onQueuedPaused(task, true) }
        item.status == BoardStatus.FAILED && item.failure != null ->
            RoundAction(Glyph.RETRY, stringResource(R.string.retry)) { h.onRetryFailed(item.failure) }
    }
}

@Composable
private fun RoundAction(glyph: Glyph, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    // The label belongs to the button itself so TalkBack announces "Pause, button".
    FilledTonalIconButton(
        onClick,
        Modifier.size(48.dp).testTag("row_primary").semantics { contentDescription = label },
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Neon.Raised, contentColor = Neon.Text),
    ) {
        Symbol(glyph, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun RowMenu(item: BoardItem, current: Boolean, h: RowHandlers) {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val entries = buildList<Pair<Int, () -> Unit>> {
        val task = item.task
        val file = item.file
        when (item.status) {
            BoardStatus.ACTIVE -> {
                add(R.string.details to h.onDetails)
                add(R.string.cancel to h.onCancel)
            }
            BoardStatus.PAUSED -> if (current) {
                add(R.string.details to h.onDetails)
                add(R.string.cancel to h.onCancel)
            } else if (task != null) {
                add(R.string.move_up to { h.onMove(task, -1) })
                add(R.string.move_down to { h.onMove(task, 1) })
                add(R.string.remove_queue to { h.onRemove(task) })
            }
            BoardStatus.QUEUED -> if (task != null) {
                add(R.string.move_up to { h.onMove(task, -1) })
                add(R.string.move_down to { h.onMove(task, 1) })
                add(R.string.remove_queue to { h.onRemove(task) })
            }
            BoardStatus.FAILED -> item.failure?.let { failure ->
                add(R.string.retry to { h.onRetryFailed(failure) })
                add(R.string.remove_history to { h.onForgetFailure(failure) })
                add(R.string.copy_diagnostics to { copyDiagnostics(context, failure.code) })
                add(R.string.share_diagnostics to { runCatching { shareDiagnostics(context, failure.code) } })
            }
            BoardStatus.COMPLETED -> if (file != null) {
                add(R.string.preview to { h.onAction(file, "open") })
                add(R.string.open_external to { h.onAction(file, "external") })
                add(R.string.share to { h.onAction(file, "share") })
                add(R.string.details to { h.onAction(file, "info") })
                add(R.string.collection_action to { h.onAction(file, "collection") })
                add(R.string.remove_history to { h.onAction(file, "hide") })
            }
        }
    }
    if (entries.isEmpty()) return
    Box {
        IconAction(Glyph.DOTS, stringResource(R.string.item_actions, item.title), { open = true },
            Modifier.testTag("row_menu"))
        DropdownMenu(open, { open = false }) {
            entries.forEach { (label, action) ->
                DropdownMenuItem({ Text(stringResource(label)) }, { open = false; action() })
            }
        }
    }
}
