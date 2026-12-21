package lo.cafe.winston.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import lo.cafe.winston.R
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.auth.Credential
import lo.cafe.winston.data.settings.OnboardingState
import lo.cafe.winston.ui.settings.MarkdownText
import lo.cafe.winston.ui.settings.credentials.CredentialDraftSaver
import lo.cafe.winston.ui.settings.credentials.GuideContainer
import lo.cafe.winston.ui.settings.credentials.GuideStep
import lo.cafe.winston.ui.settings.credentials.GuideStepContent
import lo.cafe.winston.ui.settings.credentials.RedditLoginHost
import lo.cafe.winston.ui.settings.credentials.WinstonBigButton
import lo.cafe.winston.ui.settings.credentials.rememberRedditLogin
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.LocalIsDark
import lo.cafe.winston.ui.theme.WColors
import java.util.UUID
import kotlin.random.Random

/*
 * Port of the iOS onboarding (`views/Onboarding`): welcome, API key intro, the create-an-app tutorial, the API key
 * fields, authorization and the ending. iOS shows it as a sheet; here it replaces the app until it's done.
 */

/** Keeps the onboarding up after the login saved the account, so its "It worked!" ending can show. */
private object OnboardingSession {
    val holding = MutableStateFlow(false)
}

/**
 * Port of `checkForOnboardingStatus`: "active" shows the onboarding, "dismissed" never does, and "unknown" (a fresh
 * install) shows it while there's no authorized account.
 */
@Composable
fun rememberNeedsOnboarding(): Boolean {
    val state = LocalAppSettings.current.general.onboardingState
    val credentials by appContainer.credentials.credentials.collectAsStateWithLifecycle()
    val holding by OnboardingSession.holding.collectAsStateWithLifecycle()
    return holding || when (state) {
        OnboardingState.Active -> true
        OnboardingState.Unknown -> credentials.none { it.isAuthorized }
        OnboardingState.Dismissed -> false
    }
}

private const val WELCOME = 0
private const val INTRO = 1
private const val FIRST_GUIDE_PAGE = 2
private val LAST_GUIDE_PAGE = FIRST_GUIDE_PAGE + GuideStep.entries.size - 1
private val ENDING = LAST_GUIDE_PAGE + 1

/** Marks the onboarding as done (iOS sets `onboardingState = .dismissed`) and lets the app show. */
private suspend fun finishOnboarding() {
    appContainer.settings.updateNow { it.copy(general = it.general.copy(onboardingState = OnboardingState.Dismissed)) }
    appContainer.settings.settings.first { it.general.onboardingState == OnboardingState.Dismissed }
    OnboardingSession.holding.value = false
}

@Composable
fun OnboardingScreen() {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var page by rememberSaveable { mutableIntStateOf(WELCOME) }
    var forward by remember { mutableStateOf(true) }
    var confirmClose by remember { mutableStateOf(false) }
    val draftId = rememberSaveable { UUID.randomUUID().toString() }
    var draft by rememberSaveable(stateSaver = CredentialDraftSaver) { mutableStateOf(Credential(id = draftId)) }

    fun go(to: Int) {
        focus.clearFocus()
        forward = to > page
        page = to.coerceIn(WELCOME, ENDING)
    }

    val login = rememberRedditLogin(
        beforeSave = { OnboardingSession.holding.value = true },
        onAuthorized = { updated ->
            draft = updated
            go(ENDING)
        },
    )
    RedditLoginHost(login)
    val finish: () -> Unit = { scope.launch { finishOnboarding() } }

    BackHandler(enabled = page != WELCOME) {
        when (page) {
            ENDING -> finish()
            else -> {
                login.dismissError()
                go(page - 1)
            }
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        OnboardingBackground()
        // System bars and cutouts only: the pages handle the keyboard themselves (imePadding).
        val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val direction = if (forward) 1 else -1
                (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it * direction } + fadeIn()) togetherWith
                    (slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it * direction } + fadeOut())
            },
            label = "onboarding",
        ) { current ->
            when (current) {
                WELCOME -> WelcomePage(onNext = { go(INTRO) })
                INTRO -> GuideContainer(insets, Modifier.padding(top = 40.dp)) { ApiIntroPage(onNext = { go(FIRST_GUIDE_PAGE) }) }
                ENDING -> GuideContainer(insets) { EndingPage(onFinish = finish) }
                else -> GuideContainer(insets, Modifier.padding(top = 40.dp)) {
                    GuideStepContent(
                        step = GuideStep.entries[current - FIRST_GUIDE_PAGE],
                        draft = draft,
                        onDraftChange = { draft = it },
                        login = login,
                        onBack = {
                            login.dismissError()
                            go(current - 1)
                        },
                        onNext = { go(current + 1) },
                        onSkipToAppId = { go(FIRST_GUIDE_PAGE + GuideStep.AppId.ordinal) },
                    )
                }
            }
        }
        if (page != ENDING) {
            FilledTonalIconButton(
                onClick = { confirmClose = true },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                    contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                ),
                modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(8.dp),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Close")
            }
        }
    }

    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text("Are you sure?") },
            text = { Text("Do you really wanna dismiss the onboarding? You can reopen it later.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClose = false
                    login.cancel()
                    finish()
                }) { Text("Yes", color = WColors.Red, fontWeight = FontWeight.Medium) }
            },
            dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("Cancel") } },
        )
    }
}

