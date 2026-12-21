package lo.cafe.winston.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.auth.Credential
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.adaptive.FoldSideSheet
import lo.cafe.winston.ui.adaptive.rememberDetailSideInsets
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.LocalNavigator
import lo.cafe.winston.ui.nav.Tab
import lo.cafe.winston.ui.settings.SettingsPanels
import lo.cafe.winston.ui.settings.credentials.CredentialAvatar
import lo.cafe.winston.ui.settings.credentials.applyDefaultFeed
import lo.cafe.winston.ui.settings.credentials.displayName
import lo.cafe.winston.ui.settings.credentials.meta
import lo.cafe.winston.ui.settings.credentials.openCredentialEditor
import lo.cafe.winston.ui.theme.LocalAppSettings

/**
 * Port of the iOS account switcher (long press on the "Me" tab): every saved account. Picking one makes it the
 * active account and starts every tab over, since what they show belonged to the previous account.
 */
@Composable
fun AccountSwitcher(onDismiss: () -> Unit) {
    val navigator = LocalNavigator.current
    val appUi = LocalAppUi.current
    val credentials by appContainer.credentials.credentials.collectAsStateWithLifecycle()
    val selected by appContainer.credentials.selected.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // On an unfolded foldable the sheet sits on one side of the fold instead of straddling it.
    val sideInsets = rememberDetailSideInsets(LocalAppSettings.current.adaptive)

    /** Hides the sheet with its animation, then runs [then]. */
    fun close(then: () -> Unit = {}) {
        scope.launch { if (sideInsets == null) sheetState.hide() }.invokeOnCompletion {
            onDismiss()
            then()
        }
    }

    val content: @Composable ColumnScope.() -> Unit = {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = if (sideInsets != null) 20.dp else 0.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                "Accounts",
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (credentials.isEmpty()) {
                    Text(
                        "No accounts yet. Add one to start using Reddit.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                }
                credentials.forEach { credential ->
                    AccountRow(credential, isSelected = credential.id == selected?.id) {
                        when {
                            !credential.isAuthorized -> close { openCredentialEditor(navigator, credential.id) }
                            credential.id == selected?.id -> close()
                            else -> close {
                                appContainer.credentials.select(credential.id)
                                navigator.resetAll()
                                applyDefaultFeed(navigator)
                                appContainer.session.refreshAll()
                                appUi.message("Switched to ${credential.displayName()}")
                            }
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            SheetAction(Icons.Filled.PersonAdd, "Add new") { close { openCredentialEditor(navigator, null) } }
            SheetAction(Icons.Filled.ManageAccounts, "Manage accounts") {
                close { navigator.navigateInTab(Tab.Settings, Dest.SettingsPanel(SettingsPanels.CREDENTIALS), reset = true) }
            }
        }
    }

    if (sideInsets != null) {
        FoldSideSheet(sideInsets, onDismissRequest = onDismiss, containerColor = BottomSheetDefaults.ContainerColor, content = content)
    } else {
        ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, content = content)
    }
}

@Composable
private fun AccountRow(credential: Credential, isSelected: Boolean, onClick: () -> Unit) {
    val meta = credential.status.meta()
    val showsAppId = credential.userName == null && credential.apiAppId.isNotBlank()
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CredentialAvatar(credential, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(
                credential.userName?.let { "u/$it" } ?: credential.apiAppId.ifBlank { "Empty credential" },
                fontSize = if (showsAppId) 15.sp else 17.sp,
                fontFamily = if (showsAppId) FontFamily.Monospace else null,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!credential.isAuthorized) {
                Text("${meta.label}: tap to fix it", fontSize = 13.sp, color = meta.color)
            }
        }
        if (isSelected) {
            Icon(Icons.Filled.CheckCircle, contentDescription = "Current account", tint = MaterialTheme.colorScheme.primary)
        } else if (!credential.isAuthorized) {
            Icon(meta.icon, contentDescription = meta.label, tint = meta.color, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
    }
}
