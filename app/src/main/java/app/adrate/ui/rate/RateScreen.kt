package app.adrate.ui.rate

import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.adrate.AppContainer
import app.adrate.R
import app.adrate.data.Catalog
import app.adrate.data.RpcError
import app.adrate.data.SubmitRatingResult
import app.adrate.data.attempt
import app.adrate.ui.common.BackButton
import app.adrate.ui.common.Labels
import app.adrate.ui.common.StarRatingInput
import app.adrate.ui.common.VisitSiteButton
import app.adrate.ui.common.appContainer
import app.adrate.ui.common.appViewModel
import app.adrate.ui.navigation.RateRoute
import app.adrate.ui.theme.DislikeRed
import app.adrate.ui.theme.LikeGreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role

data class RateForm(
    val stars: Int = 0,
    val liked: Boolean? = null,
    val tags: Set<String> = emptySet(),
    val reason: String = "",
    val postPublicly: Boolean = true,
    val sending: Boolean = false,
    @StringRes val errorRes: Int = 0,
    val result: SubmitRatingResult? = null,
) {
    val canSubmit: Boolean get() = stars in 1..5 && liked != null && !sending && result == null
}

class RateViewModel(private val container: AppContainer, handle: SavedStateHandle) : ViewModel() {
    val route = handle.toRoute<RateRoute>()
    private val formState = MutableStateFlow(RateForm())
    val form: StateFlow<RateForm> = formState
    private val websiteState = MutableStateFlow<String?>(null)
    /** The advertiser's site, if the ad has one (SPEC §5); loaded after the screen opens. */
    val website: StateFlow<String?> = websiteState

    init {
        viewModelScope.launch {
            attempt { container.ads.ad(route.adId).websiteUrl }.onSuccess { websiteState.value = it }
        }
    }

    fun recordSiteVisit() {
        viewModelScope.launch { attempt { container.ads.recordSiteVisit(route.adId) } }
    }

    fun setStars(v: Int) = formState.update { it.copy(stars = v) }
    fun setLiked(v: Boolean) = formState.update { it.copy(liked = v) }
    fun setReason(v: String) = formState.update { it.copy(reason = v.take(Catalog.MAX_TEXT)) }
    fun setPostPublicly(v: Boolean) = formState.update { it.copy(postPublicly = v) }
    fun toggleTag(tag: String) = formState.update {
        val tags = if (tag in it.tags) it.tags - tag else if (it.tags.size < Catalog.MAX_TAGS) it.tags + tag else it.tags
        it.copy(tags = tags)
    }

    private var resultHandled = false

    /** True once per saved rating, so the interstitial and navigation run a single time. */
    fun takeResult(): Boolean {
        if (resultHandled || formState.value.result == null) return false
        resultHandled = true
        return true
    }

    fun submit() {
        val f = formState.value
        if (!f.canSubmit) return
        viewModelScope.launch {
            formState.update { it.copy(sending = true, errorRes = 0) }
            attempt {
                container.ads.submitRating(
                    route.viewId, f.stars, f.liked == true, f.tags.toList(), f.reason, f.postPublicly,
                )
            }.onSuccess { r ->
                container.profile.updateBalance(r.balance, r.pointsAwarded, ratedOne = true)
                formState.update { it.copy(sending = false, result = r) }
            }.onFailure { e ->
                formState.update { it.copy(sending = false, errorRes = RpcError.messageRes(e)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RateScreen(onBack: () -> Unit, onRated: (adId: String, title: String, points: Int) -> Unit) {
    val vm = appViewModel { c, h -> RateViewModel(c, h) }
    val form by vm.form.collectAsStateWithLifecycle()
    val website by vm.website.collectAsStateWithLifecycle()
    val container = appContainer()
    val activity = LocalActivity.current

    // After saving: maybe a Google interstitial (SPEC §10.2), then the comments of this ad.
    LaunchedEffect(form.result) {
        val r = form.result ?: return@LaunchedEffect
        if (!vm.takeResult()) return@LaunchedEffect
        if (activity != null) attempt { container.interstitials.onRatingSubmitted(activity) }
        onRated(vm.route.adId, vm.route.title, r.pointsAwarded)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.rate_title)) },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            Text(vm.route.title, style = MaterialTheme.typography.titleLarge)
            Text(vm.route.brand, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            website?.let { url ->
                Spacer(Modifier.height(8.dp))
                VisitSiteButton(url, onOpened = vm::recordSiteVisit)
            }
            Spacer(Modifier.height(20.dp))

            Text(stringResource(R.string.rate_stars_question), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            StarRatingInput(form.stars, vm::setStars, Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(20.dp))

            Text(stringResource(R.string.rate_like_question), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LikeButton(
                    selected = form.liked == true,
                    icon = if (form.liked == true) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                    text = stringResource(R.string.rate_like),
                    onClick = { vm.setLiked(true) },
                    modifier = Modifier.weight(1f),
                    selectedColor = LikeGreen,
                )
                LikeButton(
                    selected = form.liked == false,
                    icon = if (form.liked == false) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                    text = stringResource(R.string.rate_dislike),
                    onClick = { vm.setLiked(false) },
                    modifier = Modifier.weight(1f),
                    selectedColor = DislikeRed,
                )
            }
            Spacer(Modifier.height(20.dp))

            Text(stringResource(R.string.rate_tags_question), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Catalog.tags.forEach { tag ->
                    FilterChip(
                        selected = tag in form.tags,
                        onClick = { vm.toggleTag(tag) },
                        label = { Text(stringResource(Labels.tag(tag))) },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = form.reason,
                onValueChange = vm::setReason,
                label = { Text(stringResource(R.string.rate_reason)) },
                placeholder = { Text(stringResource(R.string.rate_reason_hint)) },
                supportingText = { Text("${form.reason.length}/${Catalog.MAX_TEXT}") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().toggleable(
                    value = form.postPublicly,
                    role = Role.Checkbox,
                    onValueChange = vm::setPostPublicly,
                ),
            ) {
                Checkbox(checked = form.postPublicly, onCheckedChange = null)
                Text(stringResource(R.string.rate_post_publicly), style = MaterialTheme.typography.bodyMedium)
            }
            if (form.errorRes != 0) {
                Text(stringResource(form.errorRes), color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = vm::submit,
                enabled = form.canSubmit,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                if (form.sending || form.result != null) {
                    CircularProgressIndicator(Modifier.width(20.dp).height(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.rate_submit))
                }
            }
            if (form.stars == 0 || form.liked == null) {
                Text(
                    stringResource(R.string.rate_required_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun LikeButton(
    selected: Boolean,
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    selectedColor: androidx.compose.ui.graphics.Color,
) {
    if (selected) {
        Button(
            onClick = onClick,
            modifier = modifier.height(52.dp),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = selectedColor),
        ) {
            Icon(icon, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(text)
        }
    } else {
        OutlinedButton(onClick = onClick, modifier = modifier.height(52.dp)) {
            Icon(icon, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(text)
        }
    }
}
