package com.kushflix.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Wikimedia Commons direct-video provider with a strict licence allow-list. */
object WikimediaCommonsProvider : KushflixCatalogProvider, KushflixPlaybackProvider {
    override val providerId = "wikimedia-commons-open"
    override val displayName = "Wikimedia Commons Films"
    private const val API = "https://commons.wikimedia.org/w/api.php"

    override suspend fun search(query: String): List<ProviderTitle> = withContext(Dispatchers.IO) {
        val term = query.trim().take(80)
        val params = if (term.isBlank()) {
            mapOf(
                "action" to "query", "generator" to "categorymembers",
                "gcmtitle" to "Category:Blender_movies", "gcmtype" to "file",
                "gcmlimit" to "40", "prop" to "imageinfo",
                "iiprop" to "url|extmetadata", "format" to "json"
            )
        } else {
            mapOf(
                "action" to "query", "generator" to "search",
                "gsrsearch" to "filemime:video $term", "gsrnamespace" to "6",
                "gsrlimit" to "40", "prop" to "imageinfo",
                "iiprop" to "url|extmetadata", "format" to "json"
            )
        }
        val root = request(params)
        val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return@withContext emptyList()
        buildList {
            val keys = pages.keys()
            while (keys.hasNext()) {
                val page = pages.optJSONObject(keys.next()) ?: continue
                val fileTitle = page.optString("title")
                val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                if (!info.optString("mime").startsWith("video/")) continue
                val ext = info.optString("url").substringBefore("?").substringAfterLast('.').lowercase()
                if (ext !in setOf("mp4", "webm", "m4v")) continue
                val meta = info.optJSONObject("extmetadata") ?: continue
                val license = meta.optJSONObject("LicenseShortName")?.optString("value").orEmpty()
                val licenseUrl = meta.optJSONObject("LicenseUrl")?.optString("value").orEmpty()
                if (!allowed(license) || licenseUrl.isBlank()) continue
                val title = meta.optJSONObject("ObjectName")?.optString("value")
                    ?.replace(Regex("<[^>]*>"), " ")?.takeIf { it.isNotBlank() }
                    ?: fileTitle.removePrefix("File:").substringBeforeLast('.').replace('_', ' ')
                val desc = meta.optJSONObject("ImageDescription")?.optString("value")
                    ?.replace(Regex("<[^>]*>"), " ")?.take(500).orEmpty()
                add(ProviderTitle(providerId, fileTitle, title, desc, info.optString("thumburl"), licenseUrl))
            }
        }
    }

    override suspend fun resolve(title: ProviderTitle): PlaybackSource? = withContext(Dispatchers.IO) {
        require(title.providerId == providerId)
        val root = request(mapOf(
            "action" to "query", "titles" to title.contentId, "prop" to "imageinfo",
            "iiprop" to "url|extmetadata", "format" to "json"
        ))
        val pages = root.optJSONObject("query")?.optJSONObject("pages")
            ?: throw IllegalStateException("Commons file record is missing.")
        val keys = pages.keys()
        if (!keys.hasNext()) throw IllegalStateException("Commons file record is missing.")
        val info = pages.optJSONObject(keys.next())?.optJSONArray("imageinfo")?.optJSONObject(0)
            ?: throw IllegalStateException("No video file is listed.")
        val meta = info.optJSONObject("extmetadata") ?: throw IllegalStateException("Licence metadata is missing.")
        val license = meta.optJSONObject("LicenseShortName")?.optString("value").orEmpty()
        val licenseUrl = meta.optJSONObject("LicenseUrl")?.optString("value").orEmpty()
        if (!allowed(license) || licenseUrl.isBlank()) throw IllegalStateException("Unsupported or missing reuse licence.")
        val url = info.optString("url")
        val mime = info.optString("mime")
        if (!url.startsWith("https://") || !mime.startsWith("video/")) throw IllegalStateException("No direct video file is available.")
        PlaybackSource(url, mime, title.title, licenseUrl)
    }

    private fun allowed(name: String): Boolean {
        val value = name.trim().lowercase()
        return value == "public domain" || value == "cc0" ||
            value.startsWith("cc by ") || value.startsWith("cc by-sa ")
    }

    private fun request(params: Map<String, String>): JSONObject {
        val query = params.entries.joinToString("&") {
            URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
        }
        val connection = URL("$API?$query").openConnection() as HttpURLConnection
        return try {
            connection.setRequestProperty("User-Agent", "KUSHFLIX/0.4 open-media-catalogue")
            connection.connectTimeout = 15000
            connection.readTimeout = 20000
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream.bufferedReader().use { it.readText() }
            if (code !in 200..299) throw IllegalStateException("Wikimedia Commons HTTP $code.")
            JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }
}
