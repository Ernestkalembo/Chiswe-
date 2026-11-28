package com.example

import com.example.data.model.ChatMessage
import com.example.data.model.ChatRoom
import com.example.data.model.ChatType
import com.example.data.model.MessageStatus
import com.example.data.model.MessageType
import com.example.data.model.PublicProfile
import com.example.ui.components.resolveChatTitle
import com.example.util.MediaHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChisweModelTest {

    @Test
    fun `chat room resolves saved messages and direct partner titles`() {
        val saved = ChatRoom(
            id = "saved_u1",
            chatType = ChatType.DIRECT.name,
            memberUids = listOf("u1")
        )
        assertTrue(saved.isSavedMessages("u1"))
        assertEquals("Saved Messages", resolveChatTitle(saved, "u1", emptyMap()))

        val dm = ChatRoom(
            id = "dm_u1_u2",
            chatType = ChatType.DIRECT.name,
            memberUids = listOf("u1", "u2")
        )
        val profiles = mapOf(
            "u2" to PublicProfile(userId = "u2", displayName = "Maya Lin", username = "maya_lin")
        )
        assertFalse(dm.isSavedMessages("u1"))
        assertEquals("Maya Lin", resolveChatTitle(dm, "u1", profiles))
    }

    @Test
    fun `enum parsing falls back safely on unknown raw values`() {
        assertEquals(ChatType.DIRECT, ChatType.fromRaw("UNKNOWN_TYPE"))
        assertEquals(MessageType.TEXT, MessageType.fromRaw("UNKNOWN_MSG"))
        assertEquals(MessageStatus.SENT, MessageStatus.fromRaw("UNKNOWN_STATUS"))
    }

    @Test
    fun `message preview summary handles deleted and media messages`() {
        val voiceMsg = ChatMessage(messageType = MessageType.VOICE.name, mediaDurationMs = 4500L)
        assertEquals("🎤 Voice message", voiceMsg.previewSummary())

        val deletedMsg = ChatMessage(text = "secret", deleted = true)
        assertEquals("Message deleted", deletedMsg.previewSummary())
    }

    @Test
    fun `media helper formats bytes and durations cleanly`() {
        assertEquals("512 B", MediaHelper.formatBytes(512L))
        assertEquals("1.5 KB", MediaHelper.formatBytes(1536L))
        assertEquals("1:05", MediaHelper.formatDuration(65_000L))
    }
}
