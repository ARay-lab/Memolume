package com.araylab.memolume.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.araylab.memolume.R
import com.araylab.memolume.data.Draft
import com.araylab.memolume.data.DraftAttachment
import com.araylab.memolume.data.Failure
import com.araylab.memolume.data.Memo
import com.araylab.memolume.data.MemoAttachment
import com.araylab.memolume.data.MemoLocation
import com.araylab.memolume.data.MemoVisibility
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class MemolumeActions(
    val onConnect: (String, String) -> Unit = { _, _ -> },
    val onRefresh: () -> Unit = {},
    val onLoadMore: () -> Unit = {},
    val onRefreshAttachments: () -> Unit = {},
    val onLoadMoreAttachments: () -> Unit = {},
    val onSelectDestination: (NavDestination) -> Unit = {},
    val onSelectDate: (LocalDate?) -> Unit = {},
    val onSearchQuery: (String) -> Unit = {},
    val onOpenDetail: (String?) -> Unit = {},
    val onOpenEditor: (String?, QuickAction) -> Unit = { _, _ -> },
    val onConsumeQuickAction: () -> Unit = {},
    val onCloseEditor: () -> Unit = {},
    val onDiscardEdit: () -> Unit = {},
    val onSaveMemo: () -> Unit = {},
    val onUpdateDraft: (String) -> Unit = {},
    val onSetVisibility: (MemoVisibility) -> Unit = {},
    val onSetLocation: (MemoLocation?) -> Unit = {},
    val onLinkMemo: (Memo) -> Unit = {},
    val onUnlinkMemo: (String) -> Unit = {},
    val onAddAttachments: (List<Uri>, Int?, File?) -> Unit = { _, _, _ -> },
    val onRemoveAttachment: (DraftAttachment) -> Unit = {},
    val onOpenAttachment: (MemoAttachment) -> Unit = {},
    val onThumbnail: suspend (MemoAttachment) -> Bitmap? = { null },
    val onDraftThumbnail: suspend (Draft, DraftAttachment) -> Bitmap? = { _, _ -> null },
    val onDeleteMemo: (String) -> Unit = {},
    val onTogglePin: (Memo) -> Unit = {},
    val onToggleArchive: (Memo) -> Unit = {},
    val onToggleChecklist: (Memo, String) -> Unit = { _, _ -> },
    val onCycleTheme: () -> Unit = {},
    val onSetTheme: (ThemePreference) -> Unit = {},
    val onDisconnect: () -> Unit = {},
)

private val managedImages = Regex("""!\[(?:\\.|[^]])*]\(/file/(attachments/[A-Za-z0-9-]+)\)""")

@Composable
internal fun MemolumeScreen(state: MemolumeState, model: MemolumeViewModel) {
    val actions = remember(model) {
        MemolumeActions(
            onConnect = model::connect,
            onRefresh = model::refresh,
            onLoadMore = model::loadMore,
            onRefreshAttachments = model::refreshAttachments,
            onLoadMoreAttachments = model::loadMoreAttachments,
            onSelectDestination = model::selectDestination,
            onSelectDate = model::selectDate,
            onSearchQuery = model::setSearchQuery,
            onOpenDetail = model::openMemoDetail,
            onOpenEditor = { name, quick -> model.openEditor(name, quick) },
            onConsumeQuickAction = model::consumeQuickAction,
            onCloseEditor = model::closeEditor,
            onDiscardEdit = model::discardEdit,
            onSaveMemo = model::saveMemo,
            onUpdateDraft = model::updateDraft,
            onSetVisibility = model::setVisibility,
            onSetLocation = model::setLocation,
            onLinkMemo = model::linkMemo,
            onUnlinkMemo = model::unlinkMemo,
            onAddAttachments = { uris, inlineAt, temp -> model.addAttachments(uris, inlineAt, temp) },
            onRemoveAttachment = model::removeAttachment,
            onOpenAttachment = model::openAttachment,
            onThumbnail = model::thumbnail,
            onDraftThumbnail = model::draftThumbnail,
            onDeleteMemo = model::deleteMemo,
            onTogglePin = model::togglePin,
            onToggleArchive = model::toggleArchive,
            onToggleChecklist = model::toggleChecklistItem,
            onCycleTheme = model::cycleThemePreference,
            onSetTheme = model::setThemePreference,
            onDisconnect = model::disconnect,
        )
    }
    MemolumeScreenContent(state, actions)
}

