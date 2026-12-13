package com.kushflix.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun LibraryOfCongressBrowseSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var films by remember { mutableStateOf<List<ProviderTitle>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun search() {
        scope.launch {
            loading = true
            error = null
            try { films = LibraryOfCongressProvider.search(query) }
            catch (e: Exception) { error = e.message ?: "Could not load Library of Congress films." }
            loading = false
        }
    }
    LaunchedEffect(Unit) { search() }

    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Library of Congress — National Screening Room", style = MaterialTheme.typography.titleLarge)
        Text("Search the Library's film collection. Open each title on loc.gov to watch it there; reuse and distribution rights vary by individual film.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search films") })
        Button(onClick = { search() }, enabled = !loading) { Text("Search Library of Congress") }
        if (loading) CircularProgressIndicator()
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
            items(films, key = { it.contentId }) { film ->
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(film.title, style = MaterialTheme.typography.titleMedium)
                    if (film.description.isNotBlank()) Text(film.description, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(film.contentId)))
                    }) { Text("Watch / view on loc.gov") }
                }
            }
        }
    }
}
