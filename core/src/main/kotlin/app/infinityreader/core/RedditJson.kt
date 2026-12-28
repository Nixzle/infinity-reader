package app.infinityreader.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * Reads the listing format documented for Reddit's Data API. One bad entry is skipped; it never
 * takes the rest of the page with it.
 */
object RedditJson {
    private val json = Json { isLenient = true; ignoreUnknownKeys = true }

    fun parseListing(text: String): Page<Post> = guarded {
        val data = json.parseToJsonElement(text).obj()?.get("data").obj() ?: throw IllegalArgumentException("no data")
        val children = data["children"] as? JsonArray ?: throw IllegalArgumentException("no children")
        Page(
            items = children.mapNotNull { child ->
                val o = child.obj() ?: return@mapNotNull null
                if (o.str("kind") != "t3") return@mapNotNull null
                runCatching { o["data"].obj()?.let(::post) }.getOrNull()
            },
            after = data.str("after"),
        )
    }

    fun parseThread(text: String): Thread = guarded {
        val root = json.parseToJsonElement(text) as? JsonArray ?: throw IllegalArgumentException("not a thread")
        val post = root.getOrNull(0).children().firstNotNullOfOrNull { it.obj()?.get("data").obj()?.let(::post) }
            ?: throw IllegalArgumentException("no post")
        Thread(post, root.getOrNull(1).children().mapNotNull { node(it, 0) })
    }

    fun parseCommunities(text: String): List<Community> = guarded {
        json.parseToJsonElement(text).children().mapNotNull { c ->
            val d = c.obj()?.get("data").obj() ?: return@mapNotNull null
            Community(
                name = d.str("display_name") ?: return@mapNotNull null,
                title = d.str("title").orEmpty(),
                description = d.str("public_description").orEmpty(),
                members = d.int("subscribers") ?: 0,
                isNsfw = d.bool("over18"),
            )
        }
    }

    private inline fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (e: Exception) {
        throw ProviderException.Malformed(e)
    } catch (e: StackOverflowError) {
        throw ProviderException.Malformed(e)
    }

    private fun post(d: JsonObject): Post? {
        val id = d.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val title = d.str("title") ?: return null
        val url = d.str("url_overridden_by_dest") ?: d.str("url") ?: ""
        val gallery = gallery(d)
        val video = video(d)
        val preview = preview(d)
        val file = url.substringBefore('?').substringBefore('#')
        val isGif = file.endsWith(".gif", ignoreCase = true)
        val isImage = d.str("post_hint") == "image" || IMAGE_URL.containsMatchIn(file)
        val type = when {
            video != null -> PostType.VIDEO
            gallery.isNotEmpty() -> PostType.GALLERY
            isGif -> PostType.GIF
            isImage -> PostType.IMAGE
            d.bool("is_self") -> PostType.TEXT
            else -> PostType.LINK
        }
        return Post(
            id = id,
            community = d.str("subreddit").orEmpty(),
            author = d.str("author") ?: "[deleted]",
            title = title.unescape(),
            body = d.str("selftext").orEmpty().unescape(),
            url = url,
            domain = d.str("domain").orEmpty(),
            permalink = d.str("permalink").orEmpty(),
            type = type,
            flair = d.str("link_flair_text")?.takeIf { it.isNotBlank() }?.unescape(),
            score = d.int("score") ?: 0,
            upvoteRatio = d.num("upvote_ratio")?.toFloat(),
            commentCount = d.int("num_comments") ?: 0,
            createdAt = seconds(d["created_utc"]) ?: 0,
            editedAt = seconds(d["edited"]),
            images = when (type) {
                PostType.GALLERY -> gallery
                PostType.IMAGE, PostType.GIF -> listOf(ImageRef(url, preview?.width ?: 0, preview?.height ?: 0))
                else -> listOfNotNull(preview)
            },
            video = video,
            isNsfw = d.bool("over_18"),
            isSpoiler = d.bool("spoiler"),
            isPinned = d.bool("stickied"),
            isLocked = d.bool("locked"),
            crosspostOf = (d["crosspost_parent_list"] as? JsonArray)?.firstOrNull().obj()?.str("subreddit"),
        )
    }

