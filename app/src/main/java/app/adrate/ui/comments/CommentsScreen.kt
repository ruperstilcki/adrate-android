package app.adrate.ui.comments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.adrate.AppContainer
import app.adrate.R
import app.adrate.data.AdSummary
import app.adrate.data.Catalog
import app.adrate.data.Comment
import app.adrate.data.RpcError
import app.adrate.data.attempt
import app.adrate.ui.common.Avatar
import app.adrate.ui.common.BackButton
import app.adrate.ui.common.ConfirmDialog
import app.adrate.ui.common.Labels
import app.adrate.ui.common.Load
import app.adrate.ui.common.LoadContent
import app.adrate.ui.common.StarsDisplay
import app.adrate.ui.common.VisitSiteButton
import app.adrate.ui.common.appViewModel
import app.adrate.ui.navigation.CommentsRoute
import app.adrate.ui.theme.DislikeRed
import app.adrate.ui.theme.LikeGreen
import app.adrate.util.formatTimestamp
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import app.adrate.ui.common.MeterBar

/** One top-level comment with its replies (oldest reply first). */
data class Thread(val comment: Comment, val replies: List<Comment>)

data class CommentsData(val summary: AdSummary?, val threads: List<Thread>)

class CommentsViewModel(private val container: AppContainer, handle: SavedStateHandle) : ViewModel() {
    val route = handle.toRoute<CommentsRoute>()
    private val state = MutableStateFlow<Load<CommentsData>>(Load.Loading)
    val data: StateFlow<Load<CommentsData>> = state
    private val messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val message: SharedFlow<Int> = messages
    private val postingState = MutableStateFlow(false)
    val posting: StateFlow<Boolean> = postingState

    init {
        load()
    }

    fun recordSiteVisit() {
        viewModelScope.launch { attempt { container.ads.recordSiteVisit(route.adId) } }
    }

    fun load() {
        viewModelScope.launch {
            if (state.value !is Load.Ready) state.value = Load.Loading
            val summary = attempt { container.ads.summary(route.adId) }.getOrNull()
            state.value = attempt { container.comments.comments(route.adId) }.fold(
                { Load.Ready(CommentsData(summary, threads(it))) },
                { Load.Error(RpcError.messageRes(it)) },
            )
        }
    }

    private fun threads(all: List<Comment>): List<Thread> {
        val replies = all.filter { it.parentId != null }.groupBy { it.parentId }
        return all.filter { it.parentId == null }
            .sortedWith(compareByDescending<Comment> { it.isMine }.thenByDescending { it.createdAt })
            .map { c -> Thread(c, replies[c.id].orEmpty().sortedBy { it.createdAt }) }
    }

    /** Calls [onDone] after a successful post, so the field can be cleared. */
    fun post(body: String, parentId: String?, onDone: () -> Unit) {
        if (body.isBlank() || postingState.value) return
        viewModelScope.launch {
            postingState.value = true
            attempt { container.comments.post(route.adId, body, parentId) }
                .onSuccess {
                    onDone()
                    load()
                }
                .onFailure { messages.tryEmit(RpcError.messageRes(it)) }
            postingState.value = false
        }
    }

    fun toggleLike(c: Comment) {
        viewModelScope.launch {
            attempt { container.comments.setLiked(c.id, !c.likedByMe) }
                .onSuccess { count -> updateComment(c.id) { it.copy(likedByMe = !c.likedByMe, likeCount = count) } }
                .onFailure { messages.tryEmit(RpcError.messageRes(it)) }
        }
    }

    fun report(c: Comment, reason: String) {
        viewModelScope.launch {
            attempt { container.comments.report(c.id, reason, null) }
                .onSuccess { messages.tryEmit(R.string.comments_reported) }
                .onFailure { messages.tryEmit(RpcError.messageRes(it)) }
        }
    }

    fun block(c: Comment) {
        viewModelScope.launch {
            attempt { container.comments.setBlocked(c.userId, true) }
                .onSuccess {
                    messages.tryEmit(R.string.comments_blocked)
                    load()
                }
                .onFailure { messages.tryEmit(RpcError.messageRes(it)) }
        }
    }

    fun delete(c: Comment) {
        viewModelScope.launch {
            attempt { container.comments.delete(c.id) }
                .onSuccess { load() }
                .onFailure { messages.tryEmit(RpcError.messageRes(it)) }
        }
    }

    /** The next ad to watch, or null when the feed is empty. */
    suspend fun nextAdId(): String? =
        attempt { container.ads.feed(limit = 1).firstOrNull()?.id }.getOrNull()

