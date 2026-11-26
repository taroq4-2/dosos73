package com.os73.dosos73

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun Page(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 720.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
internal fun Brand(compact: Boolean = false) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        if (compact)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                BrandMark(Modifier.size(40.dp, 28.dp))
                Wordmark(25)
            }
        else
            Column(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BrandMark(Modifier.size(92.dp, 68.dp))
                Spacer(Modifier.height(7.dp))
                Wordmark(36)
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.app_name),
                    fontSize = 10.sp, lineHeight = 15.sp,
                    color = Neon.Secondary,
                    letterSpacing = 0.3.sp,
                )
            }
    }
}

@Composable
private fun Wordmark(size: Int) {
    // Brand artwork has a fixed visual size; accessible app text elsewhere still scales normally.
    val markSize = (size / androidx.compose.ui.platform.LocalDensity.current.fontScale).sp
    Row(Modifier.clearAndSetSemantics { contentDescription = "dosos73" }) {
        Text("dosos", modifier = Modifier.alignByBaseline(), color = Neon.Text,
            fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
            fontSize = markSize, lineHeight = markSize * 1.2f, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.2).sp)
        Text("73", modifier = Modifier.alignByBaseline(),
            style = TextStyle(brush = Neon.Brand, fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                fontSize = markSize, lineHeight = markSize * 1.2f, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.2).sp))
    }
}

@Composable
internal fun IconAction(
    kind: Glyph,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Neon.Secondary,
) {
    IconButton(onClick, modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = label }) {
        Symbol(kind, color = color)
    }
}

@Composable
internal fun GradientButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Glyph? = null,
) {
    // Primary action: solid interactive teal (reference design), dark text for contrast.
    val palette = LocalPalette.current
    Button(
        onClick,
        modifier.heightIn(min = 54.dp),
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = palette.onAccent,
                disabledContainerColor = palette.raised,
                disabledContentColor = palette.muted,
            ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    ) {
        icon?.let {
            Symbol(it, modifier = Modifier.size(20.dp), color = LocalContentColor.current)
            Spacer(Modifier.width(7.dp))
        }
        Text(label, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(Neon.Radius)
            .background(Neon.Surface)
            .border(1.dp, Neon.Line, Neon.Radius)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
internal fun EmptyState(icon: Glyph, title: Int, body: Int) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(72.dp).background(Neon.Surface, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Symbol(icon, modifier = Modifier.size(30.dp), color = Neon.Cyan)
        }
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(body),
            color = Neon.Secondary,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
internal fun ToolTile(
    title: Int,
    subtitle: Int,
    icon: Glyph,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier
            .heightIn(min = 115.dp)
            .clip(Neon.Radius)
            .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.23f), Neon.Surface)))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.align(Alignment.End)
                .size(38.dp)
                .background(
                    Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.45f))),
                    RoundedCornerShape(12.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Symbol(icon, color = Color.White)
        }
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(subtitle),
            style = MaterialTheme.typography.labelSmall,
            color = Neon.Secondary,
        )
    }
}

@Composable
internal fun ChoiceMenu(label: String, value: String, items: @Composable (() -> Unit) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            { expanded = true },
            Modifier.fillMaxWidth().heightIn(min = 60.dp),
            shape = RoundedCornerShape(14.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Neon.Line),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Neon.Text),
        ) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = Neon.Secondary)
                Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Symbol(Glyph.EXPAND, modifier = Modifier.size(18.dp), color = Neon.Secondary)
        }
        DropdownMenu(expanded, { expanded = false }) { items { expanded = false } }
    }
}

