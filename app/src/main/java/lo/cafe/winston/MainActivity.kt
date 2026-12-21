package lo.cafe.winston

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import lo.cafe.winston.data.auth.Credential
import lo.cafe.winston.data.net.RedditEndpoints
import lo.cafe.winston.ui.WinstonApp

/**
 * Single activity. It is a FragmentActivity because BiometricPrompt (the app lock) needs one. Fold/unfold and
 * rotation are handled without recreation (see the manifest's configChanges).
 */
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (BuildConfig.DEBUG) intent?.getStringExtra(MOCK_SERVER_EXTRA)?.let {
            setMockServer(this, it, addAccount = intent.getBooleanExtra(MOCK_ACCOUNT_EXTRA, false))
        }
        if (savedInstanceState == null) handleIntent(intent)
        setContent { WinstonApp(this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val url = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let(DeepLinks::firstUrl)
            else -> null
        } ?: return
        DeepLinks.handle(url)
    }
}

/**
 * Debug builds can talk to a local mock of Reddit's API instead of reddit.com, remembered across launches:
 * `adb shell am start -n lo.cafe.winston.debug/lo.cafe.winston.MainActivity --es mockServer http://127.0.0.1:8765`
 * (`--es mockServer off` switches back). Add `--ez mockAccount true` to skip onboarding with a ready-made account;
 * without it, sign in through the normal flow with any app id (the mock approves every request).
 * Force-stop the app first when switching with an account already signed in.
 */
private const val MOCK_SERVER_EXTRA = "mockServer"
private const val MOCK_ACCOUNT_EXTRA = "mockAccount"
private const val DEBUG_PREFS = "debug"

private fun setMockServer(context: Context, value: String, addAccount: Boolean) {
    val server = value.trim().trimEnd('/').takeUnless { it.isEmpty() || it == "off" }
    context.getSharedPreferences(DEBUG_PREFS, Context.MODE_PRIVATE).edit().putString(MOCK_SERVER_EXTRA, server).apply()
    RedditEndpoints.mockServer = server
    if (server != null && addAccount) {
        val credentials = appContainer.credentials
        val mock = credentials.credentials.value.firstOrNull { it.apiAppId == "mock" }
            ?: Credential(apiAppId = "mock", apiAppSecret = "mock", refreshToken = "mock", userName = "mock_user").also(credentials::save)
        credentials.select(mock.id)
    }
}

/** Applies the remembered mock server before anything talks to the network. Called by the application in debug builds. */
fun restoreMockServer(context: Context) {
    RedditEndpoints.mockServer = context.getSharedPreferences(DEBUG_PREFS, Context.MODE_PRIVATE).getString(MOCK_SERVER_EXTRA, null)
}

/** Links handed to the app from outside (VIEW/SEND intents), consumed by the UI once it is ready. */
object DeepLinks {
    /** A Reddit (or winstonapp://) link to open in-app. */
    val pendingLink = MutableStateFlow<String?>(null)

    /** An OAuth redirect delivered through the browser instead of the in-app login web view. */
    val authRedirect = MutableStateFlow<String?>(null)

    fun handle(url: String) {
        val lower = url.lowercase()
        val isAuth = lower.startsWith(Credential.DEFAULT_REDIRECT_URI) ||
            lower.startsWith(Credential.LEGACY_IOS_REDIRECT_URI) ||
            (lower.startsWith("winstonapp://") && "code=" in lower && "state=" in lower)
        if (isAuth) authRedirect.value = url else pendingLink.value = url
    }

    fun firstUrl(text: String): String? = Regex("""https?://\S+""").find(text)?.value?.trimEnd('.', ',', ')', ']')
}