@Composable
internal fun MemolumeScreenContent(state: MemolumeState, actions: MemolumeActions) {
    val palette = LocalMemolumePalette.current
    var deleteName by rememberSaveable { mutableStateOf<String?>(null) }
    val allKnownMemos = remember(state.memos, state.dateMemos, state.exploreMemos, state.archivedMemos) {
        (state.memos + state.dateMemos + state.exploreMemos + state.archivedMemos).distinctBy(Memo::name)
    }
    val viewingMemo = remember(state.viewingMemoName, allKnownMemos) {
        state.viewingMemoName?.let { target -> allKnownMemos.firstOrNull { it.name == target } }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas),
    ) {
        // Subtle atmospheric aura at the top of the screen
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(palette.auraTop, palette.auraMid, Color.Transparent),
                    ),
                ),
        )

        val draft = state.editor
        var editorFullScreen by rememberSaveable(draft?.id) { mutableStateOf(draft?.edit != null) }

        when {
            viewingMemo != null -> {
                MemoDetailScreen(
                    memo = viewingMemo,
                    allMemos = allKnownMemos,
                    state = state,
                    actions = actions,
                    onBack = { actions.onOpenDetail(null) },
                    onDelete = { deleteName = viewingMemo.name },
                )
            }
            state.server != null -> {
                MainWorkspace(
                    state = state,
                    actions = actions,
                    onRequestDelete = { deleteName = it },
                )
            }
            state.operation == Operation.Restore -> {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = palette.accent,
                )
            }
            draft == null -> {
                Box(
                    modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    ConnectScreen(state, actions.onConnect)
                }
            }
        }

        if (draft != null) {
            MemoEditor(
                draft = draft,
                state = state,
                actions = actions,
                isFullScreen = editorFullScreen,
                onExpandFullScreen = { editorFullScreen = true },
            )
        }
    }

    val toDelete = allKnownMemos.firstOrNull { it.name == deleteName }
    val busy = state.operation != null
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { deleteName = null },
            containerColor = palette.card,
            title = { Text(stringResource(R.string.delete_memo_title), color = palette.ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val excerpt = toDelete.content.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                    if (excerpt.isNotEmpty()) {
                        Text(excerpt.take(140), maxLines = 2, overflow = TextOverflow.Ellipsis, color = palette.inkSecondary)
                    }
                    Text(stringResource(R.string.delete_memo_warning), color = palette.inkSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        deleteName = null
                        actions.onDeleteMemo(toDelete.name)
                    },
                ) {
                    Text(stringResource(R.string.delete_memo), color = palette.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteName = null }) {
                    Text(stringResource(R.string.cancel), color = palette.inkSecondary)
                }
            },
        )
    }
}

@Composable
private fun ConnectScreen(state: MemolumeState, connect: (String, String) -> Unit) {
    val palette = LocalMemolumePalette.current
    Column(
        modifier = Modifier
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 48.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.memolume_logo),
                contentDescription = stringResource(R.string.app_name),
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(44.dp),
            )
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                color = palette.ink,
                modifier = Modifier.semantics { heading() },
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(if (palette.isDark) 0.dp else 10.dp, RoundedCornerShape(24.dp), ambientColor = Color(0x140F172A))
                .clip(RoundedCornerShape(24.dp))
                .background(palette.card)
                .border(1.dp, palette.cardBorder, RoundedCornerShape(24.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.connect_title), style = MaterialTheme.typography.headlineSmall, color = palette.ink)
            Text(
                stringResource(R.string.connect_description),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.inkSecondary,
            )
            ConnectionForm(state, connect = connect)
        }
    }
}

