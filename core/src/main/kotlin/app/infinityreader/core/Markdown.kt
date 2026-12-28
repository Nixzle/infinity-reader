package app.infinityreader.core

sealed interface MdBlock {
    data class Paragraph(val text: List<MdSpan>) : MdBlock
    data class Heading(val level: Int, val text: List<MdSpan>) : MdBlock
    data class Code(val text: String) : MdBlock
    data class Quote(val blocks: List<MdBlock>) : MdBlock
    data class ListItem(val depth: Int, val marker: String, val text: List<MdSpan>) : MdBlock
    data class Table(val header: List<List<MdSpan>>, val rows: List<List<List<MdSpan>>>) : MdBlock
    data object Rule : MdBlock
}

enum class MdStyle { BOLD, ITALIC, STRIKE, CODE, SUPER, SPOILER }

/** A run of text with one set of styles. [link] is a web address, or "r/name" or "u/name". */
data class MdSpan(val text: String, val styles: Set<MdStyle> = emptySet(), val link: String? = null)

/** The parts of Markdown that Reddit posts use. Anything it does not know is shown as plain text. */
object Markdown {
    private val HEADING = Regex("^(#{1,6})\\s*(.+?)\\s*#*$")
    private val BULLET = Regex("^(\\s*)([-*+])\\s+(.*)$")
    private val ORDERED = Regex("^(\\s*)(\\d{1,9})[.)]\\s+(.*)$")
    private val AUTO = Regex("https?://[^\\s<>\\[\\]]+|(?<![\\w/])/?(?:r|u)/[A-Za-z0-9_-]{2,50}")
    private const val MAX_NEST = 12

    fun parse(source: String): List<MdBlock> = blocks(source.replace("\r\n", "\n").split('\n'), 0)

    /** The text without any markup, for previews and for reading aloud. */
    fun plain(source: String): String = parse(source).joinToString(" ", transform = ::plain).trim()

    private fun plain(b: MdBlock): String = when (b) {
        is MdBlock.Paragraph -> plain(b.text)
        is MdBlock.Heading -> plain(b.text)
        is MdBlock.Code -> b.text
        is MdBlock.Quote -> b.blocks.joinToString(" ", transform = ::plain)
        is MdBlock.ListItem -> plain(b.text)
        is MdBlock.Table -> (listOf(b.header) + b.rows).joinToString(" ") { r -> r.joinToString(" ", transform = ::plain) }
        MdBlock.Rule -> ""
    }

    private fun plain(s: List<MdSpan>): String = s.joinToString("") { if (MdStyle.SPOILER in it.styles) "(spoiler)" else it.text }

