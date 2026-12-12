package com.kushflix.app

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private val OfPanel = Color(0xFF151B2A)
private val OfAccent = Color(0xFF7657FF)
private val OfMuted = Color(0xFF9AA4B8)
private val OfError = Color(0xFFFF8A80)

data class SavedVideo(val key: String, val title: String, val fileName: String, val downloadId: Long)

/**
 * Offline videos. Files are downloaded by Android's DownloadManager into this app's own
 * storage (no storage permission needed) and listed from a small index in SharedPreferences.
 * Only call [start] for videos that are public domain or openly licensed.
 */
object OfflineVideos {
    private const val PREFS = "kushflix_offline"
    private const val KEY_ITEMS = "items"

    data class Progress(
        val ready: Boolean,
        val failed: Boolean,
        val paused: Boolean,
        val bytes: Long,
        val total: Long
    )

    fun list(context: Context): List<SavedVideo> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ITEMS, "[]") ?: "[]"
        val array = try {
            JSONArray(raw)
        } catch (e: Exception) {
            JSONArray()
        }
        val out = mutableListOf<SavedVideo>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            out.add(
                SavedVideo(
                    o.optString("key"),
                    o.optString("title"),
                    o.optString("fileName"),
                    o.optLong("downloadId", -1L)
                )
            )
        }
        return out
    }

    private fun write(context: Context, items: List<SavedVideo>) {
        val array = JSONArray()
        for (item in items) {
            array.put(
                JSONObject()
                    .put("key", item.key)
                    .put("title", item.title)
                    .put("fileName", item.fileName)
                    .put("downloadId", item.downloadId)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ITEMS, array.toString()).apply()
    }

    fun file(context: Context, item: SavedVideo): File? {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: return null
        return File(dir, item.fileName)
    }

    /** Queues a download and returns a message for the user. Throws on failure. */
    fun start(context: Context, key: String, title: String, url: String): String {
        require(url.startsWith("https://")) { "Only secure (https) downloads are allowed." }
        if (list(context).any { it.key == key }) return "\"$title\" is already in Downloads."
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
            ?: throw IllegalStateException("Storage is not available on this device.")
        val safe = key.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        val ext = url.substringBefore('?').substringAfterLast('.', "mp4").lowercase()
            .takeIf { it in setOf("mp4", "m4v", "webm") } ?: "mp4"
        val fileName = "$safe.$ext"
        File(dir, fileName).delete()
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(title)
            .setDescription("KUSHFLIX offline video")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_MOVIES, fileName)
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = manager.enqueue(request)
        write(context, list(context) + SavedVideo(key, title, fileName, id))
        return "Download started. Find \"$title\" in the Downloads tab."
    }

    fun progress(context: Context, item: SavedVideo): Progress {
        val file = file(context, item)
        val fileThere = file != null && file.exists() && file.length() > 0
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        manager.query(DownloadManager.Query().setFilterById(item.downloadId))?.use { c ->
            if (c.moveToFirst()) {
                val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val bytes = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                return Progress(
                    ready = status == DownloadManager.STATUS_SUCCESSFUL && fileThere,
                    failed = status == DownloadManager.STATUS_FAILED ||
                        (status == DownloadManager.STATUS_SUCCESSFUL && !fileThere),
                    paused = status == DownloadManager.STATUS_PAUSED,
                    bytes = bytes,
                    total = total
                )
            }
        }
        // The system no longer knows this download; trust the file on disk.
        return Progress(ready = fileThere, failed = !fileThere, paused = false, bytes = 0L, total = 0L)
    }

    fun remove(context: Context, item: SavedVideo) {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        try {
            manager.remove(item.downloadId)
        } catch (e: Exception) {
            // Already gone.
        }
        file(context, item)?.delete()
        write(context, list(context).filterNot { it.key == item.key })
    }
}

private fun megabytes(bytes: Long): String = "%.1f MB".format(bytes / 1048576.0)

@Composable
fun DownloadsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var items by remember { mutableStateOf(OfflineVideos.list(context)) }
    var progress by remember { mutableStateOf<Map<String, OfflineVideos.Progress>>(emptyMap()) }
    var playerUrl by remember { mutableStateOf<String?>(null) }
    var playerTitle by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            val current = OfflineVideos.list(context)
            val map = withContext(Dispatchers.IO) {
                current.associate { it.key to OfflineVideos.progress(context, it) }
            }
            items = current
            progress = map
            delay(1000)
        }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Spacer(Modifier.height(18.dp))
        Text("Downloads", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(5.dp))
        Text("Saved on this phone. They play without internet.", color = OfMuted, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        if (items.isEmpty()) {
            Text(
                "Nothing saved yet. Open Explore, choose Open films or NASA, and tap Download on a title.",
                color = OfMuted, fontSize = 13.sp
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(items, key = { it.key }) { item ->
                    val p = progress[item.key]
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = OfPanel),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(item.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            when {
                                p == null -> Text("Checking…", color = OfMuted, fontSize = 11.sp)
                                p.ready -> Text("Ready to watch offline · " + megabytes(p.bytes.coerceAtLeast(OfflineVideos.file(context, item)?.length() ?: 0L)), color = OfMuted, fontSize = 11.sp)
                                p.failed -> Text("Download failed. Remove it and try again.", color = OfError, fontSize = 11.sp)
                                else -> {
                                    val label = if (p.paused) "Paused, waiting for a connection" else "Downloading"
                                    if (p.total > 0) {
                                        Text("$label · ${megabytes(p.bytes)} of ${megabytes(p.total)}", color = OfMuted, fontSize = 11.sp)
                                        LinearProgressIndicator(
                                            progress = { (p.bytes.toFloat() / p.total.toFloat()).coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth(),
                                            color = OfAccent
                                        )
                                    } else {
                                        Text("$label…", color = OfMuted, fontSize = 11.sp)
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = OfAccent)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = p?.ready == true,
                                    onClick = {
                                        val f = OfflineVideos.file(context, item)
                                        if (f != null && f.exists()) {
                                            playerTitle = item.title
                                            playerUrl = Uri.fromFile(f).toString()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = OfAccent),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                                ) { Text("Play", fontSize = 12.sp) }
                                OutlinedButton(
                                    onClick = {
                                        OfflineVideos.remove(context, item)
                                        items = OfflineVideos.list(context)
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                                ) { Text("Remove", fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }
        }
    }
    playerUrl?.let { url ->
        ArchivePlayerDialog(title = playerTitle, videoUrl = url, onDismiss = { playerUrl = null })
    }
}
