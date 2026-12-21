package lo.cafe.winston.ui

import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.filterNotNull
import lo.cafe.winston.DeepLinks
import lo.cafe.winston.R
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.settings.AppSettings
import lo.cafe.winston.ui.account.AccountSwitcher
import lo.cafe.winston.ui.adaptive.LocalWindowState
import lo.cafe.winston.ui.adaptive.ProvideWindowState
import lo.cafe.winston.ui.adaptive.rememberDetailSideInsets
import lo.cafe.winston.ui.components.Avatar
import lo.cafe.winston.ui.media.MediaViewer
import lo.cafe.winston.ui.nav.AdaptiveNavHost
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.LocalNavigator
import lo.cafe.winston.ui.nav.Nav
import lo.cafe.winston.ui.nav.Navigator
import lo.cafe.winston.ui.nav.Tab
import lo.cafe.winston.ui.onboarding.OnboardingScreen
import lo.cafe.winston.ui.onboarding.rememberNeedsOnboarding
import lo.cafe.winston.ui.post.ComposerSheet
import lo.cafe.winston.ui.theme.WinstonAppTheme
import lo.cafe.winston.ui.theme.isDarkTheme

@Composable
fun WinstonApp(activity: FragmentActivity) {
    val settings by appContainer.settings.settings.collectAsStateWithLifecycle()
    WinstonAppTheme(settings) {
        val dark = isDarkTheme(settings)
        DisposableEffect(dark) {
            activity.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT) { dark },
                navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT) { dark },
            )
            onDispose {}
        }
        ProvideWindowState(activity) {
            val navigator: Navigator = viewModel { Navigator(createSavedStateHandle()) }
            val scope = rememberCoroutineScope()
            val appUi = remember { AppUi(scope) }
            CompositionLocalProvider(LocalNavigator provides navigator, LocalAppUi provides appUi) {
                AppLock(activity, settings) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        if (rememberNeedsOnboarding()) {
                            OnboardingScreen()
                        } else {
                            MainScaffold(navigator, settings)
                            GlobalOverlays(appUi)
                        }
                        // Beside the fold on an unfolded foldable, like the composer sheet.
                        val sideInsets = rememberDetailSideInsets(settings.adaptive)
                        Box(Modifier.fillMaxSize().padding(sideInsets ?: PaddingValues()), contentAlignment = Alignment.BottomCenter) {
                            SnackbarHost(
                                appUi.snackbar,
                                Modifier
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .padding(bottom = 72.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MainScaffold(navigator: Navigator, settings: AppSettings) {
    val window = LocalWindowState.current
    val context = LocalContext.current
    val appUi = LocalAppUi.current

    // Port of `preferenceDefaultFeed`: open a feed on top of the subreddit list at launch.
    var defaultFeedApplied by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!defaultFeedApplied) {
            defaultFeedApplied = true
            val pref = settings.behavior.preferenceDefaultFeed
            if (pref != "subList" && navigator.stack(Tab.Posts).size == 1) navigator.setStack(Tab.Posts, listOf(Dest.Feed(pref)))
        }
    }
    LaunchedEffect(Unit) {
        DeepLinks.pendingLink.filterNotNull().collect { url ->
            DeepLinks.pendingLink.value = null
            appUi.openUrl(context, url, Nav(navigator, navigator.top))
        }
    }
    LaunchedEffect(Unit) { appContainer.session.refreshAll() }

    val hostModifier = if (window.useNavRail) {
        Modifier.consumeWindowInsets(WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Start))
    } else {
        // The tab bar (60dp row + 0.5dp divider) sits below the host, so imePadding() inside screens must not count it.
        Modifier
            .consumeWindowInsets(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
            .consumeWindowInsets(PaddingValues(bottom = 60.5.dp))
    }

    Row(Modifier.fillMaxSize()) {
        if (window.useNavRail) {
            TabRail(navigator)
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            AdaptiveNavHost(
                navigator = navigator,
                adaptive = settings.adaptive,
                modifier = Modifier.weight(1f).fillMaxWidth().then(hostModifier),
                placeholder = { PanePlaceholder() },
                content = { entry -> DestContent(entry) },
            )
            if (!window.useNavRail) TabBar(navigator)
        }
    }
}

private data class TabItem(val tab: Tab, val label: String, val icon: ImageVector)

@Composable
private fun tabItems(settings: AppSettings): List<TabItem> {
    val me by appContainer.session.me.collectAsStateWithLifecycle()
    val meLabel = if (settings.appearance.showUsernameInTabBar) me?.name ?: "Me" else "Me"
    return listOf(
        TabItem(Tab.Posts, "Posts", Icons.Filled.ViewAgenda),
        TabItem(Tab.Inbox, "Inbox", Icons.Filled.Notifications),
        TabItem(Tab.Me, meLabel, Icons.Filled.AccountCircle),
        TabItem(Tab.Search, "Search", Icons.Filled.Search),
        TabItem(Tab.Settings, "Settings", Icons.Filled.Settings),
    )
}

@Composable
private fun TabBar(navigator: Navigator) {
    val settings = lo.cafe.winston.ui.theme.LocalAppSettings.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.5.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(60.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabItems(settings).forEach { item ->
                    TabButton(item, navigator, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TabRail(navigator: Navigator) {
    val settings = lo.cafe.winston.ui.theme.LocalAppSettings.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            Modifier
                .fillMaxHeight()
                .width(84.dp)
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.displayCutout).only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            Image(
                painterResource(R.drawable.winston_no_bg),
                contentDescription = null,
                modifier = Modifier.size(40.dp).alpha(0.9f),
            )
            Spacer(Modifier.weight(1f))
            tabItems(settings).forEach { item -> TabButton(item, navigator, Modifier.height(64.dp)) }
            Spacer(Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabButton(item: TabItem, navigator: Navigator, modifier: Modifier) {
    val appUi = LocalAppUi.current
    val selected = navigator.tab == item.tab
    val me by appContainer.session.me.collectAsStateWithLifecycle()
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = androidx.compose.material3.ripple(bounded = false, radius = 36.dp),
                onClick = { navigator.selectTab(item.tab) },
                onLongClick = if (item.tab == Tab.Me) ({ appUi.accountSwitcher = true }) else null,
                onLongClickLabel = if (item.tab == Tab.Me) "Switch account" else null,
            )
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .clip(CircleShape)
                .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                .padding(horizontal = 16.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            val unread = me?.inboxCount ?: 0
            if (item.tab == Tab.Inbox && unread > 0) {
                BadgedBox(badge = { Badge { Text(if (unread > 99) "99+" else unread.toString()) } }) {
                    Icon(item.icon, contentDescription = item.label, tint = color)
                }
            } else if (item.tab == Tab.Me && me?.avatarUrl != null) {
                Avatar(url = me?.avatarUrl, name = me?.name.orEmpty(), size = 24.dp)
            } else {
                Icon(item.icon, contentDescription = item.label, tint = color)
            }
        }
        Text(
            item.label,
            color = color,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Shown in the detail pane when nothing is open there (port of the iPad split-view placeholder). */
@Composable
fun PanePlaceholder() {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
    ) {
        Image(painterResource(R.drawable.winston_eyes), contentDescription = null, modifier = Modifier.width(200.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Meow, I mean...", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.alpha(0.38f))
            Text("Where are the subs?", modifier = Modifier.alpha(0.35f))
        }
    }
}

@Composable
private fun GlobalOverlays(appUi: AppUi) {
    appUi.composer?.let { request ->
        ComposerSheet(request = request, onDismiss = { appUi.composer = null })
    }
    if (appUi.accountSwitcher) {
        AccountSwitcher(onDismiss = { appUi.accountSwitcher = false })
    }
    AnimatedContent(
        targetState = appUi.media,
        contentKey = { it != null },
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "media",
    ) { request ->
        if (request != null) MediaViewer(request = request, onDismiss = { appUi.media = null })
    }
}

/**
 * Port of the iOS biometric lock (`useAuth`): the app is blurred whenever it leaves the foreground and unlocks with
 * the device's biometrics or screen lock.
 */
@Composable
private fun AppLock(activity: FragmentActivity, settings: AppSettings, content: @Composable () -> Unit) {
    val enabled = settings.general.useAuth
    var locked by rememberSaveable { mutableStateOf(enabled) }
    val lifecycleOwner = LocalLifecycleOwner.current

    fun authenticate() {
        val authenticators = if (Build.VERSION.SDK_INT >= 30) {
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        }
        val canAuth = BiometricManager.from(activity).canAuthenticate(authenticators)
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            locked = false
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    locked = false
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Winston")
            .setAllowedAuthenticators(authenticators)
            .apply { if (Build.VERSION.SDK_INT < 30) setNegativeButtonText("Cancel") }
            .build()
        prompt.authenticate(info)
    }

    DisposableEffect(lifecycleOwner, enabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (!enabled) return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_STOP -> locked = true
                Lifecycle.Event.ON_RESUME -> if (locked) authenticate()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(enabled) { if (!enabled) locked = false }

    val isLocked = enabled && locked
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (isLocked && Build.VERSION.SDK_INT >= 31) Modifier.blur(50.dp) else Modifier),
        ) { content() }
        if (isLocked) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = if (Build.VERSION.SDK_INT >= 31) 0.35f else 1f))
                    .combinedClickable(onClick = {}),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                Button(onClick = { authenticate() }) { Text("Unlock Winston") }
            }
        }
    }
}
