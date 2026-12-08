package com.araylab.memolume.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text as MdText
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.IncludeSourceSpans
import org.commonmark.parser.Parser

private val commonmarkParser: Parser = Parser.builder()
    .includeSourceSpans(IncludeSourceSpans.BLOCKS)
    .build()
private val inlineTagRegex = Regex("""(^|\s)(#[^\s#`\[\](){}.,!?;:'"<>]+)""")
private val checklistLineRegex = Regex("""^(\s*[-*]\s+)\[([ xX])]\s*(.*)$""")
private val headingLineRegex = Regex("""^(#{1,3})\s+(.*)$""")
private val blockquoteLineRegex = Regex("""^(>\s?)(.*)$""")
private val fencedFenceRegex = Regex("""^\s*```.*$""")

private val inlinePatterns = listOf(
    InlineKind.CODE to Regex("""`([^`\n]+)`"""),
    InlineKind.BOLD to Regex("""\*\*([^*\n]+)\*\*"""),
    InlineKind.STRIKE to Regex("""~~([^~\n]+)~~"""),
    InlineKind.ITALIC to Regex("""(?<!\*)\*([^*\n]+)\*(?!\*)"""),
)

private enum class InlineKind(val delimLength: Int) {
    CODE(1),
    BOLD(2),
    STRIKE(2),
    ITALIC(1),
}

private data class InlineToken(val kind: InlineKind, val start: Int, val end: Int) {
    val delimLength: Int get() = kind.delimLength
}

private fun findInlineTokens(slice: String): List<InlineToken> {
    val candidates = mutableListOf<InlineToken>()
    for ((kind, regex) in inlinePatterns) {
        for (match in regex.findAll(slice)) {
            candidates += InlineToken(kind, match.range.first, match.range.last + 1)
        }
    }
    candidates.sortWith(compareBy<InlineToken> { it.start }.thenByDescending { it.end - it.start })
    val accepted = mutableListOf<InlineToken>()
    var occupiedEnd = 0
    for (candidate in candidates) {
        if (candidate.start >= occupiedEnd) {
            accepted += candidate
            occupiedEnd = candidate.end
        }
    }
    return accepted
}