@Composable
internal fun ConnectionForm(
    state: MemolumeState,
    initialServer: String = "",
    editing: Boolean = false,
    connect: (String, String) -> Unit,
) {
    val palette = LocalMemolumePalette.current
    var server by rememberSaveable { mutableStateOf(initialServer) }
    var token by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var edited by rememberSaveable { mutableStateOf(editing) }
    val connecting = state.operation == Operation.Connect
    val canConnect = state.operation == null && server.isNotBlank() && token.isNotBlank()
    val failure = state.failure.takeUnless { edited || (editing && state.failedOperation != Operation.Connect) }
    val focus = LocalFocusManager.current
    val submit = {
        if (canConnect) {
            edited = false
            showToken = false
            focus.clearFocus()
            connect(server, token)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OutlinedTextField(
            value = server,
            onValueChange = {
                server = it
                edited = true
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = state.operation == null,
            shape = RoundedCornerShape(14.dp),
            label = { Text(stringResource(R.string.server_address)) },
            placeholder = { Text(stringResource(R.string.server_example)) },
            singleLine = true,
            isError = failure == Failure.InvalidAddress,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = palette.accent,
                unfocusedBorderColor = palette.cardBorder,
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        )
        OutlinedTextField(
            value = token,
            onValueChange = {
                token = it
                edited = true
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = state.operation == null,
            shape = RoundedCornerShape(14.dp),
            label = { Text(stringResource(R.string.access_token)) },
            singleLine = true,
            isError = failure == Failure.InvalidToken || failure == Failure.Unauthorized,
            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = palette.accent,
                unfocusedBorderColor = palette.cardBorder,
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            trailingIcon = {
                TextButton(onClick = { showToken = !showToken }, enabled = state.operation == null) {
                    Text(stringResource(if (showToken) R.string.hide_token else R.string.show_token))
                }
            },
            supportingText = { Text(stringResource(R.string.token_help)) },
        )
        failure?.let { ErrorText(it) }
        Button(
            onClick = submit,
            enabled = canConnect,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text(
                text = stringResource(
                    when {
                        connecting -> R.string.connecting
                        editing -> R.string.save_connection
                        else -> R.string.connect
                    },
                ),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainWorkspace(
    state: MemolumeState,
    actions: MemolumeActions,
    onRequestDelete: (String) -> Unit,
) {
    val palette = LocalMemolumePalette.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showConnection by rememberSaveable { mutableStateOf(false) }
    var confirmDisconnect by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val busy = state.operation != null
    val isResources = state.destination == NavDestination.Resources

    val workspaceState = key(state.server, state.accountName) { rememberSaveableStateHolder() }
    val workspaceContent: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                // Clean, noise-free AppBar (No username, no server address)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GlassIconButton(
                            icon = MemolumeIcons.Menu,
                            contentDescription = stringResource(R.string.open_navigation),
                            palette = palette,
                            onClick = { scope.launch { drawerState.open() } },
                        )
                        Text(
                            text = destinationTitle(state.destination, state.selectedDate),
                            style = MaterialTheme.typography.headlineLarge,
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() },
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (state.selectedDate != null || state.destination is NavDestination.Tag) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(palette.accentSoft)
                                    .clickable {
                                        actions.onSelectDestination(NavDestination.Timeline)
                                    }
                                    .padding(horizontal = 11.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.clear_filter),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = palette.accentText,
                                )
                            }
                        }
                        if (!isResources) {
                            GlassIconButton(
                                icon = if (searchOpen) MemolumeIcons.Close else MemolumeIcons.Search,
                                contentDescription = stringResource(R.string.search_memos),
                                palette = palette,
                                onClick = {
                                    if (searchOpen) {
                                        searchOpen = false
                                        actions.onSearchQuery("")
                                    } else {
                                        searchOpen = true
                                    }
                                },
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = searchOpen && !isResources) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.card)
                            .border(1.dp, palette.cardBorder, RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = MemolumeIcons.Search,
                            contentDescription = null,
                            tint = palette.inkMuted,
                            modifier = Modifier.size(16.dp),
                        )
                        Box(Modifier.weight(1f)) {
                            if (state.searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.search_placeholder),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.inkMuted,
                                )
                            }
                            BasicTextField(
                                value = state.searchQuery,
                                onValueChange = actions.onSearchQuery,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.ink),
                                cursorBrush = SolidColor(palette.accent),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                when (state.destination) {
                    NavDestination.Resources -> {
                        ResourcesGallery(state, actions, busy, Modifier.weight(1f))
                    }
                    else -> {
                        MemoFeedList(
                            state = state,
                            actions = actions,
                            busy = busy,
                            modifier = Modifier.weight(1f),
                            onRequestDelete = onRequestDelete,
                        )
                    }
                }
            }

            // Floating Glass Quick-Capture Dock in Thumb Zone
            val showDock = state.account != null &&
                state.destination != NavDestination.Explore &&
                state.destination != NavDestination.Archived &&
                state.destination != NavDestination.Resources

            if (showDock) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.savedMemo || state.deletedMemo) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(palette.card)
                                .border(1.dp, palette.cardBorder, CircleShape)
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            Text(
                                text = stringResource(if (state.deletedMemo) R.string.memo_deleted else R.string.memo_saved),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.inkSecondary,
                            )
                        }
                    }

                    FloatingCaptureDock(
                        hasDraft = state.hasDraft,
                        enabled = !busy,
                        palette = palette,
                        onOpenEditor = { actions.onOpenEditor(null, QuickAction.NONE) },
                        onQuickAudio = { actions.onOpenEditor(null, QuickAction.AUDIO) },
                        onQuickImage = { actions.onOpenEditor(null, QuickAction.IMAGE) },
                    )
                }
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !showSettings,
        drawerContent = {
            MemolumeSidebarSheet(
                state = state,
                onSelectDestination = { dest ->
                    scope.launch { drawerState.close() }
                    actions.onSelectDestination(dest)
                },
                onSelectDate = { date ->
                    scope.launch { drawerState.close() }
                    actions.onSelectDate(date)
                },
                onLoadMore = actions.onLoadMore,
                onOpenConnection = {
                    scope.launch { drawerState.close() }
                    showConnection = true
                },
                onCycleTheme = actions.onCycleTheme,
                onOpenSettings = {
                    scope.launch {
                        drawerState.close()
                        showSettings = true
                    }
                },
            )
        },
    ) {
        if (showSettings) {
            SettingsScreen(
                state,
                actions,
                onRequestDisconnect = { confirmDisconnect = true },
                onBack = { showSettings = false },
            )
        } else {
            workspaceState.SaveableStateProvider("workspace", workspaceContent)
        }
    }

    if (showConnection) {
        AlertDialog(
            onDismissRequest = { showConnection = false },
            containerColor = palette.card,
            title = { Text(stringResource(R.string.connection), color = palette.ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.account?.let {
                        Text(it, style = MaterialTheme.typography.titleMedium, color = palette.ink)
                    }
                    Text(state.server.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = palette.inkSecondary)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        showConnection = false
                        confirmDisconnect = true
                    },
                ) {
                    Text(stringResource(R.string.disconnect), color = palette.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConnection = false }) {
                    Text(stringResource(R.string.close), color = palette.inkSecondary)
                }
            },
        )
    }

    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            containerColor = palette.card,
            title = { Text(stringResource(R.string.disconnect_title), color = palette.ink) },
            text = { Text(stringResource(R.string.disconnect_message), color = palette.inkSecondary) },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        confirmDisconnect = false
                        actions.onDisconnect()
                    },
                ) {
                    Text(stringResource(R.string.disconnect), color = palette.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDisconnect = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

private fun Modifier.fadeUnderHeader(
    canScrollBackward: () -> Boolean,
    firstItemIndex: () -> Int,
    firstItemOffset: () -> Int,
): Modifier = graphicsLayer {
    // Keep the mask in the list layer so it reveals the existing screen background.
    compositingStrategy = if (canScrollBackward()) CompositingStrategy.Offscreen else CompositingStrategy.Auto
}.drawWithCache {
    val fadeHeight = 24.dp.toPx().coerceAtMost(size.height)
    val mask = Brush.verticalGradient(listOf(Color.Black, Color.Transparent), endY = fadeHeight)
    onDrawWithContent {
        drawContent()
        if (canScrollBackward() && fadeHeight > 0f) {
            // Grow the fade as the first item approaches the edge, keeping it clear at rest.
            val fraction = if (firstItemIndex() == 0) {
                (firstItemOffset() / fadeHeight).coerceAtMost(1f)
            } else {
                1f
            }
            scale(scaleX = 1f, scaleY = fraction, pivot = Offset.Zero) {
                drawRect(mask, size = Size(size.width, fadeHeight), blendMode = BlendMode.DstOut)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemoFeedList(
    state: MemolumeState,
    actions: MemolumeActions,
    busy: Boolean,
    modifier: Modifier = Modifier,
    onRequestDelete: (String) -> Unit,
) {
    val palette = LocalMemolumePalette.current
    val zone = remember { ZoneId.systemDefault() }
    val isExplore = state.destination == NavDestination.Explore
    val isArchived = state.destination == NavDestination.Archived
    val refreshing = state.operation in setOf(
        Operation.Refresh,
        Operation.Restore,
        Operation.LoadExplore,
        Operation.LoadArchived,
        Operation.LoadDate,
    )

    val filteredMemos = remember(
        state.memos,
        state.dateMemos,
        state.exploreMemos,
        state.archivedMemos,
        state.destination,
        state.selectedDate,
        state.searchQuery,
    ) {
        MemoFeedPagination.visibleMemos(state, zone)
    }

    val showLoadMore = MemoFeedPagination.shouldShowLoadMore(state)
    val listState = rememberLazyListState()

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = actions.onRefresh,
        modifier = modifier.fillMaxWidth(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().fadeUnderHeader(
                canScrollBackward = { listState.canScrollBackward },
                firstItemIndex = { listState.firstVisibleItemIndex },
                firstItemOffset = { listState.firstVisibleItemScrollOffset },
            ),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = 4.dp, bottom = if (isArchived) 24.dp else 104.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.failure != null && state.failedOperation != Operation.More) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ErrorText(state.failure)
                        if (state.failedOperation in setOf(
                                Operation.Refresh, Operation.Restore, Operation.LoadExplore, Operation.LoadArchived,
                            )
                        ) {
                            TextButton(onClick = actions.onRefresh, enabled = !busy) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                }
            }

            if (filteredMemos.isEmpty() && state.failure == null && !refreshing && (!isArchived || !showLoadMore)) {
                item {
                    val emptyText = when {
                        state.searchQuery.isNotBlank() -> stringResource(R.string.empty_search)
                        state.selectedDate != null -> stringResource(R.string.empty_date)
                        isExplore -> stringResource(R.string.empty_explore)
                        isArchived -> stringResource(R.string.empty_archived)
                        else -> stringResource(R.string.empty_timeline)
                    }
                    if (isArchived && state.searchQuery.isBlank()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(MemolumeIcons.Archive, contentDescription = null, tint = palette.accentText)
                            Text(emptyText, style = MaterialTheme.typography.titleMedium, color = palette.ink)
                            Text(
                                text = stringResource(R.string.empty_archived_help),
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.inkSecondary,
                                textAlign = TextAlign.Center,
                            )
                            TextButton(onClick = { actions.onSelectDestination(NavDestination.Timeline) }) {
                                Text(stringResource(R.string.back_to_timeline), color = palette.accentText)
                            }
                        }
                    } else {
                        Text(
                            text = emptyText,
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.inkSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 32.dp),
                        )
                    }
                }
            }

            items(filteredMemos, key = { it.name }) { memo ->
                val isOwn = state.accountName == null || memo.creator.isBlank() || memo.creator == state.accountName
                MemoFeedCard(
                    memo = memo,
                    isExplore = isExplore,
                    showRestore = isArchived && memo.archived && isOwn,
                    isOwn = isOwn,
                    busy = busy,
                    actions = actions,
                    onClick = { actions.onOpenDetail(memo.name) },
                    onLongClick = { if (isOwn && !busy) actions.onOpenEditor(memo.name, QuickAction.NONE) },
                    onTagClick = { actions.onSelectDestination(NavDestination.Tag(it)) },
                    onDelete = { onRequestDelete(memo.name) },
                )
            }

            if (showLoadMore) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (state.failedOperation == Operation.More) state.failure?.let { ErrorText(it) }
                        TextButton(onClick = actions.onLoadMore, enabled = !busy) {
                            Text(
                                text = stringResource(
                                    when {
                                        state.operation == Operation.More -> R.string.loading_more
                                        state.failedOperation == Operation.More -> R.string.retry
                                        else -> R.string.load_more
                                    },
                                ),
                                color = palette.accentText,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MemoFeedCard(
    memo: Memo,
    isExplore: Boolean,
    showRestore: Boolean,
    isOwn: Boolean,
    busy: Boolean,
    actions: MemolumeActions,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onTagClick: (String) -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalMemolumePalette.current
    val shape = RoundedCornerShape(22.dp)
    val timeLabel = remember(memo.createdAt) { formatRelativeTime(memo.createdAt) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(if (palette.isDark) 0.dp else 4.dp, shape, ambientColor = Color(0x0D0F172A))
            .clip(shape)
            .background(palette.card)
            .border(1.dp, palette.cardBorder, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 17.dp, vertical = 15.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header row: clean timestamp (+ author only in Explore)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (isExplore) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    AuthorAvatar(memo.creatorLabel, palette)
                    Text(
                        text = memo.creatorLabel,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.ink,
                    )
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.inkMuted,
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (memo.pinned) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(palette.accent),
                        )
                    }
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.inkMuted,
                    )
                }
            }

            if (isOwn) {
                MemoActionsMenu(
                    memo = memo,
                    busy = busy,
                    onEdit = { actions.onOpenEditor(memo.name, QuickAction.NONE) },
                    onTogglePin = { actions.onTogglePin(memo) },
                    onToggleArchive = { actions.onToggleArchive(memo) },
                    onDelete = onDelete,
                    showArchiveAction = !showRestore,
                )
            }
        }

        val imageFiles = remember(memo.attachments) {
            memo.attachments.filter { it.mimeType.startsWith("image/") }
        }
        val strippedText = remember(memo.content) {
            memo.content.replace(managedImages, "")
        }
        val cleanText = remember(strippedText) { strippedText.trim() }
        val baseLineIndex = remember(strippedText) {
            val firstNonSpace = strippedText.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) 0 else it }
            countLinesBefore(strippedText, firstNonSpace)
        }

        if (cleanText.isNotBlank()) {
            MemoMarkdownContent(
                content = cleanText,
                compactPreview = true,
                fullMemoContent = memo.content,
                baseLineIndex = baseLineIndex,
                onTagClick = onTagClick,
                onToggleChecklist = if (isOwn) { updated -> actions.onToggleChecklist(memo, updated) } else null,
            )
        } else if (memo.attachments.isEmpty()) {
            Text(
                text = stringResource(R.string.empty_memo),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.inkMuted,
            )
        }

        if (imageFiles.isNotEmpty()) {
            ImageAttachmentGrid(imageFiles, actions, busy)
        }

        val otherFiles = remember(memo.attachments) {
            memo.attachments.filterNot { it.mimeType.startsWith("image/") }
        }
        for (attachment in otherFiles.take(2)) {
            AttachmentRowPill(attachment, palette) { actions.onOpenAttachment(attachment) }
        }

        if (showRestore) {
            TextButton(
                onClick = { actions.onToggleArchive(memo) },
                enabled = !busy,
                modifier = Modifier.align(Alignment.End),
                colors = ButtonDefaults.textButtonColors(contentColor = palette.accentText),
            ) {
                Text(stringResource(R.string.unarchive_memo))
            }
        }
    }
}

