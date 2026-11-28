package com.os73.dosos73

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.*

@Composable
internal fun SpaceEstimate(analysis: Analysis, choice: Choice?, custom: Boolean) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val free by produceState<Long?>(null, analysis.url, custom) {
        value = withContext(Dispatchers.IO) { runCatching { android.os.StatFs(context.filesDir.path).availableBytes }.getOrNull() }
    }
    val bytes = choice?.estimatedBytes ?: analysis.sizeBytes
    val copies = (if (custom) 1 else 2) + (if (analysis.direct) 0 else 1)
    val estimate = bytes?.takeIf { it in 0..Long.MAX_VALUE / copies }?.times(copies)
    Text(
        if (estimate == null) stringResource(R.string.staging_size_unknown)
        else stringResource(R.string.staging_size, bytesLabel(estimate, locale)),
        style = MaterialTheme.typography.bodySmall,
    )
    free?.let { available ->
        Text(stringResource(R.string.staging_space_free, bytesLabel(available, locale)),
            style = MaterialTheme.typography.bodySmall)
        if (estimate != null && estimate > available - 32L * 1024 * 1024) {
            Text(stringResource(R.string.staging_space_low), color = MaterialTheme.colorScheme.error)
        }
    }
    if (custom) Text(stringResource(R.string.destination_space_unknown), style = MaterialTheme.typography.bodySmall)
}
