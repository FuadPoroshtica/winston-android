package lo.cafe.winston.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.filter
import lo.cafe.winston.data.api.SearchSort
import lo.cafe.winston.ui.components.EmptyState
import lo.cafe.winston.ui.components.ErrorRow
import lo.cafe.winston.ui.components.LoadingBox
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.LocalPaneInfo
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.post.PostCard
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.LocalWinstonTheme

/**
 * Port of `Search`: a search field and Subreddit / User / Post scope pills pinned under the title, results as
 * subreddit rows, user rows or full post cards. Typing searches after 250 ms; pull to refresh searches again.
 */
@Composable
fun SearchScreen() {
    val vm: SearchViewModel = viewModel(key = "search") { SearchViewModel() }
    ScreenScaffold(title = "Search", large = true) { padding ->
        val layoutDirection = LocalLayoutDirection.current
        Column(
            Modifier
                .fillMaxSize()
                .padding(
                    top = padding.calculateTopPadding(),
                    start = padding.calculateStartPadding(layoutDirection),
                    end = padding.calculateEndPadding(layoutDirection),
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SearchField(
                value = vm.query,
                onValueChange = vm::onQueryChange,
                onSearch = vm::submit,
                placeholder = vm.scope.placeholder,
                modifier = Modifier.contentWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            ChoicePillRow(
                options = SearchScope.entries,
                selected = vm.scope,
                label = { it.label },
                onSelect = vm::selectScope,
                modifier = Modifier.contentWidth(),
                trailing = { if (vm.scope == SearchScope.Post) PostSortChip(vm.postSort, vm::selectPostSort) },
            )
            Box(Modifier.contentWidth().height(2.dp)) {
                if (vm.loading && vm.currentCount > 0 && !vm.refreshing) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                }
            }
            SearchResults(vm, bottomPadding = padding.calculateBottomPadding())
        }
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onSearch: () -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val fill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    TextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (value.isNotEmpty()) {
            { IconButton(onClick = { onValueChange("") }) { Icon(Icons.Filled.Close, contentDescription = "Clear search") } }
        } else {
            null
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Search,
        ),
        keyboardActions = KeyboardActions(onSearch = {
            onSearch()
            focusManager.clearFocus()
        }),
        shape = RoundedCornerShape(14.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = fill,
            unfocusedContainerColor = fill,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = modifier,
    )
}

@Composable
private fun PostSortChip(current: SearchSort, onSelect: (SearchSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ChoicePill(current.label, active = false, onClick = { open = true }, icon = Icons.AutoMirrored.Filled.Sort)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SearchSort.entries.forEach { sort ->
                DropdownMenuItem(
                    text = { Text(sort.label, fontWeight = if (sort == current) FontWeight.SemiBold else FontWeight.Normal) },
                    trailingIcon = {
                        if (sort == current) Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    onClick = {
                        open = false
                        onSelect(sort)
                    },
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.SearchResults(vm: SearchViewModel, bottomPadding: Dp) {
    val nav = rememberNav()
    val child = LocalPaneInfo.current.child
    val compact = LocalAppSettings.current.isCompact(null)
    val outer = LocalWinstonTheme.current.postLinks.theme.outerHPadding.dp
    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    // Scrolling the results dismisses the keyboard (iOS `.scrollDismissesKeyboard(.automatic)`).
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.filter { it }.collect { keyboard?.hide() }
    }
    LaunchedEffect(vm.scope) { listState.scrollToItem(0) }
    LoadMoreEffect(listState) { vm.loadMorePosts() }

    RefreshBox(
        refreshing = vm.refreshing,
        onRefresh = vm::refresh,
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .imePadding(),
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 6.dp, bottom = bottomPadding + 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            val rowModifier = Modifier.contentWidth().padding(horizontal = 12.dp)
            when (vm.scope) {
                SearchScope.Subreddit -> items(vm.subreddits, key = { "s_${it.fullname}" }) { sub ->
                    SubredditLinkRow(
                        sub = sub,
                        modifier = rowModifier.animateItem(),
                        selected = (child as? Dest.Feed)?.id.equals(sub.displayName, ignoreCase = true),
                        onLongClick = { nav.push(Dest.SubredditInfo(sub.displayName)) },
                        onClick = { nav.push(Dest.Feed(sub.displayName)) },
                    )
                }
                SearchScope.User -> items(vm.users, key = { "u_${it.name.lowercase()}" }) { user ->
                    UserLinkRow(
                        user = user,
                        modifier = rowModifier.animateItem(),
                        selected = (child as? Dest.User)?.name.equals(user.name, ignoreCase = true),
                        onClick = { nav.push(Dest.User(user.name)) },
                    )
                }
                SearchScope.Post -> items(vm.posts, key = { "p_${it.id}" }, contentType = { "post" }) { post ->
                    PostCard(
                        post,
                        Modifier.contentWidth().padding(horizontal = outer),
                        showSub = true,
                        compact = compact,
                        selected = (child as? Dest.Post)?.id == post.id,
                    )
                }
            }
            // Unkeyed: a keyed footer anchors the scroll position, so results would open at their end.
            item(contentType = "footer") { SearchFooter(vm) }
        }
    }
}

@Composable
private fun SearchFooter(vm: SearchViewModel) {
    val q = vm.trimmedQuery
    val error = vm.error
    Box(Modifier.contentWidth(), contentAlignment = Alignment.Center) {
        when {
            q.isEmpty() -> EmptyState(
                title = "Search Reddit",
                message = "Find communities, people and posts. Choose what to look for above.",
            )
            error != null && vm.currentCount == 0 -> EmptyState(
                title = "Search failed",
                message = error,
                action = { TextButton(onClick = vm::retry) { Text("Try again") } },
            )
            error != null -> ErrorRow(error, onRetry = vm::retry)
            vm.loading && vm.currentCount == 0 -> LoadingBox(minHeight = 240.dp)
            vm.loading && vm.scope == SearchScope.Post && vm.resultsAreCurrent -> LoadingBox()
            vm.resultsAreCurrent && vm.currentCount == 0 -> EmptyState(
                title = "No results",
                message = "Nothing matched “$q”. Try different words or another scope.",
            )
        }
    }
}
