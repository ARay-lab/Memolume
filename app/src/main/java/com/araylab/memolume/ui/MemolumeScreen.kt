package com.araylab.memolume.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.araylab.memolume.R
import com.araylab.memolume.data.Failure
import com.araylab.memolume.data.Memo
import com.araylab.memolume.data.MemoAttachment
import com.araylab.memolume.data.MemoVisibility
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun MemolumeScreen(state: MemolumeState, model: MemolumeViewModel) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            val draft = state.editor
            when {
                draft != null -> MemoEditor(draft, state, model)
                state.server != null -> Timeline(state, model)
                state.operation == Operation.Restore ->
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                else -> ConnectScreen(state, model::connect)
            }
        }
    }
}

@Composable
private fun ConnectScreen(state: MemolumeState, connect: (String, String) -> Unit) {
    var server by rememberSaveable { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var edited by remember { mutableStateOf(false) }
    val connecting = state.operation == Operation.Connect
    val canConnect = !connecting && server.isNotBlank() && token.isNotBlank()
    val failure = state.failure.takeUnless { edited }
    val focus = LocalFocusManager.current
    val submit = {
        if (canConnect) {
            edited = false
            showToken = false
            focus.clearFocus()
            connect(server, token)
        }
    }

    Column(
        modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 26.dp, end = 26.dp, top = 40.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.displaySmall,
            fontFamily = FontFamily.Serif,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(stringResource(R.string.connect_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            stringResource(R.string.connect_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = server,
            onValueChange = {
                server = it
                edited = true
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !connecting,
            label = { Text(stringResource(R.string.server_address)) },
            placeholder = { Text(stringResource(R.string.server_example)) },
            singleLine = true,
            isError = failure == Failure.InvalidAddress,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        )
        OutlinedTextField(
            value = token,
            onValueChange = {
                token = it
                edited = true
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !connecting,
            label = { Text(stringResource(R.string.access_token)) },
            singleLine = true,
            isError = failure == Failure.InvalidToken || failure == Failure.Unauthorized,
            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                TextButton(onClick = { showToken = !showToken }, enabled = !connecting) {
                    Text(stringResource(if (showToken) R.string.hide_token else R.string.show_token))
                }
            },
            supportingText = { Text(stringResource(R.string.token_help)) },
        )
        failure?.let { ErrorText(it) }
        Button(onClick = submit, enabled = canConnect, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (connecting) R.string.connecting else R.string.connect))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Timeline(state: MemolumeState, model: MemolumeViewModel) {
    var showConnection by rememberSaveable { mutableStateOf(false) }
    var deleteName by rememberSaveable { mutableStateOf<String?>(null) }
    val busy = state.operation != null
    val refreshing = state.operation == Operation.Refresh || state.operation == Operation.Restore

    Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    stringResource(R.string.timeline),
                    style = MaterialTheme.typography.headlineLarge,
                    fontFamily = FontFamily.Serif,
                    modifier = Modifier.semantics { heading() },
                )
                state.account?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = { showConnection = true }, enabled = !busy) {
                Text(stringResource(R.string.connection))
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.outlineVariant)
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = model::refresh,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            ) {
                if (state.failure != null && state.failedOperation != Operation.More) {
                    item {
                        ErrorText(state.failure)
                        if (state.failedOperation in listOf(Operation.Refresh, Operation.Restore)) {
                            TextButton(onClick = model::refresh, enabled = !busy) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                }
                if (state.memos.isEmpty() && state.failure == null && !refreshing && state.nextPageToken == null) {
                    item {
                        Text(
                            stringResource(R.string.empty_timeline),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    }
                }
                items(state.memos, key = { it.name }) { memo ->
                    MemoRow(memo, model, busy) { deleteName = memo.name }
                }
                if (state.nextPageToken != null) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                            if (state.failedOperation == Operation.More) state.failure?.let { ErrorText(it) }
                            TextButton(onClick = model::loadMore, enabled = !busy) {
                                Text(stringResource(when {
                                    state.operation == Operation.More -> R.string.loading_more
                                    state.failedOperation == Operation.More -> R.string.retry
                                    else -> R.string.load_more
                                }))
                            }
                        }
                    }
                }
            }
        }
        if (state.account != null) {
            HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    when {
                        state.deletedMemo -> stringResource(R.string.memo_deleted)
                        state.savedMemo -> stringResource(R.string.memo_saved)
                        else -> ""
                    },
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = { model.openEditor() }, enabled = !busy) {
                    Text(stringResource(if (state.hasDraft) R.string.resume_draft else R.string.write_memo))
                }
            }
        }
    }

    val toDelete = state.memos.firstOrNull { it.name == deleteName }
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteName = null },
            title = { Text(stringResource(R.string.delete_memo_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val excerpt = toDelete.content.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                    if (excerpt.isNotEmpty()) {
                        Text(excerpt.take(140), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Text(stringResource(R.string.delete_memo_warning))
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    deleteName = null
                    model.deleteMemo(toDelete.name)
                }) {
                    Text(stringResource(R.string.delete_memo), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteName = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showConnection) {
        AlertDialog(
            onDismissRequest = { showConnection = false },
            title = { Text(stringResource(R.string.connection)) },
            text = { Text(state.server.orEmpty()) },
            confirmButton = {
                TextButton(onClick = {
                    showConnection = false
                    model.disconnect()
                }) {
                    Text(stringResource(R.string.disconnect))
                }
            },
            dismissButton = {
                TextButton(onClick = { showConnection = false }) { Text(stringResource(R.string.close)) }
            },
        )
    }
}

private val managedImages = Regex("""!\[(?:\\.|[^]])*]\(/file/(attachments/[A-Za-z0-9-]+)\)""")

@Composable
private fun MemoRow(memo: Memo, model: MemolumeViewModel, busy: Boolean, onDelete: () -> Unit) {
    val date = remember(memo.createdAt) {
        memo.createdAt?.atZone(ZoneId.systemDefault())?.format(
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT),
        )
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                date.orEmpty(),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            MemoActions(busy, { model.openEditor(memo.name) }, onDelete)
        }
        val imageFiles = memo.attachments.filter { it.mimeType.startsWith("image/") }.associateBy(MemoAttachment::name)
        val inline = managedImages.findAll(memo.content)
            .mapNotNull { match -> imageFiles[match.groupValues[1]]?.let { match to it } }.toList()
        if (inline.isNotEmpty()) {
            var offset = 0
            for ((match, attachment) in inline) {
                val text = memo.content.substring(offset, match.range.first).trim()
                if (text.isNotEmpty()) MarkdownPreview(text, Modifier.fillMaxWidth())
                AttachmentImage(attachment, model, busy)
                offset = match.range.last + 1
            }
            val text = memo.content.substring(offset).trim()
            if (text.isNotEmpty()) MarkdownPreview(text, Modifier.fillMaxWidth())
        } else if (memo.content.isNotBlank() || memo.attachments.isEmpty()) {
            SelectionContainer {
                Text(
                    memo.content.ifBlank { stringResource(R.string.empty_memo) },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        val inlineNames = inline.map { it.second.name }.toSet()
        for (attachment in memo.attachments) {
            if (attachment.name in imageFiles && attachment.name !in inlineNames) AttachmentImage(attachment, model, busy)
            TextButton(onClick = { model.openAttachment(attachment) }, enabled = !busy) {
                Text(attachment.filename.ifBlank { stringResource(R.string.add_attachment) })
            }
        }
        memo.location?.let { location ->
            Text(
                location.label.ifBlank { "${location.latitude}, ${location.longitude}" },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (memo.visibility == MemoVisibility.PUBLIC) {
            Text(stringResource(R.string.memo_public), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun MemoActions(busy: Boolean, edit: () -> Unit, delete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(enabled = !busy, onClick = { open = true }) { Text(stringResource(R.string.memo_actions)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.edit_memo)) },
                onClick = {
                    open = false
                    edit()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.delete_memo), color = MaterialTheme.colorScheme.error) },
                onClick = {
                    open = false
                    delete()
                },
            )
        }
    }
}

@Composable
private fun AttachmentImage(attachment: MemoAttachment, model: MemolumeViewModel, busy: Boolean) {
    val image by produceState<android.graphics.Bitmap?>(null, attachment.name) {
        value = model.thumbnail(attachment)
    }
    image?.let {
        Image(
            it.asImageBitmap(),
            attachment.filename,
            Modifier.fillMaxWidth().heightIn(max = 260.dp).clickable(enabled = !busy) {
                model.openAttachment(attachment)
            },
        )
    }
}

@Composable
internal fun ErrorText(failure: Failure) {
    Text(
        stringResource(failure.message),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
    )
}

@get:StringRes
private val Failure.message: Int
    get() = when (this) {
        Failure.InvalidAddress -> R.string.error_address
        Failure.InvalidToken -> R.string.error_token
        Failure.Unauthorized -> R.string.error_unauthorized
        Failure.Forbidden -> R.string.error_forbidden
        Failure.UnsupportedServer -> R.string.error_unsupported
        Failure.Unreachable -> R.string.error_unreachable
        Failure.Certificate -> R.string.error_certificate
        Failure.ServerError -> R.string.error_server
        Failure.DeviceStorage -> R.string.error_storage
        Failure.MemoRejected -> R.string.error_memo_rejected
        Failure.MemoConflict -> R.string.error_memo_conflict
        Failure.AttachmentRejected -> R.string.error_attachment
        Failure.EditConflict -> R.string.error_edit_conflict
        Failure.MemoMissing -> R.string.error_memo_missing
    }
