package app.infinityreader.core

/** What a post mainly is. Used by filters and by the feed layouts. */
enum class PostType { TEXT, LINK, IMAGE, GALLERY, GIF, VIDEO }

data class ImageRef(
    val url: String,
    val width: Int = 0,
    val height: Int = 0,
    val caption: String? = null,
) {
    val aspectRatio: Float get() = if (width > 0 && height > 0) width.toFloat() / height else 16f / 9f
}

data class VideoVariant(val label: String, val height: Int, val url: String)

data class VideoRef(
    val variants: List<VideoVariant>,
    val width: Int,
    val height: Int,
    val durationSeconds: Int,
    val hasAudio: Boolean,
) {
    val aspectRatio: Float get() = if (width > 0 && height > 0) width.toFloat() / height else 16f / 9f

    /** Highest quality at or below [maxHeight], or the smallest one when all are larger. */
    fun pick(maxHeight: Int): VideoVariant? =
        variants.filter { it.height <= maxHeight }.maxByOrNull { it.height } ?: variants.minByOrNull { it.height }
}

data class Post(
    val id: String,
    val community: String,
    val author: String,
    val title: String,
    val body: String = "",
    val url: String = "",
    val domain: String = "",
    val permalink: String = "",
    val type: PostType = PostType.TEXT,
    val flair: String? = null,
    val score: Int = 0,
    val upvoteRatio: Float? = null,
    val commentCount: Int = 0,
    val createdAt: Long = 0,
    val editedAt: Long? = null,
    val images: List<ImageRef> = emptyList(),
    val video: VideoRef? = null,
    val isNsfw: Boolean = false,
    val isSpoiler: Boolean = false,
    val isPinned: Boolean = false,
    val isLocked: Boolean = false,
    val crosspostOf: String? = null,
)

sealed interface CommentNode {
    val id: String
    val depth: Int
}

data class Comment(
    override val id: String,
    val parentId: String?,
    val author: String,
    val body: String,
    val score: Int?,
    val createdAt: Long,
    override val depth: Int,
    val replies: List<CommentNode> = emptyList(),
    val editedAt: Long? = null,
    val isSubmitter: Boolean = false,
    val distinguished: String? = null,
    val isPinned: Boolean = false,
    val flair: String? = null,
) : CommentNode

/** Replies the service left out of the response. */
data class MoreComments(
    override val id: String,
    val parentId: String?,
    val count: Int,
    override val depth: Int,
    val childIds: List<String> = emptyList(),
) : CommentNode

data class Thread(val post: Post, val comments: List<CommentNode>)

data class Community(
    val name: String,
    val title: String = "",
    val description: String = "",
    val members: Int = 0,
    val isNsfw: Boolean = false,
)

data class Page<T>(val items: List<T>, val after: String?, val fromCache: Boolean = false, val stale: Boolean = false)

enum class Sort(val path: String, val label: String, val usesTime: Boolean = false) {
    HOT("hot", "Hot"),
    NEW("new", "New"),
    TOP("top", "Top", usesTime = true),
    RISING("rising", "Rising"),
    CONTROVERSIAL("controversial", "Controversial", usesTime = true),
}

enum class TimeRange(val param: String, val label: String) {
    HOUR("hour", "Past hour"),
    DAY("day", "Today"),
    WEEK("week", "This week"),
    MONTH("month", "This month"),
    YEAR("year", "This year"),
    ALL("all", "All time"),
}

enum class CommentSort(val param: String, val label: String) {
    BEST("confidence", "Best"),
    TOP("top", "Top"),
    NEW("new", "New"),
    OLD("old", "Old"),
    CONTROVERSIAL("controversial", "Controversial"),
}

/** Where a list of posts comes from. */
sealed interface FeedRef {
    val key: String
    val title: String

    data object Popular : FeedRef {
        override val key = "popular"
        override val title = "Popular"
    }

    data object All : FeedRef {
        override val key = "all"
        override val title = "All"
    }

    data class Sub(val name: String) : FeedRef {
        override val key = "r/" + name.lowercase()
        override val title = "r/$name"
    }

    /** Several communities read as one feed. Stored only on this phone. */
    data class Custom(val label: String, val communities: List<String>) : FeedRef {
        override val key = "custom/" + communities.map { it.lowercase() }.sorted().joinToString("+")
        override val title = label
    }

    data class Search(val query: String, val community: String? = null) : FeedRef {
        override val key = "search/" + (community?.lowercase() ?: "") + "/" + query.trim().lowercase()
        override val title = "\u201C$query\u201D"
    }
}
