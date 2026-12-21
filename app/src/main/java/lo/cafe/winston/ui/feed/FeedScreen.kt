package lo.cafe.winston.ui.feed

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import lo.cafe.winston.R
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.api.FeedSort
import lo.cafe.winston.data.api.PostSort
import lo.cafe.winston.data.api.TopRange
import lo.cafe.winston.data.settings.FeedLayout
import lo.cafe.winston.data.theme.LineType
import lo.cafe.winston.ui.components.EmptyState
import lo.cafe.winston.ui.components.ErrorRow
import lo.cafe.winston.ui.components.LoadingBox
import lo.cafe.winston.ui.components.QuirkyMessages
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.components.SubredditIcon
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.LocalPaneInfo
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.post.PostCard
import lo.cafe.winston.ui.post.SavedCommentCard
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.LocalWinstonTheme
import lo.cafe.winston.ui.theme.background

@Composable
fun FeedScreen(id: String) {
    val vm: FeedViewModel = viewModel(key = "feed:$id") { FeedViewModel(id, isMulti = false) }
    val title = if (vm.isSpecial) id.replaceFirstChar { it.uppercase() } else "r/${vm.subreddit?.displayName ?: id}"
    FeedContent(vm, title)
}

@Composable
fun MultiFeedScreen(path: String, name: String) {
    val vm: FeedViewModel = viewModel(key = "multi:$path") { FeedViewModel(path, isMulti = true) }
    FeedContent(vm, name.ifBlank { "MultiZ" })
}

