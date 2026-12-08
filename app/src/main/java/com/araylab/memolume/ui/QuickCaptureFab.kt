package com.araylab.memolume.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.araylab.memolume.R
import com.araylab.memolume.data.QuickCreateAction
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val QUICK_CAPTURE_FAB_TAG = "quick_capture_fab"
internal const val QUICK_CAPTURE_MENU_TAG = "quick_capture_radial_menu"
internal const val QUICK_CAPTURE_STATUS_PILL_TAG = "quick_capture_status_pill"

internal data class RadialActionLayout(
    val action: QuickCreateAction,
    val dxDp: Float,
    val dyDp: Float,
)

@get:StringRes
internal val QuickCreateAction.shortLabelRes: Int
    get() = when (this) {
        QuickCreateAction.AUDIO -> R.string.quick_action_audio
        QuickCreateAction.IMAGE -> R.string.quick_action_image
        QuickCreateAction.ATTACHMENT -> R.string.quick_action_attachment
        QuickCreateAction.LINK -> R.string.quick_action_link
        QuickCreateAction.MARKUP -> R.string.quick_action_markup
        QuickCreateAction.LOCATION -> R.string.quick_action_location
    }

internal val QuickCreateAction.icon: ImageVector
    get() = when (this) {
        QuickCreateAction.AUDIO -> MemolumeIcons.Mic
        QuickCreateAction.IMAGE -> MemolumeIcons.Image
        QuickCreateAction.ATTACHMENT -> MemolumeIcons.Attachment
        QuickCreateAction.LINK -> MemolumeIcons.Link
        QuickCreateAction.MARKUP -> MemolumeIcons.Draw
        QuickCreateAction.LOCATION -> MemolumeIcons.Location
    }

/**
 * Computes spacious, non-overlapping upper-left quadrant offsets (in dp, relative to the FAB
 * center) for 1..6 pure circular quick-create satellites.
 */
internal fun computeRadialActionLayouts(actions: List<QuickCreateAction>): List<RadialActionLayout> {
    if (actions.isEmpty()) return emptyList()
    fun at(action: QuickCreateAction, angleDeg: Float, radiusDp: Float): RadialActionLayout {
        val rad = angleDeg * (PI / 180.0)
        return RadialActionLayout(
            action = action,
            dxDp = (cos(rad) * radiusDp).toFloat(),
            dyDp = (sin(rad) * radiusDp).toFloat(),
        )
    }
    return when (actions.size) {
        1 -> listOf(at(actions[0], 225f, 104f))
        2 -> listOf(
            at(actions[0], 200f, 108f),
            at(actions[1], 250f, 108f),
        )
        3 -> listOf(
            at(actions[0], 186f, 114f),
            at(actions[1], 227f, 114f),
            at(actions[2], 268f, 114f),
        )
        4 -> listOf(
            at(actions[0], 182f, 140f),
            at(actions[1], 211f, 140f),
            at(actions[2], 240f, 140f),
            at(actions[3], 269f, 140f),
        )
        5 -> listOf(
            // Inner arc (2)
            at(actions[0], 200f, 96f),
            at(actions[1], 250f, 96f),
            // Outer arc (3)
            at(actions[2], 184f, 166f),
            at(actions[3], 226f, 166f),
            at(actions[4], 268f, 166f),
        )
        else -> {
            val capped = actions.take(6)
            listOf(
                // Inner arc (3)
                at(capped[0], 186f, 98f),
                at(capped[1], 227f, 98f),
                at(capped[2], 268f, 98f),
                // Outer arc (3)
                at(capped[3], 184f, 168f),
                at(capped[4], 226f, 168f),
                at(capped[5], 268f, 168f),
            )
        }
    }
}

private fun radialGuideRadiiDp(actionCount: Int): List<Float> = when (actionCount) {
    0 -> emptyList()
    1 -> listOf(104f)
    2 -> listOf(108f)
    3 -> listOf(114f)
    4 -> listOf(140f)
    5 -> listOf(96f, 166f)
    else -> listOf(98f, 168f)
}

