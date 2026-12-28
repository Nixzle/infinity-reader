package app.infinityreader

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import app.infinityreader.core.AppSettings
import app.infinityreader.core.Backup
import app.infinityreader.core.ContentProvider
import app.infinityreader.core.DiskCache
import app.infinityreader.core.FeedPager
import app.infinityreader.core.FeedRef
import app.infinityreader.core.FeedState
import app.infinityreader.core.FilterRules
import app.infinityreader.core.LibraryData
import app.infinityreader.core.ListingProvider
import app.infinityreader.core.LocalStore
import app.infinityreader.core.Post
import app.infinityreader.core.ProviderException
import app.infinityreader.core.ResilientSource
import app.infinityreader.core.SampleSource
import app.infinityreader.core.Sort
import app.infinityreader.core.TimeRange
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.ImageDecoderDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ReaderApp : Application(), ImageLoaderFactory {
    val data: AppData by lazy { AppData(this) }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            add(SampleImages.Factory())
            add(ImageDecoderDecoder.Factory())
        }
        .crossfade(120)
        .build()
}

/** Everything the screens share. It lives as long as the app process, so turning the phone loses nothing. */
class AppData(private val app: Application) {
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = LocalStore(File(app.filesDir, "store"))
    private val cache = DiskCache(File(app.cacheDir, "listings"))

    private val settingsState = MutableStateFlow(store.loadSettings())
    val settings: StateFlow<AppSettings> = settingsState.asStateFlow()

    private val libraryState = MutableStateFlow(store.loadLibrary())
    val library: StateFlow<LibraryData> = libraryState.asStateFlow()

    /** The only line to change when an approved source of posts exists. */
    val provider: ContentProvider = ListingProvider("sample", "Sample posts", isSample = true, source = ResilientSource(SampleSource(), cache, sleep = { delay(it) }))

    private val saves = Channel<Unit>(Channel.CONFLATED)

    init {
        io.launch {
            for (signal in saves) {
                delay(250)
                write()
            }
        }
    }

    fun change(edit: (AppSettings) -> AppSettings) {
        settingsState.update { edit(it).normalised() }
        saves.trySend(Unit)
    }

    fun edit(edit: (LibraryData) -> LibraryData) {
        libraryState.update(edit)
        saves.trySend(Unit)
    }

    /** Called when the app leaves the screen, since the system may stop it at any time after that. */
    fun flush() {
        io.launch { write() }
    }

    private fun write() {
        // A full disk must not stop the app. The next change tries again.
        runCatching {
            store.save(settingsState.value)
            store.save(libraryState.value)
        }
    }

    suspend fun backup(password: CharArray): ByteArray = withContext(Dispatchers.Default) {
        Backup.seal(Backup.Contents(settings.value, library.value), password)
    }

    suspend fun restore(bytes: ByteArray, password: CharArray) {
        val c = withContext(Dispatchers.Default) { Backup.open(bytes, password) }
        settingsState.value = c.settings
        libraryState.value = c.library
        feeds.clear()
        saves.trySend(Unit)
    }

    fun clearCache() {
        io.launch { cache.clear() }
    }

    fun eraseEverything() {
        settingsState.value = AppSettings()
        libraryState.value = LibraryData()
        feeds.clear()
        posts.clear()
        io.launch {
            store.clear()
            cache.clear()
        }
    }

    // --- Reader ---

    private val feeds = LinkedHashMap<String, FeedSession>()
    private val posts = LinkedHashMap<String, Post>()

    /** Open feeds keep their posts while the person is reading a thread or on another tab. */
    fun feed(ref: FeedRef, sort: Sort, time: TimeRange): FeedSession {
        val key = ref.key + "/" + sort.name + if (sort.usesTime) "/" + time.name else ""
        // A feed loaded under other filters is out of date, however recent it is.
        val rules = settings.value.filters
        val found = feeds.remove(key)?.takeIf { it.rules == rules } ?: FeedSession(key, ref, sort, time, rules)
        feeds[key] = found
        while (feeds.size > 6) feeds.remove(feeds.keys.first())
        return found
    }

    fun forgetFeeds() = feeds.clear()

    fun remember(p: Post) {
        posts[p.id] = p
        while (posts.size > 300) posts.remove(posts.keys.first())
    }

    fun post(id: String): Post? = posts[id]

    private val meteredState = MutableStateFlow(true)

    /** Whether the phone is on a connection that may cost money. Follows the phone as it moves between networks. */
    val metered: StateFlow<Boolean> = meteredState.asStateFlow()

    init {
        runCatching {
            val networks = app.getSystemService(ConnectivityManager::class.java)!!
            meteredState.value = networks.isActiveNetworkMetered
            networks.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, now: NetworkCapabilities) {
                    meteredState.value = !now.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                }

                override fun onLost(network: Network) {
                    meteredState.value = true
                }
            })
        }
    }

    inner class FeedSession(val key: String, val ref: FeedRef, sort: Sort, time: TimeRange, val rules: FilterRules) {
        private val sortBy = sort
        private val range = time
        private var pager = newPager()
        private var job: Job? = null

        val state = MutableStateFlow(FeedState())
        val loading = MutableStateFlow(false)

        /** True only while a pull to refresh is under way, not while more posts load at the end. */
        val refreshing = MutableStateFlow(false)
        val error = MutableStateFlow<ProviderException?>(null)

        private fun newPager(): FeedPager {
            val lib = library.value
            return FeedPager(provider, ref, sortBy, range, rules, lib.read, lib.hidden)
        }

        fun more() {
            if (job?.isActive == true || state.value.reachedEnd) return
            load(state.value)
        }

        fun refresh() {
            job?.cancel()
            pager = newPager()
            refreshing.value = true
            load(FeedState())
        }

        fun drop(id: String) = state.update { s -> s.copy(posts = s.posts.filterNot { it.id == id }) }

        fun putBack(post: Post, index: Int) = state.update { s ->
            if (s.posts.any { it.id == post.id }) s else s.copy(posts = s.posts.toMutableList().apply { add(index.coerceIn(0, size), post) })
        }

        private fun load(from: FeedState) {
            loading.value = true
            error.value = null
            job = main.launch {
                try {
                    val next = withContext(Dispatchers.Default) { pager.next(from) }
                    next.posts.forEach(::remember)
                    state.value = next
                } catch (e: ProviderException) {
                    error.value = e
                } finally {
                    refreshing.value = false
                    loading.value = false
                }
            }
        }
    }
}

internal val canUseDynamicColour: Boolean get() = Build.VERSION.SDK_INT >= 31