@Immutable
internal class LiveMarkdownTransformation(
    private val cursorOffset: Int,
    private val palette: MemolumePalette,
    private val livePreview: Boolean,
    private val focusMode: Boolean,
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) return TransformedText(text, OffsetMapping.Identity)

        val (focusStart, focusEnd) = if (focusMode) activeParagraphBounds(raw, cursorOffset) else 0 to raw.length
        val lines = splitLines(raw)
        val out = StringBuilder(raw.length)
        val origToTrans = IntArray(raw.length + 1)
        val transToOrigList = ArrayList<Int>(raw.length + 1)

        fun emitVerbatim(origIndex: Int, ch: Char) {
            origToTrans[origIndex] = out.length
            transToOrigList.add(origIndex)
            out.append(ch)
        }

        fun skipRange(start: Int, end: Int) {
            for (i in start until end) {
                origToTrans[i] = out.length
            }
        }

        fun emitReplacement(origStart: Int, origEnd: Int, replacement: String) {
            val startOut = out.length
            for (i in origStart until origEnd) {
                origToTrans[i] = startOut
            }
            for (k in replacement.indices) {
                transToOrigList.add(origStart)
                out.append(replacement[k])
            }
        }

        data class StyledSpan(val start: Int, val end: Int, val style: SpanStyle)
        val spans = mutableListOf<StyledSpan>()

        var inCodeFence = false
        for (line in lines) {
            val lineText = raw.substring(line.start, line.end)
            val isActiveLine = cursorOffset in line.start..line.end
            val dimLine = focusMode && (line.end < focusStart || line.start > focusEnd)
            val alpha = if (dimLine) 0.28f else 1f
            val mutedColor = palette.inkMuted.copy(alpha = alpha)

            if (fencedFenceRegex.matches(lineText)) {
                inCodeFence = !inCodeFence
                val tStart = out.length
                for (i in line.start until line.end) emitVerbatim(i, raw[i])
                spans += StyledSpan(
                    tStart,
                    out.length,
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp,
                        color = mutedColor,
                    ),
                )
            } else if (inCodeFence) {
                val tStart = out.length
                for (i in line.start until line.end) emitVerbatim(i, raw[i])
                spans += StyledSpan(
                    tStart,
                    out.length,
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.5.sp,
                        color = palette.ink.copy(alpha = alpha),
                    ),
                )
            } else {
                val headingMatch = headingLineRegex.matchEntire(lineText)
                val quoteMatch = if (headingMatch == null) blockquoteLineRegex.matchEntire(lineText) else null
                val checkMatch = if (headingMatch == null && quoteMatch == null) checklistLineRegex.matchEntire(lineText) else null
                val lineStartTrans = out.length

                when {
                    headingMatch != null -> {
                        val level = headingMatch.groupValues[1].length
                        val prefixLen = headingMatch.groupValues[1].length + 1
                        val prefixEnd = (line.start + prefixLen).coerceAtMost(line.end)
                        if (livePreview && !isActiveLine) {
                            skipRange(line.start, prefixEnd)
                        } else {
                            val t0 = out.length
                            for (i in line.start until prefixEnd) emitVerbatim(i, raw[i])
                            spans += StyledSpan(t0, out.length, SpanStyle(color = mutedColor, fontWeight = FontWeight.Medium))
                        }
                        emitInlineStyled(
                            raw = raw,
                            start = prefixEnd,
                            end = line.end,
                            palette = palette,
                            alpha = alpha,
                            collapseSyntax = livePreview && !isActiveLine,
                            out = out,
                            emitVerbatim = ::emitVerbatim,
                            skipRange = ::skipRange,
                            addSpan = { s, e, style -> spans += StyledSpan(s, e, style) },
                        )
                        val (size, weight) = when (level) {
                            1 -> 22.sp to FontWeight.Bold
                            2 -> 19.sp to FontWeight.SemiBold
                            else -> 17.sp to FontWeight.SemiBold
                        }
                        spans += StyledSpan(
                            lineStartTrans,
                            out.length,
                            SpanStyle(fontSize = size, fontWeight = weight, color = palette.ink.copy(alpha = alpha)),
                        )
                    }
                    quoteMatch != null -> {
                        val prefixEnd = (line.start + quoteMatch.groupValues[1].length).coerceAtMost(line.end)
                        if (livePreview && !isActiveLine) {
                            skipRange(line.start, prefixEnd)
                        } else {
                            val t0 = out.length
                            for (i in line.start until prefixEnd) emitVerbatim(i, raw[i])
                            spans += StyledSpan(t0, out.length, SpanStyle(color = palette.accent.copy(alpha = alpha)))
                        }
                        emitInlineStyled(
                            raw = raw,
                            start = prefixEnd,
                            end = line.end,
                            palette = palette,
                            alpha = alpha,
                            collapseSyntax = livePreview && !isActiveLine,
                            out = out,
                            emitVerbatim = ::emitVerbatim,
                            skipRange = ::skipRange,
                            addSpan = { s, e, style -> spans += StyledSpan(s, e, style) },
                        )
                        spans += StyledSpan(
                            lineStartTrans,
                            out.length,
                            SpanStyle(color = palette.inkSecondary.copy(alpha = alpha)),
                        )
                    }
                    checkMatch != null -> {
                        val bracketEnd = (line.start + checkMatch.groupValues[1].length + 4).coerceAtMost(line.end)
                        val checked = checkMatch.groupValues[2].equals("x", ignoreCase = true)
                        if (livePreview && !isActiveLine) {
                            val t0 = out.length
                            emitReplacement(line.start, bracketEnd, if (checked) "☑ " else "☐ ")
                            spans += StyledSpan(
                                t0,
                                out.length,
                                SpanStyle(color = if (checked) palette.accent.copy(alpha = alpha) else mutedColor),
                            )
                        } else {
                            val t0 = out.length
                            for (i in line.start until bracketEnd) emitVerbatim(i, raw[i])
                            spans += StyledSpan(
                                t0,
                                out.length,
                                SpanStyle(
                                    fontFamily = FontFamily.Monospace,
                                    color = if (checked) palette.accent.copy(alpha = alpha) else mutedColor,
                                ),
                            )
                        }
                        val checkPrefixEnd = out.length
                        emitInlineStyled(
                            raw = raw,
                            start = bracketEnd,
                            end = line.end,
                            palette = palette,
                            alpha = alpha,
                            collapseSyntax = livePreview && !isActiveLine,
                            out = out,
                            emitVerbatim = ::emitVerbatim,
                            skipRange = ::skipRange,
                            addSpan = { s, e, style -> spans += StyledSpan(s, e, style) },
                        )
                        if (checked && out.length > checkPrefixEnd) {
                            spans += StyledSpan(
                                checkPrefixEnd,
                                out.length,
                                SpanStyle(
                                    color = palette.inkMuted.copy(alpha = alpha),
                                    textDecoration = TextDecoration.LineThrough,
                                ),
                            )
                        }
                    }
                    else -> {
                        emitInlineStyled(
                            raw = raw,
                            start = line.start,
                            end = line.end,
                            palette = palette,
                            alpha = alpha,
                            collapseSyntax = livePreview && !isActiveLine,
                            out = out,
                            emitVerbatim = ::emitVerbatim,
                            skipRange = ::skipRange,
                            addSpan = { s, e, style -> spans += StyledSpan(s, e, style) },
                        )
                        if (dimLine && out.length > lineStartTrans) {
                            spans += StyledSpan(lineStartTrans, out.length, SpanStyle(color = palette.ink.copy(alpha = alpha)))
                        }
                    }
                }
            }

            if (line.hasNewline) {
                emitVerbatim(line.end, '\n')
            }
        }

        origToTrans[raw.length] = out.length
        transToOrigList.add(raw.length)
        val transToOrig = transToOrigList.toIntArray()

        val annotated = buildAnnotatedString {
            append(out.toString())
            for (span in spans) {
                if (span.start < span.end && span.start >= 0 && span.end <= out.length) {
                    addStyle(span.style, span.start, span.end)
                }
            }
        }

        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                origToTrans[offset.coerceIn(0, raw.length)]

            override fun transformedToOriginal(offset: Int): Int =
                transToOrig[offset.coerceIn(0, out.length)]
        }
        return TransformedText(annotated, mapping)
    }

    override fun equals(other: Any?): Boolean =
        other is LiveMarkdownTransformation &&
            other.cursorOffset == cursorOffset &&
            other.palette == palette &&
            other.livePreview == livePreview &&
            other.focusMode == focusMode

    override fun hashCode(): Int {
        var result = cursorOffset
        result = 31 * result + palette.hashCode()
        result = 31 * result + livePreview.hashCode()
        result = 31 * result + focusMode.hashCode()
        return result
    }
}

