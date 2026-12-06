package app.adrate.ui.admin

import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.adrate.AppContainer
import app.adrate.R
import app.adrate.data.Ad
import app.adrate.data.AdDetails
import app.adrate.data.ReasonRow
import app.adrate.data.RpcError
import app.adrate.data.SegmentStats
import app.adrate.data.attempt
import app.adrate.ui.common.BackButton
import app.adrate.ui.common.Labels
import app.adrate.ui.common.Load
import app.adrate.ui.common.MeterBar
import app.adrate.ui.common.LoadContent
import app.adrate.ui.common.SectionTitle
import app.adrate.ui.common.StarsDisplay
import app.adrate.ui.common.appViewModel
import app.adrate.ui.common.pointsText
import app.adrate.ui.common.VisitSiteButton
import app.adrate.ui.navigation.AdStatsRoute
import app.adrate.ui.theme.DislikeRed
import app.adrate.ui.theme.LikeGreen
import app.adrate.util.formatDuration
import app.adrate.util.formatTimestamp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class AdStatsData(val ad: Ad, val details: AdDetails)

class AdStatsViewModel(private val container: AppContainer, handle: SavedStateHandle) : ViewModel() {
    val route = handle.toRoute<AdStatsRoute>()
    private val state = MutableStateFlow<Load<AdStatsData>>(Load.Loading)
    val data: StateFlow<Load<AdStatsData>> = state

    fun load() {
        viewModelScope.launch {
            if (state.value !is Load.Ready) state.value = Load.Loading
            state.value = attempt {
                AdStatsData(container.ads.ad(route.adId), container.admin.adDetails(route.adId))
            }.fold({ Load.Ready(it) }, { Load.Error(RpcError.messageRes(it)) })
        }
    }

    fun setActive(active: Boolean) {
        viewModelScope.launch {
            attempt { container.admin.setActive(route.adId, active) }.onSuccess {
                state.update { s -> if (s is Load.Ready) Load.Ready(s.data.copy(ad = s.data.ad.copy(isActive = active))) else s }
            }
        }
    }
}

/** Everything about one ad: views, stars, tags, demographics and the private reasons (SPEC §11.3). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdStatsScreen(onBack: () -> Unit, onEdit: (String) -> Unit, onPreview: (String) -> Unit) {
    val vm = appViewModel { c, h -> AdStatsViewModel(c, h) }
    val data by vm.data.collectAsStateWithLifecycle()
    // Back from the editor: title, points or the active switch may have changed.
    LifecycleResumeEffect(Unit) {
        vm.load()
        onPauseOrDispose { }
    }
    val title = (data as? Load.Ready)?.data?.ad?.title ?: vm.route.title

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    IconButton(onClick = { onPreview(vm.route.adId) }) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.admin_preview))
                    }
                    IconButton(onClick = { onEdit(vm.route.adId) }) {
                        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.editor_edit_title))
                    }
                },
            )
        },
    ) { padding ->
        LoadContent(data, onRetry = vm::load, modifier = Modifier.padding(padding)) { d ->
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                item { Overview(d, onActive = vm::setActive) }
                item { SectionTitle(stringResource(R.string.stats_tags)) }
                item { Tags(d.details.tags) }
                if (d.details.ageBands.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.stats_age)) }
                    item {
                        val unknown = stringResource(R.string.gender_unknown)
                        Segments(d.details.ageBands) { if (it == "unknown") unknown else it }
                    }
                }
                if (d.details.genders.isNotEmpty()) {
                    item { SectionTitle(stringResource(R.string.stats_gender)) }
                    item {
                        val labels = d.details.genders.keys.associateWith { stringResource(Labels.gender(it)) }
                        Segments(d.details.genders) { labels[it] ?: it }
                    }
                }
                item { SectionTitle(stringResource(R.string.stats_reasons, d.details.reasons.size)) }
                if (d.details.reasons.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.stats_no_reasons),
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(d.details.reasons) { ReasonItem(it) }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun Overview(d: AdStatsData, onActive: (Boolean) -> Unit) {
    val s = d.details.summary
    val v = d.details.views
    Card(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(if (d.ad.isActive) R.string.admin_active else R.string.admin_inactive),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "${d.ad.brand} · ${formatDuration(d.ad.durationMs)} · " +
                            pointsText(d.ad.pointsReward.toLong()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = d.ad.isActive, onCheckedChange = onActive)
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    String.format(Locale.ROOT, "%.2f", s.avgStars),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    StarsDisplay(s.avgStars, size = 18.dp)
                    Text(pluralStringResource(R.plurals.ratings, s.ratings, s.ratings), style = MaterialTheme.typography.bodySmall)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${(s.likeRatio * 100).toInt()}%", style = MaterialTheme.typography.titleLarge, color = LikeGreen)
                    Text(stringResource(R.string.summary_like_ratio), style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(8.dp))
            val max = (s.histogram.maxOrNull() ?: 0).coerceAtLeast(1)
            for (star in 5 downTo 1) {
                val n = s.histogram.getOrElse(star - 1) { 0 }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                    Text("$star", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(16.dp))
                    MeterBar(progress = { n.toFloat() / max }, modifier = Modifier.weight(1f).height(6.dp))
                    Text("$n", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(48.dp).padding(start = 8.dp))
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            val completion = if (v.started > 0) v.completed * 100 / v.started else 0
            Text(
                stringResource(R.string.stats_views, v.started, v.completed, v.abandoned, completion),
                style = MaterialTheme.typography.bodyMedium,
            )
            d.ad.websiteUrl?.let { url ->
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.stats_site_visits, d.details.siteVisits), style = MaterialTheme.typography.bodyMedium)
                // The admin's own clicks are not counted.
                VisitSiteButton(url, compact = true)
            }
        }
    }
}

@Composable
private fun Tags(tags: Map<String, Int>) {
    if (tags.isEmpty()) {
        Text(
            stringResource(R.string.stats_no_tags),
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val max = tags.values.maxOrNull()?.coerceAtLeast(1) ?: 1
    Column(Modifier.padding(horizontal = 16.dp)) {
        tags.entries.sortedByDescending { it.value }.forEach { (tag, n) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Text(stringResource(Labels.tag(tag)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(120.dp))
                MeterBar(progress = { n.toFloat() / max }, modifier = Modifier.weight(1f).height(6.dp))
                Text("$n", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(48.dp).padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun Segments(segments: Map<String, SegmentStats>, label: (String) -> String) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        segments.entries.sortedBy { it.key }.forEach { (key, s) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Text(label(key), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                StarsDisplay(s.avgStars, size = 14.dp)
                Text(
                    String.format(Locale.ROOT, "%.1f", s.avgStars) + "  (${s.ratings})",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun ReasonItem(r: ReasonRow) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StarsDisplay(r.stars.toDouble(), size = 12.dp)
            Spacer(Modifier.width(6.dp))
            Icon(
                if (r.liked) Icons.Filled.ThumbUp else Icons.Filled.ThumbDown,
                contentDescription = null,
                tint = if (r.liked) LikeGreen else DislikeRed,
                modifier = Modifier.size(12.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(formatTimestamp(r.createdAt), style = MaterialTheme.typography.labelSmall)
        }
        Text(r.reason, style = MaterialTheme.typography.bodyMedium)
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
}
