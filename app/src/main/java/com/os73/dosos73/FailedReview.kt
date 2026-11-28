package com.os73.dosos73

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

@Composable
internal fun FailedReview(
    failed: FailedDownload,
    onClose: () -> Unit,
    onRetry: (String?) -> Unit,
    onChangeFolder: (() -> Unit)? = null,
    onRenewSource: (() -> Unit)? = null,
    folderChanged: Boolean = false,
) {
    val context = LocalContext.current
    var url by rememberSaveable(failed.task.id) { mutableStateOf("") }
    var report by rememberSaveable { mutableStateOf(false) }
    val validUrl = remember(url) { runCatching { Safety.url(url.trim()) }.getOrNull() }
    val text = "dosos73 " + BuildConfig.VERSION_NAME + "\nAndroid API " + Build.VERSION.SDK_INT +
        "\nABI " + Build.SUPPORTED_ABIS.firstOrNull().orEmpty() + "\n" + (failed.stage?.name ?: "—") + " / " + (failed.code?.name ?: "CANCELLED")
    val code = failed.code
    val storageProblem = code in setOf(FailureCode.STORAGE_FULL, FailureCode.STORAGE_PERMISSION_DENIED,
        FailureCode.OUTPUT_WRITE_FAILED, FailureCode.PUBLICATION_REVIEW_REQUIRED)
    val sourceProblem = code in setOf(FailureCode.LINK_EXPIRED, FailureCode.HTTP_403, FailureCode.HTTP_404,
        FailureCode.SOURCE_CHANGED, FailureCode.HTTP_429)
    val networkProblem = code in setOf(FailureCode.NETWORK_UNAVAILABLE, FailureCode.NETWORK_TIMEOUT,
        FailureCode.NETWORK_TLS, FailureCode.DOWNLOAD_INTERRUPTED)
    AlertDialog(onDismissRequest = onClose, title = { Text(stringResource(if (report) R.string.diagnostic else R.string.retry)) },
        text = { Column(androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())) {
            if (report) { Text(stringResource(R.string.report_note)); Text(text) }
            else {
                code?.let { Text(stringResource(PipelineException(failed.stage ?: Stage.TRANSFER, it).messageResource())) }
                when {
                    storageProblem -> {
                        Text(stringResource(R.string.failure_storage_hint))
                        if (onChangeFolder != null) TextButton(onChangeFolder) {
                            Text(stringResource(if (folderChanged) R.string.custom_folder else R.string.destination))
                        }
                    }
                    sourceProblem -> {
                        Text(stringResource(R.string.failure_source_hint))
                        if (!failed.task.analysis.direct && onRenewSource != null) TextButton(onRenewSource) {
                            Text(stringResource(R.string.renew_link))
                        }
                    }
                    networkProblem -> Text(stringResource(R.string.failure_network_hint))
                }
                if (failed.task.analysis.direct && !storageProblem) {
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
