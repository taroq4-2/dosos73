package com.os73.dosos73

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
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
    onSettings: () -> Unit,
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
) {
    val palette = LocalPalette.current
    val hasAnalysis = screen.analysis != null
    val canAnalyze = screen.url.isNotBlank() && !screen.busy
    val urlLabel = stringResource(R.string.url)
    Page {
        Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Brand(compact = true)
            Surface(shape = RoundedCornerShape(16.dp), color = palette.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, palette.line)) {
                IconAction(Glyph.SETTINGS, stringResource(R.string.settings), onSettings, Modifier.testTag("settings"))
            }
        }
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(palette.accentSoft, palette.surface, palette.surface)))
            .border(1.dp, palette.line, RoundedCornerShape(24.dp))) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.new_download), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.new_download_hint), style = MaterialTheme.typography.bodyMedium,
                            color = palette.secondary)
                    }
                    if (LocalConfiguration.current.fontScale < 1.6f) TransferIllustration(Modifier.size(74.dp))
                }
                if (!hasAnalysis && !screen.busy) MediaPreference(preferred, onVideo, onAudio)
                OutlinedTextField(
                    value = screen.url,
                    onValueChange = onEdit,
                    modifier = Modifier.fillMaxWidth().testTag("url").semantics { contentDescription = urlLabel },
                    enabled = !screen.busy,
                    placeholder = { Text(stringResource(R.string.url_placeholder), color = palette.muted) },
                    leadingIcon = { Symbol(Glyph.LINK, modifier = Modifier.size(22.dp), color = palette.muted) },
                    trailingIcon = {
                        if (screen.url.isNotEmpty() && !screen.busy)
                            IconAction(Glyph.CLOSE, stringResource(R.string.clear), { onEdit("") })
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (canAnalyze) onAnalyze() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accent, unfocusedBorderColor = palette.line,
                        focusedContainerColor = palette.background, unfocusedContainerColor = palette.background,
                    ),
                )
                if (screen.busy) {
                    ProgressTrack(null)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        screen.stage.label()?.let {
                            Text(stringResource(it), Modifier.weight(1f).testTag("analysis_stage")
                                .semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.bodySmall, color = palette.secondary)
                        } ?: Spacer(Modifier.weight(1f))
                        TextButton(onCancelAnalysis, Modifier.heightIn(min = 48.dp).testTag("cancel_analysis")) {
                            Text(stringResource(R.string.cancel))
                        }
                    }
                } else if (!hasAnalysis) {
                    if (screen.stage == AnalysisStage.CANCELED)
                        Text(stringResource(R.string.analysis_canceled), style = MaterialTheme.typography.bodySmall,
                            color = palette.secondary)
                    if (screen.candidates.isEmpty()) {
                        if (screen.url.isBlank()) GradientButton(stringResource(R.string.home_paste_link), onPaste,
                            Modifier.fillMaxWidth().testTag("paste"), startEnabled, Glyph.CLIPBOARD)
                        else GradientButton(stringResource(R.string.analyze_link), onAnalyze,
                            Modifier.fillMaxWidth().testTag("analyze"), canAnalyze && startEnabled, Glyph.SEARCH)
                    }
                }
                screen.error?.let {
                    Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("analysis_error"),
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    screen.retryAfter?.let { seconds ->
                        val count = seconds.coerceAtMost(86_400).toInt()
                        Text(pluralStringResource(R.plurals.retry_after, count, count),
                            style = MaterialTheme.typography.bodySmall, color = palette.secondary)
                    }
                }
            }
        }
        if (screen.candidates.isNotEmpty() && !screen.busy) CandidateList(screen.candidates, onCandidate)
        if (hasAnalysis && screen.analysis?.direct == true) FileFacts(screen)
        AnalysisOptions(screen, customFolder, onSelect, onFolder, onDefaultFolder, onPreset)
        if (hasAnalysis) {
            GradientButton(stringResource(R.string.start_short), onStart,
                Modifier.fillMaxWidth().testTag("download"), !screen.busy && startEnabled, Glyph.DOWNLOAD)
        }
        GroupTitle(stringResource(R.string.home_workspace))
        BoxWithConstraints {
            val stacked = maxWidth < 310.dp || LocalConfiguration.current.fontScale >= 1.6f
            if (stacked) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkspaceCard(Glyph.DOWNLOAD, R.string.downloads, R.string.home_queue_hint, palette.accent,
                        onDownloads, Modifier.fillMaxWidth().testTag("shortcut_downloads"))
                    WorkspaceCard(Glyph.FOLDER, R.string.nav_library, R.string.home_library_hint, palette.audio,
                        onFiles, Modifier.fillMaxWidth().testTag("shortcut_files"))
                }
            } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                WorkspaceCard(Glyph.DOWNLOAD, R.string.downloads, R.string.home_queue_hint, palette.accent,
                    onDownloads, Modifier.weight(1f).testTag("shortcut_downloads"))
                WorkspaceCard(Glyph.FOLDER, R.string.nav_library, R.string.home_library_hint, palette.audio,
                    onFiles, Modifier.weight(1f).testTag("shortcut_files"))
            }
        }
        SurfaceCard(padding = 8.dp) {
            ListRow(Glyph.LAYERS, stringResource(R.string.row_tools), stringResource(R.string.row_tools_hint),
                onTools, Modifier.testTag("tools"), tint = palette.audio)
            HorizontalDivider(Modifier.padding(start = 60.dp), color = palette.line)
            ListRow(Glyph.LINK, stringResource(R.string.row_supported), stringResource(R.string.row_supported_hint),
                onSupported, Modifier.testTag("supported"))
        }
    }
}

