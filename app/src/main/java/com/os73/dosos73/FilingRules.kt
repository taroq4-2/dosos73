package com.os73.dosos73

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal object FilingRules {
    private fun prefs(c: Context) = c.getSharedPreferences("filing-rules", Context.MODE_PRIVATE)
    fun keys(c: Context) = prefs(c).all.keys.filterNot { it.startsWith("#") }.sorted()
    fun folder(c: Context, key: String): Uri? = prefs(c).getString(key, null)?.let(Uri::parse)
    fun set(c: Context, key: String, uri: Uri?, collection: String = "") {
        require(valid(key))
        prefs(c).edit().putString(key, uri?.toString()).putString("#" + key, collection.trim().take(60).takeIf { uri != null && it.isNotEmpty() }).apply()
    }
    fun valid(key: String) = key.matches(Regex("[a-z0-9]{1,8}")) ||
        (key.contains('.') && key.length <= 253 && ("https://" + key).toHttpUrlOrNull()?.host == key)
    fun match(c: Context, analysis: Analysis, choice: Choice): Uri? =
        analysis.url.toHttpUrlOrNull()?.host?.let { folder(c,it) } ?: folder(c,choice.extension)
    fun collection(c: Context, analysis: Analysis, choice: Choice): String? {
        val host = analysis.url.toHttpUrlOrNull()?.host
        val key = host?.takeIf { folder(c,it) != null } ?: choice.extension
        return prefs(c).getString("#" + key, null)
    }
    fun display(uri: Uri): String = uri.lastPathSegment?.substringAfterLast(':')?.ifBlank { null } ?: uri.authority.orEmpty()
}

@Composable
internal fun FilingRuleEditor() {
    val context = LocalContext.current
    var editing by rememberSaveable { mutableStateOf(false) }
    var key by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf(false) }
    var pendingKey by rememberSaveable { mutableStateOf("") }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null && FilingRules.valid(pendingKey)) try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            FilingRules.set(context, pendingKey, uri, group)
            key = ""; group = ""; revision++; error = false
        } catch (_: SecurityException) { error = true }
    }
    TextButton({ editing = !editing }) { Text(stringResource(R.string.filing_rules)) }
    if (editing) {
        OutlinedTextField(key, { key = it.trim().lowercase(java.util.Locale.ROOT).take(253) }, singleLine = true,
            label = { Text(stringResource(R.string.rule_filter)) })
        OutlinedTextField(group, { group = it.take(60) }, singleLine = true, label = { Text(stringResource(R.string.collection)) })
        if (!FilingRules.valid(key)) Text(stringResource(R.string.rule_invalid))
        TextButton({ pendingKey = key; folder.launch(FilingRules.folder(context, key)) }, enabled = FilingRules.valid(key)) {
            Text(stringResource(R.string.rule_folder))
        }
        if (error) Text(stringResource(R.string.error_storage))
        remember(revision) { FilingRules.keys(context) }.forEach { rule ->
            Row { Text(rule + " → " + FilingRules.folder(context,rule)?.let(FilingRules::display).orEmpty(),
                modifier = androidx.compose.ui.Modifier.weight(1f))
                TextButton({ FilingRules.set(context,rule,null); revision++ }) { Text(stringResource(R.string.remove_queue)) }
            }
        }
    }
}
