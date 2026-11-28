package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.model.ChatFilterTab
import com.example.data.model.ChatRoom
import com.example.data.model.ChatType
import com.example.data.model.PrivateUserAccount
import com.example.data.model.PublicProfile
import com.example.data.model.UiState
import com.example.ui.components.ChisweAvatar
import com.example.ui.components.formatChatTimestamp
import com.example.ui.components.resolveChatPartner
import com.example.ui.components.resolveChatTitle
import com.example.ui.theme.LocalChisweChatColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatListPane(
    chatsState: UiState<List<ChatRoom>>,
    selectedFilter: ChatFilterTab,
    selectedChatId: String?,
    currentUserId: String,
    myProfile: PublicProfile?,
    privateAccount: PrivateUserAccount?,
    profilesById: Map<String, PublicProfile>,
    darkThemeEnabled: Boolean,
    onSelectFilter: (ChatFilterTab) -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onNewDirectChat: () -> Unit,
    onNewGroup: () -> Unit,
    onNewChannel: () -> Unit,
    onOpenSavedMessages: () -> Unit,
    onOpenEditProfile: () -> Unit,
    onTogglePin: (ChatRoom) -> Unit,
    onToggleMute: (ChatRoom) -> Unit,
    onToggleArchive: (ChatRoom) -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleOnlineStatus: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showCreateSheet by remember { mutableStateOf(false) }
    var actionTargetChat by remember { mutableStateOf<ChatRoom?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onToggleNotifications(granted)
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(304.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 22.dp)
                    ) {
                        ChisweAvatar(
                            title = myProfile?.displayName ?: "Chiswe User",
                            colorIndex = (myProfile?.avatarColor ?: 0L).toInt(),
                            photoBase64 = myProfile?.photoBase64,
                            size = 64.dp,
                            online = myProfile?.online == true
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = myProfile?.displayName ?: "Chiswe User",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "@${myProfile?.username ?: "user"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (!myProfile?.bio.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = myProfile?.bio ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                NavigationDrawerItem(
                    label = { Text("Edit Profile") },
                    icon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onOpenEditProfile()
                    },
                    modifier = Modifier.padding(horizontal = 12.dp).testTag("drawer_edit_profile")
                )

                NavigationDrawerItem(
                    label = { Text("Saved Messages") },
                    icon = { Icon(Icons.Filled.Bookmark, contentDescription = null) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onOpenSavedMessages()
                    },
                    modifier = Modifier.padding(horizontal = 12.dp).testTag("drawer_saved_messages")
                )

                NavigationDrawerItem(
                    label = { Text("New Group") },
                    icon = { Icon(Icons.Filled.Group, contentDescription = null) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onNewGroup()
                    },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )

                NavigationDrawerItem(
                    label = { Text("New Channel") },
                    icon = { Icon(Icons.Filled.Campaign, contentDescription = null) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onNewChannel()
                    },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                ListItem(
                    headlineContent = { Text("Dark Theme") },
                    leadingContent = { Icon(Icons.Filled.DarkMode, contentDescription = null) },
                    trailingContent = {
                        Switch(
                            checked = darkThemeEnabled,
                            onCheckedChange = onToggleDarkTheme,
                            modifier = Modifier.testTag("theme_toggle_switch")
                        )
                    }
                )

                ListItem(
                    headlineContent = { Text("Online Status") },
                    leadingContent = { Icon(Icons.Filled.Person, contentDescription = null) },
                    trailingContent = {
                        Switch(
                            checked = myProfile?.online == true,
                            onCheckedChange = onToggleOnlineStatus
                        )
                    }
                )

                ListItem(
                    headlineContent = { Text("Notifications") },
                    leadingContent = { Icon(Icons.Filled.Notifications, contentDescription = null) },
                    trailingContent = {
                        Switch(
                            checked = privateAccount?.notificationsEnabled != false,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!granted) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        return@Switch
                                    }
                                }
                                onToggleNotifications(wantEnable)
                            }
                        )
                    }
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                NavigationDrawerItem(
                    label = { Text("Sign Out", color = MaterialTheme.colorScheme.error) },
                    icon = {
                        Icon(
                            Icons.AutoMirrored.Filled.Logout,
                            contentDescription = "Sign out",
                            tint = MaterialTheme.colorScheme.error
                        )
                    },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onSignOut()
                    },
                    modifier = Modifier.padding(horizontal = 12.dp).testTag("drawer_sign_out")
                )
            }
        }
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = { scope.launch { drawerState.open() } },
                            modifier = Modifier.testTag("menu_drawer_button")
                        ) {
                            Icon(Icons.Filled.Menu, contentDescription = "Open navigation menu")
                        }
                    },
                    title = {
                        Text(
                            text = "Chiswe",
                            style = MaterialTheme.typography.headlineSmall
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = onOpenSearch,
                            modifier = Modifier.testTag("global_search_button")
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = "Global search")
                        }
                    }
                )
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { showCreateSheet = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = CircleShape,
                    modifier = Modifier.testTag("new_chat_fab")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "New chat, group, or channel")
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.background)
            ) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(ChatFilterTab.entries) { tab ->
                        FilterChip(
                            selected = selectedFilter == tab,
                            onClick = { onSelectFilter(tab) },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag("filter_tab_${tab.name.lowercase()}")
                        )
                    }
                }

                when (chatsState) {
                    is UiState.Loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    is UiState.Error -> {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = chatsState.message,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    is UiState.Success -> {
                        val filteredChats = remember(chatsState.data, selectedFilter, currentUserId) {
                            chatsState.data.filter { chat ->
                                val isArchived = currentUserId in chat.archivedByUids
                                when (selectedFilter) {
                                    ChatFilterTab.ARCHIVED -> isArchived
                                    ChatFilterTab.ALL -> !isArchived
                                    ChatFilterTab.DIRECT -> !isArchived && chat.typeEnum() == ChatType.DIRECT
                                    ChatFilterTab.GROUPS -> !isArchived && chat.typeEnum() == ChatType.GROUP
                                    ChatFilterTab.CHANNELS -> !isArchived && chat.typeEnum() == ChatType.CHANNEL
                                }
                            }
                        }

                        if (filteredChats.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_empty_chats),
                                    contentDescription = "No chats yet",
                                    modifier = Modifier
                                        .size(160.dp)
                                        .clip(CircleShape)
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = if (selectedFilter == ChatFilterTab.ARCHIVED) {
                                        "No archived chats"
                                    } else {
                                        "Start a conversation"
                                    },
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Tap + to message a friend, create a group, or launch a broadcast channel.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 88.dp)
                            ) {
                                items(filteredChats, key = { it.id }) { chat ->
                                    ChatListRow(
                                        chat = chat,
                                        isSelected = chat.id == selectedChatId,
                                        currentUserId = currentUserId,
                                        profilesById = profilesById,
                                        onClick = { onOpenChat(chat.id) },
                                        onLongClick = { actionTargetChat = chat }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateSheet) {
        ModalBottomSheet(onDismissRequest = { showCreateSheet = false }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    text = "Create New",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                ListItem(
                    headlineContent = { Text("New Chat") },
                    supportingContent = { Text("Start a 1-on-1 conversation by @username or name") },
                    leadingContent = {
                        Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.clickable {
                        showCreateSheet = false
                        onNewDirectChat()
                    }.testTag("create_new_chat_option")
                )
                ListItem(
                    headlineContent = { Text("New Group") },
                    supportingContent = { Text("Multi-member group chat with admin roles") },
                    leadingContent = {
                        Icon(Icons.Filled.Group, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.clickable {
                        showCreateSheet = false
                        onNewGroup()
                    }.testTag("create_new_group_option")
                )
                ListItem(
                    headlineContent = { Text("New Channel") },
                    supportingContent = { Text("Broadcast announcements where subscribers react") },
                    leadingContent = {
                        Icon(Icons.Filled.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.clickable {
                        showCreateSheet = false
                        onNewChannel()
                    }.testTag("create_new_channel_option")
                )
            }
        }
    }

    actionTargetChat?.let { target ->
        val isPinned = currentUserId in target.pinnedByUids
        val isMuted = currentUserId in target.mutedByUids
        val isArchived = currentUserId in target.archivedByUids
        ModalBottomSheet(onDismissRequest = { actionTargetChat = null }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    text = resolveChatTitle(target, currentUserId, profilesById),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                ListItem(
                    headlineContent = { Text(if (isPinned) "Unpin Chat" else "Pin to Top") },
                    leadingContent = { Icon(Icons.Filled.PushPin, contentDescription = null) },
                    modifier = Modifier.clickable {
                        onTogglePin(target)
                        actionTargetChat = null
                    }
                )
                ListItem(
                    headlineContent = { Text(if (isMuted) "Unmute Notifications" else "Mute Notifications") },
                    leadingContent = {
                        Icon(
                            if (isMuted) Icons.Filled.Notifications else Icons.Filled.NotificationsOff,
                            contentDescription = null
                        )
                    },
                    modifier = Modifier.clickable {
                        onToggleMute(target)
                        actionTargetChat = null
                    }
                )
                ListItem(
                    headlineContent = { Text(if (isArchived) "Unarchive Chat" else "Archive Chat") },
                    leadingContent = {
                        Icon(
                            if (isArchived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                            contentDescription = null
                        )
                    },
                    modifier = Modifier.clickable {
                        onToggleArchive(target)
                        actionTargetChat = null
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatListRow(
    chat: ChatRoom,
    isSelected: Boolean,
    currentUserId: String,
    profilesById: Map<String, PublicProfile>,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val chatColors = LocalChisweChatColors.current
    val partner = remember(chat, profilesById) { resolveChatPartner(chat, currentUserId, profilesById) }
    val title = remember(chat, profilesById) { resolveChatTitle(chat, currentUserId, profilesById) }
    val isSaved = chat.isSavedMessages(currentUserId)
    val isPinned = currentUserId in chat.pinnedByUids
    val isMuted = currentUserId in chat.mutedByUids
    val unreadCount = chat.unreadCountFor(currentUserId)
    val someoneTyping = chat.typingUids.any { it != currentUserId }

    val rowBg = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 16.dp, vertical = 11.dp)
            .testTag("chat_row_${chat.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ChisweAvatar(
            title = title,
            colorIndex = (partner?.avatarColor ?: chat.id.hashCode()).toInt(),
            photoBase64 = partner?.photoBase64 ?: chat.photoBase64,
            size = 54.dp,
            online = partner?.online == true,
            isSavedMessages = isSaved,
            chatType = chat.typeEnum()
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (chat.typeEnum() == ChatType.CHANNEL) {
                    Icon(
                        imageVector = Icons.Filled.Campaign,
                        contentDescription = "Channel",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                } else if (chat.typeEnum() == ChatType.GROUP) {
                    Icon(
                        imageVector = Icons.Filled.Group,
                        contentDescription = "Group",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isMuted) {
                    Icon(
                        imageVector = Icons.Filled.NotificationsOff,
                        contentDescription = "Muted",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp).padding(end = 4.dp)
                    )
                }
                Text(
                    text = formatChatTimestamp(chat.lastMessageAt ?: chat.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (unreadCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (someoneTyping) "typing..." else chat.lastMessageText.ifBlank { "No messages yet" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (someoneTyping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                if (isPinned) {
                    Icon(
                        imageVector = Icons.Filled.PushPin,
                        contentDescription = "Pinned",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    if (unreadCount > 0) Spacer(modifier = Modifier.width(6.dp))
                }
                if (unreadCount > 0) {
                    Surface(
                        color = if (isMuted) chatColors.mutedBadge else chatColors.unreadBadge,
                        shape = CircleShape
                    ) {
                        Text(
                            text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}