internal fun DrawScope.drawMarkdownLineDecorations(
    rawText: String,
    layout: TextLayoutResult?,
    offsetMapping: OffsetMapping?,
    palette: MemolumePalette,
) {
    if (layout == null || rawText.isEmpty()) return
    val lines = splitLines(rawText)
    var inCodeFence = false
    var codeStartVisualLine: Int? = null
    val visualLineCount = layout.lineCount

    fun safeVisualLineForOrigOffset(origOffset: Int): Int? {
        if (visualLineCount <= 0) return null
        val mapped = (offsetMapping?.originalToTransformed(origOffset.coerceIn(0, rawText.length)) ?: origOffset)
            .coerceIn(0, layout.layoutInput.text.length)
        return layout.getLineForOffset(mapped).coerceIn(0, visualLineCount - 1)
    }

    for (line in lines) {
        val text = rawText.substring(line.start, line.end)
        val visualLine = safeVisualLineForOrigOffset(line.start)
        if (fencedFenceRegex.matches(text)) {
            if (!inCodeFence) {
                inCodeFence = true
                codeStartVisualLine = visualLine
            } else {
                val startLine = codeStartVisualLine
                if (startLine != null && visualLine != null && visualLine >= startLine) {
                    val top = layout.getLineTop(startLine) - 4.dp.toPx()
                    val bottom = layout.getLineBottom(visualLine) + 4.dp.toPx()
                    drawRoundRect(
                        color = palette.codeSurface,
                        topLeft = Offset(-6.dp.toPx(), top),
                        size = Size(size.width + 12.dp.toPx(), (bottom - top).coerceAtLeast(16f)),
                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                    )
                }
                inCodeFence = false
                codeStartVisualLine = null
            }
        } else if (!inCodeFence && blockquoteLineRegex.matches(text) && visualLine != null) {
            val top = layout.getLineTop(visualLine)
            val bottom = layout.getLineBottom(visualLine)
            drawRoundRect(
                color = palette.accent,
                topLeft = Offset(-8.dp.toPx(), top + 2.dp.toPx()),
                size = Size(3.dp.toPx(), (bottom - top - 4.dp.toPx()).coerceAtLeast(8f)),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            )
        }
    }
}

