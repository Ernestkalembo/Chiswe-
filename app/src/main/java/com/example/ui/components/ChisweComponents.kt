package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ChatRoom
import com.example.data.model.ChatType
import com.example.data.model.MessageStatus
import com.example.data.model.PublicProfile
import com.example.ui.theme.AvatarPalette
import com.example.ui.theme.LocalChisweChatColors
import com.example.util.MediaHelper
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.absoluteValue

@Composable
fun ChisweAvatar(
    title: String,
    colorIndex: Int = 0,
    photoBase64: String? = null,
    size: Dp = 48.dp,
    online: Boolean = false,
    isSavedMessages: Boolean = false,
    chatType: ChatType? = null
) {
    val chatColors = LocalChisweChatColors.current
    val bgColor = if (isSavedMessages) {
        MaterialTheme.colorScheme.primary
    } else {
        AvatarPalette[colorIndex.absoluteValue % AvatarPalette.size]
    }
    val decodedBitmap = remember(photoBase64) { MediaHelper.decodeBase64Bitmap(photoBase64) }

    Box(modifier = Modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(bgColor),
            contentAlignment = Alignment.Center
        ) {
            when {
                isSavedMessages -> {
                    Icon(
                        imageVector = Icons.Filled.Bookmark,
                        contentDescription = "Saved Messages",
                        tint = Color.White,
                        modifier = Modifier.size(size * 0.48f)
                    )
                }
                decodedBitmap != null -> {
                    Image(
                        bitmap = decodedBitmap.asImageBitmap(),
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                chatType == ChatType.CHANNEL -> {
                    Icon(
                        imageVector = Icons.Filled.Campaign,
                        contentDescription = title,
                        tint = Color.White,
                        modifier = Modifier.size(size * 0.5f)
                    )
                }
                chatType == ChatType.GROUP -> {
                    Icon(
                        imageVector = Icons.Filled.Group,
                        contentDescription = title,
                        tint = Color.White,
                        modifier = Modifier.size(size * 0.5f)
                    )
                }
                else -> {
                    val initials = remember(title) {
                        title.trim()
                            .split(Regex("\\s+"))
                            .filter { it.isNotEmpty() }
                            .take(2)
                            .joinToString("") { it.first().uppercaseChar().toString() }
                            .ifEmpty { "C" }
                    }
                    Text(
                        text = initials,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = (size.value * 0.36f).sp
                    )
                }
            }
        }

        if (online && !isSavedMessages) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = (-1).dp, y = (-1).dp)
                    .size(size * 0.28f)
                    .clip(CircleShape)
                    .background(chatColors.onlineIndicator)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
    }
}

@Composable
fun MessageReadReceiptIcon(
    status: MessageStatus,
    seenCount: Int,
    modifier: Modifier = Modifier
) {
    val chatColors = LocalChisweChatColors.current
    val isSeen = status == MessageStatus.SEEN || seenCount > 1
    val isDelivered = status == MessageStatus.DELIVERED || isSeen
    val tint = if (isSeen) chatColors.seenTick else MaterialTheme.colorScheme.onSurfaceVariant
    Icon(
        imageVector = if (isDelivered) Icons.Filled.DoneAll else Icons.Filled.Done,
        contentDescription = when {
            isSeen -> "Seen"
            isDelivered -> "Delivered"
            else -> "Sent"
        },
        tint = tint,
        modifier = modifier.size(15.dp)
    )
}

fun resolveChatTitle(
    chat: ChatRoom,
    currentUserId: String,
    profilesById: Map<String, PublicProfile>
): String {
    if (chat.isSavedMessages(currentUserId)) return "Saved Messages"
    if (chat.typeEnum() != ChatType.DIRECT) return chat.title.ifBlank { "Untitled" }
    val partnerUid = chat.partnerUid(currentUserId)
    return profilesById[partnerUid]?.displayName?.ifBlank { null }
        ?: chat.title.ifBlank { "Direct Chat" }
}

fun resolveChatPartner(
    chat: ChatRoom,
    currentUserId: String,
    profilesById: Map<String, PublicProfile>
): PublicProfile? {
    if (chat.typeEnum() != ChatType.DIRECT || chat.isSavedMessages(currentUserId)) return null
    val partnerUid = chat.partnerUid(currentUserId) ?: return null
    return profilesById[partnerUid]
}

fun formatChatTimestamp(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: return ""
    val now = Calendar.getInstance()
    val cal = Calendar.getInstance().apply { time = date }
    return if (now.get(Calendar.YEAR) == cal.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == cal.get(Calendar.DAY_OF_YEAR)
    ) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
    } else if (now.get(Calendar.YEAR) == cal.get(Calendar.YEAR)) {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(date)
    } else {
        SimpleDateFormat("MM/dd/yy", Locale.getDefault()).format(date)
    }
}

fun formatMessageTime(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: Date()
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
}

fun formatLastSeen(profile: PublicProfile?): String {
    if (profile == null) return "Offline"
    if (profile.online) return "online"
    val date = profile.lastSeenAt?.toDate() ?: return "last seen recently"
    val diffMs = (System.currentTimeMillis() - date.time).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    return when {
        mins < 1 -> "last seen just now"
        mins < 60 -> "last seen ${mins}m ago"
        mins < 24 * 60 -> "last seen at ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)}"
        else -> "last seen ${SimpleDateFormat("MMM d", Locale.getDefault()).format(date)}"
    }
}
