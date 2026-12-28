package app.infinityreader.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.infinityreader.AppData
import app.infinityreader.core.Comment
import app.infinityreader.core.CommentRow
import app.infinityreader.core.CommentSort
import app.infinityreader.core.CommentTree
import app.infinityreader.core.LibraryEdits
import app.infinityreader.core.Markdown
import app.infinityreader.core.MoreComments
import app.infinityreader.core.Post
import app.infinityreader.core.PostType
import app.infinityreader.core.ProviderException
import app.infinityreader.core.SwipeAction
import app.infinityreader.core.Thread
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ReaderThreadScreen(data: AppData, postId: String, onBack: (() -> Unit)?, onMedia: (Post, Int) -> Unit, onCommunity: (String) -> Unit, onLink: (String) -> Unit) {
    val settings by data.settings.collectAsStateWithLifecycle()
    val library by data.library.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val look = LocalLook.current
    val scope = rememberCoroutineScope()
    var thread by remember(postId) { mutableStateOf<Thread?>(null) }
    var error by remember(postId) { mutableStateOf<ProviderException?>(null) }
    var attempt by remember(postId) { mutableIntStateOf(0) }
    var collapsed by rememberSaveable(postId, stateSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })) { mutableStateOf(emptySet<String>()) }
    var opened by rememberSaveable(postId) { mutableStateOf(false) }
    var finding by rememberSaveable(postId) { mutableStateOf(false) }
    var query by rememberSaveable(postId) { mutableStateOf("") }
    var hit by rememberSaveable(postId) { mutableIntStateOf(0) }
    val list = rememberLazyListState()

    LaunchedEffect(postId, attempt) {
        error = null
        try {
            val t = withContext(Dispatchers.Default) { data.provider.thread(postId, CommentSort.BEST) }
            data.remember(t.post)
            if (!opened) {
                opened = true
                if (settings.collapseReplies) collapsed = CommentTree.topLevelIds(t.comments)
            }
            thread = t
        } catch (e: ProviderException) {
            error = e
        }
    }

    val post = thread?.post ?: data.post(postId)
    val comments = remember(thread, settings.commentSort) { thread?.let { CommentTree.sort(it.comments, settings.commentSort) }.orEmpty() }
    val rows = remember(comments, collapsed) { CommentTree.flatten(comments, collapsed) }
    val hits = remember(comments, query, finding) { if (finding) CommentTree.search(comments, query) else emptyList() }
    val current = hits.getOrNull(hit.coerceIn(0, (hits.size - 1).coerceAtLeast(0)))

    suspend fun goTo(row: Int) = if (look.motion) list.animateScrollToItem(row + 1) else list.scrollToItem(row + 1)
    /** The comment at the top of the screen. Item 0 is the post. */
    fun here() = list.firstVisibleItemIndex - 1
    fun toggle(id: String) { look.buzz(); collapsed = if (id in collapsed) collapsed - id else collapsed + id }

    LaunchedEffect(current) {
        val id = current ?: return@LaunchedEffect
        val shut = CommentTree.ancestors(comments, id).filter { it in collapsed }
        if (shut.isNotEmpty()) collapsed = collapsed - shut.toSet()
        CommentTree.flatten(comments, collapsed).indexOfFirst { it.node.id == id }.takeIf { it >= 0 }?.let { goTo(it) }
    }
    BackHandler(finding) { finding = false; query = "" }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).imePadding()) {
        if (finding) Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it; hit = 0 }, Modifier.weight(1f), singleLine = true, label = { Text("Search comments") }, supportingText = { Text(if (query.isBlank()) "By word or person" else if (hits.isEmpty()) "Not found" else "${hit + 1} of ${hits.size}") })
            IconAction(Icons.Up, "Previous match", enabled = hits.isNotEmpty()) { hit = (hit - 1 + hits.size) % hits.size }
            IconAction(Icons.Down, "Next match", enabled = hits.isNotEmpty()) { hit = (hit + 1) % hits.size }
            IconAction(Icons.Close, "Close search") { finding = false; query = "" }
        } else ScreenBar(post?.let { "r/${it.community}" } ?: "Post", onBack) {
            IconAction(Icons.Search, "Search comments", enabled = thread != null) { finding = true }
            if (post != null) {
                val saved = library.saved.any { it.id == post.id }
                IconAction(if (saved) Icons.BookmarkFilled else Icons.Bookmark, if (saved) "Remove from saved" else "Save") { look.buzz(); data.edit { LibraryEdits.toggleSaved(it, post.saved()) } }
                IconAction(Icons.Share, "Share") { shareLink(context, post.address(), post.title, look.settings.cleanLinks) }
            }
        }
        Box(Modifier.weight(1f)) {
            val failed = error
            if (post == null && failed != null) explain(failed).let { (t, b) -> Message(Icons.Comment, t, b, action = "Try again", onAction = { attempt++ }) }
            else if (post == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
            else {
                LazyColumn(Modifier.fillMaxSize().testTag("thread"), state = list) {
                    item(key = "post") { PostHead(post, settings.commentSort, { s -> data.change { it.copy(commentSort = s) } }, onMedia, onCommunity, onLink) }
                    if (thread == null) item(key = "wait") {
                        Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                            if (failed == null) CircularProgressIndicator() else explain(failed).let { (t, b) -> Message(Icons.Comment, t, b, Modifier, "Try again") { attempt++ } }
                        }
                    }
                    itemsIndexed(rows, key = { _, r -> r.node.id }, contentType = { _, r -> r.node is Comment }) { _, r ->
                        when (val n = r.node) {
                            is Comment -> SwipeRow(settings.commentSwipeStart, settings.commentSwipeEnd, { a ->
                                when (a) {
                                    SwipeAction.COLLAPSE -> toggle(n.id)
                                    SwipeAction.COPY -> copyText(context, "Comment", n.body)
                                    SwipeAction.SHARE -> shareLink(context, post.address(), post.title, look.settings.cleanLinks)
                                    else -> Unit
                                }
                            }) { CommentView(r, n, n.id == current, { toggle(n.id) }, onLink) }
                            is MoreComments -> Text("${n.count} more replies are not in the sample", Modifier.fillMaxWidth().rail(n.depth, look).padding(vertical = 10.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item(key = "end") { Spacer(Modifier.size(96.dp).navigationBarsPadding()) }
                }
                if (rows.isNotEmpty()) Surface(Modifier.align(if (settings.oneHanded) Alignment.BottomCenter else Alignment.BottomEnd).navigationBarsPadding().padding(16.dp), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer, shadowElevation = 3.dp) {
                    Row {
                        IconAction(Icons.Parent, "Parent comment") { scope.launch { CommentTree.parentIndex(rows, here())?.let { look.buzz(); goTo(it) } } }
                        IconAction(Icons.Up, "Previous thread") { scope.launch { look.buzz(); CommentTree.previousTopLevel(rows, here())?.let { goTo(it) } ?: goTo(-1) } }
                        IconAction(Icons.Down, "Next thread") { scope.launch { CommentTree.nextTopLevel(rows, here())?.let { look.buzz(); goTo(it) } } }
                    }
                }
            }
        }
    }
}

@Composable
private fun PostHead(p: Post, sort: CommentSort, onSort: (CommentSort) -> Unit, onMedia: (Post, Int) -> Unit, onCommunity: (String) -> Unit, onLink: (String) -> Unit) {
    val look = LocalLook.current
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(look.gap(10.dp))) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(p.title, style = MaterialTheme.typography.headlineSmall)
            Text("${p.author}  ${age(p.createdAt)}" + if (p.editedAt != null) "  edited" else "", style = MaterialTheme.typography.bodySmall, color = quiet)
            if (p.flair != null || p.isSpoiler) Tags(p)
        }
        when (p.type) {
            PostType.TEXT -> Unit
            PostType.LINK -> Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClickLabel = "Open link") { onLink(p.url) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Link, null, tint = MaterialTheme.colorScheme.primary)
                Text(p.domain, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyLarge)
                Icon(Icons.Outside, null, tint = quiet)
            }
            else -> p.images.firstOrNull()?.let { i ->
                Box(Modifier.fillMaxWidth().aspectRatio((p.video?.aspectRatio ?: i.aspectRatio).coerceIn(0.7f, 2.4f)).clickable(onClickLabel = "View full screen") { onMedia(p, 0) }) {
                    AsyncImage(i.url, i.caption ?: "Picture", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    if (p.type == PostType.VIDEO) Box(Modifier.align(Alignment.Center).size(56.dp).clip(MaterialTheme.shapes.extraLarge).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) { Icon(Icons.Play, "Play", tint = Color.White) }
                    if (p.images.size > 1) Text("1 of ${p.images.size}", Modifier.align(Alignment.BottomEnd).padding(12.dp).clip(MaterialTheme.shapes.small).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium, color = Color.White)
                }
            }
        }
        if (p.body.isNotBlank()) SelectionContainer(Modifier.padding(horizontal = 20.dp)) { MarkdownView(p.body, onLink = onLink) }
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${shortCount(p.score)} points  ${shortCount(p.commentCount)} comments", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = quiet)
            var open by remember { mutableStateOf(false) }
            Box {
                Row(Modifier.clip(MaterialTheme.shapes.medium).clickable(onClickLabel = "Sort comments") { open = true }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Sort, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(sort.label, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                DropdownMenu(open, { open = false }) { CommentSort.entries.forEach { s -> DropdownMenuItem({ Text(s.label) }, { open = false; onSort(s) }) } }
            }
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
    }
}