private data class LineRange(val start: Int, val end: Int, val hasNewline: Boolean)

private fun splitLines(text: String): List<LineRange> {
    val result = mutableListOf<LineRange>()
    var start = 0
    for (i in text.indices) {
        if (text[i] == '\n') {
            result += LineRange(start, i, true)
            start = i + 1
        }
    }
    result += LineRange(start, text.length, false)
    return result
}

private fun activeParagraphBounds(text: String, cursor: Int): Pair<Int, Int> {
    val safeCursor = cursor.coerceIn(0, text.length)
    var start = safeCursor
    while (start > 0) {
        if (text[start - 1] == '\n' && (start - 1 == 0 || text[start - 2] == '\n')) break
        start--
    }
    var end = safeCursor
    while (end < text.length) {
        if (text[end] == '\n' && (end + 1 >= text.length || text[end + 1] == '\n')) break
        end++
    }
    return start to end
}

private inline fun emitInlineStyled(
    raw: String,
    start: Int,
    end: Int,
    palette: MemolumePalette,
    alpha: Float,
    collapseSyntax: Boolean,
    out: StringBuilder,
    emitVerbatim: (Int, Char) -> Unit,
    skipRange: (Int, Int) -> Unit,
    addSpan: (Int, Int, SpanStyle) -> Unit,
) {
    if (start >= end) return
    val slice = raw.substring(start, end)
    val tokens = findInlineTokens(slice)
    var cursor = 0
    val muted = palette.inkMuted.copy(alpha = alpha)

    for (tok in tokens) {
        if (tok.start > cursor) {
            emitPlainWithTags(
                raw = raw,
                origStart = start + cursor,
                origEnd = start + tok.start,
                palette = palette,
                alpha = alpha,
                out = out,
                emitVerbatim = emitVerbatim,
                addSpan = addSpan,
            )
        }
        val delimLen = tok.delimLength
        val absStart = start + tok.start
        val absEnd = start + tok.end
        val innerStart = absStart + delimLen
        val innerEnd = absEnd - delimLen

        if (collapseSyntax) {
            skipRange(absStart, innerStart)
        } else {
            val d0 = out.length
            for (i in absStart until innerStart) emitVerbatim(i, raw[i])
            addSpan(d0, out.length, SpanStyle(color = muted))
        }

        val contentTransStart = out.length
        for (i in innerStart until innerEnd) emitVerbatim(i, raw[i])
        val contentTransEnd = out.length

        val innerStyle = when (tok.kind) {
            InlineKind.BOLD -> SpanStyle(fontWeight = FontWeight.Bold, color = palette.ink.copy(alpha = alpha))
            InlineKind.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic, color = palette.ink.copy(alpha = alpha))
            InlineKind.STRIKE -> SpanStyle(
                textDecoration = TextDecoration.LineThrough,
                color = palette.inkMuted.copy(alpha = alpha),
            )
            InlineKind.CODE -> SpanStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 13.5.sp,
                color = palette.accentText.copy(alpha = alpha),
                background = palette.codeSurface.copy(alpha = alpha),
            )
        }
        addSpan(contentTransStart, contentTransEnd, innerStyle)

        if (collapseSyntax) {
            skipRange(innerEnd, absEnd)
        } else {
            val d1 = out.length
            for (i in innerEnd until absEnd) emitVerbatim(i, raw[i])
            addSpan(d1, out.length, SpanStyle(color = muted))
        }
        cursor = tok.end
    }

    if (cursor < slice.length) {
        emitPlainWithTags(
            raw = raw,
            origStart = start + cursor,
            origEnd = end,
            palette = palette,
            alpha = alpha,
            out = out,
            emitVerbatim = emitVerbatim,
            addSpan = addSpan,
        )
    }
}

