package lo.cafe.winston.ui.feed

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewHeadline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.db.CachedFilter
import lo.cafe.winston.ui.post.rememberHaptics
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.WColors
import lo.cafe.winston.ui.theme.parseHex
import lo.cafe.winston.ui.theme.parseHexOrNull

/**
 * Port of `FloatingFeedMenu`: a floating button at the bottom-right of the feed. Long-press (or tap, with
 * "open options on tap") opens it: compact toggle, new filter, and the flair/custom filter chips.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FloatingFeedMenu(vm: FeedViewModel, compact: Boolean, modifier: Modifier = Modifier) {
    val settings = LocalAppSettings.current
    val haptics = rememberHaptics()
    var open by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<FilterEditorState?>(null) }
    val filtersFlow = remember(vm.flairKey) { appContainer.flairs.observe(vm.flairKey) }
    val filters by filtersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val custom = filters.filter { it.type != "flair" }
    val flairs = filters.filter { it.type == "flair" }
    val ordered = custom + flairs // nearest to the button first (row is reversed)
    val active = vm.filter

    BackHandler(open) { open = false }

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            0f to MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                            1f to MaterialTheme.colorScheme.background.copy(alpha = 0.0f),
                            center = androidx.compose.ui.geometry.Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
                            radius = 1400f,
                        ),
                    )
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open = false },
            )
        }
        Column(
            modifier.align(Alignment.BottomEnd).padding(12.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            AnimatedVisibility(open, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(end = 8.dp)) {
                    if (!vm.feedId.startsWith("/")) {
                        SmallFloatingButton(
                            icon = if (compact) Icons.AutoMirrored.Filled.Article else Icons.Filled.ViewHeadline,
                            label = if (compact) "Normal layout" else "Compact layout",
                        ) {
                            haptics.confirm()
                            appContainer.settings.update { s ->
                                s.copy(subredditFeed = s.subredditFeed.copy(compactPerSubreddit = s.subredditFeed.compactPerSubreddit + (vm.settingsKey to !compact)))
                            }
                        }
                    }
                    SmallFloatingButton(icon = Icons.Filled.Add, label = "New filter") {
                        editor = FilterEditorState(null)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (open) {
                    LazyRow(
                        reverseLayout = true,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f, fill = false).widthIn(max = 640.dp),
                    ) {
                        items(ordered, key = { it.type + ":" + it.text }) { f ->
                            FilterChipButton(
                                filter = f,
                                selected = active?.type == f.type && active.text == f.text,
                                onClick = {
                                    haptics.tick()
                                    vm.selectFilter(f)
                                },
                                onLongClick = if (f.type != "flair") ({ editor = FilterEditorState(f) }) else null,
                            )
                        }
                    }
                } else if (active != null) {
                    val f = filters.firstOrNull { it.type == active.type && it.text == active.text }
                    if (f != null) {
                        FilterChipButton(f, selected = true, onClick = { vm.selectFilter(f) }, onLongClick = null)
                    }
                }
                val size by animateDpAsState(if (open) 48.dp else 64.dp, label = "fab")
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .size(size)
                        .shadow(16.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.33f), spotColor = Color.Black.copy(alpha = 0.33f))
                        .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        .clip(CircleShape)
                        .combinedClickable(
                            onClick = {
                                // Like iOS, a plain tap only opens the menu with "open options on tap"; otherwise hold.
                                if (open) {
                                    open = false
                                } else if (settings.subredditFeed.openOptionsOnTap) {
                                    haptics.confirm()
                                    open = true
                                }
                            },
                            onLongClick = {
                                haptics.long()
                                open = !open
                            },
                            onClickLabel = "Feed options",
                        ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (open) Icons.Filled.Close else Icons.Filled.Tune,
                            contentDescription = "Feed options",
                            tint = if (open) WColors.Pink else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
        }
    }

    editor?.let { state ->
        FilterEditorDialog(
            original = state.original,
            onDismiss = { editor = null },
            onSave = { text, color ->
                appContainer.flairs.saveCustomFilter(vm.flairKey, state.original, text, color)
                editor = null
            },
            onDelete = state.original?.let { original ->
                {
                    if (vm.filter?.text == original.text && vm.filter?.type == original.type) vm.filter = null
                    appContainer.flairs.deleteFilter(original)
                    editor = null
                }
            },
        )
    }
}

private data class FilterEditorState(val original: CachedFilter?)

@Composable
private fun SmallFloatingButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
        modifier = Modifier.size(48.dp),
        onClick = onClick,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Port of `FilterButton`: a capsule with a coloured dot that fills the capsule when selected. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilterChipButton(filter: CachedFilter, selected: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    val color = parseHexOrNull(filter.backgroundColor) ?: MaterialTheme.colorScheme.primary
    val contrast = if (color.luminance() > 0.7f) Color.Black.copy(alpha = 0.75f) else Color.White
    Row(
        Modifier
            .height(32.dp)
            .shadow(8.dp, CircleShape)
            .clip(CircleShape)
            .background(if (selected) color else MaterialTheme.colorScheme.surfaceContainerHigh)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!selected) {
            if (filter.type == "search") {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(14.dp), tint = color)
            } else {
                Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            }
        }
        Text(
            filter.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) contrast else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 200.dp),
        )
        if (selected) Icon(Icons.Filled.Close, contentDescription = "Clear filter", modifier = Modifier.size(12.dp), tint = contrast)
    }
}

private val filterSwatches = listOf(
    "0B84FE", "30D158", "FF9F0A", "FF375F", "BF5AF2", "64D2FF", "FFD60A", "5E5CE6", "FF453A", "8E8E93",
)

/** Port of `CustomFilterView`: create or edit a text filter. */
@Composable
private fun FilterEditorDialog(original: CachedFilter?, onDismiss: () -> Unit, onSave: (String, String) -> Unit, onDelete: (() -> Unit)?) {
    var text by remember { mutableStateOf(original?.text.orEmpty()) }
    var color by remember { mutableStateOf(original?.backgroundColor ?: "0B84FE") }
    val changed = text.isNotBlank() && (text != original?.text || color != original.backgroundColor)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (original == null) "New filter" else "Edit filter", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Filter text") },
                    placeholder = { Text("Ex: filter") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("COLOR", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    filterSwatches.take(5).forEach { hex -> Swatch(hex, selected = color.equals(hex, true)) { color = hex } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    filterSwatches.drop(5).forEach { hex -> Swatch(hex, selected = color.equals(hex, true)) { color = hex } }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text.trim(), color) }, enabled = changed) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete", color = WColors.Red) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun Swatch(hex: String, selected: Boolean, onClick: () -> Unit) {
    val c = parseHex(hex)
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(c)
            .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    )
}
