package dev.mono.ui

import android.icu.text.RelativeDateTimeFormatter
import android.icu.text.RelativeDateTimeFormatter.AbsoluteUnit
import android.icu.text.RelativeDateTimeFormatter.Direction
import android.icu.text.RelativeDateTimeFormatter.RelativeUnit
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mono.BuildConfig
import dev.mono.R
import dev.mono.core.place
import dev.mono.data.Accent
import dev.mono.data.Access
import dev.mono.data.DarkBackground
import dev.mono.data.Density
import dev.mono.data.MINIMUM_SECONDS
import dev.mono.data.Root
import dev.mono.data.ScanState
import dev.mono.data.Settings
import dev.mono.data.ThemeMode
import java.util.Locale
import kotlin.math.floor

@Composable
fun SettingsScreen(model: LibraryViewModel, settings: Settings, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val roots by model.roots.collectAsStateWithLifecycle(emptyList())
    val scan by model.scan.collectAsStateWithLifecycle()
    val choose =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let(model::addFolder)
        }
    var forgetting by remember { mutableStateOf<Root?>(null) }
    forgetting?.let { root ->
        ConfirmDialog(
            stringResource(R.string.forget_folder_confirm, folderLabel(root.uri)),
            stringResource(R.string.forget_folder),
            onConfirm = {
                model.removeFolder(root)
                forgetting = null
            },
            onDismiss = { forgetting = null },
        )
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(
                Icons.Rounded.Close,
                stringResource(R.string.close_settings),
                onClick = onClose,
            )
            Text(stringResource(R.string.settings), style = MaterialTheme.typography.titleLarge)
        }
        Heading(R.string.music_folders)
        if (roots.isEmpty())
            Text(
                stringResource(R.string.no_folders),
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        roots.forEach { root ->
            FolderRow(
                root,
                onRestore = { choose.launch(root.uri.toUri().asDocument()) },
                onRemove = { forgetting = root },
            )
        }
        Row {
            TextButton({ choose.launch(null) }) { Text(stringResource(R.string.add_folder)) }
            TextButton(model::scanFolders, enabled = roots.isNotEmpty() && scan == ScanState.Idle) {
                Text(stringResource(R.string.rescan))
            }
        }
        Heading(R.string.library)
        Setting(R.string.minimum_length) {
            ValueButton(
                stringResource(R.string.minimum_length),
                seconds(settings.minimumSeconds),
                MINIMUM_SECONDS,
                settings.minimumSeconds,
                { seconds(it) },
                onPick = model::setMinimumSeconds,
            )
        }
        Heading(R.string.appearance)
        Setting(R.string.theme) {
            ValueButton(
                stringResource(R.string.theme),
                stringResource(settings.theme.label()),
                ThemeMode.entries,
                settings.theme,
                { stringResource(it.label()) },
                onPick = model::setTheme,
            )
        }
        Setting(R.string.dark_background) {
            ValueButton(
                stringResource(R.string.dark_background),
                stringResource(settings.darkBackground.label()),
                DarkBackground.entries,
                settings.darkBackground,
                { stringResource(it.label()) },
                onPick = model::setDarkBackground,
            )
        }
        Setting(R.string.accent) {
            ValueButton(
                stringResource(R.string.accent),
                stringResource(settings.accent.label()),
                Accent.entries,
                settings.accent,
                { stringResource(it.label()) },
                onPick = model::setAccent,
            )
        }
        Setting(R.string.density) {
            ValueButton(
                stringResource(R.string.density),
                stringResource(settings.density.label()),
                Density.entries,
                settings.density,
                { stringResource(it.label()) },
                onPick = model::setDensity,
            )
        }
        Text(
            stringResource(R.string.about, BuildConfig.VERSION_NAME),
            Modifier.padding(12.dp).padding(top = 12.dp),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun seconds(value: Int) =
    if (value == 0) stringResource(R.string.no_minimum) else plural(R.plurals.seconds, value, value)

@Composable
private fun Heading(text: Int) {
    Text(
        stringResource(text),
        Modifier.padding(start = 12.dp, top = 20.dp, bottom = 4.dp),
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
    )
}

@Composable
private fun Setting(label: Int, control: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        control()
    }
}

@Composable
private fun FolderRow(root: Root, onRestore: () -> Unit, onRemove: () -> Unit) {
    val lost = root.access != Access.Granted
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            BidiText(folderLabel(root.uri), Modifier.fillMaxWidth(), maxLines = 2)
            val status =
                when {
                    root.access == Access.Revoked -> stringResource(R.string.access_revoked)
                    root.access == Access.Unreadable -> stringResource(R.string.folder_unreadable)
                    root.scannedAt != null ->
                        stringResource(R.string.scanned_at, ago(root.scannedAt))
                    else -> stringResource(R.string.not_scanned)
                }
            Text(
                status,
                fontSize = 13.sp,
                color =
                    if (lost) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (lost) TextButton(onRestore) { Text(stringResource(R.string.restore_access)) }
        IconAction(
            Icons.Rounded.RemoveCircleOutline,
            stringResource(R.string.forget_folder),
            onClick = onRemove,
        )
    }
}

/** How long ago [at] was, in the interface's language whatever the phone's is. */
private fun ago(at: Long): String {
    val formatter = RelativeDateTimeFormatter.getInstance(Locale.ENGLISH)
    val minutes = ((System.currentTimeMillis() - at) / 60_000).toDouble()

    fun last(count: Double, unit: RelativeUnit) =
        formatter.format(floor(count), Direction.LAST, unit)
    return when {
        minutes < 1 -> formatter.format(Direction.PLAIN, AbsoluteUnit.NOW)
        minutes < 60 -> last(minutes, RelativeUnit.MINUTES)
        minutes < 24 * 60 -> last(minutes / 60, RelativeUnit.HOURS)
        else -> last(minutes / (24 * 60), RelativeUnit.DAYS)
    }
}

/** The picker opens at a document, so a tree uri is turned into its root document. */
private fun android.net.Uri.asDocument(): android.net.Uri =
    DocumentsContract.buildDocumentUriUsingTree(this, DocumentsContract.getTreeDocumentId(this))

@Composable
private fun folderLabel(uri: String): String {
    val place =
        runCatching { place(DocumentsContract.getTreeDocumentId(uri.toUri())) }.getOrNull()
            ?: return uri
    val volume =
        if (place.volume == "primary") stringResource(R.string.internal_storage) else place.volume
    return if (place.path.isEmpty()) volume else "$volume · ${place.path}"
}