// region pages

/** Port of `OnboardingWelcome`: Winston pops in, says meow, then introduces himself. Tap to skip ahead. */
@Composable
private fun WelcomePage(onNext: () -> Unit) {
    var stage by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        val delays = longArrayOf(500, 850, 750, 1250, 1000, 1250)
        while (stage < delays.size) {
            delay(delays[stage])
            stage++
        }
    }
    val yellow = if (LocalIsDark.current) Color(0xFFFFD60A) else Color(0xFFFFCC00)
    val pop = scaleIn(spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.6f) + fadeIn()
    Column(
        Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { stage = 6 }
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AnimatedVisibility(stage >= 1, enter = pop) {
            Image(painterResource(R.drawable.winston_no_bg), contentDescription = "Winston", modifier = Modifier.height(128.dp).padding(bottom = 12.dp))
        }
        AnimatedContent(
            targetState = when {
                stage >= 3 -> 2
                stage >= 2 -> 1
                else -> 0
            },
            transitionSpec = { pop togetherWith (scaleOut(targetScale = 0.6f) + fadeOut()) },
            label = "greeting",
        ) { greeting ->
            when (greeting) {
                1 -> Text("Meow!", color = yellow, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                2 -> Text("I mean, hello!", color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
                else -> Box(Modifier.height(1.dp))
            }
        }
        AnimatedVisibility(stage >= 4, enter = pop) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f))) {
                        append("I'm ")
                    }
                    withStyle(SpanStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, color = yellow)) { append("Winston") }
                },
            )
        }
        AnimatedVisibility(stage >= 5, enter = fadeIn()) {
            Text(
                "I'm a beautiful beta client (made with A BUNCH of love) for Reddit where you can use your own API key.",
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 300.dp).padding(top = 12.dp),
            )
        }
        AnimatedVisibility(stage >= 6, enter = pop) {
            WinstonBigButton("👋 Hi, Winston!", onClick = onNext, modifier = Modifier.padding(top = 36.dp))
        }
    }
}

/** Port of `OnboardingAPIIntro`. */
@Composable
private fun ApiIntroPage(onNext: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("First, I need an API key", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(
                "To use Reddit, Winston uses a special key you can generate yourself in Reddit's site.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Feature(Icons.Filled.ArrowUpward, "Huge limit", "Reddit's API limit is 100 requests per minute, way more than you'll ever need.")
            Feature(Icons.Filled.AttachMoney, "No costs at all", "Even if you pass the limit, there will be no charges, you only get an error.")
            Feature(Icons.Filled.Route, "Easy to setup", "It's really easy to get set Winston up. We'll guide all the way!")
            Feature(Icons.Filled.VisibilityOff, "Safe and private", "The key is **only** stored on this device, encrypted. We can't read it.")
        }
        WinstonBigButton("Ok then, guide me", onClick = onNext, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, description: String) {
    val dark = LocalIsDark.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = if (dark) 0.2f else 0.05f))
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = WColors.Blue, modifier = Modifier.width(40.dp).height(32.dp))
        Column {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            MarkdownText(description, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f))
        }
    }
}

