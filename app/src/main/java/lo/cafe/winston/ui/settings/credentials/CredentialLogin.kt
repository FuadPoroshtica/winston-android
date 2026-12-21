package lo.cafe.winston.ui.settings.credentials

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import lo.cafe.winston.DeepLinks
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.auth.Credential
import lo.cafe.winston.data.net.AuthManager
import lo.cafe.winston.data.net.RedditApiException
import lo.cafe.winston.data.settings.OnboardingState
import lo.cafe.winston.ui.theme.WColors
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/*
 * Reddit sign-in. Winston authorizes the user's own API app with OAuth: either inside an in-app WebView (the redirect
 * is intercepted, so any redirect uri works, including the dead iOS one) or in a browser tab, which comes back
 * through the winstonapp://auth-success deep link (needed for Google/Apple sign-in, which refuse WebViews).
 */

sealed interface LoginPhase {
    data object Idle : LoginPhase
    data object InApp : LoginPhase
    data object WaitingForBrowser : LoginPhase
    data object Exchanging : LoginPhase
    data class Success(val credential: Credential) : LoginPhase
    data class Failed(val message: String) : LoginPhase
}

@Stable
class RedditLogin internal constructor(private val scope: CoroutineScope) {
    var phase: LoginPhase by mutableStateOf(LoginPhase.Idle)
        private set

    /** The credential being authorized (its unsaved app values included). */
    internal var credential: Credential? by mutableStateOf(null)
        private set
    internal var authUrl: String? by mutableStateOf(null)
        private set

    private var handled = false
    internal var beforeSave: () -> Unit = {}
    internal var onAuthorized: (Credential) -> Unit = {}

    val isWorking: Boolean get() = phase == LoginPhase.Exchanging || phase == LoginPhase.WaitingForBrowser
    val error: String? get() = (phase as? LoginPhase.Failed)?.message

    /** Opens Reddit's authorization page in the in-app login window. */
    fun loginInApp(credential: Credential) {
        problemWith(credential)?.let { phase = LoginPhase.Failed(it); return }
        start(credential)
        phase = LoginPhase.InApp
    }

    /** Opens Reddit's authorization page in a browser tab; the result comes back as a deep link. */
    fun loginWithBrowser(context: Context, credential: Credential) {
        (problemWith(credential) ?: browserProblem(credential))?.let { phase = LoginPhase.Failed(it); return }
        val url = start(credential)
        phase = LoginPhase.WaitingForBrowser
        if (!openInBrowserTab(context, url)) phase = LoginPhase.Failed("No browser app was found to log in with.")
    }

    fun cancel() {
        if (phase == LoginPhase.InApp || phase == LoginPhase.WaitingForBrowser) phase = LoginPhase.Idle
    }

    fun dismissError() {
        if (phase is LoginPhase.Failed) phase = LoginPhase.Idle
    }

    private fun start(credential: Credential): String {
        this.credential = credential
        handled = false
        return appContainer.auth.authorizationUrl(credential).also { authUrl = it }
    }

    internal fun handleRedirect(url: String) {
        if (handled) return
        val pending = credential ?: return
        when (val result = appContainer.auth.parseRedirect(url)) {
            is AuthManager.RedirectResult.Error -> {
                handled = true
                phase = LoginPhase.Failed(result.message)
            }
            is AuthManager.RedirectResult.Code -> {
                // A redirect left over from an older attempt: ignore it and keep waiting for ours.
                if (result.credentialId != pending.id) return
                handled = true
                phase = LoginPhase.Exchanging
                scope.launch {
                    phase = try {
                        val updated = appContainer.auth.exchangeCode(pending, result.code)
                        beforeSave()
                        persist(updated)
                        onAuthorized(updated)
                        LoginPhase.Success(updated)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        LoginPhase.Failed(friendlyLoginError(e))
                    }
                }
            }
        }
    }

    /** Saves the authorized credential, makes it the active account and loads it. */
    private suspend fun persist(updated: Credential) {
        withContext(Dispatchers.IO) {
            appContainer.credentials.save(updated)
            appContainer.credentials.select(updated.id)
        }
        // Like iOS `saveCred`: once there is an account, the onboarding is done.
        appContainer.settings.update { s ->
            if (s.general.onboardingState == OnboardingState.Dismissed) s
            else s.copy(general = s.general.copy(onboardingState = OnboardingState.Dismissed))
        }
        appContainer.session.refreshAll()
    }

