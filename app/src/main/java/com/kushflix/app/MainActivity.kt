package com.kushflix.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private val Ink = Color(0xFF080B13)
private val Panel = Color(0xFF151B2A)
private val Accent = Color(0xFF7657FF)
private val Muted = Color(0xFF9AA4B8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { KushflixApp() }
    }
}

private data class CatalogItem(
    val id: Int,
    val title: String,
    val overview: String,
    val posterPath: String?,
    val releaseDate: String,
    val mediaType: String,
    val rating: Double
) {
    val year: String get() = releaseDate.take(4).ifBlank { "Year unknown" }
    val posterUrl: String? get() = posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }
}

private object TmdbApi {
    private const val BASE = "https://api.themoviedb.org/3"

    suspend fun trending() = get("/trending/all/week")
    suspend fun popularMovies() = get("/movie/popular")
    suspend fun popularTv() = get("/tv/popular")

    suspend fun search(query: String) =
        get("/search/multi", mapOf("query" to query, "include_adult" to "false"))

    suspend fun discoverGenre(genreId: Int) =
        get("/discover/movie", mapOf("with_genres" to genreId.toString(), "sort_by" to "popularity.desc"))

    private suspend fun get(path: String, params: Map<String, String> = emptyMap()): List<CatalogItem> =
        withContext(Dispatchers.IO) {
            val token = BuildConfig.TMDB_READ_ACCESS_TOKEN
            if (token.isBlank()) throw IllegalStateException("TMDB access token is not configured yet.")
            val query = if (params.isEmpty()) "" else params.entries.joinToString("&") {
                "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}"
            }
            val connection = (URL("$BASE$path" + if (query.isNotEmpty()) "?$query" else "").openConnection() as HttpURLConnection)
            try {
                connection.requestMethod = "GET"
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.setRequestProperty("accept", "application/json")
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream.bufferedReader().use { it.readText() }
                if (code !in 200..299) {
                    throw IllegalStateException("Catalogue service returned HTTP $code. Check the API token and try again.")
                }
                val results = JSONObject(body).optJSONArray("results") ?: return@withContext emptyList()
                buildList {
                    for (i in 0 until results.length()) {
                        val item = results.optJSONObject(i) ?: continue
                        val type = item.optString("media_type").ifBlank {
                            if (path.startsWith("/tv")) "tv" else "movie"
                        }
                        if (type !in listOf("movie", "tv")) continue
                        val title = item.optString(if (type == "tv") "name" else "title")
                        if (title.isBlank()) continue
                        add(
                            CatalogItem(
                                id = item.optInt("id"),
                                title = title,
                                overview = item.optString("overview"),
                                posterPath = item.optString("poster_path").takeIf { it.isNotBlank() && it != "null" },
                                releaseDate = item.optString(if (type == "tv") "first_air_date" else "release_date"),
                                mediaType = type,
                                rating = item.optDouble("vote_average", 0.0)
                            )
                        )
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
}

@Composable
fun KushflixApp() {
    var selectedTab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var selectedItem by remember { mutableStateOf<CatalogItem?>(null) }
    val titles = listOf("Home", "Explore", "Downloads", "Profile")

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Ink, surface = Panel, primary = Accent,
            onBackground = Color.White, onSurface = Color.White
        )
    ) {
        Scaffold(
            containerColor = Ink,
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF101522)) {
                    val icons = listOf(Icons.Default.Home, Icons.Default.Explore, Icons.Default.Download, Icons.Default.Person)
                    titles.forEachIndexed { index, label ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Icon(icons[index], contentDescription = label) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color.White, selectedTextColor = Color.White,
                                indicatorColor = Accent, unselectedIconColor = Muted, unselectedTextColor = Muted
                            )
                        )
                    }
                }
            }
        ) { padding ->
            when (selectedTab) {
                0 -> HomeScreen(query, { query = it }, { selectedTab = 1 }, { selectedItem = it }, Modifier.padding(padding))
                1 -> ExploreScreen(query, { query = it }, { selectedItem = it }, Modifier.padding(padding))
                2 -> SimpleScreen("Your downloads", "Offline titles will appear here once licensed download support is added.", Modifier.padding(padding))
                else -> ProfileScreen(Modifier.padding(padding))
            }
            selectedItem?.let { item ->
                AlertDialog(
                    onDismissRequest = { selectedItem = null },
                    containerColor = Panel,
                    title = { Text(item.title, color = Color.White, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${item.year}  •  ${if (item.mediaType == "tv") "Series" else "Movie"}  •  ★ ${"%.1f".format(item.rating)}", color = Muted)
                            Text(item.overview.ifBlank { "No description is available." }, color = Color.White)
                            WhereToWatch(item.mediaType, item.id)
                            Text("KUSHFLIX does not host this title. Use the services above to watch it legally.", color = Muted, fontSize = 11.sp)
                        }
                    },
                    confirmButton = { TextButton(onClick = { selectedItem = null }) { Text("Close", color = Accent) } }
                )
            }
        }
    }
}

