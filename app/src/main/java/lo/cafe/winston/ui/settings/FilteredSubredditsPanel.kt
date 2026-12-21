package lo.cafe.winston.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DoNotTouch
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import lo.cafe.winston.R
import lo.cafe.winston.ui.components.EmptyState
import lo.cafe.winston.ui.components.GroupedRow
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.WColors

/** Port of `FilteredSubredditsSettings`: posts from these subreddits are dropped from feeds. */
@Composable
fun FilteredSubredditsPanel() {
    val filtered = LocalAppSettings.current.filteredSubreddits
    var adding by rememberSaveable { mutableStateOf(false) }

    ScreenScaffold(
        title = "Filtered Subreddits",
        actions = {
            IconButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, contentDescription = "Add a subreddit") }
        },
    ) { padding ->
        if (filtered.isEmpty()) {
            EmptyState(
                title = "No filtered subreddits",
                message = "Posts from filtered subreddits never show up in your feeds. Add one with + or with the \"Filter Subreddit\" swipe action.",
                image = R.drawable.winston_peak,
                modifier = Modifier.padding(padding),
                action = { Button(onClick = { adding = true }) { Text("Add a subreddit") } },
            )
        } else {
            SettingsColumn(padding) {
                SettingsSection(footer = "Names are case-sensitive.") {
                    filtered.forEach { name ->
                        row(key = name) {
                            GroupedRow(
                                title = name,
                                trailing = {
                                    IconButton(onClick = { remove(name) }) {
                                        Icon(Icons.Filled.DoNotTouch, contentDescription = "Stop filtering $name", tint = WColors.Green)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (adding) {
        TextInputDialog(
            title = "Enter a subreddit",
            message = "Enter a subreddit you wish to filter (case-sensitive).",
            initial = "",
            placeholder = "Meow",
            confirmLabel = "OK",
            onConfirm = { input ->
                val name = input.trim().removePrefix("/").removePrefix("r/").trim()
                if (name.isNotEmpty()) {
                    updateSettings { s -> if (name in s.filteredSubreddits) s else s.copy(filteredSubreddits = s.filteredSubreddits + name) }
                }
            },
            onDismiss = { adding = false },
        )
    }
}

private fun remove(name: String) = updateSettings { s -> s.copy(filteredSubreddits = s.filteredSubreddits - name) }
