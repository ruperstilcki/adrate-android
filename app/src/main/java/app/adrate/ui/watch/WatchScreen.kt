package app.adrate.ui.watch

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.navigation.toRoute
import app.adrate.AppContainer
import app.adrate.R
import app.adrate.data.RpcError
import app.adrate.data.StartViewResult
import app.adrate.data.attempt
import app.adrate.player.NoSeekPlayer
import app.adrate.player.WatchTracker
import app.adrate.ui.common.ConfirmDialog
import app.adrate.ui.common.appViewModel
import app.adrate.ui.navigation.WatchRoute
import app.adrate.util.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import app.adrate.ui.common.MeterBar

sealed interface WatchUi {
    data object Starting : WatchUi
    data object Playing : WatchUi
    data object Confirming : WatchUi
    data class Done(val view: StartViewResult) : WatchUi
    /** [restart]: start the ad over (a new server view) instead of resuming. */
    data class Error(@StringRes val messageRes: Int, val restart: Boolean) : WatchUi
}

/**
 * Owns the player (survives rotation) and the server view (SPEC §7.2): the server clock starts
 * before playback, the client counts real playing time, and only then the server confirms.
 */
@OptIn(UnstableApi::class)
class WatchViewModel(private val container: AppContainer, handle: SavedStateHandle) : ViewModel() {
    private val adId = handle.toRoute<WatchRoute>().adId
    private val exo = container.playerFactory.create()
    val player: Player = NoSeekPlayer(exo)
    private val tracker = WatchTracker(SystemClock::elapsedRealtime)

    private val uiState = MutableStateFlow<WatchUi>(WatchUi.Starting)
    val ui: StateFlow<WatchUi> = uiState
    private val viewState = MutableStateFlow<StartViewResult?>(null)
    val view: StateFlow<StartViewResult?> = viewState
    private val playingState = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = playingState
    private val mutedState = MutableStateFlow(container.settings.muted)
    val muted: StateFlow<Boolean> = mutedState

    init {
        exo.volume = if (mutedState.value) 0f else 1f
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                tracker.onPlayingChanged(isPlaying)
                playingState.value = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) finish()
            }

            override fun onPlayerError(error: PlaybackException) {
                uiState.value = WatchUi.Error(R.string.watch_playback_error, restart = false)
            }
        })
        start()
    }

    private fun start() {
        viewModelScope.launch {
            uiState.value = WatchUi.Starting
            exo.stop()
            exo.clearMediaItems()
            tracker.reset()
            attempt { container.ads.startView(adId) }
                .onSuccess { v ->
                    viewState.value = v
                    exo.setMediaItem(container.playerFactory.mediaItem(container.ads.videoUrl(v.videoPath), v.videoPath))
                    exo.prepare()
                    exo.playWhenReady = true
                    uiState.value = WatchUi.Playing
                }
                .onFailure { uiState.value = WatchUi.Error(RpcError.messageRes(it), restart = true) }
        }
    }

    private fun finish() {
        val v = viewState.value ?: return
        if (!tracker.watchedEnough(v.durationMs)) {
            uiState.value = WatchUi.Error(R.string.watch_not_complete, restart = true)
            return
        }
        viewModelScope.launch {
            uiState.value = WatchUi.Confirming
            while (true) {
                val result = attempt { container.ads.completeView(v.viewId) }.getOrElse { e ->
                    val code = RpcError.code(e)
                    val restart = code == "view_abandoned" || code == "view_expired" || code == "view_not_found"
                    uiState.value = WatchUi.Error(RpcError.messageRes(code), restart)
                    return@launch
                }
                if (result.completed) {
                    uiState.value = WatchUi.Done(v)
                    return@launch
                }
                delay(result.remainingMs.coerceIn(500, 10_000))
            }
        }
    }

    fun retry() {
        when (val s = uiState.value) {
            is WatchUi.Error -> if (s.restart) {
                start()
            } else if (exo.playbackState == Player.STATE_ENDED) {
                finish()
            } else {
                // Network hiccup mid-ad: continue from the same position.
                exo.prepare()
                exo.play()
                uiState.value = WatchUi.Playing
            }
            else -> Unit
        }
    }

    fun togglePlay() {
        if (exo.isPlaying) exo.pause() else exo.play()
    }

    fun pause() = exo.pause()

    fun toggleMute() {
        val m = !mutedState.value
        mutedState.value = m
        container.settings.muted = m
        exo.volume = if (m) 0f else 1f
    }

    override fun onCleared() {
        exo.release()
    }
}

