package com.araylab.memolume.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.araylab.memolume.R
import com.araylab.memolume.data.Draft
import com.araylab.memolume.data.DraftAttachment
import com.araylab.memolume.data.Failure
import com.araylab.memolume.data.MemoVisibility
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val COMPACT_EDITOR_HEIGHT = 284.dp
private val MIN_EDITOR_HEIGHT_WITH_TOOLS = 220.dp
internal const val COMPACT_EDITOR_CONTAINER_TAG = "compact_editor_container"
internal const val EDITOR_TEXT_FIELD_TAG = "memo_editor_text_field"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MemoEditor(
    draft: Draft,
    state: MemolumeState,
    actions: MemolumeActions,
    modifier: Modifier = Modifier,
    isFullScreen: Boolean = true,
    isClosing: Boolean = false,
    openToken: Int = 0,
    onExpandFullScreen: () -> Unit = {},
) {
    val palette = LocalMemolumePalette.current
    var input by remember(draft.id, openToken) {
        mutableStateOf(TextFieldValue(draft.content, TextRange(draft.content.length)))
    }
    var focusMode by rememberSaveable(draft.id, openToken) { mutableStateOf(false) }
    var livePreview by rememberSaveable(draft.id, openToken) { mutableStateOf(true) }
    var sheet by rememberSaveable(draft.id, openToken) { mutableStateOf<ComposerSheet?>(null) }
    var insertionPoint by rememberSaveable(draft.id, openToken) { mutableIntStateOf(draft.content.length) }
    var markupImage by remember { mutableStateOf<Bitmap?>(null) }
    var toolError by remember { mutableStateOf<Failure?>(null) }
    var showOverflow by remember { mutableStateOf(false) }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }

    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val busy = state.operation != null
    val editable = !busy && !draft.pending && !isClosing

    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        actions.onAddAttachments(it, null, null)
    }
    val images = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        actions.onAddAttachments(it, insertionPoint, null)
    }
    val markupPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val selected = loadAnnotationImage(context, uri)
                    if (selected == null) toolError = Failure.AttachmentRejected
                    else {
                        markupImage = selected
                        sheet = ComposerSheet.Draw
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    toolError = Failure.AttachmentRejected
                }
            }
        }
    }

    LaunchedEffect(state.editorRevision) {
        if (draft.content != input.text) {
            val pos = insertionPoint.coerceIn(0, draft.content.length)
            input = TextFieldValue(draft.content, TextRange(pos))
        }
    }

    LaunchedEffect(draft.id, openToken, state.pendingQuickAction, isClosing) {
        if (isClosing) return@LaunchedEffect
        when (state.pendingQuickAction) {
            QuickAction.AUDIO -> {
                actions.onConsumeQuickAction()
                keyboard?.hide()
                sheet = ComposerSheet.Record
            }
            QuickAction.IMAGE -> {
                actions.onConsumeQuickAction()
                insertionPoint = input.selection.end
                keyboard?.hide()
                images.launch(arrayOf("image/*"))
            }
            QuickAction.ATTACHMENT -> {
                actions.onConsumeQuickAction()
                keyboard?.hide()
                files.launch(arrayOf("*/*"))
            }
            QuickAction.LINK -> {
                actions.onConsumeQuickAction()
                keyboard?.hide()
                sheet = ComposerSheet.Link
            }
            QuickAction.MARKUP -> {
                actions.onConsumeQuickAction()
                keyboard?.hide()
                sheet = ComposerSheet.Markup
            }
            QuickAction.LOCATION -> {
                actions.onConsumeQuickAction()
                keyboard?.hide()
                sheet = ComposerSheet.Location
            }
            QuickAction.NONE -> {
                if (!draft.pending) {
                    focusRequester.requestFocus()
                    withFrameNanos { }
                    keyboard?.show()
                }
            }
        }
    }

    BackHandler(enabled = !isClosing) {
        when {
            sheet != null -> sheet = null
            focusMode -> focusMode = false
            !busy -> actions.onCloseEditor()
        }
    }

    fun applyInsert(prefix: String = "", wrapLeft: String = "", wrapRight: String = "", placeholder: String = "") {
        if (!editable) return
        val text = input.text
        val selStart = input.selection.min.coerceIn(0, text.length)
        val selEnd = input.selection.max.coerceIn(0, text.length)

        val updatedValue = if (prefix.isNotEmpty()) {
            val lineStart = text.lastIndexOf('\n', (selStart - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
            val needNewline = selStart > lineStart && text.substring(lineStart, selStart).isNotBlank()
            val insert = if (needNewline) "\n$prefix" else prefix
            val nextText = text.substring(0, selStart) + insert + text.substring(selEnd)
            val newCursor = selStart + insert.length
            TextFieldValue(nextText, TextRange(newCursor))
        } else if (wrapLeft.isNotEmpty() || wrapRight.isNotEmpty()) {
            if (selStart < selEnd) {
                val selected = text.substring(selStart, selEnd)
                val nextText = text.substring(0, selStart) + wrapLeft + selected + wrapRight + text.substring(selEnd)
                val newEnd = selStart + wrapLeft.length + selected.length + wrapRight.length
                TextFieldValue(nextText, TextRange(newEnd))
            } else {
                val body = placeholder
                val nextText = text.substring(0, selStart) + wrapLeft + body + wrapRight + text.substring(selEnd)
                val cursorStart = selStart + wrapLeft.length
                TextFieldValue(nextText, TextRange(cursorStart, cursorStart + body.length))
            }
        } else {
            input
        }
        input = updatedValue
        actions.onUpdateDraft(updatedValue.text)
    }

    val editorContent: @Composable (Modifier, Boolean) -> Unit = { contentModifier, heightConstrained ->
        val showWritingTools = !focusMode && !heightConstrained
        Column(
            modifier = contentModifier,
            verticalArrangement = Arrangement.spacedBy(
                when {
                    heightConstrained -> 4.dp
                    isFullScreen -> 10.dp
                    else -> 8.dp
                },
            ),
        ) {
            // Top bar floating cleanly outside above the writing card
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                GlassIconButton(
                    icon = MemolumeIcons.Close,
                    contentDescription = stringResource(R.string.close),
                    palette = palette,
                    onClick = {
                        if (!busy && !isClosing) {
                            keyboard?.hide()
                            actions.onCloseEditor()
                        }
                    },
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!isFullScreen) {
                        GlassIconButton(
                            icon = MemolumeIcons.Expand,
                            contentDescription = stringResource(R.string.expand_editor),
                            palette = palette,
                            onClick = onExpandFullScreen,
                        )
                    } else {
                        // Focus mode toggle pill
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (focusMode) palette.accentSoft else palette.glassSurface)
                                .border(1.dp, palette.cardBorder, CircleShape)
                                .clickable { focusMode = !focusMode }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.focus_short),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (focusMode) palette.accentText else palette.inkSecondary,
                            )
                        }

                        // Overflow menu: Live/Source toggle + Discard Edit
                        Box {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(palette.glassSurface)
                                    .border(1.dp, palette.cardBorder, CircleShape)
                                    .clickable(enabled = !busy) { showOverflow = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = MemolumeIcons.MoreHoriz,
                                    contentDescription = stringResource(R.string.memo_actions),
                                    tint = palette.inkSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = showOverflow,
                                onDismissRequest = { showOverflow = false },
                                containerColor = palette.card,
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(if (livePreview) R.string.source_mode else R.string.live_mode),
                                            color = palette.ink,
                                        )
                                    },
                                    onClick = {
                                        showOverflow = false
                                        livePreview = !livePreview
                                    },
                                )
                                if (draft.edit != null && draft.shouldKeep) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.discard_edit), color = palette.danger) },
                                        onClick = {
                                            showOverflow = false
                                            keyboard?.hide()
                                            sheet = ComposerSheet.DiscardEdit
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Primary Save / Publish pill
                    val canSave = !busy && !isClosing && draft.canSave
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (canSave) {
                                    Brush.linearGradient(listOf(palette.accent, palette.accentSecondary))
                                } else {
                                    SolidColor(palette.glassSurface)
                                },
                            )
                            .then(
                                if (canSave) Modifier else Modifier.border(1.dp, palette.cardBorder, CircleShape),
                            )
                            .clickable(enabled = canSave) {
                                keyboard?.hide()
                                actions.onUpdateDraft(input.text)
                                actions.onSaveMemo()
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = stringResource(
                                when {
                                    state.operation == Operation.SaveMemo -> R.string.saving_memo
                                    draft.pending -> R.string.retry_save
                                    draft.edit == null && draft.visibility == MemoVisibility.PUBLIC -> R.string.publish_memo
                                    else -> R.string.save_memo
                                },
                            ),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (canSave) Color.White else palette.inkMuted,
                        )
                    }
                }
            }

            // Elevated borderless live-Markdown writing card
            val cardShape = RoundedCornerShape(24.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .shadow(if (palette.isDark) 0.dp else 10.dp, cardShape, ambientColor = Color(0x140F172A))
                    .clip(cardShape)
                    .background(palette.card)
                    .border(1.dp, palette.cardBorder, cardShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { /* Keep clicks inside card from dismissing scrim */ }
                    .padding(
                        horizontal = 18.dp,
                        vertical = when {
                            heightConstrained -> 4.dp
                            isFullScreen -> 16.dp
                            else -> 12.dp
                        },
                    ),
            ) {
                val transformed = remember(input.text, input.selection.start, palette, livePreview, focusMode) {
                    LiveMarkdownTransformation(
                        cursorOffset = input.selection.start,
                        palette = palette,
                        livePreview = livePreview,
                        focusMode = focusMode,
                    ).filter(AnnotatedString(input.text))
                }
                val cachedVisualTransformation = remember(transformed, input.text) {
                    VisualTransformation { text ->
                        if (text.text == input.text) transformed
                        else LiveMarkdownTransformation(input.selection.start, palette, livePreview, focusMode).filter(text)
                    }
                }
                val textStartPadding = 8.dp

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (input.text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.memo_prompt),
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.inkMuted,
                            // Leave room for the blinking caret while the empty editor is focused.
                            modifier = Modifier.padding(start = textStartPadding + 8.dp),
                        )
                    }
                    BasicTextField(
                        value = input,
                        onValueChange = { next ->
                            if (editable) {
                                input = next
                                actions.onUpdateDraft(next.text)
                            }
                        },
                        readOnly = !editable,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                        cursorBrush = SolidColor(palette.accent),
                        visualTransformation = cachedVisualTransformation,
                        onTextLayout = { textLayout = it },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = if (isFullScreen) 240.dp else 72.dp)
                            .focusRequester(focusRequester)
                            .testTag(EDITOR_TEXT_FIELD_TAG)
                            .padding(start = textStartPadding)
                            .drawBehind {
                                if (livePreview) {
                                    drawMarkdownLineDecorations(
                                        rawText = input.text,
                                        layout = textLayout,
                                        offsetMapping = transformed.offsetMapping,
                                        palette = palette,
                                    )
                                }
                            },
                    )
                }

                // Inline live attachments, linked memos & location strip
                val hasMeta = draft.attachments.isNotEmpty() || draft.linkedMemos.isNotEmpty() || draft.location != null
                if (hasMeta && showWritingTools) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = palette.cardBorder)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (attachment in draft.attachments) {
                            DraftAttachmentChip(
                                draft = draft,
                                attachment = attachment,
                                editable = editable,
                                actions = actions,
                                palette = palette,
                                onRemove = { actions.onRemoveAttachment(attachment) },
                            )
                        }
                        for (link in draft.linkedMemos) {
                            val title = state.memos.firstOrNull { it.name == link }
                                ?.content?.lineSequence()?.firstOrNull { it.isNotBlank() } ?: link
                            MetaPillChip(
                                icon = MemolumeIcons.Link,
                                label = title,
                                editable = editable,
                                palette = palette,
                                onRemove = { actions.onUnlinkMemo(link) },
                            )
                        }
                        draft.location?.let { loc ->
                            MetaPillChip(
                                icon = MemolumeIcons.Location,
                                label = loc.label.ifBlank { "${loc.latitude}, ${loc.longitude}" },
                                editable = editable,
                                palette = palette,
                                onRemove = { actions.onSetLocation(null) },
                            )
                        }
                    }
                }
            }

            (state.failure ?: toolError)?.let { ErrorText(it) }

            if (draft.pending && !busy) {
                Text(
                    text = stringResource(R.string.memo_pending),
                    color = palette.inkSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }

            // Thumb-zone floating accessory bar below card / above keyboard
            if (showWritingTools) {
                val barShape = RoundedCornerShape(18.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(if (palette.isDark) 0.dp else 6.dp, barShape, ambientColor = Color(0x140F172A))
                        .clip(barShape)
                        .background(palette.card)
                        .border(1.dp, palette.cardBorder, barShape)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        MdTextKey("H", editable, palette) { applyInsert(prefix = "# ") }
                        MdTextKey("B", editable, palette) { applyInsert(wrapLeft = "**", wrapRight = "**") }
                        MdTextKey("”", editable, palette) { applyInsert(prefix = "> ") }
                        MdTextKey("☑", editable, palette) { applyInsert(prefix = "- [ ] ") }
                        MdTextKey("{}", editable, palette) { applyInsert(wrapLeft = "`", wrapRight = "`") }
                        MdTextKey("#", editable, palette) { applyInsert(wrapLeft = "#", wrapRight = " ") }

                        Box(
                            Modifier
                                .padding(horizontal = 4.dp)
                                .size(width = 1.dp, height = 18.dp)
                                .background(palette.cardBorder),
                        )

                        MdIconKey(MemolumeIcons.Image, stringResource(R.string.insert_image), editable, palette) {
                            insertionPoint = input.selection.end
                            toolError = null
                            keyboard?.hide()
                            images.launch(arrayOf("image/*"))
                        }
                        MdIconKey(MemolumeIcons.Draw, stringResource(R.string.markup), editable, palette) {
                            toolError = null
                            keyboard?.hide()
                            sheet = ComposerSheet.Markup
                        }
                        MdIconKey(MemolumeIcons.Mic, stringResource(R.string.record_audio), editable, palette) {
                            toolError = null
                            keyboard?.hide()
                            sheet = ComposerSheet.Record
                        }
                        MdIconKey(MemolumeIcons.Link, stringResource(R.string.link_memo), editable, palette) {
                            toolError = null
                            keyboard?.hide()
                            sheet = ComposerSheet.Link
                        }
                        MdIconKey(MemolumeIcons.Location, stringResource(R.string.add_location), editable, palette) {
                            toolError = null
                            keyboard?.hide()
                            sheet = ComposerSheet.Location
                        }
                        MdIconKey(MemolumeIcons.Attachment, stringResource(R.string.add_attachment), editable, palette) {
                            toolError = null
                            keyboard?.hide()
                            files.launch(arrayOf("*/*"))
                        }
                    }

                    VisibilityPill(draft.visibility, editable, palette, actions.onSetVisibility)
                }
            }
        }
    }

    if (isFullScreen) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.canvas)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val heightConstrained = maxHeight - 16.dp < MIN_EDITOR_HEIGHT_WITH_TOOLS
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(palette.auraTop, palette.auraMid, Color.Transparent),
                        ),
                    ),
            )
            editorContent(
                modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = if (heightConstrained) 4.dp else 8.dp),
                heightConstrained,
            )
        }
    } else {
        Box(modifier = Modifier.fillMaxSize()) {
            // Scrim over timeline
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (palette.isDark) 0.56f else 0.28f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !busy && !isClosing,
                    ) {
                        keyboard?.hide()
                        actions.onCloseEditor()
                    },
            )
            // Keep the compact height when it fits above the keyboard. Short windows
            // use the available height and give the writing area priority over tools.
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
                contentAlignment = Alignment.BottomCenter,
            ) {
                val heightConstrained = maxHeight - 16.dp < MIN_EDITOR_HEIGHT_WITH_TOOLS
                val verticalMargin = if (heightConstrained) 4.dp else 8.dp
                val availableHeight = (maxHeight - verticalMargin * 2).coerceAtLeast(0.dp)
                val compactHeight = COMPACT_EDITOR_HEIGHT.coerceAtMost(availableHeight)
                editorContent(
                    modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = verticalMargin)
                        .height(compactHeight)
                        .testTag(COMPACT_EDITOR_CONTAINER_TAG),
                    heightConstrained,
                )
            }
        }
    }

    val closeSheet = { sheet = null }
    if (!isClosing) when (sheet) {
        ComposerSheet.Location -> MemoLocationSheet(draft.location, closeSheet) {
            actions.onSetLocation(it)
            closeSheet()
        }
        ComposerSheet.Record -> RecordMemoSheet(closeSheet) { file ->
            actions.onAddAttachments(listOf(Uri.fromFile(file)), null, file)
            closeSheet()
        }
        ComposerSheet.Markup -> {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = closeSheet,
                sheetState = sheetState,
                containerColor = palette.card,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stringResource(R.string.markup), style = MaterialTheme.typography.headlineSmall, color = palette.ink)
                    SheetActionRow(MemolumeIcons.Draw, stringResource(R.string.blank_drawing), palette) {
                        markupImage = null
                        sheet = ComposerSheet.Draw
                    }
                    SheetActionRow(MemolumeIcons.Image, stringResource(R.string.annotate_image), palette) {
                        closeSheet()
                        markupPicker.launch(arrayOf("image/*"))
                    }
                }
            }
        }
        ComposerSheet.Draw -> AnnotationSheet(markupImage, closeSheet) { file ->
            actions.onAddAttachments(listOf(Uri.fromFile(file)), null, file)
            closeSheet()
        }
        ComposerSheet.Link -> {
            val candidates = state.memos.filterNot { it.name == draft.edit?.name || it.name in draft.linkedMemos }
            LinkMemoSheet(candidates, closeSheet) { memo ->
                actions.onLinkMemo(memo)
                closeSheet()
            }
        }
        ComposerSheet.DiscardEdit -> AlertDialog(
            onDismissRequest = closeSheet,
            containerColor = palette.card,
            title = { Text(stringResource(R.string.discard_edit), color = palette.ink) },
            text = { Text(stringResource(R.string.discard_edit_warning), color = palette.inkSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        closeSheet()
                        actions.onDiscardEdit()
                    },
                ) { Text(stringResource(R.string.discard_edit), color = palette.danger) }
            },
            dismissButton = {
                TextButton(onClick = closeSheet) { Text(stringResource(R.string.cancel), color = palette.inkSecondary) }
            },
        )
        null -> Unit
    }
}

