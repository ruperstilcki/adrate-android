package app.adrate.ui.onboarding

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.adrate.BuildConfig
import app.adrate.R
import app.adrate.data.Catalog
import app.adrate.data.RpcError
import app.adrate.data.attempt
import app.adrate.ui.common.Labels
import app.adrate.ui.common.appContainer
import kotlinx.coroutines.launch

/** First run and new terms (SPEC §6.1): nickname, 18+, terms; demographics are optional. */
@Composable
fun OnboardingScreen(initialName: String, termsVersion: Int, onSignOut: () -> Unit) {
    val container = appContainer()
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    var name by rememberSaveable { mutableStateOf(initialName.takeIf { it != "User" }.orEmpty()) }
    var adult by rememberSaveable { mutableStateOf(false) }
    var terms by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable(stateSaver = ProfileFieldsSaver) { mutableStateOf(ProfileFields()) }
    var busy by rememberSaveable { mutableStateOf(false) }
    var errorRes by rememberSaveable { mutableIntStateOf(0) }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        ) {
            Text(stringResource(R.string.onboarding_title), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.onboarding_text), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(30) },
                label = { Text(stringResource(R.string.profile_nickname)) },
                supportingText = { Text(stringResource(R.string.profile_nickname_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.profile_optional_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.profile_optional_text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            ProfileFieldsEditor(details, onChange = { details = it })
            Spacer(Modifier.height(16.dp))
            CheckRow(adult, { adult = it }, stringResource(R.string.onboarding_adult))
            CheckRow(terms, { terms = it }, stringResource(R.string.onboarding_terms))
            Row {
                TextButton(onClick = { uri.openUri("${BuildConfig.LEGAL_BASE_URL}/terms.html") }) {
                    Text(stringResource(R.string.legal_terms))
                }
                TextButton(onClick = { uri.openUri("${BuildConfig.LEGAL_BASE_URL}/privacy-policy.html") }) {
                    Text(stringResource(R.string.legal_privacy))
                }
            }
            Text(
                stringResource(R.string.onboarding_points_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (errorRes != 0) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(errorRes), color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(20.dp))
            Button(
                enabled = !busy && adult && terms && name.trim().length >= 2,
                onClick = {
                    scope.launch {
                        busy = true
                        errorRes = 0
                        val birthYear = details.birthYear.toIntOrNull()
                        attempt {
                            container.profile.completeOnboarding(
                                name.trim(), adult, termsVersion, birthYear, details.gender, details.city,
                            )
                        }.onFailure { errorRes = RpcError.messageRes(it) }
                        busy = false
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(stringResource(R.string.onboarding_continue)) }
            TextButton(onClick = onSignOut, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(R.string.settings_sign_out))
            }
        }
    }
}

@Composable
private fun CheckRow(checked: Boolean, onChange: (Boolean) -> Unit, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Optional demographics, shared by onboarding and the profile editor. */
data class ProfileFields(val birthYear: String = "", val gender: String? = null, val city: String = "")

val ProfileFieldsSaver = listSaver<ProfileFields, String>(
    save = { listOf(it.birthYear, it.gender.orEmpty(), it.city) },
    restore = { ProfileFields(it[0], it[1].ifEmpty { null }, it[2]) },
)

@Composable
fun ProfileFieldsEditor(fields: ProfileFields, onChange: (ProfileFields) -> Unit) {
    OutlinedTextField(
        value = fields.birthYear,
        onValueChange = { v -> onChange(fields.copy(birthYear = v.filter(Char::isDigit).take(4))) },
        label = { Text(stringResource(R.string.profile_birth_year)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.profile_gender), style = MaterialTheme.typography.labelLarge)
    GenderPicker(fields.gender) { onChange(fields.copy(gender = it)) }
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = fields.city,
        onValueChange = { v -> onChange(fields.copy(city = v.take(60))) },
        label = { Text(stringResource(R.string.profile_city)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun GenderPicker(selected: String?, onSelect: (String?) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        val options = listOf<String?>(null) + Catalog.genders
        options.forEachIndexed { i, key ->
            SegmentedButton(
                selected = selected == key,
                onClick = { onSelect(key) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                label = { Text(stringResource(Labels.gender(key ?: "unknown")), maxLines = 1) },
            )
        }
    }
}
