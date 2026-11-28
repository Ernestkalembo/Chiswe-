package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import com.example.data.model.MediaAttachmentDraft
import com.example.data.model.MessageType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

object MediaHelper {
    suspend fun buildImageAttachment(context: Context, uri: Uri): MediaAttachmentDraft =
        withContext(Dispatchers.IO) {
            val meta = readUriMetadata(context, uri, "photo.jpg", "image/jpeg")
            val compressedBase64 = compressImageToBase64(context, uri, maxDim = 640, maxBytes = 110_000)
            MediaAttachmentDraft(
                messageType = MessageType.IMAGE,
                mediaName = meta.first,
                mediaMimeType = meta.second,
                mediaSizeBytes = meta.third,
                mediaPreviewBase64 = compressedBase64,
                localUri = uri.toString()
            )
        }

    suspend fun compressProfileAvatarBase64(context: Context, uri: Uri): String? =
        withContext(Dispatchers.IO) {
            compressImageToBase64(context, uri, maxDim = 256, maxBytes = 60_000)
        }

    suspend fun buildVideoAttachment(context: Context, uri: Uri): MediaAttachmentDraft =
        withContext(Dispatchers.IO) {
            val meta = readUriMetadata(context, uri, "video.mp4", "video/mp4")
            var durationMs: Long? = null
            var thumbBase64: String? = null
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                val frame = retriever.getFrameAtTime(0)
                if (frame != null) {
                    thumbBase64 = bitmapToBase64(frame, maxDim = 480, maxBytes = 85_000)
                }
            } catch (_: Exception) {
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
            val cachedUri = copyUriToCache(context, uri, meta.first) ?: uri.toString()
            MediaAttachmentDraft(
                messageType = MessageType.VIDEO,
                mediaName = meta.first,
                mediaMimeType = meta.second,
                mediaSizeBytes = meta.third,
                mediaDurationMs = durationMs,
                mediaPreviewBase64 = thumbBase64,
                localUri = cachedUri
            )
        }

    suspend fun buildDocumentAttachment(context: Context, uri: Uri): MediaAttachmentDraft =
        withContext(Dispatchers.IO) {
            val meta = readUriMetadata(context, uri, "document.bin", "application/octet-stream")
            val cachedUri = copyUriToCache(context, uri, meta.first) ?: uri.toString()
            MediaAttachmentDraft(
                messageType = MessageType.FILE,
                mediaName = meta.first,
                mediaMimeType = meta.second,
                mediaSizeBytes = meta.third,
                localUri = cachedUri
            )
        }

    fun decodeBase64Bitmap(base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    fun openAttachment(context: Context, localUriString: String?, mimeType: String?) {
        if (localUriString.isNullOrBlank()) return
        try {
            val uri = Uri.parse(localUriString)
            val shareUri = if (uri.scheme == "file") {
                val file = File(uri.path ?: return)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            } else {
                uri
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(shareUri, mimeType ?: "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open attachment"))
        } catch (_: Exception) {
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format("%.1f MB", mb)
    }

    fun formatDuration(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format("%d:%02d", minutes, seconds)
    }

    private fun readUriMetadata(
        context: Context,
        uri: Uri,
        fallbackName: String,
        fallbackMime: String
    ): Triple<String, String, Long> {
        var name = fallbackName
        var size = 0L
        val mime = context.contentResolver.getType(uri) ?: fallbackMime
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) {
                    name = cursor.getString(nameIndex) ?: fallbackName
                }
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    size = cursor.getLong(sizeIndex)
                }
            }
        }
        return Triple(name, mime, size)
    }

    private fun copyUriToCache(context: Context, uri: Uri, filename: String): String? {
        return try {
            val safeName = "${System.currentTimeMillis()}_${filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
            val outFile = File(context.cacheDir, safeName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
            Uri.fromFile(outFile).toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun compressImageToBase64(context: Context, uri: Uri, maxDim: Int, maxBytes: Int): String? {
        return try {
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return null
            bitmapToBase64(rawBitmap, maxDim, maxBytes)
        } catch (_: Exception) {
            null
        }
    }

    private fun bitmapToBase64(rawBitmap: Bitmap, maxDim: Int, maxBytes: Int): String? {
        val ratio = minOf(
            maxDim.toFloat() / rawBitmap.width.coerceAtLeast(1),
            maxDim.toFloat() / rawBitmap.height.coerceAtLeast(1),
            1f
        )
        val targetW = (rawBitmap.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (rawBitmap.height * ratio).toInt().coerceAtLeast(1)
        val scaled = if (ratio < 1f) Bitmap.createScaledBitmap(rawBitmap, targetW, targetH, true) else rawBitmap

        var quality = 80
        var bytes: ByteArray
        do {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            bytes = out.toByteArray()
            quality -= 15
        } while (bytes.size > maxBytes && quality >= 20)

        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
}

class VoiceNoteRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    fun startRecording(): Boolean {
        return try {
            stopSilently()
            val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(64000)
                setAudioSamplingRate(22050)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            outputFile = file
            startedAtMs = System.currentTimeMillis()
            true
        } catch (_: Exception) {
            stopSilently()
            false
        }
    }

    fun stopAndBuildDraft(): MediaAttachmentDraft? {
        val file = outputFile ?: return null
        val duration = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(500L)
        return try {
            recorder?.stop()
            recorder?.release()
            recorder = null
            outputFile = null
            if (!file.exists() || file.length() == 0L) return null
            val bytes = file.readBytes()
            val base64 = if (bytes.size <= 220_000) {
                Base64.encodeToString(bytes, Base64.NO_WRAP)
            } else null
            MediaAttachmentDraft(
                messageType = MessageType.VOICE,
                mediaName = file.name,
                mediaMimeType = "audio/mp4",
                mediaSizeBytes = file.length(),
                mediaDurationMs = duration,
                mediaPreviewBase64 = base64,
                localUri = Uri.fromFile(file).toString()
            )
        } catch (_: Exception) {
            stopSilently()
            null
        }
    }

    fun stopSilently() {
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        outputFile = null
    }
}

class VoiceNotePlayer(private val context: Context) {
    private var player: MediaPlayer? = null
    var currentlyPlayingId: String? = null
        private set

    fun play(
        messageId: String,
        localUri: String?,
        audioBase64: String?,
        onCompleted: () -> Unit
    ): Boolean {
        stop()
        return try {
            val sourceFile: File? = when {
                !localUri.isNullOrBlank() && localUri.startsWith("file:") -> {
                    val f = File(Uri.parse(localUri).path ?: "")
                    if (f.exists()) f else null
                }
                else -> null
            } ?: if (!audioBase64.isNullOrBlank()) {
                val bytes = Base64.decode(audioBase64, Base64.DEFAULT)
                val temp = File(context.cacheDir, "play_$messageId.m4a")
                FileOutputStream(temp).use { it.write(bytes) }
                temp
            } else null

            val mp = MediaPlayer()
            if (sourceFile != null) {
                mp.setDataSource(sourceFile.absolutePath)
            } else if (!localUri.isNullOrBlank()) {
                mp.setDataSource(context, Uri.parse(localUri))
            } else {
                return false
            }
            mp.setOnCompletionListener {
                stop()
                onCompleted()
            }
            mp.prepare()
            mp.start()
            player = mp
            currentlyPlayingId = messageId
            true
        } catch (_: Exception) {
            stop()
            false
        }
    }

    fun stop() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        currentlyPlayingId = null
    }
}
