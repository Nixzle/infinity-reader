package app.infinityreader.core

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/** Where a Reddit address leads. */
sealed interface RedditLink {
    data object Front : RedditLink
    data class ToFeed(val ref: FeedRef, val sort: Sort? = null, val time: TimeRange? = null) : RedditLink
    data class ToThread(val postId: String, val community: String?, val commentId: String?) : RedditLink
    data class ToUser(val name: String) : RedditLink

    /** A Reddit page the app has no screen for, such as a share link or a wiki. */
    data class Other(val url: String) : RedditLink
}

object Links {
    private val REDDIT_HOSTS = setOf("reddit.com", "redd.it")
    private val NAME = Regex("[A-Za-z0-9_]{2,50}")
    private val TITLE_END = Regex("\\s*(?:[:|\\-\u2013]\\s*(?:r/[A-Za-z0-9_]+|Reddit))+\\s*$", RegexOption.IGNORE_CASE)
    private val WEB_ADDRESS = Regex("https?://\\S+")
    private val POST_ID = Regex("[A-Za-z0-9]{1,12}")

    /** Parameters that only tell a site who sent you. Everything else is kept, since pages may need it. */
    private val TRACKERS = setOf(
        "fbclid", "gclid", "dclid", "gbraid", "wbraid", "msclkid", "yclid", "twclid", "ttclid", "igshid", "igsh",
        "mc_cid", "mc_eid", "mkt_tok", "_hsenc", "_hsmi", "vero_id", "oly_anon_id", "oly_enc_id", "ref_src", "ref_url",
        "share_id", "rdt", "si", "\$deep_link", "correlation_id", "post_fullname", "post_index",
    )
    private val TRACKER_PREFIXES = listOf("utm_", "ga_", "pk_", "mtm_", "hsa_")

    fun host(url: String): String? = parse(url)?.host?.lowercase()

    fun isReddit(url: String): Boolean {
        val h = host(url) ?: return false
        return REDDIT_HOSTS.any { h == it || h.endsWith(".$it") }
    }

    /** Only ordinary web addresses may leave the app. This keeps out intent:, file:, javascript: and the like. */
    fun isSafeToOpen(url: String): Boolean {
        val u = parse(url) ?: return false
        return (u.scheme.equals("https", true) || u.scheme.equals("http", true)) && !u.host.isNullOrBlank() && u.rawUserInfo == null
    }

    fun sanitize(url: String): String {
        val hash = url.indexOf('#').let { if (it < 0) url.length else it }
        val start = url.indexOf('?')
        if (start < 0 || start > hash) return url
        val kept = url.substring(start + 1, hash).split('&').filter { it.isNotEmpty() && !isTracker(it.substringBefore('=')) }
        return url.substring(0, start) + (if (kept.isEmpty()) "" else "?" + kept.joinToString("&")) + url.substring(hash)
    }

    private fun isTracker(key: String): Boolean = key.lowercase().let { k -> k in TRACKERS || TRACKER_PREFIXES.any(k::startsWith) }

    fun parseReddit(url: String): RedditLink? {
        if (!isReddit(url)) return null
        val u = parse(url) ?: return null
        val parts = u.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val query = query(u.rawQuery)
        if (u.host.equals("redd.it", true)) {
            val id = parts.singleOrNull()?.takeIf(POST_ID::matches) ?: return RedditLink.Other(url)
            return RedditLink.ToThread(id, null, null)
        }
        if (parts.isEmpty()) return RedditLink.Front
        val sort = { i: Int -> parts.getOrNull(i)?.let { s -> Sort.entries.firstOrNull { it.path == s.lowercase() } } }
        val time = query["t"]?.let { t -> TimeRange.entries.firstOrNull { it.param == t } }
        return when (parts[0].lowercase()) {
            "r" -> {
                val name = parts.getOrNull(1) ?: return RedditLink.Other(url)
                when {
                    parts.getOrNull(2).equals("comments", true) -> thread(parts.drop(2), name.takeIf(NAME::matches)) ?: RedditLink.Other(url)
                    parts.getOrNull(2).equals("search", true) && !query["q"].isNullOrBlank() ->
                        RedditLink.ToFeed(FeedRef.Search(query.getValue("q"), name))
                    parts.size > 2 && sort(2) == null -> RedditLink.Other(url)
                    name.equals("popular", true) -> RedditLink.ToFeed(FeedRef.Popular, sort(2), time)
                    name.equals("all", true) -> RedditLink.ToFeed(FeedRef.All, sort(2), time)
                    '+' in name && name.split('+').all(NAME::matches) ->
                        RedditLink.ToFeed(FeedRef.Custom(name, name.split('+')), sort(2), time)
                    NAME.matches(name) -> RedditLink.ToFeed(FeedRef.Sub(name), sort(2), time)
                    else -> RedditLink.Other(url)
                }
            }
            "comments" -> thread(parts, null) ?: RedditLink.Other(url)
            "u", "user" -> parts.getOrNull(1)?.takeIf { parts.size == 2 && Regex("[A-Za-z0-9_-]{3,20}").matches(it) }
                ?.let { RedditLink.ToUser(it) } ?: RedditLink.Other(url)
            "search" -> query["q"]?.takeIf { it.isNotBlank() }?.let { RedditLink.ToFeed(FeedRef.Search(it)) } ?: RedditLink.Other(url)
            else -> sort(0)?.takeIf { parts.size == 1 }?.let { RedditLink.ToFeed(FeedRef.Popular, it, time) } ?: RedditLink.Other(url)
        }
    }