@Composable
internal fun TransferCard(
    state: TransferState,
    onCancel: () -> Unit,
    onOpen: () -> Unit,
    onPause: () -> Unit,
    onRetry: () -> Unit,
    onDetails: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    Panel(Modifier.testTag("transfer")) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(58.dp, 72.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Neon.Purple.copy(alpha = 0.5f), Neon.Raised)
                            )
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Symbol(
                        if (Transfers.currentTask?.choice?.kind == Kind.AUDIO) Glyph.AUDIO
                        else Glyph.VIDEO,
                        modifier = Modifier.size(29.dp),
                        color = Neon.Cyan,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(
                        state.title,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (state.active) {
                        if (state.percent != null || state.phase in setOf(Phase.PAUSED, Phase.WAITING))
                            LinearProgressIndicator(
                                progress = { state.percent ?: 0f },
                                modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                                color = Neon.Cyan,
                                trackColor = Neon.Raised,
                            )
                        else
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                                color = Neon.Cyan,
                                trackColor = Neon.Raised,
                            )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            if (state.bytes > 0)
                                state.total?.let {
                                    stringResource(
                                        R.string.transfer_amount,
                                        bytesLabel(state.bytes, locale),
                                        bytesLabel(it, locale),
                                    )
                                } ?: bytesLabel(state.bytes, locale)
                            else state.detail,
                            color = Neon.Secondary,
                            style = MaterialTheme.typography.labelSmall,
                        )
                        state.bytesPerSecond
                            ?.takeIf { it > 0 && state.phase !in setOf(Phase.PAUSED, Phase.WAITING) }
                            ?.let {
                                Text(
                                    stringResource(R.string.speed_value, bytesLabel(it, locale)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Neon.Secondary,
                                )
                            }
                    }
                }
                if (
                    state.phase in setOf(Phase.PAUSED, Phase.WAITING) ||
                        (state.phase == Phase.DOWNLOADING && Transfers.currentTask?.localSource == null)
                )
                    IconAction(
                        if (state.phase in setOf(Phase.PAUSED, Phase.WAITING)) Glyph.PLAY else Glyph.PAUSE,
                        stringResource(
                            if (state.phase in setOf(Phase.PAUSED, Phase.WAITING)) R.string.resume else R.string.pause
                        ),
                        onPause,
                    )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                stringResource(phaseText(state.phase)),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = if (state.phase == Phase.COMPLETE) Color(0xFF25D6A2) else Neon.Secondary,
            )
            Row {
                IconAction(Glyph.INFO, stringResource(R.string.details), onDetails)
                if (state.active) IconAction(Glyph.CLOSE, stringResource(R.string.cancel), onCancel)
                if (state.phase == Phase.COMPLETE)
                    TextButton(onOpen) { Text(stringResource(R.string.open)) }
                if (state.phase in setOf(Phase.FAILED, Phase.CANCELLED))
                    TextButton(onRetry) { Text(stringResource(R.string.retry)) }
            }
        }
        state.error?.let {
            Text(
                stringResource(it),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
internal fun NeonChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = modifier,
        leadingIcon = leadingIcon,
        shape = RoundedCornerShape(28.dp),
        border = null,
        colors =
            FilterChipDefaults.filterChipColors(
                containerColor = Neon.Surface,
                selectedContainerColor = Neon.Cyan,
                labelColor = Neon.Secondary,
                selectedLabelColor = LocalPalette.current.onAccent,
                iconColor = Neon.Secondary,
                selectedLeadingIconColor = LocalPalette.current.onAccent,
            ),
    )
}

internal val LocalReviewFolder = staticCompositionLocalOf<android.net.Uri?> { null }

@Composable
internal fun AnalysisOptions(screen: ScreenState, customFolder: Boolean, onSelect: (Choice) -> Unit,
    onFolder: () -> Unit, onDefaultFolder: () -> Unit,
    onPreset: (Choice, String?) -> Unit = { _, _ -> }) {
    val locale = LocalConfiguration.current.locales[0]
    screen.analysis?.let { analysis ->
        Panel {
            Text(
                analysis.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Kind.VIDEO, Kind.AUDIO, Kind.FILE)
                    .filter { kind -> analysis.choices.any { it.kind == kind } }
                    .forEach { kind ->
                        NeonChip(
                            selected = screen.selected?.kind == kind,
                            onClick = {
                                analysis.choices.firstOrNull { it.kind == kind }?.let(onSelect)
                            },
                            label = {
                                Text(
                                    stringResource(
                                        when (kind) {
                                            Kind.VIDEO -> R.string.video
                                            Kind.AUDIO -> R.string.audio
                                            else -> R.string.file
                                        }
                                    )
                                )
                            },
                        )
                    }
            }
            ChoiceMenu(
                stringResource(R.string.quality),
                screen.selected
                    ?.quality
                    ?.let { if (it == "Original") stringResource(R.string.original) else it }
                    .orEmpty(),
            ) { close ->
                qualityChoices(analysis.choices, screen.selected)
                    .forEach { choice ->
                        DropdownMenuItem(
                            {
                                Text(
                                    if (choice.quality == "Original")
                                        stringResource(R.string.original)
                                    else choice.quality
                                )
                            },
                            {
                                onSelect(choice)
                                close()
                            },
                        )
                    }
            }
            ChoiceMenu(
                stringResource(R.string.format),
                screen.selected?.extension?.uppercase().orEmpty(),
            ) { close ->
                analysis.choices
                    .filter {
                        it.kind == screen.selected?.kind &&
                            it.quality == screen.selected.quality
                    }
                    .forEach { choice ->
                        DropdownMenuItem(
                            { Text(choice.extension.uppercase()) },
                            {
                                onSelect(choice)
                                close()
                            },
                        )
                    }
            }
            Text(
                stringResource(
                    R.string.file_size_value,
                    (screen.selected?.estimatedBytes ?: analysis.sizeBytes)?.let {
                        bytesLabel(it, locale)
                    } ?: stringResource(R.string.unknown_size),
                ),
                color = Neon.Secondary,
                style = MaterialTheme.typography.bodySmall,
            )
            screen.selected?.takeIf { it.kind != Kind.FILE && it.extension in setOf("mp3","mp4","webm","m4a","opus","ogg","wav","mkv") }?.let { selected ->
                ClipControls(selected, analysis.subtitles, onSelect)
            }
            analysis.expectedSha256?.let { Text(stringResource(R.string.source_digest, it), style = MaterialTheme.typography.bodySmall) }
            LocalReviewFolder.current?.let { Text(stringResource(R.string.rule_target, FilingRules.display(it))) }
            SpaceEstimate(analysis, screen.selected, customFolder)
            TextButton(onFolder) {
                Symbol(Glyph.FOLDER)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(
                        if (customFolder) R.string.custom_folder else R.string.default_folder
                    )
                )
            }
            if (customFolder)
                TextButton(onDefaultFolder) { Text(stringResource(R.string.default_folder)) }
        }
        PresetControls(analysis, screen.selected, onPreset)
    }
}
