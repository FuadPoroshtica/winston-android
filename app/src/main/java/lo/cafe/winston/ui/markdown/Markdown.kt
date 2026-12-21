package lo.cafe.winston.ui.markdown

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.nav.rememberNav
import org.commonmark.ext.autolink.AutolinkExtension
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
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
import org.commonmark.parser.Parser

/*
 * Reddit markdown renderer (port of "Winston MD"): commonmark + GFM tables/strikethrough/autolinks, plus Reddit
 * extras — spoilers `>!…!<` (tap to reveal), superscript `^word` / `^(words)`, and r/ u/ auto-links that open
 * in-app. Headings are 2×/1.5×/1.25× the body size; code blocks are monospace at 0.85em on a rounded background;
 * tables scroll sideways with alternating rows; quotes get a bar in #42444E and text in #9294A0.
 */

private const val SPOILER_START = '\uE000'
private const val SPOILER_END = '\uE001'
private const val SUP_START = '\uE002'
private const val SUP_END = '\uE003'

private val parser: Parser = Parser.builder()
    .extensions(listOf(TablesExtension.create(), StrikethroughExtension.create(), AutolinkExtension.create()))
    .build()

@Immutable
sealed interface MdBlock {
    data class Para(val inlines: List<Node>) : MdBlock
    data class Head(val level: Int, val inlines: List<Node>) : MdBlock
    data class Quote(val blocks: List<MdBlock>) : MdBlock
    data class CodeBlock(val code: String) : MdBlock
    data class ListBlock(val ordered: Boolean, val start: Int, val items: List<List<MdBlock>>) : MdBlock
    data class Table(val rows: List<List<List<Node>>>, val hasHeader: Boolean) : MdBlock
    data object Rule : MdBlock
}

private val supRegex = Regex("""\^\(([^)\n]+)\)|\^([^\s^]+)""")

/** Reddit-specific rewrites before commonmark sees the text. */
fun preprocessRedditMarkdown(raw: String): String {
    var s = raw.replace("&#x200B;", "").replace("\u200B", "").replace("&nbsp;", "\u00A0")
    // Spoilers: `>!text!<` — must not be parsed as block quotes.
    s = s.replace(">!", SPOILER_START.toString()).replace("!<", SPOILER_END.toString())
    s = supRegex.replace(s) { m -> SUP_START + (m.groups[1]?.value ?: m.groups[2]?.value.orEmpty()) + SUP_END }
    return s
}

fun parseMarkdown(raw: String): List<MdBlock> {
    val doc = parser.parse(preprocessRedditMarkdown(raw))
    return blocksOf(doc)
}

private fun children(node: Node): List<Node> = buildList {
    var c = node.firstChild
    while (c != null) {
        add(c)
        c = c.next
    }
}

private fun blocksOf(parent: Node): List<MdBlock> = children(parent).mapNotNull { node ->
    when (node) {
        is Paragraph -> MdBlock.Para(children(node))
        is Heading -> MdBlock.Head(node.level, children(node))
        is BlockQuote -> MdBlock.Quote(blocksOf(node))
        is FencedCodeBlock -> MdBlock.CodeBlock(node.literal.trimEnd('\n'))
        is IndentedCodeBlock -> MdBlock.CodeBlock(node.literal.trimEnd('\n'))
        is BulletList -> MdBlock.ListBlock(false, 1, children(node).filterIsInstance<ListItem>().map { blocksOf(it) })
        is OrderedList -> MdBlock.ListBlock(true, node.markerStartNumber ?: 1, children(node).filterIsInstance<ListItem>().map { blocksOf(it) })
        is ThematicBreak -> MdBlock.Rule
        is HtmlBlock -> MdBlock.Para(listOf(MdText(node.literal)))
        is TableBlock -> {
            var hasHeader = false
            val rows = mutableListOf<List<List<Node>>>()
            children(node).forEach { section ->
                if (section is TableHead) hasHeader = true
                children(section).filterIsInstance<TableRow>().forEach { row ->
                    rows += children(row).filterIsInstance<TableCell>().map { children(it) }
                }
            }
            MdBlock.Table(rows, hasHeader)
        }
        else -> null
    }
}

@Immutable
data class MdColors(val text: Color, val link: Color, val quoteText: Color, val quoteBar: Color, val codeBg: Color, val spoiler: Color)

private val redditEntity = Regex("""(?<![\w/])/?(?:(r|u)/)([A-Za-z0-9_-]{2,21})""")

