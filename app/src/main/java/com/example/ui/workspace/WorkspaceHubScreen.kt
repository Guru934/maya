package com.example.ui.workspace

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NoteAlt
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.intent.AssistantAction
import com.example.core.intent.DeviceContact
import com.example.data.remote.GoogleWorkspaceRepository
import com.example.data.remote.WorkspaceSnapshot
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope

private data class QuickLauncherItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val appName: String
)

private val WORKSPACE_APPS = listOf(
    QuickLauncherItem("WhatsApp", "Call or Chat", Icons.AutoMirrored.Rounded.Message, "WhatsApp"),
    QuickLauncherItem("Play Store", "Search Apps", Icons.Rounded.Shop, "Play Store"),
    QuickLauncherItem("YouTube", "Search Videos", Icons.Rounded.PlayArrow, "YouTube"),
    QuickLauncherItem("Gmail", "Inbox & Send", Icons.Rounded.Email, "Gmail"),
    QuickLauncherItem("Calendar", "Schedule", Icons.Rounded.CalendarMonth, "Calendar"),
    QuickLauncherItem("Keep Notes", "Quick Capture", Icons.Rounded.NoteAlt, "Keep"),
    QuickLauncherItem("Photos", "Google Photos", Icons.Rounded.PhotoLibrary, "Photos"),
    QuickLauncherItem("Browser", "Search Web", Icons.Rounded.Language, "Chrome")
)

