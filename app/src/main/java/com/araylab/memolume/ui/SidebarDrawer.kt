package com.araylab.memolume.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.araylab.memolume.R
import com.araylab.memolume.data.Memo
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private data class TagNode(
    val fullPath: String,
    val label: String,
    val count: Int,
    val children: List<TagNode>,
)

internal const val SIDEBAR_AVATAR_TAG = "sidebar_account_avatar"
internal const val SIDEBAR_SETTINGS_TAG = "sidebar_settings_button"

@Composable
internal fun MemolumeSidebarSheet(
    state: MemolumeState,
    onSelectDestination: (NavDestination) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onLoadMore: () -> Unit = {},
    onOpenConnection: () -> Unit,
    onCycleTheme: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onLoadAccountAvatar: suspend (String) -> Bitmap? = { null },
) {
    val palette = LocalMemolumePalette.current
    val tagTree = remember(state.memos) { buildTagTree(state.memos) }
    val expandedGroups = remember { mutableStateMapOf<String, Boolean>() }

    ModalDrawerSheet(
        modifier = Modifier.width(316.dp).fillMaxHeight(),
        drawerContainerColor = palette.card,
        drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            // Brand + account row
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.memolume_logo),
                        contentDescription = stringResource(R.string.app_name),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(30.dp),
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.ink,
                    )
                }
                state.account?.let { name ->
                    SidebarAccountAvatar(
                        label = name,
                        server = state.server,
                        accountName = state.accountName,
                        avatarUrl = state.accountAvatarUrl,
                        palette = palette,
                        onLoadAvatar = onLoadAccountAvatar,
                        onClick = onOpenConnection,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CalendarHeatmapCard(
                    memos = state.memos,
                    selectedDate = state.selectedDate,
                    hasMorePages = state.nextPageToken != null,
                    isLoadingMore = state.operation == Operation.More,
                    onSelectDate = onSelectDate,
                    onLoadMore = onLoadMore,
                    palette = palette,
                )

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SidebarNavItem(
                        icon = MemolumeIcons.Timeline,
                        label = stringResource(R.string.timeline),
                        count = state.memos.size.takeIf { it > 0 },
                        selected = state.destination == NavDestination.Timeline && state.selectedDate == null,
                        palette = palette,
                        onClick = { onSelectDestination(NavDestination.Timeline) },
                    )
                    SidebarNavItem(
                        icon = MemolumeIcons.Explore,
                        label = stringResource(R.string.explore),
                        count = null,
                        selected = state.destination == NavDestination.Explore,
                        palette = palette,
                        enabled = state.canEnterExplore,
                        onClick = { onSelectDestination(NavDestination.Explore) },
                    )
                    SidebarNavItem(
                        icon = MemolumeIcons.Image,
                        label = stringResource(R.string.resources),
                        count = state.attachmentPage?.attachments?.size?.takeIf { it > 0 },
                        selected = state.destination == NavDestination.Resources,
                        palette = palette,
                        enabled = state.canEnterResources,
                        onClick = { onSelectDestination(NavDestination.Resources) },
                    )
                    SidebarNavItem(
                        icon = MemolumeIcons.Archive,
                        label = stringResource(R.string.archived),
                        count = state.archivedMemos.size.takeIf { it > 0 },
                        selected = state.destination == NavDestination.Archived,
                        palette = palette,
                        enabled = state.operation == null,
                        onClick = { onSelectDestination(NavDestination.Archived) },
                    )
                }

                if (tagTree.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = stringResource(R.string.tags_section),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.inkMuted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                        )
                        for (node in tagTree) {
                            val isSelected = (state.destination as? NavDestination.Tag)?.tag == node.fullPath
                            val expanded = expandedGroups[node.fullPath] ?: false
                            TagTreeRow(
                                label = "# ${node.label}",
                                count = node.count,
                                selected = isSelected,
                                hasChildren = node.children.isNotEmpty(),
                                expanded = expanded,
                                palette = palette,
                                onToggleExpand = { expandedGroups[node.fullPath] = !expanded },
                                onClick = { onSelectDestination(NavDestination.Tag(node.fullPath)) },
                            )
                            if (expanded && node.children.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .padding(start = 18.dp)
                                        .drawBehind {
                                            drawLine(
                                                color = palette.cardSoft,
                                                start = Offset(0f, 4.dp.toPx()),
                                                end = Offset(0f, size.height - 4.dp.toPx()),
                                                strokeWidth = 1.5.dp.toPx(),
                                            )
                                        }
                                        .padding(start = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    for (child in node.children) {
                                        val childSelected = (state.destination as? NavDestination.Tag)?.tag == child.fullPath
                                        TagTreeRow(
                                            label = child.label,
                                            count = child.count,
                                            selected = childSelected,
                                            hasChildren = false,
                                            expanded = false,
                                            palette = palette,
                                            onToggleExpand = {},
                                            onClick = { onSelectDestination(NavDestination.Tag(child.fullPath)) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = palette.cardBorder)
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val settingsDesc = stringResource(R.string.settings)
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.cardSoft)
                        .border(1.dp, palette.cardBorder, CircleShape)
                        .clickable(onClick = onOpenSettings)
                        .semantics {
                            contentDescription = settingsDesc
                            role = Role.Button
                        }
                        .testTag(SIDEBAR_SETTINGS_TAG),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MemolumeIcons.Settings,
                        contentDescription = null,
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.cardSoft)
                        .clickable(onClick = onCycleTheme)
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = MemolumeIcons.Moon,
                        contentDescription = null,
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(
                            when (state.themePreference) {
                                ThemePreference.SYSTEM -> R.string.theme_system
                                ThemePreference.LIGHT -> R.string.theme_light
                                ThemePreference.DARK -> R.string.theme_dark
                            },
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.ink,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AccountAvatarBadge(
    label: String,
    avatarUrl: String?,
    palette: MemolumePalette,
    onLoadAvatar: suspend (String) -> Bitmap?,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    server: String? = null,
    accountName: String? = null,
) {
    val avatarBitmap by produceState<Bitmap?>(null, server, accountName, avatarUrl) {
        value = null
        value = avatarUrl?.takeIf(String::isNotBlank)?.let { onLoadAvatar(it) }
    }
    val initial = remember(label) {
        label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "M"
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(palette.accent, palette.accentSecondary)))
            .border(1.5.dp, palette.cardBorder, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = avatarBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        } else {
            Text(
                text = initial,
                color = Color.White,
                fontSize = if (size >= 44.dp) 18.sp else 14.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun SidebarAccountAvatar(
    label: String,
    server: String?,
    accountName: String?,
    avatarUrl: String?,
    palette: MemolumePalette,
    onLoadAvatar: suspend (String) -> Bitmap?,
    onClick: () -> Unit,
) {
    val description = stringResource(R.string.account_avatar, label)

    AccountAvatarBadge(
        label = label,
        avatarUrl = avatarUrl,
        palette = palette,
        onLoadAvatar = onLoadAvatar,
        size = 36.dp,
        server = server,
        accountName = accountName,
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Button
            }
            .testTag(SIDEBAR_AVATAR_TAG),
    )
}

@Composable
private fun CalendarHeatmapCard(
    memos: List<Memo>,
    selectedDate: LocalDate?,
    hasMorePages: Boolean,
    isLoadingMore: Boolean,
    onSelectDate: (LocalDate) -> Unit,
    onLoadMore: () -> Unit,
    palette: MemolumePalette,
) {
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    var visibleMonth by remember {
        mutableStateOf(selectedDate?.let { YearMonth.from(it) } ?: YearMonth.from(today))
    }
    LaunchedEffect(selectedDate) {
        if (selectedDate != null) {
            visibleMonth = YearMonth.from(selectedDate)
        }
    }

    val countsByDate = remember(memos) {
        memos.mapNotNull { it.createdAt?.atZone(zone)?.toLocalDate() }
            .groupingBy { it }
            .eachCount()
    }

    val monthTotal = remember(countsByDate, visibleMonth) {
        countsByDate.entries
            .filter { YearMonth.from(it.key) == visibleMonth }
            .sumOf { it.value }
    }

    val locale = Locale.getDefault()
    val monthTitle = remember(visibleMonth, locale) {
        val pattern = if (locale.language == "zh") "yyyy年 M月" else "MMM yyyy"
        visibleMonth.atDay(1).format(DateTimeFormatter.ofPattern(pattern, locale))
    }
    val weekdayLabels = remember(locale) {
        DayOfWeek.entries.map { it.getDisplayName(TextStyle.NARROW, locale) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.cardSoft)
            .padding(horizontal = 11.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = monthTitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.ink,
                )
                if (visibleMonth != YearMonth.from(today) || selectedDate != null) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.accentSoft)
                            .clickable {
                                visibleMonth = YearMonth.from(today)
                                onSelectDate(today)
                            }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.today),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accentText,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(
                    onClick = { visibleMonth = visibleMonth.minusMonths(1) },
                    modifier = Modifier.size(26.dp),
                ) {
                    Icon(
                        imageVector = MemolumeIcons.ChevronLeft,
                        contentDescription = null,
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                IconButton(
                    onClick = { visibleMonth = visibleMonth.plusMonths(1) },
                    modifier = Modifier.size(26.dp),
                ) {
                    Icon(
                        imageVector = MemolumeIcons.ChevronRight,
                        contentDescription = null,
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        // Weekday row
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            weekdayLabels.forEach { label ->
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.inkMuted,
                )
            }
        }

        // Calendar grid
        val leadingEmpty = visibleMonth.atDay(1).dayOfWeek.value - 1 // Monday = 0 .. Sunday = 6
        val daysInMonth = visibleMonth.lengthOfMonth()
        val totalCells = ((leadingEmpty + daysInMonth + 6) / 7) * 7

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (rowStart in 0 until totalCells step 7) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (col in 0 until 7) {
                        val cellIndex = rowStart + col
                        val dayNumber = cellIndex - leadingEmpty + 1
                        if (dayNumber !in 1..daysInMonth) {
                            Spacer(Modifier.weight(1f).aspectRatio(1f))
                        } else {
                            val date = visibleMonth.atDay(dayNumber)
                            val count = countsByDate[date] ?: 0
                            val isToday = date == today
                            val isSelected = date == selectedDate
                            val bgColor = when {
                                count <= 0 -> Color.Transparent
                                count == 1 -> palette.heat1
                                count <= 3 -> palette.heat2
                                count == 4 -> palette.heat3
                                else -> palette.heat4
                            }
                            val textColor = when {
                                count >= 4 -> Color.White
                                count > 0 -> palette.ink
                                else -> palette.inkSecondary
                            }
                            val borderColor = when {
                                isSelected -> palette.ink
                                isToday -> palette.accent
                                else -> Color.Transparent
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(bgColor)
                                    .then(
                                        if (borderColor != Color.Transparent) {
                                            Modifier.border(
                                                width = if (isSelected) 2.dp else 1.5.dp,
                                                color = borderColor,
                                                shape = RoundedCornerShape(9.dp),
                                            )
                                        } else Modifier,
                                    )
                                    .clickable { onSelectDate(date) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = dayNumber.toString(),
                                    fontSize = 11.5.sp,
                                    fontWeight = if (count > 0 || isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = textColor,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Compact legend + scope indicator
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (hasMorePages) {
                        stringResource(R.string.month_memos_loaded_count, monthTotal)
                    } else {
                        stringResource(R.string.month_memos_count, monthTotal)
                    },
                    fontSize = 11.sp,
                    color = palette.inkMuted,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(stringResource(R.string.less), fontSize = 10.5.sp, color = palette.inkMuted)
                    listOf(palette.card, palette.heat1, palette.heat2, palette.heat3, palette.heat4).forEach { swatch ->
                        Box(
                            Modifier
                                .size(9.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(swatch),
                        )
                    }
                    Text(stringResource(R.string.more), fontSize = 10.5.sp, color = palette.inkMuted)
                }
            }
            if (hasMorePages) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.card)
                        .clickable(enabled = !isLoadingMore, onClick = onLoadMore)
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = stringResource(if (isLoadingMore) R.string.loading_more else R.string.load_more),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.accentText,
                    )
                }
            }
        }
    }
}

@Composable
private fun SidebarNavItem(
    icon: ImageVector,
    label: String,
    count: Int?,
    selected: Boolean,
    palette: MemolumePalette,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) palette.accentSoft else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) palette.accentText else palette.inkSecondary,
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (selected) palette.accentText else palette.ink,
            )
        }
        if (count != null) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) palette.accentText else palette.inkMuted,
            )
        }
    }
}

