package com.os73.dosos73

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Commit to disk before publishing mutations. One durable lease prevents duplicate execution. */
internal object DownloadQueue {
    private val lock = Mutex()
    private val mutable = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks = mutable.asStateFlow()
    private var loaded = false
    private var acceptedBatch = emptySet<String>()
    @Volatile private var active: DownloadTask? = null
    private val leasedMutable = MutableStateFlow<DownloadTask?>(null)
    /**
     * Read-only view of the durable lease (the running, paused or interrupted task). Lets the
     * widget and a cold process show a paused download without owning or changing the lease.
     */
    val leased = leasedMutable.asStateFlow()

    private fun journal(context: Context) = PrivateJournal(context, "waiting-tasks.json")

    private fun load(context: Context) {
        if (loaded) return
        val text = journal(context).readOrNull()
        var leased: DownloadTask? = null
        var accepted = emptySet<String>()
        val waiting =
            if (text == null) emptyList()
            else {
                val array =
                    if (text.trimStart().startsWith("[")) JSONArray(text)
                    else {
                        val obj = JSONObject(text)
                        leased = obj.optJSONObject("active")?.let(::decodeTask)
                        val receipts = obj.optJSONArray("acceptedBatch") ?: JSONArray()
                        require(receipts.length() <= 20)
                        accepted = (0 until receipts.length()).map { receipts.getString(it) }.toSet()
                        accepted.forEach { require(UUID.fromString(it).toString() == it) }
                        obj.getJSONArray("waiting")
                    }
                (0 until array.length()).map { decodeTask(array.getJSONObject(it)) }
            }
        active = leased
        leasedMutable.value = leased
        acceptedBatch = accepted
        mutable.value = waiting
        loaded = true
    }

    private fun commit(context: Context, waiting: List<DownloadTask>, leased: DownloadTask?,
        accepted: Set<String> = acceptedBatch) {
        if (waiting == mutable.value && leased == active && accepted == acceptedBatch) return
        val array = JSONArray()
        waiting.forEach { array.put(encodeTask(it)) }
        journal(context)
            .write(
                JSONObject()
                    .put("acceptedBatch", JSONArray(accepted.toList()))
                    .put("waiting", array)
                    .put("active", leased?.let(::encodeTask))
                    .toString()
            )
        active = leased
        leasedMutable.value = leased
        acceptedBatch = accepted
        mutable.value = waiting
    }

    suspend fun initialize(context: Context) =
        withContext(Dispatchers.IO) { lock.withLock { load(context) } }

