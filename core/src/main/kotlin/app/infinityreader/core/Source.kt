package app.infinityreader.core

import java.io.File
import java.security.MessageDigest

/** Fetches one documented listing by path. An approved live connection would be one more of these. */
fun interface JsonSource {
    suspend fun get(path: String, params: Map<String, String>): String
}

data class Fetched(val text: String, val fromCache: Boolean, val stale: Boolean)

/** Answers kept on the phone. A damaged entry counts as missing and is removed. */
class DiskCache(private val dir: File, private val maxBytes: Long = 20L * 1024 * 1024, private val clock: Clock = Clock.System) {
    data class Entry(val text: String, val savedAt: Long)

    @Synchronized
    fun get(key: String): Entry? {
        val f = file(key)
        if (!f.isFile) return null
        val entry = runCatching {
            val raw = f.readText()
            val (sum, at) = raw.substringBefore('\n').split(' ', limit = 2)
            val text = raw.substringAfter('\n')
            if (hash(text) != sum) null else Entry(text, at.toLong())
        }.getOrNull()
        if (entry == null) f.delete()
        return entry
    }

    @Synchronized
    fun put(key: String, text: String) {
        runCatching {
            dir.mkdirs()
            val temp = File(dir, "write.tmp")
            temp.writeText(hash(text) + " " + clock.now() + "\n" + text)
            val f = file(key)
            f.delete()
            temp.renameTo(f)
            trim()
        }
    }

    @Synchronized
    fun clear() { dir.listFiles()?.forEach { it.delete() } }

