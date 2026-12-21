package lo.cafe.winston.ui.settings.credentials

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.auth.Credential
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.nav.BackEntry
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.LocalBackEntry
import lo.cafe.winston.ui.nav.LocalNavigator
import lo.cafe.winston.ui.nav.Navigator
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.settings.ActionRow
import lo.cafe.winston.ui.settings.ConfirmDialog
import lo.cafe.winston.ui.settings.MarkdownText
import lo.cafe.winston.ui.settings.SettingsColumn
import lo.cafe.winston.ui.settings.SettingsPanels
import lo.cafe.winston.ui.settings.SettingsSection
import lo.cafe.winston.ui.settings.copyToClipboard
import java.util.UUID

private val credentialFlowPanels = setOf(SettingsPanels.CREDENTIAL, SettingsPanels.CREDENTIAL_GUIDE, SettingsPanels.CREDENTIAL_ADVANCED)

/**
 * Closes [entry] and the credential screens under it (editor, guide, advanced), going back to whatever opened the
 * flow, usually the credentials list. Port of dismissing the iOS credential sheet.
 */
fun closeCredentialFlow(navigator: Navigator, entry: BackEntry?) {
    if (entry == null) {
        navigator.back()
        return
    }
    val stack = navigator.stack(entry.tab)
    var index = stack.indexOfFirst { it.key == entry.key }
    if (index < 0) return
    while (index > 1) {
        val below = stack[index - 1].dest as? Dest.SettingsPanel ?: break
        if (below.panel !in credentialFlowPanels) break
        index--
    }
    navigator.backFrom(stack[index])
}

/** Port of `CredentialEditView`: create a credential, or see one and pick what to do with it. */
@Composable
fun CredentialEditorScreen(arg: String?) {
    val newId = rememberSaveable { UUID.randomUUID().toString() }
    val id = arg ?: newId
    val all by appContainer.credentials.credentials.collectAsStateWithLifecycle()
    val stored = all.firstOrNull { it.id == id }
    if (stored == null) CreateCredentialView(id) else EditCredentialView(stored)
}

@Composable
private fun CreateCredentialView(id: String) {
    ScreenScaffold(title = "New credential") { padding ->
        SettingsColumn(padding) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(32.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(Icons.Filled.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(96.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Create Credential", fontSize = 32.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text("There are two ways for doing that:", textAlign = TextAlign.Center)
                    }
                }
                CredentialModeButtons(id, creating = true)
            }
        }
    }
}

@Composable
private fun CredentialModeButtons(id: String, creating: Boolean) {
    val nav = rememberNav()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (creating) 16.dp else 14.dp)) {
        BigCredButton(
            title = if (creating) "Guided mode" else "Guided replace",
            description = "A guided walkthrough to ${if (creating) "generate or select a credential" else "replace this credential by another"}.",
            recommended = true,
            image = { WinstonSideImage(56.dp) },
            onClick = { nav.push(Dest.SettingsPanel(SettingsPanels.CREDENTIAL_GUIDE, id)) },
        )
        BigCredButton(
            title = if (creating) "Advanced mode" else "Advanced settings",
            description = "Manually ${if (creating) "enter" else "edit"} your credentials and get nerd info.",
            recommended = false,
            image = { Icon(Icons.Filled.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp)) },
            onClick = { nav.push(Dest.SettingsPanel(SettingsPanels.CREDENTIAL_ADVANCED, id)) },
        )
    }
}