private enum class ComposerSheet { Location, Record, Markup, Draw, Link, DiscardEdit }

@Composable
private fun MdTextKey(
    label: String,
    enabled: Boolean,
    palette: MemolumePalette,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) palette.inkSecondary else palette.inkMuted,
        )
    }
}

@Composable
private fun MdIconKey(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    palette: MemolumePalette,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (enabled) palette.inkSecondary else palette.inkMuted,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun VisibilityPill(
    value: MemoVisibility,
    enabled: Boolean,
    palette: MemolumePalette,
    onChange: (MemoVisibility) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(palette.cardSoft)
                .clickable(enabled = enabled) { open = true }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = if (value == MemoVisibility.PUBLIC) MemolumeIcons.Globe else MemolumeIcons.Lock,
                contentDescription = null,
                tint = palette.inkSecondary,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = stringResource(value.shortLabel),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = palette.ink,
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = palette.card,
        ) {
            (listOf(MemoVisibility.PRIVATE, MemoVisibility.PUBLIC) + value).distinct().forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.label), color = palette.ink) },
                    onClick = { open = false; onChange(option) },
                )
            }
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

private val MemoVisibility.shortLabel: Int
    get() = when (this) {
        MemoVisibility.PRIVATE -> R.string.vis_short_private
        MemoVisibility.PUBLIC -> R.string.vis_short_public
        MemoVisibility.PROTECTED -> R.string.vis_short_protected
        MemoVisibility.SPACE -> R.string.vis_short_space
    }

