package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.firebase.ChisweRepository
import com.example.data.firebase.attemptAutoSignIn
import com.example.data.firebase.authStateFlow
import com.example.data.firebase.signOutUser
import com.example.data.model.ChatMessage
import com.example.data.model.ChatType
import com.example.data.model.UiState
import com.example.ui.components.resolveChatTitle
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatDetailScreen
import com.example.ui.screens.ChatInfoSheet
import com.example.ui.screens.ChatListPane
import com.example.ui.screens.CreateGroupOrChannelSheet
import com.example.ui.screens.EditProfileSheet
import com.example.ui.screens.ForwardMessageSheet
import com.example.ui.screens.GlobalSearchScreen
import com.example.ui.screens.NewDirectChatSheet
import com.example.ui.theme.ChisweTheme
import com.example.ui.viewmodel.ChisweViewModel
import com.example.util.NotificationHelper
import com.example.util.ThemePreferenceStore
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NotificationHelper.ensureChannel(this)
        setContent {
            ChisweAppRoot()
        }
    }
}

@Composable
private fun ChisweAppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val themeStore = remember(context) { ThemePreferenceStore(context.applicationContext) }
    val localDarkTheme by themeStore.darkThemeFlow.collectAsStateWithLifecycle(initialValue = null)

    val currentUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    LaunchedEffect(Unit) {
        if (Firebase.auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        ChisweTheme(darkTheme = localDarkTheme ?: false) {
            AuthScreen(onAuthSuccess = {})
        }
    } else {
        key(user.uid) {
            ChisweAuthenticatedShell(
                currentUserId = user.uid,
                themeStore = themeStore,
                credentialManager = credentialManager
            )
        }
    }
}

