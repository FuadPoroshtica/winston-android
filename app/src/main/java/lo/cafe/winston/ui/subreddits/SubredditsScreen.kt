package lo.cafe.winston.ui.subreddits

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.db.CachedMulti
import lo.cafe.winston.data.db.CachedSub
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.components.SubredditIcon
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.LocalPaneInfo
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.post.NsfwBlur
import lo.cafe.winston.ui.post.SwipeActionUi
import lo.cafe.winston.ui.post.SwipeActionsBox
import lo.cafe.winston.ui.post.SwipeSlots
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.WColors

/**
 * Port of `Subreddits` (Posts tab root): the four big feed buttons, Posts Box, custom feeds, favourites and the
 * alphabetical subscription list with a letter jumper. Swipe a row to unsubscribe; tap the star to favourite.
 */
@Composable
fun SubredditsScreen() {
    val session = appContainer.session
    val subs by session.subscriptions.collectAsStateWithLifecycle()
    val multis by session.multis.collectAsStateWithLifecycle()
    val syncing by session.syncing.collectAsStateWithLifecycle()
    val settings = LocalAppSettings.current
    val nav = rememberNav()
    val pane = LocalPaneInfo.current
    val selectedFeed = (pane.child as? Dest.Feed)?.id?.lowercase()
    val selectedMulti = (pane.child as? Dest.Multi)?.path
    var query by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val filtered = remember(subs, query) {
        subs.filter { query.isBlank() || it.displayName.contains(query.trim(), ignoreCase = true) }
            .sortedBy { it.displayName.lowercase() }
    }
    val favorites = remember(filtered) { filtered.filter { it.userHasFavorited } }
    val localFavorites = settings.localFavorites.filter { name -> subs.none { it.displayName.equals(name, true) } && (query.isBlank() || name.contains(query, true)) }
    val sections = remember(filtered, settings.appearance.disableAlphabetLettersSectionsInSubsList) {
        if (settings.appearance.disableAlphabetLettersSectionsInSubsList) {
            listOf("Subscriptions" to filtered)
        } else {
            filtered.groupBy { sub ->
                val c = sub.displayName.firstOrNull()?.uppercaseChar() ?: '#'
                if (c.isLetter()) c.toString() else "#"
            }.toSortedMap(compareBy<String> { it == "#" }.thenBy { it }).toList()
        }
    }

    ScreenScaffold(title = "Subreddits", large = true) { padding ->
        PullToRefreshBox(isRefreshing = syncing, onRefresh = { session.refreshAll() }, modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                val showJumper = sections.size > 6 && query.isBlank()
                LazyColumn(
                    state = listState,
                    // Like a UITableView section index, the jumper insets the rows instead of covering them.
                    contentPadding = PaddingValues(
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding() + 24.dp,
                        end = if (showJumper) 12.dp else 0.dp,
                    ),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "search") {
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Search my subreddits") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = TextFieldDefaults.colors(
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    if (query.isBlank()) {
                        item(key = "bigButtons") { BigFeedButtons(selectedFeed) }
                        if (settings.postsInBox.isNotEmpty()) {
                            item(key = "postsBox") {
                                SectionCard {
                                    SimpleRow(
                                        title = "Posts Box",
                                        subtitle = "${settings.postsInBox.size} saved for later",
                                        icon = Icons.Filled.Inventory2,
                                        tint = WColors.Orange,
                                        selected = pane.child == Dest.PostsBox,
                                    ) { nav.push(Dest.PostsBox) }
                                }
                            }
                        }
                        if (multis.isNotEmpty()) {
                            item(key = "multisHeader") { SectionHeader("Custom feeds") }
                            item(key = "multis") { MultisRow(multis, selectedMulti) { nav.push(Dest.Multi(it.path, it.displayName)) } }
                        }
                    }
                    if (favorites.isNotEmpty() || localFavorites.isNotEmpty()) {
                        item(key = "favHeader") { SectionHeader("Favorites") }
                        item(key = "favs") {
                            SectionCard {
                                favorites.forEachIndexed { i, sub ->
                                    SubRow(sub, selected = selectedFeed == sub.displayName.lowercase(), divider = i > 0)
                                }
                                localFavorites.forEachIndexed { i, name ->
                                    LocalFavoriteRow(name, selected = selectedFeed == name.lowercase(), divider = i > 0 || favorites.isNotEmpty())
                                }
                            }
                        }
                    }
                    sections.forEach { (letter, list) ->
                        item(key = "h_$letter") { SectionHeader(letter) }
                        item(key = "s_$letter") {
                            SectionCard {
                                list.forEachIndexed { i, sub ->
                                    SubRow(sub, selected = selectedFeed == sub.displayName.lowercase(), divider = i > 0)
                                }
                            }
                        }
                    }
                    if (subs.isEmpty() && !syncing) {
                        item(key = "empty") {
                            Text(
                                "No subscriptions yet. Find communities in Search.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(24.dp),
                            )
                        }
                    }
                }
                if (showJumper) {
                    // Items before the first section: search, big buttons, optional Posts Box, optional custom feeds
                    // (header + row) and optional favourites (header + card). Each section is a header + card.
                    val base = 2 +
                        (if (settings.postsInBox.isNotEmpty()) 1 else 0) +
                        (if (multis.isNotEmpty()) 2 else 0) +
                        (if (favorites.isNotEmpty() || localFavorites.isNotEmpty()) 2 else 0)
                    AlphabetJumper(
                        letters = sections.map { it.first },
                        modifier = Modifier.align(Alignment.CenterEnd).padding(top = padding.calculateTopPadding(), end = 2.dp),
                    ) { letter ->
                        val section = sections.indexOfFirst { it.first == letter }
                        if (section >= 0) scope.launch { listState.scrollToItem(base + section * 2) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 32.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) { content() }
}

/** Port of the 2×2 big buttons: Home, Popular, All, Saved. */
@Composable
private fun BigFeedButtons(selected: String?) {
    val nav = rememberNav()
    val items = listOf(
        Triple("home", "Home", Icons.Filled.Home) to WColors.Blue,
        Triple("popular", "Popular", Icons.Filled.TrendingUp) to WColors.Red,
        Triple("all", "All", Icons.Filled.Whatshot) to WColors.Orange,
        Triple("saved", "Saved", Icons.Filled.Bookmark) to WColors.Green,
    )
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (info, color) ->
                    val (id, label, icon) = info
                    BigButton(label, icon, color, selected = selected == id, modifier = Modifier.weight(1f)) { nav.push(Dest.Feed(id)) }
                }
            }
        }
    }
}