@Composable
private fun DraftAttachmentChip(
    draft: Draft,
    attachment: DraftAttachment,
    editable: Boolean,
    actions: MemolumeActions,
    palette: MemolumePalette,
    onRemove: () -> Unit,
) {
    val thumb by produceState<Bitmap?>(null, draft.id, attachment.id) {
        value = actions.onDraftThumbnail(draft, attachment)
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.cardSoft)
            .padding(start = 5.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val bmp = thumb
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)),
            )
        } else {
            Icon(
                imageVector = if (attachment.mimeType.startsWith("audio/")) MemolumeIcons.Mic else MemolumeIcons.Attachment,
                contentDescription = null,
                tint = palette.accentText,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = attachment.filename,
            style = MaterialTheme.typography.bodySmall,
            color = palette.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 120.dp),
        )
        if (editable) {
            Icon(
                imageVector = MemolumeIcons.Close,
                contentDescription = stringResource(R.string.remove),
                tint = palette.inkMuted,
                modifier = Modifier.size(13.dp).clickable(onClick = onRemove),
            )
        }
    }
}

@Composable
private fun MetaPillChip(
    icon: ImageVector,
    label: String,
    editable: Boolean,
    palette: MemolumePalette,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.cardSoft)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = palette.accentText, modifier = Modifier.size(13.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = palette.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 140.dp),
        )
        if (editable) {
            Icon(
                imageVector = MemolumeIcons.Close,
                contentDescription = stringResource(R.string.remove),
                tint = palette.inkMuted,
                modifier = Modifier.size(13.dp).clickable(onClick = onRemove),
            )
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    palette: MemolumePalette,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.cardSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = palette.accentText, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = palette.ink)
    }
}
