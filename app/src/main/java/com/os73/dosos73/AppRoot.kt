package com.os73.dosos73

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Context.MODE_PRIVATE
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun MainActivity.AppScreen(model: MainViewModel, sharedGeneration: Int, quickSettingsGeneration: Int = 0,
    openRequest: Pair<Int, String>? = null) {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val screen by model.state.collectAsStateWithLifecycle()
    val transfer by Transfers.state.collectAsStateWithLifecycle()
    val files by LibraryRepository.files.collectAsStateWithLifecycle()
    val queue by DownloadQueue.tasks.collectAsStateWithLifecycle()
    val batch by model.batch.collectAsStateWithLifecycle()
    val batchBusy by model.batchBusy.collectAsStateWithLifecycle()
    val batchSaving by model.batchSaving.collectAsStateWithLifecycle()
    val batchStorageError by model.batchStorageError.collectAsStateWithLifecycle()
    val preferredKind by model.preferredKind.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var page by rememberSaveable { mutableStateOf("home") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var pageTrail by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    fun leaveSearch() {
        focus.clearFocus()
        keyboard?.hide()
        searching = false
        query = ""
    }
    fun openRoot(target: String, clear: Boolean = false) {
        if (page == target && !clear) return
        leaveSearch()
        pageTrail = arrayListOf()
        page = target
    }
    fun openChild(target: String) {
        if (page == target) return
        leaveSearch()
        pageTrail = ArrayList(pageTrail.takeLast(7) + page)
        page = target
    }
    fun goBack() {
        if (searching) {
            leaveSearch()
            return
        }
        val previous = pageTrail.lastOrNull() ?: "home"
        leaveSearch()
        pageTrail = ArrayList(pageTrail.dropLast(1))
        page = previous
    }
    LaunchedEffect(sharedGeneration) {
        if (sharedGeneration > 0) openRoot("home", clear = true)
    }
    LaunchedEffect(openRequest) {
        openRequest?.second?.let { openRoot(it, clear = true) }
    }
    LaunchedEffect(quickSettingsGeneration) {
        if (quickSettingsGeneration > 0) openChild("quick")
    }
    var quickEnabled by remember { mutableStateOf(QuickLaunch.enabled(this)) }
    var launcherPaste by remember { mutableStateOf(QuickLaunch.launcherPaste(this)) }
    var submitting by remember { mutableStateOf(false) }
    var presetApplying by remember { mutableStateOf(false) }
    var requestingNotifications by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    var fileAction by rememberSaveable(stateSaver = listSaver<Pair<SavedFile, String>?, Any>(
        save = { value -> value?.let { (file, action) ->
            listOf(file.uri, file.name, file.mime, file.bytes, file.date, action)
        } ?: emptyList() },
        restore = { if (it.isEmpty()) null else SavedFile(it[0] as String, it[1] as String,
            it[2] as String, it[3] as Long, it[4] as Long) to (it[5] as String) },
    )) { mutableStateOf(null) }
    var renamed by rememberSaveable { mutableStateOf("") }
    var preview by remember { mutableStateOf<SavedFile?>(null) }
    var duplicate by remember { mutableStateOf<Pair<SavedFile, kotlinx.coroutines.CompletableDeferred<Int>>?>(null) }
    var localUri by rememberSaveable { mutableStateOf<String?>(null) }
    var localChoice by remember(localUri) { mutableStateOf(OfflineAudio.CHOICE) }
    var localInput by remember { mutableStateOf<LocalAudioInput?>(null) }
    var localLoading by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<Int?>(null) }
    var failedReview by remember { mutableStateOf<FailedDownload?>(null) }
    var failedFolder by remember(failedReview?.task?.id) { mutableStateOf<Uri?>(null) }
    val failedFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null && failedReview != null) {
            try {
                contentResolver.takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                failedFolder = uri
            } catch (_: SecurityException) {
                scope.launch { snackbar.showSnackbar(getString(R.string.error_storage)) }
            }
        }
    }

    var pendingStart by rememberSaveable { mutableStateOf<String?>(null) }
    var libraryRevision by remember { mutableIntStateOf(0) }
    var bulkUris by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var bulkGroup by rememberSaveable { mutableStateOf("") }
    var bulkBusy by remember { mutableStateOf(false) }

    val batchRequested by model.batchRequested.collectAsStateWithLifecycle()
    LaunchedEffect(batchRequested) {
        if (batchRequested) {
            openChild("batch")
            model.batchOpened()
        }
    }
    var hidden by remember { mutableStateOf(LibraryRepository.hidden(this)) }
    val savedPages = rememberSaveableStateHolder()
    val preferences = remember { getSharedPreferences("destination", MODE_PRIVATE) }
    var tree by remember {
        mutableStateOf(preferences.getString("tree", null)?.let(Uri::parse))
    }
    var manualFolder by rememberSaveable(screen.analysis?.url, screen.selected?.extension) { mutableStateOf(false) }
    val suggestedTree = screen.analysis?.let { a -> screen.selected?.let { c -> FilingRules.match(this, a, c) } }
    val reviewTree = if (manualFolder) tree else suggestedTree ?: tree
    fun message(id: Int) {
        scope.launch { snackbar.showSnackbar(getString(id)) }
    }
    fun openGestureSettings() {
        try { QuickLaunch.setup(this@AppScreen) }
        catch (_: RuntimeException) { message(R.string.quick_setup_unavailable) }
    }
    fun refresh() {
        scope.launch {
            runCatching { LibraryRepository.refresh(this@AppScreen) }
                .onFailure { message(R.string.error_storage) }
        }
    }
    LaunchedEffect(Unit) {
        try {
            withContext(Dispatchers.IO) {
                DownloadQueue.initialize(this@AppScreen)
                FailureJournal.initialize(this@AppScreen)
            }
            val interrupted = DownloadQueue.interrupted(this@AppScreen)
            if (!Transfers.state.value.active && (interrupted != null || DownloadQueue.hasRunnable())) {
                if (interrupted?.userPaused == true) {
                    if (Transfers.reserve(interrupted)) {
                        Transfers.take()
                        // Show the real committed progress of the paused task, not just its size.
                        val done = withContext(Dispatchers.IO) { TransferFiles.checkpoint(this@AppScreen, interrupted) }
                        Transfers.update(
                            TransferState(Phase.PAUSED, interrupted.analysis.title,
                                bytes = done?.first ?: 0, total = done?.second,
                                percent = done?.let { (it.first.toDouble() / it.second).toFloat() })
                        )
                    }
                } else
                    runCatching {
                            ContextCompat.startForegroundService(
                                this@AppScreen,
                                Intent(this@AppScreen, DownloadService::class.java),
                            )
                        }
                        .onFailure { message(R.string.error_start) }
            }
            refresh()
        } catch (_: Exception) {
            message(R.string.error_storage)
        }
    }
    LaunchedEffect(transfer.phase) {
        // Publication already updates the library flow. Discover only after a failed index update.
        if (transfer.phase == Phase.COMPLETE && files.none { it.uri == transfer.uri?.toString() }) refresh()
        // Transfer failures belong to Downloads. Keep the independent input/review intact.
    }
    BackHandler(page != "home" || searching, onBack = ::goBack)
    // Persisted grants remain valid for queued jobs and saved documents when defaults change.
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null)
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                    manualFolder = true
                    tree = uri
                    preferences.edit().putString("tree", uri.toString()).apply()
                } catch (_: SecurityException) {
                    message(R.string.error_storage)
                }
        }
    var pendingBatchDestination by rememberSaveable { mutableStateOf<String?>(null) }
    val batchPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val url = pendingBatchDestination
        pendingBatchDestination = null
        if (uri != null && url != null) {
            try {
                contentResolver.takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                model.batchDestination(url, uri.toString())
            } catch (_: SecurityException) { message(R.string.error_storage) }
        }
    }
    val localPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                localUri = uri.toString()
            } catch (_: SecurityException) { message(R.string.offline_error_read) }
        }
    }
    LaunchedEffect(localUri) {
        localInput = null
        localError = null
        val uri = localUri ?: return@LaunchedEffect
        localLoading = true
        try { localInput = OfflineAudio(this@AppScreen).inspect(Uri.parse(uri), allowSilent = true) }
        catch (error: kotlinx.coroutines.CancellationException) { throw error }
        catch (error: Exception) { localError = (error as? OfflineAudioException)?.messageResource ?: R.string.offline_error_read }
        finally { localLoading = false }
    }
    fun applyPreset(choice: Choice, destination: String?) {
        if (presetApplying || submitting || requestingNotifications) return
        val target = model.state.value.analysis?.url ?: return
        val previousChoice = model.state.value.selected
        presetApplying = true
        scope.launch {
            try {
                val uri = destination?.let(Uri::parse)
                withContext(Dispatchers.IO) {
                    if (uri != null) {
                        val owns = packageManager.resolveContentProvider(uri.authority.orEmpty(), 0)
                            ?.applicationInfo?.uid == android.os.Process.myUid()
                        require(owns || contentResolver.persistedUriPermissions.any {
                            it.uri == uri && it.isWritePermission
                        })
                    }
                    OutputStore(this@AppScreen).preflight(uri)
                }
                val current = model.state.value
                val currentAnalysis = current.analysis ?: return@launch
                if (currentAnalysis.url != target || choice !in currentAnalysis.choices ||
                    current.selected != previousChoice || current.busy) return@launch
                model.select(choice)
                manualFolder = true
                tree = uri
                preferences.edit().apply {
                    if (uri == null) remove("tree") else putString("tree", uri.toString())
                }.apply()
                message(R.string.tools_preset_applied)
            } catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (_: Exception) { message(R.string.tools_preset_folder_error) }
            finally { presetApplying = false }
        }
    }
    suspend fun reviewExisting(task: DownloadTask): Boolean {
        val existing = try { DownloadHistory.find(this@AppScreen, task) }
            catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (_: Exception) { message(R.string.tools_history_error); null }
        if (existing == null) return true
        val answer = kotlinx.coroutines.CompletableDeferred<Int>()
        duplicate = existing to answer
        return try {
            when (answer.await()) {
                1 -> true
                2 -> { model.closeQuick(); preview = existing; false }
                else -> false
            }
        } finally { if (duplicate?.second === answer) duplicate = null }
    }
    fun runQueue() {
        try {
            ContextCompat.startForegroundService(
                this,
                Intent(this, DownloadService::class.java),
            )
        } catch (_: Exception) {
            message(R.string.error_start)
        }
    }
    fun enqueue(task: DownloadTask, retryOf: String? = null) {
        if (submitting) return
        submitting = true
        scope.launch {
            try {
                if (retryOf == null && !reviewExisting(task)) return@launch
                DownloadQueue.enqueue(this@AppScreen, task)
                retryOf?.let {
                    FailureJournal.remove(this@AppScreen, it, discardPartial = false)
                }
                model.closeQuick()
                openRoot("downloads", clear = true)
                runQueue()
            } catch (_: Exception) {
                message(R.string.error_start)
            } finally {
                submitting = false
            }
        }
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        requestingNotifications = false
        val task = pendingStart
        pendingStart = null
        if (task != null) {
            try { enqueue(DownloadQueue.decodeTask(org.json.JSONObject(task))) }
            catch (_: Exception) { message(R.string.error_start) }
        }
    }
    fun requestTask(task: DownloadTask) {
        if (submitting || requestingNotifications || presetApplying) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                this@AppScreen, Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingStart = DownloadQueue.encodeTask(task).toString()
            requestingNotifications = true
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else enqueue(task)
    }
    fun requestStart() {
        focus.clearFocus()
        keyboard?.hide()
        val analysis = screen.analysis ?: return
        val choice = screen.selected ?: return
        requestTask(DownloadTask(analysis, choice, reviewTree, collection = FilingRules.collection(this@AppScreen, analysis, choice)))
    }
    fun command(action: String) {
        try {
            startService(Intent(this, DownloadService::class.java).setAction(action))
        } catch (_: Exception) {
            message(R.string.error_start)
        }
    }
    fun open(uri: Uri, mime: String) {
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        } catch (_: Exception) {
            message(R.string.error_open)
        }
    }
    fun shareFiles(items: List<SavedFile>) {
        scope.launch {
            try {
                val uris = ArrayList<Uri>(items.size)
                for (item in items) {
                    val uri = Uri.parse(item.uri)
                    val access = FileAccess.inspect(this@AppScreen, uri)
                    if (access != FileAvailability.AVAILABLE) {
                        message(accessMessage(access))
                        return@launch
                    }
                    uris.add(uri)
                }
                if (uris.isEmpty()) return@launch
                val mime = items.map { it.mime }.distinct().singleOrNull() ?: "*/*"
                val clips = ClipData(items.first().name, arrayOf(mime), ClipData.Item(uris.first()))
                uris.drop(1).forEach { clips.addItem(ClipData.Item(it)) }
                val outgoing = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE)
                    .setType(mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (uris.size == 1) outgoing.putExtra(Intent.EXTRA_STREAM, uris.first())
                else outgoing.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                outgoing.clipData = clips
                startActivity(Intent.createChooser(outgoing, getString(R.string.share)))
            } catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (_: Exception) { message(R.string.error_open) }
        }
    }
    fun action(item: SavedFile, type: String) {
        if (type == "share") {
            shareFiles(listOf(item))
            return
        }
        if (type in setOf("open", "external", "extract_mp3", "rename", "delete")) {
            scope.launch {
                val uri = Uri.parse(item.uri)
                val access = FileAccess.inspect(this@AppScreen, uri)
                if (access != FileAvailability.AVAILABLE) {
                    message(accessMessage(access))
                    return@launch
                }
                when (type) {
                    "open" -> preview = item
                    "external" -> open(uri, item.mime)
                    "extract_mp3" -> { localUri = item.uri; openChild("offline") }
                    else -> { renamed = item.name; fileAction = item to type }
                }
            }
            return
        }
        when (type) {
            "missing" -> message(R.string.file_missing)
            "permission" -> message(R.string.file_permission_required)
            "unavailable" -> message(R.string.file_storage_unavailable)
            "hide" ->
                scope.launch {
                    runCatching {
                            LibraryRepository.hideHistory(this@AppScreen, item)
                            hidden = LibraryRepository.hidden(this@AppScreen)
                        }
                        .onFailure { message(R.string.error_storage) }
                }
            else -> {
                renamed =
                    if (type == "collection") LibraryPreferences.collection(this, item.uri)
                    else item.name
                fileAction = item to type
            }
        }
    }
    val queueAvailability = if (page == "downloads") rememberQueueAvailability(queue, transfer.phase)
        else QueueAvailability.None
    Scaffold(
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = Neon.Background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Column {
                NowPlaying { preview = it }
                AppNavigation(page) { key ->
                    val changed = page != key
                    openRoot(key)
                    if (changed && key == "files") refresh()
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .imePadding()) {
            if (presetApplying) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.tools_preset_checking), Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall)
            }
            if (page in setOf("downloads", "files")) {
                val toggleSearch = {
                    if (searching) leaveSearch() else searching = true
                }
                if (page == "downloads")
                    ScreenHeader(stringResource(R.string.downloads), Glyph.DOWNLOAD, toggleSearch) { close ->
                        DropdownMenuItem({ Text(stringResource(R.string.start_queue)) }, { close(); runQueue() },
                            enabled = queueAvailability == QueueAvailability.Ready)
                        DropdownMenuItem({ Text(stringResource(R.string.details)) }, { close(); details = true },
                            enabled = transfer.phase != Phase.IDLE)
                    }
                else
                    ScreenHeader(stringResource(R.string.nav_library), Glyph.FOLDER, toggleSearch) { close ->
                        DropdownMenuItem({ Text(stringResource(R.string.refresh)) }, { close(); refresh() })
                    }
                if (searching)
                    OutlinedTextField(
                        query,
                        { query = it },
                        Modifier.fillMaxWidth().padding(horizontal = 17.dp).testTag("search"),
                        singleLine = true,
                        label = { Text(stringResource(R.string.search)) },
                    )
            }
            savedPages.SaveableStateProvider(page) {
                when (page) {
                    "home" ->
                        CompositionLocalProvider(LocalReviewFolder provides reviewTree) { HomeScreen(
                            screen,
                            reviewTree != null,
                            model::edit,
                            model::select,
                            { focus.clearFocus(); keyboard?.hide(); model.analyze() },
                            model::cancelAnalysis,
                            onCandidate = model::pickCandidate,
                            preferred = preferredKind,
                            onVideo = { model.prefer(Kind.VIDEO) },
                            onDownloads = { openRoot("downloads") },
                            onSupported = { openChild("supported") },
                            onTools = { openChild("tools") },
                            onPaste = {
                                focus.clearFocus()
                                keyboard?.hide()
                                val text = try {
                                    getSystemService(ClipboardManager::class.java)
                                        .primaryClip
                                        ?.takeIf { it.itemCount > 0 }
                                        ?.getItemAt(0)
                                        ?.text
                                        ?.take(32_768)
                                        ?.toString()
                                } catch (_: RuntimeException) { null }
                                model.paste(text)
                            },
                            onFiles = {
                                openRoot("files")
                                refresh()
                            },
                            onAudio = { model.prefer(Kind.AUDIO) },
                            onFolder = { picker.launch(tree) },
                            onDefaultFolder = {
                                manualFolder = true
                                tree = null
                                preferences.edit().remove("tree").apply()
                            },
                            onStart = ::requestStart,
                            onOffline = { openChild("offline") },
                            onPreset = ::applyPreset,
                            startEnabled = !submitting && !requestingNotifications && !presetApplying,
                            currentTransfer = transfer.takeIf { it.active },
                            latestFile = files.firstOrNull { it.uri !in hidden },
                            onToggleTransfer = { command("pause") },
                            onOpenLatestFile = { action(it, "open") },
                            pinnedPreset = {
                                PinnedPresetAction(screen.analysis, !screen.busy && !presetApplying && !submitting && !requestingNotifications, ::applyPreset)
                            },
                        ) }

                    "downloads" ->
                        DownloadsScreen(
                            transfer,
                            queue,
                            files
                                .filterNot { it.uri in hidden }
                                .filter { LibraryPreferences.visibleHistory(this@AppScreen, it) },
                            query,
                            { command("cancel") },
                            { command("pause") },
                            { details = true },
                            { task ->
                                scope.launch {
                                    runCatching {
                                            DownloadQueue.remove(this@AppScreen, task.id)
                                        }
                                        .onFailure { message(R.string.error_storage) }
                                }
                            },
                            { runQueue() },
                            ::action,
                            { failed ->
                                failedReview = failed
                            },
                            { failed ->
                                scope.launch {
                                    runCatching {
                                            FailureJournal.remove(
                                                this@AppScreen,
                                                failed.task.id,
                                            )
                                        }
                                        .onFailure { message(R.string.error_storage) }
                                }
                            },
                            queueAvailability = queueAvailability,
                        )
                    "files" ->
                        FileLibraryScreen(files, query, ::action, ::refresh, libraryRevision,
                            onClearQuery = ::leaveSearch,
                            onBulkShare = ::shareFiles,
                            onBulkCollection = { items ->
                                bulkUris = ArrayList(items.map { it.uri })
                                bulkGroup = ""
                            },
                        )
                    "privacy" ->
                        PrivacyScreen {
                            hidden = LibraryRepository.hidden(this@AppScreen)
                            libraryRevision++
                        }
                    "batch" ->
                        BatchScreen(
                            batch,
                            batchBusy,
                            model::prepareBatch,
                            model::selectBatch,
                            model::analyzeBatch,
                            model::cancelAnalysis,
                            model::chooseBatch,
                            { index, useDownloads ->
                                batch.getOrNull(index)?.url?.let { url ->
                                    if (useDownloads) model.batchDestination(url, null)
                                    else {
                                        pendingBatchDestination = url
                                        batchPicker.launch(batch[index].destination?.let(Uri::parse) ?: tree)
                                    }
                                }
                            },
                            saving = batchSaving,
                            storageError = batchStorageError,
                            onRetryStorage = model::retryBatchDraft,
                            onMissing = model::selectMissing,
                            onQueue = {
                                if (!submitting && !batchSaving && !batchStorageError && !presetApplying) {
                                    submitting = true
                                    scope.launch {
                                        try {
                                            val ready =
                                                batch.filter { it.selected && it.analysis != null }
                                            require(queue.size + ready.size <= 50)
                                            val tasks = ready.map { entry ->
                                                val analysis = entry.analysis!!
                                                entry to DownloadTask(analysis,
                                                    entry.choice?.takeIf { it in analysis.choices } ?: analysis.choices.first(),
                                                    if (entry.destinationOverride) entry.destination?.let(Uri::parse) else FilingRules.match(this@AppScreen, analysis, entry.choice ?: analysis.choices.first()) ?: tree,
                                                    collection = FilingRules.collection(this@AppScreen, analysis, entry.choice ?: analysis.choices.first()))
                                            }
                                            // Finish duplicate review before committing any batch row.
                                            for ((_, task) in tasks) if (!reviewExisting(task)) return@launch
                                            for ((entry, task) in tasks) {
                                                model.queueBatch(entry, task)
                                                runQueue()
                                            }
                                            // Failed and unselected entries remain available for retry.
                                            openRoot("downloads", clear = true)
                                            runQueue()
                                        } catch (_: Exception) {
                                            message(R.string.error_start)
                                        } finally {
                                            submitting = false
                                        }
                                    }
                                }
                            },
                        )
                    "about" -> AboutScreen(::goBack, { openChild("contact") })
                    "contact" -> ContactScreen(::goBack)
                    "supported" -> SupportedLinksScreen()
                    "tools" -> ToolsScreen({ openChild("offline") }, { openChild("batch") }, { openChild("quick") })
                    "settings", "more" -> SettingsScreen(tree != null,
                        ::setLanguage, { picker.launch(tree) }, {
                            tree = null
                            preferences.edit().remove("tree").apply()
                        }, { openChild("privacy") }, { openChild("batch") }, { openChild("about") }, { openChild("quick") }, { openChild("offline") })
                    "offline" -> OfflineAudioScreen(localInput, localLoading, localError, tree != null,
                        choice = localChoice, onChoice = { localChoice = it },
                        onPick = { localPicker.launch(arrayOf("video/*","audio/*")) },
                        onFolder = { picker.launch(tree) },
                        onDefaultFolder = { tree = null; preferences.edit().remove("tree").apply() },
                        onStart = {
                            localInput?.let { input ->
                                val title = input.name.substringBeforeLast('.', input.name).take(200)
                                val analysis = Analysis(input.uri.toString(), title, listOf(localChoice), false)
                                requestTask(DownloadTask(analysis, localChoice, tree, localSource = input.uri))
                            }
                        })
                    "quick" -> QuickLaunchScreen(quickEnabled, launcherPaste,
                        onEnabled = { value ->
                            try {
                                QuickLaunch.setEnabled(this@AppScreen, value)
                                quickEnabled = value
                                launcherPaste = QuickLaunch.launcherPaste(this@AppScreen)
                            } catch (_: RuntimeException) {
                                message(R.string.error_storage)
                                return@QuickLaunchScreen
                            }
                            if (value) openGestureSettings()
                        },
                        onLauncherPaste = { value ->
                            try {
                                QuickLaunch.setLauncherPaste(this@AppScreen, value)
                                launcherPaste = value
                            } catch (_: RuntimeException) { message(R.string.error_storage) }
                        },
                        onSetup = ::openGestureSettings,
                        onPin = {
                            if (!runCatching { QuickLaunch.pin(this@AppScreen) }.getOrDefault(false))
                                message(R.string.quick_pin_unavailable)
                        },
                        onTry = { startActivity(QuickLaunch.intent(this@AppScreen)) })
                    else -> SettingsScreen(tree != null, ::setLanguage, { picker.launch(tree) }, {
                            tree = null
                            preferences.edit().remove("tree").apply()
                        }, { openChild("privacy") }, { openChild("batch") }, { openChild("about") }, { openChild("quick") }, { openChild("offline") })

                }
            }
        }
    }
    if (screen.quick) {
        CompositionLocalProvider(LocalReviewFolder provides reviewTree) { QuickDownloadReview(screen, reviewTree != null,
            startEnabled = !submitting && !requestingNotifications && !presetApplying,
            onChoice = model::select,
            onFolder = { picker.launch(tree) },
            onDefaultFolder = { manualFolder = true; tree = null; preferences.edit().remove("tree").apply() },
            onPreset = ::applyPreset, onStart = ::requestStart, onClose = model::closeQuick,
            onAnalyze = model::confirmQuickAnalysis) }
    }
    duplicate?.let { (item, answer) ->
        DownloadHistoryReview(item) { answer.complete(it) }
    }
    failedReview?.let { failed ->
        FailedReview(failed,
            onClose = { failedReview = null },
            onRetry = { replacement ->
                enqueue(failed.task.copy(userPaused = false, notBefore = 0,
                    tree = failedFolder ?: failed.task.tree,
                    replacementUrl = replacement ?: failed.task.replacementUrl), failed.task.id)
                failedReview = null
            },
            onChangeFolder = { failedFolderPicker.launch(failedFolder ?: failed.task.tree) },
            onRenewSource = {
                model.edit(failed.task.replacementUrl ?: failed.task.analysis.url)
                failedReview = null
                openRoot("home", clear = true)
            },
            folderChanged = failedFolder != null,
        )
    }
    preview?.let { item ->
        key(item.uri) {
            OfflinePreview(
                item,
                { preview = null },
                {
                    preview = null
                    open(Uri.parse(item.uri), item.mime)
                },
                onClip = { preview = null; localUri = item.uri; openChild("offline") },
            )
        }
    }
    PendingSharedReview(screen, batchBusy, batchSaving, batchStorageError,
        onReview = model::acceptPending, onDiscard = model::discardPending)
    if (details) TransferDetailsDialog(transfer) { details = false }
    if (bulkUris.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { if (!bulkBusy) bulkUris = arrayListOf() },
            title = { Text(stringResource(R.string.collection_action)) },
            text = {
                Column {
                    Text(stringResource(R.string.library_selected_count, bulkUris.size))
                    OutlinedTextField(bulkGroup, { if (it.length <= LibraryPreferences.MAX_COLLECTION) bulkGroup = it },
                        label = { Text(stringResource(R.string.collection_action)) },
                        supportingText = { Text(stringResource(R.string.collection_hint, LibraryPreferences.MAX_COLLECTION)) },
                        singleLine = true, enabled = !bulkBusy, modifier = Modifier.testTag("bulk_collection_input"))
                }
            },
            confirmButton = {
                TextButton({
                    bulkBusy = true
                    val uris = bulkUris.toList()
                    val value = bulkGroup
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                LibraryPreferences.setCollections(this@AppScreen, uris, value)
                            }
                            libraryRevision++
                            bulkUris = arrayListOf()
                            message(R.string.action_done)
                        } catch (error: kotlinx.coroutines.CancellationException) { throw error }
                        catch (_: Exception) { message(R.string.error_storage) }
                        finally { bulkBusy = false }
                    }
                }, enabled = !bulkBusy) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                TextButton({ bulkUris = arrayListOf() }, enabled = !bulkBusy) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    fileAction?.let { (item, type) ->
        AlertDialog(
            onDismissRequest = { fileAction = null },
            title = {
                Text(
                    stringResource(
                        when (type) {
                            "rename" -> R.string.rename
                            "collection" -> R.string.collection_action
                            "delete" -> R.string.delete_file
                            "forget" -> R.string.forget_missing
                            else -> R.string.details
                        }
                    )
                )
            },
            text = {
                when (type) {
                    "rename",
                    "collection" ->
                        OutlinedTextField(
                            renamed,
                            { if (it.length <= if (type == "collection") LibraryPreferences.MAX_COLLECTION else 180) renamed = it },
                            label = {
                                Text(
                                    stringResource(
                                        if (type == "collection") R.string.collection_action
                                        else R.string.filename
                                    )
                                )
                            },
                            singleLine = true,
                            supportingText = if (type == "collection") {
                                { Text(stringResource(R.string.collection_hint, LibraryPreferences.MAX_COLLECTION)) }
                            } else null,
                            modifier = Modifier.testTag("rename_input"),
                        )
                    "delete" -> Text(stringResource(R.string.delete_confirmation, item.name))
                    "forget" -> Text(stringResource(R.string.forget_missing_confirm))
                    else -> FileDetailsContent(item)
                }
            },
            confirmButton = {
                TextButton(
                    {
                        if (type == "info") fileAction = null
                        else
                            scope.launch {
                                try {
                                    if (type == "rename")
                                        LibraryRepository.rename(
                                            this@AppScreen,
                                            item,
                                            renamed,
                                        )
                                    else if (type == "collection") {
                                        withContext(Dispatchers.IO) {
                                            LibraryPreferences.setCollections(this@AppScreen, listOf(item.uri), renamed)
                                        }
                                    } else if (type == "forget") {
                                        LibraryRepository.forgetMissing(this@AppScreen, item)
                                    } else LibraryRepository.delete(this@AppScreen, item)
                                    hidden = LibraryRepository.hidden(this@AppScreen)
                                    libraryRevision++
                                    fileAction = null
                                    message(R.string.action_done)
                                } catch (_: Exception) {
                                    message(R.string.error_storage)
                                }
                            }
                    },
                    enabled = type != "rename" || renamed.isNotBlank(),
                ) {
                    Text(
                        stringResource(if (type == "info") R.string.close else R.string.confirm)
                    )
                }
            },
            dismissButton = {
                if (type != "info")
                    TextButton({ fileAction = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

