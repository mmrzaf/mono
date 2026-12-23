package dev.mono.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import dev.mono.Message
import dev.mono.Mono
import dev.mono.R
import dev.mono.core.Song

/** Where text starts, on every screen of lists. */
val KEYLINE = 18.dp

/** The space beside a button at the edge of the screen that puts its icon on the [KEYLINE]. */
val ICON_EDGE = 6.dp

/** Android refuses a message much larger than this many file addresses. */
private const val SHARE_LIMIT = 300

@Composable
fun IconAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(onClick, modifier, enabled) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) tint else tint.copy(alpha = .38f),
        )
    }
}

/**
 * Text whose direction follows its own letters, so Persian and Arabic names read correctly. Every
 * line still starts at the left edge, like the rest of the English interface.
 */
@Composable
fun BidiText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    maxLines: Int = 1,
) {
    Text(
        text,
        modifier,
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = style.copy(textDirection = TextDirection.Content, textAlign = TextAlign.Left),
    )
}

@Composable
fun AddToPlaylistButton(enabled: Boolean = true, onClick: () -> Unit) =
    IconAction(
        Icons.AutoMirrored.Rounded.PlaylistAdd,
        stringResource(R.string.add_to_playlist),
        enabled = enabled,
        onClick = onClick,
    )

class MenuEntry(val label: String, val destructive: Boolean = false, val onClick: () -> Unit)

@Composable
fun OverflowMenu(entries: List<MenuEntry>, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconAction(Icons.Rounded.MoreVert, stringResource(R.string.more)) { open = true }
        DropdownMenu(open, { open = false }) {
            entries.forEach { entry ->
                DropdownMenuItem(
                    text = {
                        Text(
                            entry.label,
                            color =
                                if (entry.destructive) MaterialTheme.colorScheme.error
                                else Color.Unspecified,
                        )
                    },
                    onClick = {
                        open = false
                        entry.onClick()
                    },
                )
            }
        }
    }
}

/** A button that shows its current value and opens a menu of [options]. */
@Composable
fun <T> ValueButton(
    description: String,
    value: String,
    options: List<T>,
    selected: T?,
    optionLabel: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    onPick: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Box(
            Modifier.heightIn(min = 48.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = "$description: $value"
                    role = Role.DropdownList
                }
                .clickable { open = true },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                value,
                Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        DropdownMenu(open, { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            optionLabel(option),
                            color =
                                if (option == selected) MaterialTheme.colorScheme.primary
                                else Color.Unspecified,
                        )
                    },
                    trailingIcon =
                        if (option == selected)
                            ({
                                Icon(
                                    Icons.Rounded.Check,
                                    stringResource(R.string.current_choice),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            })
                        else null,
                    onClick = {
                        open = false
                        onPick(option)
                    },
                )
            }
        }
    }
}

/** A quantity string, resolved against the current configuration. */
@Composable
fun plural(@androidx.annotation.PluralsRes id: Int, count: Int, vararg args: Any): String =
    LocalContext.current.resources.getQuantityString(id, count, *args)

/** Offers the songs' files to another app through the system chooser. */
fun share(context: Context, songs: List<Song>) {
    if (songs.isEmpty()) return
    if (songs.size > SHARE_LIMIT) {
        val notices = (context.applicationContext as Mono).container.notices
        notices.post(Message.plural(R.plurals.share_limit, SHARE_LIMIT, SHARE_LIMIT))
        return
    }
    val streams = ArrayList(songs.map { it.uri.toUri() })
    val send =
        Intent(if (streams.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = "audio/mpeg"
            if (streams.size == 1) putExtra(Intent.EXTRA_STREAM, streams.first())
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, streams)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    context.startActivity(Intent.createChooser(send, null))
}
