package com.os73.dosos73

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun HomeScreen(
    screen: ScreenState,
    customFolder: Boolean,
    onEdit: (String) -> Unit,
    onSelect: (Choice) -> Unit,
    onAnalyze: () -> Unit,
    onCancelAnalysis: () -> Unit,
    onPaste: () -> Unit,
    onFiles: () -> Unit,
    onAudio: () -> Unit,
    onFolder: () -> Unit,
    onDefaultFolder: () -> Unit,
    onStart: () -> Unit,
    onOffline: () -> Unit,
    onPreset: (Choice, String?) -> Unit,
    startEnabled: Boolean,
    onCandidate: (LinkCandidate) -> Unit = {},
    preferred: Kind = Kind.VIDEO,
    onVideo: () -> Unit = {},
    onDownloads: () -> Unit = {},
    onSupported: () -> Unit = {},
    onTools: () -> Unit = onOffline,
    currentTransfer: TransferState? = null,
    latestFile: SavedFile? = null,
    onToggleTransfer: (() -> Unit)? = null,
    onOpenLatestFile: ((SavedFile) -> Unit)? = null,
    pinnedPreset: @Composable () -> Unit = {},
) {
    val config = LocalConfiguration.current
    val compactHeight = config.screenHeightDp < 440
    val wide = config.screenWidthDp >= 600 && config.fontScale < 1.6f
    val hasAnalysis = screen.analysis != null
    val showLinkAction = !hasAnalysis && !screen.busy && screen.candidates.isEmpty()
    val canAnalyze = showLinkAction && startEnabled && screen.url.isNotBlank()
    val linkField: @Composable (Modifier) -> Unit = { modifier ->
        HomeLinkField(screen, onEdit, onAnalyze, canAnalyze, modifier)
    }
    val linkAction: @Composable (Modifier) -> Unit = { modifier ->
        if (screen.url.isBlank())
            GradientButton(stringResource(R.string.home_paste_analyze), onPaste,
                modifier.testTag("paste"), startEnabled, Glyph.CLIPBOARD)
        else
            GradientButton(stringResource(R.string.analyze_link), onAnalyze,
                modifier.testTag("analyze"), canAnalyze, Glyph.SEARCH)
    }

    Page {
        if (compactHeight && wide) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                HomeTitle(Modifier.weight(1f))
                Brand(compact = true)
            }
        } else {
            if (!compactHeight) Brand(compact = true)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                HomeTitle()
                if (!compactHeight) {
                    Text(
                        stringResource(R.string.new_download_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Neon.Secondary,
                    )
                }
            }
        }
        SurfaceCard(padding = if (compactHeight) 12.dp else 16.dp) {
            if (compactHeight && wide && showLinkAction) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    linkField(Modifier.weight(1f))
                    linkAction(Modifier)
                }
            } else {
                linkField(Modifier.fillMaxWidth())
                if (compactHeight && showLinkAction) linkAction(Modifier.fillMaxWidth())
            }

            if (!hasAnalysis && !screen.busy) MediaPreference(preferred, onVideo, onAudio)
            if (screen.busy) {
                ProgressTrack(null)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    screen.stage.label()?.let {
                        Text(stringResource(it), Modifier.weight(1f).testTag("analysis_stage")
                            .semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodySmall, color = Neon.Secondary)
                    } ?: Spacer(Modifier.weight(1f))
                    TextButton(onCancelAnalysis, Modifier.heightIn(min = 48.dp).testTag("cancel_analysis")) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            } else if (!hasAnalysis && screen.stage == AnalysisStage.CANCELED) {
                Text(stringResource(R.string.analysis_canceled), style = MaterialTheme.typography.bodySmall,
                    color = Neon.Secondary)
            }
            if (!compactHeight && showLinkAction) linkAction(Modifier.fillMaxWidth())

            screen.error?.let {
                Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("analysis_error"),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                screen.retryAfter?.let { seconds ->
                    val count = seconds.coerceAtMost(86_400).toInt()
                    Text(pluralStringResource(R.plurals.retry_after, count, count),
                        style = MaterialTheme.typography.bodySmall, color = Neon.Secondary)
                }
            }
        }
        pinnedPreset()
        if (screen.candidates.isNotEmpty() && !screen.busy) CandidateList(screen.candidates, onCandidate)
        if (hasAnalysis && screen.analysis?.direct == true) FileFacts(screen)
        AnalysisOptions(screen, customFolder, onSelect, onFolder, onDefaultFolder, onPreset)
        if (hasAnalysis) {
            screen.selected?.let { ReviewSummary(it, screen.analysis?.sizeBytes, customFolder) }
            GradientButton(stringResource(R.string.start_short), onStart,
                Modifier.fillMaxWidth().testTag("download"), !screen.busy && startEnabled && screen.selected != null,
                Glyph.DOWNLOAD)
        }

        GroupTitle(stringResource(R.string.home_workspace))
        val current = currentTransfer?.takeIf { it.active }
        val locale = config.locales[0]
        val transferStatus = current?.let { state ->
            listOfNotNull(
                stringResource(phaseText(state.phase)),
                state.percent?.let { percentLabel(it, locale) },
                state.title.takeIf { it.isNotBlank() }?.let(::breakableName),
            ).joinToString(" · ")
        }
        val canToggle = current?.phase == Phase.DOWNLOADING || current?.phase == Phase.PAUSED
        val transferAction: (@Composable () -> Unit)? = if (canToggle && onToggleTransfer != null) {
            {
                val resumable = current?.phase == Phase.PAUSED
                IconAction(if (resumable) Glyph.PLAY else Glyph.PAUSE,
                    stringResource(if (resumable) R.string.resume else R.string.pause),
                    onToggleTransfer, Modifier.testTag("home_transfer_toggle"), color = Neon.Cyan)
            }
        } else null
        val latestFileAction: (@Composable () -> Unit)? = if (latestFile != null && onOpenLatestFile != null) {
            {
                IconAction(
                    Glyph.FILE,
                    stringResource(R.string.open),
                    { onOpenLatestFile(latestFile) },
                    Modifier.testTag("home_open_latest"),
                    color = Neon.Cyan,
                )
            }
        } else null
        BoxWithConstraints {
            val primary = listOf(
                WorkspaceLink(Glyph.DOWNLOAD, R.string.downloads, transferStatus ?: stringResource(R.string.home_queue_hint),
                    "shortcut_downloads", onDownloads, transferAction),
                WorkspaceLink(Glyph.FOLDER, R.string.nav_library,
                    latestFile?.name?.let(::breakableName) ?: stringResource(R.string.home_library_hint),
                    "shortcut_files", onFiles, latestFileAction),
            )
            val secondary = listOf(
                WorkspaceLink(Glyph.LAYERS, R.string.row_tools, stringResource(R.string.row_tools_hint), "tools", onTools),
                WorkspaceLink(Glyph.LINK, R.string.row_supported, stringResource(R.string.row_supported_hint),
                    "supported", onSupported),
            )
            if (maxWidth >= 560.dp && config.fontScale < 1.6f) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    WorkspaceGroup(Modifier.weight(1f), primary)
                    WorkspaceGroup(Modifier.weight(1f), secondary)
                }
            } else {
                WorkspaceGroup(Modifier.fillMaxWidth(), primary + secondary)
            }
        }
    }
}

