package lo.cafe.winston.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import lo.cafe.winston.BuildConfig
import lo.cafe.winston.R
import lo.cafe.winston.ui.LocalAppUi

private const val LO_CAFE = "https://lo.cafe"
private const val DISCORD = "https://discord.gg/Jw3Syb3nrz"
private const val PATREON = "https://patreon.com/user?u=93745105"
private const val SOURCE = "https://github.com/lo-cafe/winston"

/** Port of `AboutPanel`. */
@Composable
fun AboutPanel() {
    val context = LocalContext.current
    val appUi = LocalAppUi.current
    fun open(url: String) = appUi.openBrowser(context, url)

    SettingsPage("About") {
        SettingsSection(dividerIndent = IconRowIndent) {
            row {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Image(painterResource(R.drawable.winston_no_bg), contentDescription = null, modifier = Modifier.size(48.dp))
                        Column {
                            Text("Winston", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "Beta v${BuildConfig.VERSION_NAME} Build ${BuildConfig.VERSION_CODE}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text("Winston is developed by the lo.cafe team, a group of friends making amazing software together.")
                }
            }
            row { LinkRow("Visit lo.cafe Website", Icons.Filled.LocalCafe, TileColors.Brown) { open(LO_CAFE) } }
            row { LinkRow("Join the Discord Server", Icons.Filled.Forum, TileColors.Indigo) { open(DISCORD) } }
            row { LinkRow("Support our Work!", Icons.Filled.Favorite, TileColors.Pink) { open(PATREON) } }
        }
        SettingsSection(dividerIndent = IconRowIndent) {
            row {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Winston is a free and open source software, therefore it isn't against Reddit's policies.")
                    Text(
                        "This is the Android port of Winston. Like the original iOS app, it's licensed under the GPL-3.0.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            row { LinkRow("Check out Winston's Source Code", Icons.Filled.Code, TileColors.Gray) { open(SOURCE) } }
        }
    }
}

@Composable
private fun LinkRow(title: String, icon: ImageVector, tint: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    ActionRow(
        title = title,
        icon = icon,
        tint = tint,
        trailing = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp)) },
        onClick = onClick,
    )
}

private data class Faq(val icon: ImageVector, val question: String, val answer: String)

private val faqs = listOf(
    Faq(
        Icons.Filled.Inventory2,
        "What does the Box Icon do?",
        "Save posts in the Posts Box to be read later. These will live in Winston and wont be synced to Reddit.",
    ),
    Faq(
        Icons.Filled.Link,
        "Can Reddit links open in Winston?",
        "Yes! Open Android's **Settings › Apps › Winston › Open by default**, tap **Add link** and pick the Reddit addresses. You can also share any Reddit link to Winston.",
    ),
    Faq(
        Icons.Filled.Gavel,
        "Is Winston against Reddit's TOS?",
        "Actually **not**, even though Reddit doesn't like it, accordingly to the TOS, the API limits are only applicable when there are profit involved. Winston is open source and free, and it works just like any bot in the internet: by allowing you to use your own API key the way you like it, the way it was supposed to be.",
    ),
    Faq(
        Icons.Filled.PhoneAndroid,
        "Is this the official app?",
        "This is an Android port of [Winston for iOS](https://github.com/lo-cafe/winston), built from its open source code. It works the same way: you bring your own API key, and it only lives on your device.",
    ),
    Faq(
        Icons.Filled.Shield,
        "What if Reddit takes Winston down?",
        "Then we'll release another version which uses our own single API key (it won't require any of you to enter your own anymore) and allow you to recharge your account and use it however you like. That's what Reddit wants at the end, but our bet is that Reddit won't find a way to take Winston down because the previously mentioned similarity with a bot in the technical manners.",
    ),
    Faq(
        Icons.Filled.Pets,
        "Who are you?",
        "We're lo.cafe, a group of friends (Igor (me), Ernesto, Laís, Oeste (teenager cat) and Bidu(old cat)) that produces amazing software together. We made lo-rain, an app that makes it rain over your desktop on MacOS, we're making a game and many other crazy stuff. [Check our website!](https://lo.cafe)",
    ),
)

/** Port of `FAQPanel`, with the iOS-only answers (Safari extension, App Store) replaced by Android ones. */
@Composable
fun FaqPanel() {
    val context = LocalContext.current
    SettingsPage("Frequently Asked Questions") {
        SettingsSection {
            faqs.forEach { faq ->
                row(key = faq.question) { FaqItem(faq) }
            }
        }
        if (Build.VERSION.SDK_INT >= 31) {
            SettingsSection(dividerIndent = IconRowIndent) {
                row {
                    ActionRow("Open link settings", Icons.Filled.Link, subtitle = "Choose which links open in Winston") {
                        val pkg = "package:${context.packageName}".toUri()
                        try {
                            context.startActivity(Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, pkg))
                        } catch (_: ActivityNotFoundException) {
                            runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FaqItem(faq: Faq) {
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(faq.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(faq.question, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        }
        MarkdownText(faq.answer, style = MaterialTheme.typography.bodyMedium)
    }
}
