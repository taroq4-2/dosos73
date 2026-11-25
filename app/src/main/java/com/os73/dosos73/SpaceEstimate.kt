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
        value = withContext(Dispatchers.IO) { android.os.StatFs(context.filesDir.path).availableBytes }
    }
    val bytes = choice?.estimatedBytes ?: analysis.sizeBytes
    val copies = (if (custom) 1 else 2) + (if (analysis.direct) 0 else 1)
    val estimate = bytes?.takeIf { it in 0..Long.MAX_VALUE / copies }?.times(copies)
    free?.let { available ->
        Text(if (estimate == null) stringResource(R.string.space_unknown, bytesLabel(available, locale))
            else stringResource(R.string.space_plan, bytesLabel(estimate, locale), bytesLabel(available, locale)),
            style = MaterialTheme.typography.bodySmall)
        if (estimate != null && estimate > available - 32L * 1024 * 1024)
            Text(stringResource(R.string.space_low), color = MaterialTheme.colorScheme.error)
    }
}