@Composable
private fun MediaPreference(preferred: Kind, onVideo: () -> Unit, onAudio: () -> Unit) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.home_media_preference), style = MaterialTheme.typography.labelMedium,
            color = palette.secondary)
        Row(Modifier.fillMaxWidth().selectableGroup().clip(RoundedCornerShape(16.dp))
            .background(palette.background).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (kind in listOf(Kind.VIDEO, Kind.AUDIO)) {
                val selected = preferred == kind
                val video = kind == Kind.VIDEO
                val color = if (selected) palette.accent else palette.secondary
                Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                    .then(if (selected) Modifier.background(palette.raised) else Modifier)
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

@Composable
private fun WorkspaceCard(icon: Glyph, title: Int, subtitle: Int, tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit, modifier: Modifier) {
    val palette = LocalPalette.current
    Column(modifier.clip(CardShape).background(palette.surface).border(1.dp, palette.line, CardShape)
        .clickable(role = Role.Button, onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, tint, 36.dp)
            Symbol(Glyph.CHEVRON, modifier = Modifier.size(17.dp), color = palette.muted)
        }
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = palette.text)
        Text(stringResource(subtitle), style = MaterialTheme.typography.bodySmall, color = palette.secondary)
    }
}

/** Static transfer mark: layered trays and a downward arrow follow the selected palette. */
@Composable
private fun TransferIllustration(modifier: Modifier) {
    val p = LocalPalette.current
    Canvas(modifier) {
        val unit = size.minDimension / 80f
        fun at(x: Float, y: Float) = Offset(x * unit, y * unit)
        fun tray(y: Float, alpha: Float) {
            val shape = Path().apply {
                moveTo(6*unit,y*unit); lineTo(37*unit,(y-13)*unit); lineTo(74*unit,(y-2)*unit)
                lineTo(43*unit,(y+12)*unit); close()
            }
            drawPath(shape, Brush.linearGradient(listOf(p.audio.copy(alpha=alpha),p.accent.copy(alpha=alpha))))
            drawPath(shape,p.accent.copy(alpha=0.65f),style=Stroke(1.2f*unit))
        }
        tray(64f,0.18f); tray(56f,0.33f); tray(48f,0.55f)
        val stroke = 6f * unit
        drawLine(p.accent,at(40f,10f),at(40f,39f),stroke,StrokeCap.Round)
        drawLine(p.accent,at(29f,29f),at(40f,40f),stroke,StrokeCap.Round)
        drawLine(p.accent,at(40f,40f),at(51f,29f),stroke,StrokeCap.Round)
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
