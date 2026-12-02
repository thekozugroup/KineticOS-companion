package com.kineticos.companion.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kineticos.companion.ble.rpc.RemoteFile
import com.kineticos.companion.ui.components.EmptyMessage
import com.kineticos.companion.ui.components.Group
import com.kineticos.companion.ui.components.PrimaryButton
import com.kineticos.companion.ui.components.ScreenScaffold
import com.kineticos.companion.ui.components.SectionLabel
import com.kineticos.companion.ui.components.StatusChip
import com.kineticos.companion.ui.components.Tone
import com.kineticos.companion.ui.model.CompanionActions
import com.kineticos.companion.ui.model.CompanionState
import com.kineticos.companion.ui.model.FolderSummary
import com.kineticos.companion.ui.model.LinkState
import com.kineticos.companion.ui.model.Transfer
import com.kineticos.companion.ui.model.formatBytes
import com.kineticos.companion.ui.theme.StatusColors

@Composable
fun FilesScreen(state: CompanionState, actions: CompanionActions, modifier: Modifier = Modifier) {
    val files = state.files
    val connected = state.link == LinkState.Connected
    val folder = files.openFolder?.takeIf { connected }
    var renaming by remember { mutableStateOf<RemoteFile?>(null) }
    var deleting by remember { mutableStateOf<RemoteFile?>(null) }

    ScreenScaffold(
        title = folder?.name ?: "Files",
        modifier = modifier,
        leading = folder?.let {
            {
                IconButton(onClick = actions::closeFolder) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to folders")
                }
            }
        },
        status = {
            val device = state.device
            when {
                !connected -> LinkChip(state.link)
                folder != null -> StatusChip("${files.entries.size} files", Tone.Idle)
                device != null -> StatusChip("${formatBytes(device.storageFreeBytes)} free", Tone.Idle)
            }
        },
        bottom = if (!connected) {
            { PrimaryButton(if (state.link == LinkState.Connecting) "Connecting…" else "Connect", actions::connect,
                enabled = state.link != LinkState.Connecting) }
        } else null,
    ) {
        if (!connected) {
            EmptyMessage("Files are on the device", "Connect to browse and tidy the microSD from this phone.")
            return@ScreenScaffold
        }
        if (folder == null) {
            Group(rows = files.folders.map { f -> { FolderRow(f) { actions.openFolder(f) } } })
        } else if (files.entries.isEmpty()) {
            EmptyMessage("Nothing here yet", "Files you save on the device appear here.")
        } else {
            Group(rows = files.entries.map { file ->
                {
                    FileRow(
                        file,
                        onRename = { renaming = file },
                        onShare = { actions.share(file) },
                        onDelete = { deleting = file },
                    )
                }
            })
        }
        if (files.transfers.isNotEmpty()) {
            Column {
                SectionLabel("Transfers")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    files.transfers.forEach { TransferChip(it) }
                }
            }
        }
    }

    renaming?.let { file ->
        var name by remember(file) { mutableStateOf(file.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && name != file.name, onClick = {
                    actions.rename(file, name.trim()); renaming = null
                }) { Text("Rename") }
            },
            dismissButton = { TextButton({ renaming = null }) { Text("Cancel") } },
        )
    }
    deleting?.let { file ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${file.name}?") },
            text = { Text("It is removed from the device's microSD. This cannot be undone.") },
            confirmButton = {
                TextButton({ actions.delete(file); deleting = null }) { Text("Delete", color = StatusColors.Bad) }
            },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun FolderRow(folder: FolderSummary, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(folder.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        folder.count?.let {
            Text("$it", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

@Composable
private fun FileRow(file: RemoteFile, onRename: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(file.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${formatBytes(file.sizeBytes)} · md5 ${file.md5.take(8)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val tint = MaterialTheme.colorScheme.onSurfaceVariant
        IconButton(onRename) { Icon(Icons.Filled.Edit, "Rename ${file.name}", tint = tint) }
        IconButton(onShare) { Icon(Icons.Filled.Share, "Share ${file.name}", tint = tint) }
        IconButton(onDelete) { Icon(Icons.Filled.Delete, "Delete ${file.name}", tint = tint) }
    }
}

/** Square chip naming the file and where its transfer stands; finishes on the md5 result. */
@Composable
fun TransferChip(transfer: Transfer, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            transfer.fileName,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(12.dp))
        when (transfer.status) {
            Transfer.Status.InProgress -> StatusChip("${(transfer.progress * 100).toInt()}%", Tone.Busy)
            Transfer.Status.Verifying -> StatusChip("Checking md5", Tone.Busy)
            Transfer.Status.Verified -> StatusChip("md5 verified", Tone.Good)
            Transfer.Status.Mismatch -> StatusChip("md5 mismatch", Tone.Bad)
        }
    }
}
