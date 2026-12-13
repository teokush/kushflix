package com.kushflix.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Stable, in-process extension contract for KUSHFLIX content integrations.
 *
 * Providers must be implemented as reviewed native adapters. This deliberately
 * does not execute downloaded code, install opaque APK/ZIP modules, or accept
 * arbitrary stream URLs from untrusted catalogues.
 */
data class ProviderTitle(
    val providerId: String,
    val contentId: String,
    val title: String,
    val description: String = "",
    val posterUrl: String? = null,
    val licenceUrl: String? = null
)

data class PlaybackSource(
    val url: String,
    val mimeType: String? = null,
    val displayName: String,
    val licenceUrl: String
)

interface KushflixCatalogProvider {
    val providerId: String
    val displayName: String
    suspend fun search(query: String): List<ProviderTitle>
}

interface KushflixPlaybackProvider {
    val providerId: String
    suspend fun resolve(title: ProviderTitle): PlaybackSource?
}

/** Native adapter for the existing Internet Archive public-domain / openly licensed catalogue. */
object InternetArchiveProvider : KushflixCatalogProvider, KushflixPlaybackProvider {
    override val providerId: String = "internet-archive-open"
    override val displayName: String = "Internet Archive Open Films"

    override suspend fun search(query: String): List<ProviderTitle> =
        OpenFilmCatalog.search(query).map { film ->
            ProviderTitle(
                providerId = providerId,
                contentId = film.identifier,
                title = film.title,
                description = film.description,
                licenceUrl = film.licenseUrl
            )
        }

    override suspend fun resolve(title: ProviderTitle): PlaybackSource? {
        require(title.providerId == providerId) { "This title belongs to a different provider." }
        val licence = title.licenceUrl?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("The source record has no licence metadata.")
        // The resolver independently rechecks archive metadata before returning a playable URL.
        val video = resolveArchiveVideo(title.contentId)
        val extension = video.fileName.substringAfterLast('.', "").lowercase()
        val mime = when (extension) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            else -> null
        }
        return PlaybackSource(
            url = video.url,
            mimeType = mime,
            displayName = video.fileName,
            licenceUrl = licence
        )
    }
}

/** Implementations are registered explicitly in app code; external binaries are never loaded. */
data class ProviderModuleInfo(
    val id: String,
    val name: String,
    val category: String,
    val status: String,
    val detail: String
)

object ProviderModuleRegistry {
    val catalogProviders: List<KushflixCatalogProvider> = listOf(InternetArchiveProvider, WikimediaCommonsProvider, LibraryOfCongressProvider)
    val playbackProviders: List<KushflixPlaybackProvider> = listOf(InternetArchiveProvider, WikimediaCommonsProvider)

    val modules = listOf(
        ProviderModuleInfo(
            id = "internet-archive-open",
            name = "Open Films",
            category = "Public-domain / openly licensed video",
            status = "Connected native catalogue + playback adapter",
            detail = "Registered through the provider interfaces. Searches public-domain / selected Creative Commons items and rechecks source licence metadata before resolving a playable file."
        ),
        ProviderModuleInfo(
            id = "wikimedia-commons-open",
            name = "Wikimedia Commons + Blender Open Movies",
            category = "Public-domain / openly licensed video",
            status = "Connected native catalogue + playback adapter",
            detail = "Starts with Blender open-movie video files, then supports Commons video search. Direct playback is rechecked against public-domain, CC0, CC BY or CC BY-SA licence metadata."
        ),
        ProviderModuleInfo(
            id = "loc-national-screening-room",
            name = "Library of Congress — National Screening Room",
            category = "Film archive / historical cinema",
            status = "Connected searchable catalogue",
            detail = "Searches the official Library of Congress collection. Viewing opens the original loc.gov item page because rights and permitted reuse vary by individual film."
        ),
        ProviderModuleInfo(
            id = "tmdb-metadata",
            name = "TMDB",
            category = "Movie and TV metadata",
            status = "Metadata connected",
            detail = "Provides discovery, posters and descriptions. TMDB does not provide the movie or episode video files."
        ),
        ProviderModuleInfo(
            id = "synthetiq-modules",
            name = "Synthetiq Modules",
            category = "External module catalogue",
            status = "Awaiting compatibility and reuse permission",
            detail = "The public repository contains signed, compiled module packages for Synthetiq Player, not editable source. Its repository has no declared open-source licence. KUSHFLIX cannot safely or lawfully bundle or execute those packages without permission and a documented integration contract."
        )
    )
}

@Composable
fun ProviderModulesScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Provider modules", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "A modular foundation for adding reviewed content catalogues and authorised playback sources to KUSHFLIX.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
            )
        }
        items(ProviderModuleRegistry.modules, key = { it.id }) { module ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(module.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(module.category, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(module.status, style = MaterialTheme.typography.labelLarge)
                    Text(module.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (module.id == "synthetiq-modules") {
                        OutlinedButton(onClick = {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/kas021/Synthetiq-Modules"))
                            )
                        }) {
                            Text("View original module catalogue")
                        }
                    }
                }
            }
        }
        item { WikimediaCommonsBrowseSection() }
        item { LibraryOfCongressBrowseSection() }
        item {
            Text(
                "Security rule: modules are not downloaded and executed as code. Each provider must be reviewed, have documented reuse rights, identify its content source, and return media only when distribution is authorised.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
            )
        }
    }
}
