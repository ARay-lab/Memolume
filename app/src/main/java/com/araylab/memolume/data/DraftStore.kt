package com.araylab.memolume.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

internal class DraftStore(context: Context) {
    private val directory = context.noBackupFilesDir
    private val resolver = context.contentResolver
    private val mutex = Mutex()

    suspend fun exists(server: String, account: Account): Boolean =
        withContext(Dispatchers.IO) { fileFor(server, account).baseFile.exists() }

    suspend fun load(server: String, account: Account, memoName: String? = null): Draft? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = fileFor(server, account, memoName)
            val bytes = try {
                file.readFully()
            } catch (error: FileNotFoundException) {
                if (file.baseFile.exists()) throw error
                return@withLock null
            }
            Draft.fromJson(JSONObject(bytes.decodeToString()))
        }
    }

    suspend fun save(
        server: String,
        account: Account,
        draft: Draft?,
        memoName: String? = draft?.edit?.name,
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = fileFor(server, account, memoName)
            if (draft == null || !draft.shouldKeep) {
                file.delete()
                if (file.baseFile.exists()) throw IOException("Could not remove the draft")
                return@withLock
            }
            val json = draft.toJson()
            val stream = file.startWrite()
            try {
                stream.write(json.toString().encodeToByteArray())
                file.finishWrite(stream)
            } catch (error: Exception) {
                file.failWrite(stream)
                throw error
            }
        }
    }

    suspend fun import(draft: Draft, uri: Uri): DraftAttachment = withContext(Dispatchers.IO) {
        val displayName = if (uri.scheme == "content") {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } else uri.lastPathSegment
        val filename = displayName.orEmpty().replace('/', '_').replace('\\', '_').trim()
            .replace(Regex("[\\p{Cntrl}]"), "_").take(200).ifBlank { "attachment" }
        val extension = filename.substringAfterLast('.', "").lowercase()
        val mime = resolver.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: "application/octet-stream"
        val attachment = DraftAttachment(UUID.randomUUID().toString(), filename, mime)
        val destination = attachmentFile(draft, attachment)
        try {
            destination.parentFile?.mkdirs()
            val source = resolver.openInputStream(uri) ?: throw IOException("File could not be opened")
            source.use { input -> destination.outputStream().use { input.copyTo(it) } }
        } catch (error: Exception) {
            destination.delete()
            throw error
        }
        attachment
    }

    fun attachmentFile(draft: Draft, attachment: DraftAttachment): File =
        File(File(directory, "files-${draft.id}"), attachment.id)

    suspend fun removeAttachment(draft: Draft, attachment: DraftAttachment) = withContext(Dispatchers.IO) {
        if (attachment.local) attachmentFile(draft, attachment).delete()
    }

    suspend fun clearAttachments(draft: Draft) = withContext(Dispatchers.IO) {
        File(directory, "files-${draft.id}").deleteRecursively()
    }

    private fun fileFor(server: String, account: Account, memoName: String? = null): AtomicFile {
        val scope = ("$server\n${account.name}" + memoName?.let { "\n$it" }.orEmpty()).encodeToByteArray()
        val digest = MessageDigest.getInstance("SHA-256").digest(scope).joinToString("") { "%02x".format(it) }
        return AtomicFile(File(directory, "draft-$digest.json"))
    }
}
