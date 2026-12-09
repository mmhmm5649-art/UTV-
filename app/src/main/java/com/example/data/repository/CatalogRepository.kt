package com.example.data.repository

import com.example.data.tmdb.TmdbCredentials
import com.example.domain.model.AudioLanguage
import com.example.domain.model.ContentRail
import com.example.domain.model.Episode
import com.example.domain.model.MediaItem
import com.example.domain.model.Season
import com.example.domain.model.StreamSource
import com.example.domain.model.UserProfile
import com.example.domain.provider.ProviderAdapterState
import com.example.ui.state.QualityTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class HomeCatalogBundle(
    val featured: List<MediaItem>,
    val rails: List<ContentRail>,
    val allItems: List<MediaItem>,
    val classicsItems: List<MediaItem> = emptyList(),
    val errorMessage: String? = null,
)

interface CatalogRepository {
    val providerAdapters: StateFlow<List<ProviderAdapterState>>
        get() = MutableStateFlow(emptyList())

    val tmdbAuthStatusLabel: String
        get() = TmdbCredentials().authMode.statusLabel

    fun setProviderAdapterEnabled(providerId: String, enabled: Boolean) {}

    suspend fun loadHomeCatalog(forceRefresh: Boolean = false): HomeCatalogBundle
    suspend fun searchAllProviders(query: String): List<MediaItem>
    suspend fun searchAllProvidersPaginated(
        query: String,
        page: Int = 1,
        releaseYear: Int? = null,
        languageFilter: AudioLanguage? = null,
    ): List<MediaItem> = searchAllProviders(query)

    suspend fun loadByGenreOrLanguage(label: String): List<MediaItem>
    suspend fun loadByGenreOrLanguagePaginated(
        label: String,
        page: Int = 1,
    ): List<MediaItem> = loadByGenreOrLanguage(label)

    suspend fun loadSeasons(mediaItem: MediaItem): List<Season>
    suspend fun enrichDetails(mediaItem: MediaItem): MediaItem
    suspend fun resolveStreams(
        mediaItem: MediaItem,
        episode: Episode? = null,
        preferredQuality: QualityTarget = QualityTarget.AUTO,
    ): List<StreamSource>

    fun getSimilarItems(item: MediaItem, pool: List<MediaItem>): List<MediaItem>
    fun getProfiles(): List<UserProfile>
}
