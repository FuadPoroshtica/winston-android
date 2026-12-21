package lo.cafe.winston.data.net

import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import lo.cafe.winston.data.auth.AccessToken
import lo.cafe.winston.data.auth.Credential
import lo.cafe.winston.data.auth.CredentialsRepository
import lo.cafe.winston.data.model.TokenResponse
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class RedditApiException(val code: Int, message: String) : IOException(message)
class NotAuthenticatedException : IOException("No authorized Reddit account is selected")

suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            cont.resume(response)
        }
    })
    cont.invokeOnCancellation { runCatching { cancel() } }
}

object RedditEndpoints {
    /**
     * Debug builds only (see MainActivity): base URL of a local mock of Reddit's API. When set, sign-in, token and API
     * requests all go there. Reddit blocks anonymous clients, so this is how the app is exercised without an API app.
     */
    @Volatile
    var mockServer: String? = null

    val OAUTH: String get() = mockServer ?: "https://oauth.reddit.com"
    val WWW: String get() = mockServer ?: "https://www.reddit.com"
    const val SCOPES = "identity,edit,flair,history,modconfig,modflair,modlog,modposts,modwiki,mysubreddits," +
        "privatemessages,read,report,save,submit,subscribe,vote,wikiedit,wikiread"
}

/**
 * OAuth helpers and access-token lifecycle. Port of `RedditAPI.fetchRequestHeaders`,
 * `RedditCredential.getUpToDateToken` and `injectFirstAccessTokenInto`.
 */
class AuthManager(
    private val http: OkHttpClient,
    private val json: Json,
    private val credentials: CredentialsRepository,
    private val userAgent: () -> String,
) {
    private val mutex = Mutex()

    /** Pending OAuth `state` values, so a redirect is only accepted for a flow we started. */
    private val pendingStates = mutableMapOf<String, String>()

    fun authorizationUrl(credential: Credential): String {
        val state = UUID.randomUUID().toString()
        synchronized(pendingStates) { pendingStates[state] = credential.id }
        return Uri.parse("${RedditEndpoints.WWW}/api/v1/authorize.compact").buildUpon()
            .appendQueryParameter("client_id", credential.apiAppId.trim())
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("state", state)
            .appendQueryParameter("redirect_uri", credential.redirectUri.trim())
            .appendQueryParameter("duration", "permanent")
            .appendQueryParameter("scope", RedditEndpoints.SCOPES)
            .build().toString()
    }

    /** Returns true if [url] is the OAuth redirect for [redirectUri]. */
    fun isRedirect(url: String, redirectUri: String): Boolean {
        val target = redirectUri.trim().trimEnd('/')
        val normalized = url.substringBefore('?').substringBefore('#').trimEnd('/')
        if (normalized.equals(target, ignoreCase = true)) return true
        // Treat the legacy iOS https redirect and the winstonapp:// scheme as equivalent, like iOS did.
        val aliases = setOf(Credential.DEFAULT_REDIRECT_URI, Credential.LEGACY_IOS_REDIRECT_URI)
        return target in aliases && aliases.any { normalized.equals(it, ignoreCase = true) }
    }

    sealed interface RedirectResult {
        data class Code(val credentialId: String, val code: String) : RedirectResult
        data class Error(val message: String) : RedirectResult
    }

    fun parseRedirect(url: String): RedirectResult {
        val uri = Uri.parse(url)
        val error = uri.getQueryParameter("error")
        if (error != null) {
            return RedirectResult.Error(if (error == "access_denied") "Access was denied on Reddit." else "Reddit returned: $error")
        }
        val state = uri.getQueryParameter("state") ?: return RedirectResult.Error("Missing state in redirect.")
        val code = uri.getQueryParameter("code")?.removeSuffix("#_") ?: return RedirectResult.Error("Missing code in redirect.")
        val credentialId = synchronized(pendingStates) { pendingStates.remove(state) }
            ?: return RedirectResult.Error("This sign-in link has expired. Please try again.")
        return RedirectResult.Code(credentialId, code)
    }

    /** Exchanges an authorization code for tokens and returns the updated credential (not yet saved). */
    suspend fun exchangeCode(credential: Credential, code: String): Credential {
        val body = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", credential.redirectUri.trim())
            .build()
        val token = tokenRequest(credential, body)
        val refresh = token.refreshToken ?: throw IOException("Reddit did not return a refresh token")
        return credential.copy(
            refreshToken = refresh,
            accessToken = AccessToken(token.accessToken, token.expiresIn, System.currentTimeMillis()),
        )
    }

    private suspend fun tokenRequest(credential: Credential, body: RequestBody): TokenResponse = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${RedditEndpoints.WWW}/api/v1/access_token")
            .header("Authorization", Credentials.basic(credential.apiAppId.trim(), credential.apiAppSecret.trim()))
            .header("User-Agent", userAgent())
            .post(body)
            .build()
        http.newCall(request).await().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw RedditApiException(response.code, "Token request failed (${response.code}): $text")
            val parsed = json.decodeFromString(TokenResponse.serializer(), text)
            if (parsed.error != null || parsed.accessToken.isEmpty()) {
                throw RedditApiException(400, "Token request failed: ${parsed.error ?: "empty token"}")
            }
            parsed
        }
    }

    /**
     * Returns a valid access token, refreshing it when it is about to expire.
     * A 400/401 on refresh means the grant was revoked: the identity is cleared, like iOS does.
     */
    suspend fun accessToken(credentialId: String, force: Boolean = false, persist: Boolean = true, fallback: Credential? = null): String? =
        mutex.withLock {
            val credential = credentials.get(credentialId) ?: fallback ?: return@withLock null
            val refresh = credential.refreshToken ?: return@withLock null
            if (credential.apiAppId.isBlank()) return@withLock null
            val current = credential.accessToken
            if (!force && current != null && current.isFresh()) return@withLock current.token

            val body = FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("refresh_token", refresh)
                .build()
            try {
                val token = tokenRequest(credential, body)
                val fresh = AccessToken(token.accessToken, token.expiresIn, System.currentTimeMillis())
                if (persist && credentials.get(credentialId) != null) {
                    credentials.update(credentialId) { it.copy(accessToken = fresh) }
                }
                fresh.token
            } catch (e: RedditApiException) {
                Log.w("AuthManager", "Token refresh failed", e)
                if (e.code == 400 || e.code == 401) {
                    credentials.update(credentialId) { it.clearIdentity() }
                }
                null
            } catch (e: IOException) {
                Log.w("AuthManager", "Token refresh failed", e)
                null
            }
        }
}

