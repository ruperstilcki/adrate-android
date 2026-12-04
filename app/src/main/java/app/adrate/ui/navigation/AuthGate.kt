package app.adrate.ui.navigation

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.adrate.AppContainer
import app.adrate.BuildConfig
import app.adrate.R
import app.adrate.data.Account
import app.adrate.data.Backend
import app.adrate.data.RpcError
import app.adrate.data.attempt
import app.adrate.ui.auth.SignInScreen
import app.adrate.ui.common.ErrorBox
import app.adrate.ui.common.Load
import app.adrate.ui.common.LoadingBox
import app.adrate.ui.common.appContainer
import app.adrate.ui.common.appViewModel
import app.adrate.ui.onboarding.OnboardingScreen
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Decides what the user sees before the app proper (SPEC §4.5): not configured, sign-in,
 * onboarding (terms, 18+), banned, update required, or the app. Kept outside the NavHost so these
 * screens never sit in the back stack.
 */
@Composable
fun AuthGate() {
    if (!Backend.isConfigured) {
        InfoScreen(Icons.Filled.Block, stringResource(R.string.not_configured_title), stringResource(R.string.not_configured_text))
        return
    }
    val container = appContainer()
    val account by container.auth.account.collectAsStateWithLifecycle(Account.Loading)
    when (val a = account) {
        Account.Loading -> LoadingBox()
        Account.SignedOut -> SignInScreen()
        is Account.SignedIn -> SignedIn(a.userId)
    }
}

class GateViewModel(private val container: AppContainer) : ViewModel() {
    private val loadState = MutableStateFlow<Load<Unit>>(Load.Loading)
    val load: StateFlow<Load<Unit>> = loadState
    private var loadedFor: String? = null

    fun loadFor(userId: String) {
        if (loadedFor == userId && loadState.value is Load.Ready) return
        loadedFor = userId
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            loadState.value = Load.Loading
            loadState.value = attempt {
                coroutineScope {
                    val config = async { container.config.refresh() }
                    container.profile.refreshStatus()
                    config.await()
                }
            }.fold({ Load.Ready(Unit) }, { Load.Error(RpcError.messageRes(it)) })
        }
    }
}

@Composable
private fun SignedIn(userId: String) {
    val container = appContainer()
    val vm = appViewModel { c, _ -> GateViewModel(c) }
    LaunchedEffect(userId) { vm.loadFor(userId) }
    val load by vm.load.collectAsStateWithLifecycle()
    val status by container.profile.status.collectAsStateWithLifecycle()
    val config by container.config.config.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current

    when (val l = load) {
        Load.Loading -> LoadingBox()
        is Load.Error -> ErrorBox(l.messageRes, onRetry = vm::reload)
        is Load.Ready -> {
            val s = status ?: return LoadingBox()
            when {
                s.banned -> InfoScreen(
                    Icons.Filled.Block,
                    stringResource(R.string.banned_title),
                    stringResource(R.string.banned_text),
                    action = stringResource(R.string.settings_sign_out),
                    onAction = { scope.launch { signOut(container, activity) } },
                )
                maxOf(s.minAppVersion, config.minAppVersion) > BuildConfig.VERSION_CODE -> InfoScreen(
                    Icons.Filled.SystemUpdate,
                    stringResource(R.string.update_title),
                    stringResource(R.string.update_text),
                )
                !s.termsOk -> OnboardingScreen(
                    initialName = s.displayName,
                    termsVersion = config.termsVersion,
                    onSignOut = { scope.launch { signOut(container, activity) } },
                )
                else -> {
                    AdsSetup(container, activity, config.admobEnabled)
                    AppNavHost(onSignedOut = { container.profile.clear() })
                }
            }
        }
    }
}

/** Consent and SDK start only while the admin has ads switched on (SPEC §10.4). */
@Composable
private fun AdsSetup(container: AppContainer, activity: Activity?, admobEnabled: Boolean) {
    val canRequest by container.consent.canRequestAds.collectAsStateWithLifecycle()
    LaunchedEffect(admobEnabled, activity) {
        if (admobEnabled && activity != null && container.interstitials.configured) container.consent.gather(activity)
    }
    LaunchedEffect(admobEnabled, canRequest) {
        if (admobEnabled && canRequest) container.interstitials.maybeInitialize()
    }
}

private suspend fun signOut(container: AppContainer, activity: Activity?) {
    container.profile.clear()
    container.auth.signOut(activity ?: container.application)
}

@Composable
fun InfoScreen(icon: ImageVector, title: String, text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            if (action != null && onAction != null) {
                Spacer(Modifier.height(24.dp))
                OutlinedButton(onClick = onAction) { Text(action) }
            }
        }
    }
}
