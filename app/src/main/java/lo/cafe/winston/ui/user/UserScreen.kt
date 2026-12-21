package lo.cafe.winston.ui.user

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.MarkChatRead
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.api.PostSort
import lo.cafe.winston.data.model.UserData
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.Avatar
import lo.cafe.winston.ui.components.EmptyState
import lo.cafe.winston.ui.components.GroupedDivider
import lo.cafe.winston.ui.components.GroupedRow
import lo.cafe.winston.ui.components.GroupedSection
import lo.cafe.winston.ui.components.LoadingBox
import lo.cafe.winston.ui.components.RemoteImage
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.components.Tag
import lo.cafe.winston.ui.components.formatBigNumber
import lo.cafe.winston.ui.components.formatDate
import lo.cafe.winston.ui.feed.EndOfFeed
import lo.cafe.winston.ui.feed.icon
import lo.cafe.winston.ui.inbox.ComposeMessageSheet
import lo.cafe.winston.ui.markdown.markdownPreview
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.LocalPaneInfo
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.post.PostCard
import lo.cafe.winston.ui.post.SavedCommentCard
import lo.cafe.winston.ui.search.ChoicePillRow
import lo.cafe.winston.ui.search.ListFooter
import lo.cafe.winston.ui.search.LoadMoreEffect
import lo.cafe.winston.ui.search.LoggedOutState
import lo.cafe.winston.ui.search.NsfwGate
import lo.cafe.winston.ui.search.RefreshBox
import lo.cafe.winston.ui.search.contentWidth
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.LocalWinstonTheme
import lo.cafe.winston.ui.theme.WColors

private val BannerHeight = 160.dp
private val AvatarSize = 125.dp
private val AvatarRing = 4.dp

/** Index of the content tabs in the Me list (header, quick links, tabs). */
private const val ME_TABS_INDEX = 2

/**
 * The Me tab (port of `Me`): your own profile with quick links to Saved, Upvoted, Downvoted, Hidden and the Posts
 * Box. Without an account it explains how to add one.
 */
@Composable
fun MeScreen() {
    val session = appContainer.session
    val credentialId by session.activeCredentialId.collectAsStateWithLifecycle()
    val me by session.me.collectAsStateWithLifecycle()
    val current = me
    when {
        credentialId == null -> ScreenScaffold(title = "Me", large = true) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                LoggedOutState("Add your Reddit account to see your profile, karma, saved posts and everything you've upvoted.")
            }
        }
        current == null -> MeLoading()
        else -> {
            val vm: UserViewModel = viewModel(key = "me:${current.name.lowercase()}") { UserViewModel(current.name, current) }
            UserProfile(vm, isMeTab = true)
        }
    }
}

/** Any user's profile (port of `UserView`). */
@Composable
fun UserScreen(name: String) {
    val vm: UserViewModel = viewModel(key = "user:${name.lowercase()}") {
        UserViewModel(name, appContainer.session.me.value?.takeIf { it.name.equals(name, ignoreCase = true) })
    }
    UserProfile(vm, isMeTab = false)
}

@Composable
private fun MeLoading() {
    val session = appContainer.session
    val error by session.meError.collectAsStateWithLifecycle()
    val syncing by session.syncing.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var retrying by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (session.me.value == null && !session.syncing.value) session.refreshMe()
    }
    ScreenScaffold(title = "Me", large = true) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            val message = error
            if (message != null && !syncing && !retrying) {
                EmptyState(
                    title = "Couldn't load your profile",
                    message = message,
                    action = {
                        TextButton(onClick = {
                            retrying = true
                            scope.launch {
                                session.refreshMe()
                                retrying = false
                            }
                        }) { Text("Try again") }
                    },
                )
            } else {
                LoadingBox(minHeight = 300.dp)
            }
        }
    }
}

