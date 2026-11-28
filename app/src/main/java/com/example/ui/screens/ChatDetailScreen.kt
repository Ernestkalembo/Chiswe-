package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.ChatMessage
import com.example.data.model.ChatRoom
import com.example.data.model.ChatType
import com.example.data.model.PublicProfile
import com.example.data.model.UiState
import com.example.ui.components.ChisweAvatar
import com.example.ui.components.MessageBubbleItem
import com.example.ui.components.formatLastSeen
import com.example.ui.components.resolveChatPartner
import com.example.ui.components.resolveChatTitle
import com.example.ui.theme.LocalChisweChatColors
import com.example.ui.viewmodel.ActiveChatComposerState
import com.example.util.MediaHelper
import com.example.util.VoiceNotePlayer
import com.example.util.VoiceNoteRecorder
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
    chat: ChatRoom,
    messagesState: UiState<List<ChatMessage>>,
    composerState: ActiveChatComposerState,
    currentUserId: String,
    profilesById: Map<String, PublicProfile>,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onMarkSeen: (List<ChatMessage>) -> Unit,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onStartReply: (ChatMessage) -> Unit,
    onStartEdit: (ChatMessage) -> Unit,
    onClearReplyOrEdit: () -> Unit,
    onDeleteMessage: (ChatMessage) -> Unit,
    onForwardMessage: (ChatMessage) -> Unit,
    onToggleReaction: (ChatMessage, String) -> Unit,
    onAttachMedia: (com.example.data.model.MediaAttachmentDraft) -> Unit,
    onClearPendingMedia: () -> Unit,
    onSendVoiceNote: (com.example.data.model.MediaAttachmentDraft) -> Unit,
    onJoinChannel: () -> Unit,
    onToggleMute: () -> Unit,
    onOpenChatInfo: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    if (showBackButton) {
        BackHandler(onBack = onBack)
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chatColors = LocalChisweChatColors.current
    val listState = rememberLazyListState()

    val partner = remember(chat, profilesById) { resolveChatPartner(chat, currentUserId, profilesById) }
    val title = remember(chat, profilesById) { resolveChatTitle(chat, currentUserId, profilesById) }
    val isSaved = chat.isSavedMessages(currentUserId)
    val chatType = chat.typeEnum()
    val canPost = chatType != ChatType.CHANNEL || currentUserId in chat.adminUids
    val isMember = currentUserId in chat.memberUids
    val isMuted = currentUserId in chat.mutedByUids

    val typingNames = remember(chat.typingUids, profilesById) {
        chat.typingUids.filter { it != currentUserId }
            .mapNotNull { profilesById[it]?.displayName }
    }

    val subtitle = when {
        typingNames.isNotEmpty() -> "${typingNames.joinToString(", ")} typing..."
        isSaved -> "cloud storage"
        chatType == ChatType.DIRECT -> formatLastSeen(partner)
        chatType == ChatType.GROUP -> "${chat.memberUids.size} members"
        else -> "${chat.memberUids.size} subscribers"
    }

    val voiceRecorder = remember(context) { VoiceNoteRecorder(context) }
    val voicePlayer = remember(context) { VoiceNotePlayer(context) }
    var isRecordingVoice by remember { mutableStateOf(false) }
    var playingVoiceId by remember { mutableStateOf<String?>(null) }

    var showAttachSheet by remember { mutableStateOf(false) }
    var selectedMessageForActions by remember { mutableStateOf<ChatMessage?>(null) }
    var previewImageMessage by remember { mutableStateOf<ChatMessage?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            voiceRecorder.stopSilently()
            voicePlayer.stop()
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val draft = MediaHelper.buildImageAttachment(context, uri)
                onAttachMedia(draft)
            }
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val draft = MediaHelper.buildVideoAttachment(context, uri)
                onAttachMedia(draft)
            }
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val draft = MediaHelper.buildDocumentAttachment(context, uri)
                onAttachMedia(draft)
            }
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (voiceRecorder.startRecording()) {
                isRecordingVoice = true
            } else {
                onShowMessage("Could not start audio recording")
            }
        } else {
            onShowMessage("Microphone permission is required to record voice notes")
        }
    }

    val messages = (messagesState as? UiState.Success)?.data ?: emptyList()

    LaunchedEffect(messages.size, chat.id) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
            onMarkSeen(messages)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("chat_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to chats"
                            )
                        }
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenChatInfo() }
                            .padding(vertical = 4.dp)
                            .testTag("chat_header_info")
                    ) {
                        ChisweAvatar(
                            title = title,
                            colorIndex = (partner?.avatarColor ?: chat.id.hashCode()).toInt(),
                            photoBase64 = partner?.photoBase64 ?: chat.photoBase64,
                            size = 40.dp,
                            online = partner?.online == true,
                            isSavedMessages = isSaved,
                            chatType = chatType
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (typingNames.isNotEmpty() || partner?.online == true) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenChatInfo,
                        modifier = Modifier.testTag("chat_info_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = "Chat info"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(chatColors.chatCanvas)
                .imePadding()
                .navigationBarsPadding()
        ) {
            Box(modifier = Modifier.weight(1f)) {
                when (messagesState) {
                    is UiState.Loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    is UiState.Error -> {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = messagesState.message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    is UiState.Success -> {
                        if (messages.isEmpty()) {
                            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Text(
                                        text = if (canPost) "No messages yet. Say hello!" else "No channel posts yet.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(vertical = 10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(messages, key = { it.id }) { msg ->
                                    MessageBubbleItem(
                                        message = msg,
                                        currentUserId = currentUserId,
                                        chatType = chatType,
                                        isPlayingVoice = playingVoiceId == msg.id,
                                        onMessageClick = { selectedMessageForActions = it },
                                        onReactionClick = { m, emoji -> onToggleReaction(m, emoji) },
                                        onPlayVoiceClick = { m ->
                                            if (playingVoiceId == m.id) {
                                                voicePlayer.stop()
                                                playingVoiceId = null
                                            } else {
                                                val started = voicePlayer.play(
                                                    messageId = m.id,
                                                    localUri = m.localUri,
                                                    audioBase64 = m.mediaPreviewBase64
                                                ) {
                                                    playingVoiceId = null
                                                }
                                                playingVoiceId = if (started) m.id else null
                                                if (!started) {
                                                    onShowMessage("Voice note unavailable on this device")
                                                }
                                            }
                                        },
                                        onImageClick = { previewImageMessage = it },
                                        onOpenAttachmentClick = { m ->
                                            MediaHelper.openAttachment(context, m.localUri, m.mediaMimeType)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (canPost) {
                if (composerState.replyTo != null || composerState.editingMessage != null) {
                    val isEdit = composerState.editingMessage != null
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isEdit) Icons.Filled.Edit else Icons.AutoMirrored.Filled.Reply,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isEdit) "Edit message" else "Reply to ${composerState.replyTo?.senderName ?: ""}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (isEdit) composerState.editingMessage?.text ?: "" else composerState.replyTo?.previewSummary() ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = onClearReplyOrEdit) {
                                Icon(Icons.Filled.Close, contentDescription = "Cancel reply or edit")
                            }
                        }
                    }
                }

                if (composerState.pendingMedia != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AttachFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = composerState.pendingMedia.mediaName,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${composerState.pendingMedia.messageType.name} • ${MediaHelper.formatBytes(composerState.pendingMedia.mediaSizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = onClearPendingMedia) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove attachment")
                            }
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        IconButton(
                            onClick = { showAttachSheet = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("attach_media_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AttachFile,
                                contentDescription = "Attach media or file",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OutlinedTextField(
                            value = composerState.text,
                            onValueChange = onTextChange,
                            placeholder = {
                                Text(
                                    if (isRecordingVoice) "Recording voice note..." else "Message"
                                )
                            },
                            enabled = !isRecordingVoice,
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedBorderColor = Color.Transparent,
                                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("message_composer_input")
                        )

                        Spacer(modifier = Modifier.width(6.dp))

                        val hasSendContent = composerState.text.isNotBlank() || composerState.pendingMedia != null
                        if (hasSendContent) {
                            IconButton(
                                onClick = onSend,
                                enabled = !composerState.isSending,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .testTag("send_message_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send message",
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    if (isRecordingVoice) {
                                        isRecordingVoice = false
                                        val draft = voiceRecorder.stopAndBuildDraft()
                                        if (draft != null) {
                                            onSendVoiceNote(draft)
                                        } else {
                                            onShowMessage("Voice recording was too short")
                                        }
                                    } else {
                                        val hasMic = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (hasMic) {
                                            if (voiceRecorder.startRecording()) {
                                                isRecordingVoice = true
                                            }
                                        } else {
                                            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isRecordingVoice) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.primaryContainer
                                    )
                                    .testTag("voice_record_button")
                            ) {
                                Icon(
                                    imageVector = if (isRecordingVoice) Icons.Filled.Stop else Icons.Filled.Mic,
                                    contentDescription = if (isRecordingVoice) "Stop and send voice note" else "Record voice note",
                                    tint = if (isRecordingVoice) Color.White else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!isMember) {
                            Button(
                                onClick = onJoinChannel,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Icon(Icons.Filled.Campaign, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Subscribe to Channel")
                            }
                        } else {
                            Button(
                                onClick = onToggleMute,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (isMuted) Icons.Filled.Notifications else Icons.Filled.NotificationsOff,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (isMuted) "Unmute Channel" else "Mute Channel")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAttachSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachSheet = false }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    text = "Share Media & Files",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                ListItem(
                    headlineContent = { Text("Photo from Gallery") },
                    supportingContent = { Text("Zero-permission Android Photo Picker") },
                    leadingContent = { Icon(Icons.Filled.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable {
                        showAttachSheet = false
                        photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                )
                ListItem(
                    headlineContent = { Text("Video Clip") },
                    supportingContent = { Text("Select video with preview thumbnail") },
                    leadingContent = { Icon(Icons.Filled.Videocam, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable {
                        showAttachSheet = false
                        videoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    }
                )
                ListItem(
                    headlineContent = { Text("Document or File") },
                    supportingContent = { Text("PDF, archive, text, or any file") },
                    leadingContent = { Icon(Icons.Filled.InsertDriveFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable {
                        showAttachSheet = false
                        documentPickerLauncher.launch(arrayOf("*/*"))
                    }
                )
            }
        }
    }

    selectedMessageForActions?.let { targetMsg ->
        ModalBottomSheet(onDismissRequest = { selectedMessageForActions = null }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                if (!targetMsg.deleted) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        listOf("👍", "❤️", "🔥", "😂", "🎉", "👏").forEach { emoji ->
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        onToggleReaction(targetMsg, emoji)
                                        selectedMessageForActions = null
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(emoji, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }

                if (canPost && !targetMsg.deleted) {
                    ListItem(
                        headlineContent = { Text("Reply") },
                        leadingContent = { Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null) },
                        modifier = Modifier.clickable {
                            onStartReply(targetMsg)
                            selectedMessageForActions = null
                        }
                    )
                }

                if (!targetMsg.deleted) {
                    ListItem(
                        headlineContent = { Text("Forward") },
                        leadingContent = { Icon(Icons.AutoMirrored.Filled.Forward, contentDescription = null) },
                        modifier = Modifier.clickable {
                            onForwardMessage(targetMsg)
                            selectedMessageForActions = null
                        }
                    )
                }

                if (targetMsg.text.isNotBlank() && !targetMsg.deleted) {
                    ListItem(
                        headlineContent = { Text("Copy Text") },
                        leadingContent = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                        modifier = Modifier.clickable {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("Chiswe message", targetMsg.text))
                            onShowMessage("Copied to clipboard")
                            selectedMessageForActions = null
                        }
                    )
                }

                if (targetMsg.senderId == currentUserId && !targetMsg.deleted) {
                    if (targetMsg.text.isNotBlank()) {
                        ListItem(
                            headlineContent = { Text("Edit") },
                            leadingContent = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            modifier = Modifier.clickable {
                                onStartEdit(targetMsg)
                                selectedMessageForActions = null
                            }
                        )
                    }
                    ListItem(
                        headlineContent = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        leadingContent = {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        },
                        modifier = Modifier.clickable {
                            onDeleteMessage(targetMsg)
                            selectedMessageForActions = null
                        }
                    )
                }
            }
        }
    }

    previewImageMessage?.let { imgMsg ->
        ImageViewerDialog(
            message = imgMsg,
            onDismiss = { previewImageMessage = null }
        )
    }
}