private inline fun emitPlainWithTags(
    raw: String,
    origStart: Int,
    origEnd: Int,
    palette: MemolumePalette,
    alpha: Float,
    out: StringBuilder,
    emitVerbatim: (Int, Char) -> Unit,
    addSpan: (Int, Int, SpanStyle) -> Unit,
) {
    val startTrans = out.length
    for (i in origStart until origEnd) {
        emitVerbatim(i, raw[i])
    }
    val slice = raw.substring(origStart, origEnd)
    for (match in inlineTagRegex.findAll(slice)) {
        val g = match.groups[2] ?: continue
        addSpan(
            startTrans + g.range.first,
            startTrans + g.range.last + 1,
            SpanStyle(
                color = palette.accentText.copy(alpha = alpha),
                fontWeight = FontWeight.Medium,
            ),
        )
    }
}

internal const val COMPACT_PREVIEW_MAX_BLOCKS = 4
internal const val COMPACT_PREVIEW_MAX_LIST_ITEMS = 4
internal const val COMPACT_PREVIEW_MAX_CODE_LINES = 5

internal data class CompactPreviewSummary(
    val totalBlocks: Int,
    val displayedBlocks: Int,
    val hasDroppedBlocks: Boolean,
    val hasDroppedListItems: Boolean,
    val hasTruncatedCodeBlock: Boolean,
) {
    val hasStructuralTruncation: Boolean
        get() = hasDroppedBlocks || hasDroppedListItems || hasTruncatedCodeBlock
}

internal fun analyzeCompactPreview(content: String): CompactPreviewSummary {
    val document = commonmarkParser.parse(content)
    val blocks = collectBlocks(document)
    val displayed = blocks.take(COMPACT_PREVIEW_MAX_BLOCKS)
    var droppedItems = false
    var truncatedCode = false
    for (block in displayed) {
        when (block) {
            is BulletList, is OrderedList -> {
                if (collectChildren<ListItem>(block).size > COMPACT_PREVIEW_MAX_LIST_ITEMS) {
                    droppedItems = true
                }
            }
            is FencedCodeBlock -> {
                if (block.literal.trimEnd('\n').lineSequence().count() > COMPACT_PREVIEW_MAX_CODE_LINES) {
                    truncatedCode = true
                }
            }
            is IndentedCodeBlock -> {
                if (block.literal.trimEnd('\n').lineSequence().count() > COMPACT_PREVIEW_MAX_CODE_LINES) {
                    truncatedCode = true
                }
            }
        }
    }
    return CompactPreviewSummary(
        totalBlocks = blocks.size,
        displayedBlocks = displayed.size,
        hasDroppedBlocks = blocks.size > COMPACT_PREVIEW_MAX_BLOCKS,
        hasDroppedListItems = droppedItems,
        hasTruncatedCodeBlock = truncatedCode,
    )
}

