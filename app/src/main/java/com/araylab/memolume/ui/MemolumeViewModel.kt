package com.araylab.memolume.ui

import android.app.Application
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.araylab.memolume.data.Account
import com.araylab.memolume.data.AttachmentPage
import com.araylab.memolume.data.ConnectionStore
import com.araylab.memolume.data.Draft
import com.araylab.memolume.data.DraftStore
import com.araylab.memolume.data.DraftAttachment
import com.araylab.memolume.data.MemoAttachment
import com.araylab.memolume.data.MemoLocation
import com.araylab.memolume.data.MemoPage
import com.araylab.memolume.data.MemoVisibility
import com.araylab.memolume.data.Failure
import com.araylab.memolume.data.Memo
import com.araylab.memolume.data.MemosApi
import com.araylab.memolume.data.MemosException
import com.araylab.memolume.data.PreferencesStore
import com.araylab.memolume.data.QuickCreateAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

internal enum class Operation {
    Restore, Connect, Refresh, More, Disconnect, OpenEditor, CloseEditor, SaveMemo,
    AddAttachment, OpenAttachment, DeleteMemo, LoadExplore, LoadArchived, LoadDate, UpdateMemoMeta,
    LoadAttachments, MoreAttachments,
}

internal enum class ThemePreference { SYSTEM, LIGHT, DARK }

internal enum class QuickAction { NONE, AUDIO, IMAGE, ATTACHMENT, LINK, MARKUP, LOCATION }

internal fun QuickCreateAction.toQuickAction(): QuickAction = when (this) {
    QuickCreateAction.AUDIO -> QuickAction.AUDIO
    QuickCreateAction.IMAGE -> QuickAction.IMAGE
    QuickCreateAction.ATTACHMENT -> QuickAction.ATTACHMENT
    QuickCreateAction.LINK -> QuickAction.LINK
    QuickCreateAction.MARKUP -> QuickAction.MARKUP
    QuickCreateAction.LOCATION -> QuickAction.LOCATION
}

internal sealed interface NavDestination {
    data object Timeline : NavDestination
    data object Explore : NavDestination
    data object Resources : NavDestination
    data object Archived : NavDestination
    data class Tag(val tag: String) : NavDestination
}

internal data class MemolumeState(
    val server: String? = null,
    val account: String? = null,
    val accountName: String? = null,
    val accountAvatarUrl: String? = null,
    val memos: List<Memo> = emptyList(),
    val nextPageToken: String? = null,
    // Individually verified entries are visible but don't establish how far pagination has reached.
    val retainedTimelineMemoNames: Set<String> = emptySet(),
    val dateMemos: List<Memo> = emptyList(),
    val dateNextPageToken: String? = null,
    val dateFilterUsesServerQuery: Boolean = false,
    val exploreMemos: List<Memo> = emptyList(),
    val exploreNextPageToken: String? = null,
    val exploreNeedsRefresh: Boolean = false,
    val archivedMemos: List<Memo> = emptyList(),
    val archivedNextPageToken: String? = null,
    val attachmentPage: AttachmentPage? = null,
    val destination: NavDestination = NavDestination.Timeline,
    val selectedDate: LocalDate? = null,
    val searchQuery: String = "",
    val viewingMemoName: String? = null,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val quickCreateActions: List<QuickCreateAction> = QuickCreateAction.defaultSelection,
    val operation: Operation? = null,
    val failedOperation: Operation? = null,
    val failure: Failure? = null,
    val editor: Draft? = null,
    val editorRevision: Int = 0,
    val pendingQuickAction: QuickAction = QuickAction.NONE,
    val hasDraft: Boolean = false,
    val savedMemo: Boolean = false,
    val deletedMemo: Boolean = false,
) {
    val shouldLoadExploreOnEntry: Boolean get() = exploreNeedsRefresh || exploreMemos.isEmpty()
    val canEnterExplore: Boolean get() = !shouldLoadExploreOnEntry || operation == null || operation == Operation.LoadDate
    val canEnterResources: Boolean get() = operation == null || operation == Operation.LoadDate
    val pagedTimelineMemos: List<Memo> get() =
        if (retainedTimelineMemoNames.isEmpty()) memos else memos.filterNot { it.name in retainedTimelineMemoNames }

    fun matchesConnection(server: String, account: Account): Boolean =
        this.server == server && accountName == account.name

    fun withVerifiedConnection(
        server: String,
        account: Account,
        timeline: MemoPage,
        hasDraft: Boolean,
    ): MemolumeState {
        val workspace = if (matchesConnection(server, account)) this else MemolumeState(
            themePreference = themePreference,
            quickCreateActions = quickCreateActions,
            operation = operation,
        )
        val connected = workspace.copy(
            server = server,
            account = account.label,
            accountName = account.name,
            accountAvatarUrl = account.avatarUrl.ifBlank { null },
            hasDraft = hasDraft,
        )
        return MemoFeedPagination.applyTimelinePage(connected, null, timeline)
    }

    fun withRetainedTimelineMemos(retainedMemos: List<Memo>): MemolumeState {
        if (retainedMemos.isEmpty()) return this
        return copy(
            memos = (memos + retainedMemos).sortedWith(timelineOrder),
            retainedTimelineMemoNames = retainedMemos.mapTo(mutableSetOf(), Memo::name),
        )
    }

    fun moveMemoAfterArchiveChange(memo: Memo): MemolumeState {
        fun List<Memo>.moveHere(include: Boolean): List<Memo> {
            val remaining = filterNot { it.name == memo.name }
            return if (include) (remaining + memo).sortedWith(timelineOrder) else remaining
        }

        val exploreChanged = exploreMemos.any { it.name == memo.name } ||
            (memo.visibility == MemoVisibility.PUBLIC && (exploreMemos.isNotEmpty() || exploreNextPageToken != null))
        return copy(
            memos = memos.moveHere(!memo.archived),
            archivedMemos = archivedMemos.moveHere(memo.archived),
            dateMemos = dateMemos.moveHere(
                !memo.archived && selectedDate != null &&
                    memo.createdAt?.atZone(ZoneId.systemDefault())?.toLocalDate() == selectedDate,
            ),
            exploreMemos = exploreMemos.filterNot { it.name == memo.name },
            viewingMemoName = viewingMemoName.takeUnless { it == memo.name },
            nextPageToken = null,
            retainedTimelineMemoNames = retainedTimelineMemoNames - memo.name,
            archivedNextPageToken = null,
            dateNextPageToken = null,
            exploreNextPageToken = exploreNextPageToken.takeUnless { exploreChanged },
            exploreNeedsRefresh = exploreNeedsRefresh || exploreChanged,
        )
    }
}

