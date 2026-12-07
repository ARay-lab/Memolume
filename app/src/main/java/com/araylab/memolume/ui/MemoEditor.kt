package com.araylab.memolume.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.araylab.memolume.R
import com.araylab.memolume.data.Draft
import com.araylab.memolume.data.Failure
import com.araylab.memolume.data.MemoVisibility
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun MemoEditor(draft: Draft, state: MemolumeState, model: MemolumeViewModel) {
    var input by remember(draft.id) {
        mutableStateOf(TextFieldValue(draft.content, TextRange(draft.content.length)))
    }
    var focusMode by rememberSaveable(draft.id) { mutableStateOf(false) }
    var preview by rememberSaveable(draft.id) { mutableStateOf(false) }
    var dialog by rememberSaveable(draft.id) { mutableStateOf<ComposerDialog?>(null) }
    var insertionPoint by rememberSaveable(draft.id) { mutableIntStateOf(draft.content.length) }
    var markupImage by remember { mutableStateOf<Bitmap?>(null) }
    var toolError by remember { mutableStateOf<Failure?>(null) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val busy = state.operation != null
    val editable = !busy && !draft.pending

    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        model.addAttachments(it)
    }
    val images = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        model.addAttachments(it, inlineAt = insertionPoint)
    }
    val markupPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val selected = loadAnnotationImage(context, uri)
                    if (selected == null) toolError = Failure.AttachmentRejected
                    else {
                        markupImage = selected
                        dialog = ComposerDialog.Draw
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    toolError = Failure.AttachmentRejected
                }
            }
        }
    }

    // Typing already updates TextFieldValue, including its IME composition and selection.
    LaunchedEffect(state.editorRevision) {
        if (draft.content != input.text) {
            input = TextFieldValue(draft.content, TextRange(insertionPoint.coerceIn(0, draft.content.length)))
        }
    }
    LaunchedEffect(draft.id, preview) {
        if (!preview && !draft.pending) {
            focusRequester.requestFocus()
            withFrameNanos { }
            keyboard?.show()
        }
    }
    BackHandler {
        if (preview) preview = false
        else if (focusMode) focusMode = false
        else if (!busy) model.closeEditor()
    }

    Column(
        modifier = Modifier.widthIn(max = 680.dp).fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(when {
                    preview -> R.string.markdown_preview
                    draft.edit != null -> R.string.edit_memo
                    else -> R.string.new_memo
                }),
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = FontFamily.Serif,
                modifier = Modifier.semantics { heading() },
            )
            TextButton(enabled = !busy, onClick = {
                when {
                    preview -> preview = false
                    focusMode -> focusMode = false
                    else -> {
                        keyboard?.hide()
                        model.closeEditor()
                    }
                }
            }) {
                Text(stringResource(when {
                    preview -> R.string.markdown_source
                    focusMode -> R.string.exit_focus_mode
                    else -> R.string.close
                }))
            }
        }
        if (preview) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                MarkdownPreview(input.text, Modifier.fillMaxWidth())
            }
        } else {
            OutlinedTextField(
                value = input,
                onValueChange = {
                    if (editable) {
                        input = it
                        model.updateDraft(it.text)
                    }
                },
                modifier = Modifier.fillMaxWidth().weight(1f).focusRequester(focusRequester),
                readOnly = !editable,
                label = { Text(stringResource(R.string.memo_text)) },
                placeholder = { Text(stringResource(R.string.memo_prompt)) },
                textStyle = MaterialTheme.typography.bodyLarge,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        }
        if (!focusMode && (draft.attachments.isNotEmpty() || draft.linkedMemos.isNotEmpty() || draft.location != null)) {
            TextButton(onClick = { keyboard?.hide(); dialog = ComposerDialog.Metadata }) {
                Text(stringResource(R.string.memo_details, draft.attachments.size, draft.linkedMemos.size))
            }
        }
        (state.failure ?: toolError)?.let { ErrorText(it) }
        if (draft.edit != null && draft.shouldKeep && !focusMode) {
            TextButton(
                enabled = !busy,
                onClick = {
                    keyboard?.hide()
                    dialog = ComposerDialog.DiscardEdit
                },
            ) { Text(stringResource(R.string.discard_edit)) }
        }
        if (draft.pending && !busy) {
            Text(
                stringResource(R.string.memo_pending),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (!focusMode) {
                InsertMenu(
                    enabled = editable,
                    onSelect = { tool ->
                        insertionPoint = input.selection.end
                        toolError = null
                        keyboard?.hide()
                        when (tool) {
                            ComposerTool.Files -> files.launch(arrayOf("*/*"))
                            ComposerTool.Images -> images.launch(arrayOf("image/*"))
                            ComposerTool.Draw -> dialog = ComposerDialog.Markup
                            ComposerTool.Audio -> dialog = ComposerDialog.Record
                            ComposerTool.Link -> dialog = ComposerDialog.Link
                            ComposerTool.Place -> dialog = ComposerDialog.Location
                            ComposerTool.Focus -> {
                                focusMode = true
                                if (!preview) {
                                    focusRequester.requestFocus()
                                    keyboard?.show()
                                }
                            }
                            ComposerTool.Markdown -> preview = !preview
                        }
                    },
                )
            }
            Box(Modifier.weight(1f)) {
                VisibilityMenu(draft.visibility, editable, model::setVisibility)
            }
            Button(
                onClick = {
                    keyboard?.hide()
                    model.updateDraft(input.text)
                    model.saveMemo()
                },
                enabled = !busy && draft.canSave,
            ) {
                Text(stringResource(when {
                    state.operation == Operation.SaveMemo -> R.string.saving_memo
                    draft.pending -> R.string.retry_save
                    draft.edit == null && draft.visibility == MemoVisibility.PUBLIC -> R.string.publish_memo
                    else -> R.string.save_memo
                }))
            }
        }
    }

    val close = { dialog = null }
    when (dialog) {
        ComposerDialog.Metadata -> DraftDetails(draft, editable, close, model)
        ComposerDialog.Location -> MemoLocationDialog(draft.location, close) {
            model.setLocation(it)
            close()
        }
        ComposerDialog.Record -> RecordMemoDialog(close) { file ->
            model.addAttachments(listOf(Uri.fromFile(file)), temporaryFile = file)
            close()
        }
        ComposerDialog.Markup -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.markup)) },
            text = {
                Column {
                    TextButton(onClick = { markupImage = null; dialog = ComposerDialog.Draw }) {
                        Text(stringResource(R.string.blank_drawing))
                    }
                    TextButton(onClick = { close(); markupPicker.launch(arrayOf("image/*")) }) {
                        Text(stringResource(R.string.annotate_image))
                    }
                }
            },
            confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } },
        )
        ComposerDialog.Draw -> AnnotationDialog(markupImage, close) { file ->
            model.addAttachments(listOf(Uri.fromFile(file)), temporaryFile = file)
            close()
        }
        ComposerDialog.Link -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.link_memo)) },
            text = {
                val candidates = state.memos.filterNot { it.name == draft.edit?.name || it.name in draft.linkedMemos }
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    if (candidates.isEmpty()) Text(stringResource(R.string.no_memos_to_link))
                    candidates.forEach { memo ->
                        TextButton(onClick = { model.linkMemo(memo); close() }) {
                            Text(memo.content.lineSequence().firstOrNull { it.isNotBlank() } ?: memo.name,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } },
        )
        ComposerDialog.DiscardEdit -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.discard_edit)) },
            text = { Text(stringResource(R.string.discard_edit_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    close()
                    model.discardEdit()
                }) { Text(stringResource(R.string.discard_edit)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } },
        )
        null -> Unit
    }
}