    /** Snapshot only: the wakeup job never takes a lease or downloads a file. */
    internal suspend fun deferredCandidate(context: Context, now: Long = System.currentTimeMillis()): DownloadTask? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                load(context)
                nextDeferredCandidate(mutable.value, active, now)
            }
        }

    internal fun nextDeferredCandidate(
        queue: List<DownloadTask>,
        leased: DownloadTask?,
        now: Long,
    ): DownloadTask? {
        if (leased != null) return leased.takeUnless { it.userPaused }
        val eligible = queue.filterNot { it.userPaused }
        return eligible.filter { it.notBefore <= now }.minByOrNull { it.priority.ordinal }
            ?: eligible.minByOrNull { it.notBefore }
    }

    suspend fun enqueue(context: Context, task: DownloadTask) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                load(context)
                if (active?.id != task.id && mutable.value.none { it.id == task.id }) {
                    require(mutable.value.size < 50)
                    commit(context, mutable.value + task, active)
                }
            }
        }.also { DeferredTransferScheduler.refresh(context) }

    /** Called only by the serialized draft actor after this identity is durable in its draft. */
    suspend fun enqueueBatch(context: Context, deliveryId: String, task: DownloadTask) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                load(context)
                require(UUID.fromString(deliveryId).toString() == deliveryId)
                if (deliveryId !in acceptedBatch) {
                    require(acceptedBatch.size < 20)
                    val stableTask = task.copy(id = deliveryId)
                    val waiting = if (active?.id == deliveryId || mutable.value.any { it.id == deliveryId })
                        mutable.value else (mutable.value + stableTask).also { require(it.size <= 50) }
                    // Receipt and task are one journal commit, including across finish/remove.
                    commit(context, waiting, active, acceptedBatch + deliveryId)
                }
            }
        }.also { DeferredTransferScheduler.refresh(context) }

    /** Only after a successful draft read/write; serialize with enqueueBatch in the draft actor. */
    suspend fun reconcileBatch(context: Context, durableDeliveryIds: Set<String>) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                load(context)
                require(durableDeliveryIds.size <= 20)
                commit(context, mutable.value, active, acceptedBatch.intersect(durableDeliveryIds))
            }
        }

    fun hasRunnable(now: Long = System.currentTimeMillis()) =
        active?.let { !it.userPaused } ?: mutable.value.any { !it.userPaused && it.notBefore <= now }

    suspend fun take(context: Context): DownloadTask? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                load(context)
                active?.let {
                    return@withLock if (it.userPaused) null else it
                }
                val task =
                    mutable.value
                        .filter { !it.userPaused && it.notBefore <= System.currentTimeMillis() }
                        .minByOrNull { it.priority.ordinal }
                if (task != null)
                    commit(context, mutable.value.filterNot { it.id == task.id }, task)
                task
            }
        }

    suspend fun rememberActive(context: Context, task: DownloadTask) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                load(context)
                val lease = active ?: task
                check(lease.id == task.id)
                // Startup may hold a snapshot from before a Pause/Resume journal commit.
                // The current lease owns those control fields; refreshing ownership must
                // not restore stale values from the worker's captured task.
                commit(context, mutable.value.filterNot { it.id == task.id }, lease)
            }
        }

    suspend fun finish(context: Context, id: String) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                load(context)
                if (active?.id == id) commit(context, mutable.value, null)
            }
        }.also { DeferredTransferScheduler.refresh(context) }

    suspend fun interrupted(context: Context): DownloadTask? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                load(context)
                active
            }
        }

    /** Called with the failure-journal lock held; never call back into that journal. */
    internal suspend fun commitAndDiscardUnownedPartials(
        context: Context,
        ids: Set<String>,
        commitEviction: () -> Unit,
    ) = withContext(Dispatchers.IO) {
        lock.withLock {
            load(context)
            // Hold queue ownership stable through the durable eviction and deletion.
            // A failed queue read or eviction write must leave every partial intact.
            commitEviction()
            ids.filterNot { id ->
                active?.id == id || mutable.value.any { it.id == id } ||
                    (Transfers.state.value.active && Transfers.currentTask?.id == id)
            }.forEach { id ->
                val directory = TransferFiles.directory(context, id)
                val root = File(context.noBackupFilesDir.canonicalFile, "transfers")
                // Only exact app-owned UUID directories, never provider/user files.
                if (directory.canonicalFile == File(root, id)) TransferFiles.discard(context, id)
            }
        }
    }

    suspend fun remove(context: Context, id: String) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                load(context)
                commit(context, mutable.value.filterNot { it.id == id }, active)
            }
        }.also { DeferredTransferScheduler.refresh(context) }

    suspend fun updatePriority(context: Context, id: String, priority: TaskPriority) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                load(context)
                commit(
                    context,
                    mutable.value.map { if (it.id == id) it.copy(priority = priority) else it },
                    active,
                )
            }
        }.also { DeferredTransferScheduler.refresh(context) }

    suspend fun setPaused(context: Context, id: String, paused: Boolean) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                load(context)
                commit(
                    context,
                    mutable.value.map { if (it.id == id) it.copy(userPaused = paused) else it },
                    active?.let { if (it.id == id) it.copy(userPaused = paused) else it },
                )
            }
        }.also { DeferredTransferScheduler.refresh(context) }

    suspend fun move(context: Context, id: String, delta: Int) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                load(context)
                val list = mutable.value.toMutableList()
                val index = list.indexOfFirst { it.id == id }
                if (index >= 0) {
                    val target = (index + delta.coerceIn(-1, 1)).coerceIn(0, list.lastIndex)
                    val task = list.removeAt(index)
                    list.add(target, task)
                    commit(context, list, active)
                }
            }
        }.also { DeferredTransferScheduler.refresh(context) }

    internal fun encodeTask(task: DownloadTask): JSONObject =
        JSONObject()
            .put("id", task.id)
            .put("url", task.analysis.url)
            .put("title", task.analysis.title)
            .put("direct", task.analysis.direct)
            .put("size", task.analysis.sizeBytes)
            .put("captions", JSONArray(task.analysis.subtitles))
            .put("sha256", task.analysis.expectedSha256)
            .put("tree", task.tree?.toString())
            .put("priority", task.priority.name)
            .put("paused", task.userPaused)
            .put("notBefore", task.notBefore)
            .put("localSource", task.localSource?.toString()).put("replacementUrl", task.replacementUrl).put("collection", task.collection)
            .put("choice", encodeChoice(task.choice))

    internal fun encodeChoice(choice: Choice): JSONObject =
        JSONObject()
                    .put("id", choice.id)
                    .put("kind", choice.kind.name)
                    .put("ext", choice.extension)
                    .put("quality", choice.quality)
                    .put("height", choice.expectedHeight)
                    .put("audio", choice.expectsAudio)
                    .put("estimatedBytes", choice.estimatedBytes)
                    .put("bitrateKbps", choice.bitrateKbps)
                    .put("language", choice.language)
                    .put("clipStart", choice.clip?.start).put("clipEnd", choice.clip?.end)
                    .put("subtitle", choice.subtitle)

    internal fun decodeTask(json: JSONObject): DownloadTask {
        val local = if (json.isNull("localSource")) null else Uri.parse(json.getString("localSource"))
        require(local == null || (local.scheme == "content" && !local.authority.isNullOrBlank() &&
            local.toString().length <= 8192))
        val source = if (local == null) Safety.url(json.getString("url")) else {
            require(json.getString("url") == local.toString())
            local.toString()
        }
        val c = json.getJSONObject("choice")
        val choice =
            Choice(
                c.getString("id"),
                Kind.valueOf(c.getString("kind")),
                c.getString("ext"),
                c.getString("quality"),
                if (c.isNull("height")) null else c.getInt("height"),
                c.getBoolean("audio"),
                if (c.isNull("estimatedBytes")) null else c.getLong("estimatedBytes"),
                if (c.isNull("bitrateKbps")) null else c.getInt("bitrateKbps"),
                if (c.isNull("language")) null else c.getString("language"),
                if (c.isNull("clipStart")) null else ClipRange(c.getLong("clipStart"), c.getLong("clipEnd")),
                if (c.isNull("subtitle")) null else c.getString("subtitle").also { require(it.matches(Regex("[a-zA-Z0-9_-]{1,35}"))) },
            )
        require(choice.extension.matches(Regex("[a-zA-Z0-9]{1,8}")))
        require(choice.id.matches(Regex("[a-zA-Z0-9_.-]{1,80}(?:\\+[a-zA-Z0-9_.-]{1,80})?")))
        require(local == null || (!json.getBoolean("direct") && choice.copy(clip = null) in setOf(OfflineAudio.CHOICE, OfflineAudio.VIDEO)))
        val tree = if (json.isNull("tree")) null else Uri.parse(json.getString("tree"))
        require(tree == null || tree.scheme == "content")
        val id = json.getString("id")
        require(UUID.fromString(id).toString() == id.lowercase())
        return DownloadTask(
            Analysis(
                source,
                json.getString("title"),
                listOf(choice),
                json.getBoolean("direct"),
                if (json.isNull("size")) null else json.getLong("size"),
                json.optJSONArray("captions")?.let { values ->
                    require(values.length() <= 100)
                    (0 until values.length()).map { values.getString(it) }
                }.orEmpty(),
                if (json.isNull("sha256")) null else requireNotNull(FileDigest.normalizedExpected(json.getString("sha256"))),
            ),
            choice,
            tree,
            id,
            TaskPriority.valueOf(json.optString("priority", "NORMAL")),
            json.optBoolean("paused", false),
            json.optLong("notBefore", 0),
            local,
            if (json.isNull("replacementUrl")) null else Safety.url(json.getString("replacementUrl")).also { require(local == null && json.getBoolean("direct")) },
            if (json.isNull("collection")) null else json.getString("collection").take(60),
        )
    }
}

internal object TransferFiles {
    fun directory(context: Context, id: String): File {
        require(UUID.fromString(id).toString() == id.lowercase())
        return File(File(context.noBackupFilesDir, "transfers"), id)
    }

    fun discard(context: Context, id: String) {
        directory(context, id).deleteRecursively()
    }

    /**
     * Durable progress of a direct download that is not running (paused, or interrupted by process
     * death): the committed offset and total from its resume checkpoint. Read-only; null when
     * unknown (media engine tasks, no checkpoint, or the source changed).
     */
    fun checkpoint(context: Context, task: DownloadTask): Pair<Long, Long>? = runCatching {
        if (!task.analysis.direct || task.localSource != null) return null
        val partial = File(directory(context, task.id), "file.${task.choice.extension}")
        ResumeJournal(partial).read()?.takeIf {
            it.sourceHash == ResumeCheckpoint.hash(Safety.url(task.analysis.url)) && it.total > 0 &&
                partial.isFile && partial.length() >= it.offset
        }?.let { it.offset to it.total }
    }.getOrNull()
}