@Composable
private fun HomeScreen(
    query: String,
    onQuery: (String) -> Unit,
    openExplore: () -> Unit,
    onSelect: (CatalogItem) -> Unit,
    modifier: Modifier = Modifier
) {
    var trending by remember { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var movies by remember { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var series by remember { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        loading = true
        error = null
        try {
            trending = TmdbApi.trending()
            movies = TmdbApi.popularMovies()
            series = TmdbApi.popularTv()
        } catch (e: Exception) {
            error = e.message ?: "Could not load the catalogue."
        }
        loading = false
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("KUSH", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                Text("FLIX", color = Accent, fontSize = 25.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.weight(1f))
                Text("●", color = Accent, fontSize = 16.sp)
            }
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(
                value = query, onValueChange = onQuery, modifier = Modifier.fillMaxWidth().clickable { openExplore() },
                placeholder = { Text("Search movies and series", color = Muted) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Muted) },
                singleLine = true, shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Accent, unfocusedBorderColor = Color(0xFF30394D),
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White
                )
            )
            Spacer(Modifier.height(20.dp))
            Box(
                Modifier.fillMaxWidth().height(170.dp).background(
                    Brush.linearGradient(listOf(Color(0xFF34256C), Panel, Color(0xFF101522))),
                    RoundedCornerShape(22.dp)
                ).padding(18.dp),
                contentAlignment = Alignment.BottomStart
            ) {
                Column {
                    Text("YOUR NEXT STORY STARTS HERE", color = Color(0xFFD5CCFF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text("Discover something worth watching.", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("MOVIES • SERIES • DOCUMENTARIES", color = Muted, fontSize = 10.sp)
                }
            }
            Spacer(Modifier.height(20.dp))
            if (loading) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Accent)
                }
            }
            error?.let {
                ErrorPanel(it)
                Spacer(Modifier.height(12.dp))
            }
        }
        if (trending.isNotEmpty()) item { CatalogRow("Trending this week", trending, onSelect) }
        if (movies.isNotEmpty()) item { CatalogRow("Popular movies", movies, onSelect) }
        if (series.isNotEmpty()) item { CatalogRow("Popular series", series, onSelect) }
        item {
            Text("Explore the full catalogue", color = Accent, modifier = Modifier.clickable { openExplore() }.padding(vertical = 18.dp))
        }
    }
}

@Composable
private fun ExploreScreen(
    query: String,
    onQuery: (String) -> Unit,
    onSelect: (CatalogItem) -> Unit,
    modifier: Modifier = Modifier
) {
    var source by remember { mutableIntStateOf(0) }
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = source == 0, onClick = { source = 0 }, label = { Text("Catalogue") })
            FilterChip(selected = source == 1, onClick = { source = 1 }, label = { Text("Open films") })
            FilterChip(selected = source == 2, onClick = { source = 2 }, label = { Text("NASA") })
        }
        when (source) {
            1 -> OpenFilmCatalogScreen(Modifier.weight(1f))
            2 -> NasaVideoScreen(Modifier.weight(1f))
            else -> TmdbExploreScreen(query, onQuery, onSelect, Modifier.weight(1f))
        }
    }
}