@Composable
private fun MemoDetailScreen(
    memo: Memo,
    allMemos: List<Memo>,
    state: MemolumeState,
    actions: MemolumeActions,
    onBack: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalMemolumePalette.current
    val busy = state.operation != null
    val isOwn = state.accountName == null || memo.creator.isBlank() || memo.creator == state.accountName
    val fullDate = remember(memo.createdAt) { formatFullTime(memo.createdAt) }
    BackHandler(onBack = onBack)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlassIconButton(
                        icon = MemolumeIcons.Back,
                        contentDescription = stringResource(R.string.close),
                        palette = palette,
                        onClick = onBack,
                    )
                    Text(
                        text = stringResource(R.string.memo_detail),
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.ink,
                    )
                }

                if (isOwn) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MemoActionsMenu(
                            memo = memo,
                            busy = busy,
                            onEdit = { actions.onOpenEditor(memo.name, QuickAction.NONE) },
                            onTogglePin = { actions.onTogglePin(memo) },
                            onToggleArchive = { actions.onToggleArchive(memo) },
                            onDelete = onDelete,
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(palette.accent, palette.accentSecondary)))
                                .clickable(enabled = !busy) { actions.onOpenEditor(memo.name, QuickAction.NONE) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.edit_memo),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (memo.creatorLabel.isNotBlank() && state.destination == NavDestination.Explore) {
                        AuthorAvatar(memo.creatorLabel, palette)
                        Text(
                            text = memo.creatorLabel,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.ink,
                        )
                    }
                    Text(
                        text = fullDate,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.inkMuted,
                    )
                    if (memo.visibility != MemoVisibility.PRIVATE) {
                        Text(
                            text = stringResource(
                                when (memo.visibility) {
                                    MemoVisibility.PUBLIC -> R.string.memo_public
                                    MemoVisibility.PROTECTED -> R.string.memo_protected
                                    MemoVisibility.SPACE -> R.string.memo_space
                                    MemoVisibility.PRIVATE -> R.string.memo_visibility
                                },
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.inkMuted,
                        )
                    }
                }

                val imageFiles = remember(memo.attachments) {
                    memo.attachments.filter { it.mimeType.startsWith("image/") }.associateBy(MemoAttachment::name)
                }
                val inlineMatches = remember(memo.content, imageFiles) {
                    managedImages.findAll(memo.content)
                        .mapNotNull { match -> imageFiles[match.groupValues[1]]?.let { match to it } }
                        .toList()
                }

                if (inlineMatches.isNotEmpty()) {
                    var offset = 0
                    for ((match, attachment) in inlineMatches) {
                        val rawSegment = memo.content.substring(offset, match.range.first)
                        val segment = rawSegment.trim()
                        if (segment.isNotEmpty()) {
                            val leading = rawSegment.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) 0 else it }
                            val baseLine = countLinesBefore(memo.content, offset + leading)
                            MemoMarkdownContent(
                                content = segment,
                                compactPreview = false,
                                fullMemoContent = memo.content,
                                baseLineIndex = baseLine,
                                onTagClick = {
                                    actions.onOpenDetail(null)
                                    actions.onSelectDestination(NavDestination.Tag(it))
                                },
                                onToggleChecklist = if (isOwn) { updated -> actions.onToggleChecklist(memo, updated) } else null,
                            )
                        }
                        AttachmentImage(
                            attachment = attachment,
                            actions = actions,
                            busy = busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp)
                                .clip(RoundedCornerShape(16.dp)),
                        )
                        offset = match.range.last + 1
                    }
                    val rawTail = memo.content.substring(offset)
                    val tail = rawTail.trim()
                    if (tail.isNotEmpty()) {
                        val leading = rawTail.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) 0 else it }
                        val baseLine = countLinesBefore(memo.content, offset + leading)
                        MemoMarkdownContent(
                            content = tail,
                            compactPreview = false,
                            fullMemoContent = memo.content,
                            baseLineIndex = baseLine,
                            onTagClick = {
                                actions.onOpenDetail(null)
                                actions.onSelectDestination(NavDestination.Tag(it))
                            },
                            onToggleChecklist = if (isOwn) { updated -> actions.onToggleChecklist(memo, updated) } else null,
                        )
                    }
                } else if (memo.content.isNotBlank()) {
                    MemoMarkdownContent(
                        content = memo.content,
                        compactPreview = false,
                        onTagClick = {
                            actions.onOpenDetail(null)
                            actions.onSelectDestination(NavDestination.Tag(it))
                        },
                        onToggleChecklist = if (isOwn) { updated -> actions.onToggleChecklist(memo, updated) } else null,
                    )
                }

                val inlineNames = inlineMatches.map { it.second.name }.toSet()
                for (attachment in memo.attachments) {
                    if (attachment.name in imageFiles && attachment.name !in inlineNames) {
                        AttachmentImage(
                            attachment = attachment,
                            actions = actions,
                            busy = busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp)
                                .clip(RoundedCornerShape(16.dp)),
                        )
                    } else if (attachment.name !in imageFiles) {
                        AttachmentRowPill(attachment, palette) { actions.onOpenAttachment(attachment) }
                    }
                }

                memo.location?.let { location ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.card)
                            .border(1.dp, palette.cardBorder, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = MemolumeIcons.Location,
                            contentDescription = null,
                            tint = palette.accentText,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = location.label.ifBlank { "${location.latitude}, ${location.longitude}" },
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.inkSecondary,
                        )
                    }
                }

                if (memo.linkedMemos.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.linked_memos_title),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.inkMuted,
                        )
                        for (linkedName in memo.linkedMemos) {
                            val target = allMemos.firstOrNull { it.name == linkedName }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.card)
                                    .border(1.dp, palette.cardBorder, RoundedCornerShape(14.dp))
                                    .clickable(enabled = target != null) { actions.onOpenDetail(linkedName) }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = MemolumeIcons.Link,
                                    contentDescription = null,
                                    tint = palette.accentText,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = target?.content?.lineSequence()?.firstOrNull { it.isNotBlank() } ?: linkedName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResourcesGallery(
    state: MemolumeState,
    actions: MemolumeActions,
    busy: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMemolumePalette.current
    val page = state.attachmentPage
    val attachments = page?.attachments.orEmpty()
    val refreshing = state.operation == Operation.LoadAttachments
    val refreshFailed = state.failedOperation == Operation.LoadAttachments
    val moreFailed = state.failedOperation == Operation.MoreAttachments
    val gridState = rememberLazyGridState()

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = actions.onRefreshAttachments,
        modifier = modifier.fillMaxWidth(),
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            modifier = Modifier.fillMaxSize().fadeUnderHeader(
                canScrollBackward = { gridState.canScrollBackward },
                firstItemIndex = { gridState.firstVisibleItemIndex },
                firstItemOffset = { gridState.firstVisibleItemScrollOffset },
            ),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.failure != null && !moreFailed) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        ErrorText(state.failure)
                        if (refreshFailed) {
                            TextButton(onClick = actions.onRefreshAttachments, enabled = !busy) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                }
            }

            if (page != null && attachments.isEmpty() && page.nextPageToken == null &&
                !refreshing && state.failure == null
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(R.string.empty_resources),
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 20.dp),
                    )
                }
            }

            items(attachments, key = { it.name }) { item ->
                val shape = RoundedCornerShape(18.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(palette.card)
                        .border(1.dp, palette.cardBorder, shape)
                        .clickable(enabled = !busy) { actions.onOpenAttachment(item) },
                ) {
                    if (item.mimeType.startsWith("image/")) {
                        AttachmentImage(
                            attachment = item,
                            actions = actions,
                            busy = busy,
                            modifier = Modifier.fillMaxWidth().aspectRatio(1.25f),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1.25f)
                                .background(palette.cardSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (item.mimeType.startsWith("audio/")) MemolumeIcons.Mic else MemolumeIcons.Attachment,
                                contentDescription = null,
                                tint = palette.accentText,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                    Text(
                        text = item.filename.ifBlank { item.name.substringAfter('/') },
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                    )
                }
            }

            if (page?.nextPageToken != null && !refreshFailed) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (moreFailed) state.failure?.let { ErrorText(it) }
                        TextButton(onClick = actions.onLoadMoreAttachments, enabled = !busy) {
                            Text(
                                text = stringResource(
                                    when {
                                        state.operation == Operation.MoreAttachments -> R.string.loading_more
                                        moreFailed -> R.string.retry
                                        else -> R.string.load_more
                                    },
                                ),
                                color = palette.accentText,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingCaptureDock(
    hasDraft: Boolean,
    enabled: Boolean,
    palette: MemolumePalette,
    onOpenEditor: () -> Unit,
    onQuickAudio: () -> Unit,
    onQuickImage: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(if (palette.isDark) 8.dp else 14.dp, CircleShape, ambientColor = Color(0x1F18274B))
            .clip(CircleShape)
            .background(palette.glassSurface)
            .border(1.dp, palette.glassBorder, CircleShape)
            .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(if (hasDraft) R.string.resume_draft else R.string.quick_capture_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = palette.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).clickable(enabled = enabled, onClick = onOpenEditor).padding(vertical = 8.dp),
        )
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(palette.cardSoft)
                .clickable(enabled = enabled, onClick = onQuickAudio),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MemolumeIcons.Mic,
                contentDescription = stringResource(R.string.record_audio),
                tint = palette.inkSecondary,
                modifier = Modifier.size(16.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(palette.cardSoft)
                .clickable(enabled = enabled, onClick = onQuickImage),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MemolumeIcons.Image,
                contentDescription = stringResource(R.string.insert_image),
                tint = palette.inkSecondary,
                modifier = Modifier.size(16.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(palette.accent, palette.accentSecondary)))
                .clickable(enabled = enabled, onClick = onOpenEditor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MemolumeIcons.Plus,
                contentDescription = stringResource(R.string.write_memo),
                tint = Color.White,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
internal fun GlassIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String?,
    palette: MemolumePalette,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(palette.glassSurface)
            .border(1.dp, palette.cardBorder, RoundedCornerShape(13.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = palette.ink,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun AuthorAvatar(label: String, palette: MemolumePalette) {
    val initial = label.firstOrNull()?.uppercaseChar()?.toString() ?: "M"
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(Brush.linearGradient(listOf(palette.accent, palette.accentSecondary))),
        contentAlignment = Alignment.Center,
    ) {
        Text(initial, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ImageAttachmentGrid(
    images: List<MemoAttachment>,
    actions: MemolumeActions,
    busy: Boolean,
) {
    if (images.size == 1) {
        AttachmentImage(
            attachment = images.first(),
            actions = actions,
            busy = busy,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp)
                .clip(RoundedCornerShape(14.dp)),
        )
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            images.take(2).forEachIndexed { idx, img ->
                AttachmentImage(
                    attachment = img,
                    actions = actions,
                    busy = busy,
                    modifier = Modifier
                        .weight(if (idx == 0) 1.3f else 1f)
                        .heightIn(min = 112.dp, max = 140.dp)
                        .clip(RoundedCornerShape(14.dp)),
                )
            }
        }
    }
}

@Composable
private fun AttachmentRowPill(
    attachment: MemoAttachment,
    palette: MemolumePalette,
    onClick: () -> Unit,
) {
    val isAudio = attachment.mimeType.startsWith("audio/")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.cardSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(palette.accent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isAudio) MemolumeIcons.Play else MemolumeIcons.Attachment,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(13.dp),
            )
        }
        Text(
            text = attachment.filename.ifBlank { stringResource(R.string.add_attachment) },
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = palette.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MemoActionsMenu(
    memo: Memo,
    busy: Boolean,
    onEdit: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onDelete: () -> Unit,
    showArchiveAction: Boolean = true,
) {
    val palette = LocalMemolumePalette.current
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = !busy) { open = true },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MemolumeIcons.MoreHoriz,
                contentDescription = stringResource(R.string.memo_actions),
                tint = palette.inkMuted,
                modifier = Modifier.size(16.dp),
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = palette.card,
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.edit_memo), color = palette.ink) },
                onClick = { open = false; onEdit() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(if (memo.pinned) R.string.unpin_memo else R.string.pin_memo), color = palette.ink) },
                onClick = { open = false; onTogglePin() },
            )
            if (showArchiveAction) {
                DropdownMenuItem(
                    text = { Text(stringResource(if (memo.archived) R.string.unarchive_memo else R.string.archive_memo), color = palette.ink) },
                    onClick = { open = false; onToggleArchive() },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.delete_memo), color = palette.danger) },
                onClick = { open = false; onDelete() },
            )
        }
    }
}