@OptIn(UnstableApi::class)
@Composable
fun WatchScreen(onBack: () -> Unit, onWatched: (adId: String, viewId: String, title: String, brand: String) -> Unit) {
    val vm = appViewModel { c, h -> WatchViewModel(c, h) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val view by vm.view.collectAsStateWithLifecycle()
    val playing by vm.isPlaying.collectAsStateWithLifecycle()
    val muted by vm.muted.collectAsStateWithLifecycle()
    var confirmLeave by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }

    // Leaving the app pauses the ad; it does not continue in the background (SPEC §7.2).
    LifecycleStartEffect(vm) { onStopOrDispose { vm.pause() } }
    val hostView = LocalView.current
    DisposableEffect(hostView) {
        hostView.keepScreenOn = true
        onDispose { hostView.keepScreenOn = false }
    }
    LaunchedEffect(vm) {
        while (true) {
            position = vm.player.currentPosition
            duration = vm.player.duration.coerceAtLeast(0)
            delay(200)
        }
    }
    LaunchedEffect(ui) {
        (ui as? WatchUi.Done)?.let { onWatched(it.view.adId, it.view.viewId, it.view.title, it.view.brand) }
    }
    BackHandler(enabled = ui is WatchUi.Playing || ui is WatchUi.Confirming) { confirmLeave = true }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // Header, video and controls are stacked, so neither bar covers the picture.
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (ui is WatchUi.Playing) confirmLeave = true else onBack() }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close), tint = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    view?.let {
                        Text(it.title, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        Text(it.brand, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            ContentFrame(
                player = vm.player,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentScale = ContentScale.Fit,
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalIconButton(onClick = vm::togglePlay, enabled = ui is WatchUi.Playing) {
                    Icon(
                        if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(if (playing) R.string.watch_pause else R.string.watch_play),
                    )
                }
                // Not interactive on purpose: no seeking.
                MeterBar(
                    progress = { if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.weight(1f),
                )
                Text(formatDuration(duration - position), color = Color.White, style = MaterialTheme.typography.labelLarge)
                FilledTonalIconButton(onClick = vm::toggleMute) {
                    Icon(
                        if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = stringResource(if (muted) R.string.watch_unmute else R.string.watch_mute),
                    )
                }
            }
            Text(
                stringResource(R.string.watch_no_skip),
                color = Color.White.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }

        when (val s = ui) {
            WatchUi.Starting, WatchUi.Confirming -> Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = Color.White)
                if (s == WatchUi.Confirming) {
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.watch_confirming), color = Color.White)
                }
            }
            WatchUi.Playing -> if (!playing && vm.player.playbackState == Player.STATE_READY) {
                FilledTonalIconButton(onClick = vm::togglePlay, modifier = Modifier.align(Alignment.Center).size(72.dp)) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.watch_play), modifier = Modifier.size(40.dp))
                }
            }
            is WatchUi.Error -> Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(s.messageRes), color = Color.White, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Row {
                    Button(onClick = vm::retry) {
                        Text(stringResource(if (s.restart) R.string.watch_restart else R.string.action_retry))
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onBack) { Text(stringResource(R.string.action_close)) }
                }
            }
            is WatchUi.Done -> Unit
        }
    }

    if (confirmLeave) {
        ConfirmDialog(
            title = stringResource(R.string.watch_leave_title),
            text = stringResource(R.string.watch_leave_text),
            confirm = stringResource(R.string.watch_leave),
            onConfirm = {
                confirmLeave = false
                onBack()
            },
            onDismiss = { confirmLeave = false },
        )
    }
}
