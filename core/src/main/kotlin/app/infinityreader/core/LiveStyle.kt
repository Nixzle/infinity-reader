package app.infinityreader.core

/**
 * Turns the person's own mute list into a style sheet for the live site, so muted posts are not drawn.
 * It only hides. It reads nothing from the page, sends nothing, and leaves advertising alone.
 */
object LiveStyle {
    /** What may follow a word in a title and still leave it the same word. */
    private val ENDINGS = listOf("", ",", ".", "!", "?", ":", ";", "'s", "\u2019s", ")", "\"")
    private val OPENINGS = listOf("(", "\"", "'", "\u201C", "\u2018", "[")
    private const val MAX_RULES = 4000

    /** True when the list is longer than one style sheet should hold, so some words are left out. */
    fun isFull(rules: FilterRules): Boolean = selectors(rules).size > MAX_RULES

    fun css(rules: FilterRules): String {
        val s = selectors(rules)
        return if (s.isEmpty()) "" else s.take(MAX_RULES).joinToString(",\n") + " { display: none !important; }"
    }

    /** Communities, people and sites come first. Each is one rule, and a long word list must never push them out. */
    private fun selectors(rules: FilterRules): List<String> {
        val out = LinkedHashSet<String>()
        for (c in rules.communities) Links.communityName(c)?.let { out += attribute("subreddit-prefixed-name", "=", "r/$it") }
        for (a in rules.authors) a.trim().removePrefix("/").removePrefix("u/").takeIf { it.isNotEmpty() }?.let { out += attribute("author", "=", it) }
        for (d in rules.domains) d.trim().removePrefix("www.").takeIf { it.isNotEmpty() }?.let { out += attribute("domain", "=", it) }
        for (k in rules.keywords.map { it.trim() }.filter { it.isNotEmpty() }) when {
            k.endsWith("*") && k.length > 1 -> out += attribute("post-title", "*=", k.dropLast(1))
            k.any { it.isWhitespace() } -> out += attribute("post-title", "*=", k)
            else -> {
                ENDINGS.forEach { out += attribute("post-title", "~=", k + it) }
                OPENINGS.forEach { out += attribute("post-title", "~=", it + k) }
            }
        }
        return out.toList()
    }

    /** A script that adds [css] as a sheet of its own, or replaces the one it added before. */
    fun script(css: String): String = "(function(){try{" +
        "var s=window.__reader_sheet;if(!s){s=new CSSStyleSheet();window.__reader_sheet=s;" +
        "document.adoptedStyleSheets=document.adoptedStyleSheets.concat([s]);}" +
        "s.replaceSync(\"${js(css)}\");}catch(e){}})();"

    private fun attribute(name: String, op: String, value: String) = "shreddit-post[$name$op\"${escape(value)}\" i]"

    /** Everything except letters and digits becomes a numeric escape, so a word can never end the rule. */
    internal fun escape(s: String): String = buildString {
        var i = 0
        while (i < s.length) {
            val c = s.codePointAt(i)
            if (Character.isLetterOrDigit(c)) appendCodePoint(c) else append('\\').append(Integer.toHexString(if (c == 0) 0xFFFD else c)).append(' ')
            i += Character.charCount(c)
        }
    }

    private fun js(s: String): String = buildString {
        for (c in s) when (c) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            else -> if (c < ' ' || c == '<' || c == '\u2028' || c == '\u2029') append("\\u%04x".format(c.code)) else append(c)
        }
    }
}
