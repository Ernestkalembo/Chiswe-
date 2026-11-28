package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.ChatMessage
import com.example.data.model.ChatRoom
import com.example.data.model.ChatType
import com.example.data.model.PublicProfile
import com.example.ui.components.ChisweAvatar
import com.example.ui.components.formatLastSeen
import com.example.ui.components.resolveChatPartner
import com.example.ui.components.resolveChatTitle
import com.example.ui.theme.AvatarPalette
import com.example.util.MediaHelper
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileSheet(
    profile: PublicProfile?,
    onDismiss: () -> Unit,
    onSave: (displayName: String, username: String, bio: String, avatarColor: Int, photoBase64: String?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var displayName by remember(profile) { mutableStateOf(profile?.displayName ?: "") }
    var username by remember(profile) { mutableStateOf(profile?.username ?: "") }
    var bio by remember(profile) { mutableStateOf(profile?.bio ?: "") }
    var avatarColor by remember(profile) { mutableIntStateOf((profile?.avatarColor ?: 0L).toInt()) }
    var photoBase64 by remember(profile) { mutableStateOf(profile?.photoBase64) }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                photoBase64 = MediaHelper.compressProfileAvatarBase64(context, uri)
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Edit Profile", style = MaterialTheme.typography.headlineSmall)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clickable {
                            avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        .testTag("pick_profile_photo_button")
                ) {
                    ChisweAvatar(
                        title = displayName.ifBlank { "C" },
                        colorIndex = avatarColor,
                        photoBase64 = photoBase64,
                        size = 72.dp
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(26.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.CameraAlt,
                                contentDescription = "Change profile photo",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text("Avatar Color", style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AvatarPalette.indices.toList()) { idx ->
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(AvatarPalette[idx])
                                    .border(
                                        width = if (avatarColor == idx) 3.dp else 0.dp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        shape = CircleShape
                                    )
                                    .clickable { avatarColor = idx }
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it.take(60) },
                label = { Text("Display Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("profile_display_name_input")
            )

            OutlinedTextField(
                value = username,
                onValueChange = { username = it.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '_' }.take(32) },
                label = { Text("Username (@handle)") },
                prefix = { Text("@") },
                supportingText = { Text("3-32 lowercase letters, numbers, or underscores") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("profile_username_input")
            )

            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it.take(160) },
                label = { Text("Bio") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth().testTag("profile_bio_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onSave(displayName, username, bio, avatarColor, photoBase64) },
                    enabled = displayName.isNotBlank() && username.length >= 3,
                    modifier = Modifier.testTag("save_profile_button")
                ) {
                    Text("Save Profile")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewDirectChatSheet(
    profiles: List<PublicProfile>,
    currentUserId: String,
    onDismiss: () -> Unit,
    onOpenSavedMessages: () -> Unit,
    onSelectUser: (PublicProfile) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(profiles, query, currentUserId) {
        val q = query.trim().lowercase().removePrefix("@")
        profiles.filter {
            it.userId != currentUserId && (
                q.isEmpty() ||
                    it.displayName.lowercase().contains(q) ||
                    it.username.lowercase().contains(q)
                )
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text("New Chat", style = MaterialTheme.typography.headlineSmall)
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Filter by name or @username") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpenSavedMessages() }
                    .padding(vertical = 10.dp, horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Bookmark, contentDescription = null, tint = Color.White)
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text("Saved Messages", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Personal cloud notes, voice memos, and files",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                if (filtered.isEmpty()) {
                    item {
                        Text(
                            text = "No other Chiswe users found yet. Invite friends to sign in!",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    }
                } else {
                    items(filtered, key = { it.userId }) { user ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectUser(user) }
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ChisweAvatar(
                                title = user.displayName,
                                colorIndex = user.avatarColor.toInt(),
                                photoBase64 = user.photoBase64,
                                size = 44.dp,
                                online = user.online
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(user.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "@${user.username} • ${formatLastSeen(user)}",
                                    style = MaterialTheme.typography.bodySmall,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateGroupOrChannelSheet(
    chatType: ChatType,
    profiles: List<PublicProfile>,
    currentUserId: String,
    onDismiss: () -> Unit,
    onCreate: (title: String, handle: String, description: String, publicChat: Boolean, memberUids: List<String>) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var handle by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var publicChat by remember { mutableStateOf(chatType == ChatType.CHANNEL) }
    val selectedMembers = remember { mutableStateListOf<String>() }
    val availableMembers = remember(profiles, currentUserId) {
        profiles.filter { it.userId != currentUserId }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (chatType == ChatType.GROUP) "New Group" else "New Broadcast Channel",
                style = MaterialTheme.typography.headlineSmall
            )

            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(80) },
                label = { Text(if (chatType == ChatType.GROUP) "Group Name" else "Channel Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("create_room_title_input")
            )

            if (publicChat || chatType == ChatType.CHANNEL) {
                OutlinedTextField(
                    value = handle,
                    onValueChange = { handle = it.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '_' }.take(32) },
                    label = { Text("Public Handle (optional)") },
                    prefix = { Text("@") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = description,
                onValueChange = { description = it.take(300) },
                label = { Text("Description") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth().testTag("create_room_desc_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (publicChat) "Public (Discoverable in Search)" else "Private (Invite Only)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Allow anyone on Chiswe to discover and join",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = publicChat, onCheckedChange = { publicChat = it })
            }

            if (availableMembers.isNotEmpty()) {
                Text(
                    text = if (chatType == ChatType.GROUP) "Add Members" else "Add Initial Subscribers",
                    style = MaterialTheme.typography.titleSmall
                )
                availableMembers.take(15).forEach { user ->
                    val checked = user.userId in selectedMembers
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (checked) selectedMembers.remove(user.userId)
                                else selectedMembers.add(user.userId)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                if (isChecked) {
                                    if (user.userId !in selectedMembers) selectedMembers.add(user.userId)
                                } else {
                                    selectedMembers.remove(user.userId)
                                }
                            }
                        )
                        ChisweAvatar(
                            title = user.displayName,
                            colorIndex = user.avatarColor.toInt(),
                            photoBase64 = user.photoBase64,
                            size = 34.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(user.displayName, style = MaterialTheme.typography.bodyLarge)
                            Text("@${user.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        onCreate(title, handle, description, publicChat, selectedMembers.toList())
                    },
                    enabled = title.isNotBlank(),
                    modifier = Modifier.testTag("confirm_create_room_button")
                ) {
                    Text("Create")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForwardMessageSheet(
    chats: List<ChatRoom>,
    currentUserId: String,
    profilesById: Map<String, PublicProfile>,
    onDismiss: () -> Unit,
    onSelectTargetChat: (ChatRoom) -> Unit
) {
    val postableChats = remember(chats, currentUserId) {
        chats.filter { it.typeEnum() != ChatType.CHANNEL || currentUserId in it.adminUids }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text("Forward to...", style = MaterialTheme.typography.headlineSmall)
            Spacer(modifier = Modifier.height(10.dp))
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                items(postableChats, key = { it.id }) { target ->
                    val title = resolveChatTitle(target, currentUserId, profilesById)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectTargetChat(target) }
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ChisweAvatar(
                            title = title,
                            colorIndex = target.id.hashCode(),
                            size = 42.dp,
                            isSavedMessages = target.isSavedMessages(currentUserId),
                            chatType = target.typeEnum()
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(title, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatInfoSheet(
    chat: ChatRoom,
    currentUserId: String,
    profilesById: Map<String, PublicProfile>,
    allProfiles: List<PublicProfile>,
    onDismiss: () -> Unit,
    onToggleMute: () -> Unit,
    onTogglePin: () -> Unit,
    onUpdateGroupDetails: (title: String, description: String, publicChat: Boolean) -> Unit,
    onAddMembers: (List<String>) -> Unit,
    onToggleAdminRole: (String) -> Unit,
    onLeaveChat: () -> Unit
) {
    val isAdmin = currentUserId in chat.adminUids
    val partner = remember(chat, profilesById) { resolveChatPartner(chat, currentUserId, profilesById) }
    val title = remember(chat, profilesById) { resolveChatTitle(chat, currentUserId, profilesById) }
    val isMuted = currentUserId in chat.mutedByUids
    val isPinned = currentUserId in chat.pinnedByUids

    var showEditGroupDialog by remember { mutableStateOf(false) }
    var showAddMemberDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChisweAvatar(
                    title = title,
                    colorIndex = (partner?.avatarColor ?: chat.id.hashCode()).toInt(),
                    photoBase64 = partner?.photoBase64 ?: chat.photoBase64,
                    size = 64.dp,
                    online = partner?.online == true,
                    isSavedMessages = chat.isSavedMessages(currentUserId),
                    chatType = chat.typeEnum()
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall)
                    if (partner != null) {
                        Text("@${partner.username}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        Text(formatLastSeen(partner), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        val handleText = chat.handle?.takeIf { it.isNotBlank() }?.let { "@$it • " } ?: ""
                        Text(
                            text = "$handleText${chat.memberUids.size} ${if (chat.typeEnum() == ChatType.CHANNEL) "subscribers" else "members"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            val bioOrDesc = partner?.bio?.takeIf { it.isNotBlank() } ?: chat.description
            if (bioOrDesc.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = if (partner != null) "Bio" else "Description",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(bioOrDesc, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onTogglePin, modifier = Modifier.weight(1f)) {
                    Text(if (isPinned) "Unpin" else "Pin Chat")
                }
                OutlinedButton(onClick = onToggleMute, modifier = Modifier.weight(1f)) {
                    Text(if (isMuted) "Unmute" else "Mute")
                }
            }

            if (chat.typeEnum() != ChatType.DIRECT) {
                if (isAdmin) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { showEditGroupDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Edit Info")
                        }
                        Button(
                            onClick = { showAddMemberDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add")
                        }
                    }
                }

                HorizontalDivider()
                Text(
                    text = if (chat.typeEnum() == ChatType.CHANNEL) "Subscribers (${chat.memberUids.size})" else "Members (${chat.memberUids.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )

                chat.memberUids.forEach { memberUid ->
                    val memberProfile = profilesById[memberUid]
                    val memberIsAdmin = memberUid in chat.adminUids
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ChisweAvatar(
                            title = memberProfile?.displayName ?: "Member",
                            colorIndex = (memberProfile?.avatarColor ?: memberUid.hashCode()).toInt(),
                            photoBase64 = memberProfile?.photoBase64,
                            size = 38.dp,
                            online = memberProfile?.online == true
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = memberProfile?.displayName ?: memberUid.take(10),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            if (memberProfile != null) {
                                Text(
                                    text = "@${memberProfile.username}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (memberIsAdmin) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = if (memberUid == chat.ownerId) "Owner" else "Admin",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        if (isAdmin && memberUid != chat.ownerId) {
                            IconButton(onClick = { onToggleAdminRole(memberUid) }) {
                                Icon(
                                    imageVector = Icons.Filled.AdminPanelSettings,
                                    contentDescription = "Toggle admin role",
                                    tint = if (memberIsAdmin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (chat.ownerId != currentUserId) {
                    TextButton(
                        onClick = {
                            onLeaveChat()
                            onDismiss()
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(
                            text = if (chat.typeEnum() == ChatType.CHANNEL) "Unsubscribe" else "Leave Group",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }

    if (showEditGroupDialog) {
        var editTitle by remember { mutableStateOf(chat.title) }
        var editDesc by remember { mutableStateOf(chat.description) }
        var editPublic by remember { mutableStateOf(chat.publicChat) }
        AlertDialog(
            onDismissRequest = { showEditGroupDialog = false },
            title = { Text("Edit Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it.take(80) },
                        label = { Text("Title") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = editDesc,
                        onValueChange = { editDesc = it.take(300) },
                        label = { Text("Description") },
                        maxLines = 3
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Publicly discoverable")
                        Switch(checked = editPublic, onCheckedChange = { editPublic = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateGroupDetails(editTitle, editDesc, editPublic)
                        showEditGroupDialog = false
                    },
                    enabled = editTitle.isNotBlank()
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditGroupDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddMemberDialog) {
        val candidates = remember(allProfiles, chat.memberUids) {
            allProfiles.filter { it.userId !in chat.memberUids }
        }
        val toAdd = remember { mutableStateListOf<String>() }
        AlertDialog(
            onDismissRequest = { showAddMemberDialog = false },
            title = { Text("Add Members") },
            text = {
                if (candidates.isEmpty()) {
                    Text("All available Chiswe users are already in this chat.")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        items(candidates, key = { it.userId }) { user ->
                            val selected = user.userId in toAdd
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (selected) toAdd.remove(user.userId) else toAdd.add(user.userId)
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = selected, onCheckedChange = {
                                    if (it) {
                                        if (user.userId !in toAdd) toAdd.add(user.userId)
                                    } else {
                                        toAdd.remove(user.userId)
                                    }
                                })
                                Text("${user.displayName} (@${user.username})")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddMembers(toAdd.toList())
                        showAddMemberDialog = false
                    },
                    enabled = toAdd.isNotEmpty()
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddMemberDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
fun ImageViewerDialog(
    message: ChatMessage,
    onDismiss: () -> Unit
) {
    val bmp = remember(message.mediaPreviewBase64) {
        MediaHelper.decodeBase64Bitmap(message.mediaPreviewBase64)
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = message.mediaName ?: "Image preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Close preview", tint = Color.White)
            }
        }
    }
}
