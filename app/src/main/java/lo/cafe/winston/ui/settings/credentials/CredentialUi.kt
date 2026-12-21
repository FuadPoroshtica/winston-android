package lo.cafe.winston.ui.settings.credentials

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.Json
import androidx.compose.runtime.saveable.Saver
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.auth.Credential
import lo.cafe.winston.data.settings.OnboardingState
import lo.cafe.winston.ui.AppUi
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.RemoteImage
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.Navigator
import lo.cafe.winston.ui.nav.Tab
import lo.cafe.winston.ui.settings.SettingsPanels
import lo.cafe.winston.ui.settings.copyToClipboard
import lo.cafe.winston.ui.settings.updateSettings
import lo.cafe.winston.ui.theme.WColors

const val REDDIT_APPS_URL = "https://www.reddit.com/prefs/apps"
const val DISCORD_URL = "https://discord.gg/Jw3Syb3nrz"

// region status

/** Port of `CredentialValidationState.getMeta()`. */
data class CredentialStatusMeta(val color: Color, val icon: ImageVector, val label: String, val description: String)

fun Credential.Status.meta(): CredentialStatusMeta = when (this) {
    Credential.Status.Authorized -> CredentialStatusMeta(WColors.Green, Icons.Filled.ThumbUp, "Perfect", "This means you can use this account normally.")
    Credential.Status.Valid, Credential.Status.MaybeValid -> CredentialStatusMeta(
        WColors.Orange, Icons.Filled.Warning, "Unauthorized", "This means you need to allow your credentials to access your account.",
    )
    Credential.Status.Invalid, Credential.Status.Empty -> CredentialStatusMeta(
        WColors.Red, Icons.Filled.ThumbDown, "Invalid", "This means that your credential info is wrong.",
    )
}

@Composable
fun CredentialStatusLabel(status: Credential.Status, modifier: Modifier = Modifier) {
    val meta = status.meta()
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(meta.icon, contentDescription = null, tint = meta.color, modifier = Modifier.size(18.dp))
        Text(meta.label, color = meta.color, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

/** What a credential is called in lists: its user, else its App ID. */
fun Credential.displayName(): String = userName?.let { "u/$it" } ?: apiAppId.ifBlank { "Empty credential" }

// endregion

// region pieces

@Composable
fun CredentialAvatar(credential: Credential, size: Dp, modifier: Modifier = Modifier) {
    val picture = credential.profilePicture
    if (!picture.isNullOrBlank()) {
        RemoteImage(picture, contentDescription = credential.userName, modifier = modifier.size(size).clip(CircleShape))
    } else {
        Box(
            modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (credential.isAuthorized) Icons.Filled.Key else Icons.Filled.QuestionMark,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(size * 0.5f),
            )
        }
    }
}

/** Port of `MasterButton`/`WinstonButton`: a big rounded button, filled or "soft". */
@Composable
fun WinstonBigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    soft: Boolean = false,
    enabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val colors = if (soft) {
        ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
    } else {
        ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White)
    }
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = colors,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.height(52.dp),
    ) {
        ButtonContent(text, icon)
    }
}