@Composable
private fun TagTreeRow(
    label: String,
    count: Int,
    selected: Boolean,
    hasChildren: Boolean,
    expanded: Boolean,
    palette: MemolumePalette,
    onToggleExpand: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) palette.accentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (selected) palette.accentText else palette.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) palette.accentText else palette.inkMuted,
            )
            if (hasChildren) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onToggleExpand),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (expanded) MemolumeIcons.ChevronDown else MemolumeIcons.ChevronRight,
                        contentDescription = null,
                        tint = palette.inkMuted,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

private fun buildTagTree(memos: List<Memo>): List<TagNode> {
    val counts = mutableMapOf<String, Int>()
    for (memo in memos) {
        for (rawTag in memo.tags) {
            val tag = rawTag.trim('/')
            if (tag.isNotBlank()) {
                counts[tag] = (counts[tag] ?: 0) + 1
            }
        }
    }
    if (counts.isEmpty()) return emptyList()

    val topMap = linkedMapOf<String, MutableList<TagNode>>()
    val topCounts = mutableMapOf<String, Int>()
    for ((tag, count) in counts.entries.sortedByDescending { it.value }) {
        val root = tag.substringBefore('/')
        topCounts[root] = (topCounts[root] ?: 0) + count
        val children = topMap.getOrPut(root) { mutableListOf() }
        if ('/' in tag) {
            children += TagNode(
                fullPath = tag,
                label = tag.substringAfter('/'),
                count = count,
                children = emptyList(),
            )
        }
    }
    return topMap.entries.map { (root, children) ->
        TagNode(
            fullPath = root,
            label = root,
            count = topCounts[root] ?: 0,
            children = children.sortedByDescending { it.count },
        )
    }.sortedByDescending { it.count }
}