    private fun updateComment(id: String, change: (Comment) -> Comment) {
        state.update { s ->
            if (s !is Load.Ready) return@update s
            Load.Ready(
                s.data.copy(
                    threads = s.data.threads.map { t ->
                        Thread(
                            if (t.comment.id == id) change(t.comment) else t.comment,
                            t.replies.map { if (it.id == id) change(it) else it },
                        )
                    },
                ),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsScreen(onBack: () -> Unit, onNextAd: (String?) -> Unit) {
    val vm = appViewModel { c, h -> CommentsViewModel(c, h) }
    val data by vm.data.collectAsStateWithLifecycle()
    val posting by vm.posting.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<Comment?>(null) }
    var reportTarget by remember { mutableStateOf<Comment?>(null) }
    var blockTarget by remember { mutableStateOf<Comment?>(null) }
    var deleteTarget by remember { mutableStateOf<Comment?>(null) }
    var loadingNext by remember { mutableStateOf(false) }

    LaunchedEffect(vm) { vm.message.collect { snackbar.showSnackbar(resources.getString(it)) } }
    LaunchedEffect(Unit) {
        val points = vm.route.justRatedPoints
        if (points > 0) snackbar.showSnackbar(resources.getQuantityString(R.plurals.rate_thanks_points, points, points))
        else if (points == 0) snackbar.showSnackbar(resources.getString(R.string.rate_thanks))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(vm.route.title, maxLines = 1) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    if (vm.route.justRatedPoints >= 0) {
                        TextButton(
                            enabled = !loadingNext,
                            onClick = {
                                loadingNext = true
                                scope.launch {
                                    val next = vm.nextAdId()
                                    loadingNext = false
                                    onNextAd(next)
                                }
                            },
                        ) { Text(stringResource(R.string.comments_next_ad)) }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().imePadding().padding(8.dp)) {
                    replyTo?.let { r ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.comments_replying_to, r.displayName),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f).padding(start = 8.dp),
                            )
                            IconButton(onClick = { replyTo = null }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_cancel))
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it.take(Catalog.MAX_TEXT) },
                            placeholder = { Text(stringResource(R.string.comments_write)) },
                            maxLines = 4,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            enabled = text.isNotBlank() && !posting,
                            onClick = {
                                vm.post(text, replyTo?.id) {
                                    text = ""
                                    replyTo = null
                                }
                            },
                        ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.comments_send)) }
                    }
                }
            }
        },
    ) { padding ->
        LoadContent(data, onRetry = vm::load, modifier = Modifier.padding(padding)) { d ->
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 16.dp)) {
                d.summary?.websiteUrl?.let { url ->
                    item {
                        VisitSiteButton(url, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), onOpened = vm::recordSiteVisit)
                    }
                }
                d.summary?.let { item { SummaryCard(it) } }
                if (d.threads.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.comments_empty),
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(d.threads, key = { it.comment.id }) { t ->
                    CommentItem(
                        c = t.comment,
                        reply = false,
                        onLike = { vm.toggleLike(t.comment) },
                        onReply = { replyTo = t.comment },
                        onReport = { reportTarget = t.comment },
                        onBlock = { blockTarget = t.comment },
                        onDelete = { deleteTarget = t.comment },
                    )
                    t.replies.forEach { r ->
                        CommentItem(
                            c = r,
                            reply = true,
                            onLike = { vm.toggleLike(r) },
                            onReply = { replyTo = t.comment },
                            onReport = { reportTarget = r },
                            onBlock = { blockTarget = r },
                            onDelete = { deleteTarget = r },
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    reportTarget?.let { c ->
        ReportDialog(
            onReport = { reason ->
                vm.report(c, reason)
                reportTarget = null
            },
            onDismiss = { reportTarget = null },
        )
    }
    blockTarget?.let { c ->
        ConfirmDialog(
            title = stringResource(R.string.comments_block_title, c.displayName),
            text = stringResource(R.string.comments_block_text),
            confirm = stringResource(R.string.comments_block),
            onConfirm = {
                vm.block(c)
                blockTarget = null
            },
            onDismiss = { blockTarget = null },
            destructive = true,
        )
    }
    deleteTarget?.let { c ->
        ConfirmDialog(
            title = stringResource(R.string.comments_delete_title),
            text = stringResource(R.string.comments_delete_text),
            confirm = stringResource(R.string.action_delete),
            onConfirm = {
                vm.delete(c)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
            destructive = true,
        )
    }
}

@Composable
private fun SummaryCard(s: AdSummary) {
    Card(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.summary_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("%.1f".format(s.avgStars), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Column {
                    StarsDisplay(s.avgStars, size = 20.dp)
                    Text(
                        pluralStringResource(R.plurals.ratings, s.ratings, s.ratings),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.weight(1f))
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
                    Text("$n", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(40.dp).padding(start = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun CommentItem(
    c: Comment,
    reply: Boolean,
    onLike: () -> Unit,
    onReply: () -> Unit,
    onReport: () -> Unit,
    onBlock: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = if (reply) 56.dp else 16.dp, end = 4.dp, top = 12.dp)) {
        Avatar(c.displayName, c.avatarUrl, size = if (reply) 28.dp else 36.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(c.displayName, style = MaterialTheme.typography.titleSmall)
                c.stars?.let { StarsDisplay(it.toDouble(), size = 12.dp) }
                c.liked?.let {
                    Icon(
                        if (it) Icons.Filled.ThumbUp else Icons.Filled.ThumbDown,
                        contentDescription = stringResource(if (it) R.string.rate_like else R.string.rate_dislike),
                        tint = if (it) LikeGreen else DislikeRed,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Text(formatTimestamp(c.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(c.body, style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onLike) {
                    Icon(
                        if (c.likedByMe) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = stringResource(R.string.comments_like),
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("${c.likeCount}")
                }
                TextButton(onClick = onReply) {
                    Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.comments_reply))
                }
            }
        }
        Column {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (c.isMine) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = {
                        menu = false
                        onDelete()
                    })
                } else {
                    DropdownMenuItem(text = { Text(stringResource(R.string.comments_report)) }, onClick = {
                        menu = false
                        onReport()
                    })
                    DropdownMenuItem(text = { Text(stringResource(R.string.comments_block)) }, onClick = {
                        menu = false
                        onBlock()
                    })
                }
            }
        }
    }
}

@Composable
private fun ReportDialog(onReport: (String) -> Unit, onDismiss: () -> Unit) {
    var reason by remember { mutableStateOf("spam") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.comments_report_title)) },
        text = {
            Column {
                Catalog.reportReasons.forEach { key ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = reason == key, onClick = { reason = key }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = reason == key, onClick = { reason = key })
                        Text(stringResource(Labels.reportReason(key)))
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onReport(reason) }) { Text(stringResource(R.string.comments_report)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