    private fun blocks(lines: List<String>, nest: Int): List<MdBlock> {
        val out = ArrayList<MdBlock>()
        val para = ArrayList<String>()
        fun flush() {
            if (para.isNotEmpty()) {
                // Two trailing spaces keep a line break; otherwise lines join, as Reddit does.
                val text = para.mapIndexed { i, l ->
                    if (i == para.lastIndex) l.trim() else l.trim() + if (l.endsWith("  ")) "\n" else " "
                }.joinToString("")
                out += MdBlock.Paragraph(inline(text))
                para.clear()
            }
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val t = line.trimStart()
            when {
                line.isBlank() -> { flush(); i++ }
                t.startsWith("```") -> {
                    flush()
                    val end = (i + 1 until lines.size).firstOrNull { lines[it].trimStart().startsWith("```") } ?: lines.size
                    out += MdBlock.Code(lines.subList(i + 1, end).joinToString("\n"))
                    i = end + 1
                }
                para.isEmpty() && (line.startsWith("    ") || line.startsWith("\t")) && out.lastOrNull() !is MdBlock.ListItem -> {
                    var end = i
                    while (end < lines.size && (lines[end].startsWith("    ") || lines[end].startsWith("\t") || lines[end].isBlank())) end++
                    out += MdBlock.Code(lines.subList(i, end).joinToString("\n") { it.removePrefix("\t").removePrefix("    ") }.trimEnd())
                    i = end
                }
                t.startsWith(">") && !t.startsWith(">!") -> {
                    flush()
                    var end = i
                    while (end < lines.size && lines[end].trimStart().startsWith(">")) end++
                    val inner = lines.subList(i, end).map { it.trimStart().removePrefix(">").removePrefix(" ") }
                    out += if (nest >= MAX_NEST) MdBlock.Paragraph(inline(inner.joinToString(" "))) else MdBlock.Quote(blocks(inner, nest + 1))
                    i = end
                }
                isRule(line) -> { flush(); out += MdBlock.Rule; i++ }
                HEADING.matches(t) && t.startsWith("#") -> {
                    flush()
                    val (hashes, text) = HEADING.find(t)!!.destructured
                    out += MdBlock.Heading(hashes.length, inline(text)); i++
                }
                '|' in line && i + 1 < lines.size && isTableRule(lines[i + 1]) -> {
                    flush()
                    var end = i + 2
                    while (end < lines.size && '|' in lines[end]) end++
                    val header = cells(line)
                    out += MdBlock.Table(header, lines.subList(i + 2, end).map { r ->
                        cells(r).let { c -> List(header.size) { n -> c.getOrElse(n) { emptyList() } } }
                    })
                    i = end
                }
                BULLET.matches(line) -> {
                    flush()
                    val (indent, _, text) = BULLET.find(line)!!.destructured
                    out += MdBlock.ListItem((indent.length / 2).coerceAtMost(4), "\u2022", inline(text)); i++
                }
                ORDERED.matches(line) -> {
                    flush()
                    val (indent, n, text) = ORDERED.find(line)!!.destructured
                    out += MdBlock.ListItem((indent.length / 2).coerceAtMost(4), "$n.", inline(text)); i++
                }
                else -> { para += line; i++ }
            }
        }
        flush()
        return out
    }

    /** Three or more of one of these marks and nothing else. A loop, because a regex can overflow on a long line. */
    private fun isRule(line: String): Boolean {
        val mark = line.firstOrNull { !it.isWhitespace() } ?: return false
        return mark in "-*_" && line.all { it == mark || it.isWhitespace() } && line.count { it == mark } >= 3
    }

    private fun isTableRule(line: String): Boolean =
        '|' in line && line.trim().removePrefix("|").removeSuffix("|").split('|').all { c ->
            c.trim().removePrefix(":").removeSuffix(":").let { it.isNotEmpty() && it.all { d -> d == '-' } }
        }

    private fun cells(row: String): List<List<MdSpan>> =
        row.trim().removePrefix("|").removeSuffix("|").split(Regex("(?<!\\\\)\\|")).map { inline(it.trim().replace("\\|", "|")) }

    fun inline(text: String): List<MdSpan> {
        val out = ArrayList<MdSpan>()
        spans(text, emptySet(), null, out, 0)
        // Join neighbours that look the same, so one sentence stays one run.
        val merged = ArrayList<MdSpan>()
        for (s in out) {
            val last = merged.lastOrNull()
            if (last != null && last.styles == s.styles && last.link == s.link) merged[merged.lastIndex] = last.copy(text = last.text + s.text)
            else if (s.text.isNotEmpty()) merged += s
        }
        return merged
    }

