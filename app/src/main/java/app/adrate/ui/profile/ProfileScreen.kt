package app.adrate.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.adrate.R
import app.adrate.data.MyStatus
import app.adrate.data.RpcError
import app.adrate.data.attempt
import app.adrate.ui.common.Avatar
import app.adrate.ui.common.LoadingBox
import app.adrate.ui.common.appContainer
import app.adrate.ui.common.pluralQuantity
import app.adrate.ui.common.pointsText
import app.adrate.ui.onboarding.ProfileFields
import app.adrate.ui.onboarding.ProfileFieldsEditor
import app.adrate.ui.onboarding.ProfileFieldsSaver
import app.adrate.util.Levels
import kotlinx.coroutines.launch
import app.adrate.ui.common.MeterBar

/** Points, level and stats; the profile (nickname and optional demographics) can be edited (SPEC §9.4). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(onPointsHistory: () -> Unit) {
    val container = appContainer()
    val status by container.profile.status.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { attempt { container.profile.refreshStatus() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_profile)) },
                actions = {
                    if (!editing && status != null) {
                        IconButton(onClick = { editing = true }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.profile_edit))
                        }
                    }
                },
            )
        },
    ) { padding ->
        val s = status
        if (s == null) {
            LoadingBox(Modifier.padding(padding))
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            if (editing) {
                ProfileEditor(s, onDone = { editing = false })
            } else {
                Header(s)
                Spacer(Modifier.height(16.dp))
                PointsCard(s, onPointsHistory)
                Spacer(Modifier.height(16.dp))
                StatsCard(s)
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.profile_points_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Header(s: MyStatus) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(s.displayName, s.avatarUrl, size = 56.dp)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(s.displayName, style = MaterialTheme.typography.titleLarge)
            val level = Levels.forPoints(s.lifetimeEarned)
            Text(
                stringResource(R.string.profile_level, level.number),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun PointsCard(s: MyStatus, onPointsHistory: () -> Unit) {
    val level = Levels.forPoints(s.lifetimeEarned)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.profile_balance), style = MaterialTheme.typography.labelLarge)
            Text(
                pointsText(s.balance),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))
            val next = level.nextThreshold
            Text(
                if (next == null) {
                    stringResource(R.string.profile_level_max)
                } else {
                    (next - s.lifetimeEarned).let { left ->
                        pluralStringResource(R.plurals.level_next, left.pluralQuantity(), left, level.number + 1)
                    }
                },
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(4.dp))
            MeterBar(progress = { level.progress(s.lifetimeEarned) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onPointsHistory) {
                Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.profile_points_history))
            }
        }
    }
}

@Composable
private fun StatsCard(s: MyStatus) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StatRow(stringResource(R.string.profile_stat_ratings), s.ratingsTotal.toString())
            StatRow(stringResource(R.string.profile_stat_today), "${s.ratedToday} / ${s.dailyCap}")
            StatRow(stringResource(R.string.profile_stat_lifetime), pointsText(s.lifetimeEarned))
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ProfileEditor(s: MyStatus, onDone: () -> Unit) {
    val container = appContainer()
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(s.displayName) }
    var fields by rememberSaveable(stateSaver = ProfileFieldsSaver) { mutableStateOf(ProfileFields()) }
    var loaded by rememberSaveable { mutableStateOf(false) }
    var busy by rememberSaveable { mutableStateOf(false) }
    var errorRes by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(s.userId) {
        if (loaded) return@LaunchedEffect
        attempt { container.profile.details(s.userId) }.onSuccess { d ->
            fields = ProfileFields(d.birthYear?.toString().orEmpty(), d.gender, d.city.orEmpty())
        }
        loaded = true
    }

    Text(stringResource(R.string.profile_edit), style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(12.dp))
    OutlinedTextField(
        value = name,
        onValueChange = { name = it.take(30) },
        label = { Text(stringResource(R.string.profile_nickname)) },
        supportingText = { Text(stringResource(R.string.profile_nickname_hint)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.profile_optional_title), style = MaterialTheme.typography.titleSmall)
    Text(
        stringResource(R.string.profile_optional_text),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    if (!loaded) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else {
        ProfileFieldsEditor(fields, onChange = { fields = it })
    }
    if (errorRes != 0) {
        Spacer(Modifier.height(8.dp))
        Text(stringResource(errorRes), color = MaterialTheme.colorScheme.error)
    }
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = onDone, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.action_cancel)) }
        Button(
            enabled = loaded && !busy && name.trim().length >= 2,
            onClick = {
                scope.launch {
                    busy = true
                    errorRes = 0
                    attempt {
                        container.profile.updateProfile(name.trim(), fields.birthYear.toIntOrNull(), fields.gender, fields.city)
                    }.onSuccess { onDone() }.onFailure { errorRes = RpcError.messageRes(it) }
                    busy = false
                }
            },
            modifier = Modifier.weight(1f),
        ) { Text(stringResource(R.string.action_save)) }
    }
}
