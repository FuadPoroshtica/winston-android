package lo.cafe.winston.data.repo

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import lo.cafe.winston.data.api.RedditApi
import lo.cafe.winston.data.auth.Credential
import lo.cafe.winston.data.auth.CredentialsRepository
import lo.cafe.winston.data.db.CachedMulti
import lo.cafe.winston.data.db.CachedSub
import lo.cafe.winston.data.db.WinstonDatabase
import lo.cafe.winston.data.model.MultiData
import lo.cafe.winston.data.model.SubredditData
import lo.cafe.winston.data.model.UserData
import lo.cafe.winston.data.model.rootUrl
import lo.cafe.winston.data.settings.SettingsRepository

/**
 * The signed-in account: `me`, subscriptions and multis for the selected credential.
 * Port of `RedditCredentialsManager.updateMe`, `fetchSubs`, `fetchMyMultis` and the subscribe/favorite toggles.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionRepository(
    private val api: RedditApi,
    private val credentials: CredentialsRepository,
    private val db: WinstonDatabase,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    private val _me = MutableStateFlow<UserData?>(null)
    val me: StateFlow<UserData?> = _me.asStateFlow()

    private val _meError = MutableStateFlow<String?>(null)
    val meError: StateFlow<String?> = _meError.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    val selectedCredential: StateFlow<Credential?> = credentials.selected

    /** Id of the active, authorized credential, or null. */
    val activeCredentialId: StateFlow<String?> = credentials.selected
        .map { it?.takeIf { c -> c.isAuthorized }?.id }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, credentials.selected.value?.takeIf { it.isAuthorized }?.id)

    val subscriptions: StateFlow<List<CachedSub>> = activeCredentialId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else db.subs().observe(id) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val multis: StateFlow<List<CachedMulti>> = activeCredentialId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else db.multis().observe(id) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private var refreshJob: Job? = null

    init {
        scope.launch {
            var last: String? = null
            activeCredentialId.collect { id ->
                if (id != last) {
                    last = id
                    _me.value = null
                    if (id != null) refreshAll()
                }
            }
        }
        scope.launch {
            // Startup task port: drop cached rows of credentials that no longer exist.
            val ids = credentials.credentials.value.map { it.id }.ifEmpty { listOf("__none__") }
            runCatching {
                db.subs().deleteOrphans(ids)
                db.multis().deleteOrphans(ids)
            }
        }
    }

    fun refreshAll() {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            _syncing.value = true
            launch { refreshMe() }
            launch { refreshSubscriptions() }
            launch { refreshMultis() }
        }
        refreshJob?.invokeOnCompletion { _syncing.value = false }
    }

    suspend fun refreshMe(): UserData? {
        val credential = credentials.selected.value ?: return null
        if (!credential.isAuthorized) return null
        return try {
            val me = api.fetchMe()
            _me.value = me
            _meError.value = null
            // Keep the account's name and avatar fresh for the account switcher.
            val avatar = me.avatarUrl?.let(::rootUrl)
            if (credential.userName != me.name || credential.profilePicture != avatar) {
                credentials.update(credential.id) { it.copy(userName = me.name, profilePicture = avatar) }
            }
            me
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w("Session", "fetchMe failed", e)
            _meError.value = e.message ?: "Couldn't load your profile"
            null
        }
    }

    suspend fun refreshSubscriptions(): Boolean {
        val credentialId = activeCredentialId.value ?: return false
        return try {
            val subs = api.fetchSubscriptions()
                .filter { it.subredditType != "user" }
                .map { it.toCached(credentialId) }
            db.subs().replaceAll(credentialId, subs)
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w("Session", "fetchSubs failed", e)
            false
        }
    }

    suspend fun refreshMultis(): Boolean {
        val credentialId = activeCredentialId.value ?: return false
        return try {
            val multis = api.fetchMyMultis().map { it.toCached(credentialId) }
            db.multis().replaceAll(credentialId, multis)
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w("Session", "fetchMyMultis failed", e)
            false
        }
    }

    fun isSubscribed(name: String): Boolean = subscriptions.value.any {
        it.name == name || it.displayName.equals(name, ignoreCase = true)
    }

    fun observeSub(key: String): Flow<CachedSub?> {
        val id = activeCredentialId.value ?: return flowOf(null)
        return db.subs().observeOne(id, key)
    }

    /** Port of `subscribeToggle(optimistic:)`. Returns the new subscribed state, or null on failure. */
    suspend fun setSubscribed(sub: SubredditData, subscribe: Boolean): Boolean {
        val credentialId = activeCredentialId.value ?: return false
        val previous = db.subs().find(credentialId, sub.fullname)
        if (subscribe) db.subs().upsert(listOf(sub.toCached(credentialId).copy(userIsSubscriber = true)))
        else db.subs().delete(credentialId, sub.fullname)
        return try {
            api.subscribe(subscribe, sub.fullname)
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w("Session", "subscribe failed", e)
            if (subscribe) db.subs().delete(credentialId, sub.fullname)
            else if (previous != null) db.subs().upsert(listOf(previous))
            false
        }
    }

    suspend fun unsubscribe(cached: CachedSub): Boolean {
        db.subs().delete(cached.credentialId, cached.name)
        return try {
            api.subscribe(false, cached.name)
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            db.subs().upsert(listOf(cached))
            false
        }
    }

    /** Port of `favoriteToggle(entity:)`: optimistic flip, API call, revert on failure. */
    suspend fun setFavorite(cached: CachedSub, favorite: Boolean): Boolean {
        db.subs().upsert(listOf(cached.copy(userHasFavorited = favorite)))
        return try {
            api.favorite(favorite, cached.displayName)
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            db.subs().upsert(listOf(cached))
            false
        }
    }

    /** Favourite a subreddit that may not be in the cache (subreddit info screen). */
    suspend fun setFavorite(sub: SubredditData, favorite: Boolean): Boolean {
        val credentialId = activeCredentialId.value
        val cached = credentialId?.let { db.subs().find(it, sub.fullname) }
        if (cached != null) return setFavorite(cached, favorite)
        // Not subscribed: keep a local favourite like iOS's `likedButNotSubbed`, and tell Reddit too.
        settings.update { s ->
            val list = s.localFavorites.filterNot { it.equals(sub.displayName, true) }
            s.copy(localFavorites = if (favorite) list + sub.displayName else list)
        }
        return runCatching { api.favorite(favorite, sub.displayName) }.isSuccess
    }

    fun clearMe() {
        _me.value = null
    }
}

fun SubredditData.toCached(credentialId: String) = CachedSub(
    credentialId = credentialId,
    name = fullname,
    displayName = displayName,
    title = title,
    iconUrl = iconUrl?.let(::rootUrl),
    keyColor = color,
    bannerUrl = bannerUrl?.let(::rootUrl),
    subscribers = subscribers,
    over18 = over18 == true,
    userIsSubscriber = userIsSubscriber ?: true,
    userHasFavorited = userHasFavorited == true,
    userIsModerator = userIsModerator == true,
    url = url,
)

fun MultiData.toCached(credentialId: String) = CachedMulti(
    credentialId = credentialId,
    path = path,
    name = name,
    displayName = displayName.ifBlank { name },
    iconUrl = iconUrl,
    keyColor = keyColor,
    over18 = over18 == true,
    subreddits = subreddits.joinToString(",") { it.name },
)