    private fun problemWith(credential: Credential): String? = when {
        credential.apiAppId.isBlank() -> "Enter your app's ID first."
        credential.redirectUri.isBlank() -> "Enter a redirect uri first."
        credential.status == Credential.Status.Invalid -> "The App ID or the secret don't look right. Check them and try again."
        else -> null
    }

    private fun browserProblem(credential: Credential): String? =
        if (credential.redirectUri.trim().startsWith("winstonapp://", ignoreCase = true)) null
        else "Logging in with the browser needs the redirect uri ${Credential.DEFAULT_REDIRECT_URI}, both here and in your Reddit app."
}

fun friendlyLoginError(e: Throwable): String = when (e) {
    is RedditApiException -> when (e.code) {
        401, 403 -> "Reddit rejected the App ID or the secret. Check them and try again."
        400 -> "Reddit didn't accept the login. Check that the redirect uri of your Reddit app is exactly the one set in Winston, then try again."
        429 -> "Reddit is limiting requests right now. Wait a moment and try again."
        else -> "Reddit returned an error (${e.code}). Please try again."
    }
    is UnknownHostException, is ConnectException, is SocketTimeoutException -> "Couldn't reach Reddit. Check your connection and try again."
    is IOException -> e.message ?: "Couldn't reach Reddit. Check your connection and try again."
    else -> e.message ?: "Something went wrong."
}

/**
 * Creates a login controller. [beforeSave] runs right before the authorized credential is stored, [onAuthorized]
 * after. Place [RedditLoginHost] in the composition to show the login window and receive browser redirects.
 */
@Composable
fun rememberRedditLogin(beforeSave: () -> Unit = {}, onAuthorized: (Credential) -> Unit = {}): RedditLogin {
    val scope = rememberCoroutineScope()
    val login = remember { RedditLogin(scope) }
    val latestBefore by rememberUpdatedState(beforeSave)
    val latestAuthorized by rememberUpdatedState(onAuthorized)
    login.beforeSave = { latestBefore() }
    login.onAuthorized = { latestAuthorized(it) }
    return login
}

@Composable
fun RedditLoginHost(login: RedditLogin) {
    LaunchedEffect(login) {
        DeepLinks.authRedirect.filterNotNull().collect { url ->
            if (login.phase == LoginPhase.WaitingForBrowser) {
                DeepLinks.authRedirect.value = null
                login.handleRedirect(url)
            }
        }
    }
    val credential = login.credential
    val url = login.authUrl
    if (login.phase == LoginPhase.InApp && credential != null && url != null) {
        RedditLoginDialog(credential, url, onRedirect = login::handleRedirect, onClose = login::cancel)
    }
}

/**
 * The login buttons and their states (port of the "Authorize" button of `EditCredWhatToDoBanner`):
 * in-app login, browser login, waiting, logging in and errors.
 */
@Composable
fun LoginActions(
    login: RedditLogin,
    credential: Credential,
    modifier: Modifier = Modifier,
    primaryLabel: String = "Log in",
) {
    val context = LocalContext.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        when (val phase = login.phase) {
            LoginPhase.Exchanging -> ProgressLine("Logging in…")
            is LoginPhase.Success -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 12.dp)) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = WColors.Green)
                Text("Logged in as ${phase.credential.userName?.let { "u/$it" } ?: "your account"}", fontWeight = FontWeight.Medium)
            }
            LoginPhase.WaitingForBrowser -> {
                ProgressLine("Waiting for Reddit in your browser…")
                Text(
                    "If it's taking too long, tap cancel and try again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                TextButton(onClick = login::cancel) { Text("Cancel") }
            }
            else -> {
                WinstonBigButton(primaryLabel, onClick = { login.loginInApp(credential) }, icon = Icons.AutoMirrored.Filled.Login, modifier = Modifier.fillMaxWidth())
                WinstonBigButton(
                    "Log in with browser",
                    onClick = { login.loginWithBrowser(context, credential) },
                    icon = Icons.Filled.OpenInBrowser,
                    soft = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Use the browser if you sign in to Reddit with Google or Apple.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (phase is LoginPhase.Failed) LoginError(phase.message)
            }
        }
    }
}

