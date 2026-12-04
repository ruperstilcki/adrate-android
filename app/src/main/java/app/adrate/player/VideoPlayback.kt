package app.adrate.player

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.common.util.UnstableApi
import java.io.File

/**
 * Disk cache for ad videos (one per process: SimpleCache locks its folder). Saves traffic on
 * retries and when the next ad is prefetched (SPEC §7.3).
 */
@UnstableApi
class VideoCache(context: Context) {
    private val cache = SimpleCache(
        File(context.cacheDir, "video"),
        LeastRecentlyUsedCacheEvictor(150L shl 20),
        StandaloneDatabaseProvider(context),
    )

    val dataSourceFactory: DataSource.Factory = CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true))
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
}

@UnstableApi
class AdPlayerFactory(private val context: Context, private val cache: VideoCache) {

    fun create(): ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(cache.dataSourceFactory))
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        // No seek increments: the UI has no seek buttons and NoSeekPlayer blocks them anyway.
        .build()

    /** The storage path is the cache key, so a cached video survives URL changes. */
    fun mediaItem(url: String, cacheKey: String): MediaItem =
        MediaItem.Builder().setUri(url).setCustomCacheKey(cacheKey).build()
}
