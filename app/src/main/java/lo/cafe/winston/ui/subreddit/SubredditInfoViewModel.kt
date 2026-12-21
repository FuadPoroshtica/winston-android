package lo.cafe.winston.ui.subreddit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.model.SubredditData
import lo.cafe.winston.data.model.SubredditRules
import lo.cafe.winston.data.net.RedditApiException
import lo.cafe.winston.ui.search.friendlyError

/** Port of `SubInfoTabs` (the iOS "My posts" tab was an empty placeholder and isn't ported). */
enum class SubInfoTab(val label: String) { Info("Info"), Rules("Rules") }

/** Port of `SubredditInfo`'s data: `/r/{name}/about`, lazily loaded rules, and the favourite toggle. */
class SubredditInfoViewModel(val name: String) : ViewModel() {
    private val api = appContainer.api

    var sub by mutableStateOf<SubredditData?>(null); private set
    var loading by mutableStateOf(false); private set
    var refreshing by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var tab by mutableStateOf(SubInfoTab.Info); private set

    var rules by mutableStateOf<SubredditRules?>(null); private set
    var rulesLoading by mutableStateOf(false); private set
    var rulesError by mutableStateOf<String?>(null); private set

    /** Optimistic favourite state until the next refresh of the cached subscription. */
    var favoriteOverride by mutableStateOf<Boolean?>(null); private set

    init {
        load()
    }

    fun load() {
        loading = true
        error = null
        viewModelScope.launch {
            try {
                val fetched = api.fetchSubreddit(name)
                when {
                    fetched != null -> sub = fetched
                    sub == null -> error = "Couldn't load r/$name"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (sub == null) {
                    error = when ((e as? RedditApiException)?.code) {
                        403 -> "r/$name is private"
                        404 -> "r/$name doesn't exist or was banned"
                        else -> friendlyError(e, "Couldn't load r/$name")
                    }
                }
            } finally {
                loading = false
                refreshing = false
            }
        }
    }

    fun refresh() {
        refreshing = true
        load()
        if (rules != null || tab == SubInfoTab.Rules) loadRules()
    }

    fun selectTab(target: SubInfoTab) {
        tab = target
        if (target == SubInfoTab.Rules && rules == null && !rulesLoading) loadRules()
    }

    fun loadRules() {
        rulesLoading = true
        rulesError = null
        viewModelScope.launch {
            try {
                rules = api.fetchSubredditRules(name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (rules == null) rulesError = friendlyError(e, "Couldn't load the rules")
            } finally {
                rulesLoading = false
            }
        }
    }

    /** Favourites work for subscribed subs (cached row) and, like iOS's `likedButNotSubbed`, for the rest too. */
    fun toggleFavorite(current: Boolean, notify: (String) -> Unit) {
        val target = sub ?: return
        val wanted = !current
        favoriteOverride = wanted
        viewModelScope.launch {
            val ok = appContainer.session.setFavorite(target, wanted)
            if (ok) {
                notify(if (wanted) "Added r/${target.displayName} to favourites" else "Removed r/${target.displayName} from favourites")
            } else {
                favoriteOverride = current
                notify("Couldn't update your favourites")
            }
        }
    }
}
