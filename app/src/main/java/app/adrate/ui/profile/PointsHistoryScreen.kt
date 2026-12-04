package app.adrate.ui.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.adrate.AppContainer
import app.adrate.R
import app.adrate.data.LedgerEntry
import app.adrate.data.RpcError
import app.adrate.data.attempt
import app.adrate.ui.common.BackButton
import app.adrate.ui.common.Labels
import app.adrate.ui.common.Load
import app.adrate.ui.common.LoadContent
import app.adrate.ui.common.MessageBox
import app.adrate.ui.common.appViewModel
import app.adrate.ui.theme.DislikeRed
import app.adrate.ui.theme.LikeGreen
import app.adrate.util.formatTimestamp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class PointsHistoryViewModel(private val container: AppContainer) : ViewModel() {
    private val state = MutableStateFlow<Load<List<LedgerEntry>>>(Load.Loading)
    val entries: StateFlow<Load<List<LedgerEntry>>> = state

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            state.value = Load.Loading
            state.value = attempt { container.points.history() }
                .fold({ Load.Ready(it) }, { Load.Error(RpcError.messageRes(it)) })
        }
    }
}

/** Every change of the user's points (the ledger; SPEC §9.1). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PointsHistoryScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, _ -> PointsHistoryViewModel(c) }
    val entries by vm.entries.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.profile_points_history)) },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { padding ->
        LoadContent(entries, onRetry = vm::load, modifier = Modifier.padding(padding)) { list ->
            if (list.isEmpty()) {
                MessageBox(stringResource(R.string.points_history_empty), Modifier.padding(padding))
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(list, key = { it.id }) { e ->
                        ListItem(
                            headlineContent = { Text(stringResource(Labels.ledgerReason(e.reason))) },
                            supportingContent = {
                                Column {
                                    if (!e.note.isNullOrBlank()) Text(e.note)
                                    Text(formatTimestamp(e.createdAt), style = MaterialTheme.typography.labelSmall)
                                }
                            },
                            trailingContent = {
                                Text(
                                    (if (e.delta > 0) "+" else "") + e.delta,
                                    fontWeight = FontWeight.Bold,
                                    color = if (e.delta >= 0) LikeGreen else DislikeRed,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