@Composable
private fun ChisweAuthenticatedShell(
    currentUserId: String,
    themeStore: ThemePreferenceStore,
    credentialManager: CredentialManager
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val viewModel: ChisweViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                ChisweViewModel(
                    repository = ChisweRepository(db),
                    themeStore = themeStore,
                    currentUserId = currentUserId
                )
            }
        }
    )

    val darkThemeEnabled by viewModel.darkThemeEnabled.collectAsStateWithLifecycle()
    val chatsState by viewModel.chatsState.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val selectedChatId by viewModel.selectedChatId.collectAsStateWithLifecycle()
    val activeChat by viewModel.activeChat.collectAsStateWithLifecycle()
    val activeMessagesState by viewModel.activeMessagesState.collectAsStateWithLifecycle()
    val composerState by viewModel.composerState.collectAsStateWithLifecycle()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val privateAccount by viewModel.privateAccount.collectAsStateWithLifecycle()
    val profiles by viewModel.discoverableProfiles.collectAsStateWithLifecycle()
    val profilesById by viewModel.profilesById.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showGlobalSearch by remember { mutableStateOf(false) }
    var showNewDirectChat by remember { mutableStateOf(false) }
    var createRoomType by remember { mutableStateOf<ChatType?>(null) }
    var showEditProfile by remember { mutableStateOf(false) }
    var showChatInfo by remember { mutableStateOf(false) }
    var messageToForward by remember { mutableStateOf<ChatMessage?>(null) }

    val lastNotifiedTimestamps = remember { mutableMapOf<String, Long>() }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(chatsState, selectedChatId, privateAccount?.notificationsEnabled) {
        if (privateAccount?.notificationsEnabled == false) return@LaunchedEffect
        val chats = (chatsState as? UiState.Success)?.data ?: return@LaunchedEffect
        chats.forEach { chat ->
            val unread = chat.unreadCountFor(currentUserId)
            val isMuted = currentUserId in chat.mutedByUids
            val ts = chat.lastMessageAt?.toDate()?.time ?: 0L
            val prevTs = lastNotifiedTimestamps[chat.id]
            if (prevTs == null) {
                lastNotifiedTimestamps[chat.id] = ts
            } else if (ts > prevTs &&
                unread > 0 &&
                !isMuted &&
                chat.id != selectedChatId &&
                chat.lastMessageSenderId != currentUserId
            ) {
                lastNotifiedTimestamps[chat.id] = ts
                val title = resolveChatTitle(chat, currentUserId, profilesById)
                NotificationHelper.showMessageAlert(
                    context = context,
                    title = title,
                    body = chat.lastMessageText,
                    notificationId = chat.id.hashCode()
                )
            }
        }
    }

    ChisweTheme(darkTheme = darkThemeEnabled) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { outerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
                    .statusBarsPadding()
                    .padding(bottom = outerPadding.calculateBottomPadding())
            ) {
                val isWideLayout = maxWidth >= 720.dp

                if (showGlobalSearch) {
                    GlobalSearchScreen(
                        searchState = searchState,
                        currentUserId = currentUserId,
                        profilesById = profilesById,
                        onQueryChange = viewModel::updateSearchQuery,
                        onBack = { showGlobalSearch = false },
                        onSelectPerson = { person ->
                            viewModel.startDirectChat(person) {
                                showGlobalSearch = false
                            }
                        },
                        onSelectChat = { chat ->
                            viewModel.openChat(chat.id)
                            showGlobalSearch = false
                        },
                        onJoinPublicChat = { chat ->
                            viewModel.joinPublicChat(chat) {
                                showGlobalSearch = false
                            }
                        }
                    )
                } else if (isWideLayout) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.width(360.dp).fillMaxHeight()) {
                            ChatListPane(
                                chatsState = chatsState,
                                selectedFilter = selectedFilter,
                                selectedChatId = selectedChatId,
                                currentUserId = currentUserId,
                                myProfile = myProfile,
                                privateAccount = privateAccount,
                                profilesById = profilesById,
                                darkThemeEnabled = darkThemeEnabled,
                                onSelectFilter = viewModel::selectFilter,
                                onOpenChat = viewModel::openChat,
                                onOpenSearch = { showGlobalSearch = true },
                                onNewDirectChat = { showNewDirectChat = true },
                                onNewGroup = { createRoomType = ChatType.GROUP },
                                onNewChannel = { createRoomType = ChatType.CHANNEL },
                                onOpenSavedMessages = { viewModel.openSavedMessages() },
                                onOpenEditProfile = { showEditProfile = true },
                                onTogglePin = viewModel::togglePin,
                                onToggleMute = viewModel::toggleMute,
                                onToggleArchive = viewModel::toggleArchive,
                                onToggleDarkTheme = viewModel::toggleDarkTheme,
                                onToggleOnlineStatus = viewModel::toggleOnlineStatus,
                                onToggleNotifications = viewModel::toggleNotifications,
                                onSignOut = {
                                    signOutUser(
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        beforeSignOut = { viewModel.prepareSignOut() }
                                    )
                                }
                            )
                        }
                        VerticalDivider()
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            val currentChat = activeChat
                            if (currentChat == null) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Select a chat to start messaging",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                ChatDetailScreen(
                                    chat = currentChat,
                                    messagesState = activeMessagesState,
                                    composerState = composerState,
                                    currentUserId = currentUserId,
                                    profilesById = profilesById,
                                    showBackButton = false,
                                    onBack = viewModel::closeChat,
                                    onMarkSeen = { msgs -> viewModel.markMessagesSeenIfNeeded(currentChat, msgs) },
                                    onTextChange = viewModel::updateComposerText,
                                    onSend = viewModel::sendCurrentMessage,
                                    onStartReply = viewModel::startReply,
                                    onStartEdit = viewModel::startEdit,
                                    onClearReplyOrEdit = viewModel::clearReplyOrEdit,
                                    onDeleteMessage = viewModel::deleteMessage,
                                    onForwardMessage = { messageToForward = it },
                                    onToggleReaction = viewModel::toggleReaction,
                                    onAttachMedia = viewModel::attachMediaDraft,
                                    onClearPendingMedia = viewModel::clearPendingMedia,
                                    onSendVoiceNote = viewModel::sendVoiceNoteDraft,
                                    onJoinChannel = { viewModel.joinPublicChat(currentChat) },
                                    onToggleMute = { viewModel.toggleMute(currentChat) },
                                    onOpenChatInfo = { showChatInfo = true },
                                    onShowMessage = { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    }
                                )
                            }
                        }
                    }
                } else {
                    val currentChat = activeChat
                    if (currentChat != null) {
                        ChatDetailScreen(
                            chat = currentChat,
                            messagesState = activeMessagesState,
                            composerState = composerState,
                            currentUserId = currentUserId,
                            profilesById = profilesById,
                            showBackButton = true,
                            onBack = viewModel::closeChat,
                            onMarkSeen = { msgs -> viewModel.markMessagesSeenIfNeeded(currentChat, msgs) },
                            onTextChange = viewModel::updateComposerText,
                            onSend = viewModel::sendCurrentMessage,
                            onStartReply = viewModel::startReply,
                            onStartEdit = viewModel::startEdit,
                            onClearReplyOrEdit = viewModel::clearReplyOrEdit,
                            onDeleteMessage = viewModel::deleteMessage,
                            onForwardMessage = { messageToForward = it },
                            onToggleReaction = viewModel::toggleReaction,
                            onAttachMedia = viewModel::attachMediaDraft,
                            onClearPendingMedia = viewModel::clearPendingMedia,
                            onSendVoiceNote = viewModel::sendVoiceNoteDraft,
                            onJoinChannel = { viewModel.joinPublicChat(currentChat) },
                            onToggleMute = { viewModel.toggleMute(currentChat) },
                            onOpenChatInfo = { showChatInfo = true },
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        )
                    } else {
                        ChatListPane(
                            chatsState = chatsState,
                            selectedFilter = selectedFilter,
                            selectedChatId = selectedChatId,
                            currentUserId = currentUserId,
                            myProfile = myProfile,
                            privateAccount = privateAccount,
                            profilesById = profilesById,
                            darkThemeEnabled = darkThemeEnabled,
                            onSelectFilter = viewModel::selectFilter,
                            onOpenChat = viewModel::openChat,
                            onOpenSearch = { showGlobalSearch = true },
                            onNewDirectChat = { showNewDirectChat = true },
                            onNewGroup = { createRoomType = ChatType.GROUP },
                            onNewChannel = { createRoomType = ChatType.CHANNEL },
                            onOpenSavedMessages = { viewModel.openSavedMessages() },
                            onOpenEditProfile = { showEditProfile = true },
                            onTogglePin = viewModel::togglePin,
                            onToggleMute = viewModel::toggleMute,
                            onToggleArchive = viewModel::toggleArchive,
                            onToggleDarkTheme = viewModel::toggleDarkTheme,
                            onToggleOnlineStatus = viewModel::toggleOnlineStatus,
                            onToggleNotifications = viewModel::toggleNotifications,
                            onSignOut = {
                                signOutUser(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    beforeSignOut = { viewModel.prepareSignOut() }
                                )
                            }
                        )
                    }
                }
            }
        }

        if (showEditProfile) {
            EditProfileSheet(
                profile = myProfile,
                onDismiss = { showEditProfile = false },
                onSave = { name, username, bio, color, photo ->
                    viewModel.updateProfile(name, username, bio, color, photo) {
                        showEditProfile = false
                    }
                }
            )
        }

        if (showNewDirectChat) {
            NewDirectChatSheet(
                profiles = profiles,
                currentUserId = currentUserId,
                onDismiss = { showNewDirectChat = false },
                onOpenSavedMessages = {
                    viewModel.openSavedMessages { showNewDirectChat = false }
                },
                onSelectUser = { partner ->
                    viewModel.startDirectChat(partner) {
                        showNewDirectChat = false
                    }
                }
            )
        }

        createRoomType?.let { roomType ->
            CreateGroupOrChannelSheet(
                chatType = roomType,
                profiles = profiles,
                currentUserId = currentUserId,
                onDismiss = { createRoomType = null },
                onCreate = { title, handle, desc, isPublic, members ->
                    viewModel.createGroupOrChannel(roomType, title, handle, desc, isPublic, members) {
                        createRoomType = null
                    }
                }
            )
        }

        messageToForward?.let { msg ->
            val allChats = (chatsState as? UiState.Success)?.data ?: emptyList()
            ForwardMessageSheet(
                chats = allChats,
                currentUserId = currentUserId,
                profilesById = profilesById,
                onDismiss = { messageToForward = null },
                onSelectTargetChat = { target ->
                    viewModel.forwardMessageToChat(msg, target)
                    messageToForward = null
                }
            )
        }

        if (showChatInfo && activeChat != null) {
            val current = activeChat!!
            ChatInfoSheet(
                chat = current,
                currentUserId = currentUserId,
                profilesById = profilesById,
                allProfiles = profiles,
                onDismiss = { showChatInfo = false },
                onToggleMute = { viewModel.toggleMute(current) },
                onTogglePin = { viewModel.togglePin(current) },
                onUpdateGroupDetails = { t, d, pub -> viewModel.updateGroupDetails(current, t, d, pub) },
                onAddMembers = { uids -> viewModel.addMembersToGroup(current, uids) },
                onToggleAdminRole = { uid -> viewModel.toggleAdminRole(current, uid) },
                onLeaveChat = { viewModel.leaveChat(current) }
            )
        }
    }
}
