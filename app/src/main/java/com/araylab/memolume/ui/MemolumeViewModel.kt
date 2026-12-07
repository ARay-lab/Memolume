package com.araylab.memolume.ui

import android.app.Application
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.araylab.memolume.data.Account
import com.araylab.memolume.data.ConnectionStore
import com.araylab.memolume.data.Draft
import com.araylab.memolume.data.DraftStore
import com.araylab.memolume.data.DraftAttachment
import com.araylab.memolume.data.MemoAttachment
import com.araylab.memolume.data.MemoLocation
import com.araylab.memolume.data.MemoVisibility
import com.araylab.memolume.data.Failure
import com.araylab.memolume.data.Memo
import com.araylab.memolume.data.MemosApi
import com.araylab.memolume.data.MemosException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal enum class Operation { Restore, Connect, Refresh, More, Disconnect, OpenEditor, CloseEditor, SaveMemo, AddAttachment, OpenAttachment, DeleteMemo }

internal data class MemolumeState(
    val server: String? = null,
    val account: String? = null,
    val memos: List<Memo> = emptyList(),
    val nextPageToken: String? = null,
    val operation: Operation? = null,
    val failedOperation: Operation? = null,
    val failure: Failure? = null,
    val editor: Draft? = null,
    val editorRevision: Int = 0,
    val hasDraft: Boolean = false,
    val savedMemo: Boolean = false,
    val deletedMemo: Boolean = false,
)

