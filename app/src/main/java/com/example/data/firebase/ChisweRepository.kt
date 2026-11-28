package com.example.data.firebase

import com.example.data.model.ChatMessage
import com.example.data.model.ChatRoom
import com.example.data.model.ChatType
import com.example.data.model.MediaAttachmentDraft
import com.example.data.model.MessageSearchResult
import com.example.data.model.MessageStatus
import com.example.data.model.MessageType
import com.example.data.model.PrivateUserAccount
import com.example.data.model.PublicProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.math.absoluteValue

class ChisweRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) { "User must be signed in with Google before accessing Firestore." }
        return uid
    }

    private fun <T> Flow<T>.logFirestoreErrors(
        expectedUid: String,
        operationType: OperationType,
        path: String
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }

    fun observePrivateAccount(userId: String): Flow<PrivateUserAccount?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user private account observation." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        PrivateUserAccount::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .logFirestoreErrors(uid, OperationType.GET, path)
        )
    }

    fun observeMyProfile(userId: String): Flow<PublicProfile?> = flow {
        val uid = requireUserId()
        val path = "profiles/$userId"
        emitAll(
            db.collection("profiles").document(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        PublicProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .logFirestoreErrors(uid, OperationType.GET, path)
        )
    }

    fun observeDiscoverableProfiles(): Flow<List<PublicProfile>> = flow {
        val uid = requireUserId()
        val path = "profiles"
        emitAll(
            db.collection("profiles")
                .whereEqualTo("discoverable", true)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PublicProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.displayName.lowercase() }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeMyChats(userId: String): Flow<List<ChatRoom>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user chat list observation." }
        val path = "chats"
        emitAll(
            db.collection("chats")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<ChatRoom> { uid in it.pinnedByUids }
                            .thenByDescending { it.lastMessageAt ?: it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                    )
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observePublicChats(): Flow<List<ChatRoom>> = flow {
        val uid = requireUserId()
        val path = "chats"
        emitAll(
            db.collection("chats")
                .whereEqualTo("publicChat", true)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.memberUids.size }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeChat(chatId: String): Flow<ChatRoom?> = flow {
        val uid = requireUserId()
        val path = "chats/$chatId"
        emitAll(
            db.collection("chats").document(chatId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        ChatRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .logFirestoreErrors(uid, OperationType.GET, path)
        )
    }

    fun observeMessages(chatId: String, currentUserId: String, isPublicChat: Boolean): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        val path = "chats/$chatId/messages"
        val query = if (isPublicChat) {
            db.collection("chats").document(chatId).collection("messages")
                .whereEqualTo("publicChat", true)
        } else {
            db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("memberUids", currentUserId)
        }
        emitAll(
            query.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun ensureUserInitialized(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        return try {
            val accountRef = db.collection("users").document(uid)
            val accountSnap = accountRef.get().await()
            if (!accountSnap.exists()) {
                val accountPayload = mapOf(
                    "userId" to uid,
                    "email" to user.email?.take(200),
                    "darkTheme" to false,
                    "notificationsEnabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                accountRef.set(accountPayload).await()
            }

            val profileRef = db.collection("profiles").document(uid)
            val profileSnap = profileRef.get().await()
            val displayName = (user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                ?: "Chiswe User").take(60)
            val baseHandle = sanitizeUsername(
                user.email?.substringBefore("@") ?: displayName,
                uid
            )
            if (!profileSnap.exists()) {
                val profilePayload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "username" to baseHandle,
                    "bio" to "Hey there! I'm on Chiswe.",
                    "avatarColor" to (uid.hashCode().absoluteValue % 12).toLong(),
                    "online" to true,
                    "discoverable" to true,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                profileRef.set(profilePayload).await()
            } else {
                profileRef.update(
                    mapOf(
                        "online" to true,
                        "lastSeenAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val savedChatId = "saved_$uid"
            val savedChatRef = db.collection("chats").document(savedChatId)
            val savedSnap = savedChatRef.get().await()
            if (!savedSnap.exists()) {
                val savedPayload = mapOf(
                    "chatType" to ChatType.DIRECT.name,
                    "title" to "Saved Messages",
                    "description" to "Your personal cloud storage for notes, files, and links.",
                    "ownerId" to uid,
                    "memberUids" to listOf(uid),
                    "adminUids" to listOf(uid),
                    "pinnedByUids" to emptyList<String>(),
                    "mutedByUids" to emptyList<String>(),
                    "archivedByUids" to emptyList<String>(),
                    "typingUids" to emptyList<String>(),
                    "unreadCounts" to mapOf(uid to 0L),
                    "publicChat" to false,
                    "lastMessageText" to "Tap to save notes, media, or files in the cloud",
                    "lastMessageSenderId" to uid,
                    "lastMessageSenderName" to displayName,
                    "lastMessageType" to MessageType.TEXT.name,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                savedChatRef.set(savedPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun updatePresence(online: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        val path = "profiles/$uid"
        return try {
            db.collection("profiles").document(uid).update(
                mapOf(
                    "online" to online,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateThemePreference(darkTheme: Boolean): Result<Unit> {
        val uid = requireUserId()
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "darkTheme" to darkTheme,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateNotificationsEnabled(enabled: Boolean): Result<Unit> {
        val uid = requireUserId()
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "notificationsEnabled" to enabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        displayName: String,
        username: String,
        bio: String,
        avatarColor: Int,
        photoBase64: String?
    ): Result<Unit> {
        val uid = requireUserId()
        val path = "profiles/$uid"
        return try {
            val cleanName = displayName.trim().take(60)
            require(cleanName.isNotEmpty()) { "Display name cannot be empty." }
            val cleanUsername = username.trim().lowercase().removePrefix("@")
            require(cleanUsername.matches(Regex("^[a-z0-9_]{3,32}$"))) {
                "Username must be 3-32 characters using lowercase letters, numbers, or underscores."
            }
            val cleanBio = bio.trim().take(160)
            val payload = mutableMapOf<String, Any>(
                "displayName" to cleanName,
                "username" to cleanUsername,
                "bio" to cleanBio,
                "avatarColor" to avatarColor.coerceIn(0, 11).toLong(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!photoBase64.isNullOrBlank()) {
                require(photoBase64.length <= 150_000) { "Profile photo is too large." }
                payload["photoBase64"] = photoBase64
            }
            db.collection("profiles").document(uid).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun createOrOpenDirectChat(
        myProfile: PublicProfile,
        partnerProfile: PublicProfile
    ): Result<String> {
        val uid = requireUserId()
        val partnerUid = partnerProfile.userId
        val chatId = if (partnerUid == uid) {
            "saved_$uid"
        } else {
            val pair = listOf(uid, partnerUid).sorted()
            "dm_${pair[0].take(24)}_${pair[1].take(24)}"
        }
        val path = "chats/$chatId"
        return try {
            val ref = db.collection("chats").document(chatId)
            val snap = ref.get().await()
            if (!snap.exists()) {
                val members = if (partnerUid == uid) listOf(uid) else listOf(uid, partnerUid)
                val title = if (partnerUid == uid) "Saved Messages" else ""
                val payload = mapOf(
                    "chatType" to ChatType.DIRECT.name,
                    "title" to title,
                    "description" to "",
                    "ownerId" to uid,
                    "memberUids" to members,
                    "adminUids" to members,
                    "pinnedByUids" to emptyList<String>(),
                    "mutedByUids" to emptyList<String>(),
                    "archivedByUids" to emptyList<String>(),
                    "typingUids" to emptyList<String>(),
                    "unreadCounts" to members.associateWith { 0L },
                    "publicChat" to false,
                    "lastMessageText" to if (partnerUid == uid) "Personal cloud storage" else "Chat created",
                    "lastMessageSenderId" to uid,
                    "lastMessageSenderName" to myProfile.displayName.ifBlank { "User" },
                    "lastMessageType" to MessageType.TEXT.name,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            }
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createGroupOrChannel(
        ownerProfile: PublicProfile,
        chatType: ChatType,
        title: String,
        handle: String,
        description: String,
        publicChat: Boolean,
        selectedMemberUids: List<String>
    ): Result<String> {
        val uid = requireUserId()
        val docRef = db.collection("chats").document()
        val chatId = docRef.id
        return try {
            val cleanTitle = title.trim().take(80)
            require(cleanTitle.isNotEmpty()) { "Title cannot be empty." }
            val cleanHandle = handle.trim().lowercase().removePrefix("@").take(32)
            val cleanDesc = description.trim().take(300)
            val members = (listOf(uid) + selectedMemberUids).distinct().take(50)
            val payload = mapOf(
                "chatType" to chatType.name,
                "title" to cleanTitle,
                "handle" to cleanHandle.ifBlank { null },
                "description" to cleanDesc,
                "ownerId" to uid,
                "memberUids" to members,
                "adminUids" to listOf(uid),
                "pinnedByUids" to emptyList<String>(),
                "mutedByUids" to emptyList<String>(),
                "archivedByUids" to emptyList<String>(),
                "typingUids" to emptyList<String>(),
                "unreadCounts" to members.associateWith { if (it == uid) 0L else 1L },
                "publicChat" to publicChat,
                "lastMessageText" to when (chatType) {
                    ChatType.CHANNEL -> "Channel \"$cleanTitle\" created"
                    ChatType.GROUP -> "Group \"$cleanTitle\" created"
                    ChatType.DIRECT -> "Chat created"
                },
                "lastMessageSenderId" to uid,
                "lastMessageSenderName" to ownerProfile.displayName.ifBlank { "Admin" },
                "lastMessageType" to MessageType.TEXT.name,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun joinPublicChat(chat: ChatRoom): Result<Unit> {
        val uid = requireUserId()
        val path = "chats/${chat.id}"
        return try {
            if (uid in chat.memberUids) return Result.success(Unit)
            val updatedMembers = (chat.memberUids + uid).distinct().take(50)
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "memberUids" to updatedMembers,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun leaveChat(chat: ChatRoom): Result<Unit> {
        val uid = requireUserId()
        val path = "chats/${chat.id}"
        return try {
            if (uid !in chat.memberUids || chat.typeEnum() == ChatType.DIRECT) {
                return Result.success(Unit)
            }
            val remainingMembers = chat.memberUids.filter { it != uid }
            if (remainingMembers.isEmpty()) return Result.success(Unit)
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "memberUids" to remainingMembers,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun togglePinChat(chat: ChatRoom): Result<Unit> {
        val uid = requireUserId()
        val path = "chats/${chat.id}"
        return try {
            val next = if (uid in chat.pinnedByUids) {
                chat.pinnedByUids - uid
            } else {
                (chat.pinnedByUids + uid).distinct().take(50)
            }
            db.collection("chats").document(chat.id).update(
                mapOf("pinnedByUids" to next, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleMuteChat(chat: ChatRoom): Result<Unit> {
        val uid = requireUserId()
        val path = "chats/${chat.id}"
        return try {
            val next = if (uid in chat.mutedByUids) {
                chat.mutedByUids - uid
            } else {
                (chat.mutedByUids + uid).distinct().take(50)
            }
            db.collection("chats").document(chat.id).update(
                mapOf("mutedByUids" to next, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleArchiveChat(chat: ChatRoom): Result<Unit> {
        val uid = requireUserId()
        val path = "chats/${chat.id}"
        return try {
            val next = if (uid in chat.archivedByUids) {
                chat.archivedByUids - uid
            } else {
                (chat.archivedByUids + uid).distinct().take(50)
            }
            db.collection("chats").document(chat.id).update(
                mapOf("archivedByUids" to next, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setTyping(chat: ChatRoom, isTyping: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        if (uid !in chat.memberUids) return Result.success(Unit)
        val currentlyTyping = uid in chat.typingUids
        if (currentlyTyping == isTyping) return Result.success(Unit)
        val next = if (isTyping) {
            (chat.typingUids + uid).distinct().take(20)
        } else {
            chat.typingUids - uid
        }
        val path = "chats/${chat.id}"
        return try {
            db.collection("chats").document(chat.id).update(
                mapOf("typingUids" to next, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateGroupDetails(
        chat: ChatRoom,
        title: String,
        description: String,
        publicChat: Boolean
    ): Result<Unit> {
        val uid = requireUserId()
        val path = "chats/${chat.id}"
        return try {
            require(uid in chat.adminUids) { "Only admins can update group or channel details." }
            val cleanTitle = title.trim().take(80)
            require(cleanTitle.isNotEmpty()) { "Title cannot be empty." }
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "title" to cleanTitle,
                    "description" to description.trim().take(300),
                    "publicChat" to publicChat,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addMembersToGroup(chat: ChatRoom, newMemberUids: List<String>): Result<Unit> {
        val uid = requireUserId()
        val path = "chats/${chat.id}"
        return try {
            require(uid in chat.adminUids) { "Only admins can add members." }
            val updated = (chat.memberUids + newMemberUids).distinct().take(50)
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "memberUids" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleAdminRole(chat: ChatRoom, targetUid: String): Result<Unit> {
        val uid = requireUserId()
        val path = "chats/${chat.id}"
        return try {
            require(uid in chat.adminUids) { "Only admins can change roles." }
            require(targetUid != chat.ownerId) { "Owner admin role cannot be removed." }
            val updated = if (targetUid in chat.adminUids) {
                chat.adminUids - targetUid
            } else {
                (chat.adminUids + targetUid).distinct().take(20)
            }
            db.collection("chats").document(chat.id).update(
                mapOf(
                    "adminUids" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendMessage(
        chat: ChatRoom,
        senderProfile: PublicProfile,
        text: String,
        replyTo: ChatMessage? = null,
        forwardedFromName: String? = null,
        media: MediaAttachmentDraft? = null
    ): Result<Unit> {
        val uid = requireUserId()
        val messageRef = db.collection("chats").document(chat.id).collection("messages").document()
        return try {
            val cleanText = text.trim().take(4000)
            require(cleanText.isNotEmpty() || media != null) { "Message cannot be empty." }
            if (chat.typeEnum() == ChatType.CHANNEL) {
                require(uid in chat.adminUids) { "Only channel admins can post updates." }
            } else {
                require(uid in chat.memberUids) { "You are not a member of this chat." }
            }

            val messageType = media?.messageType ?: MessageType.TEXT
            val senderName = senderProfile.displayName.ifBlank { "User" }.take(60)
            val status = if (chat.memberUids.size <= 1) MessageStatus.SEEN.name else MessageStatus.SENT.name
            val seenList = listOf(uid)

            val payload = mapOf(
                "chatId" to chat.id,
                "senderId" to uid,
                "senderName" to senderName,
                "memberUids" to chat.memberUids,
                "publicChat" to chat.publicChat,
                "messageType" to messageType.name,
                "text" to cleanText,
                "replyToMessageId" to replyTo?.id?.take(128),
                "replyToSenderName" to replyTo?.senderName?.take(60),
                "replyToPreview" to replyTo?.previewSummary()?.take(200),
                "forwardedFromName" to forwardedFromName?.take(60),
                "mediaName" to media?.mediaName?.take(200),
                "mediaMimeType" to media?.mediaMimeType?.take(100),
                "mediaSizeBytes" to media?.mediaSizeBytes,
                "mediaDurationMs" to media?.mediaDurationMs,
                "mediaPreviewBase64" to media?.mediaPreviewBase64?.take(350_000),
                "localUri" to media?.localUri?.take(500),
                "status" to status,
                "deliveredToUids" to seenList,
                "seenByUids" to seenList,
                "reactions" to emptyMap<String, String>(),
                "edited" to false,
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            messageRef.set(payload).await()

            val summaryText = when (messageType) {
                MessageType.TEXT -> cleanText
                MessageType.IMAGE -> if (cleanText.isNotBlank()) "📷 $cleanText" else "📷 Photo"
                MessageType.VIDEO -> if (cleanText.isNotBlank()) "🎬 $cleanText" else "🎬 Video"
                MessageType.VOICE -> "🎤 Voice note"
                MessageType.FILE -> "📎 ${media?.mediaName ?: "Document"}"
            }.take(500)

            val updatedUnread = chat.unreadCounts.toMutableMap()
            chat.memberUids.forEach { memberUid ->
                if (memberUid == uid) {
                    updatedUnread[memberUid] = 0L
                } else {
                    val prev = (updatedUnread[memberUid] as? Number)?.toLong() ?: 0L
                    updatedUnread[memberUid] = prev + 1L
                }
            }

            db.collection("chats").document(chat.id).update(
                mapOf(
                    "lastMessageText" to summaryText,
                    "lastMessageSenderId" to uid,
                    "lastMessageSenderName" to senderName,
                    "lastMessageType" to messageType.name,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "typingUids" to (chat.typingUids - uid),
                    "unreadCounts" to updatedUnread,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, messageRef.path)
            Result.failure(e)
        }
    }

    suspend fun editMessage(chatId: String, messageId: String, newText: String): Result<Unit> {
        val uid = requireUserId()
        val path = "chats/$chatId/messages/$messageId"
        return try {
            val cleanText = newText.trim().take(4000)
            require(cleanText.isNotEmpty()) { "Edited message cannot be empty." }
            db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "text" to cleanText,
                        "edited" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun softDeleteMessage(chatId: String, messageId: String): Result<Unit> {
        requireUserId()
        val path = "chats/$chatId/messages/$messageId"
        return try {
            db.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "deleted" to true,
                        "text" to "",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markChatMessagesSeen(
        chat: ChatRoom,
        messages: List<ChatMessage>
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        if (uid !in chat.memberUids) return Result.success(Unit)
        return try {
            if (chat.unreadCountFor(uid) > 0) {
                val updatedUnread = chat.unreadCounts.toMutableMap()
                updatedUnread[uid] = 0L
                db.collection("chats").document(chat.id).update(
                    mapOf(
                        "unreadCounts" to updatedUnread,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val unseenMessages = messages.filter { msg ->
                msg.senderId != uid && uid !in msg.seenByUids && !msg.deleted
            }.takeLast(25)

            for (msg in unseenMessages) {
                val delivered = (msg.deliveredToUids + uid).distinct().take(50)
                val seen = (msg.seenByUids + uid).distinct().take(50)
                db.collection("chats").document(chat.id)
                    .collection("messages").document(msg.id)
                    .update(
                        mapOf(
                            "deliveredToUids" to delivered,
                            "seenByUids" to seen,
                            "status" to MessageStatus.SEEN.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/${chat.id}")
            Result.failure(e)
        }
    }

    suspend fun toggleReaction(chatId: String, message: ChatMessage, emoji: String): Result<Unit> {
        val uid = requireUserId()
        val path = "chats/$chatId/messages/${message.id}"
        return try {
            val next = message.reactions.toMutableMap()
            if (next[uid] == emoji) {
                next.remove(uid)
            } else {
                next[uid] = emoji
            }
            db.collection("chats").document(chatId)
                .collection("messages").document(message.id)
                .update(
                    mapOf(
                        "reactions" to next,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun searchMessagesAcrossChats(
        chats: List<ChatRoom>,
        query: String
    ): Result<List<MessageSearchResult>> {
        val uid = requireUserId()
        val cleanQuery = query.trim().lowercase()
        if (cleanQuery.length < 2) return Result.success(emptyList())
        return try {
            val matches = mutableListOf<MessageSearchResult>()
            for (chat in chats.take(15)) {
                val msgQuery = if (chat.publicChat) {
                    db.collection("chats").document(chat.id).collection("messages")
                        .whereEqualTo("publicChat", true)
                        .limit(40)
                } else {
                    db.collection("chats").document(chat.id).collection("messages")
                        .whereArrayContains("memberUids", uid)
                        .limit(40)
                }
                val snap = msgQuery.get().await()
                val items = snap.toObjects(
                    ChatMessage::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                items.filter { !it.deleted && (it.text.lowercase().contains(cleanQuery) || (it.mediaName?.lowercase()?.contains(cleanQuery) == true)) }
                    .forEach { matches.add(MessageSearchResult(chat = chat, message = it)) }
            }
            Result.success(matches.sortedByDescending { it.message.createdAt ?: Timestamp(0, 0) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "chats/*/messages")
            Result.failure(e)
        }
    }

    private fun sanitizeUsername(raw: String, uid: String): String {
        val cleaned = raw.lowercase()
            .replace(Regex("[^a-z0-9_]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
        return if (cleaned.length >= 3) {
            cleaned.take(24)
        } else {
            "user_${uid.take(6).lowercase().replace(Regex("[^a-z0-9_]"), "0")}"
        }
    }
}
