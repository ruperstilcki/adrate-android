package app.adrate.data

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.util.UUID

sealed interface Account {
    data object Loading : Account
    data object SignedOut : Account
    data class SignedIn(val userId: String, val email: String?) : Account
}

class SignInException(message: String) : Exception(message)

/** Google sign-in (SPEC §4.4): Credential Manager + Supabase ID-token login, as in Saldo. */
class AuthRepository(private val client: SupabaseClient, private val webClientId: String) {

    val account: Flow<Account> = client.auth.sessionStatus.map { status ->
        when (status) {
            is SessionStatus.Authenticated -> status.session.user?.let { Account.SignedIn(it.id, it.email) } ?: Account.SignedOut
            is SessionStatus.Initializing -> Account.Loading
            // Offline with a saved session: stay signed in; requests show their own network errors.
            is SessionStatus.RefreshFailure -> client.auth.currentUserOrNull()?.let { Account.SignedIn(it.id, it.email) }
                ?: Account.SignedOut
            is SessionStatus.NotAuthenticated -> Account.SignedOut
        }
    }.distinctUntilChanged()

    val googleConfigured: Boolean get() = webClientId.isNotBlank()

    /**
     * Shows Google's account picker; [activityContext] must be an Activity. Returns false when the
     * user closed the picker.
     */
    suspend fun signInWithGoogle(activityContext: Context): Boolean {
        if (!googleConfigured) throw SignInException("Google Web client ID is missing")
        val rawNonce = UUID.randomUUID().toString()
        val hashedNonce = MessageDigest.getInstance("SHA-256").digest(rawNonce.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val manager = CredentialManager.create(activityContext)
        val response: GetCredentialResponse = try {
            val option = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setNonce(hashedNonce)
                .build()
            manager.getCredential(activityContext, GetCredentialRequest.Builder().addCredentialOption(option).build())
        } catch (e: GetCredentialCancellationException) {
            return false
        } catch (e: NoCredentialException) {
            // No Google account offered in the bottom sheet: fall back to the full "Sign in with Google" flow.
            val option = GetSignInWithGoogleOption.Builder(webClientId).setNonce(hashedNonce).build()
            try {
                manager.getCredential(activityContext, GetCredentialRequest.Builder().addCredentialOption(option).build())
            } catch (e: GetCredentialCancellationException) {
                return false
            }
        }
        val token = GoogleIdTokenCredential.createFrom(response.credential.data).idToken
        client.auth.signInWith(IDToken) {
            idToken = token
            provider = Google
            nonce = rawNonce
        }
        return true
    }

    suspend fun signOut(context: Context) {
        attempt { client.auth.signOut(SignOutScope.LOCAL) }.onFailure { client.auth.clearSession() }
        // Next sign-in shows the account picker again instead of silently picking the same account.
        attempt { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }

    /** After delete_my_account the server session is gone; drop the local one. */
    suspend fun clearLocalSession(context: Context) {
        attempt { client.auth.clearSession() }
        attempt { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }
}
