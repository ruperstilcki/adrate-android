package app.adrate.ads

import android.app.Activity
import android.content.Context
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Google's consent message (UMP) for ads (SPEC §10.4). Asked only while ads are switched on, so
 * nobody sees a consent dialog for ads that never appear.
 */
class ConsentManager(context: Context) {
    private val info: ConsentInformation = UserMessagingPlatform.getConsentInformation(context)

    private val canRequestState = MutableStateFlow(info.canRequestAds())
    val canRequestAds: StateFlow<Boolean> = canRequestState

    private val privacyOptionsState = MutableStateFlow(false)

    /** Whether Settings must offer "Privacy options" (EEA/UK users). */
    val privacyOptionsRequired: StateFlow<Boolean> = privacyOptionsState

    private var gathering = false

    fun gather(activity: Activity) {
        if (gathering) return
        gathering = true
        val params = ConsentRequestParameters.Builder().build()
        info.requestConsentInfoUpdate(
            activity,
            params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                    gathering = false
                    update()
                }
            },
            {
                gathering = false
                update()
            },
        )
        // Consent from an earlier session is usable right away.
        update()
    }

    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { update() }
    }

    private fun update() {
        canRequestState.value = info.canRequestAds()
        privacyOptionsState.value =
            info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
    }
}