internal fun findHoveredRadialAction(
    dragOffsetPx: Offset,
    layoutsPx: List<Pair<QuickCreateAction, Offset>>,
    cancelRadiusPx: Float,
    hitRadiusPx: Float,
): QuickCreateAction? {
    if (layoutsPx.isEmpty()) return null
    val distFromCenter = dragOffsetPx.getDistance()
    if (distFromCenter < cancelRadiusPx) return null

    val nearest = layoutsPx.minByOrNull { (_, pos) -> (dragOffsetPx - pos).getDistance() } ?: return null
    val nearestDist = (dragOffsetPx - nearest.second).getDistance()
    if (nearestDist <= hitRadiusPx) return nearest.first

    // Forgiving outer-flick match for single-arc layouts (<= 4 items) when sliding past the arc.
    if (layoutsPx.size <= 4 && dragOffsetPx.x <= hitRadiusPx * 0.4f && dragOffsetPx.y <= hitRadiusPx * 0.4f) {
        if (nearestDist <= hitRadiusPx * 1.45f) return nearest.first
    }
    return null
}

@Composable
internal fun QuickCaptureFabOverlay(
    actions: List<QuickCreateAction>,
    hasDraft: Boolean,
    enabled: Boolean,
    palette: MemolumePalette,
    onOpenEditor: () -> Unit,
    onSelectQuickAction: (QuickCreateAction) -> Unit,
    modifier: Modifier = Modifier,
    onMenuOpenChange: (Boolean) -> Unit = {},
    initialMenuOpen: Boolean = false,
    initialHoveredAction: QuickCreateAction? = null,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val onAccent = MaterialTheme.colorScheme.onPrimary

    var menuOpen by remember { mutableStateOf(initialMenuOpen) }
    var hoveredAction by remember { mutableStateOf(initialHoveredAction) }
    var lastHoveredOffset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(menuOpen) {
        onMenuOpenChange(menuOpen)
    }
    DisposableEffect(Unit) {
        onDispose { onMenuOpenChange(false) }
    }

    val layouts = remember(actions) { computeRadialActionLayouts(actions) }
    val guideRadiiDp = remember(layouts.size) { radialGuideRadiiDp(layouts.size) }
    val layoutsPx = remember(layouts, density) {
        with(density) {
            layouts.map { it.action to Offset(it.dxDp.dp.toPx(), it.dyDp.dp.toPx()) }
        }
    }
    val cancelRadiusPx = with(density) { 34.dp.toPx() }
    val hitRadiusPx = with(density) { 42.dp.toPx() }

    val activeTargetOffset = remember(hoveredAction, layoutsPx) {
        layoutsPx.firstOrNull { it.first == hoveredAction }?.second
    }
    LaunchedEffect(activeTargetOffset) {
        if (activeTargetOffset != null) {
            lastHoveredOffset = activeTargetOffset
        }
    }
    val beamTarget = activeTargetOffset ?: lastHoveredOffset

    val currentEnabled by rememberUpdatedState(enabled)
    val currentActions by rememberUpdatedState(actions)
    val currentLayoutsPx by rememberUpdatedState(layoutsPx)
    val currentOnOpenEditor by rememberUpdatedState(onOpenEditor)
    val currentOnSelectQuickAction by rememberUpdatedState(onSelectQuickAction)

    val progress by animateFloatAsState(
        targetValue = if (menuOpen) 1f else 0f,
        animationSpec = if (menuOpen) {
            spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMedium)
        } else {
            tween(durationMillis = 150)
        },
        label = "fabRadialProgress",
    )
    val fabRotation by animateFloatAsState(
        targetValue = if (menuOpen) 45f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "fabRotation",
    )
    val fabScale by animateFloatAsState(
        targetValue = when {
            menuOpen && hoveredAction != null -> 0.90f
            menuOpen -> 0.96f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "fabScale",
    )

    val beamAlpha by animateFloatAsState(
        targetValue = if (menuOpen && hoveredAction != null) 1f else 0f,
        animationSpec = tween(durationMillis = 140),
        label = "radialBeamAlpha",
    )
    val beamX by animateFloatAsState(
        targetValue = beamTarget.x,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "radialBeamX",
    )
    val beamY by animateFloatAsState(
        targetValue = beamTarget.y,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "radialBeamY",
    )

    val pillBackground by animateColorAsState(
        targetValue = when {
            hoveredAction != null -> palette.accent
            palette.isDark -> Color(0xFF1D2233)
            else -> palette.card
        },
        animationSpec = tween(durationMillis = 160),
        label = "statusPillBg",
    )
    val pillBorder by animateColorAsState(
        targetValue = when {
            hoveredAction != null -> Color.White.copy(alpha = if (palette.isDark) 0.22f else 0.28f)
            palette.isDark -> Color.White.copy(alpha = 0.12f)
            else -> palette.cardBorder
        },
        animationSpec = tween(durationMillis = 160),
        label = "statusPillBorder",
    )

    val fabDescription = stringResource(if (hasDraft) R.string.resume_draft else R.string.write_memo)
    val openMenuLabel = stringResource(R.string.quick_actions_open_menu)
    val closeMenuLabel = stringResource(R.string.quick_actions_close_menu)
    val quickActionLabels = actions.map { action -> action to stringResource(action.shortLabelRes) }
    val currentMenuOpen by rememberUpdatedState(menuOpen)
    val clampedProgress = progress.coerceIn(0f, 1f)
    val isOverlayVisible = menuOpen || progress > 0.01f

    BackHandler(enabled = menuOpen) {
        menuOpen = false
        hoveredAction = null
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (isOverlayVisible) {
            // Soft frosted veil that cleanly recedes background memo text in both themes
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (palette.isDark) {
                            Color(0xFF07090F).copy(alpha = 0.72f * clampedProgress)
                        } else {
                            Color(0xFFEEF2F9).copy(alpha = 0.64f * clampedProgress)
                        },
                    )
                    .then(
                        if (menuOpen) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClickLabel = closeMenuLabel,
                            ) {
                                menuOpen = false
                                hoveredAction = null
                            }
                        } else {
                            Modifier
                        },
                    ),
            )

            // Radial stage + pure circular satellite buttons orbiting the exact FAB center
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = 20.dp)
                    .size(56.dp)
                    .testTag(QUICK_CAPTURE_MENU_TAG),
                contentAlignment = Alignment.Center,
            ) {
                // Unbounded canvas centered precisely on the FAB: radial corner stage, orbital guide arcs,
                // magnetic tether beam, and soft active halo
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stageRadius = 330.dp.toPx()
                    if (palette.isDark) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to palette.accent.copy(alpha = 0.16f * clampedProgress),
                                0.55f to palette.accent.copy(alpha = 0.05f * clampedProgress),
                                1f to Color.Transparent,
                                center = center,
                                radius = stageRadius,
                            ),
                            radius = stageRadius,
                            center = center,
                        )
                    } else {
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to palette.card.copy(alpha = 0.72f * clampedProgress),
                                0.52f to palette.canvas.copy(alpha = 0.40f * clampedProgress),
                                1f to Color.Transparent,
                                center = center,
                                radius = stageRadius,
                            ),
                            radius = stageRadius,
                            center = center,
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to palette.accent.copy(alpha = 0.06f * clampedProgress),
                                0.65f to Color.Transparent,
                                center = center,
                                radius = 230.dp.toPx(),
                            ),
                            radius = 230.dp.toPx(),
                            center = center,
                        )
                    }

                    // Delicate orbital guide hairline(s)
                    val guideAlpha = if (guideRadiiDp.size > 1) {
                        if (palette.isDark) 0.13f else 0.10f
                    } else {
                        if (palette.isDark) 0.18f else 0.14f
                    }
                    val arcStroke = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
                    for (radiusDp in guideRadiiDp) {
                        val r = (radiusDp.dp.toPx() * progress).coerceAtLeast(1f)
                        drawArc(
                            color = palette.accent.copy(alpha = guideAlpha * clampedProgress),
                            startAngle = 178f,
                            sweepAngle = 94f,
                            useCenter = false,
                            topLeft = Offset(center.x - r, center.y - r),
                            size = Size(r * 2f, r * 2f),
                            style = arcStroke,
                        )
                    }

                    // Magnetic focus tether + luminous halo behind hovered satellite
                    val effectiveBeamAlpha = beamAlpha * clampedProgress
                    if (effectiveBeamAlpha > 0.01f) {
                        val dist = hypot(beamX.toDouble(), beamY.toDouble()).toFloat()
                        if (dist > 1f) {
                            val target = Offset(
                                x = center.x + beamX * progress,
                                y = center.y + beamY * progress,
                            )
                            val ux = beamX / dist
                            val uy = beamY / dist
                            val startInset = 32.dp.toPx()
                            val endInset = 32.dp.toPx()
                            if (dist * progress > startInset + endInset) {
                                val lineStart = Offset(center.x + ux * startInset, center.y + uy * startInset)
                                val lineEnd = Offset(target.x - ux * endInset, target.y - uy * endInset)
                                drawLine(
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            palette.accent.copy(alpha = 0.14f * effectiveBeamAlpha),
                                            palette.accent.copy(alpha = 0.52f * effectiveBeamAlpha),
                                        ),
                                        start = lineStart,
                                        end = lineEnd,
                                    ),
                                    start = lineStart,
                                    end = lineEnd,
                                    strokeWidth = 2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                            }

                            val haloRadius = 46.dp.toPx()
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0f to palette.accent.copy(
                                        alpha = (if (palette.isDark) 0.34f else 0.24f) * effectiveBeamAlpha,
                                    ),
                                    0.6f to palette.accent.copy(
                                        alpha = (if (palette.isDark) 0.12f else 0.08f) * effectiveBeamAlpha,
                                    ),
                                    1f to Color.Transparent,
                                    center = target,
                                    radius = haloRadius,
                                ),
                                radius = haloRadius,
                                center = target,
                            )
                        }
                    }
                }

                val anyHovered = hoveredAction != null
                layouts.forEachIndexed { index, layout ->
                    val isHovered = hoveredAction == layout.action
                    val itemScale by animateFloatAsState(
                        targetValue = when {
                            isHovered -> 1.18f
                            anyHovered -> 0.92f
                            else -> 1f
                        },
                        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium),
                        label = "radialItemScale_${layout.action.name}",
                    )
                    val focusAlpha by animateFloatAsState(
                        targetValue = if (anyHovered && !isHovered) 0.80f else 1f,
                        animationSpec = tween(durationMillis = 130),
                        label = "radialItemAlpha_${layout.action.name}",
                    )
                    val staggerStart = if (menuOpen && layouts.size > 1) index * 0.045f else 0f
                    val itemProgress = if (staggerStart > 0f) {
                        ((progress - staggerStart) / (1f - staggerStart)).coerceAtLeast(0f)
                    } else {
                        progress.coerceAtLeast(0f)
                    }
                    val itemVisibleAlpha = itemProgress.coerceIn(0f, 1f) * focusAlpha
                    val dxPx = with(density) { layout.dxDp.dp.toPx() }
                    val dyPx = with(density) { layout.dyDp.dp.toPx() }
                    val label = stringResource(layout.action.shortLabelRes)

                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    x = (dxPx * itemProgress).roundToInt(),
                                    y = (dyPx * itemProgress).roundToInt(),
                                )
                            }
                            .size(52.dp)
                            .scale((0.52f + 0.48f * itemProgress.coerceAtMost(1.06f)) * itemScale)
                            .alpha(itemVisibleAlpha)
                            .shadow(
                                elevation = if (isHovered) 14.dp else if (palette.isDark) 8.dp else 10.dp,
                                shape = CircleShape,
                                ambientColor = when {
                                    isHovered -> palette.accent.copy(alpha = 0.45f)
                                    palette.isDark -> Color(0x55000000)
                                    else -> Color(0x283B5BDB)
                                },
                                spotColor = when {
                                    isHovered -> palette.accent.copy(alpha = 0.42f)
                                    palette.isDark -> Color(0x66000000)
                                    else -> Color(0x241E293B)
                                },
                            )
                            .clip(CircleShape)
                            .clickable(
                                enabled = enabled && menuOpen,
                                role = Role.Button,
                                onClickLabel = label,
                            ) {
                                menuOpen = false
                                hoveredAction = null
                                currentOnSelectQuickAction(layout.action)
                            }
                            .background(
                                if (isHovered) {
                                    Brush.linearGradient(listOf(palette.accent, palette.accentSecondary))
                                } else {
                                    SolidColor(if (palette.isDark) Color(0xFF1D2233) else palette.card)
                                },
                            )
                            .border(
                                width = if (isHovered) 1.5.dp else 1.dp,
                                color = when {
                                    isHovered -> Color.White.copy(alpha = if (palette.isDark) 0.28f else 0.36f)
                                    palette.isDark -> Color.White.copy(alpha = 0.13f)
                                    else -> palette.accent.copy(alpha = 0.12f)
                                },
                                shape = CircleShape,
                            )
                            .semantics { contentDescription = label }
                            .testTag("quick_action_${layout.action.name}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = layout.action.icon,
                            contentDescription = null,
                            tint = if (isHovered) onAccent else palette.ink,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            // Unified dynamic status pill rendered cleanly above the radial stage and arc
            val pillBottom = when {
                layouts.size > 4 -> 272.dp
                layouts.size == 4 -> 244.dp
                else -> 216.dp
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = pillBottom)
                    .offset {
                        IntOffset(
                            x = 0,
                            y = ((1f - clampedProgress) * 10.dp.toPx()).roundToInt(),
                        )
                    }
                    .alpha(clampedProgress)
                    .shadow(
                        elevation = if (hoveredAction != null) 12.dp else 8.dp,
                        shape = CircleShape,
                        ambientColor = if (hoveredAction != null) {
                            palette.accent.copy(alpha = 0.38f)
                        } else {
                            Color(0x2418274B)
                        },
                        spotColor = if (hoveredAction != null) {
                            palette.accent.copy(alpha = 0.34f)
                        } else {
                            Color(0x2018274B)
                        },
                    )
                    .clip(CircleShape)
                    .background(pillBackground)
                    .border(1.dp, pillBorder, CircleShape)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag(QUICK_CAPTURE_STATUS_PILL_TAG),
            ) {
                AnimatedContent(
                    targetState = hoveredAction,
                    transitionSpec = {
                        (fadeIn(tween(130)) + scaleIn(initialScale = 0.94f, animationSpec = tween(130)))
                            .togetherWith(fadeOut(tween(90)))
                    },
                    label = "statusPillContent",
                ) { active ->
                    if (active != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Icon(
                                imageVector = active.icon,
                                contentDescription = null,
                                tint = onAccent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(active.shortLabelRes),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.1.sp,
                                ),
                                color = onAccent,
                                maxLines = 1,
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.quick_actions_drag_hint),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = palette.inkSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Primary circular floating "+" button pinned cleanly to bottom-right
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 20.dp, bottom = 20.dp)
                .size(56.dp)
                .testTag(QUICK_CAPTURE_FAB_TAG)
                .semantics {
                    contentDescription = if (menuOpen) closeMenuLabel else fabDescription
                    role = Role.Button
                    onClick(label = if (menuOpen) closeMenuLabel else fabDescription) {
                        if (!currentEnabled) {
                            false
                        } else if (menuOpen) {
                            menuOpen = false
                            hoveredAction = null
                            true
                        } else {
                            currentOnOpenEditor()
                            true
                        }
                    }
                    if (quickActionLabels.isNotEmpty()) {
                        val toggleLabel = if (menuOpen) closeMenuLabel else openMenuLabel
                        onLongClick(label = toggleLabel) {
                            if (!currentEnabled) {
                                false
                            } else {
                                menuOpen = !menuOpen
                                if (!menuOpen) hoveredAction = null
                                true
                            }
                        }
                        customActions = buildList {
                            add(
                                CustomAccessibilityAction(toggleLabel) {
                                    if (!currentEnabled) {
                                        false
                                    } else {
                                        menuOpen = !menuOpen
                                        if (!menuOpen) hoveredAction = null
                                        true
                                    }
                                },
                            )
                            for ((action, label) in quickActionLabels) {
                                add(
                                    CustomAccessibilityAction(label) {
                                        if (!currentEnabled) {
                                            false
                                        } else {
                                            menuOpen = false
                                            hoveredAction = null
                                            currentOnSelectQuickAction(action)
                                            true
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (!currentEnabled) return@awaitEachGesture
                        val wasOpenAtDown = currentMenuOpen
                        val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                        val touchSlop = viewConfiguration.touchSlop
                        var cancelled = false
                        var upSeen = false
                        var initialDragPosition: Offset? = null

                        withTimeoutOrNull(longPressTimeout) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                                val elapsed = change.uptimeMillis - down.uptimeMillis
                                if (!change.pressed) {
                                    if (elapsed < longPressTimeout) {
                                        upSeen = true
                                    } else {
                                        cancelled = true
                                    }
                                    change.consume()
                                    return@withTimeoutOrNull Unit
                                }
                                if (elapsed >= longPressTimeout) {
                                    initialDragPosition = change.position
                                    change.consume()
                                    return@withTimeoutOrNull Unit
                                }
                                if ((change.position - down.position).getDistance() > touchSlop) {
                                    cancelled = true
                                    return@withTimeoutOrNull Unit
                                }
                            }
                        }

                        if (upSeen) {
                            if (wasOpenAtDown) {
                                menuOpen = false
                                hoveredAction = null
                            } else {
                                currentOnOpenEditor()
                            }
                            return@awaitEachGesture
                        }
                        if (cancelled) return@awaitEachGesture

                        if (currentActions.isEmpty()) {
                            currentOnOpenEditor()
                            return@awaitEachGesture
                        }

                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                        val fabCenter = Offset(size.width / 2f, size.height / 2f)
                        var lastHovered: QuickCreateAction? = initialDragPosition?.let { pos ->
                            findHoveredRadialAction(
                                dragOffsetPx = pos - fabCenter,
                                layoutsPx = currentLayoutsPx,
                                cancelRadiusPx = cancelRadiusPx,
                                hitRadiusPx = hitRadiusPx,
                            )
                        }
                        hoveredAction = lastHovered
                        if (lastHovered != null) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val rel = change.position - fabCenter
                                val nextHovered = findHoveredRadialAction(
                                    dragOffsetPx = rel,
                                    layoutsPx = currentLayoutsPx,
                                    cancelRadiusPx = cancelRadiusPx,
                                    hitRadiusPx = hitRadiusPx,
                                )
                                if (nextHovered != lastHovered) {
                                    lastHovered = nextHovered
                                    hoveredAction = nextHovered
                                    if (nextHovered != null) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                                change.consume()
                                if (!change.pressed) {
                                    val chosen = lastHovered
                                    menuOpen = false
                                    hoveredAction = null
                                    if (chosen != null) {
                                        currentOnSelectQuickAction(chosen)
                                    }
                                    break
                                }
                            }
                        } finally {
                            menuOpen = false
                            hoveredAction = null
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val openCancelFill = if (palette.isDark) Color(0xFF23293D) else palette.card
            val openCancelBorder = if (palette.isDark) Color.White.copy(alpha = 0.14f) else palette.cardBorder
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .scale(fabScale)
                    .shadow(
                        elevation = when {
                            menuOpen -> 8.dp
                            palette.isDark -> 10.dp
                            else -> 14.dp
                        },
                        shape = CircleShape,
                        ambientColor = if (menuOpen) Color(0x2418274B) else Color(0x383B5BDB),
                    )
                    .clip(CircleShape)
                    .background(
                        when {
                            !enabled -> SolidColor(palette.cardSoft)
                            menuOpen -> SolidColor(openCancelFill)
                            else -> Brush.linearGradient(listOf(palette.accent, palette.accentSecondary))
                        },
                    )
                    .border(
                        width = if (menuOpen) 1.dp else 0.dp,
                        color = if (menuOpen) openCancelBorder else Color.Transparent,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MemolumeIcons.Plus,
                    contentDescription = null,
                    tint = when {
                        !enabled -> palette.inkMuted
                        menuOpen -> palette.inkSecondary
                        else -> Color.White
                    },
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer { rotationZ = fabRotation },
                )
            }

            // Subtle draft indicator badge when an unsaved draft can be resumed
            if (hasDraft && !menuOpen) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 2.dp)
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(palette.canvas)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF59F00))
                        .testTag("fab_draft_badge"),
                )
            }
        }
    }
}