@Composable
private fun EditCredentialView(credential: Credential) {
    val navigator = LocalNavigator.current
    val entry = LocalBackEntry.current
    val appUi = LocalAppUi.current
    val selected by appContainer.credentials.selected.collectAsStateWithLifecycle()
    val inUse = selected?.id == credential.id
    var confirmDelete by remember { mutableStateOf(false) }
    val login = rememberRedditLogin(onAuthorized = { resetOtherTabs(navigator) })
    RedditLoginHost(login)

    ScreenScaffold(title = "Edit credential") { padding ->
        SettingsColumn(padding) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp).animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                CredentialProfile(credential)
                WhatToDoBanner(credential, login, advanced = false)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("What else can you do", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                    CredentialModeButtons(credential.id, creating = false)
                }
            }
            SettingsSection(dividerIndent = 54.dp) {
                if (!inUse && credential.isAuthorized) {
                    row {
                        ActionRow("Use this account", icon = Icons.Filled.CheckCircle) {
                            useAccount(credential.id, navigator, keepSettings = true)
                            appUi.message("Switched to ${credential.displayName()}")
                        }
                    }
                }
                row {
                    ActionRow(if (credential.isAuthorized) "Log out and delete" else "Delete credential", icon = Icons.AutoMirrored.Filled.Logout, destructive = true) {
                        confirmDelete = true
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Do you really wanna delete this credential?",
            message = if (credential.isAuthorized) "${credential.displayName()} will be logged out of Winston." else null,
            confirmLabel = "Yes, delete",
            onConfirm = {
                confirmDelete = false
                closeCredentialFlow(navigator, entry)
                deleteCredential(credential.id, navigator)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

/** Port of `EditCredentialProfile`. */
@Composable
private fun CredentialProfile(credential: Credential) {
    val meta = credential.status.meta()
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        CredentialAvatar(credential, 96.dp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(credential.userName ?: "New credential", fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            CredentialStatusLabel(credential.status)
            Text(meta.description, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
        }
    }
}

/** Port of `EditCredWhatToDoBanner`: what's wrong with a credential and the button to authorize it. */
@Composable
fun WhatToDoBanner(credential: Credential, login: RedditLogin, advanced: Boolean, modifier: Modifier = Modifier) {
    val status = credential.status
    if (status == Credential.Status.Authorized) return
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.AutoMirrored.Filled.Help, contentDescription = null)
            Text("What to do now?", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val body = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp)
            val soft = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
            when (status) {
                Credential.Status.Valid, Credential.Status.MaybeValid -> {
                    MarkdownText(
                        "The credentials seem to be valid, but we need you to authorize the credentials to access your account *(yeah, it sounds redundant, sorry)*.",
                        style = body,
                        color = soft,
                    )
                    LoginActions(login, credential, primaryLabel = "Authorize")
                }
                Credential.Status.Empty -> Text(
                    if (advanced) "Fill in your app's ID and secret above." else "This credential has no API key yet. Use \"Guided replace\" or \"Advanced settings\" below.",
                    style = body,
                    color = soft,
                )
                else -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Something's wrong with the credentials for this account.", style = body, color = soft)
                    MarkdownText(
                        if (advanced) "We recommend you to use another key."
                        else "We recommend you to use another key using the \"**Guided replace**\" button below, but you can do it manually by tapping the \"**Advanced settings**\" if you want.",
                        style = body,
                        color = soft,
                    )
                }
            }
        }
    }
}

/** Port of `CredentialEditAdvancedMode`: edit the raw values and see the tokens. */
@Composable
fun CredentialAdvancedScreen(arg: String?) {
    val nav = rememberNav()
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val appUi = LocalAppUi.current
    val scope = rememberCoroutineScope()
    val newId = rememberSaveable { UUID.randomUUID().toString() }
    val id = arg ?: newId
    val all by appContainer.credentials.credentials.collectAsStateWithLifecycle()
    val stored = all.firstOrNull { it.id == id }
    var draft by rememberSaveable(id, stateSaver = CredentialDraftSaver) { mutableStateOf(stored ?: Credential(id = id)) }
    var refreshing by remember { mutableStateOf(false) }

    // A token refresh or a login stored new tokens: show them, unless the app values were edited meanwhile.
    LaunchedEffect(stored) {
        if (stored != null && stored != draft && stored.sameAppAs(draft)) draft = stored
    }
    val login = rememberRedditLogin(onAuthorized = { updated ->
        draft = updated
        resetOtherTabs(navigator)
    })
    RedditLoginHost(login)

    val anyChanges = if (stored == null) draft.status != Credential.Status.Empty else draft != stored
    val canSave = anyChanges && draft.status != Credential.Status.Empty

    /** Changing the app values drops the login; putting the saved ones back brings it back. */
    fun editApp(appId: String = draft.apiAppId, secret: String = draft.apiAppSecret, redirect: String = draft.redirectUri) {
        val next = draft.withApp(appId, secret, redirect)
        draft = if (stored != null && stored.sameAppAs(next)) stored else next
    }

    ScreenScaffold(
        title = "Advanced",
        actions = {
            TextButton(
                enabled = canSave,
                onClick = {
                    appContainer.credentials.save(draft)
                    nav.back()
                },
            ) { Text("Save", fontWeight = FontWeight.SemiBold) }
        },
    ) { padding ->
        SettingsColumn(padding) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp).animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                AdvancedInstructions(draft.redirectUri.ifBlank { Credential.DEFAULT_REDIRECT_URI })
                NiceSection(
                    "Credentials",
                    footer = "Both \"web app\" and \"installed app\" Reddit apps work. Installed apps have no secret, so leave it empty. " +
                        "The redirect uri must be exactly the same as the one of your Reddit app.",
                    trailing = { CredentialStatusLabel(draft.status) },
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            BigInput("App ID", draft.apiAppId, "Ex: aijsd78_UN4iuq8dm7m@mr") { editApp(appId = it.noWhitespace()) }
                            BigInput("App Secret", draft.apiAppSecret, "Ex: JS9amd9imaims98ajmsi-_000_md2") { editApp(secret = it.noWhitespace()) }
                            BigInput(
                                "Redirect URI",
                                draft.redirectUri,
                                Credential.DEFAULT_REDIRECT_URI,
                                keyboardType = KeyboardType.Uri,
                                trailing = if (draft.redirectUri != Credential.DEFAULT_REDIRECT_URI) {
                                    {
                                        IconButton(onClick = { editApp(redirect = Credential.DEFAULT_REDIRECT_URI) }) {
                                            Icon(Icons.Filled.RestartAlt, contentDescription = "Use the default redirect uri")
                                        }
                                    }
                                } else {
                                    null
                                },
                            ) { editApp(redirect = it.noWhitespace()) }
                        }
                        if (draft.status != Credential.Status.Empty && draft.status != Credential.Status.Authorized) {
                            WhatToDoBanner(draft, login, advanced = true, modifier = Modifier.padding(horizontal = 12.dp))
                        }
                    }
                }
                NiceSection("Tokens") {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TokenBox("Refresh", draft.refreshToken, Modifier.weight(1f))
                        TokenBox(
                            "Access",
                            draft.accessToken?.token,
                            Modifier.weight(1f),
                            refreshing = refreshing,
                            onRefresh = {
                                scope.launch {
                                    refreshing = true
                                    val token = runCatching {
                                        appContainer.auth.accessToken(draft.id, force = true, persist = stored != null, fallback = draft)
                                    }.getOrNull()
                                    refreshing = false
                                    if (token == null) {
                                        appUi.message("Couldn't refresh the access token")
                                    } else {
                                        val fresh = appContainer.credentials.get(draft.id)?.takeIf { it.sameAppAs(draft) }?.accessToken
                                        if (fresh != null) draft = draft.copy(accessToken = fresh)
                                    }
                                }
                            },
                        )
                    }
                }
                TextButton(onClick = { openInBrowserTab(context, REDDIT_APPS_URL) }, modifier = Modifier.align(Alignment.End)) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Open Reddit API page")
                }
            }
        }
    }
}