internal class MemolumeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val store = ConnectionStore(application)
    private val drafts = DraftStore(application)
    private var autosave: Job? = null
    private val mutableState = MutableStateFlow(MemolumeState())
    val state = mutableState.asStateFlow()

    private var api: MemosApi? = null
    private var account: Account? = null

    init {
        perform(Operation.Restore) {
            val (connection, cachedAccount) = store.load() ?: return@perform
            val client = MemosApi(connection)
            api = client
            mutableState.value = mutableState.value.copy(server = connection.server)
            val user = cachedAccount ?: client.account().also { verified ->
                store.save(connection, verified)
            }
            account = user
            mutableState.value = mutableState.value.copy(
                account = user.label,
                hasDraft = drafts.exists(connection.server, user),
            )
            readMemos()
        }
    }

    fun connect(address: String, token: String) = perform(Operation.Connect) {
        val connection = MemosApi.connection(address, token)
        val client = MemosApi(connection)
        client.checkInstance()
        val verifiedAccount = client.account()
        val page = client.listMemos(verifiedAccount, null)
        store.save(connection, verifiedAccount)
        api = client
        account = verifiedAccount
        mutableState.value = mutableState.value.copy(
            server = connection.server,
            account = verifiedAccount.label,
            memos = page.memos.distinctBy(Memo::name),
            nextPageToken = page.nextPageToken,
            hasDraft = drafts.exists(connection.server, verifiedAccount),
        )
    }

    fun refresh() = perform(Operation.Refresh) { readMemos() }

    fun loadMore() {
        val cursor = mutableState.value.nextPageToken ?: return
        perform(Operation.More) { readMemos(cursor) }
    }

    fun disconnect() = perform(Operation.Disconnect) {
        store.clear()
        api = null
        account = null
        mutableState.value = MemolumeState()
    }

    fun openEditor(memoName: String? = null) = perform(Operation.OpenEditor) {
        val server = mutableState.value.server ?: return@perform
        val user = account ?: return@perform
        val client = api ?: return@perform
        val saved = drafts.load(server, user, memoName)
        val draft = saved ?: if (memoName == null) Draft() else Draft.fromMemo(client.getOwnMemo(user, memoName))
        mutableState.value = mutableState.value.copy(editor = draft, savedMemo = false, deletedMemo = false)
    }

    fun deleteMemo(name: String) = perform(Operation.DeleteMemo) {
        val current = mutableState.value
        if (current.memos.none { it.name == name }) return@perform
        val server = current.server ?: return@perform
        val user = account ?: return@perform
        val client = api ?: return@perform
        val draft = drafts.load(server, user, name)
        client.deleteMemo(name)
        mutableState.value = current.copy(
            memos = current.memos.filterNot { it.name == name },
            nextPageToken = null,
            savedMemo = false,
            deletedMemo = true,
        )
        drafts.save(server, user, null, memoName = name)
        if (draft != null) drafts.clearAttachments(draft)
        readMemos()
    }

    fun updateDraft(content: String) = editDraft { it.copy(content = content) }
    fun setVisibility(value: MemoVisibility) = editDraft { it.copy(visibility = value) }
    fun setLocation(value: MemoLocation?) = editDraft { it.copy(location = value) }
    fun linkMemo(memo: Memo) = editDraft { it.copy(linkedMemos = (it.linkedMemos + memo.name).distinct()) }
    fun unlinkMemo(name: String) = editDraft { it.copy(linkedMemos = it.linkedMemos - name) }

    private fun editDraft(update: (Draft) -> Draft) {
        val current = mutableState.value
        val draft = current.editor ?: return
        if (draft.pending || current.operation != null) return
        val edited = update(draft)
        if (edited == draft) return
        mutableState.value = current.copy(editor = edited, failure = null)
        scheduleAutosave(250)
    }

    fun addAttachments(
        uris: List<Uri>,
        inlineAt: Int? = null,
        temporaryFile: File? = null,
    ) {
        if (uris.isEmpty()) return
        perform(Operation.AddAttachment) {
            val imported = mutableListOf<DraftAttachment>()
            val current = mutableState.value
            val draft = current.editor
            try {
                if (draft == null || draft.pending) return@perform
                val server = current.server ?: return@perform
                val user = account ?: return@perform
                autosave?.cancelAndJoin()
                for (uri in uris) imported += drafts.import(draft, uri)
                val content = if (inlineAt != null) {
                    if (imported.any { !it.mimeType.startsWith("image/") }) {
                        throw MemosException(Failure.AttachmentRejected)
                    }
                    val position = inlineAt.coerceIn(0, draft.content.length)
                    val images = imported.joinToString("\n\n", transform = DraftAttachment::imageMarkdown)
                    draft.content.substring(0, position) + "\n\n" + images + "\n\n" + draft.content.substring(position)
                } else draft.content
                val updated = draft.copy(content = content, attachments = draft.attachments + imported)
                drafts.save(server, user, updated)
                mutableState.value = current.copy(editor = updated, editorRevision = current.editorRevision + 1)
            } catch (error: Exception) {
                if (draft != null) imported.forEach { drafts.removeAttachment(draft, it) }
                throw error
            } finally {
                temporaryFile?.delete()
            }
        }
    }

    fun removeAttachment(attachment: DraftAttachment) = perform(Operation.AddAttachment) {
        val current = mutableState.value
        val draft = current.editor ?: return@perform
        if (draft.pending) return@perform
        val server = current.server ?: return@perform
        val user = account ?: return@perform
        autosave?.cancelAndJoin()
        val updated = draft.copy(
            attachments = draft.attachments - attachment,
            content = attachment.removeInlineFrom(draft.content),
        )
        drafts.save(server, user, updated)
        mutableState.value = current.copy(editor = updated, editorRevision = current.editorRevision + 1)
        drafts.removeAttachment(draft, attachment)
    }

    fun openAttachment(attachment: MemoAttachment) = perform(Operation.OpenAttachment) {
        val client = api ?: return@perform
        val shared = withContext(Dispatchers.IO) {
            val directory = File(app.cacheDir, "shared-attachments").apply { mkdirs() }
            File.createTempFile("memos-", ".download", directory)
        }
        try {
            client.download(attachment, shared)
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.attachments", shared, attachment.filename)
            app.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, attachment.mimeType.ifBlank { "application/octet-stream" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (error: Exception) {
            shared.delete()
            if (error is CancellationException) throw error
            throw MemosException(Failure.AttachmentRejected)
        }
    }

    suspend fun thumbnail(attachment: MemoAttachment) = withContext(Dispatchers.IO) {
        val client = api ?: return@withContext null
        val file = File.createTempFile("thumb-", ".tmp", app.cacheDir)
        try {
            client.download(attachment, file, thumbnail = true)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1000) sample *= 2
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        } finally {
            file.delete()
        }
    }

    fun flushDraft() {
        if (mutableState.value.operation == null) scheduleAutosave(0)
    }

    fun closeEditor() = perform(Operation.CloseEditor) {
        val current = mutableState.value
        val draft = current.editor ?: return@perform
        val server = current.server ?: return@perform
        val user = account ?: return@perform
        autosave?.cancelAndJoin()
        drafts.save(server, user, draft)
        mutableState.value = current.copy(
            editor = null,
            hasDraft = if (draft.edit == null) draft.shouldKeep else current.hasDraft,
        )
    }

    fun discardEdit() = perform(Operation.CloseEditor) {
        val current = mutableState.value
        val draft = current.editor ?: return@perform
        val edit = draft.edit ?: return@perform
        val server = current.server ?: return@perform
        val user = account ?: return@perform
        autosave?.cancelAndJoin()
        drafts.save(server, user, null, memoName = edit.name)
        drafts.clearAttachments(draft)
        mutableState.value = current.copy(editor = null)
    }

    fun saveMemo() = perform(Operation.SaveMemo) {
        val current = mutableState.value
        val draft = current.editor ?: return@perform
        val server = current.server ?: return@perform
        val client = api ?: return@perform
        val user = account ?: return@perform
        if (!draft.canSave) return@perform

        autosave?.cancelAndJoin()
        drafts.save(server, user, draft)

        val memo = try {
            client.saveMemo(user, draft, file = { drafts.attachmentFile(draft, it) }) {
                if (!draft.pending) {
                    val pending = draft.copy(pending = true)
                    drafts.save(server, user, pending)
                    mutableState.value = current.copy(editor = pending)
                }
            }
        } catch (error: MemosException) {
            if (!draft.pending && error.rejectedWrite) {
                drafts.save(server, user, draft)
                mutableState.value = current.copy(editor = draft)
            }
            throw error
        }
        drafts.save(server, user, null, memoName = draft.edit?.name)
        drafts.clearAttachments(draft)
        val memos = if (draft.edit == null) (listOf(memo) + current.memos).distinctBy(Memo::name)
            else current.memos.map { if (it.name == memo.name) memo else it }
        mutableState.value = current.copy(
            editor = null,
            hasDraft = draft.edit != null && current.hasDraft,
            savedMemo = true,
            deletedMemo = false,
            memos = memos,
        )
    }

    private fun scheduleAutosave(delayMillis: Long) {
        val current = mutableState.value
        val draft = current.editor ?: return
        val server = current.server ?: return
        val user = account ?: return
        val previous = autosave
        previous?.cancel()
        autosave = viewModelScope.launch {
            previous?.join()
            delay(delayMillis)
            try {
                drafts.save(server, user, draft)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                if (mutableState.value.editor == draft && mutableState.value.operation == null) {
                    mutableState.value = mutableState.value.copy(failure = Failure.DeviceStorage)
                }
            }
        }
    }

    private suspend fun readMemos(cursor: String? = null) {
        val client = api ?: return
        val user = account ?: client.account().also { account = it }
        val page = client.listMemos(user, cursor)
        val current = mutableState.value
        val original = if (cursor == null) emptyList() else current.memos
        mutableState.value = current.copy(
            account = user.label,
            memos = (original + page.memos).distinctBy(Memo::name),
            nextPageToken = page.nextPageToken?.takeUnless { it == cursor },
        )
    }

    private fun perform(operation: Operation, block: suspend () -> Unit) {
        val current = mutableState.value
        if (current.operation != null) return
        mutableState.value = current.copy(operation = operation, failure = null, failedOperation = null)
        viewModelScope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(
                    failure = (error as? MemosException)?.failure ?: Failure.DeviceStorage,
                    failedOperation = operation,
                )
            } finally {
                mutableState.value = mutableState.value.copy(operation = null)
            }
        }
    }
}
