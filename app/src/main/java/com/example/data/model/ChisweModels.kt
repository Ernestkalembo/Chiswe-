package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ChatType {
    DIRECT, GROUP, CHANNEL;

    companion object {
        fun fromRaw(raw: String): ChatType =
            entries.firstOrNull { it.name == raw } ?: DIRECT
    }
}

enum class MessageType {
    TEXT, IMAGE, VIDEO, VOICE, FILE;

    companion object {
        fun fromRaw(raw: String): MessageType =
            entries.firstOrNull { it.name == raw } ?: TEXT
    }
}

enum class MessageStatus {
    SENT, DELIVERED, SEEN;

    companion object {
        fun fromRaw(raw: String): MessageStatus =
            entries.firstOrNull { it.name == raw } ?: SENT
    }
}

enum class ChatFilterTab(val label: String) {
    ALL("All"),
    DIRECT("Direct"),
    GROUPS("Groups"),
    CHANNELS("Channels"),
    ARCHIVED("Archived")
}

@Keep
@IgnoreExtraProperties
data class PrivateUserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String? = null,
    val darkTheme: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PublicProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val username: String = "",
    val bio: String = "",
    val avatarColor: Long = 0L,
    val photoBase64: String? = null,
    val online: Boolean = false,
    val discoverable: Boolean = true,
    val lastSeenAt: Timestamp? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatRoom(
    @DocumentId val id: String = "",
    val chatType: String = ChatType.DIRECT.name,
    val title: String = "",
    val handle: String? = null,
    val description: String = "",
    val photoBase64: String? = null,
    val ownerId: String = "",
    val memberUids: List<String> = emptyList(),
    val adminUids: List<String> = emptyList(),
    val pinnedByUids: List<String> = emptyList(),
    val mutedByUids: List<String> = emptyList(),
    val archivedByUids: List<String> = emptyList(),
    val typingUids: List<String> = emptyList(),
    val unreadCounts: Map<String, Long> = emptyMap(),
    val publicChat: Boolean = false,
    val lastMessageText: String = "",
    val lastMessageSenderId: String = "",
    val lastMessageSenderName: String = "",
    val lastMessageType: String = MessageType.TEXT.name,
    val lastMessageAt: Timestamp? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun typeEnum(): ChatType = ChatType.fromRaw(chatType)
    fun isSavedMessages(currentUserId: String): Boolean =
        typeEnum() == ChatType.DIRECT && memberUids.size == 1 && memberUids.firstOrNull() == currentUserId

    fun partnerUid(currentUserId: String): String? =
        if (typeEnum() == ChatType.DIRECT) {
            memberUids.firstOrNull { it != currentUserId } ?: currentUserId
        } else null

    fun unreadCountFor(uid: String): Int =
        (unreadCounts[uid] as? Number)?.toInt() ?: 0
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val publicChat: Boolean = false,
    val messageType: String = MessageType.TEXT.name,
    val text: String = "",
    val replyToMessageId: String? = null,
    val replyToSenderName: String? = null,
    val replyToPreview: String? = null,
    val forwardedFromName: String? = null,
    val mediaName: String? = null,
    val mediaMimeType: String? = null,
    val mediaSizeBytes: Long? = null,
    val mediaDurationMs: Long? = null,
    val mediaPreviewBase64: String? = null,
    val localUri: String? = null,
    val status: String = MessageStatus.SENT.name,
    val deliveredToUids: List<String> = emptyList(),
    val seenByUids: List<String> = emptyList(),
    val reactions: Map<String, String> = emptyMap(),
    val edited: Boolean = false,
    val deleted: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun typeEnum(): MessageType = MessageType.fromRaw(messageType)
    fun statusEnum(): MessageStatus = MessageStatus.fromRaw(status)

    fun previewSummary(): String {
        if (deleted) return "Message deleted"
        return when (typeEnum()) {
            MessageType.TEXT -> text
            MessageType.IMAGE -> if (text.isNotBlank()) "📷 $text" else "📷 Photo"
            MessageType.VIDEO -> if (text.isNotBlank()) "🎬 $text" else "🎬 Video"
            MessageType.VOICE -> "🎤 Voice message"
            MessageType.FILE -> "📎 ${mediaName ?: "Document"}"
        }
    }
}

data class MediaAttachmentDraft(
    val messageType: MessageType,
    val mediaName: String,
    val mediaMimeType: String,
    val mediaSizeBytes: Long,
    val mediaDurationMs: Long? = null,
    val mediaPreviewBase64: String? = null,
    val localUri: String? = null
)

data class MessageSearchResult(
    val chat: ChatRoom,
    val message: ChatMessage
)