@Composable
internal fun MemoMarkdownContent(
    content: String,
    modifier: Modifier = Modifier,
    compactPreview: Boolean = false,
    fullMemoContent: String = content,
    baseLineIndex: Int = 0,
    onTagClick: ((String) -> Unit)? = null,
    onToggleChecklist: ((String) -> Unit)? = null,
    onTruncationChanged: ((Boolean) -> Unit)? = null,
) {
    val palette = LocalMemolumePalette.current
    val document = remember(content) { commonmarkParser.parse(content) }
    val blocks = remember(document) { collectBlocks(document) }
    val displayedBlocks = if (compactPreview) blocks.take(COMPACT_PREVIEW_MAX_BLOCKS) else blocks
    val summary = remember(content, compactPreview) {
        if (compactPreview) analyzeCompactPreview(content) else null
    }
    val visualOverflows = remember(content, compactPreview) { mutableStateMapOf<String, Boolean>() }
    val isTruncated = compactPreview && (
        (summary?.hasStructuralTruncation == true) ||
            visualOverflows.values.any { it }
        )

    LaunchedEffect(isTruncated, onTruncationChanged) {
        onTruncationChanged?.invoke(isTruncated)
    }

    val paragraphMaxLines = when {
        !compactPreview -> Int.MAX_VALUE
        displayedBlocks.size == 1 -> 6
        displayedBlocks.size == 2 -> 4
        else -> 3
    }

    val body = @Composable {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(if (compactPreview) 6.dp else 8.dp),
        ) {
            displayedBlocks.forEachIndexed { index, block ->
                when (block) {
                    is Heading -> {
                        val size = if (compactPreview) {
                            when (block.level) {
                                1 -> 18.5.sp
                                2 -> 16.5.sp
                                else -> 15.5.sp
                            }
                        } else {
                            when (block.level) {
                                1 -> 20.sp
                                2 -> 17.5.sp
                                else -> 16.sp
                            }
                        }
                        val weight = if (block.level == 1) FontWeight.Bold else FontWeight.SemiBold
                        val annotated = buildInlineAnnotated(block, palette, onTagClick)
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = size,
                                lineHeight = size * 1.32f,
                                fontWeight = weight,
                                color = palette.ink,
                            ),
                            maxLines = if (compactPreview) 2 else Int.MAX_VALUE,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { result ->
                                if (compactPreview) visualOverflows["h_$index"] = result.hasVisualOverflow
                            },
                        )
                    }
                    is Paragraph -> {
                        val annotated = buildInlineAnnotated(block, palette, onTagClick)
                        if (annotated.isNotEmpty()) {
                            Text(
                                text = annotated,
                                style = if (compactPreview) {
                                    MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 15.sp,
                                        lineHeight = 23.sp,
                                        color = palette.ink,
                                    )
                                } else {
                                    MaterialTheme.typography.bodyLarge.copy(color = palette.ink)
                                },
                                maxLines = paragraphMaxLines,
                                overflow = TextOverflow.Ellipsis,
                                onTextLayout = { result ->
                                    if (compactPreview) visualOverflows["p_$index"] = result.hasVisualOverflow
                                },
                            )
                        }
                    }
                    is BlockQuote -> {
                        val quoteText = buildString {
                            var child = block.firstChild
                            while (child != null) {
                                if (isNotEmpty()) append('\n')
                                append(extractPlainText(child))
                                child = child.next
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.cardSoft)
                                .padding(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                        ) {
                            Row(
                                modifier = Modifier.height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    Modifier
                                        .width(3.dp)
                                        .fillMaxHeight()
                                        .padding(vertical = 2.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(palette.accent),
                                )
                                Text(
                                    text = quoteText,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = palette.inkSecondary,
                                        lineHeight = 21.sp,
                                    ),
                                    maxLines = if (compactPreview) 3 else Int.MAX_VALUE,
                                    overflow = TextOverflow.Ellipsis,
                                    onTextLayout = { result ->
                                        if (compactPreview) visualOverflows["q_$index"] = result.hasVisualOverflow
                                    },
                                )
                            }
                        }
                    }
                    is FencedCodeBlock -> {
                        CodeBlockCard(
                            code = block.literal.trimEnd('\n'),
                            palette = palette,
                            compactPreview = compactPreview,
                            onOverflow = { overflow ->
                                if (compactPreview) visualOverflows["c_$index"] = overflow
                            },
                        )
                    }
                    is IndentedCodeBlock -> {
                        CodeBlockCard(
                            code = block.literal.trimEnd('\n'),
                            palette = palette,
                            compactPreview = compactPreview,
                            onOverflow = { overflow ->
                                if (compactPreview) visualOverflows["c_$index"] = overflow
                            },
                        )
                    }
                    is BulletList -> {
                        MarkdownListBlock(
                            items = collectChildren<ListItem>(block),
                            orderedStart = null,
                            palette = palette,
                            rawContent = fullMemoContent,
                            baseLineIndex = baseLineIndex,
                            compactPreview = compactPreview,
                            onTagClick = onTagClick,
                            onToggleChecklist = onToggleChecklist,
                            onItemOverflow = { itemIndex, overflow ->
                                if (compactPreview) visualOverflows["bl_${index}_$itemIndex"] = overflow
                            },
                        )
                    }
                    is OrderedList -> {
                        MarkdownListBlock(
                            items = collectChildren<ListItem>(block),
                            orderedStart = block.markerStartNumber ?: 1,
                            palette = palette,
                            rawContent = fullMemoContent,
                            baseLineIndex = baseLineIndex,
                            compactPreview = compactPreview,
                            onTagClick = onTagClick,
                            onToggleChecklist = onToggleChecklist,
                            onItemOverflow = { itemIndex, overflow ->
                                if (compactPreview) visualOverflows["ol_${index}_$itemIndex"] = overflow
                            },
                        )
                    }
                    is ThematicBreak -> {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .size(height = 1.dp, width = 1.dp)
                                .background(palette.cardBorder),
                        )
                    }
                }
            }
        }
    }

    if (compactPreview) {
        body()
    } else {
        SelectionContainer { body() }
    }
}

