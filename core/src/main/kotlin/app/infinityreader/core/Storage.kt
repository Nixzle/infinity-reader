package app.infinityreader.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * A small file that is either whole or ignored. The first line is a checksum of the rest, a write goes to
 * a side file first, and the previous version is kept, so a crash or a full disk cannot lose the data.
 */
class SafeFile(private val file: File) {
    private val previous = File(file.path + ".bak")

    enum class Source { CURRENT, PREVIOUS, NONE }

    data class Read(val text: String?, val source: Source)

    @Synchronized
    fun read(): Read {
        verified(file)?.let { return Read(it, Source.CURRENT) }
        verified(previous)?.let { return Read(it, Source.PREVIOUS) }
        return Read(null, Source.NONE)
    }

    @Synchronized
    fun write(text: String) {
        file.parentFile?.mkdirs()
        val temp = File(file.path + ".tmp")
        FileOutputStream(temp).use { out ->
            out.write((sha256(text) + "\n" + text).toByteArray())
            out.fd.sync()
        }
        // Only a good copy may become the fallback.
        if (verified(file) != null) { previous.delete(); file.renameTo(previous) }
        if (!temp.renameTo(file)) { file.delete(); check(temp.renameTo(file)) { "Could not save ${file.name}" } }
    }

    @Synchronized
    fun delete() { file.delete(); previous.delete(); File(file.path + ".tmp").delete() }

    private fun verified(f: File): String? {
        if (!f.isFile) return null
        val raw = runCatching { f.readText() }.getOrNull() ?: return null
        val cut = raw.indexOf('\n')
        if (cut != 64) return null
        return raw.substring(cut + 1).takeIf { sha256(it) == raw.substring(0, cut) }
    }

    private fun sha256(s: String) =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}

data class SavedItem(val id: String, val title: String, val url: String, val community: String, val at: Long)
data class Visit(val community: String, val count: Int, val last: Long)
data class CustomFeed(val label: String, val communities: List<String>)

data class LibraryData(
    val saved: List<SavedItem> = emptyList(),
    val history: List<SavedItem> = emptyList(),
    val read: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    val pinned: List<String> = emptyList(),
    val feeds: List<CustomFeed> = emptyList(),
    val visits: List<Visit> = emptyList(),
    val scroll: Map<String, String> = emptyMap(),
) {
    /** Most opened first; a community not opened for a month counts half. */
    fun frequent(now: Long, limit: Int = 8): List<String> = visits
        .sortedByDescending { it.count * if (now - it.last > 30L * DAY) 0.5 else 1.0 }
        .take(limit).map { it.community }

    companion object { const val DAY = 86_400_000L }
}

object LibraryCodec {
    fun toJson(d: LibraryData): JsonObject = buildJsonObject {
        put("version", JsonPrimitive(1))
        put("saved", items(d.saved)); put("history", items(d.history))
        put("read", strings(d.read)); put("hidden", strings(d.hidden)); put("pinned", strings(d.pinned))
        put("feeds", JsonArray(d.feeds.map { f -> buildJsonObject { put("label", JsonPrimitive(f.label)); put("communities", strings(f.communities)) } }))
        put("visits", JsonArray(d.visits.map { v ->
            buildJsonObject { put("community", JsonPrimitive(v.community)); put("count", JsonPrimitive(v.count)); put("last", JsonPrimitive(v.last)) }
        }))
        put("scroll", JsonObject(d.scroll.mapValues { JsonPrimitive(it.value) }))
    }

    fun fromJson(o: JsonObject): LibraryData = LibraryData(
        saved = items(o, "saved"), history = items(o, "history"),
        read = o.list("read").orEmpty().toCollection(LinkedHashSet()), hidden = o.list("hidden").orEmpty().toCollection(LinkedHashSet()),
        pinned = o.list("pinned").orEmpty(),
        feeds = o.objects("feeds").mapNotNull { f -> f.str("label")?.let { CustomFeed(it, f.list("communities").orEmpty()) } }.filter { it.communities.isNotEmpty() },
        visits = o.objects("visits").mapNotNull { v -> v.str("community")?.let { Visit(it, v.int("count", 1), v.long("last", 0)) } },
        scroll = o["scroll"].orEmptyObject().mapNotNull { (k, v) -> (v as? JsonPrimitive)?.let { k to it.content } }.toMap(),
    )

    private fun items(l: List<SavedItem>) = JsonArray(l.map { i ->
        buildJsonObject {
            put("id", JsonPrimitive(i.id)); put("title", JsonPrimitive(i.title)); put("url", JsonPrimitive(i.url))
            put("community", JsonPrimitive(i.community)); put("at", JsonPrimitive(i.at))
        }
    })

