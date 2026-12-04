package app.adrate.ui.admin

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.navigation.toRoute
import app.adrate.AppContainer
import app.adrate.R
import app.adrate.data.Ad
import app.adrate.data.RpcError
import app.adrate.data.attempt
import app.adrate.ui.common.ErrorBox
import app.adrate.ui.common.Load
import app.adrate.ui.common.appViewModel
import app.adrate.ui.navigation.AdPreviewRoute
import app.adrate.util.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The admin's check of an uploaded ad before switching it on: a normal player, seeking allowed. */
@OptIn(UnstableApi::class)
class AdPreviewViewModel(private val container: AppContainer, handle: SavedStateHandle) : ViewModel() {
    private val adId = handle.toRoute<AdPreviewRoute>().adId
    val player = container.playerFactory.create()
    private val state = MutableStateFlow<Load<Ad>>(Load.Loading)
    val ad: StateFlow<Load<Ad>> = state

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            state.value = Load.Loading
            attempt { container.ads.ad(adId) }
                .onSuccess { ad ->
                    player.setMediaItem(container.playerFactory.mediaItem(container.ads.videoUrl(ad.videoPath), ad.videoPath))
                    player.prepare()
                    player.playWhenReady = true
                    state.value = Load.Ready(ad)
                }
                .onFailure { state.value = Load.Error(RpcError.messageRes(it)) }
        }
    }

    override fun onCleared() {
        player.release()
    }
}

@OptIn(UnstableApi::class)
@Composable
fun AdPreviewScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, h -> AdPreviewViewModel(c, h) }
    val ad by vm.ad.collectAsStateWithLifecycle()
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    LifecycleStartEffect(vm) {
        onStopOrDispose { vm.player.pause() }
    }
    LaunchedEffect(vm) {
        while (true) {
            position = vm.player.currentPosition
            duration = vm.player.duration.coerceAtLeast(0)
            playing = vm.player.isPlaying
            delay(200)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        ContentFrame(player = vm.player, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close), tint = Color.White)
                }
                Text(
                    (ad as? Load.Ready)?.data?.title ?: stringResource(R.string.admin_preview),
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when (val s = ad) {
                    Load.Loading -> CircularProgressIndicator()
                    is Load.Error -> ErrorBox(s.messageRes, onRetry = vm::load)
                    is Load.Ready -> Unit
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (vm.player.isPlaying) vm.player.pause() else vm.player.play() }) {
                    Icon(
                        if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(if (playing) R.string.watch_pause else R.string.watch_play),
                        tint = Color.White,
                    )
                }
                Slider(
                    value = if (dragging) dragValue else if (duration > 0) position.toFloat() / duration else 0f,
                    onValueChange = {
                        dragging = true
                        dragValue = it
                    },
                    onValueChangeFinished = {
                        vm.player.seekTo((dragValue * duration).toLong())
                        dragging = false
                    },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.padding(start = 8.dp))
                Text(
                    "${formatDuration(position)} / ${formatDuration(duration)}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
        }
    }
}
