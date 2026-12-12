package com.kushflix.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private val ArchivePanel = androidx.compose.ui.graphics.Color(0xFF151B2A)
private val ArchiveAccent = androidx.compose.ui.graphics.Color(0xFF7657FF)
private val ArchiveMuted = androidx.compose.ui.graphics.Color(0xFF9AA4B8)

private data class ArchiveFilm(
    val identifier: String,
    val title: String,
    val description: String,
    val year: String,
    val licenseUrl: String
) {
    val itemUrl: String get() = "https://archive.org/details/" + identifier
}

private object OpenFilmCatalog {
    private const val BASE = "https://archive.org/advancedsearch.php"

    suspend fun search(term: String, page: Int = 1): List<ArchiveFilm> = withContext(Dispatchers.IO) {
        val rights = "(licenseurl:*publicdomain* OR licenseurl:*creativecommons.org/licenses/by/* OR licenseurl:*creativecommons.org/licenses/by-sa/* OR licenseurl:*creativecommons.org/licenses/zero/*)"
        val cleanTerm = term.trim().take(80).replace("\\", " ").replace("\"", " ")
        val titleQuery = if (cleanTerm.isBlank()) "" else " AND title:\"" + cleanTerm + "\""
        val q = "mediatype:movies AND " + rights + titleQuery
        val params = listOf(
            "q" to q,
            "fl[]" to "identifier",
            "fl[]" to "title",
            "fl[]" to "description",
            "fl[]" to "year",
            "fl[]" to "licenseurl",
            "rows" to "100",
            "page" to page.toString(),
            "output" to "json",
            "sort[]" to "downloads desc"
        )
        val encoded = params.joinToString("&") {
            URLEncoder.encode(it.first, "UTF-8") + "=" + URLEncoder.encode(it.second, "UTF-8")
        }
        val connection = URL(BASE + "?" + encoded).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.setRequestProperty("User-Agent", "KUSHFLIX/0.2 open-film-catalogue")
            connection.connectTimeout = 15000
            connection.readTimeout = 20000
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) throw IllegalStateException("Open archive search returned HTTP " + code + ".")
            val docs = JSONObject(body).optJSONObject("response")?.optJSONArray("docs")
                ?: return@withContext emptyList()
            buildList {
                for (i in 0 until docs.length()) {
                    val item = docs.optJSONObject(i) ?: continue
                    val identifier = item.optString("identifier").takeIf { it.isNotBlank() } ?: continue
                    val title = item.optString("title").takeIf { it.isNotBlank() } ?: continue
                    val licence = item.optString("licenseurl")
                    val lower = licence.lowercase()
                    val allowedMetadata = lower.contains("publicdomain") ||
                        lower.contains("creativecommons.org/licenses/by/") ||
                        lower.contains("creativecommons.org/licenses/by-sa/") ||
                        lower.contains("creativecommons.org/licenses/zero/")
                    if (!allowedMetadata) continue
                    add(ArchiveFilm(
                        identifier,
                        title,
                        item.optString("description").take(500),
                        item.optString("year"),
                        licence
                    ))
                }
            }
        } finally {
            connection.disconnect()
        }
    }
}

@Composable
fun OpenFilmCatalogScreen(modifier: Modifier = Modifier) {
    var query by remember { mutableStateOf("") }
    var films by remember { mutableStateOf<List<ArchiveFilm>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var searched by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(1) }
    var loadingMore by remember { mutableStateOf(false) }
    var resolving by remember { mutableStateOf(false) }
    var playerUrl by remember { mutableStateOf<String?>(null) }
    var playerTitle by remember { mutableStateOf("") }
    var playError by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(query) {
        delay(450)
        loading = true
        error = null
        try {
            page = 1
            films = OpenFilmCatalog.search(query, 1)
            searched = true
        } catch (e: Exception) {
            error = e.message ?: "Could not search the open-film archive."
        }
        loading = false
    }

    Column(modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(18.dp))
        Text("Open films", color = androidx.compose.ui.graphics.Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(5.dp))
        Text("Discover films with public-domain or selected Creative Commons licence metadata.", color = ArchiveMuted, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search open-film titles", color = ArchiveMuted) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text("Internet Archive • 100 results per page • sorted by downloads", color = ArchiveMuted, fontSize = 11.sp)
        Spacer(Modifier.height(10.dp))
        when {
            loading && films.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = ArchiveAccent)
            }
            error != null -> Text(error!!, color = androidx.compose.ui.graphics.Color(0xFFFF8A80), modifier = Modifier.padding(12.dp))
            films.isEmpty() && searched -> Text("No matching titles found. Try a broader search.", color = ArchiveMuted, modifier = Modifier.padding(12.dp))
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(films, key = { it.identifier }) { film ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = ArchivePanel),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(film.title, color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(film.year.ifBlank { "Year not listed" }, color = ArchiveMuted, fontSize = 11.sp)
                            Text(film.description.ifBlank { "No description supplied by the archive." }, color = androidx.compose.ui.graphics.Color(0xFFD0D5E0), fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text("Licence metadata: " + film.licenseUrl, color = ArchiveAccent, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = !resolving,
                                    onClick = {
                                        scope.launch {
                                            resolving = true
                                            playError = null
                                            try {
                                                val video = resolveArchiveVideo(film.identifier)
                                                playerTitle = film.title
                                                playerUrl = video.url
                                            } catch (e: Exception) {
                                                playError = e.message ?: "Could not prepare this video."
                                            }
                                            resolving = false
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = ArchiveAccent),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text(if (resolving) "Checking…" else "Play", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    enabled = !resolving,
                                    onClick = {
                                        scope.launch {
                                            resolving = true
                                            playError = null
                                            notice = null
                                            try {
                                                val video = resolveArchiveVideo(film.identifier)
                                                notice = OfflineVideos.start(context, "ia-" + film.identifier, film.title, video.url)
                                            } catch (e: Exception) {
                                                playError = e.message ?: "Could not start the download."
                                            }
                                            resolving = false
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text("Download", fontSize = 12.sp)
                                }
                                TextButton(
                                    onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(film.itemUrl))) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp)
                                ) {
                                    Text("Source ↗", color = ArchiveAccent, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (films.isNotEmpty() && error == null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                OutlinedButton(
                    enabled = !loading && !loadingMore,
                    onClick = {
                        scope.launch {
                            loadingMore = true
                            try {
                                val nextPage = page + 1
                                val more = OpenFilmCatalog.search(query, nextPage)
                                if (more.isNotEmpty()) {
                                    films = (films + more).distinctBy { it.identifier }
                                    page = nextPage
                                } else {
                                    error = "No more matching titles were returned."
                                }
                            } catch (e: Exception) {
                                error = e.message ?: "Could not load more titles."
                            }
                            loadingMore = false
                        }
                    }
                ) { Text(if (loadingMore) "Loading…" else "Load more films") }
            }
        }
        notice?.let {
            Text(it, color = ArchiveAccent, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
        }
        playError?.let {
            Text(it, color = androidx.compose.ui.graphics.Color(0xFFFF8A80), fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
        }
        Text(
            "This is a growing open-content catalogue, not the full commercial movie market. Only items whose archive metadata shows a supported public-domain or Creative Commons licence are eligible for in-app playback. Metadata is not independent legal verification; review the source record. Downloaded films are saved on this phone and play offline from the Downloads tab.",
            color = ArchiveMuted,
            fontSize = 10.sp,
            modifier = Modifier.padding(vertical = 8.dp)
        )
    }
    playerUrl?.let { url ->
        ArchivePlayerDialog(title = playerTitle, videoUrl = url, onDismiss = { playerUrl = null })
    }
}