@Composable
private fun HomeTitle(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.new_download),
        modifier = modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun HomeLinkField(
    screen: ScreenState,
    onEdit: (String) -> Unit,
    onAnalyze: () -> Unit,
    canAnalyze: Boolean,
    modifier: Modifier,
) {
    val palette = LocalPalette.current
    val urlLabel = stringResource(R.string.url)
    OutlinedTextField(
        value = screen.url,
        onValueChange = onEdit,
        modifier = modifier.testTag("url").semantics { contentDescription = urlLabel },
        enabled = !screen.busy,
        placeholder = { Text(stringResource(R.string.url_placeholder), color = palette.muted) },
        leadingIcon = { Symbol(Glyph.LINK, modifier = Modifier.size(22.dp), color = palette.muted) },
        trailingIcon = {
            if (screen.url.isNotEmpty() && !screen.busy)
                IconAction(Glyph.CLOSE, stringResource(R.string.clear), { onEdit("") })
        },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { if (canAnalyze) onAnalyze() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.muted,
            focusedContainerColor = palette.surface,
            unfocusedContainerColor = palette.surface,
        ),
    )
}

@Composable
private fun ReviewSummary(choice: Choice, sourceBytes: Long?, customFolder: Boolean) {
    val locale = LocalConfiguration.current.locales[0]
    val quality = if (choice.quality == "Original") stringResource(R.string.original) else choice.quality
    val actualBytes = when {
        choice.clip != null -> null
        choice.kind == Kind.FILE -> choice.estimatedBytes ?: sourceBytes
        else -> choice.estimatedBytes
    }
    val size = actualBytes?.let { bytesLabel(it, locale) } ?: stringResource(R.string.unknown_size)
    val folder = LocalReviewFolder.current?.let(FilingRules::display)?.takeIf { it.isNotBlank() }
        ?: stringResource(if (customFolder) R.string.custom_folder else R.string.default_folder)
    Column(Modifier.testTag("home_review_summary"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            listOf(choice.extension.uppercase(), quality, stringResource(R.string.file_size_value, size)).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = Neon.Text,
        )
        Text(
            stringResource(R.string.rule_target, folder),
            style = MaterialTheme.typography.bodySmall,
            color = Neon.Secondary,
        )
    }
}

