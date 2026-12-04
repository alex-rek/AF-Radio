package com.radiowave.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException

@Composable
internal fun CatalogLoadMore(cursor: String, language: String, onLoad: suspend () -> Unit) {
    var failed by remember(cursor) { mutableStateOf(false) }
    var retry by remember(cursor) { mutableIntStateOf(0) }
    LaunchedEffect(cursor, retry) {
        failed = false
        try { onLoad() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
        if (failed) TextButton(onClick = { retry++ }) { Text(catalogLabel("retry", language)) }
        else CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}