@Composable
private fun UserProfile(vm: UserViewModel, isMeTab: Boolean) {
    val appUi = LocalAppUi.current
    val context = LocalContext.current
    val me by appContainer.session.me.collectAsStateWithLifecycle()
    val credentialId by appContainer.session.activeCredentialId.collectAsStateWithLifecycle()
    val isMe = me?.name.equals(vm.name, ignoreCase = true)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var composing by rememberSaveable { mutableStateOf(false) }
    val name = vm.user?.name?.ifBlank { null } ?: vm.name

    ScreenScaffold(
        title = if (isMeTab) name else "u/$name",
        large = isMeTab,
        actions = {
            if (vm.tab.sortable && !vm.profileMissing) UserSortMenu(vm.sort, vm::selectSort)
            UserMenu(
                isMe = isMe,
                canMessage = credentialId != null && !isMe && !vm.profileMissing,
                onMessage = { composing = true },
                onShare = { appUi.share(context, "https://www.reddit.com/user/$name", "u/$name") },
                onSwitchAccount = { appUi.accountSwitcher = true },
            )
        },
    ) { padding ->
        UserProfileList(
            vm = vm,
            isMe = isMe,
            showQuickLinks = isMeTab,
            padding = padding,
            listState = listState,
            onQuickTab = { tab ->
                vm.selectTab(tab)
                scope.launch { listState.animateScrollToItem(ME_TABS_INDEX) }
            },
        )
    }
    if (composing) ComposeMessageSheet(onDismiss = { composing = false }, initialTo = name)
}

@Composable
private fun UserProfileList(
    vm: UserViewModel,
    isMe: Boolean,
    showQuickLinks: Boolean,
    padding: PaddingValues,
    listState: LazyListState,
    onQuickTab: (UserTab) -> Unit,
) {
    val compact = LocalAppSettings.current.isCompact(null)
    val cardTheme = LocalWinstonTheme.current.postLinks.theme
    val outer = cardTheme.outerHPadding.dp
    val child = LocalPaneInfo.current.child as? Dest.Post
    val accent = MaterialTheme.colorScheme.primary
    val layoutDirection = LocalLayoutDirection.current
    LoadMoreEffect(listState) { vm.loadMoreIfNeeded() }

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
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "header") { ProfileHeader(vm, Modifier.contentWidth().padding(horizontal = 12.dp)) }
            if (vm.profileMissing) return@LazyColumn
            if (showQuickLinks) {
                item(key = "links") { MeQuickLinks(onQuickTab, Modifier.contentWidth().padding(top = 10.dp)) }
            }
            item(key = "tabs") {
                ChoicePillRow(
                    options = UserTab.entries.filter { isMe || !it.selfOnly },
                    selected = vm.tab,
                    label = { it.label },
                    onSelect = vm::selectTab,
                    modifier = Modifier.contentWidth().padding(top = 10.dp),
                )
            }
            item(key = "title") {
                Text(
                    vm.tab.sectionTitle,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.contentWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            items(vm.items, key = { it.key }, contentType = { if (it is UserItem.Post) "post" else "comment" }) { item ->
                val rowModifier = Modifier.contentWidth().padding(horizontal = outer, vertical = 5.dp)
                when (item) {
                    is UserItem.Post -> PostCard(
                        item.post,
                        rowModifier,
                        showSub = true,
                        compact = compact,
                        selected = child?.id == item.post.id && child.highlightCommentId == null,
                    )
                    is UserItem.Comment -> {
                        val selected = child?.highlightCommentId == item.comment.id
                        SavedCommentCard(
                            item.comment,
                            if (selected) rowModifier.border(2.dp, accent, RoundedCornerShape(cardTheme.cornerRadius.dp)) else rowModifier,
                        )
                    }
                }
            }
            item(key = "footer") {
                ListFooter(
                    loading = vm.loading && !vm.refreshing,
                    error = vm.error,
                    isEmpty = vm.items.isEmpty(),
                    reachedEnd = vm.reachedEnd,
                    onRetry = vm::retry,
                    modifier = Modifier.padding(horizontal = outer),
                    empty = { EmptyState(title = emptyTitle(vm.tab)) },
                    end = { EndOfFeed() },
                )
            }
        }
    }
}

