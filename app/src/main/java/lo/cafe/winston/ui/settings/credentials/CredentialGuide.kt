package lo.cafe.winston.ui.settings.credentials

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lo.cafe.winston.R
import lo.cafe.winston.data.auth.Credential
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.LocalBackEntry
import lo.cafe.winston.ui.nav.LocalNavigator
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.settings.MarkdownText
import lo.cafe.winston.ui.settings.SettingsPanels
import lo.cafe.winston.ui.settings.readClipboard
import lo.cafe.winston.ui.theme.WColors
import java.util.UUID

/**
 * The step-by-step tutorial for creating a Reddit API app and authorizing it (port of the iOS onboarding steps
 * 1–6). Used by the onboarding and by "Guided mode" in Settings. iOS's newer assistant relies on its Safari
 * extension, which Android doesn't have, so this classic tutorial is the guided mode here.
 */
enum class GuideStep { OpenSettings, CreateApp, FillForm, AppId, Secret, Authorize }

/**
 * One tutorial step. [draft] holds the App ID and secret typed so far; [onManual] (Settings only) jumps to the
 * advanced editor.
 */
@Composable
fun GuideStepContent(
    step: GuideStep,
    draft: Credential,
    onDraftChange: (Credential) -> Unit,
    login: RedditLogin,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSkipToAppId: () -> Unit,
    onManual: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        StepBadge(step.ordinal + 1)
        when (step) {
            GuideStep.OpenSettings -> OpenSettingsStep(onNext, onSkipToAppId)
            GuideStep.CreateApp -> CreateAppStep(onBack, onNext)
            GuideStep.FillForm -> FillFormStep(draft, onBack, onNext)
            GuideStep.AppId -> AppIdStep(draft, onDraftChange, onBack, onNext)
            GuideStep.Secret -> SecretStep(draft, onDraftChange, onBack, onNext)
            GuideStep.Authorize -> AuthorizeStep(draft, login, onBack, onManual)
        }
    }
}

@Composable
private fun StepText(text: String) {
    MarkdownText(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 340.dp))
}

@Composable
private fun OpenSettingsStep(onNext: () -> Unit, onSkipToAppId: () -> Unit) {
    val context = LocalContext.current
    StepText("Open Reddit API settings in your browser by clicking the button below (log in there if Reddit asks you to), then switch back to Winston.")
    WinstonBigButton(
        "Open Reddit API settings",
        onClick = {
            onNext()
            openInBrowserTab(context, REDDIT_APPS_URL)
        },
        icon = Icons.Filled.OpenInBrowser,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    )
    TextButton(onClick = onSkipToAppId) { Text("I already have an app") }
}

@Composable
private fun CreateAppStep(onBack: () -> Unit, onNext: () -> Unit) {
    StepText("Go back to your browser and create a new \"app\" (it's a name for a kind of API key) by clicking the button on the site that looks just like this one:")
    TutorialImage(R.drawable.tutorial_create_app, "The \"create another app\" button", maxWidth = 300.dp)
    StepText("Then, come back here!")
    StepButtons(onBack, onNext)
}

@Composable
private fun FillFormStep(draft: Credential, onBack: () -> Unit, onNext: () -> Unit) {
    StepText("Go back to your browser and fill the form like below:")
    TutorialImage(R.drawable.tutorial_filled_form, "The app form filled in")
    StepText("Pick **web app** or **installed app**, both work (installed apps just don't have a secret).")
    TutorialImage(R.drawable.tutorial_web_app, "The app type options", maxWidth = 130.dp)
    StepText("For the **redirect uri**, use the one below instead of the one in the picture. Here are the values if you wanna quick copy them:")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CopyValueRow("https://lo.cafe", label = "about url")
        CopyValueRow(draft.redirectUri.ifBlank { Credential.DEFAULT_REDIRECT_URI }, label = "redirect uri")
    }
    StepText("Then click the \"create app\" button:")
    TutorialImage(R.drawable.tutorial_save_app, "The \"create app\" button", maxWidth = 100.dp)
    StepButtons(onBack, onNext)
}

@Composable
private fun AppIdStep(draft: Credential, onDraftChange: (Credential) -> Unit, onBack: () -> Unit, onNext: () -> Unit) {
    StepText("Go back to your browser and copy your new \"app\"'s ID that's probably somewhere like this:")
    TutorialImage(R.drawable.tutorial_app_id, "Where the app ID is")
    StepText("Now paste it here:")
    PasteField(
        value = draft.apiAppId,
        placeholder = "Paste here the app ID",
        onValueChange = { onDraftChange(draft.withApp(it.noSpaces(), draft.apiAppSecret)) },
        onDone = { if (draft.apiAppId.isNotBlank()) onNext() },
    )
    StepButtons(onBack, onNext, nextEnabled = draft.apiAppId.isNotBlank())
}

