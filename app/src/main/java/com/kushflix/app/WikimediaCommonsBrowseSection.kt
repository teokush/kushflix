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
fun WikimediaCommonsBrowseSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var films by remember { mutableStateOf<List<ProviderTitle>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var playerUrl by remember { mutableStateOf<String?>(null) }
    var playerTitle by remember { mutableStateOf("") }

    fun search() {
        scope.launch {
            loading = true
            error = null
            try { films = WikimediaCommonsProvider.search(query) }
            catch (e: Exception) { error = e.message ?: "Search failed." }
            loading = false
        }
    }
    LaunchedEffect(Unit) { search() }

    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Wikimedia Commons", style = MaterialTheme.typography.titleLarge)
        Text("Open films and video files with supported reuse licences.")
        OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Search videos") })
        Button(onClick = { search() }, enabled = !loading) { Text("Search Commons") }
        if (loading) CircularProgressIndicator()
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
            items(films, key = { it.contentId }) { film ->
                Column(Modifier.fillMaxWidth().padding(8.dp)) {
                    Text(film.title, style = MaterialTheme.typography.titleMedium)
                    Text("Licence: " + film.licenceUrl, style = MaterialTheme.typography.bodySmall)
                    Row {
                        Button(onClick = {
                            scope.launch {
                                try {
                                    val source = WikimediaCommonsProvider.resolve(film)
                                    if (source != null) {
                                        playerTitle = film.title
                                        playerUrl = source.url
                                    }
                                } catch (e: Exception) { error = e.message ?: "Playback failed." }
                            }
                        }) { Text("Play") }
                        TextButton(onClick = {
                            val url = "https://commons.wikimedia.org/wiki/" + Uri.encode(film.contentId.replace(' ', '_'))
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }) { Text("Source") }
                    }
                }
            }
        }
    }
    playerUrl?.let { ArchivePlayerDialog(playerTitle, it) { playerUrl = null } }
}