private val timelineOrder = compareByDescending<Memo> { it.pinned }.thenByDescending { it.createdAt }

internal data class DateLoadOutcome(
    val timelineMemos: List<Memo>,
    val timelineNextToken: String?,
    val dateMemos: List<Memo>,
    val dateNextToken: String?,
    val usedServerQuery: Boolean,
    val consumedCursors: Set<String> = emptySet(),
)

internal object MemoFeedPagination {
    suspend fun reloadTimelineWindow(
        previouslyLoaded: List<Memo>,
        firstPage: MemoPage,
        fetchPage: suspend (String) -> MemoPage,
    ): MemoPage {
        val boundary = previouslyLoaded.maxWithOrNull(timelineOrder)
        val boundaryNames = previouslyLoaded.filter { boundary != null && timelineOrder.compare(it, boundary) == 0 }
            .mapTo(mutableSetOf(), Memo::name)
        val memos = linkedMapOf<String, Memo>()
        val requestedCursors = mutableSetOf<String>()
        var page = firstPage

        // Start from the latest page and continue through the old window even if new notes shifted it.
        while (true) {
            for (memo in page.memos) {
                memos.putIfAbsent(memo.name, memo)
                // A memo moved ahead of the old boundary cannot mark that position as reached.
                if (boundary != null && timelineOrder.compare(memo, boundary) == 0) {
                    boundaryNames.remove(memo.name)
                }
            }
            val cursor = page.nextPageToken?.takeUnless { it in requestedCursors }
            val passedBoundary = boundary != null && page.memos.any { timelineOrder.compare(it, boundary) > 0 }
            if (cursor == null || boundaryNames.isEmpty() || passedBoundary) {
                return MemoPage(memos.values.toList(), cursor)
            }
            requestedCursors += cursor
            page = try {
                fetchPage(cursor)
            } catch (_: MemosException) {
                // Keep the last successful page and the cursor that failed so the user can retry it.
                return MemoPage(memos.values.toList(), cursor)
            }
        }
    }

    suspend fun revalidateMissingTimelineMemos(
        previouslyLoaded: List<Memo>,
        refreshed: MemoPage,
        fetchMemo: suspend (String) -> Memo?,
    ): List<Memo> {
        if (refreshed.nextPageToken == null) return emptyList()
        val pagedNames = refreshed.memos.mapTo(hashSetOf(), Memo::name)
        return previouslyLoaded.mapNotNull { memo ->
            if (memo.name in pagedNames) return@mapNotNull null
            try {
                fetchMemo(memo.name)
            } catch (_: MemosException) {
                // This optional lookup can be retried through normal pagination.
                null
            }
        }
    }