private fun emptyTitle(tab: UserTab): String = when (tab) {
    UserTab.Overview -> "No activity yet"
    UserTab.Posts -> "No posts yet"
    UserTab.Comments -> "No comments yet"
    UserTab.Saved -> "Nothing saved yet"
    UserTab.Upvoted -> "No upvoted posts"
    UserTab.Downvoted -> "No downvoted posts"
    UserTab.Hidden -> "No hidden posts"
}

@Composable
private fun ProfileHeader(vm: UserViewModel, modifier: Modifier) {
    val user = vm.user
    val error = vm.userError
    when {
        user != null -> UserHeader(
            user = user,
            tab = vm.tab,
            // Port of the iOS karma blocks: tapping one filters the activity; tapping it again shows everything.
            onToggle = { target -> vm.selectTab(if (vm.tab == target) UserTab.Overview else target) },
            modifier = modifier,
        )
        error != null -> EmptyState(
            title = error,
            modifier = modifier,
            message = "The account may have been deleted, suspended or renamed.",
            action = { TextButton(onClick = vm::retry) { Text("Try again") } },
        )
        else -> LoadingBox(modifier, minHeight = 280.dp)
    }
}

/**
 * Profile header: banner (160dp) with the 125dp avatar overlapping its bottom edge, name, description, the karma
 * blocks (which filter the activity) and "User since".
 */
@Composable
fun UserHeader(user: UserData, tab: UserTab, onToggle: (UserTab) -> Unit, modifier: Modifier = Modifier) {
    val blur = LocalAppSettings.current.postLink.blurNSFW && user.subreddit?.over18 == true
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BannerAndAvatar(user, blur)
        NameBlock(user)
        user.subreddit?.publicDescription?.takeIf { it.isNotBlank() }?.let { description ->
            val text = remember(description) { markdownPreview(description) }
            Text(
                text,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
        }
        KarmaBlocks(user, tab, onToggle)
    }
}

@Composable
private fun BannerAndAvatar(user: UserData, blur: Boolean) {
    val banner = user.bannerUrl
    val avatar: @Composable () -> Unit = {
        NsfwGate(blur, Modifier.size(AvatarSize), large = true) {
            Avatar(url = user.avatarUrl, name = user.name, size = AvatarSize)
        }
    }
    if (banner == null) {
        avatar()
        return
    }
    val ringSize = AvatarSize + AvatarRing * 2
    val bannerShape = RoundedCornerShape(16.dp)
    Box(Modifier.fillMaxWidth().height(BannerHeight + ringSize / 2)) {
        NsfwGate(blur, Modifier.fillMaxWidth().height(BannerHeight), shape = bannerShape, large = true) {
            RemoteImage(banner, contentDescription = null, modifier = Modifier.fillMaxWidth().height(BannerHeight).clip(bannerShape))
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .size(ringSize)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) { avatar() }
    }
}

@Composable
private fun NameBlock(user: UserData) {
    val title = user.subreddit?.title?.takeIf { it.isNotBlank() && !it.equals(user.name, ignoreCase = true) }
    val tags = buildList {
        if (user.isSuspended == true) add("Suspended" to WColors.Red)
        if (user.isEmployee == true) add("Reddit admin" to WColors.Red)
        if (user.isMod == true) add("Moderator" to WColors.Green)
        if (user.isGold == true) add("Premium" to WColors.Orange)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title ?: "u/${user.name}", fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (title != null) {
            Text("u/${user.name}", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
        }
        if (tags.isNotEmpty()) {
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { (text, color) -> Tag(text, color = color) }
            }
        }
    }
}

