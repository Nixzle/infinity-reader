package app.infinityreader.core

/** Things a content source may or may not be able to do. The interface asks before it shows a control. */
enum class Capability { FEEDS, THREADS, SEARCH_POSTS, SEARCH_COMMUNITIES, MEDIA }

/**
 * The one door between the app and any source of posts.
 *
 * A future approved Reddit integration is a new implementation of this interface. No screen, filter,
 * cache or setting knows which implementation it is talking to.
 */
interface ContentProvider {
    val id: String
    val displayName: String

    /** True when the content is invented for testing. The interface labels it. */
    val isSample: Boolean
    val capabilities: Set<Capability>

    suspend fun feed(ref: FeedRef, sort: Sort, time: TimeRange, after: String?, limit: Int = 25): Page<Post>
    suspend fun thread(postId: String, sort: CommentSort): Thread
    suspend fun communities(query: String): List<Community>
}

sealed class ProviderException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Offline(cause: Throwable? = null) : ProviderException("No connection", cause)
    class RateLimited(val retryAfterMillis: Long) : ProviderException("Asked to slow down")
    class NotFound(what: String) : ProviderException("$what was not found")
    class Forbidden(message: String) : ProviderException(message)
    class Malformed(cause: Throwable? = null) : ProviderException("The response could not be read", cause)
    class Server(val status: Int) : ProviderException("The service answered with an error ($status)")

    val isTransient: Boolean get() = this is Offline || this is RateLimited || (this is Server && status >= 500)
}

fun interface Clock {
    fun now(): Long

    companion object {
        val System = Clock { java.lang.System.currentTimeMillis() }
    }
}