    fun visibleMemos(state: MemolumeState, zone: ZoneId): List<Memo> {
        val selectedDate = state.selectedDate
        val sourceList = when {
            selectedDate != null -> (state.dateMemos + state.memos)
                .distinctBy(Memo::name)
                .sortedWith(compareByDescending<Memo> { it.pinned }.thenByDescending { it.createdAt })
            state.destination == NavDestination.Explore -> state.exploreMemos
            state.destination == NavDestination.Archived -> state.archivedMemos
            else -> state.memos
        }
        val tagFilter = if (selectedDate == null) (state.destination as? NavDestination.Tag)?.tag else null
        val query = state.searchQuery.trim()
        return sourceList.filter { memo ->
            val matchesTag = tagFilter == null || memo.tags.any {
                it == tagFilter || it.startsWith("$tagFilter/")
            }
            val matchesDate = selectedDate == null ||
                memo.createdAt?.atZone(zone)?.toLocalDate() == selectedDate
            val matchesQuery = query.isEmpty() ||
                memo.content.contains(query, ignoreCase = true) ||
                memo.tags.any { it.contains(query, ignoreCase = true) }
            matchesTag && matchesDate && matchesQuery
        }
    }

    fun activeNextPageToken(state: MemolumeState): String? = when {
        state.selectedDate != null && state.dateFilterUsesServerQuery -> state.dateNextPageToken
        state.selectedDate != null -> state.nextPageToken
        state.destination == NavDestination.Explore -> state.exploreNextPageToken
        state.destination == NavDestination.Archived -> state.archivedNextPageToken
        else -> state.nextPageToken
    }

    fun shouldShowLoadMore(state: MemolumeState): Boolean = activeNextPageToken(state) != null

    fun applyExplorePage(current: MemolumeState, requestedCursor: String?, page: MemoPage): MemolumeState {
        val original = if (requestedCursor == null) emptyList() else current.exploreMemos
        return current.copy(
            exploreMemos = (original + page.memos).distinctBy(Memo::name),
            exploreNextPageToken = resolveNextToken(current.exploreNextPageToken, requestedCursor, page.nextPageToken),
            exploreNeedsRefresh = current.exploreNeedsRefresh && requestedCursor != null,
        )
    }

    suspend fun loadDateWithFallback(
        date: LocalDate,
        zone: ZoneId,
        initialTimelineMemos: List<Memo>,
        initialTimelineNextToken: String?,
        fetchDatePage: suspend (String?) -> com.araylab.memolume.data.MemoPage,
        fetchTimelinePage: suspend (String) -> com.araylab.memolume.data.MemoPage,
        maxFallbackPages: Int = 8,
    ): DateLoadOutcome {
        try {
            val page = fetchDatePage(null)
            return DateLoadOutcome(
                timelineMemos = initialTimelineMemos,
                timelineNextToken = initialTimelineNextToken,
                dateMemos = page.memos.distinctBy(Memo::name),
                dateNextToken = page.nextPageToken,
                usedServerQuery = true,
            )
        } catch (error: MemosException) {
            if (error.failure != Failure.UnsupportedServer) throw error
        }

        var accumulated = initialTimelineMemos
        var cursor = initialTimelineNextToken
        var pagesFetched = 0
        val consumedCursors = linkedSetOf<String>()

        fun hasTargetDate(list: List<Memo>): Boolean =
            list.any { it.createdAt?.atZone(zone)?.toLocalDate() == date }

        fun crossedBeforeDate(list: List<Memo>): Boolean =
            list.any { memo ->
                !memo.pinned && (memo.createdAt?.atZone(zone)?.toLocalDate()?.isBefore(date) == true)
            }

        while (cursor != null && pagesFetched < maxFallbackPages && !hasTargetDate(accumulated) && !crossedBeforeDate(accumulated)) {
            consumedCursors += cursor
            val page = fetchTimelinePage(cursor)
            accumulated = (accumulated + page.memos).distinctBy(Memo::name)
            cursor = page.nextPageToken?.takeUnless { it == cursor || it in consumedCursors }
            pagesFetched++
        }

        return DateLoadOutcome(
            timelineMemos = accumulated,
            timelineNextToken = cursor,
            dateMemos = accumulated.filter { it.createdAt?.atZone(zone)?.toLocalDate() == date },
            dateNextToken = null,
            usedServerQuery = false,
            consumedCursors = consumedCursors,
        )
    }

    /**
     * Applies a fetched timeline [page] requested at [requestedCursor] without regressing
     * [MemolumeState.nextPageToken] if concurrent pagination already advanced past [requestedCursor].
     */
    fun applyTimelinePage(
        current: MemolumeState,
        requestedCursor: String?,
        page: com.araylab.memolume.data.MemoPage,
        accountLabel: String? = current.account,
        accountName: String? = current.accountName,
    ): MemolumeState {
        if (requestedCursor == null) {
            return current.copy(
                account = accountLabel,
                accountName = accountName,
                memos = page.memos.distinctBy(Memo::name),
                nextPageToken = page.nextPageToken,
                retainedTimelineMemoNames = emptySet(),
            )
        }
        return mergeTimelineMemos(current, page.memos).copy(
            account = accountLabel,
            accountName = accountName,
            nextPageToken = resolveNextToken(current.nextPageToken, requestedCursor, page.nextPageToken),
        )
    }

