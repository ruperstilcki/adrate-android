package app.adrate.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.adrate.AppContainer
import app.adrate.R
import app.adrate.data.ReportRow
import app.adrate.data.RpcError
import app.adrate.data.attempt
import app.adrate.ui.common.BackButton
import app.adrate.ui.common.ConfirmDialog
import app.adrate.ui.common.Labels
import app.adrate.ui.common.Load
import app.adrate.ui.common.LoadContent
import app.adrate.ui.common.MessageBox
import app.adrate.ui.common.appViewModel
import app.adrate.util.formatTimestamp
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ReportsViewModel(private val container: AppContainer) : ViewModel() {
    private val state = MutableStateFlow<Load<List<ReportRow>>>(Load.Loading)
    val reports: StateFlow<Load<List<ReportRow>>> = state
    private val messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val message: SharedFlow<Int> = messages

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            if (state.value !is Load.Ready) state.value = Load.Loading
            state.value = attempt { container.admin.reports() }
                .fold({ Load.Ready(it) }, { Load.Error(RpcError.messageRes(it)) })
        }
    }

    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            attempt { block() }.onFailure { messages.tryEmit(RpcError.messageRes(it)) }
            load()
        }
    }

    fun setHidden(r: ReportRow, hidden: Boolean) = act { container.admin.setCommentHidden(r.commentId, hidden) }
    fun resolve(r: ReportRow) = act { container.admin.resolveReports(r.commentId) }
    fun setBanned(r: ReportRow, banned: Boolean) = act { container.admin.setBanned(r.authorId, banned) }
}

/** Reported comments: hide, dismiss the reports, or ban the author (SPEC §8.4). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, _ -> ReportsViewModel(c) }
    val reports by vm.reports.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var banTarget by remember { mutableStateOf<ReportRow?>(null) }
    LaunchedEffect(vm) { vm.message.collect { snackbar.showSnackbar(resources.getString(it)) } }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.admin_reports)) }, navigationIcon = { BackButton(onBack) })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LoadContent(reports, onRetry = vm::load, modifier = Modifier.padding(padding)) { list ->
            if (list.isEmpty()) {
                MessageBox(stringResource(R.string.reports_empty), Modifier.padding(padding))
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(list, key = { it.commentId }) { r ->
                        ReportCard(
                            r,
                            onHide = { vm.setHidden(r, !r.hidden) },
                            onResolve = { vm.resolve(r) },
                            onBan = { if (r.authorBanned) vm.setBanned(r, false) else banTarget = r },
                        )
                    }
                }
            }
        }
    }

    banTarget?.let { r ->
        ConfirmDialog(
            title = stringResource(R.string.reports_ban_title, r.authorName),
            text = stringResource(R.string.reports_ban_text),
            confirm = stringResource(R.string.reports_ban),
            destructive = true,
            onConfirm = {
                vm.setBanned(r, true)
                banTarget = null
            },
            onDismiss = { banTarget = null },
        )
    }
}

@Composable
private fun ReportCard(r: ReportRow, onHide: () -> Unit, onResolve: () -> Unit, onBan: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(r.adTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                r.authorName + if (r.authorBanned) " · " + stringResource(R.string.reports_banned) else "",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(r.body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 6.dp))
            Text(
                stringResource(
                    R.string.reports_meta,
                    r.openReports,
                    r.reasons.map { stringResource(Labels.reportReason(it)) }.joinToString(", "),
                    formatTimestamp(r.lastReportedAt),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (r.hidden) {
                Text(stringResource(R.string.reports_hidden), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                OutlinedButton(onClick = onHide) {
                    Text(stringResource(if (r.hidden) R.string.reports_unhide else R.string.reports_hide))
                }
                OutlinedButton(onClick = onResolve) { Text(stringResource(R.string.reports_dismiss)) }
                TextButton(onClick = onBan) {
                    Text(
                        stringResource(if (r.authorBanned) R.string.reports_unban else R.string.reports_ban),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
