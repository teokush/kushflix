package com.kushflix.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Library of Congress National Screening Room catalogue.
 * Playback remains on loc.gov because rights differ by individual item.
 */
object LibraryOfCongressProvider : KushflixCatalogProvider {
    override val providerId = "loc-national-screening-room"
    override val displayName = "Library of Congress National Screening Room"
    private const val API = "https://www.loc.gov/collections/national-screening-room/"

    override suspend fun search(query: String): List<ProviderTitle> = withContext(Dispatchers.IO) {
        val params = buildList {
            add("fo=json")
            add("c=30")
            if (query.isNotBlank()) add("q=" + URLEncoder.encode(query.trim().take(100), "UTF-8"))
        }.joinToString("&")
        val connection = URL("$API?$params").openConnection() as HttpURLConnection
        try {
            connection.setRequestProperty("User-Agent", "KUSHFLIX/0.4 (Library of Congress catalogue integration)")
            connection.connectTimeout = 15000
            connection.readTimeout = 20000
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) throw IllegalStateException("Library of Congress returned HTTP $code.")
            val results = JSONObject(body).optJSONArray("results") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val itemUrl = item.optString("id").takeIf { it.startsWith("http") } ?: continue
                    val onlineFormats = item.optJSONArray("online_format")
                    val hasVideo = onlineFormats?.let { formats ->
                        (0 until formats.length()).any { formats.optString(it).contains("video", ignoreCase = true) }
                    } ?: false
                    if (!hasVideo) continue
                    val title = item.optString("title").takeIf { it.isNotBlank() } ?: continue
                    val description = item.optString("description")
                        .replace(Regex("<[^>]*>"), " ")
                        .replace(Regex("\\s+"), " ")
                        .take(500)
                    add(
                        ProviderTitle(
                            providerId = providerId,
                            contentId = itemUrl.replaceFirst("http://", "https://"),
                            title = title,
                            description = description,
                            posterUrl = item.optString("image").takeIf { it.startsWith("https://") }
                        )
                    )
                }
            }
        } finally {
            connection.disconnect()
        }
    }
}
