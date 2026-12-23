package co.quantyr.clipit.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.quantyr.clipit.R

/** Gap between rows of one group. */
val GroupGap = 2.dp

/** Rows of a group share one outline: large outer corners, small inner ones. */
@Composable
fun groupShape(index: Int, count: Int): Shape {
    val outer = MaterialTheme.shapes.large
    val inner = MaterialTheme.shapes.extraSmall
    val top: CornerSize = if (index == 0) outer.topStart else inner.topStart
    val bottom: CornerSize = if (index == count - 1) outer.bottomStart else inner.bottomStart
    return outer.copy(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) = Text(
    text,
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.primary,
    modifier = modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
)

@Composable
fun SupportingText(text: String, modifier: Modifier = Modifier) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier.padding(horizontal = 4.dp),
)

@Composable
fun StatusDot(color: Color) = Box(Modifier.size(8.dp).background(color, CircleShape))

@Composable
fun IconBadge(@DrawableRes icon: Int, container: Color, content: Color) = Box(
    Modifier.size(40.dp).background(container, CircleShape),
    contentAlignment = Alignment.Center,
) { Icon(painterResource(icon), null, tint = content) }

/** A Material list row on a grouped surface. With large text, [action] moves below the text to leave it room. */
@Composable
fun GroupRow(
    title: String,
    shape: Shape,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    titleColor: Color = Color.Unspecified,
    statusColor: Color? = null,
    leading: (@Composable () -> Unit)? = null,
    badge: String? = null,
    action: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val stacked = LocalDensity.current.fontScale >= 1.5f
    Surface(modifier.fillMaxWidth(), shape = shape, color = groupColor) {
        Row(
            Modifier.heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(16.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = titleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (badge != null) Text(
                        badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.shapes.small)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                if (supporting != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    if (statusColor != null) {
                        StatusDot(statusColor)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (stacked) action?.invoke()
            }
            Spacer(Modifier.width(8.dp))
            if (!stacked) action?.invoke()
            trailing?.invoke()
        }
    }
}

/** A row that opens something. */
@Composable
fun LinkRow(
    title: String,
    shape: Shape,
    onClick: () -> Unit,
    supporting: String? = null,
    badge: String? = null,
    leading: (@Composable () -> Unit)? = null,
) = GroupRow(
    title, shape,
    // Clip first so the ripple follows the row's corners.
    modifier = Modifier.clip(shape).clickable(role = Role.Button, onClick = onClick),
    supporting = supporting,
    badge = badge,
    leading = leading,
    trailing = {
        Icon(
            painterResource(R.drawable.md_chevron_right), null, Modifier.padding(end = 4.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    },
)

/** The whole row toggles, and TalkBack reads the switch with its label. */
@Composable
fun SwitchRow(title: String, supporting: String?, checked: Boolean, shape: Shape, onChange: (Boolean) -> Unit) = GroupRow(
    title, shape,
    modifier = Modifier.clip(shape).toggleable(checked, role = Role.Switch, onValueChange = onChange),
    supporting = supporting,
    trailing = { Switch(checked = checked, onCheckedChange = null, modifier = Modifier.padding(end = 8.dp)) },
)