    private fun preview(d: JsonObject): ImageRef? {
        val source = (d["preview"].obj()?.get("images") as? JsonArray)?.firstOrNull().obj()?.get("source").obj() ?: return null
        val url = source.str("url") ?: return null
        return ImageRef(url.unescape(), source.int("width") ?: 0, source.int("height") ?: 0)
    }

    private fun gallery(d: JsonObject): List<ImageRef> {
        val meta = d["media_metadata"].obj() ?: return emptyList()
        val items = d["gallery_data"].obj()?.get("items") as? JsonArray ?: return emptyList()
        return items.mapNotNull { item ->
            val o = item.obj() ?: return@mapNotNull null
            val source = o.str("media_id")?.let { meta[it].obj()?.get("s").obj() } ?: return@mapNotNull null
            val url = source.str("u") ?: source.str("gif") ?: return@mapNotNull null
            ImageRef(url.unescape(), source.int("x") ?: 0, source.int("y") ?: 0, o.str("caption"))
        }
    }

    private fun video(d: JsonObject): VideoRef? {
        val v = (d["secure_media"].obj() ?: d["media"].obj())?.get("reddit_video").obj() ?: return null
        val main = v.str("fallback_url") ?: return null
        val height = v.int("height") ?: 0
        val extra = (v["variants"] as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e.obj() ?: return@mapNotNull null
            val h = o.int("height") ?: return@mapNotNull null
            VideoVariant("${h}p", h, o.str("url") ?: return@mapNotNull null)
        }
        return VideoRef(
            variants = (extra + VideoVariant("${height}p", height, main)).distinctBy { it.height }.sortedByDescending { it.height },
            width = v.int("width") ?: 0,
            height = height,
            durationSeconds = v.int("duration") ?: 0,
            hasAudio = !v.bool("is_gif") && v["has_audio"].let { it == null || v.bool("has_audio") },
        )
    }

    private fun node(e: JsonElement, depth: Int): CommentNode? {
        val o = e.obj() ?: return null
        val d = o["data"].obj() ?: return null
        val id = d.str("id") ?: return null
        val parent = d.str("parent_id")?.substringAfter('_')
        return when (o.str("kind")) {
            "t1" -> Comment(
                id = id,
                parentId = parent,
                author = d.str("author") ?: "[deleted]",
                body = d.str("body").orEmpty().unescape(),
                score = if (d.bool("score_hidden")) null else d.int("score"),
                createdAt = seconds(d["created_utc"]) ?: 0,
                depth = depth,
                replies = d["replies"].children().mapNotNull { node(it, depth + 1) },
                editedAt = seconds(d["edited"]),
                isSubmitter = d.bool("is_submitter"),
                distinguished = d.str("distinguished"),
                isPinned = d.bool("stickied"),
                flair = d.str("author_flair_text")?.takeIf { it.isNotBlank() }?.unescape(),
            )
            "more" -> MoreComments(
                id = id,
                parentId = parent,
                count = d.int("count") ?: 0,
                depth = depth,
                childIds = (d["children"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
            ).takeIf { it.count > 0 || it.childIds.isNotEmpty() }
            else -> null
        }
    }

    private val IMAGE_URL = Regex("\\.(jpe?g|png|webp|avif)$", RegexOption.IGNORE_CASE)

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.children(): List<JsonElement> =
        (this.obj()?.get("data").obj()?.get("children") as? JsonArray).orEmpty()

    private fun JsonObject.prim(k: String): JsonPrimitive? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }
    private fun JsonObject.str(k: String): String? = prim(k)?.contentOrNull
    private fun JsonObject.num(k: String): Double? = prim(k)?.doubleOrNull
    private fun JsonObject.int(k: String): Int? = num(k)?.toInt()
    private fun JsonObject.bool(k: String): Boolean = prim(k)?.booleanOrNull ?: false

    /** Reddit sends seconds as a number, and `false` for "never edited". */
    private fun seconds(e: JsonElement?): Long? =
        (e as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull?.let { (it * 1000).toLong() }

    /** Reddit escapes only these three in its raw text. */
    private fun String.unescape(): String =
        if ('&' !in this) this else replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
}