@Composable
private fun ProgressLine(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 12.dp)) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
        Text(text, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun LoginError(message: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = WColors.Red, modifier = Modifier.size(20.dp))
        Text(message, color = WColors.Red, style = MaterialTheme.typography.bodyMedium)
    }
}

private class WebViewHolder {
    var webView: WebView? = null
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun RedditLoginDialog(credential: Credential, url: String, onRedirect: (String) -> Unit, onClose: () -> Unit) {
    val holder = remember { WebViewHolder() }
    val progress = remember { mutableIntStateOf(0) }
    val latestRedirect by rememberUpdatedState(onRedirect)
    val auth = appContainer.auth

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false),
    ) {
        BackHandler {
            val webView = holder.webView
            if (webView != null && webView.canGoBack()) webView.goBack() else onClose()
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            // Insets are zero while the dialog window fits the system bars, and real when it's edge-to-edge
            // (Android 15+), so the default insets work in both cases.
            Column(Modifier.fillMaxSize().imePadding()) {
                TopAppBar(
                    title = { Text("Log in to Reddit", fontWeight = FontWeight.SemiBold) },
                    navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Cancel") } },
                    actions = {
                        IconButton(onClick = { clearRedditWebSession { holder.webView?.loadUrl(url) } }) {
                            Icon(Icons.Filled.SwitchAccount, contentDescription = "Use another Reddit account")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
                val value = progress.intValue
                if (value in 1..99) {
                    LinearProgressIndicator(progress = { value / 100f }, modifier = Modifier.fillMaxWidth())
                }
                AndroidView(
                    factory = { context ->
                        WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.setSupportMultipleWindows(false)
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView, newProgress: Int) {
                                    progress.intValue = newProgress
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                private fun intercept(target: String?): Boolean {
                                    if (target == null || !auth.isRedirect(target, credential.redirectUri)) return false
                                    latestRedirect(target)
                                    return true
                                }

                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    if (intercept(request.url.toString())) return true
                                    // Never leave the login window for other apps (intent://, market://…).
                                    val scheme = request.url.scheme?.lowercase()
                                    return scheme != "http" && scheme != "https"
                                }

                                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                    if (intercept(url)) view.stopLoading() else super.onPageStarted(view, url, favicon)
                                }

                                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                    // The legacy iOS redirect host no longer resolves: the URL is all we need.
                                    if (request.isForMainFrame && intercept(request.url.toString())) return
                                    super.onReceivedError(view, request, error)
                                }
                            }
                            loadUrl(url)
                            holder.webView = this
                        }
                    },
                    onRelease = { webView ->
                        holder.webView = null
                        webView.stopLoading()
                        webView.destroy()
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                Text(
                    "Redirect uri: ${credential.redirectUri}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** Signs the in-app login window out of Reddit, so another account can log in. */
fun clearRedditWebSession(onDone: () -> Unit = {}) {
    runCatching { WebStorage.getInstance().deleteAllData() }
    val cookies = runCatching { CookieManager.getInstance() }.getOrNull()
    if (cookies == null) {
        onDone()
        return
    }
    cookies.removeAllCookies { onDone() }
    cookies.flush()
}

/**
 * Opens [url] in a browser tab. The browser package is set explicitly so Reddit URLs never bounce back into Winston
 * when it handles reddit.com links.
 */
fun openInBrowserTab(context: Context, url: String): Boolean {
    val uri = url.toUri()
    val newTask = context !is Activity
    val browser = runCatching { CustomTabsClient.getPackageName(context, null) }.getOrNull()
    if (browser != null) {
        val tab = CustomTabsIntent.Builder().setShowTitle(true).build()
        tab.intent.setPackage(browser)
        if (newTask) tab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            tab.launchUrl(context, uri)
            return true
        } catch (_: ActivityNotFoundException) {
            // Fall through to a plain browser intent.
        }
    }
    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        selector = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
        if (newTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
