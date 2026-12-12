package com.kushflix.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import java.util.Locale

private val LsPanel = Color(0xFF151B2A)
private val LsAccent = Color(0xFF7657FF)
private val LsMuted = Color(0xFF9AA4B8)
private val LsError = Color(0xFFFF8A80)

/** Small shared GET helper that returns parsed JSON. */
internal suspend fun httpGetJson(url: String, bearer: String? = null): JSONObject =
    withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.setRequestProperty("accept", "application/json")
            connection.setRequestProperty("User-Agent", "KUSHFLIX/0.5 legal-sources")
            if (bearer != null) connection.setRequestProperty("Authorization", "Bearer $bearer")
            connection.connectTimeout = 15000
            connection.readTimeout = 20000
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("The service returned HTTP $code.")
            JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

private fun openLink(context: android.content.Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        // No app can open this link; nothing else to do.
    }
}

// ---------------------------------------------------------------------------
// TMDB: where a title legally streams, and its official trailer
// ---------------------------------------------------------------------------

data class WatchOptions(
    val region: String,
    val link: String?,
    val subscription: List<String>,
    val free: List<String>,
    val rent: List<String>,
    val buy: List<String>
) {
    val isEmpty: Boolean get() = subscription.isEmpty() && free.isEmpty() && rent.isEmpty() && buy.isEmpty()
}

object TmdbExtras {
    private const val BASE = "https://api.themoviedb.org/3"

    private fun typePath(mediaType: String) = if (mediaType == "tv") "tv" else "movie"

    private fun token(): String {
        val t = BuildConfig.TMDB_READ_ACCESS_TOKEN
        if (t.isBlank()) throw IllegalStateException("TMDB access token is not configured yet.")
        return t
    }

    private fun names(region: JSONObject?, key: String): List<String> {
        val array = region?.optJSONArray(key) ?: return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val name = array.optJSONObject(i)?.optString("provider_name").orEmpty()
            if (name.isNotBlank()) out.add(name)
        }
        return out
    }

    suspend fun watchOptions(mediaType: String, id: Int, preferredRegion: String): WatchOptions {
        val root = httpGetJson("$BASE/${typePath(mediaType)}/$id/watch/providers", token())
        val results = root.optJSONObject("results") ?: JSONObject()
        val usedRegion = if (results.has(preferredRegion)) preferredRegion else "US"
        val data = results.optJSONObject(usedRegion)
        return WatchOptions(
            region = usedRegion,
            link = data?.optString("link")?.takeIf { it.startsWith("https://") },
            subscription = names(data, "flatrate"),
            free = names(data, "free") + names(data, "ads"),
            rent = names(data, "rent"),
            buy = names(data, "buy")
        )
    }

    /** Returns an official YouTube trailer link, or null when TMDB lists none. */
    suspend fun trailerUrl(mediaType: String, id: Int): String? {
        val root = httpGetJson("$BASE/${typePath(mediaType)}/$id/videos", token())
        val array = root.optJSONArray("results") ?: return null
        var fallback: String? = null
        for (i in 0 until array.length()) {
            val v = array.optJSONObject(i) ?: continue
            if (v.optString("site") != "YouTube") continue
            val key = v.optString("key")
            if (!key.matches(Regex("[A-Za-z0-9_-]{6,20}"))) continue
            if (v.optString("type") == "Trailer") {
                if (v.optBoolean("official", false)) return "https://www.youtube.com/watch?v=$key"
                if (fallback == null) fallback = "https://www.youtube.com/watch?v=$key"
            }
        }
        return fallback
    }
}

@Composable
fun WhereToWatch(mediaType: String, id: Int) {
    val context = LocalContext.current
    val region = remember { Locale.getDefault().country.ifBlank { "US" } }
    var options by remember(id) { mutableStateOf<WatchOptions?>(null) }
    var trailer by remember(id) { mutableStateOf<String?>(null) }
    var failed by remember(id) { mutableStateOf(false) }

    LaunchedEffect(id) {
        try {
            options = TmdbExtras.watchOptions(mediaType, id, region)
        } catch (e: Exception) {
            failed = true
        }
        try {
            trailer = TmdbExtras.trailerUrl(mediaType, id)
        } catch (e: Exception) {
            // Trailer is optional.
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("WHERE TO WATCH", color = LsAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        val current = options
        when {
            failed -> Text("Could not check streaming services right now.", color = LsMuted, fontSize = 12.sp)
            current == null -> Text("Checking streaming services…", color = LsMuted, fontSize = 12.sp)
            current.isEmpty -> Text(
                "No streaming services are listed for this title in ${current.region}.",
                color = LsMuted, fontSize = 12.sp
            )
            else -> {
                Text("Availability in ${current.region}", color = LsMuted, fontSize = 11.sp)
                if (current.subscription.isNotEmpty()) ProviderLine("Stream", current.subscription)
                if (current.free.isNotEmpty()) ProviderLine("Free", current.free.distinct())
                if (current.rent.isNotEmpty()) ProviderLine("Rent", current.rent)
                if (current.buy.isNotEmpty()) ProviderLine("Buy", current.buy)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            trailer?.let { url ->
                Button(
                    onClick = { openLink(context, url) },
                    colors = ButtonDefaults.buttonColors(containerColor = LsAccent),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                ) { Text("Watch trailer", fontSize = 12.sp) }
            }
            options?.link?.let { url ->
                TextButton(onClick = { openLink(context, url) }) {
                    Text("All options ↗", color = LsAccent, fontSize = 12.sp)
                }
            }
        }
        Text("Streaming data provided by JustWatch via TMDB.", color = LsMuted, fontSize = 10.sp)
    }
}

@Composable
private fun ProviderLine(label: String, names: List<String>) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(52.dp))
        Text(names.joinToString(", "), color = Color(0xFFD0D5E0), fontSize = 12.sp, modifier = Modifier.weight(1f))
    }
}

