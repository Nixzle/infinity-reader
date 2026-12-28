package app.infinityreader.ui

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.infinityreader.core.Markdown
import app.infinityreader.core.MdBlock
import app.infinityreader.core.MdSpan
import app.infinityreader.core.MdStyle

@Composable
fun MarkdownView(source: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyLarge, onLink: (String) -> Unit) {
    val blocks = remember(source) { Markdown.parse(source) }
    Blocks(blocks, modifier, style, onLink)
}

@Composable
private fun Blocks(blocks: List<MdBlock>, modifier: Modifier, style: TextStyle, onLink: (String) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (b in blocks) when (b) {
            is MdBlock.Paragraph -> Spans(b.text, style, onLink)
            is MdBlock.Heading -> Spans(b.text, if (b.level <= 2) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, onLink, Modifier.semantics { heading() })
            is MdBlock.Code -> Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh).horizontalScroll(rememberScrollState()).padding(10.dp)) {
                Text(b.text, style = style.copy(fontFamily = FontFamily.Monospace, fontSize = style.fontSize * 0.88f), softWrap = false)
            }
            is MdBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                Box(Modifier.width(3.dp).fillMaxHeight().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.secondary))
                Blocks(b.blocks, Modifier.padding(start = 12.dp), style.copy(color = MaterialTheme.colorScheme.onSurfaceVariant), onLink)
            }
            is MdBlock.ListItem -> Row(Modifier.padding(start = (b.depth * 16).dp)) {
                Text(b.marker, Modifier.widthIn(min = 22.dp).padding(end = 6.dp), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spans(b.text, style, onLink)
            }
            is MdBlock.Table -> Box(Modifier.horizontalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    b.header.forEachIndexed { c, h ->
                        Column(Modifier.widthIn(min = 48.dp, max = 220.dp).width(IntrinsicSize.Max), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Spans(h, style.copy(fontWeight = FontWeight.SemiBold), onLink)
                            HorizontalDivider()
                            b.rows.forEach { r -> Spans(r[c], style, onLink) }
                        }
                    }
                }
            }
            MdBlock.Rule -> HorizontalDivider(Modifier.padding(vertical = 4.dp))
        }
    }
}

@Composable
private fun Spans(spans: List<MdSpan>, style: TextStyle, onLink: (String) -> Unit, modifier: Modifier = Modifier) {
    var revealed by remember(spans) { mutableStateOf(false) }
    val link = MaterialTheme.colorScheme.primary
    val cover = MaterialTheme.colorScheme.secondaryContainer
    val onCover = MaterialTheme.colorScheme.onSecondaryContainer
    val code = MaterialTheme.colorScheme.surfaceContainerHigh
    val text: AnnotatedString = remember(spans, revealed, link, cover, code, onLink) {
        buildAnnotatedString {
            for (s in spans) {
                val look = SpanStyle(
                    fontWeight = if (MdStyle.BOLD in s.styles) FontWeight.SemiBold else null,
                    fontStyle = if (MdStyle.ITALIC in s.styles) FontStyle.Italic else null,
                    textDecoration = if (MdStyle.STRIKE in s.styles) TextDecoration.LineThrough else null,
                    fontFamily = if (MdStyle.CODE in s.styles) FontFamily.Monospace else null,
                    background = if (MdStyle.CODE in s.styles) code else androidx.compose.ui.graphics.Color.Unspecified,
                    baselineShift = if (MdStyle.SUPER in s.styles) BaselineShift.Superscript else null,
                    fontSize = if (MdStyle.SUPER in s.styles) 0.75.em else androidx.compose.ui.unit.TextUnit.Unspecified,
                )
                val target = s.link
                when {
                    // The hidden words are not in the text at all until they are asked for, so a screen reader cannot give them away.
                    MdStyle.SPOILER in s.styles && !revealed -> withLink(LinkAnnotation.Clickable("spoiler", TextLinkStyles(SpanStyle(color = onCover, background = cover))) { revealed = true }) { append(" Show spoiler ") }
                    target != null -> withLink(LinkAnnotation.Clickable(target, TextLinkStyles(look.merge(SpanStyle(color = link)))) { onLink(target) }) { append(s.text) }
                    else -> withStyle(look) { append(s.text) }
                }
            }
        }
    }
    Text(text, modifier, style = style)
}
