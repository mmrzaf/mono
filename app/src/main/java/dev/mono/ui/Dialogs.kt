package dev.mono.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mono.R
import dev.mono.core.Playlist

/** Asks for a playlist name. Saving is disabled for blank names and names another playlist has. */
@Composable
fun NameDialog(
    initial: String,
    taken: (String) -> Boolean,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    // A rename starts with the cursor after the old name.
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val name = field.text
    val focus = remember { FocusRequester() }
    val clash = name.isNotBlank() && taken(name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.playlist_name)) },
        text = {
            OutlinedTextField(
                field,
                { field = it },
                Modifier.focusRequester(focus),
                singleLine = true,
                isError = clash,
                supportingText =
                    if (clash) ({ Text(stringResource(R.string.playlist_exists)) }) else null,
            )
            // The dialog is a window of its own, so only its content knows when the field exists.
            LaunchedEffect(Unit) { focus.requestFocus() }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank() && !clash) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/**
 * Puts [ids] in a playlist the listener picks or names. The first playlist is named right away,
 * because there is nothing to pick from.
 */
@Composable
fun AddToPlaylist(
    ids: List<Long>,
    playlists: List<Playlist>,
    nameTaken: (String) -> Boolean,
    onCreate: (String) -> Unit,
    onAdd: (Playlist) -> Unit,
    onDismiss: () -> Unit,
) {
    var naming by remember { mutableStateOf(playlists.isEmpty()) }
    if (naming) NameDialog("", nameTaken, onCreate, onDismiss)
    else PlaylistPicker(ids, playlists, onAdd, onNew = { naming = true }, onDismiss = onDismiss)
}

@Composable
private fun PlaylistPicker(
    ids: List<Long>,
    playlists: List<Playlist>,
    onPick: (Playlist) -> Unit,
    onNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_to_playlist)) },
        text = {
            LazyColumn {
                item(key = "new") {
                    PickerRow(onNew) {
                        Text(
                            stringResource(R.string.new_playlist),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                items(playlists, key = { it.id }) { playlist ->
                    val complete =
                        remember(playlist, ids) { playlist.songIds.toHashSet().containsAll(ids) }
                    PickerRow({ onPick(playlist) }, enabled = !complete) {
                        BidiText(
                            playlist.name,
                            Modifier.weight(1f),
                            // Dialog text is muted, which here means there is nothing to add.
                            color =
                                if (complete) Color.Unspecified
                                else MaterialTheme.colorScheme.onSurface,
                        )
                        if (complete)
                            Icon(
                                Icons.Rounded.Check,
                                stringResource(R.string.already_added),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        else Text(playlist.songIds.size.toString(), fontSize = 14.sp)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun PickerRow(
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled, onClick = onClick).heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** A destructive confirmation. [confirm] names the action and is drawn in the error color. */
@Composable
fun ConfirmDialog(message: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirm, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
