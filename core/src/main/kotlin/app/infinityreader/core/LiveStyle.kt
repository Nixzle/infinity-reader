package app.infinityreader.core

/**
 * Turns the person's own mute list into a style sheet for the live site, so muted posts are not drawn.
 * It only hides. It reads nothing from the page, sends nothing, and leaves advertising alone.
 */
object LiveStyle {
    /** What may follow a word in a title and still leave it the same word. */
    private val ENDINGS = listOf("", ",", ".", "!", "?", ":", ";", "'s", "\u2019s", ")", "\"")
    private val OPENINGS = listOf("", "(", "\"", "'", "\u201C", "\u2018", "[")
    private const val MAX_RULES = 400

    fun css(rules: FilterRules): String {
        val selectors = ArrayList<String>()
        for (k in rules.keywords.map { it.trim() }.filter { it.isNotEmpty() }) {
            when {
                k.endsWith("*") && k.length > 1 -> selectors += attribute("post-title", "*=", k.dropLast(1))
                k.any { it.isWhitespace() } -> selectors += attribute("post-title", "*=", k)
                else -> {
                    ENDINGS.forEach { selectors += attribute("post-title", "~=", k + it) }
                    OPENINGS.drop(1).forEach { selectors += attribute("post-title", "~=", it + k) }
                }
            }
        }
        for (c in rules.communities) Links.communityName(c)?.let { selectors += attribute("subreddit-prefixed-name", "=", "r/$it") }
        for (a in rules.authors) a.trim().removePrefix("/").removePrefix("u/").takeIf { it.isNotEmpty() }?.let { selectors += attribute("author", "=", it) }
        for (d in rules.domains) d.trim().removePrefix("www.").takeIf { it.isNotEmpty() }?.let { selectors += attribute("domain", "=", it) }
        if (selectors.isEmpty()) return ""
        return selectors.distinct().take(MAX_RULES).joinToString(",\n") + " { display: none !important; }"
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
