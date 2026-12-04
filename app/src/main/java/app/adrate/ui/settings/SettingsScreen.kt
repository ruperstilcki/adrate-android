package app.adrate.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.TimerOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.adrate.AppLocale
import app.adrate.BuildConfig
import app.adrate.R
import app.adrate.data.AppConfig
import app.adrate.data.MyStatus
import app.adrate.data.RpcError
import app.adrate.data.attempt
import app.adrate.ui.common.ConfirmDialog
import app.adrate.ui.common.SectionTitle
import app.adrate.ui.common.appContainer
import app.adrate.ui.common.pointsText
import app.adrate.util.formatDateTime
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBlockedUsers: () -> Unit,
    onAdmin: () -> Unit,
    onReports: () -> Unit,
    onMonetization: () -> Unit,
    onSignedOut: () -> Unit,
) {
    val container = appContainer()
    val context = LocalContext.current
    val resources = LocalResources.current
    val activity = LocalActivity.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val status by container.profile.status.collectAsStateWithLifecycle()
    val config by container.config.config.collectAsStateWithLifecycle()
    val privacyOptions by container.consent.privacyOptionsRequired.collectAsStateWithLifecycle()
    var languageDialog by remember { mutableStateOf(false) }
    var pauseOption by remember { mutableStateOf<String?>(null) }
    var deleteDialog by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { attempt { container.config.refresh() } }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_settings)) }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            SectionTitle(stringResource(R.string.settings_general))
            Item(
                Icons.Filled.Language,
                stringResource(R.string.settings_language),
                languageLabel(AppLocale.current(context)),
            ) { languageDialog = true }

            val s = status
            if (s != null && config.pauseAvailable) {
                SectionTitle(stringResource(R.string.settings_ads))
                PauseSection(s, config, onBuy = { pauseOption = it })
            }
            if (privacyOptions && activity != null) {
                Item(Icons.Filled.PrivacyTip, stringResource(R.string.settings_privacy_options)) {
                    container.consent.showPrivacyOptions(activity)
                }
            }

            SectionTitle(stringResource(R.string.settings_community))
            Item(Icons.Filled.Block, stringResource(R.string.settings_blocked_users), onClick = onBlockedUsers)

            if (s?.isAdmin == true) {
                SectionTitle(stringResource(R.string.settings_admin))
                Item(Icons.Filled.AdminPanelSettings, stringResource(R.string.admin_title), onClick = onAdmin)
                Item(Icons.Filled.Flag, stringResource(R.string.admin_reports), onClick = onReports)
                Item(Icons.Filled.MonetizationOn, stringResource(R.string.admin_monetization), onClick = onMonetization)
            }

            SectionTitle(stringResource(R.string.settings_about))
            Item(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.legal_terms)) {
                uri.openUri("${BuildConfig.LEGAL_BASE_URL}/terms.html")
            }
            Item(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.legal_privacy)) {
                uri.openUri("${BuildConfig.LEGAL_BASE_URL}/privacy-policy.html")
            }
            Item(Icons.Outlined.Info, stringResource(R.string.settings_version), BuildConfig.VERSION_NAME)

            SectionTitle(stringResource(R.string.settings_account))
            Item(Icons.AutoMirrored.Filled.Logout, stringResource(R.string.settings_sign_out)) {
                if (busy) return@Item
                busy = true
                scope.launch {
                    container.auth.signOut(activity ?: context)
                    onSignedOut()
                }
            }
            Item(
                Icons.Filled.DeleteForever,
                stringResource(R.string.settings_delete_account),
                stringResource(R.string.settings_delete_account_hint),
                danger = true,
            ) { deleteDialog = true }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (languageDialog) {
        LanguageDialog(
            current = AppLocale.current(context),
            onSelect = { tag ->
                languageDialog = false
                if (activity != null) AppLocale.set(activity, container.settings, tag)
            },
            onDismiss = { languageDialog = false },
        )
    }
    pauseOption?.let { option ->
        val price = if (option == "1h") config.pausePrice1h else config.pausePrice24h
        ConfirmDialog(
            title = stringResource(R.string.pause_confirm_title),
            text = stringResource(
                R.string.pause_confirm_text,
                stringResource(if (option == "1h") R.string.pause_1h else R.string.pause_24h),
                pointsText(price.toLong()),
            ),
            confirm = stringResource(R.string.pause_buy),
            onConfirm = {
                pauseOption = null
                scope.launch {
                    attempt { container.points.buyPause(option) }
                        .onSuccess {
                            container.profile.updateBalance(it.balance)
                            attempt { container.profile.refreshStatus() }
                            snackbar.showSnackbar(resources.getString(R.string.pause_bought))
                        }
                        .onFailure { snackbar.showSnackbar(resources.getString(RpcError.messageRes(it))) }
                }
            },
            onDismiss = { pauseOption = null },
        )
    }
    if (deleteDialog) {
        ConfirmDialog(
            title = stringResource(R.string.delete_title),
            text = stringResource(R.string.delete_text),
            confirm = stringResource(R.string.delete_confirm),
            destructive = true,
            onConfirm = {
                deleteDialog = false
                busy = true
                scope.launch {
                    attempt { container.profile.deleteAccount() }
                        .onSuccess {
                            container.auth.clearLocalSession(activity ?: context)
                            onSignedOut()
                        }
                        .onFailure {
                            busy = false
                            snackbar.showSnackbar(resources.getString(RpcError.messageRes(it)))
                        }
                }
            },
            onDismiss = { deleteDialog = false },
        )
    }
}

@Composable
private fun PauseSection(s: MyStatus, config: AppConfig, onBuy: (String) -> Unit) {
    val endsAt = s.pauseEndsAtMs?.takeIf { it > System.currentTimeMillis() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.TimerOff, contentDescription = null)
            Spacer(Modifier.padding(start = 12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.pause_title), style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (endsAt != null) stringResource(R.string.pause_active_until, formatDateTime(endsAt))
                    else stringResource(R.string.pause_text, config.interstitialEveryN),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onBuy("1h") },
                enabled = s.balance >= config.pausePrice1h,
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.pause_option, stringResource(R.string.pause_1h), pointsText(config.pausePrice1h.toLong()))) }
            OutlinedButton(
                onClick = { onBuy("24h") },
                enabled = s.balance >= config.pausePrice24h,
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.pause_option, stringResource(R.string.pause_24h), pointsText(config.pausePrice24h.toLong()))) }
        }
        Text(
            pluralStringResource(R.plurals.pause_max, config.pauseMaxHours, config.pauseMaxHours),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun Item(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    ListItem(
        headlineContent = { Text(title, color = color) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(icon, contentDescription = null, tint = color) },
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
}

@Composable
private fun languageLabel(tag: String): String = when (tag) {
    "en" -> stringResource(R.string.language_en)
    "sr-Latn" -> stringResource(R.string.language_sr_latn)
    else -> stringResource(R.string.language_system)
}

@Composable
private fun LanguageDialog(current: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_language)) },
        text = {
            Column {
                AppLocale.choices.forEach { tag ->
                    val selected = tag == current || (tag.isEmpty() && current !in AppLocale.choices)
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = selected, onClick = { onSelect(tag) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected, onClick = { onSelect(tag) })
                        Text(languageLabel(tag))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
