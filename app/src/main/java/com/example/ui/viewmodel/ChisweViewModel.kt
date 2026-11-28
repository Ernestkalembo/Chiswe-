package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.ChisweRepository
import com.example.data.firebase.unwrapFirestoreMessage
import com.example.data.model.ChatFilterTab
import com.example.data.model.ChatMessage
import com.example.data.model.ChatRoom
import com.example.data.model.ChatType
import com.example.data.model.MediaAttachmentDraft
import com.example.data.model.MessageSearchResult
import com.example.data.model.PrivateUserAccount
import com.example.data.model.PublicProfile
import com.example.data.model.UiState
import com.example.util.ThemePreferenceStore
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ActiveChatComposerState(
    val text: String = "",
    val replyTo: ChatMessage? = null,
    val editingMessage: ChatMessage? = null,
    val pendingMedia: MediaAttachmentDraft? = null,
    val isSending: Boolean = false
)

data class GlobalSearchUiState(
    val query: String = "",
    val matchingPeople: List<PublicProfile> = emptyList(),
    val matchingPublicChats: List<ChatRoom> = emptyList(),
    val matchingMyChats: List<ChatRoom> = emptyList(),
    val matchingMessages: List<MessageSearchResult> = emptyList(),
    val isSearchingMessages: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChisweViewModel(
    private val repository: ChisweRepository,
    private val themeStore: ThemePreferenceStore,
    val currentUserId: String
) : ViewModel() {

    private val _selectedChatId = MutableStateFlow<String?>(null)
    val selectedChatId: StateFlow<String?> = _selectedChatId.asStateFlow()

    private val _selectedFilter = MutableStateFlow(ChatFilterTab.ALL)
    val selectedFilter: StateFlow<ChatFilterTab> = _selectedFilter.asStateFlow()

    private val _composerState = MutableStateFlow(ActiveChatComposerState())
    val composerState: StateFlow<ActiveChatComposerState> = _composerState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    private val _messageSearchResults = MutableStateFlow<List<MessageSearchResult>>(emptyList())
    private val _isSearchingMessages = MutableStateFlow(false)

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    private val _isDarkThemeOverride = MutableStateFlow<Boolean?>(null)

    private var typingDebounceJob: Job? = null
    private var messageSearchJob: Job? = null

    val privateAccount: StateFlow<PrivateUserAccount?> = repository.observePrivateAccount(currentUserId)
        .catch { error ->
            unwrapOrThrow(error, "Error observing account")
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    val myProfile: StateFlow<PublicProfile?> = repository.observeMyProfile(currentUserId)
        .catch { error ->
            unwrapOrThrow(error, "Error observing profile")
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    val discoverableProfiles: StateFlow<List<PublicProfile>> = repository.observeDiscoverableProfiles()
        .catch { error ->
            unwrapOrThrow(error, "Error observing profiles")
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val profilesById: StateFlow<Map<String, PublicProfile>> = discoverableProfiles
        .map { list -> list.associateBy { it.userId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyMap())

    val chatsState: StateFlow<UiState<List<ChatRoom>>> = repository.observeMyChats(currentUserId)
        .asUiState("Failed to load chats")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val publicChats: StateFlow<List<ChatRoom>> = repository.observePublicChats()
        .catch { error ->
            unwrapOrThrow(error, "Error observing public chats")
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    val darkThemeEnabled: StateFlow<Boolean> = combine(
        themeStore.darkThemeFlow,
        privateAccount,
        _isDarkThemeOverride
    ) { localPref, account, override ->
        override ?: localPref ?: account?.darkTheme ?: false
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), false)

    val activeChat: StateFlow<ChatRoom?> = _selectedChatId.flatMapLatest { chatId ->
        if (chatId.isNullOrBlank()) {
            flowOf(null)
        } else {
            repository.observeChat(chatId)
                .catch { error ->
                    unwrapOrThrow(error, "Error observing active chat")
                    emit(null)
                }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    val activeMessagesState: StateFlow<UiState<List<ChatMessage>>> = activeChat
        .flatMapLatest { chat ->
            if (chat == null) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(chat.id, currentUserId, chat.publicChat)
                    .asUiState("Failed to load messages")
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val searchState: StateFlow<GlobalSearchUiState> = combine(
        _searchQuery,
        discoverableProfiles,
        publicChats,
        chatsState,
        _messageSearchResults,
        _isSearchingMessages
    ) { values ->
        val query = (values[0] as String).trim()
        val lower = query.lowercase()
        @Suppress("UNCHECKED_CAST")
        val people = values[1] as List<PublicProfile>
        @Suppress("UNCHECKED_CAST")
        val pubChats = values[2] as List<ChatRoom>
        @Suppress("UNCHECKED_CAST")
        val myChatsUi = values[3] as UiState<List<ChatRoom>>
        @Suppress("UNCHECKED_CAST")
        val msgResults = values[4] as List<MessageSearchResult>
        val searchingMsgs = values[5] as Boolean

        val myChats = (myChatsUi as? UiState.Success)?.data ?: emptyList()

        if (lower.isEmpty()) {
            GlobalSearchUiState(
                query = query,
                matchingPeople = people.filter { it.userId != currentUserId }.take(15),
                matchingPublicChats = pubChats.take(10),
                matchingMyChats = emptyList(),
                matchingMessages = emptyList(),
                isSearchingMessages = false
            )
        } else {
            val cleanHandleQuery = lower.removePrefix("@")
            GlobalSearchUiState(
                query = query,
                matchingPeople = people.filter {
                    it.userId != currentUserId && (
                        it.displayName.lowercase().contains(lower) ||
                            it.username.lowercase().contains(cleanHandleQuery) ||
                            it.bio.lowercase().contains(lower)
                        )
                },
                matchingPublicChats = pubChats.filter {
                    it.title.lowercase().contains(lower) ||
                        (it.handle?.lowercase()?.contains(cleanHandleQuery) == true) ||
                        it.description.lowercase().contains(lower)
                },
                matchingMyChats = myChats.filter {
                    it.title.lowercase().contains(lower) ||
                        it.lastMessageText.lowercase().contains(lower)
                },
                matchingMessages = msgResults,
                isSearchingMessages = searchingMsgs
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), GlobalSearchUiState())

    init {
        viewModelScope.launch {
            val user = Firebase.auth.currentUser
            if (user != null && user.uid == currentUserId) {
                repository.ensureUserInitialized(user).onFailure { err ->
                    _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Account sync issue"))
                }
            }
        }
    }

    fun selectFilter(tab: ChatFilterTab) {
        _selectedFilter.value = tab
    }

    fun openChat(chatId: String) {
        if (_selectedChatId.value != chatId) {
            _composerState.value = ActiveChatComposerState()
        }
        _selectedChatId.value = chatId
    }

    fun closeChat() {
        val current = activeChat.value
        if (current != null) {
            viewModelScope.launch { repository.setTyping(current, false) }
        }
        _selectedChatId.value = null
        _composerState.value = ActiveChatComposerState()
    }

    fun markMessagesSeenIfNeeded(chat: ChatRoom, messages: List<ChatMessage>) {
        viewModelScope.launch {
            repository.markChatMessagesSeen(chat, messages)
        }
    }

    fun updateComposerText(newText: String) {
        _composerState.value = _composerState.value.copy(text = newText)
        val chat = activeChat.value ?: return
        if (chat.typeEnum() == ChatType.CHANNEL && currentUserId !in chat.adminUids) return

        typingDebounceJob?.cancel()
        if (newText.isNotBlank()) {
            viewModelScope.launch { repository.setTyping(chat, true) }
            typingDebounceJob = viewModelScope.launch {
                delay(2500L)
                repository.setTyping(chat, false)
            }
        } else {
            viewModelScope.launch { repository.setTyping(chat, false) }
        }
    }

    fun startReply(message: ChatMessage) {
        _composerState.value = _composerState.value.copy(
            replyTo = message,
            editingMessage = null
        )
    }

    fun startEdit(message: ChatMessage) {
        _composerState.value = _composerState.value.copy(
            text = message.text,
            editingMessage = message,
            replyTo = null,
            pendingMedia = null
        )
    }

    fun clearReplyOrEdit() {
        val wasEditing = _composerState.value.editingMessage != null
        _composerState.value = _composerState.value.copy(
            text = if (wasEditing) "" else _composerState.value.text,
            replyTo = null,
            editingMessage = null
        )
    }

    fun attachMediaDraft(draft: MediaAttachmentDraft) {
        _composerState.value = _composerState.value.copy(pendingMedia = draft, editingMessage = null)
    }

    fun clearPendingMedia() {
        _composerState.value = _composerState.value.copy(pendingMedia = null)
    }

    fun sendCurrentMessage() {
        val chat = activeChat.value ?: return
        val profile = myProfile.value ?: PublicProfile(userId = currentUserId, displayName = "User")
        val state = _composerState.value
        if (state.isSending) return

        viewModelScope.launch {
            _composerState.value = state.copy(isSending = true)
            val editing = state.editingMessage
            val result = if (editing != null) {
                repository.editMessage(chat.id, editing.id, state.text)
            } else {
                repository.sendMessage(
                    chat = chat,
                    senderProfile = profile,
                    text = state.text,
                    replyTo = state.replyTo,
                    media = state.pendingMedia
                )
            }
            result.onSuccess {
                _composerState.value = ActiveChatComposerState()
            }.onFailure { err ->
                _composerState.value = _composerState.value.copy(isSending = false)
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Failed to send message"))
            }
        }
    }

    fun sendVoiceNoteDraft(draft: MediaAttachmentDraft) {
        val chat = activeChat.value ?: return
        val profile = myProfile.value ?: PublicProfile(userId = currentUserId, displayName = "User")
        viewModelScope.launch {
            repository.sendMessage(
                chat = chat,
                senderProfile = profile,
                text = "",
                replyTo = _composerState.value.replyTo,
                media = draft
            ).onSuccess {
                _composerState.value = _composerState.value.copy(replyTo = null)
            }.onFailure { err ->
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Failed to send voice note"))
            }
        }
    }

    fun deleteMessage(message: ChatMessage) {
        val chat = activeChat.value ?: return
        viewModelScope.launch {
            repository.softDeleteMessage(chat.id, message.id).onFailure { err ->
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Could not delete message"))
            }
        }
    }

    fun toggleReaction(message: ChatMessage, emoji: String) {
        val chat = activeChat.value ?: return
        viewModelScope.launch {
            repository.toggleReaction(chat.id, message, emoji).onFailure { err ->
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Could not add reaction"))
            }
        }
    }

    fun forwardMessageToChat(message: ChatMessage, targetChat: ChatRoom) {
        val profile = myProfile.value ?: PublicProfile(userId = currentUserId, displayName = "User")
        val mediaDraft = if (message.typeEnum() != com.example.data.model.MessageType.TEXT) {
            MediaAttachmentDraft(
                messageType = message.typeEnum(),
                mediaName = message.mediaName ?: "Attachment",
                mediaMimeType = message.mediaMimeType ?: "application/octet-stream",
                mediaSizeBytes = message.mediaSizeBytes ?: 0L,
                mediaDurationMs = message.mediaDurationMs,
                mediaPreviewBase64 = message.mediaPreviewBase64,
                localUri = message.localUri
            )
        } else null

        viewModelScope.launch {
            repository.sendMessage(
                chat = targetChat,
                senderProfile = profile,
                text = message.text,
                forwardedFromName = message.forwardedFromName ?: message.senderName,
                media = mediaDraft
            ).onSuccess {
                _snackbarEvents.tryEmit("Forwarded message")
                openChat(targetChat.id)
            }.onFailure { err ->
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Failed to forward message"))
            }
        }
    }

    fun startDirectChat(partner: PublicProfile, onOpened: (String) -> Unit = {}) {
        val me = myProfile.value ?: PublicProfile(userId = currentUserId, displayName = "User")
        viewModelScope.launch {
            repository.createOrOpenDirectChat(me, partner).onSuccess { chatId ->
                openChat(chatId)
                onOpened(chatId)
            }.onFailure { err ->
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Could not start chat"))
            }
        }
    }

    fun openSavedMessages(onOpened: (String) -> Unit = {}) {
        val me = myProfile.value ?: PublicProfile(userId = currentUserId, displayName = "User")
        startDirectChat(me, onOpened)
    }

    fun createGroupOrChannel(
        chatType: ChatType,
        title: String,
        handle: String,
        description: String,
        publicChat: Boolean,
        selectedMemberUids: List<String>,
        onCreated: (String) -> Unit = {}
    ) {
        val me = myProfile.value ?: PublicProfile(userId = currentUserId, displayName = "User")
        viewModelScope.launch {
            repository.createGroupOrChannel(
                ownerProfile = me,
                chatType = chatType,
                title = title,
                handle = handle,
                description = description,
                publicChat = publicChat,
                selectedMemberUids = selectedMemberUids
            ).onSuccess { chatId ->
                openChat(chatId)
                onCreated(chatId)
            }.onFailure { err ->
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Could not create ${chatType.name.lowercase()}"))
            }
        }
    }

    fun joinPublicChat(chat: ChatRoom, onJoined: () -> Unit = {}) {
        viewModelScope.launch {
            repository.joinPublicChat(chat).onSuccess {
                openChat(chat.id)
                onJoined()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Could not join"))
            }
        }
    }

    fun leaveChat(chat: ChatRoom, onLeft: () -> Unit = {}) {
        viewModelScope.launch {
            repository.leaveChat(chat).onSuccess {
                if (_selectedChatId.value == chat.id) {
                    _selectedChatId.value = null
                }
                onLeft()
                _snackbarEvents.tryEmit("Left ${chat.title.ifBlank { "chat" }}")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Could not leave chat"))
            }
        }
    }

    fun togglePin(chat: ChatRoom) {
        viewModelScope.launch {
            repository.togglePinChat(chat).onFailure { err ->
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Could not update pin"))
            }
        }
    }

    fun toggleMute(chat: ChatRoom) {
        viewModelScope.launch {
            repository.toggleMuteChat(chat).onFailure { err ->
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Could not update mute"))
            }
        }
    }

    fun toggleArchive(chat: ChatRoom) {
        viewModelScope.launch {
            repository.toggleArchiveChat(chat).onFailure { err ->
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Could not archive chat"))
            }
        }
    }

    fun updateGroupDetails(chat: ChatRoom, title: String, description: String, publicChat: Boolean) {
        viewModelScope.launch {
            repository.updateGroupDetails(chat, title, description, publicChat).onSuccess {
                _snackbarEvents.tryEmit("Updated details")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Failed to update details"))
            }
        }
    }

    fun addMembersToGroup(chat: ChatRoom, newMemberUids: List<String>) {
        if (newMemberUids.isEmpty()) return
        viewModelScope.launch {
            repository.addMembersToGroup(chat, newMemberUids).onSuccess {
                _snackbarEvents.tryEmit("Members added")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Failed to add members"))
            }
        }
    }

    fun toggleAdminRole(chat: ChatRoom, targetUid: String) {
        viewModelScope.launch {
            repository.toggleAdminRole(chat, targetUid).onFailure { err ->
                _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Could not change admin role"))
            }
        }
    }

    fun updateProfile(
        displayName: String,
        username: String,
        bio: String,
        avatarColor: Int,
        photoBase64: String?,
        onSaved: () -> Unit
    ) {
        viewModelScope.launch {
            repository.updateProfile(displayName, username, bio, avatarColor, photoBase64)
                .onSuccess {
                    _snackbarEvents.tryEmit("Profile updated")
                    onSaved()
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit(unwrapFirestoreMessage(err, "Invalid profile details"))
                }
        }
    }

    fun toggleOnlineStatus(online: Boolean) {
        viewModelScope.launch {
            repository.updatePresence(online)
        }
    }

    fun toggleDarkTheme(enabled: Boolean) {
        _isDarkThemeOverride.value = enabled
        viewModelScope.launch {
            themeStore.setDarkTheme(enabled)
            repository.updateThemePreference(enabled)
        }
    }

    fun toggleNotifications(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateNotificationsEnabled(enabled)
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        messageSearchJob?.cancel()
        if (query.trim().length < 2) {
            _messageSearchResults.value = emptyList()
            _isSearchingMessages.value = false
            return
        }
        val currentChats = (chatsState.value as? UiState.Success)?.data ?: emptyList()
        messageSearchJob = viewModelScope.launch {
            delay(300L)
            _isSearchingMessages.value = true
            repository.searchMessagesAcrossChats(currentChats, query)
                .onSuccess { results ->
                    _messageSearchResults.value = results
                }
            _isSearchingMessages.value = false
        }
    }

    suspend fun prepareSignOut() {
        val current = activeChat.value
        if (current != null) {
            repository.setTyping(current, false)
        }
        repository.updatePresence(false)
    }

    private fun <T> Flow<T>.asUiState(fallbackError: String): Flow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Stream error: $fallbackError", root)
                emit(UiState.Error(root.localizedMessage ?: fallbackError))
            }

    private fun unwrapOrThrow(error: Throwable, logMessage: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        Log.w(TAG, logMessage, firestoreError ?: error)
    }

    private companion object {
        const val TAG = "ChisweVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