    @Synchronized
    fun size(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0

    private fun trim() {
        val files = dir.listFiles().orEmpty().sortedBy { it.lastModified() }
        var total = files.sumOf { it.length() }
        for (f in files) { if (total <= maxBytes) break; total -= f.length(); f.delete() }
    }

    private fun file(key: String) = File(dir, hash(key).take(40))
    private fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}

/**
 * Makes any [JsonSource] polite and dependable: recent answers come from the phone, short failures are
 * retried with growing pauses, a "slow down" is obeyed, and an old answer is better than an empty screen.
 */
class ResilientSource(
    private val source: JsonSource,
    private val cache: DiskCache?,
    private val clock: Clock = Clock.System,
    private val sleep: suspend (Long) -> Unit,
    private val freshMillis: Long = 60_000,
    private val retries: Int = 2,
    private val maxPerMinute: Int = 60,
) {
    private var blockedUntil = 0L
    private val recent = ArrayDeque<Long>()

    suspend fun get(path: String, params: Map<String, String>, refresh: Boolean = false): Fetched {
        val key = path + "?" + params.toSortedMap().entries.joinToString("&") { "${it.key}=${it.value}" }
        val kept = cache?.get(key)
        if (!refresh && kept != null && clock.now() - kept.savedAt in 0 until freshMillis) return Fetched(kept.text, fromCache = true, stale = false)
        try {
            val text = fetch(path, params)
            cache?.put(key, text)
            return Fetched(text, fromCache = false, stale = false)
        } catch (e: ProviderException) {
            if (e.isTransient && kept != null) return Fetched(kept.text, fromCache = true, stale = true)
            throw e
        }
    }

    private suspend fun fetch(path: String, params: Map<String, String>): String {
        var attempt = 0
        while (true) {
            val wait = synchronized(this) { blockedUntil } - clock.now()
            if (wait > 0) throw ProviderException.RateLimited(wait)
            pace()
            try {
                return source.get(path, params)
            } catch (e: ProviderException) {
                if (e is ProviderException.RateLimited) {
                    synchronized(this) { blockedUntil = clock.now() + e.retryAfterMillis }
                    throw e
                }
                if (!e.isTransient || attempt >= retries) throw e
                sleep(500L shl attempt)
                attempt++
            }
        }
    }

    /** Never sends more than [maxPerMinute] requests in any minute. */
    private suspend fun pace() {
        while (true) {
            val now = clock.now()
            val pause = synchronized(this) {
                while (recent.isNotEmpty() && now - recent.first() >= 60_000) recent.removeFirst()
                if (recent.size < maxPerMinute) { recent.addLast(now); 0 } else 60_000 - (now - recent.first())
            }
            if (pause <= 0) return
            sleep(pause)
        }
    }
}

/** Builds requests in the documented listing format and reads the answers. */
class ListingProvider(
    override val id: String,
    override val displayName: String,
    override val isSample: Boolean,
    private val source: ResilientSource,
    override val capabilities: Set<Capability> = Capability.entries.toSet(),
) : ContentProvider {

    override suspend fun feed(ref: FeedRef, sort: Sort, time: TimeRange, after: String?, limit: Int): Page<Post> {
        val params = LinkedHashMap<String, String>()
        params["raw_json"] = "1"
        params["limit"] = limit.toString()
        after?.let { params["after"] = it }
        val path = when (ref) {
            FeedRef.Popular -> "/r/popular/${sort.path}"
            FeedRef.All -> "/r/all/${sort.path}"
            is FeedRef.Sub -> "/r/${ref.name}/${sort.path}"
            is FeedRef.Custom -> "/r/${ref.communities.joinToString("+")}/${sort.path}"
            is FeedRef.Search -> {
                params["q"] = ref.query
                if (ref.community != null) { params["restrict_sr"] = "1"; "/r/${ref.community}/search" } else "/search"
            }
        }
        if (sort.usesTime) params["t"] = time.param
        // The first page is always asked for again; later pages may come from the phone.
        val f = source.get(path, params, refresh = after == null)
        return RedditJson.parseListing(f.text).copy(fromCache = f.fromCache, stale = f.stale)
    }

    override suspend fun thread(postId: String, sort: CommentSort): Thread =
        RedditJson.parseThread(source.get("/comments/$postId", mapOf("raw_json" to "1", "sort" to sort.param)).text)

    override suspend fun communities(query: String): List<Community> =
        RedditJson.parseCommunities(source.get("/subreddits/search", mapOf("raw_json" to "1", "q" to query)).text)
}

data class FeedState(
    val posts: List<Post> = emptyList(),
    val after: String? = null,
    val reachedEnd: Boolean = false,
    val stale: Boolean = false,
    val hidden: Map<HideReason, Int> = emptyMap(),
) {
    val hiddenTotal: Int get() = hidden.values.sum()
}

/** Loads pages, drops repeats, applies filters, and keeps going when a whole page was filtered away. */
class FeedPager(
    private val provider: ContentProvider,
    private val ref: FeedRef,
    private val sort: Sort,
    private val time: TimeRange,
    private val rules: FilterRules,
    private val read: Set<String>,
    private val hidden: Set<String>,
) {
    private val filter = PostFilter(rules)
    private val duplicates = DuplicateDetector()
    private val seen = HashSet<String>()

    suspend fun next(state: FeedState): FeedState {
        if (state.reachedEnd) return state
        val fresh = ArrayList<Post>()
        val reasons = HashMap(state.hidden)
        var after = state.after
        var end = false
        var stale = state.stale
        var rounds = 0
        while (fresh.size < MIN_FRESH && !end && rounds < MAX_ROUNDS) {
            val page = try {
                provider.feed(ref, sort, time, after)
            } catch (e: ProviderException) {
                // Keep what the earlier pages gave. The next call meets the problem again and reports it.
                if (fresh.isEmpty()) throw e
                break
            }
            stale = stale || page.stale
            for (p in page.items) {
                if (!seen.add(p.id) || p.id in hidden) continue
                val why = filter.reason(p, read, (ref as? FeedRef.Sub)?.name)
                    ?: HideReason.DUPLICATE.takeIf { duplicates.check(p) != null && rules.hideDuplicates }
                if (why == null) fresh += p else reasons.merge(why, 1, Int::plus)
            }
            // The same marker twice would loop for ever.
            end = page.after == null || page.after == after
            after = page.after
            rounds++
        }
        return FeedState(state.posts + fresh, after, end, stale, reasons)
    }

    private companion object { const val MIN_FRESH = 8; const val MAX_ROUNDS = 4 }
}