/** Builds the styled text for a run of inline nodes. */
private class InlineBuilder(
    private val colors: MdColors,
    private val revealSpoilers: Boolean,
    private val onLink: (String) -> Unit,
    private val onSpoiler: () -> Unit,
) {
    private var inSpoiler = false
    private var inSup = false

    fun build(nodes: List<Node>): AnnotatedString = buildAnnotatedString { nodes.forEach { append(it, inLink = false) } }

    private fun AnnotatedString.Builder.append(node: Node, inLink: Boolean) {
        when (node) {
            is MdText -> appendText(node.literal, inLink)
            is Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 0.85.em, background = colors.codeBg)) { append(" " + node.literal + " ") }
            is Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { children(node).forEach { append(it, inLink) } }
            is StrongEmphasis -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { children(node).forEach { append(it, inLink) } }
            is Strikethrough -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { children(node).forEach { append(it, inLink) } }
            is Link -> link(node.destination) { children(node).forEach { append(it, inLink = true) } }
            is Image -> link(node.destination) { append(node.title?.takeIf { it.isNotBlank() } ?: "[image]") }
            is SoftLineBreak -> append(' ')
            is HardLineBreak -> append('\n')
            is HtmlInline -> appendText(node.literal, inLink)
            else -> children(node).forEach { append(it, inLink) }
        }
    }

    private fun AnnotatedString.Builder.link(url: String, content: AnnotatedString.Builder.() -> Unit) {
        val fixed = if (url.startsWith("/r/") || url.startsWith("/u/") || url.startsWith("/user/")) "https://www.reddit.com$url" else url
        withLink(
            LinkAnnotation.Clickable(
                tag = fixed,
                styles = TextLinkStyles(SpanStyle(color = colors.link)),
                linkInteractionListener = { onLink(fixed) },
            ),
        ) { content() }
    }

    /** Plain text: handles spoiler/superscript markers and r/ u/ auto-links. */
    private fun AnnotatedString.Builder.appendText(raw: String, inLink: Boolean) {
        val sb = StringBuilder()
        fun flush() {
            if (sb.isEmpty()) return
            val chunk = sb.toString()
            sb.clear()
            if (inLink || inSpoiler) styledChunk(chunk) else autoLink(chunk)
        }
        for (ch in raw) {
            when (ch) {
                SPOILER_START -> { flush(); inSpoiler = true }
                SPOILER_END -> { flush(); inSpoiler = false }
                SUP_START -> { flush(); inSup = true }
                SUP_END -> { flush(); inSup = false }
                else -> sb.append(ch)
            }
        }
        flush()
    }

    private fun AnnotatedString.Builder.styledChunk(text: String) {
        val supStyle = if (inSup) SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em) else null
        if (inSpoiler) {
            val style = if (revealSpoilers) {
                SpanStyle(background = colors.spoiler.copy(alpha = 0.15f))
            } else {
                SpanStyle(color = colors.spoiler, background = colors.spoiler)
            }
            withLink(LinkAnnotation.Clickable(tag = "spoiler", linkInteractionListener = { onSpoiler() })) {
                withStyle(style) { if (supStyle != null) withStyle(supStyle) { append(text) } else append(text) }
            }
        } else if (supStyle != null) {
            withStyle(supStyle) { append(text) }
        } else {
            append(text)
        }
    }

    private fun AnnotatedString.Builder.autoLink(text: String) {
        var last = 0
        redditEntity.findAll(text).forEach { m ->
            if (m.range.first > last) styledChunk(text.substring(last, m.range.first))
            val kind = m.groupValues[1]
            val name = m.groupValues[2]
            link("https://www.reddit.com/${if (kind == "r") "r" else "user"}/$name") { styledChunk(m.value) }
            last = m.range.last + 1
        }
        if (last < text.length) styledChunk(text.substring(last))
    }
}

/**
 * Renders Reddit markdown. Links open in-app when they point at Reddit (via [LocalAppUi]) unless [onLinkClick] is
 * given. [maxLines] (> 0) renders a plain-text preview of the first blocks only.
 */
