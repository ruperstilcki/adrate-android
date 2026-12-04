package app.adrate.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The signed-in user's status, profile and account (SPEC §6). */
class ProfileRepository(private val client: SupabaseClient) {

    private val statusState = MutableStateFlow<MyStatus?>(null)

    /** Last known my_status(); null until loaded (or after sign-out). */
    val status: StateFlow<MyStatus?> = statusState

    suspend fun refreshStatus(): MyStatus =
        client.postgrest.rpc("my_status").decodeAs<MyStatus>().also { statusState.value = it }

    fun clear() {
        statusState.value = null
    }

    /** Applies a new balance the server returned, without another round trip. */
    fun updateBalance(balance: Long, earned: Int = 0, ratedOne: Boolean = false) {
        statusState.update { s ->
            s?.copy(
                balance = balance,
                lifetimeEarned = s.lifetimeEarned + earned,
                ratedToday = s.ratedToday + if (earned > 0) 1 else 0,
                ratingsTotal = s.ratingsTotal + if (ratedOne) 1 else 0,
            )
        }
    }

    suspend fun completeOnboarding(
        displayName: String,
        isAdult: Boolean,
        termsVersion: Int,
        birthYear: Int?,
        gender: String?,
        city: String?,
    ) {
        client.postgrest.rpc(
            "complete_onboarding",
            OnboardingParams(displayName, isAdult, termsVersion, birthYear, gender, city?.takeIf { it.isNotBlank() }),
        )
        refreshStatus()
    }

    suspend fun details(userId: String): ProfileDetails =
        client.from("profile_details").select { filter { eq("user_id", userId) } }
            .decodeSingleOrNull<ProfileDetails>() ?: ProfileDetails()

    suspend fun updateProfile(displayName: String, birthYear: Int?, gender: String?, city: String?) {
        client.postgrest.rpc(
            "update_my_profile",
            ProfileParams(displayName, birthYear, gender, city?.takeIf { it.isNotBlank() }),
        )
        refreshStatus()
    }

    suspend fun deleteAccount() {
        client.postgrest.rpc("delete_my_account")
        clear()
    }

    @Serializable
    private data class OnboardingParams(
        @SerialName("p_display_name") val displayName: String,
        @SerialName("p_is_adult") val isAdult: Boolean,
        @SerialName("p_terms_version") val termsVersion: Int,
        @SerialName("p_birth_year") val birthYear: Int? = null,
        @SerialName("p_gender") val gender: String? = null,
        @SerialName("p_city") val city: String? = null,
    )

    @Serializable
    private data class ProfileParams(
        @SerialName("p_display_name") val displayName: String,
        @SerialName("p_birth_year") val birthYear: Int? = null,
        @SerialName("p_gender") val gender: String? = null,
        @SerialName("p_city") val city: String? = null,
    )
}