    private fun mergeTimelineMemos(current: MemolumeState, pagedMemos: List<Memo>): MemolumeState {
        val nowPaged = pagedMemos.mapTo(hashSetOf(), Memo::name).intersect(current.retainedTimelineMemoNames)
        return current.copy(
            memos = (current.memos.filterNot { it.name in nowPaged } + pagedMemos)
                .distinctBy(Memo::name)
                .sortedWith(timelineOrder),
            retainedTimelineMemoNames = current.retainedTimelineMemoNames - nowPaged,
        )
    }

    fun resolveNextToken(
        currentToken: String?,
        requestedCursor: String?,
        responseToken: String?,
    ): String? {
        if (requestedCursor != null && currentToken != requestedCursor) return currentToken
        return responseToken?.takeUnless { it == requestedCursor }
    }

    /**
     * Merges a completed date query into [latest] without clobbering newer timeline pages loaded
     * concurrently since [snapshot] was captured.
     */
    fun applyDateOutcome(
        latest: MemolumeState,
        snapshot: MemolumeState,
        outcome: DateLoadOutcome,
    ): MemolumeState {
        if (outcome.usedServerQuery) {
            return latest.copy(
                dateMemos = outcome.dateMemos,
                dateNextPageToken = outcome.dateNextToken,
                dateFilterUsesServerQuery = true,
            )
        }
        val nextTimelineToken = if (
            latest.nextPageToken == snapshot.nextPageToken ||
            latest.nextPageToken in outcome.consumedCursors
        ) {
            outcome.timelineNextToken
        } else {
            latest.nextPageToken
        }
        return mergeTimelineMemos(latest, outcome.timelineMemos).copy(
            nextPageToken = nextTimelineToken,
            dateMemos = outcome.dateMemos,
            dateNextPageToken = outcome.dateNextToken,
            dateFilterUsesServerQuery = false,
        )
    }
}

