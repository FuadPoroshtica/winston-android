package lo.cafe.winston.ui.settings

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HeartBroken
import androidx.compose.material.icons.filled.Http
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Upload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.settings.AppSettings
import lo.cafe.winston.data.settings.GeneralSettings
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.GroupedRow
import lo.cafe.winston.ui.theme.LocalAppSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Port of `GeneralPanel`: backup, reset, caches. "Sync API Key" (iCloud) has no Android equivalent. */
@Composable
fun GeneralPanel() {
    val context = LocalContext.current
    val appUi = LocalAppUi.current
    val settings = LocalAppSettings.current
    val scope = rememberCoroutineScope()

    var cacheSize by remember { mutableStateOf<Long?>(null) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    var confirmClearCache by rememberSaveable { mutableStateOf(false) }
    var editUserAgent by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        cacheSize = withContext(Dispatchers.IO) { appContainer.cacheSizeBytes(context) }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val json = appContainer.settings.exportJson()
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "w")?.use { it.write(json.encodeToByteArray()) } != null }
                    .getOrDefault(false)
            }
            appUi.message(if (ok) "Settings exported" else "Couldn't save the settings file")
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
            }
            val ok = raw != null && looksLikeSettingsBackup(raw) && appContainer.settings.importJson(raw)
            appUi.message(if (ok) "Settings imported" else "This file isn't a Winston settings backup")
        }
    }

    SettingsPage("General") {
        SettingsSection(
            title = "Backup",
            footer = "Exports your preferences, themes, filtered subreddits and Posts Box to a JSON file. Accounts are never exported.",
            dividerIndent = IconRowIndent,
        ) {
            row {
                ActionRow("Export Settings", Icons.Filled.Upload) {
                    exportLauncher.launch("WinstonSettings-${fileTimestamp()}.json")
                }
            }
            row {
                ActionRow("Import Settings", Icons.Filled.Download) {
                    importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                }
            }
        }

        SettingsSection(title = "Advanced", dividerIndent = IconRowIndent) {
            row { ActionRow("Reset preferences", Icons.Filled.RestartAlt, destructive = true) { confirmReset = true } }
            row {
                val size = cacheSize
                ActionRow(
                    title = if (size == null) "Clear Cache" else "Clear Cache (${Formatter.formatShortFileSize(context, size)})",
                    icon = Icons.Filled.DeleteSweep,
                    subtitle = if (size == null) "Calculating…" else null,
                    destructive = true,
                ) { confirmClearCache = true }
            }
            row {
                val count = settings.localFavorites.size
                ActionRow(
                    title = "Clear $count Local Favorites",
                    icon = Icons.Filled.HeartBroken,
                    subtitle = "Favorites of subreddits you aren't subscribed to",
                    destructive = true,
                    enabled = count > 0,
                ) {
                    updateSettings { it.copy(localFavorites = emptyList()) }
                    appUi.message("Local favorites cleared")
                }
            }
        }

        SettingsSection(
            title = "Reddit API",
            footer = "Sent to Reddit with every request. Reddit asks for a unique, descriptive user agent; only change it if you know why.",
        ) {
            row {
                GroupedRow(
                    title = "User agent",
                    subtitle = settings.general.redditAPIUserAgent,
                    icon = Icons.Filled.Http,
                    iconTint = TileColors.Gray,
                    showChevron = true,
                    onClick = { editUserAgent = true },
                )
            }
        }
    }

    if (confirmReset) {
        ConfirmDialog(
            title = "Reset preferences?",
            message = "Every setting goes back to its default. Your accounts, themes, filtered subreddits, local favorites, Posts Box and app lock are kept.",
            confirmLabel = "Reset",
            onConfirm = {
                updateSettings { current -> resetPreferences(current) }
                appUi.message("Preferences reset")
            },
            onDismiss = { confirmReset = false },
        )
    }
    if (confirmClearCache) {
        ConfirmDialog(
            title = "Clear cache?",
            message = "Removes cached images and pages, and also forgets which posts you've read, collapsed comments, flair filters and unsent drafts.",
            confirmLabel = "Clear",
            onConfirm = {
                scope.launch {
                    appContainer.clearCaches(context)
                    cacheSize = withContext(Dispatchers.IO) { appContainer.cacheSizeBytes(context) }
                    appUi.message("Cache cleared")
                }
            },
            onDismiss = { confirmClearCache = false },
        )
    }
    if (editUserAgent) {
        val default = GeneralSettings().redditAPIUserAgent
        TextInputDialog(
            title = "User agent",
            message = null,
            initial = settings.general.redditAPIUserAgent,
            placeholder = default,
            confirmLabel = "Save",
            onConfirm = { value ->
                val agent = value.trim().ifEmpty { default }
                updateSettings { it.copy(general = it.general.copy(redditAPIUserAgent = agent)) }
            },
            onDismiss = { editUserAgent = false },
            extraButton = "Default" to { updateSettings { it.copy(general = it.general.copy(redditAPIUserAgent = default)) } },
        )
    }
}

/**
 * "Reset preferences" resets preferences only: content the user made (themes, Posts Box, filters, favorites) and
 * the onboarding/lock state survive. iOS wipes everything; losing a Posts Box to a settings reset felt wrong.
 */
private fun resetPreferences(current: AppSettings): AppSettings = AppSettings(
    general = GeneralSettings(onboardingState = current.general.onboardingState, useAuth = current.general.useAuth),
    themes = current.themes,
    filteredSubreddits = current.filteredSubreddits,
    postsInBox = current.postsInBox,
    localFavorites = current.localFavorites,
)

private val backupKeys = setOf(
    "general", "behavior", "appearance", "postLink", "postPage", "commentLink", "commentsSection",
    "subredditFeed", "video", "themes", "adaptive", "filteredSubreddits", "postsInBox",
)

/** Rejects random JSON (it would otherwise decode as an all-defaults settings object and wipe everything). */
private fun looksLikeSettingsBackup(raw: String): Boolean {
    val element = runCatching { Json.parseToJsonElement(raw) }.getOrNull() as? JsonObject ?: return false
    return element.keys.any { it in backupKeys }
}

private fun fileTimestamp(): String = SimpleDateFormat("yyyy-MM-dd'T'HH-mm-ss", Locale.US).format(Date())
