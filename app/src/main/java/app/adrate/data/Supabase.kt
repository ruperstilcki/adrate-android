package app.adrate.data

import app.adrate.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.storage
import kotlinx.serialization.json.Json

/** Backend settings from local.properties / CI (SPEC §4.3). */
object Backend {
    val isConfigured: Boolean = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_KEY.isNotBlank()

    const val VIDEO_BUCKET = "ad-videos"
    const val THUMB_BUCKET = "ad-thumbnails"

    fun createClient(): SupabaseClient =
        createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY) {
            // Omitting nulls lets SQL parameter defaults apply; unknown fields keep old apps working.
            defaultSerializer = KotlinXSerializer(Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true })
            install(Auth)
            install(Postgrest)
            install(Storage)
        }
}

fun SupabaseClient.videoUrl(path: String): String = storage.from(Backend.VIDEO_BUCKET).publicUrl(path)

fun SupabaseClient.thumbnailUrl(path: String): String = storage.from(Backend.THUMB_BUCKET).publicUrl(path)