/** One line per level of reply, each in its own colour, so a reply can be traced back to what it answers. */
@Composable
private fun Modifier.rail(depth: Int, look: Look): Modifier {
    val step = look.settings.commentIndent.dp
    val plain = MaterialTheme.colorScheme.outlineVariant
    // Deep threads stop moving right after eight levels, so the text never becomes a thin column.
    val shown = depth.coerceAtMost(8)
    return drawBehind {
        for (i in 1..shown) {
            val x = 20.dp.toPx() + step.toPx() * (i - 1) + 1.dp.toPx()
            val c = if (look.settings.colouredThreadLines) look.threads[(i - 1) % look.threads.size] else plain
            drawLine(c.copy(alpha = if (i == shown) 1f else 0.45f), Offset(x, 0f), Offset(x, size.height), 2.dp.toPx(), StrokeCap.Butt)
        }
    }.padding(start = 20.dp + step * shown + if (shown > 0) 4.dp else 0.dp, end = 20.dp)
}

@Composable
private fun CommentView(row: CommentRow, c: Comment, isHit: Boolean, onToggle: () -> Unit, onLink: (String) -> Unit) {
    val look = LocalLook.current
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.fillMaxWidth().background(if (isHit) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
            .clickable(onClickLabel = if (row.isCollapsed) "Show replies" else "Hide replies", onClick = onToggle)
            .semantics { stateDescription = "Level ${c.depth + 1}" + if (row.isCollapsed) ", closed" else "" }
            .rail(c.depth, look).padding(vertical = look.gap(9.dp)),
        verticalArrangement = Arrangement.spacedBy(look.gap(4.dp)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val special = c.isSubmitter || c.distinguished != null
            Text(c.author, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = if (special) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            if (c.isSubmitter) Text("  author", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            if (c.distinguished != null) Text("  moderator", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text("  ${c.score?.let(::shortCount) ?: "score hidden"}  ${age(c.createdAt)}", Modifier.weight(1f).semantics { contentDescription = "${c.score?.let { "$it points" } ?: "Score hidden"}, ${spokenAge(c.createdAt)}" }, style = MaterialTheme.typography.bodySmall, color = quiet)
            if (row.isCollapsed) Text(if (row.hiddenCount > 0) "+${row.hiddenCount}" else "closed", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
        }
        if (row.isCollapsed) Text(remember(c.body) { Markdown.plain(c.body) }, style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        else MarkdownView(c.body, style = MaterialTheme.typography.bodyMedium, onLink = onLink)
    }
}