internal class DateSelectionCoordinator(
    private val scope: CoroutineScope,
    private val readState: () -> MemolumeState,
    private val writeState: (MemolumeState) -> Unit,
    private val loadDate: suspend (LocalDate, MemolumeState) -> DateLoadOutcome?,
) {
    private var activeJob: Job? = null
    private var requestToken: Long = 0L

    fun cancel() {
        requestToken++
        activeJob?.cancel()
        activeJob = null
        val current = readState()
        if (current.operation == Operation.LoadDate) {
            writeState(current.copy(operation = null))
        }
    }

    fun select(date: LocalDate?) {
        val current = readState()
        val next = if (current.selectedDate == date) null else date
        cancel()
        val afterCancel = readState()
        writeState(
            afterCancel.copy(
                destination = if (next != null) NavDestination.Timeline else afterCancel.destination,
                selectedDate = next,
                dateMemos = emptyList(),
                dateNextPageToken = null,
                dateFilterUsesServerQuery = false,
                viewingMemoName = null,
                failure = null,
                failedOperation = null,
                operation = if (next != null && afterCancel.operation == null) Operation.LoadDate else afterCancel.operation,
            ),
        )
        if (next == null) return
        val token = ++requestToken
        activeJob = scope.launch {
            try {
                val snapshot = readState()
                val outcome = loadDate(next, snapshot)
                if (token == requestToken && outcome != null) {
                    val latest = readState()
                    if (latest.selectedDate == next) {
                        writeState(MemoFeedPagination.applyDateOutcome(latest, snapshot, outcome))
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (token == requestToken) {
                    val latest = readState()
                    writeState(
                        latest.copy(
                            failure = (error as? MemosException)?.failure ?: Failure.DeviceStorage,
                            failedOperation = Operation.LoadDate,
                        ),
                    )
                }
            } finally {
                if (token == requestToken) {
                    val latest = readState()
                    if (latest.operation == Operation.LoadDate) {
                        writeState(latest.copy(operation = null))
                    }
                }
            }
        }
    }
}

internal data class AvatarCacheKey(
    val server: String,
    val accountName: String,
    val avatarUrl: String,
)

internal class AccountAvatarCache<T : Any> {
    private val lock = Any()
    private var activeToken: Any? = null
    private var entry: Pair<AvatarCacheKey, T>? = null

    fun reset(newToken: Any? = null) {
        synchronized(lock) {
            activeToken = newToken
            entry = null
        }
    }

    suspend fun getOrLoad(
        token: Any,
        key: AvatarCacheKey,
        load: suspend () -> T?,
    ): T? {
        synchronized(lock) {
            if (activeToken !== token) return null
            entry?.takeIf { it.first == key }?.second?.let { return it }
        }
        val loaded = load() ?: return null
        synchronized(lock) {
            if (activeToken !== token) return null
            entry = key to loaded
            return loaded
        }
    }
}

internal class AccountProfileRefreshCoordinator(
    private val scope: CoroutineScope,
) {
    private var activeJob: Job? = null

    fun schedule(
        isStillActive: () -> Boolean,
        fetchAccount: suspend () -> Account,
        persistAccount: suspend (Account) -> Boolean = { true },
        onApplied: (Account) -> Unit,
    ) {
        activeJob?.cancel()
        activeJob = scope.launch {
            val refreshed = try {
                fetchAccount()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                return@launch
            }
            ensureActive()
            if (!isStillActive()) return@launch
            val committed = try {
                persistAccount(refreshed)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Storage or encryption errors during silent background profile refresh are recoverable.
                return@launch
            }
            ensureActive()
            if (committed && isStillActive()) {
                onApplied(refreshed)
            }
        }
    }

    fun cancel() {
        activeJob?.cancel()
        activeJob = null
    }
}

internal class MemolumeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val store = ConnectionStore(application)
    private val drafts = DraftStore(application)
    private val preferences = PreferencesStore(application)
    private var autosave: Job? = null
    private var timelineReload: Job? = null
    private val mutableState = MutableStateFlow(
        MemolumeState(quickCreateActions = preferences.loadQuickCreateActions()),
    )
    val state = mutableState.asStateFlow()

    @Volatile private var api: MemosApi? = null
    @Volatile private var account: Account? = null
    private val avatarCache = AccountAvatarCache<android.graphics.Bitmap>()
    private val profileRefreshCoordinator = AccountProfileRefreshCoordinator(viewModelScope)

    private val dateCoordinator = DateSelectionCoordinator(
        scope = viewModelScope,
        readState = { mutableState.value },
        writeState = { mutableState.value = it },
        loadDate = { date, snapshot -> loadDateOutcome(date, snapshot) },
    )

    init {
        perform(Operation.Restore) {
            val (connection, cachedAccount) = store.load() ?: return@perform
            val client = MemosApi(connection)
            api = client
            avatarCache.reset(client)
            mutableState.value = mutableState.value.copy(server = connection.server)
            val user = cachedAccount ?: client.account().also { verified ->
                store.save(connection, verified)
            }
            account = user
            mutableState.value = mutableState.value.copy(
                account = user.label,
                accountName = user.name,
                accountAvatarUrl = user.avatarUrl.ifBlank { null },
                hasDraft = drafts.exists(connection.server, user),
            )
            readMemos()
            // Refresh avatar/profile asynchronously after timeline restore so Operation.Restore does not block the UI.
            if (cachedAccount != null && cachedAccount.avatarUrl.isBlank()) {
                val stillConnected = {
                    api === client &&
                        account == user &&
                        mutableState.value.matchesConnection(connection.server, user)
                }
                profileRefreshCoordinator.schedule(
                    isStillActive = stillConnected,
                    fetchAccount = { client.account() },
                    persistAccount = { refreshed ->
                        if (refreshed == user) {
                            false
                        } else {
                            store.updateAccountIfMatches(
                                expectedConnection = connection,
                                expectedAccount = user,
                                updatedAccount = refreshed,
                                isStillActive = stillConnected,
                            )
                        }
                    },
                    onApplied = { refreshed ->
                        account = refreshed
                        mutableState.value = mutableState.value.copy(
                            account = refreshed.label,
                            accountName = refreshed.name,
                            accountAvatarUrl = refreshed.avatarUrl.ifBlank { null },
                        )
                    },
                )
            }
        }
    }

    fun connect(address: String, token: String) = perform(Operation.Connect) {
        val connection = MemosApi.connection(address, token)
        val client = MemosApi(connection)
        client.checkInstance()
        val verifiedAccount = client.account()
        val current = mutableState.value
        val previouslyLoaded = current.memos.takeIf { current.matchesConnection(connection.server, verifiedAccount) }
            .orEmpty()
        val firstPage = client.listMemos(verifiedAccount, null)
        val hasDraft = drafts.exists(connection.server, verifiedAccount)
        profileRefreshCoordinator.cancel()
        store.save(connection, verifiedAccount)
        api = client
        account = verifiedAccount
        avatarCache.reset(client)
        val connected = mutableState.value.withVerifiedConnection(
            connection.server, verifiedAccount, firstPage, hasDraft,
        )
        mutableState.value = connected
        if (previouslyLoaded.isNotEmpty() && firstPage.nextPageToken != null) {
            timelineReload = viewModelScope.launch {
                yield()
                val timeline = MemoFeedPagination.reloadTimelineWindow(current.pagedTimelineMemos, firstPage) { cursor ->
                    client.listMemos(verifiedAccount, cursor)
                }
                ensureActive()
                val latest = currentTimeline(client, connected) ?: return@launch
                val reloaded = MemoFeedPagination.applyTimelinePage(latest, null, timeline)
                mutableState.value = reloaded
                val retained = MemoFeedPagination.revalidateMissingTimelineMemos(previouslyLoaded, timeline) { name ->
                    client.findTimelineMemo(verifiedAccount, name)
                }
                ensureActive()
                val latestAfterLookup = currentTimeline(client, reloaded) ?: return@launch
                mutableState.value = latestAfterLookup.withRetainedTimelineMemos(retained)
            }
        }
    }

    private fun currentTimeline(client: MemosApi, snapshot: MemolumeState): MemolumeState? {
        val latest = mutableState.value
        return latest.takeIf {
            api === client && it.memos == snapshot.memos && it.nextPageToken == snapshot.nextPageToken &&
                it.retainedTimelineMemoNames == snapshot.retainedTimelineMemoNames
        }
    }

    fun refresh() {
        dateCoordinator.cancel()
        val current = mutableState.value
        when {
            current.selectedDate != null -> {
                val date = current.selectedDate
                perform(Operation.Refresh) {
                    readMemos()
                    val snapshot = mutableState.value
                    val outcome = loadDateOutcome(date, snapshot)
                    if (outcome != null && mutableState.value.selectedDate == date) {
                        mutableState.value = MemoFeedPagination.applyDateOutcome(mutableState.value, snapshot, outcome)
                    }
                }
            }
            current.destination == NavDestination.Explore -> perform(Operation.LoadExplore) { readExploreMemos() }
            current.destination == NavDestination.Archived -> perform(Operation.LoadArchived) { readArchivedMemos() }
            else -> perform(Operation.Refresh) { readMemos() }
        }
    }

    fun loadMore() {
        val state = mutableState.value
        val selectedDate = state.selectedDate
        when {
            selectedDate != null && state.dateFilterUsesServerQuery -> {
                val cursor = state.dateNextPageToken ?: return
                perform(Operation.More) { readMoreDateMemos(selectedDate, cursor) }
            }
            state.destination == NavDestination.Explore -> {
                val cursor = state.exploreNextPageToken ?: return
                perform(Operation.More) { readExploreMemos(cursor) }
            }
            state.destination == NavDestination.Archived -> {
                val cursor = state.archivedNextPageToken ?: return
                perform(Operation.More) { readArchivedMemos(cursor) }
            }
            else -> {
                val cursor = state.nextPageToken ?: return
                perform(Operation.More) { readMemos(cursor) }
            }
        }
    }

    fun selectDestination(destination: NavDestination) {
        val beforeNavigation = mutableState.value
        if (destination == NavDestination.Archived && beforeNavigation.operation != null) return
        if (destination == NavDestination.Resources && !beforeNavigation.canEnterResources) return
        if (destination == NavDestination.Explore && !beforeNavigation.canEnterExplore) return
        dateCoordinator.cancel()
        val current = mutableState.value
        mutableState.value = current.copy(
            destination = destination,
            selectedDate = null,
            dateMemos = emptyList(),
            dateNextPageToken = null,
            dateFilterUsesServerQuery = false,
            viewingMemoName = null,
            failure = null,
            failedOperation = null,
        )
        if (destination == NavDestination.Explore && current.shouldLoadExploreOnEntry) {
            perform(Operation.LoadExplore) { readExploreMemos() }
        } else if (destination == NavDestination.Archived) {
            perform(Operation.LoadArchived) { readArchivedMemos() }
        } else if (destination == NavDestination.Resources) {
            refreshAttachments()
        }
    }

    fun refreshAttachments() = perform(Operation.LoadAttachments) { readAttachments() }

    fun loadMoreAttachments() {
        val cursor = mutableState.value.attachmentPage?.nextPageToken ?: return
        perform(Operation.MoreAttachments) { readAttachments(cursor) }
    }

    fun selectDate(date: LocalDate?) {
        timelineReload?.cancel()
        dateCoordinator.select(date)
    }

    fun setSearchQuery(query: String) {
        mutableState.value = mutableState.value.copy(searchQuery = query)
    }

    fun openMemoDetail(memoName: String?) {
        mutableState.value = mutableState.value.copy(viewingMemoName = memoName)
    }

    fun cycleThemePreference() {
        val next = when (mutableState.value.themePreference) {
            ThemePreference.SYSTEM -> ThemePreference.LIGHT
            ThemePreference.LIGHT -> ThemePreference.DARK
            ThemePreference.DARK -> ThemePreference.SYSTEM
        }
        setThemePreference(next)
    }

    fun setThemePreference(preference: ThemePreference) {
        mutableState.value = mutableState.value.copy(themePreference = preference)
    }

    fun toggleQuickCreateAction(action: QuickCreateAction) {
        val updated = QuickCreateAction.toggle(mutableState.value.quickCreateActions, action)
        if (updated == mutableState.value.quickCreateActions) return
        preferences.saveQuickCreateActions(updated)
        mutableState.value = mutableState.value.copy(quickCreateActions = updated)
    }

    suspend fun accountAvatar(avatarUrl: String): android.graphics.Bitmap? = withContext(Dispatchers.IO) {
        val url = avatarUrl.trim()
        if (url.isEmpty()) return@withContext null
        val client = api ?: return@withContext null
        val server = mutableState.value.server ?: return@withContext null
        val accountName = account?.name ?: mutableState.value.accountName ?: return@withContext null
        val key = AvatarCacheKey(server = server, accountName = accountName, avatarUrl = url)
        avatarCache.getOrLoad(token = client, key = key) {
            val bytes = client.downloadAvatar(url) ?: return@getOrLoad null
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 256) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        }
    }

    fun togglePin(memo: Memo) = perform(Operation.UpdateMemoMeta) {
        val client = api ?: return@perform
        val updated = client.updateMemoState(memo.name, pinned = !memo.pinned)
        mutableState.value = mutableState.value.replaceMemoInLists(updated)
    }

    fun toggleArchive(memo: Memo) = perform(Operation.UpdateMemoMeta) {
        val client = api ?: return@perform
        dateCoordinator.cancel()
        val updated = client.updateMemoState(memo.name, archived = !memo.archived)
            .copy(creatorLabel = memo.creatorLabel)
        val current = mutableState.value
        mutableState.value = current.moveMemoAfterArchiveChange(updated)
        // Memos uses offset-based pagination. A move can invalidate cursors in both feeds.
        if (current.nextPageToken != null) readMemos()
        if (current.archivedNextPageToken != null || current.destination == NavDestination.Archived) {
            readArchivedMemos()
        }
        if (current.destination == NavDestination.Explore) readExploreMemos()
        val date = current.selectedDate
        if (date != null && current.dateNextPageToken != null) {
            val snapshot = mutableState.value
            val outcome = loadDateOutcome(date, snapshot)
            if (outcome != null && mutableState.value.selectedDate == date) {
                mutableState.value = MemoFeedPagination.applyDateOutcome(mutableState.value, snapshot, outcome)
            }
        }
    }

    fun toggleChecklistItem(memo: Memo, updatedContent: String) = perform(Operation.UpdateMemoMeta) {
        val client = api ?: return@perform
        val user = account ?: return@perform
        if (memo.creator.isNotBlank() && memo.creator != user.name) return@perform
        val updated = client.updateMemoContent(memo.name, updatedContent)
        mutableState.value = mutableState.value.replaceMemoInLists(updated)
    }

    private fun MemolumeState.replaceMemoInLists(updated: Memo): MemolumeState =
        copy(
            memos = memos.map { if (it.name == updated.name) updated else it }
                .sortedWith(compareByDescending<Memo> { it.pinned }.thenByDescending { it.createdAt }),
            dateMemos = dateMemos.map { if (it.name == updated.name) updated else it }
                .sortedWith(compareByDescending<Memo> { it.pinned }.thenByDescending { it.createdAt }),
            archivedMemos = archivedMemos.map { if (it.name == updated.name) updated else it }
                .sortedWith(compareByDescending<Memo> { it.pinned }.thenByDescending { it.createdAt }),
            exploreMemos = exploreMemos.map { if (it.name == updated.name) updated else it },
        )

    fun disconnect() {
        dateCoordinator.cancel()
        profileRefreshCoordinator.cancel()
        perform(Operation.Disconnect) {
            store.clear()
            api = null
            account = null
            avatarCache.reset(null)
            mutableState.value = MemolumeState(
                themePreference = mutableState.value.themePreference,
                quickCreateActions = mutableState.value.quickCreateActions,
            )
        }
    }

    fun openEditor(memoName: String? = null, quickAction: QuickAction = QuickAction.NONE) = perform(Operation.OpenEditor) {
        val server = mutableState.value.server ?: return@perform
        val user = account ?: return@perform
        val client = api ?: return@perform
        val saved = drafts.load(server, user, memoName)
        val draft = saved ?: if (memoName == null) Draft() else Draft.fromMemo(client.getOwnMemo(user, memoName))
        mutableState.value = mutableState.value.copy(
            editor = draft,
            pendingQuickAction = quickAction,
            savedMemo = false,
            deletedMemo = false,
        )
    }

    fun consumeQuickAction() {
        if (mutableState.value.pendingQuickAction != QuickAction.NONE) {
            mutableState.value = mutableState.value.copy(pendingQuickAction = QuickAction.NONE)
        }
    }

    fun deleteMemo(name: String) = perform(Operation.DeleteMemo) {
        val current = mutableState.value
        val inArchived = current.archivedMemos.any { it.name == name }
        if (current.memos.none { it.name == name } && !inArchived) return@perform
        val server = current.server ?: return@perform
        val user = account ?: return@perform
        val client = api ?: return@perform
        val draft = drafts.load(server, user, name)
        client.deleteMemo(name)
        mutableState.value = current.copy(
            memos = current.memos.filterNot { it.name == name },
            retainedTimelineMemoNames = current.retainedTimelineMemoNames - name,
            dateMemos = current.dateMemos.filterNot { it.name == name },
            archivedMemos = current.archivedMemos.filterNot { it.name == name },
            viewingMemoName = if (current.viewingMemoName == name) null else current.viewingMemoName,
            nextPageToken = current.nextPageToken.takeIf { inArchived },
            archivedNextPageToken = current.archivedNextPageToken.takeUnless { inArchived },
            savedMemo = false,
            deletedMemo = true,
        )
        drafts.save(server, user, null, memoName = name)
        if (draft != null) drafts.clearAttachments(draft)
        if (inArchived) readArchivedMemos() else readMemos()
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

    suspend fun draftThumbnail(draft: Draft, attachment: DraftAttachment) = withContext(Dispatchers.IO) {
        if (!attachment.mimeType.startsWith("image/")) return@withContext null
        if (attachment.local) {
            val file = drafts.attachmentFile(draft, attachment)
            if (!file.exists()) return@withContext null
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 240) sample *= 2
                BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        } else {
            thumbnail(MemoAttachment(attachment.resourceName, attachment.filename, attachment.mimeType))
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
        val latest = mutableState.value
        val updated = if (draft.edit == null) {
            latest.copy(memos = (listOf(memo) + latest.memos).distinctBy(Memo::name))
        } else {
            latest.replaceMemoInLists(memo)
        }
        mutableState.value = updated.copy(
            editor = null,
            hasDraft = draft.edit != null && current.hasDraft,
            savedMemo = true,
            deletedMemo = false,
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
        val page = client.listMemos(user, cursor, archived = false)
        mutableState.value = MemoFeedPagination.applyTimelinePage(
            current = mutableState.value,
            requestedCursor = cursor,
            page = page,
            accountLabel = user.label,
            accountName = user.name,
        )
    }

    private suspend fun readExploreMemos(cursor: String? = null) {
        val client = api ?: return
        val page = client.listExploreMemos(cursor)
        mutableState.value = MemoFeedPagination.applyExplorePage(mutableState.value, cursor, page)
    }

    private suspend fun readArchivedMemos(cursor: String? = null) {
        val client = api ?: return
        val user = account ?: client.account().also { account = it }
        val page = client.listMemos(user, cursor, archived = true)
        val current = mutableState.value
        val original = if (cursor == null) emptyList() else current.archivedMemos
        mutableState.value = current.copy(
            archivedMemos = (original + page.memos).distinctBy(Memo::name),
            archivedNextPageToken = MemoFeedPagination.resolveNextToken(
                current.archivedNextPageToken,
                cursor,
                page.nextPageToken,
            ),
        )
    }

    private suspend fun readAttachments(cursor: String? = null) {
        val client = api ?: return
        val user = account ?: return
        val page = client.listAttachments(user, cursor)
        val current = mutableState.value
        val updated = if (cursor == null) page else current.attachmentPage?.append(page) ?: return
        mutableState.value = current.copy(attachmentPage = updated)
    }

    private suspend fun loadDateOutcome(date: LocalDate, snapshot: MemolumeState): DateLoadOutcome? {
        val client = api ?: return null
        val user = account ?: client.account().also { account = it }
        val zone = ZoneId.systemDefault()
        return MemoFeedPagination.loadDateWithFallback(
            date = date,
            zone = zone,
            initialTimelineMemos = snapshot.pagedTimelineMemos,
            initialTimelineNextToken = snapshot.nextPageToken,
            fetchDatePage = { cursor -> client.listMemosByDate(user, date, zone, cursor) },
            fetchTimelinePage = { cursor -> client.listMemos(user, cursor, archived = false) },
        )
    }

    private suspend fun readMoreDateMemos(date: LocalDate, cursor: String) {
        val client = api ?: return
        val user = account ?: client.account().also { account = it }
        val zone = ZoneId.systemDefault()
        val page = client.listMemosByDate(user, date, zone, cursor)
        val current = mutableState.value
        if (current.selectedDate == date) {
            mutableState.value = current.copy(
                dateMemos = (current.dateMemos + page.memos).distinctBy(Memo::name),
                dateNextPageToken = MemoFeedPagination.resolveNextToken(
                    current.dateNextPageToken,
                    cursor,
                    page.nextPageToken,
                ),
            )
        }
    }

    private fun perform(operation: Operation, block: suspend () -> Unit) {
        val current = mutableState.value
        if (current.operation != null) return
        timelineReload?.cancel()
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
