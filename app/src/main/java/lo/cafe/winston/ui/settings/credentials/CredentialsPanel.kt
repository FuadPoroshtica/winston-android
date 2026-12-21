package lo.cafe.winston.ui.settings.credentials

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import lo.cafe.winston.R
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.auth.Credential
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.EmptyState
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.LocalBackEntry
import lo.cafe.winston.ui.nav.LocalNavigator
import lo.cafe.winston.ui.nav.LocalPaneInfo
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.settings.ActionRow
import lo.cafe.winston.ui.settings.ConfirmDialog
import lo.cafe.winston.ui.settings.IconRowIndent
import lo.cafe.winston.ui.settings.SettingsColumn
import lo.cafe.winston.ui.settings.SettingsPanels
import lo.cafe.winston.ui.settings.SettingsSection
import lo.cafe.winston.ui.settings.copyToClipboard
import lo.cafe.winston.ui.theme.WColors

/** Port of `CredentialsPanel`: every Reddit account (API key) saved in Winston. */
@Composable
fun CredentialsPanel() {
    val nav = rememberNav()
    val credentials by appContainer.credentials.credentials.collectAsStateWithLifecycle()
    val selected by appContainer.credentials.selected.collectAsStateWithLifecycle()
    val open = (LocalPaneInfo.current.child as? Dest.SettingsPanel)?.takeIf { it.panel == SettingsPanels.CREDENTIAL }?.arg
    val addNew = { nav.push(Dest.SettingsPanel(SettingsPanels.CREDENTIAL)) }

    ScreenScaffold(
        title = "Credentials",
        large = true,
        actions = {
            IconButton(onClick = addNew) { Icon(Icons.Filled.Add, contentDescription = "Add a new credential") }
        },
    ) { padding ->
        SettingsColumn(padding) {
            if (credentials.isEmpty()) {
                EmptyState(
                    title = "Omg, no credentials!",
                    message = "Well, you got 2 options:",
                    image = R.drawable.winston_peak,
                    action = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = addNew) {
                                Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("Add a new credential", modifier = Modifier.padding(start = 8.dp))
                            }
                            OutlinedButton(onClick = { restartOnboarding() }) {
                                Icon(Icons.Filled.School, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("Restart welcome tutorial", modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    },
                )
            } else {
                SettingsSection(
                    footer = "To switch accounts, hold the \"Me\" (or your username) tab pressed in the navigation bar.",
                    dividerIndent = 64.dp,
                ) {
                    credentials.forEach { credential ->
                        row(credential.id) {
                            CredentialListRow(
                                credential = credential,
                                inUse = credential.id == selected?.id,
                                highlighted = credential.id == open,
                                onOpen = { nav.push(Dest.SettingsPanel(SettingsPanels.CREDENTIAL, credential.id)) },
                            )
                        }
                    }
                }
                SettingsSection(dividerIndent = IconRowIndent) {
                    row { ActionRow("Add a new credential", icon = Icons.Filled.PersonAdd, onClick = addNew) }
                    row { ActionRow("Restart welcome tutorial", icon = Icons.Filled.School, onClick = { restartOnboarding() }) }
                }
            }
        }
    }
}

/** Port of `CredentialPanelItem`, with its context menu behind the overflow button (or a long press). */
@Composable
private fun CredentialListRow(credential: Credential, inUse: Boolean, highlighted: Boolean, onOpen: () -> Unit) {
    val navigator = LocalNavigator.current
    val entry = LocalBackEntry.current
    val context = LocalContext.current
    val appUi = LocalAppUi.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val meta = credential.status.meta()
    val showsAppId = credential.userName == null && credential.apiAppId.isNotBlank()

    Row(
        Modifier
            .fillMaxWidth()
            .then(if (highlighted) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)) else Modifier)
            .combinedClickable(onClick = onOpen, onLongClick = { menu = true })
            .heightIn(min = 56.dp)
            .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CredentialAvatar(credential, 36.dp)
        Text(
            credential.userName ?: credential.apiAppId.ifBlank { "Empty credential" },
            fontFamily = if (showsAppId) FontFamily.Monospace else null,
            fontSize = if (showsAppId) 15.sp else 17.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (credential.userName == null) 0.75f else 1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (inUse) InUseTag()
        if (credential.status != Credential.Status.Authorized) {
            Icon(meta.icon, contentDescription = meta.label, tint = meta.color, modifier = Modifier.size(20.dp))
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (!inUse && credential.isAuthorized) {
                    DropdownMenuItem(
                        text = { Text("Use this account") },
                        leadingIcon = { Icon(Icons.Filled.CheckCircle, contentDescription = null) },
                        onClick = {
                            menu = false
                            useAccount(credential.id, navigator, keepSettings = true)
                            appUi.message("Switched to ${credential.displayName()}")
                        },
                    )
                }
                credential.accessToken?.token?.let { token ->
                    DropdownMenuItem(
                        text = { Text("Copy access token") },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                        onClick = {
                            menu = false
                            if (copyToClipboard(context, token)) appUi.message("Copied")
                        },
                    )
                }
                if (credential.refreshToken != null) {
                    DropdownMenuItem(
                        text = { Text("Refresh access token") },
                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                        onClick = {
                            menu = false
                            scope.launch {
                                val token = runCatching { appContainer.auth.accessToken(credential.id, force = true) }.getOrNull()
                                appUi.message(if (token != null) "Access token refreshed" else "Couldn't refresh the access token")
                            }
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Delete", color = WColors.Red) },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = WColors.Red) },
                    onClick = {
                        menu = false
                        confirmDelete = true
                    },
                )
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Do you really wanna delete this credential?",
            message = null,
            confirmLabel = "Yes, delete",
            onConfirm = {
                confirmDelete = false
                // On two panes, close its editor next to the list.
                if (highlighted && entry != null) {
                    val stack = navigator.stack(entry.tab)
                    stack.getOrNull(stack.indexOfFirst { it.key == entry.key } + 1)?.let { navigator.backFrom(it) }
                }
                deleteCredential(credential.id, navigator)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
fun InUseTag() {
    Text(
        "IN USE",
        color = Color.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}