@Composable
private fun KarmaBlocks(user: UserData, tab: UserTab, onToggle: (UserTab) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (user.linkKarma != null || user.commentKarma != null) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                user.linkKarma?.let { karma ->
                    DataBlock(
                        Icons.Filled.EditNote,
                        "Post karma",
                        formatBigNumber(karma),
                        Modifier.weight(1f).fillMaxHeight(),
                        selected = tab == UserTab.Posts,
                        onClick = { onToggle(UserTab.Posts) },
                    )
                }
                user.commentKarma?.let { karma ->
                    DataBlock(
                        Icons.Filled.MarkChatRead,
                        "Comment karma",
                        formatBigNumber(karma),
                        Modifier.weight(1f).fillMaxHeight(),
                        selected = tab == UserTab.Comments,
                        onClick = { onToggle(UserTab.Comments) },
                    )
                }
            }
        }
        user.createdUtc?.let { created ->
            DataBlock(Icons.Filled.Cake, "User since", formatDate(created), Modifier.fillMaxWidth())
        }
    }
}

/** Me-only shortcuts. Saved opens the saved feed; the vote/hidden lists switch the content tabs below. */
@Composable
private fun MeQuickLinks(onTab: (UserTab) -> Unit, modifier: Modifier) {
    val nav = rememberNav()
    val child = LocalPaneInfo.current.child
    val boxCount = LocalAppSettings.current.postsInBox.size
    val selectedBg = Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
    GroupedSection(modifier) {
        GroupedRow(
            "Saved",
            modifier = if (child == Dest.Feed("saved")) selectedBg else Modifier,
            icon = Icons.Filled.Bookmark,
            iconTint = WColors.Green,
            showChevron = true,
            onClick = { nav.push(Dest.Feed("saved")) },
        )
        GroupedDivider()
        GroupedRow("Upvoted", icon = Icons.Filled.ArrowUpward, iconTint = WColors.Orange, showChevron = true, onClick = { onTab(UserTab.Upvoted) })
        GroupedDivider()
        GroupedRow("Downvoted", icon = Icons.Filled.ArrowDownward, iconTint = WColors.Blue, showChevron = true, onClick = { onTab(UserTab.Downvoted) })
        GroupedDivider()
        GroupedRow("Hidden", icon = Icons.Filled.VisibilityOff, iconTint = WColors.Gray, showChevron = true, onClick = { onTab(UserTab.Hidden) })
        GroupedDivider()
        GroupedRow(
            "Posts Box",
            modifier = if (child == Dest.PostsBox) selectedBg else Modifier,
            icon = Icons.Filled.Inventory2,
            iconTint = WColors.Teal,
            showChevron = true,
            onClick = { nav.push(Dest.PostsBox) },
            trailing = if (boxCount > 0) {
                { Text(boxCount.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else {
                null
            },
        )
    }
}

@Composable
private fun UserSortMenu(current: PostSort, onSelect: (PostSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    Box {
        IconButton(onClick = { open = true }) {
            Icon(current.icon(), contentDescription = "Sort: ${current.label}", tint = accent)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            UserSorts.forEach { sort ->
                DropdownMenuItem(
                    text = {
                        Text(
                            if (sort == PostSort.Top) "Top · All time" else sort.label,
                            fontWeight = if (sort == current) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    trailingIcon = { Icon(sort.icon(), contentDescription = null, tint = accent) },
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
private fun UserMenu(
    isMe: Boolean,
    canMessage: Boolean,
    onMessage: () -> Unit,
    onShare: () -> Unit,
    onSwitchAccount: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (canMessage) {
                DropdownMenuItem(
                    text = { Text("Send message") },
                    leadingIcon = { Icon(Icons.Filled.Mail, contentDescription = null) },
                    onClick = { open = false; onMessage() },
                )
            }
            DropdownMenuItem(
                text = { Text("Share profile") },
                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                onClick = { open = false; onShare() },
            )
            if (isMe) {
                DropdownMenuItem(
                    text = { Text("Switch account") },
                    leadingIcon = { Icon(Icons.Filled.SwitchAccount, contentDescription = null) },
                    onClick = { open = false; onSwitchAccount() },
                )
            }
        }
    }
}