@Composable
private fun FeedContent(vm: FeedViewModel, title: String) {
    val nav = rememberNav()
    val settings = LocalAppSettings.current
    val compact = settings.isCompact(vm.settingsKey)
    var searchOpen by rememberSaveable { mutableStateOf(vm.searchQuery.isNotEmpty()) }

    ScreenScaffold(
        title = title,
        actions = {
            if (!vm.isSaved && !vm.isMultiFeed) {
                IconButton(onClick = {
                    searchOpen = !searchOpen
                    if (!searchOpen) vm.search("")
                }) {
                    Icon(if (searchOpen) Icons.Filled.Close else Icons.Filled.Search, contentDescription = "Search")
                }
            }
            if (!vm.isSaved) SortMenu(vm)
            vm.subreddit?.let { sub ->
                SubredditIcon(
                    sub.iconUrl,
                    sub.displayName,
                    sub.color,
                    size = 30.dp,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { nav.push(Dest.SubredditInfo(sub.displayName)) },
                )
            }
        },
        overlay = {
            if (!vm.isSaved) {
                FloatingFeedMenu(vm = vm, compact = compact, modifier = Modifier.align(Alignment.BottomEnd))
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = vm.refreshing,
            onRefresh = { vm.refresh() },
            modifier = Modifier.fillMaxSize(),
        ) {
            FeedList(vm, compact, padding, header = if (searchOpen) ({ SearchField(vm, title) }) else null)
        }
    }
}

private val FeedViewModel.isMultiFeed: Boolean get() = feedId.startsWith("/")

@Composable
private fun SearchField(vm: FeedViewModel, title: String) {
    var query by rememberSaveable { mutableStateOf(vm.searchQuery) }
    OutlinedTextField(
        value = query,
        onValueChange = {
            query = it
            if (it.isEmpty()) vm.search("")
        },
        placeholder = { Text("Search $title") },
        singleLine = true,
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { vm.search(query) }),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun FeedList(vm: FeedViewModel, compact: Boolean, padding: PaddingValues, header: (@Composable () -> Unit)?) {
    val settings = LocalAppSettings.current
    val theme = LocalWinstonTheme.current.postLinks
    val pane = LocalPaneInfo.current
    val selectedId = (pane.child as? Dest.Post)?.id
    val items = vm.visibleItems()
    val outer = theme.theme.outerHPadding.dp
    val spacing = theme.spacing.dp

    BoxWithConstraints(Modifier.fillMaxSize().background(theme.bg.background())) {
        val grid = when (settings.adaptive.feedLayout) {
            FeedLayout.Grid -> maxWidth >= 480.dp
            FeedLayout.List -> false
            FeedLayout.Auto -> maxWidth >= 720.dp && !compact
        }
        val top = padding.calculateTopPadding() + 4.dp
        val bottom = padding.calculateBottomPadding() + 96.dp
        val footer: @Composable () -> Unit = { FeedFooter(vm, items.isEmpty()) }
        if (grid) {
            val state = rememberLazyStaggeredGridState()
            PagingEffect(vm, gridState = state)
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Adaptive(340.dp),
                state = state,
                contentPadding = PaddingValues(start = outer + 4.dp, end = outer + 4.dp, top = top, bottom = bottom),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalItemSpacing = spacing,
                modifier = Modifier.fillMaxSize(),
            ) {
                if (header != null) item(key = "search", span = StaggeredGridItemSpan.FullLine) { header() }
                items(items, key = { it.key }, contentType = { it::class.simpleName }) { item ->
                    FeedRow(item, vm, compact, selectedId)
                }
                // No key: a keyed footer would anchor the scroll position and jump past the first page as it loads.
                item(span = StaggeredGridItemSpan.FullLine) { footer() }
            }
        } else {
            val state = rememberLazyListState()
            PagingEffect(vm, listState = state)
            val vertical = if (theme.divider.style == LineType.No || theme.divider.style == null) spacing / 2 else spacing / 4
            LazyColumn(state = state, contentPadding = PaddingValues(top = top, bottom = bottom), modifier = Modifier.fillMaxSize()) {
                if (header != null) item(key = "search") { header() }
                items(items, key = { it.key }, contentType = { it::class.simpleName }) { item ->
                    FeedRow(item, vm, compact, selectedId, Modifier.padding(horizontal = outer, vertical = vertical))
                }
                item { footer() }
            }
        }
    }
}

@Composable
private fun FeedRow(item: FeedItem, vm: FeedViewModel, compact: Boolean, selectedId: String?, modifier: Modifier = Modifier) {
    when (item) {
        is FeedItem.Post -> {
            val post = appContainer.posts.get(item.id) ?: return
            PostCard(post, modifier, showSub = vm.showSub, compact = compact, selected = item.id == selectedId)
        }
        is FeedItem.Comment -> SavedCommentCard(item.comment, modifier)
    }
}

/** Infinite scroll (iOS: load more at `count - 7`) and read-on-scroll. */
@Composable
private fun PagingEffect(vm: FeedViewModel, listState: LazyListState? = null, gridState: LazyStaggeredGridState? = null) {
    LaunchedEffect(vm, listState, gridState) {
        snapshotFlow {
            val last = listState?.layoutInfo?.visibleItemsInfo?.lastOrNull()?.index
                ?: gridState?.layoutInfo?.visibleItemsInfo?.lastOrNull()?.index ?: 0
            val first = listState?.firstVisibleItemIndex ?: gridState?.firstVisibleItemIndex ?: 0
            last to first
        }.distinctUntilChanged().collect { (last, first) ->
            if (vm.items.isNotEmpty() && last >= vm.items.size - 7) vm.loadMoreIfNeeded()
            if (first > 0) {
                val past = vm.items.take(first.coerceAtMost(vm.items.size)).filterIsInstance<FeedItem.Post>().map { it.id }
                vm.onScrolledPast(past)
            }
        }
    }
}

@Composable
private fun FeedFooter(vm: FeedViewModel, empty: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            vm.error != null && vm.items.isEmpty() -> ErrorRow(vm.error ?: "", onRetry = { vm.retry() })
            vm.error != null -> ErrorRow(vm.error ?: "", onRetry = { vm.loadMore() })
            vm.filter != null -> {
                if (empty) {
                    Text(
                        "No filtered posts",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                            .padding(vertical = 24.dp)
                            .alpha(0.5f),
                    )
                }
                if (vm.loading) {
                    LoadingBox()
                } else if (!vm.reachedEnd) {
                    TextButton(onClick = { vm.loadMore() }, modifier = Modifier.padding(top = 12.dp, bottom = 48.dp)) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Text(" LOAD MORE", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            vm.loading && !vm.refreshing -> LoadingBox(minHeight = if (vm.items.isEmpty()) 400.dp else 100.dp)
            vm.reachedEnd && vm.items.isNotEmpty() -> EndOfFeed()
            vm.reachedEnd && vm.items.isEmpty() -> EmptyState(if (vm.searchQuery.isNotEmpty()) "No results" else "Nothing here")
        }
    }
}

/** Port of `EndOfFeedView`: Winston's fossils with a quirky message; tap five times for a secret. */
@Composable
fun EndOfFeed() {
    val message = remember { QuirkyMessages.endOfFeed() }
    var taps by remember { mutableIntStateOf(0) }
    var secret by remember { mutableStateOf<String?>(null) }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp)
            .clickable {
                taps++
                if (taps >= 5) {
                    taps = 0
                    secret = QuirkyMessages.goAway()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(R.drawable.winston_eof),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(16.dp)),
        )
        Text(
            message,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 4,
            modifier = Modifier
                .offset(y = 20.dp)
                .padding(horizontal = 24.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.3f))
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
    secret?.let { text ->
        AlertDialog(
            onDismissRequest = { secret = null },
            title = { Text("Secrets Unveiled") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { secret = null }) { Text("OK") } },
        )
    }
}