    private fun items(o: JsonObject, k: String) = o.objects(k).mapNotNull { i ->
        SavedItem(i.str("id") ?: return@mapNotNull null, i.str("title").orEmpty(), i.str("url").orEmpty(), i.str("community").orEmpty(), i.long("at", 0))
    }
}

/** All changes to the library, as plain functions. Every list has a ceiling so the file cannot grow for ever. */
object LibraryEdits {
    const val MAX_HISTORY = 1000
    const val MAX_READ = 5000
    const val MAX_SCROLL = 200

    fun toggleSaved(d: LibraryData, item: SavedItem) =
        if (d.saved.any { it.id == item.id }) d.copy(saved = d.saved.filterNot { it.id == item.id }) else d.copy(saved = listOf(item) + d.saved)

    /** With history off, nothing about what was opened is kept, not even that it was opened. */
    fun opened(d: LibraryData, item: SavedItem, keepHistory: Boolean): LibraryData = if (!keepHistory) d else d.copy(
        read = capped(d.read, item.id, MAX_READ),
        history = (listOf(item) + d.history.filterNot { it.id == item.id }).take(MAX_HISTORY),
    )

    fun hide(d: LibraryData, id: String, hidden: Boolean) =
        d.copy(hidden = if (hidden) capped(d.hidden, id, MAX_READ) else d.hidden - id)

    fun visited(d: LibraryData, community: String, now: Long): LibraryData {
        val old = d.visits.firstOrNull { it.community.equals(community, true) }
        val v = Visit(old?.community ?: community, (old?.count ?: 0) + 1, now)
        return d.copy(visits = (listOf(v) + d.visits.filterNot { it.community.equals(community, true) }).take(200))
    }

    /** Remembers an address that was opened in another app, where this one cannot see the page's title. */
    fun went(d: LibraryData, url: String, now: Long, keepHistory: Boolean): LibraryData {
        if (!keepHistory) return d
        return when (val link = Links.parseReddit(url)) {
            is RedditLink.ToThread -> {
                val known = (d.saved + d.history).firstOrNull { it.id == link.postId }
                opened(d, SavedItem(link.postId, known?.title ?: Links.titleFromUrl(url) ?: "Post", known?.url ?: Links.sanitize(url), link.community ?: known?.community.orEmpty(), now), true)
            }
            is RedditLink.ToFeed -> (link.ref as? FeedRef.Sub)?.let { visited(d, it.name, now) } ?: d
            else -> d
        }
    }

    fun togglePin(d: LibraryData, community: String) =
        if (d.pinned.any { it.equals(community, true) }) d.copy(pinned = d.pinned.filterNot { it.equals(community, true) })
        else d.copy(pinned = d.pinned + community)

    fun putFeed(d: LibraryData, feed: CustomFeed) = d.copy(feeds = d.feeds.filterNot { it.label.equals(feed.label, true) } + feed)
    fun removeFeed(d: LibraryData, label: String) = d.copy(feeds = d.feeds.filterNot { it.label == label })

    fun rememberScroll(d: LibraryData, key: String, value: String): LibraryData {
        val m = LinkedHashMap(d.scroll).apply { remove(key); put(key, value) }
        while (m.size > MAX_SCROLL) m.remove(m.keys.first())
        return d.copy(scroll = m)
    }

    private fun capped(s: Set<String>, id: String, max: Int): Set<String> {
        val out = LinkedHashSet(s).apply { remove(id); add(id) }
        while (out.size > max) out.remove(out.first())
        return out
    }
}

/** Reads and writes both files, and never throws because of what is on disk. */
class LocalStore(dir: File) {
    private val settingsFile = SafeFile(File(dir, "settings.json"))
    private val libraryFile = SafeFile(File(dir, "library.json"))

    fun loadSettings(): AppSettings = parse(settingsFile)?.let { runCatching { SettingsCodec.fromJson(it) }.getOrNull() } ?: AppSettings()
    fun loadLibrary(): LibraryData = parse(libraryFile)?.let { runCatching { LibraryCodec.fromJson(it) }.getOrNull() } ?: LibraryData()
    fun save(s: AppSettings) = settingsFile.write(SettingsCodec.toJson(s).toString())
    fun save(l: LibraryData) = libraryFile.write(LibraryCodec.toJson(l).toString())
    fun clear() { settingsFile.delete(); libraryFile.delete() }

    private fun parse(f: SafeFile): JsonObject? = f.read().text?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
}
