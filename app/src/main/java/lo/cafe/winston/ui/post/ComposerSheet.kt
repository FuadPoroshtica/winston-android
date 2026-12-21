package lo.cafe.winston.ui.post

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.ui.ComposerRequest
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.adaptive.FoldSideSheet
import lo.cafe.winston.ui.adaptive.rememberDetailSideInsets
import lo.cafe.winston.ui.markdown.MarkdownPreviewText
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.WColors

private val placeholders = listOf(
    "Say what again, SAY WHAT AGAIN! I dare you, I double dare you...",
    "Look, I get your point, but if we put a ruler in the horizon...",
    "Yesterday I found a horse in my room, then...",
    "This is the best placeholder you'll find...",
    "When you get to Hell, John, tell them Daisy sent you.",
    "I have a dream that one day this nation will rise up...",
    "It's gonna change the world for good. After years we finally found...",
    "The cosmos is within us. We are made of star-stuff. We are...",
    "I like the way you die, boy...",
    "— Don’t you hate that?\n— What?\n— Uncomfortable silences...",
    "All we have to decide is what to do with the time that is given us...",
    "FLY, YOU FOOLS! ...yes, it's fly, not run...",
    "Winston, I mean, Houston, we have a problem!...",
    "I would have gone with you to the end, into the very fires of mordor...",
)

/**
 * Port of `ReplyModal`: reply to a post/comment or edit a comment. Drafts are saved locally 0.5s after typing
 * stops and restored next time; closing with the chevron keeps the draft, the trash discards it.
 */
@Composable
fun ComposerSheet(request: ComposerRequest, onDismiss: () -> Unit) {
    val appUi = LocalAppUi.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by remember(request) { mutableStateOf(request.initialText) }
    var sending by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val placeholder = remember(request) { placeholders.random() }
    val draftKey = request.targetFullname
    // On an unfolded foldable the sheet stays beside the fold, over the page being replied to.
    val sideInsets = rememberDetailSideInsets(LocalAppSettings.current.adaptive)

    LaunchedEffect(request) {
        if (!request.editing) {
            appContainer.drafts.load(draftKey)?.takeIf { it.isNotBlank() }?.let { text = it }
        }
        snapshotFlow { text }.drop(1).debounce(500).collect { value ->
            if (!request.editing) {
                if (value.isBlank()) appContainer.drafts.delete(draftKey) else appContainer.drafts.save(draftKey, value)
            }
        }
    }

    suspend fun hideSheet() {
        if (sideInsets == null) sheetState.hide()
    }

    fun close() {
        scope.launch {
            if (!request.editing && text.isBlank()) appContainer.drafts.delete(draftKey)
            hideSheet()
            onDismiss()
        }
    }

    fun send() {
        val body = text.trim()
        if (body.isEmpty() || sending) return
        sending = true
        scope.launch {
            try {
                if (request.editing) {
                    appContainer.api.edit(request.targetFullname, body)
                    request.onEdited(body)
                    appUi.message("Comment updated")
                } else {
                    val created = appContainer.api.reply(request.targetFullname, body)
                    appContainer.drafts.delete(draftKey)
                    request.onDone(created)
                    appUi.message("Reply sent")
                }
                hideSheet()
                onDismiss()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                appUi.message(e.message ?: "Couldn't send", long = true)
            } finally {
                sending = false
            }
        }
    }

    val sheetContent: @Composable ColumnScope.() -> Unit = {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (request.editing) "Editing" else "Replying",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                FilledIconButton(
                    onClick = { confirmDiscard = true },
                    enabled = text.isNotEmpty() && !sending,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = WColors.Red.copy(alpha = 0.15f), contentColor = WColors.Red),
                ) { Icon(Icons.Filled.Delete, contentDescription = "Discard") }
                FilledIconButton(
                    onClick = { close() },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), contentColor = MaterialTheme.colorScheme.onSurface),
                ) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Close and keep draft") }
            }
            if (!request.editing && request.quote != null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                        .padding(12.dp),
                ) {
                    request.quoteAuthor?.let {
                        Text("u/$it", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.alpha(0.7f))
                    }
                    MarkdownPreviewText(request.quote, MaterialTheme.typography.bodyMedium, maxLines = 4)
                }
            }
            TextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(placeholder, modifier = Modifier.alpha(0.6f), maxLines = 4, overflow = TextOverflow.Ellipsis) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            )
            Button(
                onClick = { send() },
                enabled = text.isNotBlank() && !sending,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = WColors.Blue, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                if (sending) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    Spacer(Modifier.size(8.dp))
                    Text(if (request.editing) "Updating..." else "Commenting...")
                } else {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(if (request.editing) "Update comment" else "Send", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    if (sideInsets != null) {
        FoldSideSheet(sideInsets, onDismissRequest = { close() }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, content = sheetContent)
    } else {
        ModalBottomSheet(
            onDismissRequest = { close() },
            sheetState = sheetState,
            dragHandle = null,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            content = sheetContent,
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Are you sure you wanna discard?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    text = ""
                    scope.launch {
                        appContainer.drafts.delete(draftKey)
                        hideSheet()
                        onDismiss()
                    }
                }) { Text("Yes", color = WColors.Red) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Cancel") } },
        )
    }
}