/**
 * Thin HTTP layer for Reddit's API: auth headers, `raw_json=1`, retries with token renewal.
 * Port of `RedditAPI.doRequest` / `_doRequest`.
 */
class RedditHttp(
    private val http: OkHttpClient,
    val json: Json,
    private val auth: AuthManager,
    private val credentials: CredentialsRepository,
    private val userAgent: () -> String,
) {
    enum class Method { GET, POST, PUT, DELETE }

    suspend fun <T> get(
        path: String,
        query: Map<String, String?> = emptyMap(),
        deserializer: DeserializationStrategy<T>,
        credential: Credential? = null,
        authenticated: Boolean = true,
    ): T = withContext(Dispatchers.IO) { json.decodeFromString(deserializer, execute(Method.GET, path, query, null, credential, authenticated)) }

    suspend fun getRaw(path: String, query: Map<String, String?> = emptyMap(), authenticated: Boolean = true): String =
        execute(Method.GET, path, query, null, null, authenticated)

    suspend fun post(path: String, form: Map<String, String?> = emptyMap(), query: Map<String, String?> = emptyMap()): String =
        execute(Method.POST, path, query, form, null, true)

    suspend fun <T> post(path: String, form: Map<String, String?>, deserializer: DeserializationStrategy<T>): T =
        withContext(Dispatchers.IO) { json.decodeFromString(deserializer, execute(Method.POST, path, emptyMap(), form, null, true)) }

    suspend fun put(path: String, form: Map<String, String?>): String = execute(Method.PUT, path, emptyMap(), form, null, true)

    suspend fun delete(path: String): String = execute(Method.DELETE, path, emptyMap(), null, null, true)

    /** Runs the request off the main thread: OkHttp reads response bodies lazily, so the read must stay on IO too. */
    private suspend fun execute(
        method: Method,
        path: String,
        query: Map<String, String?>,
        form: Map<String, String?>?,
        altCredential: Credential?,
        authenticated: Boolean,
    ): String = withContext(Dispatchers.IO) { executeOnIo(method, path, query, form, altCredential, authenticated) }

    private suspend fun executeOnIo(
        method: Method,
        path: String,
        query: Map<String, String?>,
        form: Map<String, String?>?,
        altCredential: Credential?,
        authenticated: Boolean,
    ): String {
        val base = if (path.startsWith("http")) path else (if (authenticated) RedditEndpoints.OAUTH else RedditEndpoints.WWW) + path
        val url = base.toHttpUrl().newBuilder().apply {
            query.forEach { (k, v) -> if (v != null) addQueryParameter(k, v) }
            addQueryParameter("raw_json", "1")
        }.build()

        var attempt = 0
        var forceRefresh = false
        while (true) {
            val builder = Request.Builder().url(url).header("User-Agent", userAgent())
            if (authenticated) {
                val credential = altCredential ?: credentials.selected.value ?: throw NotAuthenticatedException()
                val token = auth.accessToken(credential.id, force = forceRefresh, persist = altCredential == null || credentials.get(credential.id) != null, fallback = credential)
                    ?: throw NotAuthenticatedException()
                builder.header("Authorization", "Bearer $token")
            }
            val body = form?.let { fields ->
                FormBody.Builder().apply { fields.forEach { (k, v) -> if (v != null) add(k, v) } }.build()
            }
            when (method) {
                Method.GET -> builder.get()
                Method.POST -> builder.post(body ?: FormBody.Builder().build())
                Method.PUT -> builder.put(body ?: FormBody.Builder().build())
                Method.DELETE -> builder.delete(body)
            }
            try {
                http.newCall(builder.build()).await().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (response.isSuccessful) return text
                    val retryable = response.code == 401 || response.code == 429 || response.code >= 500
                    if (!retryable || attempt >= 2) throw RedditApiException(response.code, "HTTP ${response.code} for ${url.encodedPath}")
                    if (response.code == 401 && authenticated) forceRefresh = true
                    if (response.code == 429) delay(1500L * (attempt + 1)) else delay(400L * (attempt + 1))
                }
            } catch (e: RedditApiException) {
                throw e
            } catch (e: IOException) {
                if (attempt >= 2) throw e
                delay(500L * (attempt + 1))
            }
            attempt++
        }
    }
}
