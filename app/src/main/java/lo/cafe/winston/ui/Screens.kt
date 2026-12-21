package lo.cafe.winston.ui

import androidx.compose.runtime.Composable
import lo.cafe.winston.ui.feed.FeedScreen
import lo.cafe.winston.ui.feed.MultiFeedScreen
import lo.cafe.winston.ui.inbox.InboxScreen
import lo.cafe.winston.ui.nav.BackEntry
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.post.PostScreen
import lo.cafe.winston.ui.postsbox.PostsBoxScreen
import lo.cafe.winston.ui.search.SearchScreen
import lo.cafe.winston.ui.settings.SettingsPanelScreen
import lo.cafe.winston.ui.settings.SettingsScreen
import lo.cafe.winston.ui.subreddit.SubredditInfoScreen
import lo.cafe.winston.ui.subreddits.SubredditsScreen
import lo.cafe.winston.ui.user.MeScreen
import lo.cafe.winston.ui.user.UserScreen

/** Maps a back-stack entry to its screen. */
@Composable
fun DestContent(entry: BackEntry) {
    when (val dest = entry.dest) {
        Dest.Subreddits -> SubredditsScreen()
        Dest.Inbox -> InboxScreen()
        Dest.Me -> MeScreen()
        Dest.Search -> SearchScreen()
        Dest.Settings -> SettingsScreen()
        is Dest.Feed -> FeedScreen(dest.id)
        is Dest.Multi -> MultiFeedScreen(dest.path, dest.name)
        is Dest.Post -> PostScreen(dest)
        is Dest.SubredditInfo -> SubredditInfoScreen(dest.name)
        is Dest.User -> UserScreen(dest.name)
        Dest.PostsBox -> PostsBoxScreen()
        is Dest.SettingsPanel -> SettingsPanelScreen(dest.panel, dest.arg)
    }
}
