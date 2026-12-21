package lo.cafe.winston.ui.inbox

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.net.RedditApiException
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.search.friendlyError
import lo.cafe.winston.ui.theme.WColors

/** "u/name", "/u/name", "user/name" → "name"; "r/sub" → "/r/sub" (messages to a subreddit's moderators). */
private fun normalizeRecipient(raw: String): String {
    val s = raw.trim().trimStart('/')
    return when {
        s.startsWith("r/", ignoreCase = true) -> "/r/" + s.substring(2)
        s.startsWith("u/", ignoreCase = true) -> s.substring(2)
        s.startsWith("user/", ignoreCase = true) -> s.substring(5)
        else -> s
    }.trim('/')
}

/**
 * New private message (Android addition; iOS Winston can't compose messages). Styled like the reply composer.
 * [initialTo] pre-fills the recipient when opened from a profile.
 */
@Composable
fun ComposeMessageSheet(onDismiss: () -> Unit, initialTo: String = "") {
    val appUi = LocalAppUi.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var to by rememberSaveable { mutableStateOf(initialTo) }
    var subject by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val recipient = normalizeRecipient(to)
    val canSend = recipient.isNotBlank() && subject.isNotBlank() && body.isNotBlank() && !sending

    fun close() {
        scope.launch {
            sheetState.hide()
            onDismiss()
        }
    }

    fun send() {
        if (!canSend) return
        sending = true
        error = null
        scope.launch {
            try {
                if (!recipient.startsWith("/r/")) {
                    // Reddit answers 200 even for unknown users, so check the recipient first.
                    try {
                        appContainer.api.fetchUser(recipient)
                    } catch (e: RedditApiException) {
                        if (e.code == 404) throw IllegalArgumentException("u/$recipient doesn't exist")
                    }
                }
                appContainer.api.sendMessage(recipient, subject.trim(), body.trim())
                appUi.message(if (recipient.startsWith("/r/")) "Message sent to the moderators" else "Message sent to u/$recipient")
                sheetState.hide()
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                error = e.message
            } catch (e: Exception) {
                error = friendlyError(e, "Couldn't send the message")
            } finally {
                sending = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("New message", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                FilledIconButton(
                    onClick = { close() },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Close") }
            }
            SheetField(
                value = to,
                onValueChange = { to = it; error = null },
                placeholder = "Username",
                prefix = "u/",
                imeAction = ImeAction.Next,
                capitalization = KeyboardCapitalization.None,
            )
            SheetField(value = subject, onValueChange = { subject = it }, placeholder = "Subject", imeAction = ImeAction.Next)
            SheetField(
                value = body,
                onValueChange = { body = it },
                placeholder = "Message",
                singleLine = false,
                modifier = Modifier.heightIn(min = 180.dp, max = 360.dp),
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp) }
            Button(
                onClick = { send() },
                enabled = canSend,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = WColors.Blue, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                if (sending) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    Spacer(Modifier.size(8.dp))
                    Text("Sending...")
                } else {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Send", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun SheetField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    prefix: String? = null,
    singleLine: Boolean = true,
    imeAction: ImeAction = ImeAction.Default,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
) {
    val fill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    TextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder) },
        prefix = prefix?.let { { Text(it) } },
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(capitalization = capitalization, autoCorrectEnabled = capitalization != KeyboardCapitalization.None, imeAction = imeAction),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = fill,
            unfocusedContainerColor = fill,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth(),
    )
}
