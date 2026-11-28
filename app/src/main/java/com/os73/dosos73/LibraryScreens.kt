package com.os73.dosos73

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ScreenHeader(
    title: String,
    glyph: Glyph,
    onSearch: () -> Unit,
    menu: (@Composable (close: () -> Unit) -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier.widthIn(max = 864.dp).fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
                .heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Symbol(glyph, modifier = Modifier.size(22.dp), color = Neon.Cyan)
            Text(
                title,
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
            Row {
                IconAction(Glyph.SEARCH, stringResource(R.string.search), onSearch)
                if (menu != null) Box {
                    IconAction(Glyph.DOTS, stringResource(R.string.more), { open = true })
                    DropdownMenu(open, { open = false }) { menu { open = false } }
                }
            }
        }
    }
}

@Composable
internal fun SavedFileRow(
    item: SavedFile,
    onAction: (SavedFile, String) -> Unit,
    history: Boolean = false,
    refreshToken: Int = 0,
    selected: Boolean? = null,
    onSelected: (() -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateFormat.getDateInstance(DateFormat.SHORT, locale) }
    var bitmap by remember(item.uri, item.date) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var availability by remember(item.uri) { mutableStateOf<FileAvailability?>(null) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(item.uri, item.date, refreshToken, lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            try {
                val access = FileAccess.inspect(context, android.net.Uri.parse(item.uri))
                val image = if (access == FileAvailability.AVAILABLE) {
                    LibraryRepository.thumbnail(context, item)
                } else null
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                    androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                        availability = access
                        bitmap = image
                    }
                }
                kotlinx.coroutines.awaitCancellation()
            } finally {
                bitmap = null
            }
        }
    }
    fun previewAction() = when (availability) {
        FileAvailability.MISSING -> "missing"
        FileAvailability.PERMISSION_REQUIRED -> "permission"
        FileAvailability.UNAVAILABLE -> "unavailable"
        else -> "open"
    }
    val metadata = listOfNotNull(
        item.extension.takeIf(String::isNotEmpty),
        bytesLabel(item.bytes, locale),
        dateFormat.format(Date(item.date)),
    ).joinToString("  •  ")
    val accessMessage = when (availability) {
        FileAvailability.MISSING -> R.string.file_missing
        FileAvailability.PERMISSION_REQUIRED -> R.string.file_permission_required
        FileAvailability.UNAVAILABLE -> R.string.file_storage_unavailable
        else -> null
    }

    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(10.dp))
            .then(if (selected != null && onSelected != null) {
                Modifier.toggleable(selected, role = Role.Checkbox, onValueChange = { onSelected() })
            } else Modifier.clickable { onAction(item, previewAction()) })
            .padding(start = 2.dp, top = 12.dp, bottom = 12.dp)
            .testTag("file_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Neon.Raised),
            contentAlignment = Alignment.Center,
        ) {
            val preview = bitmap
            if (preview == null) {
                Symbol(
                    DownloadBoard.categoryOf(item).glyph(),
                    modifier = Modifier.size(23.dp),
                    color = Neon.Secondary,
                )
            } else {
                Image(preview.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                breakableName(item.name),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.ContentOrLtr),
            )
            Text(metadata, style = MaterialTheme.typography.bodySmall, color = Neon.Secondary)
            accessMessage?.let {
                Text(stringResource(it), color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (selected != null) Checkbox(checked = selected, onCheckedChange = null)
        else Box {
            IconAction(Glyph.DOTS, stringResource(R.string.file_actions), { menu = true })
            DropdownMenu(menu, { menu = false }) {
                listOf(
                    "open" to R.string.preview,
                    "external" to R.string.open_external,
                    "collection" to R.string.collection_action,
                    "share" to R.string.share,
                    "info" to R.string.details,
                ).forEach { (key, label) ->
                    DropdownMenuItem(
                        { Text(stringResource(label)) },
                        {
                            menu = false
                            onAction(item, if (key == "open") previewAction() else key)
                        },
                        enabled = availability == FileAvailability.AVAILABLE || key in setOf("open", "info", "collection"),
                    )
                }
                if (item.kind == Kind.VIDEO)
                    DropdownMenuItem({ Text(stringResource(R.string.offline_convert)) }, {
                        menu = false
                        onAction(item, "extract_mp3")
                    }, enabled = availability == FileAvailability.AVAILABLE)
                if (history)
                    DropdownMenuItem(
                        { Text(stringResource(R.string.remove_history)) },
                        {
                            menu = false
                            onAction(item, "hide")
                        },
                    )
                else {
                    DropdownMenuItem(
                        { Text(stringResource(R.string.rename)) },
                        {
                            menu = false
                            onAction(item, "rename")
                        },
                        enabled = availability == FileAvailability.AVAILABLE,
                    )
                    DropdownMenuItem(
                        {
                            Text(
                                stringResource(R.string.delete_file),
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        {
                            menu = false
                            onAction(item, "delete")
                        },
                        enabled = availability == FileAvailability.AVAILABLE,
                    )
                }
                if (availability == FileAvailability.MISSING) {
                    DropdownMenuItem({ Text(stringResource(R.string.forget_missing)) }, {
                        menu = false
                        onAction(item, "forget")
                    })
                }
            }
        }
    }
}

@Composable
internal fun FileLibraryScreen(
    files: List<SavedFile>,
    query: String,
    onAction: (SavedFile, String) -> Unit,
    onRefresh: () -> Unit,
    libraryRevision: Int,
    onClearQuery: () -> Unit = {},
    onBulkShare: (List<SavedFile>) -> Unit = {},
    onBulkCollection: (List<SavedFile>) -> Unit = {},
) {
    var accessGeneration by remember { mutableIntStateOf(0) }
    var category by rememberSaveable { mutableIntStateOf(0) }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var ascending by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    var selectedCollection by rememberSaveable { mutableStateOf("") }
    var largeOnly by rememberSaveable { mutableStateOf(false) }
    val storedMemberships by produceState<Map<String, String>?>(null, files, libraryRevision) {
        value = withContext(Dispatchers.IO) { LibraryPreferences.collections(context) }
    }
    val memberships = storedMemberships.orEmpty()
    val scope = rememberCoroutineScope()
    val presetStore = remember(context) { LibraryFilterPresets(context) }
    var presets by remember { mutableStateOf<List<LibraryFilterPreset>>(emptyList()) }
    var presetReady by remember { mutableStateOf(false) }
    var presetName by rememberSaveable { mutableStateOf("") }
    var savingFilter by rememberSaveable { mutableStateOf(false) }
    var filterMenu by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Int?>(null) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selectedUris by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val selection = remember(selectedUris, files) { files.filter { it.uri in selectedUris } }
    fun finishSelection() {
        selecting = false
        selectedUris = arrayListOf()
    }
    BackHandler(selecting) { finishSelection() }
    LaunchedEffect(presetStore) {
        val result = withContext(Dispatchers.IO) { runCatching { presetStore.read() } }
        result.onSuccess { presets = it; presetReady = true }
            .onFailure { status = R.string.error_storage }
    }
    fun updatePresets(next: List<LibraryFilterPreset>) {
        presetReady = false
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { presetStore.save(next) } }
            result.onSuccess { presets = next; savingFilter = false; status = null }
                .onFailure { status = R.string.error_storage }
            presetReady = true
        }
    }
    fun resetFilters() {
        category = 0
        sort = 0
        ascending = false
        selectedCollection = ""
        largeOnly = false
        onClearQuery()
    }
    val collections = remember(memberships, files) {
        files.mapNotNull { memberships[it.uri] }.distinct().sorted()
    }
    LaunchedEffect(collections, storedMemberships != null) {
        if (storedMemberships != null && selectedCollection.isNotEmpty() && selectedCollection !in collections) selectedCollection = ""
    }
    val filtered =
        remember(files, query, category, sort, ascending, selectedCollection, largeOnly, memberships) {
            val rows =
                files.filter {
                    (category == 0 || DownloadBoard.categoryOf(it) == libraryCategories[category].first) &&
                        (it.name.contains(query, true) || it.mime.contains(query, true) ||
                            memberships[it.uri]?.contains(query, true) == true) &&
                        (!largeOnly || it.bytes >= 100L * 1024 * 1024) &&
                        (selectedCollection.isEmpty() ||
                            memberships[it.uri] == selectedCollection)
                }
            val comparator =
                when (sort) {
                    1 -> compareBy<SavedFile> { it.name.lowercase() }
                    2 -> compareBy { it.bytes }
                    else -> compareBy { it.date }
                }
            rows.sortedWith(if (ascending) comparator else comparator.reversed())
        }
    val counts = remember(files) { files.groupingBy { DownloadBoard.categoryOf(it) }.eachCount() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 864.dp).fillMaxSize().testTag("files_list"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
        ) {
            item(key = "library-filters") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    status?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                    if (selecting) {
                        Text(stringResource(R.string.library_selected_count, selection.size),
                            style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            TextButton({ onBulkCollection(selection) }, enabled = selection.isNotEmpty()) {
                                Text(stringResource(R.string.collection_action))
                            }
                            TextButton({ onBulkShare(selection) }, enabled = selection.isNotEmpty()) {
                                Text(stringResource(R.string.share))
                            }
                            TextButton(::finishSelection) { Text(stringResource(R.string.cancel)) }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        libraryCategories.forEachIndexed { index, (value, label) ->
                            if (index != 0 && (counts[value] ?: 0) == 0 && category != index) {
                                return@forEachIndexed
                            }
                            LibraryFilterChip(
                                stringResource(label),
                                selected = category == index,
                                onClick = { category = index },
                                modifier = Modifier.testTag("library_category_$index"),
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LibrarySortMenu(sort, { sort = it }, Modifier.weight(1f))
                        IconAction(
                            Glyph.SORT,
                            stringResource(if (ascending) R.string.ascending else R.string.descending),
                            { ascending = !ascending },
                        )
                        IconAction(Glyph.RETRY, stringResource(R.string.refresh), {
                            accessGeneration++
                            onRefresh()
                        })
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LibraryFilterChip(
                            stringResource(R.string.large_files),
                            selected = largeOnly,
                            onClick = { largeOnly = !largeOnly },
                        )
                        if (collections.isNotEmpty()) {
                            LibraryFilterChip(
                                stringResource(R.string.all_collections),
                                selected = selectedCollection.isEmpty(),
                                onClick = { selectedCollection = "" },
                            )
                            collections.forEach { group ->
                                LibraryFilterChip(group, selectedCollection == group, { selectedCollection = group })
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        Box {
                            TextButton({ filterMenu = true }, enabled = presetReady,
                                modifier = Modifier.testTag("library_filter_presets")) {
                                Text(stringResource(R.string.library_saved_filters))
                            }
                            DropdownMenu(filterMenu, { filterMenu = false }) {
                                presets.forEach { preset ->
                                    DropdownMenuItem(
                                        text = { Text(preset.name) },
                                        onClick = {
                                            category = preset.category
                                            sort = preset.sort
                                            ascending = preset.ascending
                                            selectedCollection = preset.collection.takeIf { it in collections }.orEmpty()
                                            largeOnly = preset.largeOnly
                                            onClearQuery()
                                            filterMenu = false
                                        },
                                        trailingIcon = {
                                            IconAction(Glyph.TRASH, stringResource(R.string.preset_delete), {
                                                updatePresets(presets.filterNot { it.name == preset.name })
                                                filterMenu = false
                                            })
                                        },
                                    )
                                }
                                DropdownMenuItem({ Text(stringResource(R.string.library_save_filter)) }, {
                                    filterMenu = false
                                    presetName = ""
                                    savingFilter = true
                                })
                            }
                        }
                        if (!selecting && files.isNotEmpty())
                            TextButton({ selecting = true }, Modifier.testTag("library_select")) {
                                Text(stringResource(R.string.library_select))
                            }
                    }
                    HorizontalDivider(Modifier.padding(top = 4.dp), color = Neon.Line)
                }
            }
            if (filtered.isEmpty()) {
                item(key = "library-empty") {
                    if (files.isEmpty() && query.isBlank()) {
                        EmptyState(Glyph.FOLDER, R.string.no_files, R.string.files_empty_body)
                    } else {
                        EmptyState(Glyph.SEARCH,
                            if (query.isNotBlank()) R.string.no_search_results else R.string.library_no_filtered_files,
                            R.string.library_filter_hint)
                        TextButton(::resetFilters, Modifier.fillMaxWidth().testTag("library_clear_filters")) {
                            Text(stringResource(R.string.library_clear_filters))
                        }
                    }
                }
            } else {
                items(filtered, key = { it.uri }) { file ->
                    SavedFileRow(file, onAction, refreshToken = accessGeneration,
                        selected = if (selecting) file.uri in selectedUris else null,
                        onSelected = {
                            selectedUris = ArrayList(when {
                                file.uri in selectedUris -> selectedUris - file.uri
                                selectedUris.size < 20 -> selectedUris + file.uri
                                else -> selectedUris.also { status = R.string.library_selection_limit }
                            })
                        })
                    HorizontalDivider(Modifier.padding(start = 62.dp), color = Neon.Line)
                }
            }
        }
    }
    if (savingFilter) {
        val label = presetName.trim()
        val existing = presets.any { it.name.equals(label, ignoreCase = true) }
        AlertDialog(
            onDismissRequest = { if (presetReady) savingFilter = false },
            title = { Text(stringResource(R.string.library_save_filter)) },
            text = {
                Column {
                    OutlinedTextField(presetName, { if (it.length <= LibraryFilterPresets.MAX_NAME) presetName = it },
                        singleLine = true, label = { Text(stringResource(R.string.preset_name)) },
                        modifier = Modifier.testTag("library_filter_name"))
                    if (!existing && presets.size >= LibraryFilterPresets.MAX_PRESETS)
                        Text(stringResource(R.string.library_saved_filter_limit))
                    status?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton({
                    val row = LibraryFilterPreset(label, category, sort, ascending, selectedCollection, largeOnly)
                    updatePresets(presets.filterNot { it.name.equals(label, ignoreCase = true) } + row)
                }, enabled = presetReady && label.isNotBlank() && (existing || presets.size < LibraryFilterPresets.MAX_PRESETS)) {
                    Text(stringResource(R.string.confirm))
                }
            },
            dismissButton = { TextButton({ savingFilter = false }, enabled = presetReady) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun LibraryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilterChip(
        selected,
        onClick,
        label = { Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        modifier = modifier.widthIn(max = 230.dp).heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = LocalPalette.current.accentSoft,
            selectedLabelColor = Neon.Cyan,
            labelColor = Neon.Secondary,
        ),
    )
}

@Composable
private fun LibrarySortMenu(sort: Int, onSort: (Int) -> Unit, modifier: Modifier = Modifier) {
    val choices = listOf(R.string.recent, R.string.filename, R.string.file_size)
    val label = stringResource(R.string.sort_by)
    val selected = stringResource(choices[sort])
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.heightIn(min = 48.dp)
                .semantics { contentDescription = "$label: $selected" },
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = Neon.Text),
            contentPadding = PaddingValues(horizontal = 6.dp),
        ) {
            Text(selected, Modifier.padding(end = 6.dp), maxLines = 2,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            Symbol(Glyph.EXPAND, modifier = Modifier.size(16.dp), color = Neon.Secondary)
        }
        DropdownMenu(expanded, { expanded = false }) {
            choices.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option)) },
                    onClick = {
                        onSort(index)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** Library filters (index 0 = all files). Order follows the most common downloads. */
internal val libraryCategories: List<Pair<FileCategory, Int>> = listOf(
    FileCategory.OTHER to R.string.all_files,
    FileCategory.VIDEO to R.string.video,
    FileCategory.AUDIO to R.string.audio,
    FileCategory.APP to R.string.category_apps,
    FileCategory.DOCUMENT to R.string.category_documents,
    FileCategory.IMAGE to R.string.category_images,
    FileCategory.ARCHIVE to R.string.category_archives,
    FileCategory.PROGRAM to R.string.category_programs,
    FileCategory.OTHER to R.string.category_other,
)

internal fun accessMessage(access: FileAvailability): Int = when (access) {
    FileAvailability.MISSING -> R.string.file_missing
    FileAvailability.PERMISSION_REQUIRED -> R.string.file_permission_required
    FileAvailability.UNAVAILABLE -> R.string.file_storage_unavailable
    FileAvailability.AVAILABLE -> R.string.error_open
}