@Composable
private fun CodeBlockCard(
    code: String,
    palette: MemolumePalette,
    compactPreview: Boolean,
    onOverflow: (Boolean) -> Unit = {},
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(palette.codeSurface)
            .border(1.dp, palette.cardBorder, RoundedCornerShape(13.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 13.dp, vertical = 10.dp),
    ) {
        BasicText(
            text = code,
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                color = palette.ink,
            ),
            maxLines = if (compactPreview) COMPACT_PREVIEW_MAX_CODE_LINES else Int.MAX_VALUE,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result -> onOverflow(result.hasVisualOverflow) },
        )
    }
}

@Composable
private fun MarkdownListBlock(
    items: List<ListItem>,
    orderedStart: Int?,
    palette: MemolumePalette,
    rawContent: String,
    baseLineIndex: Int,
    compactPreview: Boolean,
    onTagClick: ((String) -> Unit)?,
    onToggleChecklist: ((String) -> Unit)?,
    onItemOverflow: (Int, Boolean) -> Unit = { _, _ -> },
) {
    val visibleItems = if (compactPreview) items.take(COMPACT_PREVIEW_MAX_LIST_ITEMS) else items
    Column(verticalArrangement = Arrangement.spacedBy(if (compactPreview) 5.dp else 7.dp)) {
        visibleItems.forEachIndexed { idx, item ->
            val rawItemText = extractPlainText(item)
            val checkMatch = Regex("""^\[([ xX])]\s*(.*)$""").matchEntire(rawItemText.trimStart())
            if (checkMatch != null && orderedStart == null) {
                val checked = checkMatch.groupValues[1].equals("x", ignoreCase = true)
                val label = checkMatch.groupValues[2]
                val itemSourceLine = item.sourceSpans.firstOrNull()?.lineIndex?.let { baseLineIndex + it }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = onToggleChecklist != null && itemSourceLine != null) {
                            if (onToggleChecklist != null && itemSourceLine != null) {
                                toggleChecklistLineAt(rawContent, itemSourceLine)?.let(onToggleChecklist)
                            }
                        }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (checked) palette.accent else Color.Transparent)
                            .border(
                                width = 1.5.dp,
                                color = if (checked) palette.accent else palette.inkMuted,
                                shape = RoundedCornerShape(6.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (checked) {
                            Icon(
                                imageVector = MemolumeIcons.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(11.dp),
                            )
                        }
                    }
                    Text(
                        text = buildStringWithTags(label, palette, onTagClick),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = if (checked) palette.inkMuted else palette.ink,
                            textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None,
                        ),
                        maxLines = if (compactPreview) 2 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { result -> onItemOverflow(idx, result.hasVisualOverflow) },
                    )
                }
            } else {
                val prefix = if (orderedStart != null) "${orderedStart + idx}." else "•"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = prefix,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = palette.inkSecondary,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                    Text(
                        text = buildInlineAnnotated(item, palette, onTagClick),
                        style = MaterialTheme.typography.bodyMedium.copy(color = palette.ink),
                        maxLines = if (compactPreview) 2 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { result -> onItemOverflow(idx, result.hasVisualOverflow) },
                    )
                }
            }
        }
    }
}

internal data class ChecklistEntry(val lineIndex: Int, val label: String, val checked: Boolean)

internal fun countLinesBefore(text: String, offset: Int): Int {
    var count = 0
    val limit = offset.coerceIn(0, text.length)
    for (i in 0 until limit) {
        if (text[i] == '\n') count++
    }
    return count
}

internal fun parseChecklistEntries(content: String, baseLineIndex: Int = 0): List<ChecklistEntry> {
    val doc = commonmarkParser.parse(content)
    val entries = mutableListOf<ChecklistEntry>()
    fun walk(node: Node) {
        if (node is ListItem) {
            val rawItemText = extractPlainText(node)
            val checkMatch = Regex("""^\[([ xX])]\s*(.*)$""").matchEntire(rawItemText.trimStart())
            val lineIdx = node.sourceSpans.firstOrNull()?.lineIndex
            if (checkMatch != null && lineIdx != null) {
                entries += ChecklistEntry(
                    lineIndex = baseLineIndex + lineIdx,
                    label = checkMatch.groupValues[2],
                    checked = checkMatch.groupValues[1].equals("x", ignoreCase = true),
                )
            }
        }
        var child = node.firstChild
        while (child != null) {
            walk(child)
            child = child.next
        }
    }
    walk(doc)
    return entries
}

