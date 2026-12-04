package app.adrate

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import app.adrate.ads.ConsentManager
import app.adrate.ads.InterstitialController
import app.adrate.data.AdRepository
import app.adrate.data.AdUploader
import app.adrate.data.AdminRepository
import app.adrate.data.AppConfigRepository
import app.adrate.data.AuthRepository
import app.adrate.data.Backend
import app.adrate.data.CommentRepository
import app.adrate.data.PointsRepository
import app.adrate.data.ProfileRepository
import app.adrate.data.Settings
import app.adrate.player.AdPlayerFactory
import app.adrate.player.VideoCache
import io.github.jan.supabase.SupabaseClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Manual dependency container; one instance per process, owned by [AdRateApp].
 * Backend pieces are created lazily and only used when [Backend.isConfigured].
 */
@OptIn(UnstableApi::class)
class AppContainer(val application: Application) {

    /** For work that must outlive a screen (uploads, sign-out). */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = Settings(application)

    val supabase: SupabaseClient by lazy { Backend.createClient() }

    val auth by lazy { AuthRepository(supabase, BuildConfig.GOOGLE_WEB_CLIENT_ID) }
    val profile by lazy { ProfileRepository(supabase) }
    val ads by lazy { AdRepository(supabase) }
    val comments by lazy { CommentRepository(supabase) }
    val points by lazy { PointsRepository(supabase) }
    val config by lazy { AppConfigRepository(supabase) }
    val admin by lazy { AdminRepository(supabase) }
    val uploader by lazy { AdUploader(admin, applicationScope) }

    val videoCache by lazy { VideoCache(application) }
    val playerFactory by lazy { AdPlayerFactory(application, videoCache) }

    val consent by lazy { ConsentManager(application) }
    val interstitials by lazy {
        InterstitialController(application, settings, config.config, profile.status, consent, applicationScope)
    }
}
