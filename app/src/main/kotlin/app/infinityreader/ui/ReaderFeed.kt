package app.infinityreader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.infinityreader.AppData
import app.infinityreader.core.Autoplay
import app.infinityreader.core.FeedLayout
import app.infinityreader.core.FeedRef
import app.infinityreader.core.HideReason
import app.infinityreader.core.LibraryEdits
import app.infinityreader.core.Links
import app.infinityreader.core.Markdown
import app.infinityreader.core.Post
import app.infinityreader.core.PostType
import app.infinityreader.core.ProviderException
import app.infinityreader.core.SampleSource
import app.infinityreader.core.SavedItem
import app.infinityreader.core.Sort
import app.infinityreader.core.SwipeAction
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.flow.distinctUntilChanged

/** Sample posts are not on Reddit, so their links point at a reserved example address instead. */
fun Post.address(): String = if (SampleSource.isSampleId(id)) "https://example.com/sample/$id" else Links.webUrl(this)

fun Post.saved(at: Long = System.currentTimeMillis()) = SavedItem(id, title, address(), community, at)

fun explain(e: ProviderException): Pair<String, String> = when (e) {
    is ProviderException.Offline -> "No connection" to "Check your connection, then try again."
    is ProviderException.RateLimited -> "Asked to slow down" to "Wait ${(e.retryAfterMillis / 1000).coerceAtLeast(1)} seconds, then try again."
    is ProviderException.NotFound -> "Not found" to "It may have been removed, or the name may be different."
    is ProviderException.Forbidden -> "Not available" to e.message.orEmpty()
    is ProviderException.Malformed -> "Could not read the answer" to "The service sent something unexpected. Try again."
    is ProviderException.Server -> "The service has a problem" to "It answered with error ${e.status}. Try again in a while."
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderFeedScreen(data: AppData, ref: FeedRef, onBack: (() -> Unit)?, onPost: (Post) -> Unit, onMedia: (Post, Int) -> Unit, onCommunity: (String) -> Unit, onLive: (String) -> Unit) {
    val settings by data.settings.collectAsStateWithLifecycle()
    val library by data.library.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val look = LocalLook.current
    val session = remember(ref.key, settings.feedSort, settings.feedTime, settings.filters) { data.feed(ref, settings.feedSort, settings.feedTime) }
    val state by session.state.collectAsStateWithLifecycle()
    val loading by session.loading.collectAsStateWithLifecycle()
    val refreshing by session.refreshing.collectAsStateWithLifecycle()
    val error by session.error.collectAsStateWithLifecycle()
    var undo by remember { mutableStateOf<Pair<Post, Int>?>(null) }

    LaunchedEffect(session) { if (session.state.value.posts.isEmpty()) session.refresh() }

    fun act(post: Post, action: SwipeAction) {
        when (action) {
            SwipeAction.SAVE -> data.edit { LibraryEdits.toggleSaved(it, post.saved()) }
            SwipeAction.HIDE -> { undo = post to state.posts.indexOfFirst { it.id == post.id }; data.edit { LibraryEdits.hide(it, post.id, true) }; session.drop(post.id) }
            SwipeAction.SHARE -> shareLink(context, post.address(), post.title, look.settings.cleanLinks)
            SwipeAction.OPEN_LIVE -> if (data.provider.isSample) toast(context, "Sample posts are not on Reddit") else onLive(post.address())
            else -> Unit
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenBar(ref.title, onBack) {
            SortMenu(settings.feedSort) { s -> data.change { it.copy(feedSort = s) } }
            LayoutMenu(settings.layout) { l -> data.change { it.copy(layout = l) } }
        }
        if (data.provider.isSample) Text(
            "Sample posts, not real Reddit", Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 20.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        if (state.stale) Text("Showing what was saved earlier", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.weight(1f)) {
            val failed = error
            when {
                state.posts.isEmpty() && failed != null -> explain(failed).let { (t, b) -> Message(Icons.Reader, t, b, action = "Try again", onAction = session::refresh) }
                state.posts.isEmpty() && state.reachedEnd && !loading -> Message(Icons.Filter, "Nothing to show", if (state.hiddenTotal > 0) "Your filters hid all ${state.hiddenTotal} posts here." else "There are no posts here yet.")
                state.posts.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                else -> PullToRefreshBox(isRefreshing = refreshing, onRefresh = session::refresh) {
                    val open: (Post) -> Unit = { p -> data.edit { LibraryEdits.opened(it, p.saved(), settings.keepHistory) }; onPost(p) }
                    when (settings.layout) {
                        FeedLayout.GALLERY -> GalleryFeed(state.posts, session::more, open, onMedia)
                        FeedLayout.IMMERSIVE -> ImmersiveFeed(state.posts, data, session::more, open, onMedia)
                        else -> ListFeed(data, session, state.posts, library.read, library.saved.mapTo(HashSet()) { it.id }, open, onMedia, onCommunity, ::act) {
                            FeedFoot(loading, state.reachedEnd, error, state.hidden, session::more)
                        }
                    }
                }
            }
            undo?.let { (post, at) ->
                Surface(Modifier.align(Alignment.BottomCenter).padding(16.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.inverseSurface) {
                    Row(Modifier.padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Post hidden", color = MaterialTheme.colorScheme.inverseOnSurface)
                        TextButton({ data.edit { LibraryEdits.hide(it, post.id, false) }; session.putBack(post, at); undo = null }) { Text("Undo", color = MaterialTheme.colorScheme.inverseOnSurface) }
                    }
                }
                LaunchedEffect(post.id) { kotlinx.coroutines.delay(6000); undo = null }
            }
        }
    }
}

@Composable
private fun FeedFoot(loading: Boolean, end: Boolean, error: ProviderException?, hidden: Map<HideReason, Int>, onMore: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (loading) CircularProgressIndicator()
        else if (error != null) {
            Text(explain(error).first, style = MaterialTheme.typography.bodyMedium)
            TextButton(onMore) { Text("Try again") }
        } else if (end) Text("You have reached the end", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val n = hidden.values.sum()
        if (n > 0 && !loading) Text("$n hidden by your filters", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SortMenu(sort: Sort, onPick: (Sort) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    IconAction(Icons.Sort, "Sort: ${sort.label}") { open = true }
    DropdownMenu(open, { open = false }) { Sort.entries.forEach { s -> DropdownMenuItem({ Text(s.label) }, { open = false; onPick(s) }, trailingIcon = { if (s == sort) Icon(Icons.Check, "Selected") }) } }
}

@Composable
private fun LayoutMenu(layout: FeedLayout, onPick: (FeedLayout) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    IconAction(Icons.Pictures, "Layout: ${layout.label}") { open = true }
    DropdownMenu(open, { open = false }) { FeedLayout.entries.forEach { l -> DropdownMenuItem({ Text(l.label) }, { open = false; onPick(l) }, trailingIcon = { if (l == layout) Icon(Icons.Check, "Selected") }) } }
}

@Composable
private fun ListFeed(
    data: AppData, session: AppData.FeedSession, posts: List<Post>, read: Set<String>, saved: Set<String>, onOpen: (Post) -> Unit, onMedia: (Post, Int) -> Unit,
    onCommunity: (String) -> Unit, onAct: (Post, SwipeAction) -> Unit, foot: @Composable () -> Unit,
) {
    val look = LocalLook.current
    val s = look.settings
    val context = LocalContext.current
    val list = rememberLazyListState()

    // Go back to the post that was at the top last time, if it is still in the first pages.
    LaunchedEffect(session) {
        val place = if (s.rememberScroll) data.library.value.scroll[session.key] else null
        val at = place?.let { p -> posts.indexOfFirst { it.id == p.substringBefore(':') } } ?: -1
        if (at > 0) list.scrollToItem(at, place!!.substringAfter(':').toIntOrNull() ?: 0)
        snapshotFlow { if (list.isScrollInProgress) null else list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.distinctUntilChanged().collect { spot ->
            val post = spot?.let { session.state.value.posts.getOrNull(it.first) } ?: return@collect
            if (s.rememberScroll) data.edit { LibraryEdits.rememberScroll(it, session.key, "${post.id}:${spot.second}") }
        }
    }
    LaunchedEffect(list, session) { snapshotFlow { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to list.layoutInfo.totalItemsCount }.collect { (last, total) -> if (total > 0 && last >= total - 7) session.more() } }
    // Fetch the next few pictures before they scroll into view.
    LaunchedEffect(list, posts) {
        if (!s.preloadMedia || s.dataSaver) return@LaunchedEffect
        snapshotFlow { list.firstVisibleItemIndex }.distinctUntilChanged().collect { first ->
            for (i in first + 3..first + 6) posts.getOrNull(i)?.images?.firstOrNull()?.url?.takeIf { it.isNotEmpty() }?.let { context.imageLoader.enqueue(ImageRequest.Builder(context).data(it).size(720).build()) }
        }
    }
    val playing by remember(posts) {
        derivedStateOf {
            val info = list.layoutInfo
            info.visibleItemsInfo.firstOrNull { v -> posts.getOrNull(v.index)?.video != null && v.offset > -v.size / 3 && v.offset + v.size * 2 / 3 < info.viewportEndOffset }?.let { posts[it.index].id }
        }
    }
    val metered by data.metered.collectAsStateWithLifecycle()
    val mayPlay = !s.dataSaver && (s.autoplay == Autoplay.ALWAYS || (s.autoplay == Autoplay.WIFI && !metered))
    LazyColumn(Modifier.fillMaxSize().testTag("feed"), state = list, contentPadding = PaddingValues(bottom = 12.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())) {
        itemsIndexed(posts, key = { _, p -> p.id }, contentType = { _, p -> p.type }) { _, p ->
            SwipeRow(s.postSwipeStart, s.postSwipeEnd, { onAct(p, it) }) {
                if (s.layout == FeedLayout.COMPACT) CompactPost(p, p.id in read, p.id in saved, onOpen, onMedia)
                else CardPost(p, p.id in read, p.id in saved, mayPlay && playing == p.id, onOpen, onMedia, onCommunity) { onAct(p, SwipeAction.SAVE) }
            }
        }
        item(key = "foot") { foot() }
    }
}

private fun Post.spoken(read: Boolean): String = buildString {
    append(title).append(". ")
    if (isPinned) append("Pinned. ")
    if (isSpoiler) append("Spoiler. ")
    append(typeName(type).removeSuffix("s")).append(" in r/").append(community).append(", ").append(spokenAge(createdAt)).append(". ")
    append(score).append(" points, ").append(commentCount).append(" comments.")
    if (read) append(" Already opened.")
}

@Composable
private fun Meta(p: Post, onCommunity: ((String) -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        Text("r/${p.community}", (if (onCommunity != null) Modifier.clip(MaterialTheme.shapes.small).clickable(onClickLabel = "Open community", role = Role.Button) { onCommunity(p.community) } else Modifier).padding(vertical = 4.dp),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1)
        Text("  ${p.author}  ${age(p.createdAt)}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (p.isPinned) Icon(Icons.PinFilled, "Pinned", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.secondary)
        if (p.isLocked) Icon(Icons.Lock, "Locked", Modifier.size(16.dp), tint = quiet)
    }
}

@Composable
private fun CardPost(p: Post, read: Boolean, saved: Boolean, play: Boolean, onOpen: (Post) -> Unit, onMedia: (Post, Int) -> Unit, onCommunity: (String) -> Unit, onSave: () -> Unit) {
    val look = LocalLook.current
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).clickable(role = Role.Button) { onOpen(p) }.semantics { contentDescription = p.spoken(read) }.padding(top = look.gap(10.dp))) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(look.gap(4.dp))) {
            Meta(p, onCommunity)
            Text(p.title, style = MaterialTheme.typography.titleMedium, color = if (read) quiet else MaterialTheme.colorScheme.onSurface)
            if (p.flair != null || p.isSpoiler) Tags(p)
            if (p.type == PostType.TEXT && p.body.isNotBlank() && !p.isSpoiler) {
                val preview = remember(p.body) { Markdown.plain(p.body.take(600)) }
                Text(preview, style = MaterialTheme.typography.bodyMedium, color = quiet, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        if (p.type != PostType.TEXT) {
            Spacer(Modifier.height(look.gap(10.dp)))
            PostMedia(p, play, onMedia, onOpen)
        }
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Count(Icons.Score, p.score, quiet)
            Spacer(Modifier.size(18.dp))
            Count(Icons.Comment, p.commentCount, quiet)
            Spacer(Modifier.weight(1f))
            IconAction(if (saved) Icons.BookmarkFilled else Icons.Bookmark, if (saved) "Remove from saved" else "Save", tint = if (saved) MaterialTheme.colorScheme.primary else quiet) { look.buzz(); onSave() }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
    }
}

@Composable
private fun Count(icon: androidx.compose.ui.graphics.vector.ImageVector, n: Int, tint: Color) = Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(18.dp), tint = tint)
    Text(shortCount(n), Modifier.padding(start = 5.dp), style = MaterialTheme.typography.labelLarge, color = tint)
}

@Composable
fun Tags(p: Post) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    @Composable fun tag(text: String, back: Color, front: Color) = Text(text, Modifier.clip(MaterialTheme.shapes.small).background(back).padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium, color = front)
    if (p.isSpoiler) tag("Spoiler", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
    p.flair?.let { tag(it, MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun PostMedia(p: Post, play: Boolean, onMedia: (Post, Int) -> Unit, onOpen: (Post) -> Unit) {
    val picture = p.images.firstOrNull()
    when (p.type) {
        PostType.LINK -> Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClickLabel = "Open post") { onOpen(p) }, verticalAlignment = Alignment.CenterVertically) {
            if (picture != null) AsyncImage(picture.url, null, Modifier.size(84.dp), contentScale = ContentScale.Crop)
            Icon(Icons.Link, null, Modifier.padding(start = 14.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Text(p.domain, Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PostType.VIDEO -> Box(Modifier.fillMaxWidth().aspectRatio(p.video!!.aspectRatio.coerceIn(0.7f, 2.4f)).clickable(onClickLabel = "Play video") { onMedia(p, 0) }) {
            AsyncImage(picture?.url, "Video", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (play) FeedVideo(p.video!!, Modifier.fillMaxSize())
            else Box(Modifier.align(Alignment.Center).size(56.dp).clip(MaterialTheme.shapes.extraLarge).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) { Icon(Icons.Play, null, tint = Color.White) }
        }
        else -> if (picture != null) Box(Modifier.fillMaxWidth().aspectRatio(picture.aspectRatio.coerceIn(0.75f, 2.4f)).clickable(onClickLabel = "View full screen") { onMedia(p, 0) }) {
            AsyncImage(picture.url, picture.caption ?: "Picture", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            val badge = when { p.images.size > 1 -> "1 of ${p.images.size}"; p.type == PostType.GIF -> "GIF"; else -> null }
            if (badge != null) Text(badge, Modifier.align(Alignment.BottomEnd).padding(12.dp).clip(MaterialTheme.shapes.small).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium, color = Color.White)
        }
    }
}

@Composable
private fun CompactPost(p: Post, read: Boolean, saved: Boolean, onOpen: (Post) -> Unit, onMedia: (Post, Int) -> Unit) {
    val look = LocalLook.current
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).clickable(role = Role.Button) { onOpen(p) }.semantics { contentDescription = p.spoken(read) }.heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = look.gap(8.dp)), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(p.title, style = MaterialTheme.typography.titleSmall, color = if (read) quiet else MaterialTheme.colorScheme.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text("r/${p.community}  ${shortCount(p.score)} points  ${shortCount(p.commentCount)} comments  ${age(p.createdAt)}" + if (saved) "  Saved" else "", style = MaterialTheme.typography.bodySmall, color = quiet)
        }
        val picture = p.images.firstOrNull { it.url.isNotEmpty() }
        if (picture != null) Box(Modifier.padding(start = 12.dp).size(60.dp).clip(MaterialTheme.shapes.small).clickable(onClickLabel = "View full screen") { if (p.type == PostType.LINK) onOpen(p) else onMedia(p, 0) }) {
            AsyncImage(picture.url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (p.type == PostType.VIDEO) Icon(Icons.Play, "Video", Modifier.align(Alignment.Center), tint = Color.White)
        }
    }
}

@Composable
private fun GalleryFeed(posts: List<Post>, onMore: () -> Unit, onOpen: (Post) -> Unit, onMedia: (Post, Int) -> Unit) {
    val visual = remember(posts) { posts.filter { p -> p.type != PostType.LINK && p.images.any { it.url.isNotEmpty() } } }
    LaunchedEffect(visual.size, posts.size) { if (visual.size < 12) onMore() }
    LazyVerticalStaggeredGrid(StaggeredGridCells.Adaptive(160.dp), Modifier.fillMaxSize().testTag("gallery"), contentPadding = PaddingValues(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalItemSpacing = 4.dp) {
        itemsIndexed(visual, key = { _, p -> p.id }) { i, p ->
            if (i >= visual.size - 6) LaunchedEffect(visual.size) { onMore() }
            Box(Modifier.fillMaxWidth().aspectRatio(p.images.first().aspectRatio.coerceIn(0.6f, 1.8f)).clip(MaterialTheme.shapes.small).clickable(onClickLabel = "View full screen") { onMedia(p, 0) }.semantics { contentDescription = p.spoken(false) }) {
                AsyncImage(p.images.first().url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))).clickable(onClickLabel = "Open post") { onOpen(p) }.padding(10.dp, 26.dp, 10.dp, 10.dp)) {
                    Text(p.title, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun ImmersiveFeed(posts: List<Post>, data: AppData, onMore: () -> Unit, onOpen: (Post) -> Unit, onMedia: (Post, Int) -> Unit) {
    val s = LocalLook.current.settings
    val pager = rememberPagerState { posts.size }
    LaunchedEffect(pager.currentPage, posts.size) { if (pager.currentPage >= posts.size - 4) onMore() }
    val metered by data.metered.collectAsStateWithLifecycle()
    val mayPlay = !s.dataSaver && (s.autoplay == Autoplay.ALWAYS || (s.autoplay == Autoplay.WIFI && !metered))
    VerticalPager(pager, Modifier.fillMaxSize().testTag("immersive"), key = { posts[it].id }) { i ->
        val p = posts[i]
        val picture = p.images.firstOrNull { it.url.isNotEmpty() }
        Box(Modifier.fillMaxSize().background(Color.Black).clickable(role = Role.Button) { if (p.type == PostType.TEXT || p.type == PostType.LINK) onOpen(p) else onMedia(p, 0) }.semantics { contentDescription = p.spoken(false) }) {
            if (p.video != null && mayPlay && pager.settledPage == i) FeedVideo(p.video!!, Modifier.align(Alignment.Center).fillMaxWidth().aspectRatio(p.video!!.aspectRatio))
            else if (picture != null) AsyncImage(picture.url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)))).clickable(onClickLabel = "Open post") { onOpen(p) }.padding(20.dp, 60.dp, 20.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("r/${p.community}", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
                Text(p.title, style = MaterialTheme.typography.titleLarge, color = Color.White)
                if (p.type == PostType.TEXT && !p.isSpoiler) Text(remember(p.body) { Markdown.plain(p.body.take(900)) }, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f), maxLines = 12, overflow = TextOverflow.Ellipsis)
                Text("${shortCount(p.score)} points  ${shortCount(p.commentCount)} comments", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
            }
        }
    }
}