// region sort menu

fun PostSort.icon(): ImageVector = when (this) {
    PostSort.Best -> Icons.Filled.EmojiEvents
    PostSort.Hot -> Icons.Filled.LocalFireDepartment
    PostSort.New -> Icons.Filled.Newspaper
    PostSort.Top -> Icons.Filled.Leaderboard
    PostSort.Controversial -> Icons.Filled.Bolt
    PostSort.Rising -> Icons.AutoMirrored.Filled.TrendingUp
}

fun TopRange.icon(): ImageVector = when (this) {
    TopRange.Hour -> Icons.Filled.Schedule
    TopRange.Day -> Icons.Filled.WbSunny
    TopRange.Week -> Icons.Filled.Update
    TopRange.Month -> Icons.Filled.CalendarMonth
    TopRange.Year -> Icons.Filled.Public
    TopRange.All -> Icons.Filled.AllInclusive
}

@Composable
private fun SortMenu(vm: FeedViewModel) {
    var open by remember { mutableStateOf(false) }
    var topOpen by remember { mutableStateOf(false) }
    val current = vm.sort
    val currentIcon = if (current.sort == PostSort.Top && !vm.isMultiFeed) current.range.icon() else current.sort.icon()
    Box {
        IconButton(onClick = { open = true }) {
            Icon(currentIcon, contentDescription = "Sort: ${current.label}", tint = MaterialTheme.colorScheme.primary)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false; topOpen = false }) {
            if (!topOpen) {
                listOf(PostSort.Best, PostSort.Hot, PostSort.New, PostSort.Rising, PostSort.Controversial).forEach { sort ->
                    SortItem(sort.label, sort.icon(), selected = current.sort == sort) {
                        open = false
                        vm.changeSort(FeedSort(sort, current.range))
                    }
                }
                if (vm.isMultiFeed) {
                    SortItem("Top", PostSort.Top.icon(), selected = current.sort == PostSort.Top) {
                        open = false
                        vm.changeSort(FeedSort(PostSort.Top, TopRange.All))
                    }
                } else {
                    HorizontalDivider()
                    SortItem("Top ▸", PostSort.Top.icon(), selected = current.sort == PostSort.Top) { topOpen = true }
                }
            } else {
                TopRange.entries.forEach { range ->
                    SortItem("Top · ${range.label}", range.icon(), selected = current.sort == PostSort.Top && current.range == range) {
                        open = false
                        topOpen = false
                        vm.setTopRange(range)
                    }
                }
            }
        }
    }
}

@Composable
private fun SortItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
        trailingIcon = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        onClick = onClick,
    )
}

// endregion
