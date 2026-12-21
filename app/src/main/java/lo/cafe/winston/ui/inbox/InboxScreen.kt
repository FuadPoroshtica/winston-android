package lo.cafe.winston.ui.inbox

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.model.MessageData
import lo.cafe.winston.ui.ComposerRequest
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.EmptyState
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.LocalPaneInfo
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.search.ListFooter
import lo.cafe.winston.ui.search.LoadMoreEffect
import lo.cafe.winston.ui.search.LoggedOutState
import lo.cafe.winston.ui.search.RefreshBox
import lo.cafe.winston.ui.search.contentWidth

/**
 * Port of `Inbox`: replies and mentions (plus private messages on Android), newest first, with pull to refresh,
 * paging, read/unread swipes, a long-press menu, "mark all as read" and a new-message composer.
 */
@Composable
fun InboxScreen() {
    val vm: InboxViewModel = viewModel(key = "inbox") { InboxViewModel() }
    val appUi = LocalAppUi.current
    val credentialId by appContainer.session.activeCredentialId.collectAsStateWithLifecycle()
    var composing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(credentialId) { vm.bind(credentialId) }

    ScreenScaffold(
        title = "Inbox",
        large = true,
        actions = {
            if (credentialId != null) {
                IconButton(onClick = { composing = true }) {
                    Icon(Icons.Filled.Edit, contentDescription = "New message")
                }
                IconButton(onClick = { vm.markAllRead { appUi.message(it) } }) {
                    Icon(Icons.Filled.DoneAll, contentDescription = "Mark all as read")
                }
            }
        },
    ) { padding ->
        if (credentialId == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                LoggedOutState("Add your Reddit account to see replies to your posts and comments.")
            }
        } else {
            InboxList(vm, padding)
        }
    }
    if (composing) ComposeMessageSheet(onDismiss = { composing = false })
}

@Composable
private fun InboxList(vm: InboxViewModel, padding: PaddingValues) {
    val nav = rememberNav()
    val appUi = LocalAppUi.current
    val notify: (String) -> Unit = { appUi.message(it) }
    val child = LocalPaneInfo.current.child as? Dest.Post
    val listState = rememberLazyListState()
    val layoutDirection = LocalLayoutDirection.current
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    LoadMoreEffect(listState) { vm.loadMoreIfNeeded() }

    fun open(message: MessageData) {
        vm.markRead(message, notify)
        val dest = message.postDestination()
        if (dest != null) nav.push(dest) else expanded = if (expanded == message.name) null else message.name
    }

    fun reply(message: MessageData) {
        appUi.reply(
            ComposerRequest(
                targetFullname = message.name,
                quoteAuthor = message.author,
                quote = message.body,
                onDone = { vm.markRead(message, notify) },
            ),
        )
    }

    RefreshBox(
        refreshing = vm.refreshing,
        onRefresh = vm::refresh,
        modifier = Modifier
            .fillMaxSize()
            .padding(start = padding.calculateStartPadding(layoutDirection), end = padding.calculateEndPadding(layoutDirection)),
        indicatorTop = padding.calculateTopPadding(),
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(vm.messages, key = { it.name.ifEmpty { it.id } }) { message ->
                val dest = remember(message) { message.postDestination() }
                MessageRow(
                    message = message,
                    modifier = Modifier
                        .contentWidth()
                        .padding(horizontal = 12.dp)
                        .animateItem(),
                    selected = dest != null && child?.id == dest.id && child.highlightCommentId == dest.highlightCommentId,
                    expanded = expanded == message.name,
                    onOpen = { open(message) },
                    onToggleRead = { vm.toggleRead(message, notify) },
                    onReply = { reply(message) },
                )
            }
            // Unkeyed: a keyed footer anchors the scroll position, so the list would open at its end after loading.
            item(contentType = "footer") {
                ListFooter(
                    loading = vm.loading && !vm.refreshing,
                    error = vm.error,
                    isEmpty = vm.messages.isEmpty(),
                    reachedEnd = vm.reachedEnd,
                    onRetry = vm::retry,
                    empty = {
                        EmptyState(
                            title = "No messages",
                            message = "Replies to your posts and comments, and mentions of you, will show up here.",
                        )
                    },
                )
            }
        }
    }
}
