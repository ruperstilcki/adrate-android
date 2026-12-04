package app.adrate.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.adrate.AppContainer
import app.adrate.R
import app.adrate.data.BlockedUser
import app.adrate.data.RpcError
import app.adrate.data.attempt
import app.adrate.ui.common.Avatar
import app.adrate.ui.common.BackButton
import app.adrate.ui.common.Load
import app.adrate.ui.common.LoadContent
import app.adrate.ui.common.MessageBox
import app.adrate.ui.common.appViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class BlockedUsersViewModel(private val container: AppContainer) : ViewModel() {
    private val state = MutableStateFlow<Load<List<BlockedUser>>>(Load.Loading)
    val users: StateFlow<Load<List<BlockedUser>>> = state

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            if (state.value !is Load.Ready) state.value = Load.Loading
            state.value = attempt { container.comments.blockedUsers() }
                .fold({ Load.Ready(it) }, { Load.Error(RpcError.messageRes(it)) })
        }
    }

    fun unblock(userId: String) {
        viewModelScope.launch {
            attempt { container.comments.setBlocked(userId, false) }
            load()
        }
    }
}

/** People whose comments the user has hidden (Play UGC policy; SPEC §8.3). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedUsersScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, _ -> BlockedUsersViewModel(c) }
    val users by vm.users.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_blocked_users)) },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { padding ->
        LoadContent(users, onRetry = vm::load, modifier = Modifier.padding(padding)) { list ->
            if (list.isEmpty()) {
                MessageBox(stringResource(R.string.blocked_empty), Modifier.padding(padding))
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                    items(list, key = { it.userId }) { u ->
                        ListItem(
                            headlineContent = { Text(u.displayName) },
                            leadingContent = { Avatar(u.displayName, u.avatarUrl) },
                            trailingContent = {
                                TextButton(onClick = { vm.unblock(u.userId) }) { Text(stringResource(R.string.blocked_unblock)) }
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