@Composable
private fun TmdbExploreScreen(
    query: String,
    onQuery: (String) -> Unit,
    onSelect: (CatalogItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val genres = listOf("All" to 0, "Action" to 28, "Drama" to 18, "Comedy" to 35, "Documentary" to 99, "Animation" to 16, "Family" to 10751)
    var selectedGenre by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query, selectedGenre) {
        delay(400)
        loading = true
        error = null
        try {
            results = when {
                query.isNotBlank() -> TmdbApi.search(query.trim())
                selectedGenre != 0 -> TmdbApi.discoverGenre(selectedGenre)
                else -> TmdbApi.trending()
            }
        } catch (e: Exception) {
            error = e.message ?: "Could not search the catalogue."
            results = emptyList()
        }
        loading = false
    }

    Column(modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(18.dp))
        Text("Explore", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = query, onValueChange = onQuery, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search movies and series", color = Muted) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Muted) },
            singleLine = true, shape = RoundedCornerShape(16.dp)
        )
        Spacer(Modifier.height(14.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(genres) { (name, id) ->
                FilterChip(
                    selected = selectedGenre == id, onClick = { selectedGenre = id },
                    label = { Text(name) }, colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Accent, selectedLabelColor = Color.White
                    )
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        when {
            loading -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Accent)
            }
            error != null -> ErrorPanel(error!!)
            results.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(if (query.isBlank()) "No catalogue results yet." else "No titles found. Try another search.", color = Muted)
            }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
                items(results) { item ->
                    CatalogListItem(item, onSelect)
                }
            }
        }
    }
}

@Composable
private fun CatalogRow(title: String, items: List<CatalogItem>, onSelect: (CatalogItem) -> Unit) {
    Column {
        Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(items) { item ->
                Column(Modifier.width(118.dp).clickable { onSelect(item) }) {
                    Poster(item, Modifier.fillMaxWidth().height(158.dp))
                    Spacer(Modifier.height(6.dp))
                    Text(item.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(item.year, color = Muted, fontSize = 10.sp)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun CatalogListItem(item: CatalogItem, onSelect: (CatalogItem) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onSelect(item) }.background(Panel, RoundedCornerShape(14.dp)).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Poster(item, Modifier.width(86.dp).height(116.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(item.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${item.year} • ${if (item.mediaType == "tv") "Series" else "Movie"} • ★ ${"%.1f".format(item.rating)}", color = Muted, fontSize = 11.sp)
            Text(item.overview, color = Color(0xFFD0D5E0), fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Poster(item: CatalogItem, modifier: Modifier = Modifier) {
    Box(modifier.background(Panel, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        if (item.posterUrl != null) {
            AsyncImage(model = item.posterUrl, contentDescription = item.title, modifier = Modifier.fillMaxSize())
        } else {
            Text(item.title.take(1), color = Accent, fontSize = 32.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ErrorPanel(message: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text("Catalogue setup needed", color = Color.White, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(5.dp))
            Text(message, color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ProfileScreen(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Profile", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Card(
            colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(20.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    Modifier.size(58.dp).background(Accent, RoundedCornerShape(29.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Person, contentDescription = "Guest profile", tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Column {
                    Text("Guest profile", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("Your KUSHFLIX experience on this device", color = Muted, fontSize = 12.sp)
                }
            }
        }
        Text("YOUR APP", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Account", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text("Local guest", color = Muted, fontSize = 12.sp)
                }
                HorizontalDivider(color = Color(0xFF30394D))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Offline downloads", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text("Not available yet", color = Muted, fontSize = 12.sp)
                }
                HorizontalDivider(color = Color(0xFF30394D))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Video playback", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text("Open films and NASA", color = Muted, fontSize = 12.sp)
                }
            }
        }
        Text("ABOUT & CREDITS", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("KUSHFLIX", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Version 0.1.1", color = Muted, fontSize = 12.sp)
                Text("Movie and series catalogue information and images are provided by TMDB.", color = Color.White, fontSize = 13.sp)
                Text("This product uses the TMDB API but is not endorsed or certified by TMDB.", color = Muted, fontSize = 12.sp)
                Text("TMDB provides catalogue metadata, not the video files or distribution rights.", color = Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun SimpleScreen(title: String, message: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(message, color = Muted, fontSize = 14.sp)
    }
}
