package app.adrate.ads

import android.app.Activity
import android.content.Context
import app.adrate.BuildConfig
import app.adrate.data.AppConfig
import app.adrate.data.MyStatus
import app.adrate.data.Settings
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest
import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError
import com.google.android.libraries.ads.mobile.sdk.common.PreloadConfiguration
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAdEventCallback
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAdPreloader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Google interstitials after ratings (SPEC §10). Points are never given for these ads: AdMob
 * forbids cash-convertible rewards, and our points may become money later.
 */
class InterstitialController(
    private val context: Context,
    private val settings: Settings,
    private val config: StateFlow<AppConfig>,
    private val status: StateFlow<MyStatus?>,
    private val consent: ConsentManager,
    private val scope: CoroutineScope,
) {
    private val unitId = BuildConfig.ADMOB_INTERSTITIAL_ID
    private val initialized = AtomicBoolean(false)

    /** A release build without real AdMob IDs never requests ads. */
    val configured: Boolean = unitId.isNotBlank() && BuildConfig.ADMOB_APP_ID.isNotBlank()

    /** Starts the SDK once ads are on and consent allows it; safe to call repeatedly. */
    fun maybeInitialize() {
        if (!configured || !config.value.admobEnabled || !consent.canRequestAds.value) return
        if (!initialized.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            MobileAds.initialize(context, InitializationConfig.Builder(BuildConfig.ADMOB_APP_ID).build()) {
                InterstitialAdPreloader.start(unitId, PreloadConfiguration(AdRequest.Builder(unitId).build()))
            }
        }
    }

    /**
     * Counts the rating and, when the policy allows, shows an interstitial. Returns when the ad was
     * closed (or right away when no ad is shown), so the caller can navigate afterwards.
     */
    suspend fun onRatingSubmitted(activity: Activity) {
        val state = InterstitialPolicy.afterRating(settings.interstitialState)
        settings.interstitialState = state
        val c = config.value
        val show = InterstitialPolicy.shouldShow(
            config = InterstitialPolicy.Config(
                enabled = c.admobEnabled && configured,
                everyN = c.interstitialEveryN,
                minIntervalMs = c.interstitialMinIntervalS * 1000L,
            ),
            state = state,
            nowMs = System.currentTimeMillis(),
            pauseEndsAtMs = status.value?.pauseEndsAtMs,
            canRequestAds = consent.canRequestAds.value && initialized.get(),
        )
        if (!show) return
        val ad = InterstitialAdPreloader.pollAd(unitId) ?: return // none ready: keep the counter, try next time
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val done = AtomicBoolean(false)
                fun finish() {
                    if (done.compareAndSet(false, true)) cont.resume(Unit)
                }
                ad.adEventCallback = object : InterstitialAdEventCallback {
                    override fun onAdShowedFullScreenContent() {
                        settings.interstitialState = InterstitialPolicy.afterShown(System.currentTimeMillis())
                    }

                    override fun onAdDismissedFullScreenContent() = finish()

                    override fun onAdFailedToShowFullScreenContent(fullScreenContentError: FullScreenContentError) = finish()
                }
                ad.show(activity)
            }
        }
    }
}