@Composable
private fun MediaPreference(preferred: Kind, onVideo: () -> Unit, onAudio: () -> Unit) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.home_media_preference), style = MaterialTheme.typography.labelMedium,
            color = palette.secondary)
        Row(Modifier.fillMaxWidth().selectableGroup().clip(RoundedCornerShape(12.dp))
            .background(palette.background).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (kind in listOf(Kind.VIDEO, Kind.AUDIO)) {
                val selected = preferred == kind
                val video = kind == Kind.VIDEO
                val color = if (selected) palette.accent else palette.secondary
                Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(9.dp))
                    .then(if (selected) Modifier.background(palette.accentSoft) else Modifier)
                    .selectable(selected, role = Role.RadioButton, onClick = if (video) onVideo else onAudio)
                    .testTag(if (video) "shortcut_video" else "shortcut_audio").padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Symbol(if (video) Glyph.VIDEO else Glyph.AUDIO, modifier = Modifier.size(18.dp), color = color)
                    Spacer(Modifier.width(7.dp))
                    Text(stringResource(if (video) R.string.video else R.string.audio),
                        color = color, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

private data class WorkspaceLink(
    val icon: Glyph,
    @StringRes val title: Int,
    val subtitle: String,
    val tag: String,
    val onClick: () -> Unit,
    val trailing: (@Composable () -> Unit)? = null,
)

@Composable
private fun WorkspaceGroup(modifier: Modifier, links: List<WorkspaceLink>) {
    val palette = LocalPalette.current
    Surface(
        modifier = modifier,
        shape = CardShape,
        color = palette.surface,
        border = BorderStroke(1.dp, palette.line),
    ) {
        Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            links.forEachIndexed { index, link ->
                if (index > 0) HorizontalDivider(Modifier.padding(start = 48.dp, end = 8.dp), color = palette.line)
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp).clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = link.onClick).testTag(link.tag)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Symbol(link.icon, modifier = Modifier.size(22.dp), color = palette.secondary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(link.title), style = MaterialTheme.typography.titleSmall, color = palette.text)
                        Text(link.subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = palette.secondary)
                    }
                    if (link.trailing != null) link.trailing()
                    else Symbol(Glyph.CHEVRON, modifier = Modifier.size(16.dp), color = palette.muted)
                }
            }
        }
    }
}

@Composable
private fun CandidateList(candidates: List<LinkCandidate>, onCandidate: (LinkCandidate) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    SurfaceCard {
        Text(stringResource(R.string.candidates_title), style = MaterialTheme.typography.titleMedium)
        candidates.take(30).forEach { candidate ->
            val extension = candidate.name.substringAfterLast('.', "").lowercase()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { onCandidate(candidate) }.padding(6.dp).testTag("candidate"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CategoryBadge(FileTypes.category(extension), extension, 38.dp)
                Text(candidate.name, Modifier.weight(1f), maxLines = 2,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr))
                candidate.sizeBytes?.let {
                    Text(bytesLabel(it, locale), style = MaterialTheme.typography.labelSmall, color = Neon.Secondary)
                }
            }
        }
    }
}

@Composable
private fun FileFacts(screen: ScreenState) {
    val analysis = screen.analysis ?: return
    val host = remember(analysis.url) { runCatching { java.net.URI(analysis.url).host }.getOrNull().orEmpty() }
    val extension = screen.selected?.extension.orEmpty()
    SurfaceCard(Modifier.testTag("file_facts")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CategoryBadge(screen.category ?: FileTypes.category(extension), extension)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.link_source, host), style = MaterialTheme.typography.labelSmall,
                    color = Neon.Secondary)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Symbol(if (screen.verified == true) Glyph.SHIELD else Glyph.INFO, modifier = Modifier.size(18.dp),
                color = if (screen.verified == true) LocalPalette.current.success else Neon.Muted)
            Text(if (screen.verified == true) stringResource(R.string.link_verified, extension.uppercase())
                else stringResource(R.string.link_unverified),
                style = MaterialTheme.typography.labelSmall, color = Neon.Secondary)
        }
        if (screen.category == FileCategory.APP)
            Text(stringResource(R.string.apk_notice), Modifier.testTag("apk_notice"),
                style = MaterialTheme.typography.labelSmall, color = Neon.Secondary)
    }
}
