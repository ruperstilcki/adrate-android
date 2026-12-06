package app.adrate.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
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
import app.adrate.data.MyRating
import app.adrate.data.RpcError
import app.adrate.data.attempt
import app.adrate.ui.common.Labels
import app.adrate.ui.common.Load
import app.adrate.ui.common.LoadContent
import app.adrate.ui.common.MessageBox
import app.adrate.ui.common.PointsBadge
import app.adrate.ui.common.StarsDisplay
import app.adrate.ui.common.Thumbnail
import app.adrate.ui.common.appViewModel
import app.adrate.ui.common.VisitSiteButton
import app.adrate.ui.theme.DislikeRed
import app.adrate.ui.theme.LikeGreen
import app.adrate.util.formatTimestamp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class HistoryViewModel(private val container: AppContainer) : ViewModel() {
    private val state = MutableStateFlow<Load<List<MyRating>>>(Load.Loading)
    val ratings: StateFlow<Load<List<MyRating>>> = state
    private val refreshingState = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = refreshingState

    fun thumbnailUrl(path: String) = container.ads.thumbnailUrl(path)

    fun recordSiteVisit(adId: String) {
        viewModelScope.launch { attempt { container.ads.recordSiteVisit(adId) } }
    }

    fun refresh(pull: Boolean = false) {
        viewModelScope.launch {
            if (pull) refreshingState.value = true else if (state.value !is Load.Ready) state.value = Load.Loading
            state.value = attempt { container.ads.myRatings() }
                .fold({ Load.Ready(it) }, { Load.Error(RpcError.messageRes(it)) })
            refreshingState.value = false
        }
    }
}

/** The user's own ratings, newest first; a tap opens that ad's comments (SPEC §7.5). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(onOpen: (adId: String, title: String) -> Unit) {
    val vm = appViewModel { c, _ -> HistoryViewModel(c) }
    val ratings by vm.ratings.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_history)) }) }) { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { vm.refresh(pull = true) },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LoadContent(ratings, onRetry = { vm.refresh() }) { list ->
                if (list.isEmpty()) {
                    MessageBox(stringResource(R.string.history_empty))
                } else {
                    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                        items(list, key = { it.ratingId }) { r ->
                            RatingCard(r, vm.thumbnailUrl(r.thumbnailPath), onVisit = { vm.recordSiteVisit(r.adId) }) { onOpen(r.adId, r.title) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RatingCard(r: MyRating, thumbnailUrl: String, onVisit: () -> Unit, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.padding(12.dp)) {
            Thumbnail(thumbnailUrl, Modifier.width(96.dp).height(54.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(r.brand, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StarsDisplay(r.stars.toDouble(), size = 14.dp)
                    Icon(
                        if (r.liked) Icons.Filled.ThumbUp else Icons.Filled.ThumbDown,
                        contentDescription = stringResource(if (r.liked) R.string.rate_like else R.string.rate_dislike),
                        tint = if (r.liked) LikeGreen else DislikeRed,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    if (r.pointsAwarded > 0) PointsBadge(r.pointsAwarded.toLong())
                }
                if (r.tags.isNotEmpty()) {
                    Text(
                        r.tags.map { stringResource(Labels.tag(it)) }.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!r.reason.isNullOrBlank()) {
                    Text(r.reason, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    formatTimestamp(r.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                r.websiteUrl?.let { VisitSiteButton(it, compact = true, onOpened = onVisit) }
            }
        }
    }
}