@Composable
private fun RowScope.ButtonContent(text: String, icon: ImageVector?) {
    if (icon != null) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Box(Modifier.size(8.dp))
    }
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Port of `OnboardingBigStep`: the numbered circle on top of each tutorial step. */
@Composable
fun StepBadge(step: Int) {
    Box(Modifier.size(80.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
        Text("$step", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

/** A tutorial screenshot from Reddit's site. */
@Composable
fun TutorialImage(@DrawableRes res: Int, contentDescription: String, modifier: Modifier = Modifier, maxWidth: Dp = 440.dp) {
    Image(
        painterResource(res),
        contentDescription = contentDescription,
        contentScale = ContentScale.FillWidth,
        modifier = modifier.widthIn(max = maxWidth).fillMaxWidth().clip(RoundedCornerShape(12.dp)),
    )
}

/** Port of `CopiableValue`: a value with a copy button. */
@Composable
fun CopyValueRow(value: String, label: String? = null) {
    val context = LocalContext.current
    val appUi = LocalAppUi.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
            .clickable { copy(context, appUi, value) }
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            if (label != null) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(value, fontFamily = FontFamily.Monospace, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
        IconButton(onClick = { copy(context, appUi, value) }) {
            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

private fun copy(context: android.content.Context, appUi: AppUi, value: String) {
    if (copyToClipboard(context, value)) appUi.message("Copied")
}

/** Port of `BigCredBtn`: the two big "Guided" / "Advanced" choices of the credential editor. */
@Composable
fun BigCredButton(
    title: String,
    description: String,
    recommended: Boolean,
    image: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { image() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (recommended) "EASY" else "NERD",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (recommended) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (recommended) WColors.Teal else Color.Gray.copy(alpha = 0.25f))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
            Text(description, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f))
    }
}

// endregion

// region draft state

private val draftJson = Json { ignoreUnknownKeys = true }

/**
 * Saves an unsaved credential across configuration changes and process death. Tokens are left out of the saved
 * state and restored from the secure store when the app values still match.
 */
val CredentialDraftSaver: Saver<Credential, String> = Saver(
    save = { draftJson.encodeToString(Credential.serializer(), it.copy(accessToken = null, refreshToken = null)) },
    restore = { raw ->
        runCatching { draftJson.decodeFromString(Credential.serializer(), raw) }.getOrNull()?.let { draft ->
            val stored = appContainer.credentials.get(draft.id)
            if (stored != null && stored.sameAppAs(draft)) stored else draft
        }
    },
)

fun Credential.sameAppAs(other: Credential): Boolean =
    apiAppId == other.apiAppId && apiAppSecret == other.apiAppSecret && redirectUri == other.redirectUri

// endregion

// region navigation helpers

/** Applies `preferenceDefaultFeed` to the Posts tab, like at launch. */
fun applyDefaultFeed(navigator: Navigator) {
    val feed = appContainer.settings.current.behavior.preferenceDefaultFeed
    navigator.setStack(Tab.Posts, if (feed != "subList") listOf(Dest.Feed(feed)) else emptyList())
}

/** After switching accounts from Settings: clears what the other tabs show (it belonged to the old account). */
fun resetOtherTabs(navigator: Navigator) {
    Tab.entries.filter { it != Tab.Settings && it != Tab.Posts }.forEach { navigator.setStack(it, emptyList()) }
    applyDefaultFeed(navigator)
}

/** Makes [id] the active account and refreshes everything that depends on it. */
fun useAccount(id: String, navigator: Navigator, keepSettings: Boolean) {
    appContainer.credentials.select(id)
    if (keepSettings) resetOtherTabs(navigator) else {
        navigator.resetAll()
        applyDefaultFeed(navigator)
    }
    appContainer.session.refreshAll()
}

/** Opens the credential editor in the Settings tab, above the credentials list. [id] null creates a new one. */
fun openCredentialEditor(navigator: Navigator, id: String?) {
    navigator.navigateInTab(Tab.Settings, Dest.SettingsPanel(SettingsPanels.CREDENTIALS), reset = true)
    navigator.navigateInTab(Tab.Settings, Dest.SettingsPanel(SettingsPanels.CREDENTIAL, id))
}

/** "Restart welcome tutorial": the onboarding shows again right away. */
fun restartOnboarding() = updateSettings { it.copy(general = it.general.copy(onboardingState = OnboardingState.Active)) }

/** Logging out removes the credential (Winston has no "signed out" state for an account). */
fun deleteCredential(id: String, navigator: Navigator) {
    val wasSelected = appContainer.credentials.selected.value?.id == id
    appContainer.credentials.delete(id)
    clearRedditWebSession()
    if (wasSelected) {
        appContainer.session.clearMe()
        resetOtherTabs(navigator)
        appContainer.session.refreshAll()
    }
}

// endregion