    private fun thread(parts: List<String>, community: String?): RedditLink? {
        val id = parts.getOrNull(1)?.takeIf(POST_ID::matches) ?: return null
        return RedditLink.ToThread(id, community, parts.getOrNull(3)?.takeIf(POST_ID::matches))
    }

    /** The public web address for a feed, as a person would type it. */
    fun webUrl(ref: FeedRef, sort: Sort = Sort.HOT, time: TimeRange = TimeRange.DAY): String {
        if (ref is FeedRef.Search) {
            val base = ref.community?.let { "$WEB/r/$it/search/" } ?: "$WEB/search/"
            return base + "?q=" + enc(ref.query) + if (ref.community != null) "&restrict_sr=1" else ""
        }
        val path = when (ref) {
            FeedRef.Popular -> "popular"
            FeedRef.All -> "all"
            is FeedRef.Sub -> ref.name
            is FeedRef.Custom -> ref.communities.joinToString("+")
            is FeedRef.Search -> error("handled above")
        }
        return "$WEB/r/$path/${sort.path}/" + if (sort.usesTime) "?t=${time.param}" else ""
    }

    /** The same address as RedReader reads it, or null if it is not a Reddit address that is safe to hand over. */
    fun forRedReader(url: String): String? {
        if (!isReddit(url) || !isSafeToOpen(url)) return null
        val search = (parseReddit(url) as? RedditLink.ToFeed)?.ref as? FeedRef.Search
        // Without "on" it would search all of Reddit and not say so.
        return if (search?.community != null) webUrl(search).replace("restrict_sr=1", "restrict_sr=on") else sanitize(url)
    }

    fun webUrl(post: Post): String = "$WEB/comments/${post.id}/"

    /** A readable title from the address alone, for the moment before the page has one. */
    fun titleFromUrl(url: String): String? {
        val parts = parse(url)?.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val at = parts.indexOfFirst { it.equals("comments", true) }
        val slug = parts.getOrNull(at + 2)?.takeIf { at >= 0 } ?: return null
        return slug.replace('_', ' ').trim().replaceFirstChar { it.uppercase() }.takeIf { it.isNotEmpty() }
    }

    /** Page titles end with the community or the site name. The app shows those separately. */
    fun cleanTitle(title: String): String = title.replace(TITLE_END, "").trim()

    /** The first Reddit address in a piece of shared text. */
    fun findReddit(text: String): String? = WEB_ADDRESS.findAll(text).map { it.value.trimEnd('.', ',', ')', '!', '?') }.firstOrNull(::isReddit)

    /** Turns what a person typed ("r/Android", "android", "/r/android/") into a community name. */
    fun communityName(input: String): String? {
        val t = input.trim()
        (parseReddit(t) as? RedditLink.ToFeed)?.let { return (it.ref as? FeedRef.Sub)?.name }
        return t.trim('/').removePrefix("r/").removePrefix("R/").takeIf { NAME.matches(it) }
    }

    private fun query(raw: String?): Map<String, String> = raw.orEmpty().split('&').filter { '=' in it }.associate {
        it.substringBefore('=') to runCatching { URLDecoder.decode(it.substringAfter('='), "UTF-8") }.getOrDefault("")
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun parse(url: String): URI? = runCatching { URI(url.trim().replace(" ", "%20")) }.getOrNull()

    const val WEB = "https://www.reddit.com"
}
