package com.kushflix.app

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ArchivePlayableVideo(val url: String, val fileName: String)

suspend fun resolveArchiveVideo(identifier: String): ArchivePlayableVideo = withContext(Dispatchers.IO) {
    require(identifier.matches(Regex("[A-Za-z0-9._-]+"))) { "Invalid archive identifier." }
    val connection = URL("https://archive.org/metadata/$identifier").openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "GET"
        connection.setRequestProperty("User-Agent", "KUSHFLIX/0.3 authorized-open-film-player")
        connection.connectTimeout = 15000
        connection.readTimeout = 20000
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream.bufferedReader().use { it.readText() }
        if (code !in 200..299) throw IllegalStateException("The archive could not provide this item (HTTP $code).")
        val root = JSONObject(body)
        val metadata = root.optJSONObject("metadata") ?: throw IllegalStateException("The archive item has no metadata.")
        val licence = metadata.optString("licenseurl").lowercase()
        val permitted = licence.contains("creativecommons.org/licenses/by/") ||
            licence.contains("creativecommons.org/licenses/by-sa/") ||
            licence.contains("creativecommons.org/licenses/zero/") ||
            licence.contains("creativecommons.org/publicdomain/") ||
            licence.contains("creativecommons.org/publicdomain/mark/")
        if (!permitted) throw IllegalStateException("This item does not show a supported public-domain or Creative Commons licence. KUSHFLIX will not play it.")
        val files = root.optJSONArray("files") ?: throw IllegalStateException("No media files are listed for this item.")
        data class Candidate(val name: String, val ext: String, val size: Long)
        val candidates = mutableListOf<Candidate>()
        for (i in 0 until files.length()) {
            val file = files.optJSONObject(i) ?: continue
            val name = file.optString("name")
            val lower = name.lowercase()
            val ext = lower.substringAfterLast('.', "")
            if (ext !in setOf("mp4", "m4v", "webm")) continue
            if (lower.contains("thumb") || lower.contains("sample") || lower.contains("_meta")) continue
            val size = file.optString("size").toLongOrNull() ?: 0L
            candidates.add(Candidate(name, ext, size))
        }
        val chosen = candidates.sortedWith(
            compareBy<Candidate> { if (it.ext == "mp4") 0 else if (it.ext == "m4v") 1 else 2 }
                .thenByDescending { it.size }
        ).firstOrNull() ?: throw IllegalStateException("No MP4, M4V or WebM video file is available for this item.")
        val encodedPath = chosen.name.split("/").joinToString("/") { Uri.encode(it) }
        ArchivePlayableVideo("https://archive.org/download/$identifier/$encodedPath", chosen.name)
    } finally {
        connection.disconnect()
    }
}

@Composable
fun ArchivePlayerDialog(title: String, videoUrl: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val player = remember(videoUrl) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUrl))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                AndroidView(
                    factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = true } },
                    modifier = Modifier.fillMaxWidth().height(230.dp)
                )
                Text("Playback is provided by the archive source. Availability and quality depend on the source file and your connection.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onDismiss, modifier = Modifier.align(androidx.compose.ui.Alignment.End)) {
                    Text("Close")
                }
            }
        }
    }
}