// ---------------------------------------------------------------------------
// NASA Image and Video Library (public-domain space documentaries)
// ---------------------------------------------------------------------------

private data class NasaVideo(val nasaId: String, val title: String, val description: String, val year: String)

private object NasaLibrary {
    private const val BASE = "https://images-api.nasa.gov"

    suspend fun search(term: String, page: Int): List<NasaVideo> {
        val q = URLEncoder.encode(term.trim().ifBlank { "documentary" }.take(80), "UTF-8")
        val root = httpGetJson("$BASE/search?q=$q&media_type=video&page_size=50&page=$page")
        val items = root.optJSONObject("collection")?.optJSONArray("items") ?: return emptyList()
        val out = mutableListOf<NasaVideo>()
        for (i in 0 until items.length()) {
            val data = items.optJSONObject(i)?.optJSONArray("data")?.optJSONObject(0) ?: continue
            val id = data.optString("nasa_id")
            val title = data.optString("title")
            if (id.isBlank() || title.isBlank()) continue
            out.add(
                NasaVideo(
                    id,
                    title,
                    data.optString("description").take(300),
                    data.optString("date_created").take(4)
                )
            )
        }
        return out
    }

    /** Finds a phone-sized MP4 for a NASA item. */
    suspend fun resolve(nasaId: String): String {
        val encoded = URLEncoder.encode(nasaId, "UTF-8").replace("+", "%20")
        val root = httpGetJson("$BASE/asset/$encoded")
        val items = root.optJSONObject("collection")?.optJSONArray("items")
            ?: throw IllegalStateException("NASA did not list any files for this video.")
        val urls = mutableListOf<String>()
        for (i in 0 until items.length()) {
            val href = items.optJSONObject(i)?.optString("href").orEmpty()
            if (href.isNotBlank()) urls.add(href.replaceFirst("http://", "https://"))
        }
        val preferred = listOf("~medium.mp4", "~mobile.mp4", "~small.mp4", "~large.mp4", "~orig.mp4")
        for (suffix in preferred) {
            urls.firstOrNull { it.lowercase().endsWith(suffix) }?.let { return it }
        }
        return urls.firstOrNull { it.lowercase().endsWith(".mp4") }
            ?: throw IllegalStateException("No MP4 file is available for this NASA video.")
    }
}

@Composable
fun NasaVideoScreen(modifier: Modifier = Modifier) {
    var query by remember { mutableStateOf("") }
    var videos by remember { mutableStateOf<List<NasaVideo>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var resolving by remember { mutableStateOf(false) }
    var playerUrl by remember { mutableStateOf<String?>(null) }
    var playerTitle by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(query) {
        delay(450)
        loading = true
        error = null
        try {
            videos = NasaLibrary.search(query, 1)
        } catch (e: Exception) {
            error = e.message ?: "Could not search the NASA video library."
            videos = emptyList()
        }
        loading = false
    }

    Column(modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(18.dp))
        Text("NASA documentaries", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(5.dp))
        Text("Space missions, science and history from the NASA Image and Video Library.", color = LsMuted, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search NASA videos", color = LsMuted) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp)
        )
        Spacer(Modifier.height(10.dp))
        when {
            loading && videos.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = LsAccent)
            }
            error != null -> Text(error!!, color = LsError, modifier = Modifier.padding(12.dp))
            videos.isEmpty() -> Text("No videos found. Try another search.", color = LsMuted, modifier = Modifier.padding(12.dp))
            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(videos, key = { it.nasaId }) { video ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = LsPanel),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(video.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(video.year.ifBlank { "Year not listed" }, color = LsMuted, fontSize = 11.sp)
                            Text(
                                video.description.ifBlank { "No description supplied." },
                                color = Color(0xFFD0D5E0), fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = !resolving,
                                    onClick = {
                                        scope.launch {
                                            resolving = true
                                            notice = null
                                            try {
                                                val url = NasaLibrary.resolve(video.nasaId)
                                                playerTitle = video.title
                                                playerUrl = url
                                            } catch (e: Exception) {
                                                notice = e.message ?: "Could not prepare this video."
                                            }
                                            resolving = false
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = LsAccent),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                                ) { Text(if (resolving) "Checking…" else "Play", fontSize = 12.sp) }
                                OutlinedButton(
                                    enabled = !resolving,
                                    onClick = {
                                        scope.launch {
                                            resolving = true
                                            notice = null
                                            try {
                                                val url = NasaLibrary.resolve(video.nasaId)
                                                notice = OfflineVideos.start(context, "nasa-" + video.nasaId, video.title, url)
                                            } catch (e: Exception) {
                                                notice = e.message ?: "Could not start the download."
                                            }
                                            resolving = false
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                                ) { Text("Download", fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }
        }
        notice?.let {
            Text(it, color = LsAccent, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
        }
        Text(
            "NASA media is generally not copyrighted, but some items show third-party material. Check each item's record on images.nasa.gov before reusing it.",
            color = LsMuted, fontSize = 10.sp, modifier = Modifier.padding(vertical = 8.dp)
        )
    }
    playerUrl?.let { url ->
        ArchivePlayerDialog(title = playerTitle, videoUrl = url, onDismiss = { playerUrl = null })
    }
}
