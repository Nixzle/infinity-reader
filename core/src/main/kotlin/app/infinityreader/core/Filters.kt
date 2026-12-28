package app.infinityreader.core

data class FilterRules(
    val keywords: List<String> = emptyList(),
    val communities: List<String> = emptyList(),
    val authors: List<String> = emptyList(),
    val flairs: List<String> = emptyList(),
    val domains: List<String> = emptyList(),
    val hiddenTypes: Set<PostType> = emptySet(),
    val hideNsfw: Boolean = true,
    val hideSpoilers: Boolean = false,
    val hideRead: Boolean = false,
    val hideDuplicates: Boolean = true,
) {
    val isEmpty: Boolean
        get() = keywords.isEmpty() && communities.isEmpty() && authors.isEmpty() && flairs.isEmpty() &&
            domains.isEmpty() && hiddenTypes.isEmpty()
}

enum class HideReason { KEYWORD, COMMUNITY, AUTHOR, FLAIR, DOMAIN, TYPE, NSFW, SPOILER, READ, DUPLICATE }

/** Compiles [rules] once, then checks posts without allocating per rule. */
class PostFilter(private val rules: FilterRules) {
    private val keywords = rules.keywords.map { it.trim() }.filter { it.isNotEmpty() }.map(::keywordRegex)
    private val communities = rules.communities.map { it.trim().removePrefix("/").removePrefix("r/").lowercase() }.toSet()
    private val authors = rules.authors.map { it.trim().removePrefix("/").removePrefix("u/").lowercase() }.toSet()
    private val flairs = rules.flairs.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    private val domains = rules.domains.map { it.trim().lowercase().removePrefix("www.") }.filter { it.isNotEmpty() }

    /** Why [post] is hidden, or null when it stays. A community opened on purpose is never hidden from itself. */
    fun reason(post: Post, read: Set<String> = emptySet(), openedCommunity: String? = null): HideReason? = when {
        post.community.lowercase().let { it in communities && it != openedCommunity?.lowercase() } -> HideReason.COMMUNITY
        post.author.lowercase() in authors -> HideReason.AUTHOR
        post.type in rules.hiddenTypes -> HideReason.TYPE
        rules.hideNsfw && post.isNsfw -> HideReason.NSFW
        rules.hideSpoilers && post.isSpoiler -> HideReason.SPOILER
        rules.hideRead && post.id in read -> HideReason.READ
        post.flair != null && post.flair.lowercase().let { f -> flairs.any { it in f } } -> HideReason.FLAIR
        domains.any { matchesDomain(post.domain.lowercase(), it) } -> HideReason.DOMAIN
        keywords.any { it.containsMatchIn(post.title) || it.containsMatchIn(post.body) } -> HideReason.KEYWORD
        else -> null
    }

    private fun matchesDomain(domain: String, rule: String) = domain == rule || domain.endsWith(".$rule")

    /** Whole words only, so "cat" does not hide "education". A trailing * matches any ending. */
    private fun keywordRegex(k: String): Regex {
        val prefix = k.endsWith("*") && k.length > 1
        val core = Regex.escape(if (prefix) k.dropLast(1) else k)
        return Regex("(?<![\\p{L}\\p{N}])$core" + if (prefix) "" else "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    }
}

/** Spots the same thing posted twice: the same link, or nearly the same title. */
class DuplicateDetector {
    private val links = HashMap<String, String>()
    private val titles = HashMap<Set<String>, String>()

    /** The id of the earlier post that [post] repeats, or null (and remembers it) when it is new. */
    fun check(post: Post): String? {
        val link = linkKey(post)
        val words = titleKey(post.title)
        val earlier = link?.let(links::get) ?: words?.let(titles::get)
        if (earlier != null && earlier != post.id) return earlier
        link?.let { links.putIfAbsent(it, post.id) }
        words?.let { titles.putIfAbsent(it, post.id) }
        return null
    }

    private fun linkKey(p: Post): String? {
        if (p.type == PostType.TEXT || p.url.isBlank()) return null
        return Links.sanitize(p.url).substringAfter("://").removePrefix("www.").removeSuffix("/").lowercase()
    }

    /** Titles under five different words are too short to compare safely. */
    private fun titleKey(t: String): Set<String>? =
        WORD.findAll(t.lowercase()).map { it.value }.toSet().takeIf { it.size >= 5 }

    private companion object {
        val WORD = Regex("[\\p{L}\\p{N}]+")
    }
}