internal fun toggleChecklistLineAt(content: String, lineIndex: Int): String? {
    val lines = content.split('\n').toMutableList()
    if (lineIndex !in lines.indices) return null
    val line = lines[lineIndex]
    val match = checklistLineRegex.matchEntire(line) ?: return null
    val stateGroup = match.groups[2] ?: return null
    val currentlyChecked = stateGroup.value.equals("x", ignoreCase = true)
    val replacement = if (currentlyChecked) " " else "x"
    lines[lineIndex] = line.replaceRange(stateGroup.range, replacement)
    return lines.joinToString("\n")
}

private fun collectBlocks(root: Node): List<Node> {
    val list = mutableListOf<Node>()
    var node = root.firstChild
    while (node != null) {
        list += node
        node = node.next
    }
    return list
}

private inline fun <reified T : Node> collectChildren(parent: Node): List<T> {
    val list = mutableListOf<T>()
    var node = parent.firstChild
    while (node != null) {
        if (node is T) list += node
        node = node.next
    }
    return list
}

private fun extractPlainText(node: Node): String = buildString {
    var child = node.firstChild
    while (child != null) {
        when (child) {
            is MdText -> append(child.literal)
            is Code -> append(child.literal)
            is SoftLineBreak, is HardLineBreak -> append('\n')
            else -> append(extractPlainText(child))
        }
        child = child.next
    }
}

private fun buildInlineAnnotated(
    node: Node,
    palette: MemolumePalette,
    onTagClick: ((String) -> Unit)?,
): AnnotatedString = buildAnnotatedString {
    fun appendNode(current: Node) {
        var child = current.firstChild
        while (child != null) {
            when (child) {
                is MdText -> {
                    appendStyledWithTags(child.literal, palette, onTagClick)
                }
                is StrongEmphasis -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendNode(child) }
                }
                is Emphasis -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendNode(child) }
                }
                is Code -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.5.sp,
                            color = palette.accentText,
                            background = palette.codeSurface,
                        ),
                    ) {
                        append(child.literal)
                    }
                }
                is Link -> {
                    withLink(LinkAnnotation.Url(child.destination)) {
                        withStyle(
                            SpanStyle(
                                color = palette.accentText,
                                textDecoration = TextDecoration.Underline,
                            ),
                        ) {
                            appendNode(child)
                        }
                    }
                }
                is SoftLineBreak, is HardLineBreak -> append('\n')
                else -> appendNode(child)
            }
            child = child.next
        }
    }
    appendNode(node)
}

private fun buildStringWithTags(
    text: String,
    palette: MemolumePalette,
    onTagClick: ((String) -> Unit)?,
): AnnotatedString = buildAnnotatedString {
    appendStyledWithTags(text, palette, onTagClick)
}

private fun AnnotatedString.Builder.appendStyledWithTags(
    text: String,
    palette: MemolumePalette,
    onTagClick: ((String) -> Unit)?,
) {
    var cursor = 0
    for (match in inlineTagRegex.findAll(text)) {
        val group = match.groups[2] ?: continue
        if (group.range.first > cursor) {
            append(text.substring(cursor, group.range.first))
        }
        val tagFull = group.value
        val tagName = tagFull.removePrefix("#")
        if (onTagClick != null) {
            withLink(
                LinkAnnotation.Clickable(
                    tag = "tag:$tagName",
                    styles = TextLinkStyles(
                        style = SpanStyle(
                            color = palette.accentText,
                            fontWeight = FontWeight.Medium,
                            textDecoration = TextDecoration.None,
                        ),
                    ),
                ) { onTagClick(tagName) },
            ) {
                append(tagFull)
            }
        } else {
            withStyle(SpanStyle(color = palette.accentText, fontWeight = FontWeight.Medium)) {
                append(tagFull)
            }
        }
        cursor = group.range.last + 1
    }
    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}