@Composable
private fun AttachmentImage(
    attachment: MemoAttachment,
    actions: MemolumeActions,
    busy: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMemolumePalette.current
    val image by produceState<android.graphics.Bitmap?>(null, attachment.name) {
        value = actions.onThumbnail(attachment)
    }
    val bmp = image
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = attachment.filename,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .background(palette.cardSoft)
                .clickable(enabled = !busy) { actions.onOpenAttachment(attachment) },
        )
    } else {
        Box(modifier = modifier.height(120.dp).background(palette.cardSoft))
    }
}

@Composable
private fun destinationTitle(destination: NavDestination, selectedDate: LocalDate?): String {
    if (selectedDate != null) {
        val locale = Locale.getDefault()
        val pattern = if (locale.language == "zh") "M月d日" else "MMM d"
        return selectedDate.format(DateTimeFormatter.ofPattern(pattern, locale))
    }
    return when (destination) {
        NavDestination.Timeline -> stringResource(R.string.timeline)
        NavDestination.Explore -> stringResource(R.string.explore)
        NavDestination.Resources -> stringResource(R.string.resources)
        NavDestination.Archived -> stringResource(R.string.archived)
        is NavDestination.Tag -> "#${destination.tag}"
    }
}

private fun formatRelativeTime(instant: Instant?): String {
    if (instant == null) return ""
    val now = Instant.now()
    val minutes = java.time.Duration.between(instant, now).toMinutes()
    val zone = ZoneId.systemDefault()
    val localDate = instant.atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    val locale = Locale.getDefault()
    return when {
        minutes in 0..1 -> if (locale.language == "zh") "刚刚" else "Just now"
        minutes in 2..59 -> if (locale.language == "zh") "${minutes} 分钟前" else "${minutes}m ago"
        localDate == today -> instant.atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))
        localDate == today.minusDays(1) -> {
            val hm = instant.atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))
            if (locale.language == "zh") "昨天 $hm" else "Yesterday $hm"
        }
        else -> {
            val pattern = if (locale.language == "zh") "M月d日 HH:mm" else "MMM d, HH:mm"
            instant.atZone(zone).format(DateTimeFormatter.ofPattern(pattern, locale))
        }
    }
}

private fun formatFullTime(instant: Instant?): String {
    if (instant == null) return ""
    val locale = Locale.getDefault()
    val pattern = if (locale.language == "zh") "yyyy年M月d日 HH:mm" else "MMM d, yyyy · HH:mm"
    return instant.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern, locale))
}

@Composable
internal fun ErrorText(failure: Failure) {
    val palette = LocalMemolumePalette.current
    Text(
        stringResource(failure.message),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = palette.danger,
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