private enum class ComposerDialog { Metadata, Location, Record, Markup, Draw, Link, DiscardEdit }

private enum class ComposerTool(val label: Int) {
    Files(R.string.add_attachment),
    Images(R.string.insert_image),
    Draw(R.string.markup),
    Audio(R.string.record_audio),
    Link(R.string.link_memo),
    Place(R.string.add_location),
    Focus(R.string.focus_mode),
    Markdown(R.string.markdown_preview),
}

@Composable
private fun InsertMenu(enabled: Boolean, onSelect: (ComposerTool) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(enabled = enabled, onClick = { open = true }) { Text(stringResource(R.string.add)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ComposerTool.entries.forEach { tool ->
                DropdownMenuItem(
                    text = { Text(stringResource(tool.label)) },
                    onClick = { open = false; onSelect(tool) },
                )
            }
        }
    }
}

@Composable
private fun VisibilityMenu(value: MemoVisibility, enabled: Boolean, change: (MemoVisibility) -> Unit) {
    var open by remember { mutableStateOf(false) }
    TextButton(enabled = enabled, onClick = { open = true }) {
        Text(stringResource(value.label))
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        (listOf(MemoVisibility.PRIVATE, MemoVisibility.PUBLIC) + value).distinct().forEach { option ->
            DropdownMenuItem(
                text = { Text(stringResource(option.label)) },
                onClick = { open = false; change(option) },
            )
        }
    }
}

private val MemoVisibility.label: Int
    get() = when (this) {
        MemoVisibility.PRIVATE -> R.string.memo_visibility
        MemoVisibility.PUBLIC -> R.string.memo_public
        MemoVisibility.PROTECTED -> R.string.memo_protected
        MemoVisibility.SPACE -> R.string.memo_space
    }

@Composable
private fun DraftDetails(draft: Draft, editable: Boolean, close: () -> Unit, model: MemolumeViewModel) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.details)) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                for (attachment in draft.attachments) {
                    Detail(attachment.filename, editable) { model.removeAttachment(attachment) }
                }
                for (link in draft.linkedMemos) {
                    Detail(link, editable) { model.unlinkMemo(link) }
                }
                draft.location?.let {
                    Detail(it.label.ifBlank { "${it.latitude}, ${it.longitude}" }, editable) { model.setLocation(null) }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun Detail(label: String, editable: Boolean, remove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), overflow = TextOverflow.Ellipsis, maxLines = 2)
        TextButton(onClick = remove, enabled = editable) { Text(stringResource(R.string.remove)) }
    }
}
