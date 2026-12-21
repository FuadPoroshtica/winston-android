package lo.cafe.winston.ui.subreddit

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.model.SubredditData
import lo.cafe.winston.data.model.SubredditRule
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.EmptyState
import lo.cafe.winston.ui.components.ErrorRow
import lo.cafe.winston.ui.components.LoadingBox
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.components.SubredditIcon
import lo.cafe.winston.ui.components.Tag
import lo.cafe.winston.ui.components.formatBigNumber
import lo.cafe.winston.ui.components.formatDate
import lo.cafe.winston.ui.markdown.Markdown
import lo.cafe.winston.ui.markdown.MarkdownPreviewText
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.search.NsfwGate
import lo.cafe.winston.ui.search.RefreshBox
import lo.cafe.winston.ui.search.contentWidth
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.WColors
import lo.cafe.winston.ui.user.DataBlock

/**
 * Port of `SubredditInfo`: the 125dp icon, name and creation date, subscribe and "Open feed" buttons, then Info
 * (subscribers, users online, description, sidebar) and Rules tabs. The star in the top bar favourites the sub.
 */
@Composable
fun SubredditInfoScreen(name: String) {
    val vm: SubredditInfoViewModel = viewModel(key = "subInfo:${name.lowercase()}") { SubredditInfoViewModel(name) }
    val appUi = LocalAppUi.current
    val settings = LocalAppSettings.current
    val credentialId by appContainer.session.activeCredentialId.collectAsStateWithLifecycle()
    val cachedFlow = remember(name, credentialId) { appContainer.session.observeSub(name) }
    val cached by cachedFlow.collectAsStateWithLifecycle(initialValue = null)
    val sub = vm.sub
    val displayName = sub?.displayName?.ifBlank { null } ?: name
    val favorite = vm.favoriteOverride
        ?: cached?.userHasFavorited
        ?: (settings.localFavorites.any { it.equals(displayName, ignoreCase = true) } || sub?.userHasFavorited == true)

    ScreenScaffold(
        title = "r/$displayName",
        actions = {
            if (credentialId != null && sub != null) {
                IconButton(onClick = { vm.toggleFavorite(favorite) { appUi.message(it) } }) {
                    Icon(
                        if (favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (favorite) "Remove from favourites" else "Add to favourites",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            SubredditMenu(displayName)
        },
    ) { padding ->
        val layoutDirection = LocalLayoutDirection.current
        RefreshBox(
            refreshing = vm.refreshing,
            onRefresh = vm::refresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(start = padding.calculateStartPadding(layoutDirection), end = padding.calculateEndPadding(layoutDirection)),
            indicatorTop = padding.calculateTopPadding(),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (sub == null) {
                    item(key = "state") {
                        val error = vm.error
                        if (error != null) {
                            EmptyState(title = error, action = { TextButton(onClick = vm::load) { Text("Try again") } })
                        } else {
                            LoadingBox(minHeight = 360.dp)
                        }
                    }
                    return@LazyColumn
                }
                item(key = "header") { SubredditHeader(sub, Modifier.contentWidth().padding(horizontal = 16.dp)) }
                item(key = "tabs") { InfoTabs(vm.tab, vm::selectTab, Modifier.contentWidth().padding(horizontal = 16.dp)) }
                when (vm.tab) {
                    SubInfoTab.Info -> infoItems(sub)
                    SubInfoTab.Rules -> rulesItems(vm)
                }
            }
        }
    }
}

@Composable
private fun SubredditHeader(sub: SubredditData, modifier: Modifier) {
    val nav = rememberNav()
    val blur = LocalAppSettings.current.postLink.blurNSFW && sub.over18 == true
    val created = sub.createdUtc
    val faded = MaterialTheme.colorScheme.onSurface
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NsfwGate(blur, Modifier.size(125.dp), large = true) {
            SubredditIcon(sub.iconUrl, sub.displayName, sub.color, size = 125.dp)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("r/${sub.displayName}", fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            sub.title?.takeIf { it.isNotBlank() && !it.equals(sub.displayName, ignoreCase = true) }?.let { title ->
                Text(
                    title,
                    fontSize = 15.sp,
                    color = faded.copy(alpha = 0.75f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                if (created != null) "Created ${formatDate(created)}" else "Created at some point",
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = faded.copy(alpha = 0.5f),
            )
            if (sub.over18 == true) Tag("NSFW", Modifier.padding(top = 4.dp), color = WColors.Red)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            SubscribeButton(sub)
            FilledTonalButton(
                onClick = { nav.push(Dest.Feed(sub.displayName)) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Icon(Icons.Filled.DynamicFeed, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Open feed", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun InfoTabs(current: SubInfoTab, onSelect: (SubInfoTab) -> Unit, modifier: Modifier) {
    SingleChoiceSegmentedButtonRow(modifier) {
        SubInfoTab.entries.forEachIndexed { index, tab ->
            SegmentedButton(
                selected = tab == current,
                onClick = { onSelect(tab) },
                shape = SegmentedButtonDefaults.itemShape(index, SubInfoTab.entries.size),
                label = { Text(tab.label) },
            )
        }
    }
}

private fun LazyListScope.infoItems(sub: SubredditData) {
    item(key = "stats") {
        Row(
            Modifier.contentWidth().padding(horizontal = 16.dp).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DataBlock(Icons.Filled.Groups, "Subscribers", formatBigNumber(sub.subscribers ?: 0), Modifier.weight(1f).fillMaxHeight())
            DataBlock(
                Icons.Filled.Sensors,
                "Online",
                sub.activeUsers?.let(::formatBigNumber) ?: "–",
                Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
    // iOS: the public description, or the sidebar when there is none.
    val description = sub.publicDescription?.takeIf { it.isNotBlank() } ?: sub.description.orEmpty()
    item(key = "description") {
        Column(Modifier.contentWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Description", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (description.isBlank()) {
                Text("This community has no description.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Markdown(description, style = TextStyle(fontSize = 15.sp, lineHeight = 21.sp))
            }
        }
    }
    val sidebar = sub.description?.takeIf { it.isNotBlank() && it.trim() != description.trim() }
    if (sidebar != null) {
        item(key = "sidebar") { SidebarCard(sidebar, Modifier.contentWidth().padding(horizontal = 12.dp)) }
    }
}

/** The long sidebar text (Android addition), collapsed to a preview until tapped. */
@Composable
private fun SidebarCard(text: String, modifier: Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val style = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurface)
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .animateContentSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = if (expanded) "Collapse" else "Expand") { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Sidebar", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (expanded) Markdown(text, style = style) else MarkdownPreviewText(text, style.copy(color = style.color.copy(alpha = 0.75f)), maxLines = 3)
    }
}

private fun LazyListScope.rulesItems(vm: SubredditInfoViewModel) {
    val rules = vm.rules
    val error = vm.rulesError
    when {
        rules == null && error != null -> item(key = "rules_state") { ErrorRow(error, onRetry = vm::loadRules) }
        rules == null -> item(key = "rules_state") { LoadingBox(minHeight = 200.dp) }
        rules.rules.isEmpty() -> item(key = "rules_state") {
            EmptyState(title = "No rules", message = "This sub doesn't have any rules.")
        }
        else -> itemsIndexed(rules.rules, key = { index, _ -> "rule_$index" }) { index, rule ->
            RuleCard(index + 1, rule, Modifier.contentWidth().padding(horizontal = 12.dp))
        }
    }
}

/** Port of the rules list: a numbered accent circle, the rule's name and its description as markdown. */
@Composable
private fun RuleCard(number: Int, rule: SubredditRule, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(colors.primary), contentAlignment = Alignment.Center) {
            Text(number.toString(), color = colors.onPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(rule.shortName?.takeIf { it.isNotBlank() } ?: "Unnamed rule", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Markdown(
                rule.description?.takeIf { it.isNotBlank() } ?: "Rule without description.",
                style = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, color = colors.onSurface.copy(alpha = 0.85f)),
            )
        }
    }
}

@Composable
private fun SubredditMenu(name: String) {
    val appUi = LocalAppUi.current
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val url = "https://www.reddit.com/r/$name"
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Share") },
                leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                onClick = { open = false; appUi.share(context, url, "r/$name") },
            )
            DropdownMenuItem(
                text = { Text("Open in browser") },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                onClick = { open = false; appUi.openBrowser(context, url) },
            )
        }
    }
}
