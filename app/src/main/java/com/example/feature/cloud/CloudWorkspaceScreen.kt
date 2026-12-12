package com.example.feature.cloud

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.cloud.SharedFolder
import com.example.ui.theme.MonoLabelStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CloudWorkspaceScreen(
    userEmail: String,
    userName: String,
    viewModel: CloudWorkspaceViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var activeTab by remember { mutableIntStateOf(0) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showInviteDialogFor by remember { mutableStateOf<SharedFolder?>(null) }
    var showPostEntryDialogFor by remember { mutableStateOf<SharedFolder?>(null) }
    var showCreateLinkDialog by remember { mutableStateOf(false) }
    var showOpenLinkDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = activeTab == 1 && uiState.selectedFolder != null) {
        viewModel.selectSharedFolder(null)
    }

    LaunchedEffect(uiState.statusMessage) {
        uiState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatus()
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Cloud Workspace", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "$userName • $userEmail",
                        style = MonoLabelStyle,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = { signOutCloud(credentialManager, scope) },
                    modifier = Modifier.testTag("cloud_signout_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, "Sign out")
                }
            }

            TabRow(selectedTabIndex = activeTab) {
                Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("Sync Vault") })
                Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("Shared") })
                Tab(selected = activeTab == 2, onClick = { activeTab = 2 }, text = { Text("Links") })
            }

            when (activeTab) {
                0 -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = viewModel::syncAllDocumentsNow,
                                enabled = !uiState.isSyncingNow,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("cloud_sync_now_btn")
                            ) {
                                if (uiState.isSyncingNow) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                } else {
                                    Icon(Icons.Filled.CloudUpload, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text("Sync ${uiState.localDocuments.size} Doc(s)")
                            }
                            OutlinedButton(
                                onClick = viewModel::enqueueBackgroundSync,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("cloud_bg_sync_btn")
                            ) {
                                Icon(Icons.Filled.Schedule, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Auto")
                            }
                        }

                        when (val st = uiState.syncedState) {
                            is CloudListState.Loading -> CircularProgressIndicator()
                            is CloudListState.Error -> Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(st.message, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                            }
                            is CloudListState.Success -> {
                                if (st.data.isEmpty()) {
                                    Text(
                                        "No cloud records yet. Tap Sync above to back up your local Vault metadata to Firestore.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(st.data, key = { it.id }) { doc ->
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = MaterialTheme.colorScheme.surface,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(doc.title, style = MaterialTheme.typography.titleMedium)
                                                        Text(
                                                            "${doc.pageCount}p • ${Formatter.formatShortFileSize(context, doc.totalSizeBytes)}",
                                                            style = MonoLabelStyle,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                        doc.ocrPreview?.let { preview ->
                                                            Text(
                                                                preview.take(90),
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    }
                                                    IconButton(onClick = { viewModel.deleteSyncedDocument(doc.id) }) {
                                                        Icon(Icons.Filled.DeleteOutline, "Remove from cloud", tint = MaterialTheme.colorScheme.error)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    val activeFolder = uiState.selectedFolder
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (activeFolder == null) {
                            Button(
                                onClick = { showCreateFolderDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("cloud_new_shared_folder_btn")
                            ) {
                                Icon(Icons.Filled.FolderShared, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("New Shared Collaboration Folder")
                            }

                            when (val st = uiState.foldersState) {
                                is CloudListState.Loading -> CircularProgressIndicator()
                                is CloudListState.Error -> Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                                    Text(st.message, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                                }
                                is CloudListState.Success -> {
                                    if (st.data.isEmpty()) {
                                        Text("No shared folders yet. Create one to collaborate with teammates.")
                                    } else {
                                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(st.data, key = { it.id }) { folder ->
                                                Surface(
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = MaterialTheme.colorScheme.surface,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                                                        .clickable { viewModel.selectSharedFolder(folder.id) }
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(14.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(folder.name, style = MaterialTheme.typography.titleMedium)
                                                            Text(
                                                                "${folder.permission.uppercase()} • ${folder.memberUids.size} member(s) • ${folder.documentCount} entries",
                                                                style = MonoLabelStyle,
                                                                color = MaterialTheme.colorScheme.primary
                                                            )
                                                        }
                                                        IconButton(onClick = { showInviteDialogFor = folder }) {
                                                            Icon(Icons.Filled.PersonAdd, "Invite member")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IconButton(onClick = { viewModel.selectSharedFolder(null) }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to shared folders")
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(activeFolder.name, style = MaterialTheme.typography.titleLarge)
                                    Text("Permission: ${activeFolder.permission}", style = MonoLabelStyle)
                                }
                                Button(onClick = { showPostEntryDialogFor = activeFolder }) {
                                    Icon(Icons.Filled.Add, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Share Note")
                                }
                            }

                            when (val st = uiState.activeFolderEntriesState) {
                                is CloudListState.Loading -> CircularProgressIndicator()
                                is CloudListState.Error -> Text(st.message, color = MaterialTheme.colorScheme.error)
                                is CloudListState.Success -> {
                                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(st.data, key = { it.id }) { entry ->
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(entry.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                    Text(entry.commentText, style = MaterialTheme.typography.bodyMedium)
                                                    Text(
                                                        "By ${entry.authorName} • ${entry.pageCount}p",
                                                        style = MonoLabelStyle,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { showCreateLinkDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("cloud_create_link_btn")
                            ) {
                                Icon(Icons.Filled.Link, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Create Link")
                            }
                            OutlinedButton(
                                onClick = { showOpenLinkDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("cloud_open_link_btn")
                            ) {
                                Icon(Icons.Filled.LockOpen, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Unlock Link")
                            }
                        }

                        when (val st = uiState.shareLinksState) {
                            is CloudListState.Loading -> CircularProgressIndicator()
                            is CloudListState.Error -> Text(st.message, color = MaterialTheme.colorScheme.error)
                            is CloudListState.Success -> {
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(st.data, key = { it.id }) { link ->
                                        val expText = remember(link.expiresAtEpochMs) {
                                            SimpleDateFormat("MMM dd HH:mm", Locale.getDefault()).format(Date(link.expiresAtEpochMs))
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(link.documentTitle, style = MaterialTheme.typography.titleMedium)
                                                    Text("ID: ${link.id}", style = MonoLabelStyle, color = MaterialTheme.colorScheme.primary)
                                                    Text("Expires: $expText", style = MonoLabelStyle)
                                                }
                                                IconButton(onClick = { viewModel.deleteShareLink(link.id) }) {
                                                    Icon(Icons.Filled.DeleteOutline, "Revoke link", tint = MaterialTheme.colorScheme.error)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateFolderDialog) {
        var name by remember { mutableStateOf("") }
        var permission by remember { mutableStateOf("comment") }
        var uidInput by remember { mutableStateOf("") }
        var emailInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text("Create Shared Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Folder Name") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = permission == "comment", onClick = { permission = "comment" }, label = { Text("Comment") })
                        FilterChip(selected = permission == "view", onClick = { permission = "view" }, label = { Text("View Only") })
                    }
                    OutlinedTextField(value = uidInput, onValueChange = { uidInput = it }, label = { Text("Collaborator UID (optional)") }, singleLine = true)
                    OutlinedTextField(value = emailInput, onValueChange = { emailInput = it }, label = { Text("Collaborator Email (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createSharedFolder(name, permission, uidInput, emailInput)
                        showCreateFolderDialog = false
                    },
                    enabled = name.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateFolderDialog = false }) { Text("Cancel") } }
        )
    }

    showInviteDialogFor?.let { folder ->
        var uid by remember { mutableStateOf("") }
        var email by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showInviteDialogFor = null },
            title = { Text("Invite to ${folder.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = uid, onValueChange = { uid = it }, label = { Text("Collaborator Firebase UID") }, singleLine = true)
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Collaborator Email") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addCollaborator(folder, uid, email)
                        showInviteDialogFor = null
                    },
                    enabled = uid.isNotBlank()
                ) { Text("Invite") }
            },
            dismissButton = { TextButton(onClick = { showInviteDialogFor = null }) { Text("Cancel") } }
        )
    }

    showPostEntryDialogFor?.let { folder ->
        var title by remember { mutableStateOf("") }
        var comment by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPostEntryDialogFor = null },
            title = { Text("Share Document Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Document Title") }, singleLine = true)
                    OutlinedTextField(value = comment, onValueChange = { comment = it }, label = { Text("Summary / Review Note") }, minLines = 2)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addFolderEntry(folder, title, comment, 1)
                        showPostEntryDialogFor = null
                    },
                    enabled = title.isNotBlank() && comment.isNotBlank()
                ) { Text("Post") }
            },
            dismissButton = { TextButton(onClick = { showPostEntryDialogFor = null }) { Text("Cancel") } }
        )
    }

    if (showCreateLinkDialog) {
        var docTitle by remember { mutableStateOf(uiState.localDocuments.firstOrNull()?.document?.title ?: "Shared Scan") }
        var summary by remember { mutableStateOf("") }
        var passcode by remember { mutableStateOf("") }
        var ttlHours by remember { mutableLongStateOf(24L) }
        AlertDialog(
            onDismissRequest = { showCreateLinkDialog = false },
            title = { Text("Create Expiring Password Link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = docTitle, onValueChange = { docTitle = it }, label = { Text("Document Title") }, singleLine = true)
                    OutlinedTextField(value = summary, onValueChange = { summary = it }, label = { Text("Shared Content / Summary") }, minLines = 2)
                    OutlinedTextField(value = passcode, onValueChange = { passcode = it }, label = { Text("Passcode (min 4 chars)") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1L to "1h", 24L to "24h", 168L to "7d").forEach { (h, label) ->
                            FilterChip(selected = ttlHours == h, onClick = { ttlHours = h }, label = { Text(label) })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createShareLink(docTitle, summary, passcode, ttlHours)
                        showCreateLinkDialog = false
                    },
                    enabled = docTitle.isNotBlank() && summary.isNotBlank() && passcode.length >= 4
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateLinkDialog = false }) { Text("Cancel") } }
        )
    }

    if (showOpenLinkDialog) {
        var linkId by remember { mutableStateOf("") }
        var passcode by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showOpenLinkDialog = false },
            title = { Text("Unlock Expiring Share Link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = linkId, onValueChange = { linkId = it }, label = { Text("Share Link ID") }, singleLine = true)
                    OutlinedTextField(value = passcode, onValueChange = { passcode = it }, label = { Text("Passcode") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.verifyShareLink(linkId, passcode)
                        showOpenLinkDialog = false
                    },
                    enabled = linkId.isNotBlank() && passcode.isNotBlank()
                ) { Text("Unlock") }
            },
            dismissButton = { TextButton(onClick = { showOpenLinkDialog = false }) { Text("Cancel") } }
        )
    }

    uiState.unlockedLink?.let { link ->
        AlertDialog(
            onDismissRequest = viewModel::dismissUnlockedLink,
            title = { Text(link.documentTitle) },
            text = { Text(link.summaryText) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissUnlockedLink) { Text("Close") }
            }
        )
    }
}