@Composable
private fun SecretStep(draft: Credential, onDraftChange: (Credential) -> Unit, onBack: () -> Unit, onNext: () -> Unit) {
    StepText("Go back to your browser and now copy your new \"app\"'s **secret** that's probably somewhere like this:")
    TutorialImage(R.drawable.tutorial_app_secret, "Where the app secret is")
    StepText("Now paste it here:")
    PasteField(
        value = draft.apiAppSecret,
        placeholder = "Paste the secret key here",
        onValueChange = { onDraftChange(draft.withApp(draft.apiAppId, it.noSpaces())) },
        onDone = onNext,
    )
    Text(
        "Created an \"installed app\"? It has no secret, so leave this empty.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    StepButtons(onBack, onNext)
}

@Composable
private fun AuthorizeStep(draft: Credential, login: RedditLogin, onBack: () -> Unit, onManual: (() -> Unit)?) {
    val context = LocalContext.current
    val appUi = LocalAppUi.current
    StepText("Last step, now you need to allow the new API key to access your account (yes, it's confusing).")
    StepText("For that, just click the button below, log in if Reddit asks you to, scroll down the page and click \"Allow\".")
    LoginActions(login, draft, primaryLabel = "Authorize API key", modifier = Modifier.padding(top = 16.dp))
    if (login.error != null) {
        Text(
            "Something went wrong, you probably didn't enter the correct information in the previous steps.",
            color = WColors.Red,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (onManual != null) TextButton(onClick = onManual) { Text("I wanna do it manually") }
            TextButton(onClick = { appUi.openBrowser(context, DISCORD_URL) }) { Text("Ask in the Discord server") }
        }
    }
    if (!login.isWorking) {
        WinstonBigButton("Go back", onClick = onBack, icon = Icons.AutoMirrored.Filled.ArrowBack, soft = true, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun StepButtons(onBack: () -> Unit, onNext: () -> Unit, nextEnabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WinstonBigButton("Go back", onClick = onBack, icon = Icons.AutoMirrored.Filled.ArrowBack, soft = true)
        WinstonBigButton("Done", onClick = onNext, icon = Icons.Filled.CheckCircle, enabled = nextEnabled, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun PasteField(value: String, placeholder: String, onValueChange: (String) -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
        // The keyboard covers the step's Done button, so the keyboard's own Done key moves on too.
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        shape = RoundedCornerShape(16.dp),
        trailingIcon = {
            IconButton(onClick = { readClipboard(context)?.let { onValueChange(it.trim()) } }) {
                Icon(Icons.Filled.ContentPaste, contentDescription = "Paste")
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun String.noSpaces() = filterNot { it.isWhitespace() }

/** Port of `GuidedAuthSuccessScene`. */
@Composable
fun GuideSuccess(credential: Credential?, buttonLabel: String, onFinish: () -> Unit) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(Icons.Filled.Celebration, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(104.dp))
        Text("Sweeeet!", fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text(
            credential?.userName?.let { "You're logged in as u/$it. You can start using Winston now!" }
                ?: "Everything went well. You can start using Winston now!",
            textAlign = TextAlign.Center,
        )
        WinstonBigButton(buttonLabel, onClick = onFinish, icon = Icons.Filled.Flag, modifier = Modifier.fillMaxWidth().padding(top = 24.dp))
    }
}

/** Scrolls a tutorial step and centers it vertically when it's short. */
@Composable
fun GuideContainer(padding: PaddingValues, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    // The keyboard padding leaves out what [padding] already covers (the navigation bar).
    BoxWithConstraints(modifier.fillMaxSize().consumeWindowInsets(padding).imePadding()) {
        val minHeight = if (constraints.hasBoundedHeight) maxHeight else 0.dp
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .heightIn(min = minHeight)
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, content = content)
        }
    }
}

/** "Guided mode" / "Guided replace" in Settings. [arg] is the credential id (a new one when null). */
@Composable
fun CredentialGuideScreen(arg: String?) {
    val nav = rememberNav()
    val navigator = LocalNavigator.current
    val entry = LocalBackEntry.current
    val newId = rememberSaveable { UUID.randomUUID().toString() }
    val id = arg ?: newId
    val stored = remember(id) { lo.cafe.winston.appContainer.credentials.get(id) }
    var draft by rememberSaveable(id, stateSaver = CredentialDraftSaver) { mutableStateOf(stored ?: Credential(id = id)) }
    var step by rememberSaveable { mutableStateOf(GuideStep.OpenSettings) }
    var finished by rememberSaveable { mutableStateOf(false) }
    var forward by remember { mutableStateOf(true) }
    val login = rememberRedditLogin(onAuthorized = { updated ->
        draft = updated
        finished = true
        resetOtherTabs(navigator)
    })
    RedditLoginHost(login)

    fun go(to: GuideStep) {
        forward = to.ordinal > step.ordinal
        login.dismissError()
        step = to
    }

    ScreenScaffold(title = if (stored != null) "Guided replace" else "Guided mode") { padding ->
        AnimatedContent(
            targetState = if (finished) null else step,
            transitionSpec = {
                val dir = if (forward) 1 else -1
                (slideInHorizontally { it / 3 * dir } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 * dir } + fadeOut())
            },
            label = "guide",
        ) { current ->
            GuideContainer(padding) {
                if (current == null) {
                    GuideSuccess(draft, "Let's rock!") { closeCredentialFlow(navigator, entry) }
                } else {
                    GuideStepContent(
                        step = current,
                        draft = draft,
                        onDraftChange = { draft = it },
                        login = login,
                        onBack = { if (current.ordinal == 0) nav.back() else go(GuideStep.entries[current.ordinal - 1]) },
                        onNext = { GuideStep.entries.getOrNull(current.ordinal + 1)?.let { go(it) } },
                        onSkipToAppId = { go(GuideStep.AppId) },
                        onManual = { nav.push(Dest.SettingsPanel(SettingsPanels.CREDENTIAL_ADVANCED, id)) },
                    )
                }
            }
        }
    }
}

/** The Winston illustration used by the guided buttons. */
@Composable
fun WinstonSideImage(size: androidx.compose.ui.unit.Dp) {
    Image(painterResource(R.drawable.winston_side), contentDescription = null, modifier = Modifier.size(size))
}
