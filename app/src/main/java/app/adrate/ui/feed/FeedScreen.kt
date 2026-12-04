package app.adrate.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.adrate.AppContainer
import app.adrate.R
import app.adrate.data.FeedAd
import app.adrate.data.MyStatus
import app.adrate.data.RpcError
import app.adrate.data.attempt
import app.adrate.ui.common.ErrorBox
import app.adrate.ui.common.Labels
import app.adrate.ui.common.Load
import app.adrate.ui.common.LoadingBox
import app.adrate.ui.common.MessageBox
import app.adrate.ui.common.PointsBadge
import app.adrate.ui.common.Thumbnail
import app.adrate.ui.common.appViewModel
import app.adrate.util.formatDuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class FeedViewModel(private val container: AppContainer) : ViewModel() {
    private val state = MutableStateFlow<Load<List<FeedAd>>>(Load.Loading)
    val ads: StateFlow<Load<List<FeedAd>>> = state
    val status: StateFlow<MyStatus?> = container.profile.status
    private val refreshingState = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = refreshingState

    fun thumbnailUrl(path: String) = container.ads.thumbnailUrl(path)

    fun refresh(pull: Boolean = false) {
        viewModelScope.launch {
            if (pull) refreshingState.value = true else if (state.value !is Load.Ready) state.value = Load.Loading
            val result = attempt { container.ads.feed() }
            attempt { container.profile.refreshStatus() }
            state.value = result.fold({ Load.Ready(it) }, { Load.Error(RpcError.messageRes(it)) })
            refreshingState.value = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(onWatch: (String) -> Unit, onRate: (FeedAd, String) -> Unit) {
    val vm = appViewModel { c, _ -> FeedViewModel(c) }
    val ads by vm.ads.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    // Coming back from a rating: the list and the balance have changed.
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold) },
                actions = { status?.let { PointsBadge(it.balance, Modifier.padding(end = 12.dp)) } },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { vm.refresh(pull = true) },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when (val s = ads) {
                Load.Loading -> LoadingBox()
                is Load.Error -> ErrorBox(s.messageRes, onRetry = { vm.refresh() })
                is Load.Ready -> if (s.data.isEmpty()) {
                    Column(Modifier.fillMaxSize()) {
                        status?.let { DailyProgress(it) }
                        MessageBox(stringResource(R.string.feed_empty), action = stringResource(R.string.action_refresh), onAction = { vm.refresh() })
                    }
                } else {
                    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                        status?.let { item { DailyProgress(it) } }
                        items(s.data, key = { it.id }) { ad ->
                            AdCard(
                                ad = ad,
                                thumbnailUrl = vm.thumbnailUrl(ad.thumbnailPath),
                                capReached = status?.let { it.ratedToday >= it.dailyCap } == true,
                                onClick = {
                                    val pending = ad.pendingViewId
                                    if (pending != null) onRate(ad, pending) else onWatch(ad.id)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyProgress(status: MyStatus) {
    val cap = status.dailyCap.coerceAtLeast(1)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            stringResource(R.string.feed_today, status.ratedToday, cap),
            style = MaterialTheme.typography.labelLarge,
        )
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { (status.ratedToday.toFloat() / cap).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (status.ratedToday >= cap) {
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.feed_cap_reached),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AdCard(ad: FeedAd, thumbnailUrl: String, capReached: Boolean, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Box {
            Thumbnail(thumbnailUrl, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Icon(
                    if (ad.pendingViewId != null) Icons.Filled.Star else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
        Column(Modifier.padding(12.dp)) {
            Text(ad.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(ad.brand, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = onClick,
                    label = { Text(formatDuration(ad.durationMs)) },
                    leadingIcon = { Icon(Icons.Outlined.Timer, contentDescription = null) },
                )
                AssistChip(onClick = onClick, label = { Text(stringResource(Labels.category(ad.category))) })
                Spacer(Modifier.weight(1f))
                if (ad.pointsReward > 0 && !capReached) PointsBadge(ad.pointsReward.toLong())
            }
            if (ad.pendingViewId != null) {
                Text(
                    stringResource(R.string.feed_rate_now),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
