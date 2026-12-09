package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.domain.model.ArtworkSource
import com.example.domain.model.AudioLanguage
import com.example.domain.model.ContinueWatchingEntry
import com.example.domain.model.MediaItem
import com.example.domain.model.MediaType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Entity(tableName = "my_list")
data class MyListEntity(
    @PrimaryKey val mediaId: String,
    val mediaType: String,
    val title: String,
    val overview: String,
    val releaseYear: Int?,
    val rating: String?,
    val qualityLabel: String,
    val language: String,
    val genresCsv: String,
    val artworkUrl: String?,
    val providerId: String,
    val providerName: String,
    val sourceIdentifier: String,
    val licenceLabel: String,
    val hasDirectPlayableStream: Boolean,
    val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "watch_progress")
data class WatchProgressEntity(
    @PrimaryKey val contentKey: String,
    val mediaId: String,
    val mediaType: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String?,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val episodeTitle: String?,
    val positionMs: Long,
    val durationMs: Long,
    val providerId: String,
    val sourceIdentifier: String,
    val streamUrl: String?,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Remembers per-series / per-title audio & subtitle language selections ("tel", "hin", "eng", etc.)
 * as well as subtitle on/off state and playback speed, inspired by PHOENIXA.
 */
@Entity(tableName = "series_track_preferences")
data class SeriesTrackPreferenceEntity(
    @PrimaryKey val seriesOrMediaId: String,
    val audioLanguageCode: String? = null,
    val subtitleLanguageCode: String? = null,
    val subtitlesEnabled: Boolean? = null,
    val playbackSpeed: Float? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Offline-friendly Room cache for TMDB discovery rails, regional catalogues, and search categories.
 * Composite primary key (`cacheCategoryKey` + `mediaId`) prevents duplicate rows when refreshing or paginating.
 */
@Entity(
    tableName = "cached_catalog_items",
    primaryKeys = ["cacheCategoryKey", "mediaId"],
)
data class CachedCatalogItemEntity(
    val cacheCategoryKey: String,
    val mediaId: String,
    val mediaType: String,
    val title: String,
    val overview: String,
    val releaseYear: Int?,
    val releaseDateIso: String?,
    val durationMinutes: Int?,
    val rating: String?,
    val qualityLabel: String,
    val primaryLanguage: String,
    val genresCsv: String,
    val castCsv: String,
    val directorOrCreator: String?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val providerId: String,
    val providerName: String,
    val sourceIdentifier: String,
    val licenceLabel: String,
    val hasDirectPlayableStream: Boolean,
    val isDubbed: Boolean,
    val isArchivalClassic: Boolean,
    val isCommercialRelease: Boolean,
    val hasVerifiedBackdrop: Boolean,
    val sortIndex: Int,
    val cachedAt: Long = System.currentTimeMillis(),
) {
    fun toMediaItem(): MediaItem {
        val posterArt = posterUrl?.takeIf { it.isNotBlank() }?.let {
            ArtworkSource.RemoteUrl(it, fallbackRes = com.example.R.drawable.img_hero_obsidian_horizon_1796727327870)
        } ?: ArtworkSource.LocalDrawable(com.example.R.drawable.img_hero_obsidian_horizon_1796727327870)
        val backdropArt = backdropUrl?.takeIf { it.isNotBlank() }?.let {
            ArtworkSource.RemoteUrl(it, fallbackRes = com.example.R.drawable.img_hero_obsidian_horizon_1796727327870)
        } ?: posterArt
        val resolvedMediaType = runCatching { MediaType.valueOf(mediaType) }.getOrDefault(MediaType.MOVIE)
        val resolvedLang = runCatching { AudioLanguage.valueOf(primaryLanguage) }.getOrDefault(AudioLanguage.ENGLISH)

        return MediaItem(
            id = mediaId,
            title = title,
            mediaType = resolvedMediaType,
            overview = overview,
            releaseYear = releaseYear,
            durationMinutes = durationMinutes,
            rating = rating,
            qualityLabel = qualityLabel,
            primaryLanguage = resolvedLang,
            genres = genresCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
            cast = castCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() },
            directorOrCreator = directorOrCreator,
            posterArtwork = posterArt,
            backdropArtwork = backdropArt,
            providerId = providerId,
            providerName = providerName,
            sourceIdentifier = sourceIdentifier,
            licenceLabel = licenceLabel,
            hasDirectPlayableStream = hasDirectPlayableStream,
            isDubbed = isDubbed,
            releaseDateIso = releaseDateIso,
            isArchivalClassic = isArchivalClassic,
            isCommercialRelease = isCommercialRelease,
            hasVerifiedBackdrop = hasVerifiedBackdrop,
        )
    }

    companion object {
        fun fromMediaItem(
            cacheCategoryKey: String,
            item: MediaItem,
            sortIndex: Int,
            cachedAt: Long = System.currentTimeMillis(),
        ): CachedCatalogItemEntity {
            val posterUrl = (item.posterArtwork as? ArtworkSource.RemoteUrl)?.url
            val backdropUrl = (item.backdropArtwork as? ArtworkSource.RemoteUrl)?.url
            return CachedCatalogItemEntity(
                cacheCategoryKey = cacheCategoryKey,
                mediaId = item.id,
                mediaType = item.mediaType.name,
                title = item.title,
                overview = item.overview,
                releaseYear = item.releaseYear,
                releaseDateIso = item.releaseDateIso,
                durationMinutes = item.durationMinutes,
                rating = item.rating,
                qualityLabel = item.qualityLabel,
                primaryLanguage = item.primaryLanguage.name,
                genresCsv = item.genres.joinToString(","),
                castCsv = item.cast.joinToString("|"),
                directorOrCreator = item.directorOrCreator,
                posterUrl = posterUrl,
                backdropUrl = backdropUrl,
                providerId = item.providerId,
                providerName = item.providerName,
                sourceIdentifier = item.sourceIdentifier,
                licenceLabel = item.licenceLabel,
                hasDirectPlayableStream = item.hasDirectPlayableStream,
                isDubbed = item.isDubbed,
                isArchivalClassic = item.isArchivalClassic,
                isCommercialRelease = item.isCommercialRelease,
                hasVerifiedBackdrop = item.hasVerifiedBackdrop,
                sortIndex = sortIndex,
                cachedAt = cachedAt,
            )
        }
    }
}

@Dao
interface MyListDao {
    @Query("SELECT * FROM my_list ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<MyListEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MyListEntity)

    @Query("DELETE FROM my_list WHERE mediaId = :mediaId")
    suspend fun deleteById(mediaId: String)

    @Query("SELECT EXISTS(SELECT 1 FROM my_list WHERE mediaId = :mediaId)")
    suspend fun exists(mediaId: String): Boolean
}

@Dao
interface WatchProgressDao {
    @Query("SELECT * FROM watch_progress ORDER BY updatedAt DESC LIMIT 20")
    fun observeContinueWatching(): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE contentKey = :contentKey LIMIT 1")
    suspend fun getByContentKey(contentKey: String): WatchProgressEntity?

    @Query("SELECT * FROM watch_progress WHERE mediaId = :mediaId ORDER BY updatedAt DESC")
    suspend fun getForMedia(mediaId: String): List<WatchProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WatchProgressEntity)

    @Query("DELETE FROM watch_progress WHERE contentKey = :contentKey")
    suspend fun deleteByKey(contentKey: String)

    @Query("DELETE FROM watch_progress")
    suspend fun clearAll()
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT query FROM search_history ORDER BY updatedAt DESC LIMIT 10")
    fun observeRecentQueries(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SearchHistoryEntity)

    @Query("DELETE FROM search_history")
    suspend fun clearAll()
}

@Dao
interface SeriesTrackPreferenceDao {
    @Query("SELECT * FROM series_track_preferences WHERE seriesOrMediaId = :seriesOrMediaId LIMIT 1")
    suspend fun getPreference(seriesOrMediaId: String): SeriesTrackPreferenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SeriesTrackPreferenceEntity)

    @Query("DELETE FROM series_track_preferences WHERE seriesOrMediaId = :seriesOrMediaId")
    suspend fun delete(seriesOrMediaId: String)
}