private fun String.noWhitespace() = filterNot { it.isWhitespace() }

/** Port of `NiceCredentialSection(Extra)`. */
@Composable
private fun NiceSection(
    label: String,
    footer: String? = null,
    trailing: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                trailing()
            }
            content()
        }
        if (footer != null) {
            Text(
                footer,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

/** Port of `BigInput`: a label over a rounded monospace field. */
@Composable
private fun BigInput(
    label: String,
    value: String,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Ascii,
    trailing: (@Composable () -> Unit)? = null,
    onValueChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 4.dp).alpha(0.75f))
        TextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = keyboardType,
            ),
            trailingIcon = trailing,
            shape = RoundedCornerShape(12.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Port of `AdvancedInstructions`: the collapsible \"how to create an app\" steps. */
@Composable
private fun AdvancedInstructions(redirectUri: String) {
    val context = LocalContext.current
    val appUi = LocalAppUi.current
    var open by rememberSaveable { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (open) 90f else 0f, label = "chevron")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(22.dp))
            Text("Instructions", fontSize = 18.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (open) "Collapse" else "Expand",
                modifier = Modifier.rotate(rotation).alpha(0.35f),
            )
        }
        AnimatedVisibility(open) {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MarkdownText("**1.** Open Reddit API settings")
                    WinstonBigButton(
                        "Open Reddit API settings",
                        onClick = { openInBrowserTab(context, REDDIT_APPS_URL) },
                        icon = Icons.Filled.OpenInBrowser,
                        soft = true,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    )
                    MarkdownText("**2.** Check the **\"web app\"** option (an **\"installed app\"** works too, it just has no secret)")
                    MarkdownText("**3.** Fill the **\"redirect uri\"** with this:")
                    WinstonBigButton(
                        "Copy redirect uri",
                        onClick = { if (copyToClipboard(context, redirectUri)) appUi.message("Copied $redirectUri") },
                        icon = Icons.Filled.ContentCopy,
                        soft = true,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    )
                    MarkdownText("**4.** Fill up the form below and follow next instructions.")
                }
            }
        }
    }
}

/** Port of `BigInfoCredential`: a token with copy (and refresh) buttons. */
@Composable
private fun TokenBox(
    label: String,
    value: String?,
    modifier: Modifier = Modifier,
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val appUi = LocalAppUi.current
    val empty = value.isNullOrEmpty()
    Column(
        modifier
            .fillMaxHeight()
            .heightIn(min = 108.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .alpha(if (empty) 0.75f else 1f)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconButton(
                enabled = !empty,
                onClick = { if (value != null && copyToClipboard(context, value)) appUi.message("Copied") },
                modifier = Modifier.size(40.dp),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy ${label.lowercase()} token", modifier = Modifier.size(20.dp))
            }
            if (onRefresh != null) {
                IconButton(enabled = !empty && !refreshing, onClick = onRefresh, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh ${label.lowercase()} token", modifier = Modifier.size(20.dp))
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(end = 8.dp)) {
            Text(
                if (empty) "Empty" else value.orEmpty(),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alpha(if (refreshing) 0.2f else 1f),
            )
            if (refreshing) CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp), strokeWidth = 2.5.dp)
        }
    }
}