    private fun spans(s: String, styles: Set<MdStyle>, link: String?, out: MutableList<MdSpan>, nest: Int) {
        val buf = StringBuilder()
        fun flush() { if (buf.isNotEmpty()) { plainText(buf.toString(), styles, link, out); buf.clear() } }
        fun styled(inner: String, st: MdStyle) { flush(); spans(inner, styles + st, link, out, nest + 1) }
        if (nest > MAX_NEST) { out += MdSpan(s, styles, link); return }
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length && s[i + 1] in "\\`*_{}[]()#+-.!~>^|/") { buf.append(s[i + 1]); i += 2; continue }
            if (c == '`') {
                val run = s.substring(i, i + markRun(s, i))
                val end = s.indexOf(run, i + run.length)
                if (end > 0) {
                    flush(); out += MdSpan(s.substring(i + run.length, end).trim(), styles + MdStyle.CODE, link); i = end + run.length; continue
                }
            }
            if (s.startsWith(">!", i)) {
                val end = s.indexOf("!<", i + 2)
                if (end > 0) { styled(s.substring(i + 2, end).trim(), MdStyle.SPOILER); i = end + 2; continue }
            }
            if (s.startsWith("~~", i)) {
                val end = s.indexOf("~~", i + 2)
                if (end > i + 2) { styled(s.substring(i + 2, end), MdStyle.STRIKE); i = end + 2; continue }
            }
            if ((c == '*' || c == '_') && canOpen(s, i)) {
                val run = markRun(s, i).coerceAtMost(3).let { n -> s.substring(i, i + n) }
                val end = closing(s, i + run.length, run)
                if (end > 0) {
                    flush()
                    val add = when (run.length) { 1 -> setOf(MdStyle.ITALIC); 2 -> setOf(MdStyle.BOLD); else -> setOf(MdStyle.BOLD, MdStyle.ITALIC) }
                    spans(s.substring(i + run.length, end), styles + add, link, out, nest + 1)
                    i = end + run.length; continue
                }
            }
            if (c == '^' && i + 1 < s.length && !s[i + 1].isWhitespace()) {
                val paren = s[i + 1] == '('
                val end = if (paren) s.indexOf(')', i + 2) else (i + 1 until s.length).firstOrNull { s[it].isWhitespace() } ?: s.length
                if (end > i + 1) { styled(s.substring(if (paren) i + 2 else i + 1, end), MdStyle.SUPER); i = if (paren) end + 1 else end; continue }
            }
            if (c == '[' && link == null) {
                val close = matching(s, i, '[', ']')
                if (close > 0 && close + 1 < s.length && s[close + 1] == '(') {
                    val end = matching(s, close + 1, '(', ')')
                    if (end > 0) {
                        val target = s.substring(close + 2, end).trim().substringBefore(" \"").trim()
                        flush(); spans(s.substring(i + 1, close), styles, resolve(target), out, nest + 1); i = end + 1; continue
                    }
                }
            }
            buf.append(c); i++
        }
        flush()
    }

    private fun markRun(s: String, i: Int): Int { var e = i; while (e < s.length && s[e] == s[i]) e++; return e - i }

    private fun canOpen(s: String, i: Int): Boolean {
        val next = s.getOrNull(i + markRun(s, i)) ?: return false
        if (next.isWhitespace()) return false
        // snake_case words are not emphasis.
        return s[i] != '_' || s.getOrNull(i - 1)?.isLetterOrDigit() != true
    }

    /** Where the emphasis opened by [run] ends, or -1. In "**a *b***" the last two marks close the outer pair. */
    private fun closing(s: String, from: Int, run: String): Int {
        val mark = run[0]
        var at = s.indexOf(mark, from + 1)
        while (at > 0) {
            var stop = at
            while (stop < s.length && s[stop] == mark) stop++
            val length = stop - at
            val fits = length == run.length || (length == 3 && run.length < 3)
            if (fits && !s[at - 1].isWhitespace() && s[at - 1] != '\\' && (mark != '_' || s.getOrNull(stop)?.isLetterOrDigit() != true)) return stop - run.length
            at = s.indexOf(mark, stop)
        }
        return -1
    }

    private fun matching(s: String, open: Int, o: Char, c: Char): Int {
        var depth = 0
        var i = open
        while (i < s.length) {
            when (s[i]) { '\\' -> i++; o -> depth++; c -> if (--depth == 0) return i }
            i++
        }
        return -1
    }

    private fun plainText(s: String, styles: Set<MdStyle>, link: String?, out: MutableList<MdSpan>) {
        if (link != null) { out += MdSpan(s, styles, link); return }
        var at = 0
        for (m in AUTO.findAll(s)) {
            // A full stop or bracket after an address belongs to the sentence.
            var v = m.value.trimEnd('.', ',', ';', ':', '!', '?', '\'', '"', '*')
            if (v.endsWith(")") && '(' !in v) v = v.trimEnd(')')
            if (m.range.first > at) out += MdSpan(s.substring(at, m.range.first), styles)
            out += MdSpan(v, styles, resolve(v))
            at = m.range.first + v.length
        }
        if (at < s.length) out += MdSpan(s.substring(at), styles)
    }

    private fun resolve(target: String): String = when {
        target.startsWith("/r/") || target.startsWith("/u/") -> target.drop(1)
        target.startsWith("/") -> Links.WEB + target
        else -> target
    }
}