@Dao
interface CatalogCacheDao {
    @Query("SELECT * FROM cached_catalog_items WHERE cacheCategoryKey = :categoryKey ORDER BY sortIndex ASC")
    suspend fun getCategoryItems(categoryKey: String): List<CachedCatalogItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<CachedCatalogItemEntity>)

    @Query("DELETE FROM cached_catalog_items WHERE cacheCategoryKey = :categoryKey")
    suspend fun clearCategory(categoryKey: String)

    @Query("DELETE FROM cached_catalog_items WHERE cachedAt < :cutoffTimestampMs")
    suspend fun pruneStaleEntries(cutoffTimestampMs: Long)

    @Query("DELETE FROM cached_catalog_items")
    suspend fun clearAll()
}

/**
 * Persists user-added public GitHub repository URLs used as extension discovery sources.
 */
@Entity(tableName = "extension_repositories")
data class ExtensionRepositoryUrlEntity(
    @PrimaryKey val normalizedRepoUrl: String,
    val owner: String,
    val repoName: String,
    val defaultBranch: String,
    val manifestUrl: String,
    val lastSyncedAt: Long = System.currentTimeMillis(),
    val lastSyncStatus: String = "VERIFIED",
    val latestRemoteVersion: String? = null,
)

/**
 * Persists installed UTV extensions (including built-in Jellyfin, Public Domain Open Content,
 * and DEMO extensions plus user-installed public GitHub repository extensions), settings,
 * and health-check status.
 */