@Composable
fun Markdown(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = style.color.takeOrElse { MaterialTheme.colorScheme.onSurface },
    selectable: Boolean = false,
    onLinkClick: ((String) -> Unit)? = null,
) {
    val blocks = remember(text) { parseMarkdown(text) }
    val appUi = LocalAppUi.current
    val nav = rememberNav()
    val context = LocalContext.current
    val linkHandler by rememberUpdatedState(onLinkClick ?: { url: String -> appUi.openUrl(context, url, nav) })
    var revealed by remember(text) { mutableStateOf(false) }
    val colors = MdColors(
        text = color,
        link = MaterialTheme.colorScheme.primary,
        quoteText = Color(0xFF9294A0),
        quoteBar = Color(0xFF42444E),
        codeBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
        spoiler = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
    )
    val builder = remember(colors, revealed) {
        InlineBuilder(colors, revealed, onLink = { linkHandler(it) }, onSpoiler = { revealed = !revealed })
    }
    val content: @Composable () -> Unit = {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            blocks.forEach { block -> Block(block, builder, style.copy(color = color), colors) }
        }
    }
    if (selectable) SelectionContainer { content() } else content()
}

@Composable
private fun Block(block: MdBlock, builder: InlineBuilder, style: TextStyle, colors: MdColors) {
    when (block) {
        is MdBlock.Para -> {
            val text = remember(block, builder) { builder.build(block.inlines) }
            if (text.isNotBlank()) Text(text, style = style)
        }
        is MdBlock.Head -> {
            val factor = when (block.level) { 1 -> 2f; 2 -> 1.5f; 3 -> 1.25f; else -> 1.1f }
            val text = remember(block, builder) { builder.build(block.inlines) }
            Text(
                text,
                style = style.copy(fontSize = style.fontSize * factor, lineHeight = style.fontSize * factor * 1.2f, fontWeight = FontWeight.Bold),
            )
        }
        is MdBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(colors.quoteBar))
            Column(Modifier.padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                block.blocks.forEach { Block(it, builder, style.copy(color = colors.quoteText), colors) }
            }
        }
        is MdBlock.CodeBlock -> Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.codeBg)
                .horizontalScroll(rememberScrollState())
                .padding(10.dp),
        ) {
            Text(block.code, style = style.copy(fontFamily = FontFamily.Monospace, fontSize = style.fontSize * 0.85f, lineHeight = style.fontSize * 1.1f))
        }
        is MdBlock.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            block.items.forEachIndexed { i, item ->
                Row {
                    Text(
                        if (block.ordered) "${block.start + i}." else "•",
                        style = style,
                        modifier = Modifier.widthIn(min = 18.dp).padding(end = 6.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        item.forEach { Block(it, builder, style, colors) }
                    }
                }
            }
        }
        is MdBlock.Table -> Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Column(Modifier.clip(RoundedCornerShape(8.dp))) {
                block.rows.forEachIndexed { r, row ->
                    val header = block.hasHeader && r == 0
                    Row(Modifier.background(if (r % 2 == 1) colors.codeBg else Color.Transparent)) {
                        row.forEach { cell ->
                            val text = remember(cell, builder) { builder.build(cell) }
                            Text(
                                text,
                                style = style.copy(fontWeight = if (header) FontWeight.SemiBold else style.fontWeight),
                                modifier = Modifier.widthIn(min = 60.dp, max = 280.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
        MdBlock.Rule -> HorizontalDivider(color = colors.quoteBar.copy(alpha = 0.5f))
    }
}

/** Plain-text preview of markdown (feed selftext, profile descriptions): markers stripped, spoilers hidden. */
fun markdownPreview(raw: String): String {
    val pre = preprocessRedditMarkdown(raw)
    val sb = StringBuilder()
    var spoiler = false
    for (ch in pre) {
        when (ch) {
            SPOILER_START -> spoiler = true
            SPOILER_END -> spoiler = false
            SUP_START, SUP_END -> Unit
            else -> sb.append(if (spoiler && !ch.isWhitespace()) '■' else ch)
        }
    }
    return sb.toString()
        .replace(Regex("""!\[[^\]]*]\([^)]*\)"""), "")
        .replace(Regex("""\[([^\]]+)]\([^)]*\)"""), "$1")
        .replace(Regex("""(?m)^#{1,6}\s*"""), "")
        .replace(Regex("""(?m)^>\s?"""), "")
        .replace(Regex("""\*{1,3}|~~|`+"""), "")
        // Underscores only mark emphasis at word edges; keep the ones inside words (u/mock_user, snake_case).
        .replace(Regex("""(?<!\w)_{1,3}|_{1,3}(?!\w)"""), "")
        .replace(Regex("""\n{2,}"""), "\n")
        .trim()
}

@Composable
fun MarkdownPreviewText(raw: String, style: TextStyle, maxLines: Int, modifier: Modifier = Modifier) {
    val text = remember(raw) { markdownPreview(raw) }
    Text(text, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
}