@Composable
fun WorkspaceHubScreen(
    workspaceSnapshot: WorkspaceSnapshot,
    deviceContacts: List<DeviceContact>,
    hasAccessToken: Boolean,
    onWorkspaceTokenObtained: (String) -> Unit,
    onRefreshWorkspace: () -> Unit,
    onRefreshContacts: () -> Unit,
    onExecuteAction: (AssistantAction) -> Unit,
    onSaveKeepNote: (String, String) -> Unit,
    onNavigateBack: (() -> Unit)? = null
) {
    if (onNavigateBack != null) {
        BackHandler { onNavigateBack() }
    }
    val context = LocalContext.current
    var showQuickActionDialog by remember { mutableStateOf<String?>(null) }
    var showContactsRationaleDialog by remember { mutableStateOf(false) }
    var dialogTarget by remember { mutableStateOf("") }
    var dialogBody by remember { mutableStateOf("") }
    var oauthStatusNote by remember { mutableStateOf<String?>(null) }

    val contactsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onRefreshContacts()
    }

    val authIntentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        try {
            val authResult = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(activityResult.data)
            val token = authResult.accessToken
            if (!token.isNullOrBlank()) {
                oauthStatusNote = null
                onWorkspaceTokenObtained(token)
            } else {
                oauthStatusNote = "Authorization completed without access token."
            }
        } catch (e: Exception) {
            Log.w("WorkspaceOAuth", "OAuth consent failed: ${e.message}")
            oauthStatusNote = e.localizedMessage ?: "Workspace authorization cancelled."
        }
    }

    fun requestWorkspaceOAuth() {
        val activity = context as? Activity ?: return
        val scopes = GoogleWorkspaceRepository.WORKSPACE_SCOPES.map { Scope(it) }
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(scopes)
            .build()
        Identity.getAuthorizationClient(activity)
            .authorize(request)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    result.pendingIntent?.intentSender?.let { sender ->
                        authIntentLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    }
                } else {
                    result.accessToken?.let { onWorkspaceTokenObtained(it) }
                }
            }
            .addOnFailureListener { e ->
                oauthStatusNote = e.localizedMessage ?: "Unable to request Workspace OAuth."
            }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (onNavigateBack != null) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("back_to_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back_to_settings),
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = stringResource(R.string.workspace_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                if (hasAccessToken) {
                    IconButton(
                        onClick = onRefreshWorkspace,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.refresh_workspace),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Google Workspace OAuth Connection Card
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        if (workspaceSnapshot.connected) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        RoundedCornerShape(20.dp)
                    )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = if (workspaceSnapshot.connected) MaterialTheme.colorScheme.tertiary
                            else MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (workspaceSnapshot.connected) stringResource(R.string.workspace_connected)
                            else "Google Workspace Live Sync",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Connect Calendar, Gmail, Contacts, Tasks & Drive/Notes for live reads, event creation, and email drafting.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!oauthStatusNote.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = oauthStatusNote.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { requestWorkspaceOAuth() },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("connect_workspace_button")
                        ) {
                            Text(
                                text = if (hasAccessToken) "Re-Sync Google"
                                else stringResource(R.string.connect_workspace),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                val hasContacts = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.READ_CONTACTS
                                ) == PackageManager.PERMISSION_GRANTED
                                if (!hasContacts) {
                                    showContactsRationaleDialog = true
                                } else {
                                    onRefreshContacts()
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Contacts,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Sync Contacts",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Instant App & Search Launchers
        item {
            Text(
                text = stringResource(R.string.quick_apps_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(WORKSPACE_APPS) { item ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .width(126.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                when (item.appName) {
                                    "Play Store", "YouTube", "Chrome", "Keep", "WhatsApp" -> {
                                        dialogTarget = ""
                                        dialogBody = ""
                                        showQuickActionDialog = item.appName
                                    }
                                    else -> onExecuteAction(AssistantAction.OpenApp(item.appName))
                                }
                            }
                            .testTag("launcher_${item.appName.lowercase().replace(" ", "_")}")
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.title,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Device Contacts Quick Dial & WhatsApp
        item {
            Text(
                text = "Local Contacts (${deviceContacts.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        if (deviceContacts.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Tap \"Sync Local Contacts\" above to let Maya dial or WhatsApp contacts privately on-device, or use voice commands directly.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(deviceContacts.take(6)) { contact ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(contact.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                contact.phoneNumber,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                onExecuteAction(
                                    AssistantAction.CallContact(contact.name, contact.phoneNumber)
                                )
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = "Call ${contact.name}",
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                        }
                        IconButton(
                            onClick = {
                                onExecuteAction(
                                    AssistantAction.WhatsAppMessage(contact.name, "Hi ${contact.name}!")
                                )
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Message,
                                contentDescription = "WhatsApp ${contact.name}",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // Live Workspace Calendar Events
        if (workspaceSnapshot.events.isNotEmpty()) {
            item {
                Text(
                    text = "Upcoming Calendar (${workspaceSnapshot.events.size})",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            items(workspaceSnapshot.events) { event ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(event.summary, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = event.startTime,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Live Gmail Summaries
        if (workspaceSnapshot.emails.isNotEmpty()) {
            item {
                Text(
                    text = "Recent Gmail (${workspaceSnapshot.emails.size})",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            items(workspaceSnapshot.emails) { mail ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(mail.subject, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = mail.from,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        if (mail.snippet.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = mail.snippet,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2
                            )
                        }
                    }
                }
            }
        }

        // Google Drive Encrypted Snapshots Summary
        if (workspaceSnapshot.driveSnapshots.isNotEmpty()) {
            item {
                Text(
                    text = "Google Drive Encrypted Backups (${workspaceSnapshot.driveSnapshots.size})",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            items(workspaceSnapshot.driveSnapshots.take(3), key = { it.id }) { snap ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(snap.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (snap.modifiedTime.isNotBlank()) {
                                "Private backup · ${snap.modifiedTime.take(16).replace("T", " ")}"
                            } else {
                                "Private backup · Open Privacy & Backup in Settings to restore"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }
        }
    }
    }

    if (showContactsRationaleDialog) {
        AlertDialog(
            onDismissRequest = { showContactsRationaleDialog = false },
            title = { Text(stringResource(R.string.permission_contacts_title)) },
            text = { Text(stringResource(R.string.permission_contacts_rationale)) },
            confirmButton = {
                Button(
                    onClick = {
                        showContactsRationaleDialog = false
                        contactsPermLauncher.launch(
                            arrayOf(
                                Manifest.permission.READ_CONTACTS,
                                Manifest.permission.CALL_PHONE
                            )
                        )
                    }
                ) {
                    Text(stringResource(R.string.permission_allow_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showContactsRationaleDialog = false }) {
                    Text(stringResource(R.string.permission_not_now))
                }
            }
        )
    }

    showQuickActionDialog?.let { mode ->
        AlertDialog(
            onDismissRequest = { showQuickActionDialog = null },
            title = { Text("Quick $mode Action") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = dialogTarget,
                        onValueChange = { dialogTarget = it },
                        label = {
                            Text(
                                when (mode) {
                                    "WhatsApp" -> "Contact name or phone"
                                    "Keep" -> "Note title"
                                    else -> "Search query or URL"
                                }
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (mode == "WhatsApp" || mode == "Keep") {
                        OutlinedTextField(
                            value = dialogBody,
                            onValueChange = { dialogBody = it },
                            label = { Text(if (mode == "WhatsApp") "Message" else "Note content") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (mode) {
                            "Play Store" -> onExecuteAction(AssistantAction.SearchPlayStore(dialogTarget))
                            "YouTube" -> onExecuteAction(AssistantAction.SearchYouTube(dialogTarget))
                            "Chrome" -> onExecuteAction(AssistantAction.WebSearch(dialogTarget))
                            "WhatsApp" -> onExecuteAction(
                                AssistantAction.WhatsAppMessage(dialogTarget, dialogBody)
                            )
                            "Keep" -> {
                                onSaveKeepNote(dialogTarget.ifBlank { "Quick Note" }, dialogBody)
                                onExecuteAction(
                                    AssistantAction.SaveKeepNote(
                                        dialogTarget.ifBlank { "Quick Note" },
                                        dialogBody
                                    )
                                )
                            }
                        }
                        showQuickActionDialog = null
                    }
                ) {
                    Text("Execute")
                }
            },
            dismissButton = {
                TextButton(onClick = { showQuickActionDialog = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
