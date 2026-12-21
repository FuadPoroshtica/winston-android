package lo.cafe.winston.ui.user

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Port of `DataBlock`: an accent icon over a label and a value, on the list-row colour with 20dp corners. When
 * [onClick] is set it acts as a toggle (the profile karma blocks filter the activity list) and [selected] tints it
 * with the accent, like the iOS overlay.
 */
@Composable
fun DataBlock(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val bg by animateColorAsState(
        if (selected) colors.primary.copy(alpha = 0.2f).compositeOver(colors.surfaceVariant) else colors.surfaceVariant,
        label = "dataBlockBg",
    )
    val toggle = if (onClick != null) {
        Modifier.selectable(selected = selected, role = Role.Tab, onClick = onClick)
    } else {
        Modifier
    }
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .then(toggle)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(22.dp))
        Text(
            label,
            fontSize = 14.sp,
            color = colors.onSurface.copy(alpha = 0.75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center)
    }
}
