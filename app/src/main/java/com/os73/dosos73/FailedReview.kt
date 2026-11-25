package com.os73.dosos73

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

@Composable
internal fun FailedReview(failed: FailedDownload, onClose: () -> Unit, onRetry: (String?) -> Unit) {
    val context = LocalContext.current
    var url by rememberSaveable(failed.task.id) { mutableStateOf("") }
    var report by rememberSaveable { mutableStateOf(false) }
    val validUrl = remember(url) { runCatching { Safety.url(url.trim()) }.getOrNull() }
    val text = "dosos73 " + BuildConfig.VERSION_NAME + "\nAndroid API " + Build.VERSION.SDK_INT +
        "\nABI " + Build.SUPPORTED_ABIS.firstOrNull().orEmpty() + "\n" + (failed.stage?.name ?: "—") + " / " + (failed.code?.name ?: "CANCELLED")
    AlertDialog(onDismissRequest = onClose, title = { Text(stringResource(if (report) R.string.diagnostic else R.string.retry)) },
        text = { Column {
            if (report) { Text(stringResource(R.string.report_note)); Text(text) }
            else {
                if (failed.task.analysis.direct) {
                    OutlinedTextField(url, { url = it.take(8192) }, singleLine = true, label = { Text(stringResource(R.string.renew_link)) })
                    Text(stringResource(R.string.renew_hint))
                }
                TextButton({ report = true }) { Text(stringResource(R.string.diagnostic)) }
            }
        } }, confirmButton = {
            if (report) TextButton({
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
            }) { Text(stringResource(R.string.share)) }
            else TextButton({ onRetry(validUrl) }, enabled = url.isBlank() || validUrl != null) { Text(stringResource(R.string.retry)) }
        }, dismissButton = { TextButton(onClose) { Text(stringResource(R.string.close)) } })
}