@Composable
private fun BigButton(label: String, icon: ImageVector, color: Color, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) color.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MultisRow(multis: List<CachedMulti>, selected: String?, onClick: (CachedMulti) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(multis, key = { it.path }) { multi ->
            Column(
                Modifier
                    .width(140.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected == multi.path) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onClick(multi) }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SubredditIcon(multi.iconUrl, multi.displayName, multi.keyColor, size = 32.dp)
                Text(multi.displayName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${multi.subredditList.size} subreddits",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SimpleRow(title: String, subtitle: String?, icon: ImageVector, tint: Color, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SubRow(sub: CachedSub, selected: Boolean, divider: Boolean) {
    val nav = rememberNav()
    val appUi = LocalAppUi.current
    val scope = rememberCoroutineScope()
    val settings = LocalAppSettings.current
    val unsubscribe = SwipeActionUi(
        id = "unsubscribe",
        label = "Unsubscribe",
        icon = Icons.Filled.RemoveCircle,
        color = Color.White,
        background = WColors.Red,
    ) {
        scope.launch {
            if (!appContainer.session.unsubscribe(sub)) appUi.message("Couldn't unsubscribe from r/${sub.displayName}")
        }
    }
    SwipeActionsBox(SwipeSlots(leftFirst = unsubscribe), enabled = !settings.behavior.disableSwipeActions) {
        Column(Modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (divider) androidx.compose.material3.HorizontalDivider(Modifier.padding(start = 56.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable { nav.push(Dest.Feed(sub.displayName)) }
                    .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                NsfwBlur(enabled = sub.over18 && settings.postLink.blurNSFW, small = true) {
                    SubredditIcon(sub.iconUrl, sub.displayName, sub.keyColor, size = 30.dp)
                }
                Text(sub.displayName, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp)
                IconButton(onClick = {
                    scope.launch {
                        if (!appContainer.session.setFavorite(sub, !sub.userHasFavorited)) appUi.message("Couldn't update favorites")
                    }
                }) {
                    Icon(
                        if (sub.userHasFavorited) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = if (sub.userHasFavorited) "Unfavorite" else "Favorite",
                        tint = if (sub.userHasFavorited) WColors.Orange else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalFavoriteRow(name: String, selected: Boolean, divider: Boolean) {
    val nav = rememberNav()
    Column {
        if (divider) androidx.compose.material3.HorizontalDivider(Modifier.padding(start = 56.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                .clickable { nav.push(Dest.Feed(name)) }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SubredditIcon(null, name, null, size = 30.dp)
            Text(name, modifier = Modifier.weight(1f), fontSize = 16.sp)
            Icon(Icons.Filled.Star, contentDescription = null, tint = WColors.Orange, modifier = Modifier.padding(end = 12.dp))
        }
    }
}

/** Port of the alphabet jumper on the right edge of the list. */
@Composable
private fun AlphabetJumper(letters: List<String>, modifier: Modifier, onLetter: (String) -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        letters.forEach { letter ->
            Text(
                letter,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clip(CircleShape).clickable { onLetter(letter) }.padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
    }
}