@Entity(tableName = "installed_extensions")
data class InstalledExtensionEntity(
    @PrimaryKey val extensionId: String,
    val name: String,
    val providerName: String,
    val version: String,
    val schemaVersion: Int,
    val minUtvApiVersion: Int,
    val description: String,
    val iconUrl: String?,
    val githubRepoUrl: String,
    val manifestUrl: String,
    val licenseSpdx: String,
    val isBuiltIn: Boolean,
    val isDemo: Boolean,
    val isInstalled: Boolean,
    val isEnabled: Boolean,
    val supportedLanguagesCsv: String,
    val supportedContentTypesCsv: String,
    val capabilitiesCsv: String,
    val supportedFormatsCsv: String,
    val rawManifestJson: String,
    val customEndpointOverride: String? = null,
    val preferredLanguageCode: String = "tel",
    val allowCrossProviderTmdbMatch: Boolean = true,
    val requestTimeoutMs: Long = 10_000L,
    val lastHealthStatus: String = "UNCHECKED",
    val lastHealthMessage: String = "Health check not run yet",
    val lastHealthLatencyMs: Long = 0L,
    val lastHealthCheckedAt: Long = 0L,
    val availableUpdateVersion: String? = null,
    val installedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Dao
interface ExtensionDao {
    @Query("SELECT * FROM installed_extensions ORDER BY isBuiltIn DESC, name ASC")
    fun observeAllExtensions(): Flow<List<InstalledExtensionEntity>>

    @Query("SELECT * FROM installed_extensions ORDER BY isBuiltIn DESC, name ASC")
    suspend fun getAllExtensions(): List<InstalledExtensionEntity>

    @Query("SELECT * FROM installed_extensions WHERE extensionId = :extensionId LIMIT 1")
    suspend fun getExtensionById(extensionId: String): InstalledExtensionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExtension(entity: InstalledExtensionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExtensions(entities: List<InstalledExtensionEntity>)

    @Query("DELETE FROM installed_extensions WHERE extensionId = :extensionId AND isBuiltIn = 0")
    suspend fun deleteExtensionById(extensionId: String)

    @Query("SELECT * FROM extension_repositories ORDER BY lastSyncedAt DESC")
    fun observeRepositories(): Flow<List<ExtensionRepositoryUrlEntity>>

    @Query("SELECT * FROM extension_repositories ORDER BY lastSyncedAt DESC")
    suspend fun getAllRepositories(): List<ExtensionRepositoryUrlEntity>

    @Query("SELECT * FROM extension_repositories WHERE normalizedRepoUrl = :repoUrl LIMIT 1")
    suspend fun getRepositoryByUrl(repoUrl: String): ExtensionRepositoryUrlEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRepository(entity: ExtensionRepositoryUrlEntity)

    @Query("DELETE FROM extension_repositories WHERE normalizedRepoUrl = :repoUrl")
    suspend fun deleteRepositoryByUrl(repoUrl: String)
}

@Database(
    entities = [
        MyListEntity::class,
        WatchProgressEntity::class,
        SearchHistoryEntity::class,
        SeriesTrackPreferenceEntity::class,
        CachedCatalogItemEntity::class,
        InstalledExtensionEntity::class,
        ExtensionRepositoryUrlEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class UtvDatabase : RoomDatabase() {
    abstract fun myListDao(): MyListDao
    abstract fun watchProgressDao(): WatchProgressDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun seriesTrackPreferenceDao(): SeriesTrackPreferenceDao
    abstract fun catalogCacheDao(): CatalogCacheDao
    abstract fun extensionDao(): ExtensionDao

    companion object {
        @Volatile
        private var instance: UtvDatabase? = null

        fun getInstance(context: Context): UtvDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    UtvDatabase::class.java,
                    "utv_streaming_db",
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
        }
    }
}

class UserLibraryRepository(
    private val database: UtvDatabase,
) {
    private val myListDao = database.myListDao()
    private val progressDao = database.watchProgressDao()
    private val searchDao = database.searchHistoryDao()
    private val trackPrefDao = database.seriesTrackPreferenceDao()

    val watchlistItems: Flow<List<MediaItem>> = myListDao.observeAll().map { entities ->
        entities.map { it.toMediaItem() }
    }

    val watchlistIds: Flow<Set<String>> = myListDao.observeAll().map { entities ->
        entities.map { it.mediaId }.toSet()
    }

    val continueWatching: Flow<List<ContinueWatchingEntry>> = progressDao.observeContinueWatching().map { list ->
        list.map { it.toDomain() }
    }

    val recentSearches: Flow<List<String>> = searchDao.observeRecentQueries()

    suspend fun toggleWatchlist(item: MediaItem) {
        if (myListDao.exists(item.id)) {
            myListDao.deleteById(item.id)
        } else {
            val artworkUrl = (item.posterArtwork as? ArtworkSource.RemoteUrl)?.url
            myListDao.upsert(
                MyListEntity(
                    mediaId = item.id,
                    mediaType = item.mediaType.name,
                    title = item.title,
                    overview = item.overview,
                    releaseYear = item.releaseYear,
                    rating = item.rating,
                    qualityLabel = item.qualityLabel,
                    language = item.primaryLanguage.name,
                    genresCsv = item.genres.joinToString(","),
                    artworkUrl = artworkUrl,
                    providerId = item.providerId,
                    providerName = item.providerName,
                    sourceIdentifier = item.sourceIdentifier,
                    licenceLabel = item.licenceLabel,
                    hasDirectPlayableStream = item.hasDirectPlayableStream,
                ),
            )
        }
    }

    suspend fun saveWatchProgress(entry: ContinueWatchingEntry) {
        if (entry.positionMs < 1_000L && entry.durationMs <= 0L) return
        val completed = entry.durationMs > 30_000L && entry.positionMs >= (entry.durationMs * 0.96).toLong()
        progressDao.upsert(
            WatchProgressEntity(
                contentKey = entry.contentKey,
                mediaId = entry.mediaId,
                mediaType = entry.mediaType.name,
                title = entry.title,
                subtitle = entry.subtitle,
                artworkUrl = entry.artworkUrl,
                seasonNumber = entry.seasonNumber,
                episodeNumber = entry.episodeNumber,
                episodeTitle = entry.episodeTitle,
                positionMs = if (completed) entry.durationMs else entry.positionMs,
                durationMs = entry.durationMs,
                providerId = entry.providerId,
                sourceIdentifier = entry.sourceIdentifier,
                streamUrl = entry.streamUrl,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun getSavedPositionMs(contentKey: String): Long {
        val saved = progressDao.getByContentKey(contentKey) ?: return 0L
        if (saved.durationMs > 30_000L && saved.positionMs >= (saved.durationMs * 0.95).toLong()) {
            return 0L // Restart from beginning if previously finished
        }
        return saved.positionMs.coerceAtLeast(0L)
    }

    suspend fun getEpisodeProgressMap(mediaId: String): Map<String, WatchProgressEntity> {
        return progressDao.getForMedia(mediaId).associateBy { it.contentKey }
    }

    suspend fun getTrackPreference(seriesOrMediaId: String): SeriesTrackPreferenceEntity? {
        return trackPrefDao.getPreference(seriesOrMediaId)
    }

    suspend fun saveAudioTrackPreference(seriesOrMediaId: String, audioLanguageCode: String?) {
        val existing = trackPrefDao.getPreference(seriesOrMediaId)
        trackPrefDao.upsert(
            (existing ?: SeriesTrackPreferenceEntity(seriesOrMediaId = seriesOrMediaId)).copy(
                audioLanguageCode = audioLanguageCode,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun saveSubtitleTrackPreference(
        seriesOrMediaId: String,
        subtitleLanguageCode: String?,
        subtitlesEnabled: Boolean,
    ) {
        val existing = trackPrefDao.getPreference(seriesOrMediaId)
        trackPrefDao.upsert(
            (existing ?: SeriesTrackPreferenceEntity(seriesOrMediaId = seriesOrMediaId)).copy(
                subtitleLanguageCode = subtitleLanguageCode,
                subtitlesEnabled = subtitlesEnabled,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun savePlaybackSpeedPreference(seriesOrMediaId: String, speed: Float) {
        val existing = trackPrefDao.getPreference(seriesOrMediaId)
        trackPrefDao.upsert(
            (existing ?: SeriesTrackPreferenceEntity(seriesOrMediaId = seriesOrMediaId)).copy(
                playbackSpeed = speed,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun clearWatchHistory() {
        progressDao.clearAll()
    }

    suspend fun recordSearch(query: String) {
        val clean = query.trim()
        if (clean.length >= 2) {
            searchDao.upsert(SearchHistoryEntity(query = clean))
        }
    }

    suspend fun clearSearchHistory() {
        searchDao.clearAll()
    }

    private fun MyListEntity.toMediaItem(): MediaItem {
        val art = artworkUrl?.let { ArtworkSource.RemoteUrl(it) }
            ?: ArtworkSource.RemoteUrl("https://archive.org/services/img/$sourceIdentifier")
        return MediaItem(
            id = mediaId,
            title = title,
            mediaType = runCatching { MediaType.valueOf(mediaType) }.getOrDefault(MediaType.MOVIE),
            overview = overview,
            releaseYear = releaseYear,
            durationMinutes = null,
            rating = rating,
            qualityLabel = qualityLabel,
            primaryLanguage = runCatching { AudioLanguage.valueOf(language) }.getOrDefault(AudioLanguage.ENGLISH),
            genres = genresCsv.split(",").filter { it.isNotBlank() },
            posterArtwork = art,
            backdropArtwork = art,
            providerId = providerId,
            providerName = providerName,
            sourceIdentifier = sourceIdentifier,
            licenceLabel = licenceLabel,
            hasDirectPlayableStream = hasDirectPlayableStream,
        )
    }

    private fun WatchProgressEntity.toDomain(): ContinueWatchingEntry = ContinueWatchingEntry(
        contentKey = contentKey,
        mediaId = mediaId,
        mediaType = runCatching { MediaType.valueOf(mediaType) }.getOrDefault(MediaType.MOVIE),
        title = title,
        subtitle = subtitle,
        artworkUrl = artworkUrl,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        episodeTitle = episodeTitle,
        positionMs = positionMs,
        durationMs = durationMs,
        providerId = providerId,
        sourceIdentifier = sourceIdentifier,
        streamUrl = streamUrl,
        updatedAt = updatedAt,
    )
}
