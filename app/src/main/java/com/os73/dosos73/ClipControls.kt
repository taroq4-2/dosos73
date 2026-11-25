package com.os73.dosos73

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource

@Composable
internal fun ClipControls(choice: Choice, subtitles: List<String>, select: (Choice) -> Unit,
    local: Boolean = false, durationMs: Long = 0) {
    var editing by rememberSaveable(choice.id) { mutableStateOf(false) }
    TextButton({ editing = true }) {
        Text(stringResource(R.string.clip_action) + (choice.clip?.let { "  ${durationLabel(it.start)} – ${durationLabel(it.end)}" } ?: ""))
    }
    if (choice.kind == Kind.VIDEO && subtitles.isNotEmpty())
        ChoiceMenu(stringResource(R.string.sub_track), choice.subtitle ?: stringResource(R.string.sub_none)) { close ->
            DropdownMenuItem({ Text(stringResource(R.string.sub_none)) }, { select(choice.copy(subtitle = null)); close() })
            subtitles.forEach { lang -> DropdownMenuItem({ Text(lang) }, { select(choice.copy(subtitle = lang)); close() }) }
        }
    if (editing) {
        var from by rememberSaveable { mutableStateOf(choice.clip?.start?.let(::durationLabel) ?: "0:00") }
        var to by rememberSaveable { mutableStateOf(choice.clip?.end?.let(::durationLabel) ?: "") }
        val a = ClipRange.seconds(from)
        val b = ClipRange.seconds(to)
        val range = if (a != null && b != null && b > a && (durationMs <= 0 || b * 1000 <= durationMs)) ClipRange(a,b) else null
        AlertDialog(onDismissRequest = { editing = false }, title = { Text(stringResource(R.string.clip_action)) },
            text = { Column {
                Text(stringResource(R.string.clip_hint))
                if (!local) Text(stringResource(R.string.clip_network))
                OutlinedTextField(from, { from = it.take(16) }, singleLine = true, label = { Text(stringResource(R.string.clip_from)) })
                OutlinedTextField(to, { to = it.take(16) }, singleLine = true, label = { Text(stringResource(R.string.clip_to)) })
                if (to.isNotEmpty() && range == null) Text(stringResource(R.string.clip_range_error))
                TextButton({ select(choice.copy(clip = null)); editing = false }) { Text(stringResource(R.string.clip_clear)) }
            } }, confirmButton = { TextButton({ range?.let { select(choice.copy(clip = it)); editing = false } }, enabled = range != null) {
                Text(stringResource(R.string.clip_action)) } },
            dismissButton = { TextButton({ editing = false }) { Text(stringResource(R.string.cancel)) } })
    }
}
