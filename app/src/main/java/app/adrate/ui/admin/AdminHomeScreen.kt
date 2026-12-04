package app.adrate.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.adrate.AppContainer
import app.adrate.R
import app.adrate.data.AdStatsRow
import app.adrate.data.AdUploader
import app.adrate.data.RpcError
import app.adrate.data.attempt
import app.adrate.ui.common.BackButton
import app.adrate.ui.common.Load
import app.adrate.ui.common.LoadContent
import app.adrate.ui.common.MessageBox
import app.adrate.ui.common.StarsDisplay
import app.adrate.ui.common.Thumbnail
import app.adrate.ui.common.appViewModel
import app.adrate.util.formatDuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class AdminHomeViewModel(private val container: AppContainer) : ViewModel() {
    private val state = MutableStateFlow<Load<List<AdStatsRow>>>(Load.Loading)
    val ads: StateFlow<Load<List<AdStatsRow>>> = state
    private val refreshingState = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = refreshingState
    val upload: StateFlow<AdUploader.State> = container.uploader.state

    fun thumbnailUrl(path: String) = container.ads.thumbnailUrl(path)

    fun refresh(pull: Boolean = false) {
        viewModelScope.launch {
            if (pull) refreshingState.value = true else if (state.value !is Load.Ready) state.value = Load.Loading
            state.value = attempt { container.admin.adStats() }
                .fold({ Load.Ready(it) }, { Load.Error(RpcError.messageRes(it)) })
            refreshingState.value = false
        }
    }

    fun acknowledgeUpload() = container.uploader.acknowledge()
}

/** All ads with their numbers; new ads are uploaded from here (SPEC §11.1). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminHomeScreen(
    onBack: () -> Unit,
    onNewAd: () -> Unit,
    onOpenAd: (id: String, title: String) -> Unit,
    onReports: () -> Unit,
    onMonetization: () -> Unit,
) {
    val vm = appViewModel { c, _ -> AdminHomeViewModel(c) }
    val ads by vm.ads.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val upload by vm.upload.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    // A finished upload adds a row.
    LaunchedEffect(upload) { if (upload is AdUploader.State.Done) vm.refresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.admin_title)) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    IconButton(onClick = onReports) {
                        Icon(Icons.Filled.Flag, contentDescription = stringResource(R.string.admin_reports))
                    }
                    IconButton(onClick = onMonetization) {
                        Icon(Icons.Filled.MonetizationOn, contentDescription = stringResource(R.string.admin_monetization))
                    }
                },
            )
        },
        floatingActionButton = {
            if (upload !is AdUploader.State.Uploading) {
                ExtendedFloatingActionButton(
                    onClick = onNewAd,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.admin_new_ad)) },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            UploadBanner(upload, onDismiss = vm::acknowledgeUpload, onOpen = onOpenAd)
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { vm.refresh(pull = true) },
                modifier = Modifier.fillMaxSize(),
            ) {
                LoadContent(ads, onRetry = { vm.refresh() }) { list ->
                    if (list.isEmpty()) {
                        MessageBox(stringResource(R.string.admin_no_ads))
                    } else {
                        LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp)) {
                            items(list, key = { it.id }) { ad ->
                                AdRow(ad, vm.thumbnailUrl(ad.thumbnailPath)) { onOpenAd(ad.id, ad.title) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UploadBanner(state: AdUploader.State, onDismiss: () -> Unit, onOpen: (id: String, title: String) -> Unit) {
    when (state) {
        AdUploader.State.Idle -> Unit
        is AdUploader.State.Uploading -> Card(Modifier.fillMaxWidth().padding(16.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.upload_in_progress, state.title), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
            }
        }
        is AdUploader.State.Done -> Card(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.upload_done), modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    onDismiss()
                    onOpen(state.adId, state.title)
                }) { Text(stringResource(R.string.action_open)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) }
            }
        }
        is AdUploader.State.Failed -> Card(
            Modifier.fillMaxWidth().padding(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        ) {
            Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.upload_failed, stringResource(state.messageRes)),
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) }
            }
        }
    }
}

@Composable
private fun AdRow(ad: AdStatsRow, thumbnailUrl: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.padding(12.dp)) {
            Thumbnail(thumbnailUrl, Modifier.width(96.dp).height(54.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(ad.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${ad.brand} · ${formatDuration(ad.durationMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(if (ad.isActive) R.string.admin_active else R.string.admin_inactive),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (ad.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                    if (ad.ratings > 0) {
                        StarsDisplay(ad.avgStars, size = 12.dp)
                        Text("%.1f".format(ad.avgStars), style = MaterialTheme.typography.labelMedium)
                    }
                }
                Text(
                    stringResource(R.string.admin_row_numbers, ad.viewsCompleted, ad.viewsStarted, ad.ratings, ad.pointsPaid),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