/** Port of `Onboarding7Ending`. */
@Composable
private fun EndingPage(onFinish: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(80.dp).clip(CircleShape).background(WColors.Green), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(44.dp))
        }
        Text("It worked!", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = WColors.Green)
        Text("Winston is ready to be used!", color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f), textAlign = TextAlign.Center)
        WinstonBigButton("Start using Winston!", onClick = onFinish, icon = Icons.Filled.Celebration, modifier = Modifier.fillMaxWidth())
    }
}

// endregion

// region background

private val GradientStops = listOf(
    0.0f to 0.0f, 0.081f to 0.004f, 0.155f to 0.014f, 0.225f to 0.03f, 0.29f to 0.051f, 0.353f to 0.075f,
    0.412f to 0.102f, 0.471f to 0.131f, 0.529f to 0.159f, 0.588f to 0.188f, 0.647f to 0.215f, 0.71f to 0.239f,
    0.775f to 0.26f, 0.845f to 0.276f, 0.919f to 0.286f, 1.0f to 0.29f,
)

private const val STARS = 7
private val StarsAreaHeight = 200.dp

/** The yellow glow and floating stars at the bottom of the iOS onboarding. */
@Composable
private fun OnboardingBackground() {
    val dark = LocalIsDark.current
    val base = if (dark) Color(0xFFFFB13D) else Color(0xFFFFCC02)
    val brush = remember(base) { Brush.verticalGradient(*GradientStops.map { (stop, alpha) -> stop to base.copy(alpha = alpha) }.toTypedArray()) }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .then(if (dark) Modifier.height(175.dp) else Modifier.fillMaxSize())
                .alpha(if (dark) 0.5f else 1f)
                .background(brush),
        )
        BoxWithConstraints(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(StarsAreaHeight)) {
            val width = maxWidth
            repeat(STARS) { index -> FloatingStar(index, width, dark) }
        }
    }
}

@Composable
private fun FloatingStar(index: Int, areaWidth: Dp, dark: Boolean) {
    val size = remember { Random.nextInt(10, 26).dp }
    val duration = remember { Random.nextInt(1250, 2001) }
    val bob = remember { Random.nextInt(8, 17) * if (Random.nextBoolean()) 1 else -1 }
    val restY = remember { Random.nextInt(50, (200 - size.value.toInt() - 30).coerceAtLeast(51)).dp }
    val jitter = remember { Random.nextInt(0, 25) * if (Random.nextBoolean()) 1 else -1 }
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(Random.nextLong(0, 750))
        rise.animateTo(1f, spring(dampingRatio = 1f, stiffness = Spring.StiffnessVeryLow))
    }
    val transition = rememberInfiniteTransition(label = "star")
    val bobbing by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(duration, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
    val rotation by transition.animateFloat(-20f, 20f, infiniteRepeatable(tween(duration * 2, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "spin")
    val glow = if (dark) Color(0xFFFFA262) else Color(0xFFA9A400)
    val x = (areaWidth - 48.dp) / (STARS - 1) * index + 24.dp + jitter.dp
    val y = lerp(StarsAreaHeight + 42.dp, restY, rise.value) + (bob * bobbing).dp
    Icon(
        Icons.Filled.Star,
        contentDescription = null,
        tint = if (dark) Color(0xFFF9EFBA) else Color(0xFF7B733C),
        modifier = Modifier
            .offset(x - size / 2, y - size / 2)
            .size(size)
            .drawBehind {
                drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.45f), Color.Transparent), center, this.size.minDimension), this.size.minDimension)
            }
            .rotate(rotation),
    )
}

// endregion
