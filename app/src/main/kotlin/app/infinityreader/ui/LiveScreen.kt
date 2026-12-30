package app.infinityreader.ui

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.infinityreader.AppData
import app.infinityreader.LiveWeb
import app.infinityreader.RedReader
import app.infinityreader.core.CustomFeed
import app.infinityreader.core.FeedRef
import app.infinityreader.core.LibraryEdits
import app.infinityreader.core.Links
import app.infinityreader.core.ReadIn
import app.infinityreader.core.RedditLink
import app.infinityreader.core.SavedItem
import app.infinityreader.core.Sort
import app.infinityreader.core.TimeRange

/** What the bar should say about the page that is open. */
private fun placeName(url: String, title: String, feeds: List<CustomFeed>): String = when (val l = Links.parseReddit(url)) {
    is RedditLink.ToFeed -> when (val r = l.ref) {
        is FeedRef.Custom -> feeds.firstOrNull { FeedRef.Custom(it.label, it.communities).key == r.key }?.label ?: r.communities.joinToString(" + ")
        else -> r.title
    }
    is RedditLink.ToThread -> l.community?.let { "r/$it" } ?: title.ifBlank { "Post" }
    is RedditLink.ToUser -> "u/${l.name}"
    RedditLink.Front, null -> "Reddit"
    is RedditLink.Other -> title.ifBlank { "Reddit" }
}

@Composable
fun LiveScreen(live: LiveWeb?, unavailable: Boolean, data: AppData, onRetryCreate: () -> Unit, onNewGuest: () -> Unit) {
    if (live == null) {
        // For a moment at the start, and while guest data is being cleared, there is no page yet.
        if (!unavailable) return
        Message(Icons.Loop, "The web view is not available", "Android System WebView may be updating or turned off. Check it in the Play Store, then try again.", action = "Try again", onAction = onRetryCreate)
        return
    }
    val context = LocalContext.current
    val look = LocalLook.current
    val library by data.library.collectAsStateWithLifecycle()
    var choosing by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var finding by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = live.canGoBack) { live.back() }
    BackHandler(enabled = finding) { finding = false; live.find("") }

    val bar: @Composable () -> Unit = {
        if (finding) FindBar(live) { finding = false; live.find("") }
        else LiveBar(live, data, placeName(live.place, live.title, library.feeds), onNewGuest, onChoose = { choosing = true }, onSearch = { searching = true }, onFind = { finding = true })
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).windowInsetsPadding(WindowInsets.statusBars).imePadding()) {
        if (!look.settings.oneHanded) bar()
        if (live.refused) Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Reddit refused this connection. A VPN or shared network can cause it.", Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            TextButton({ openOutside(context, live.place, look.settings.cleanLinks) }) { Text("Browser", color = MaterialTheme.colorScheme.onSecondaryContainer) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // A view is made once per key. Without this, a page made for a new theme would never be shown.
            key(live) { AndroidView(
                factory = { c ->
                    (live.view.parent as? ViewGroup)?.removeView(live.view)
                    FrameLayout(c).apply { addView(live.view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) }
                },
                modifier = Modifier.fillMaxSize().testTag("live"),
                onRelease = { it.removeAllViews() },
            ) }
            if (live.progress < 100) LinearProgressIndicator(progress = { live.progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
            live.failure?.let { why ->
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    Message(Icons.Loop, "Reddit did not open", why, action = "Try again", onAction = { live.reload() })
                }
            }
        }
        if (look.settings.oneHanded) bar()
    }

    // Stops sound and timers in the page while another tab is showing, or the app is in the background.
    LifecycleStartEffect(live) {
        live.view.onResume()
        onStopOrDispose { live.view.onPause() }
    }

    if (choosing) FeedChooser(live.place, data, onDismiss = { choosing = false }) { choosing = false; live.open(it) }
    if (searching) SearchSheet((Links.parseReddit(live.place) as? RedditLink.ToFeed)?.ref as? FeedRef.Sub, onDismiss = { searching = false }) { searching = false; live.open(it) }
    live.pressedImage?.let { image ->
        PictureSheet(onDismiss = { live.pressedImage = null }, onSave = { live.download(image); live.pressedImage = null },
            onShare = { shareLink(context, image, "", look.settings.cleanLinks); live.pressedImage = null }, onCopy = { copyText(context, "Picture link", image); live.pressedImage = null })
    }
}

@Composable
private fun LiveBar(live: LiveWeb, data: AppData, place: String, onNewGuest: () -> Unit, onChoose: () -> Unit, onSearch: () -> Unit, onFind: () -> Unit) {
    val context = LocalContext.current
    val look = LocalLook.current
    val library by data.library.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    val link = remember(live.place) { Links.parseReddit(live.place) }
    val thread = link as? RedditLink.ToThread
    val sub = (link as? RedditLink.ToFeed)?.ref as? FeedRef.Sub ?: thread?.community?.let { FeedRef.Sub(it) }
    val isSaved = thread != null && library.saved.any { it.id == thread.postId }
    val isPinned = sub != null && library.pinned.any { it.equals(sub.name, true) }

    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(start = 8.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (thread != null && live.canGoBack) IconAction(Icons.Back, "Back") { live.back() }
        Row(
            Modifier.weight(1f).clip(MaterialTheme.shapes.medium).clickable(onClickLabel = "Choose a feed", role = Role.Button, onClick = onChoose).heightIn(min = 48.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(place, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Down, null, Modifier.padding(start = 4.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (thread != null) IconAction(if (isSaved) Icons.BookmarkFilled else Icons.Bookmark, if (isSaved) "Remove from saved" else "Save", tint = MaterialTheme.colorScheme.primary) {
            look.buzz()
            val heading = library.history.firstOrNull { it.id == thread.postId }?.title ?: live.title
            data.edit { LibraryEdits.toggleSaved(it, SavedItem(thread.postId, heading, Links.sanitize(live.place), thread.community.orEmpty(), System.currentTimeMillis())) }
        }
        IconAction(Icons.Search, "Search Reddit", onClick = onSearch)
        Box {
            IconAction(Icons.More, "More") { menu = true }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                @Composable fun item(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, run: () -> Unit) =
                    DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = { menu = false; run() })
                item("Reload", Icons.Refresh) { live.reload() }
                item("Back to top", Icons.Up) { live.toTop() }
                item("Find in page", Icons.Search, onFind)
                if (sub != null) item(if (isPinned) "Unpin r/${sub.name}" else "Pin r/${sub.name}", if (isPinned) Icons.PinFilled else Icons.Pin) { look.buzz(); data.edit { LibraryEdits.togglePin(it, sub.name) } }
                item("Share link", Icons.Share) { shareLink(context, live.place, live.title, look.settings.cleanLinks) }
                item("Copy link", Icons.Copy) { copyText(context, "Link", if (look.settings.cleanLinks) Links.sanitize(live.place) else live.place) }
                if (RedReader.isInstalled(context)) item("Read in RedReader", Icons.Reader) { data.change { it.copy(readIn = ReadIn.REDREADER) } }
                else item("Get RedReader for native reading", Icons.Reader) { openOutside(context, RedReader.STORE, false) }
                item("Open in browser", Icons.Outside) { openOutside(context, live.place, look.settings.cleanLinks) }
                item("Start again as a new guest", Icons.Guest) { onNewGuest() }
            }
        }
    }
}

@Composable
private fun FindBar(live: LiveWeb, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            text, { text = it; live.find(it) }, Modifier.weight(1f).focusRequester(focus), singleLine = true, placeholder = { Text("Find in page") },
            supportingText = { live.findCount?.takeIf { text.isNotEmpty() }?.let { (at, of) -> Text(if (of == 0) "Not found" else "$at of $of") } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { live.findNext(true) }),
        )
        IconAction(Icons.Up, "Previous match") { live.findNext(false) }
        IconAction(Icons.Down, "Next match") { live.findNext(true) }
        IconAction(Icons.Close, "Close find", onClick = onClose)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) { content() }
    }
}

@Composable
fun SheetRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, detail: String? = null, selected: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (selected) Icon(Icons.Check, "Selected", tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun ChipRow(content: @Composable () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun FeedChooser(url: String, data: AppData, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    val here = Links.parseReddit(url) as? RedditLink.ToFeed
    Sheet(onDismiss) { FeedList(here?.ref ?: FeedRef.Popular, here, data, onOpen) }
}

/** Every feed the person has, with a choice of sort. With a feed already open, choosing a sort opens it again that way. */
@Composable
private fun FeedList(current: FeedRef?, here: RedditLink.ToFeed?, data: AppData, onOpen: (String) -> Unit) {
    val library by data.library.collectAsStateWithLifecycle()
    var sort by rememberSaveable { mutableStateOf(here?.sort ?: Sort.HOT) }
    var time by rememberSaveable { mutableStateOf(here?.time ?: TimeRange.DAY) }
    Column {
        Text("Sort", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        ChipRow {
            Sort.entries.forEach { s -> FilterChip(selected = s == sort, onClick = { sort = s; if (!s.usesTime && current != null) onOpen(Links.webUrl(current, s, time)) }, label = { Text(s.label) }) }
        }
        if (sort.usesTime) ChipRow {
            TimeRange.entries.forEach { t -> FilterChip(selected = t == time && (current == null || here?.sort == sort), onClick = { time = t; if (current != null) onOpen(Links.webUrl(current, sort, t)) }, label = { Text(t.label) }) }
        }
        SectionTitle("Feeds")
        SheetRow(Icons.Loop, "Popular", "What most people are reading", current == FeedRef.Popular) { onOpen(Links.webUrl(FeedRef.Popular, sort, time)) }
        SheetRow(Icons.Score, "All", "Every community, unfiltered", current == FeedRef.All) { onOpen(Links.webUrl(FeedRef.All, sort, time)) }
        library.feeds.forEach { f ->
            val ref = FeedRef.Custom(f.label, f.communities)
            SheetRow(Icons.Pictures, f.label, f.communities.joinToString(", "), current?.key == ref.key) { onOpen(Links.webUrl(ref, sort, time)) }
        }
        if (library.pinned.isNotEmpty()) {
            SectionTitle("Pinned")
            library.pinned.forEach { c -> SheetRow(Icons.Pin, "r/$c", selected = current?.key == FeedRef.Sub(c).key) { onOpen(Links.webUrl(FeedRef.Sub(c), sort, time)) } }
        }
        val often = library.frequent(System.currentTimeMillis()).filterNot { f -> library.pinned.any { it.equals(f, true) } }
        if (often.isNotEmpty()) {
            SectionTitle("Often opened")
            often.forEach { c -> SheetRow(Icons.Communities, "r/$c", selected = current?.key == FeedRef.Sub(c).key) { onOpen(Links.webUrl(FeedRef.Sub(c), sort, time)) } }
        }
    }
}

@Composable
private fun SearchSheet(sub: FeedRef.Sub?, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Sheet(onDismiss) { SearchBox(sub, Modifier.focusRequester(focus), onOpen) }
}

@Composable
private fun SearchBox(sub: FeedRef.Sub?, modifier: Modifier, onOpen: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val name = Links.communityName(text)
    fun everywhere() { if (text.isNotBlank()) onOpen(Links.webUrl(FeedRef.Search(text.trim()))) }
    Column {
        OutlinedTextField(
            text, { text = it }, modifier.fillMaxWidth().padding(horizontal = 20.dp), singleLine = true,
            label = { Text("Search, or a community name") }, leadingIcon = { Icon(Icons.Search, null) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { everywhere() }),
        )
        Spacer(Modifier.size(8.dp))
        if (text.isNotBlank()) {
            SheetRow(Icons.Search, "Search all of Reddit") { everywhere() }
            if (sub != null) SheetRow(Icons.Search, "Search in r/${sub.name}") { onOpen(Links.webUrl(FeedRef.Search(text.trim(), sub.name))) }
            if (name != null) SheetRow(Icons.Communities, "Go to r/$name") { onOpen(Links.webUrl(FeedRef.Sub(name))) }
        }
    }
}

/** The Reddit tab when RedReader does the reading: choose a place here, and it opens there. Back returns here. */
@Composable
fun HomeScreen(data: AppData, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val look = LocalLook.current
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenBar("Reddit") {
            Box {
                IconAction(Icons.More, "More") { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Open RedReader") }, leadingIcon = { Icon(Icons.Reader, null) }, onClick = { menu = false; RedReader.start(context) })
                    DropdownMenuItem(text = { Text("Use Reddit's website instead") }, leadingIcon = { Icon(Icons.Loop, null) }, onClick = { menu = false; data.change { it.copy(readIn = ReadIn.WEBSITE) } })
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).imePadding().padding(bottom = 24.dp).testTag("home")) {
            SearchBox(null, Modifier) { look.buzz(); onOpen(it) }
            Spacer(Modifier.size(14.dp))
            FeedList(null, null, data) { look.buzz(); onOpen(it) }
            SectionTitle("How this works")
            Text(
                "What you choose opens in RedReader, a separate app that reads Reddit without its website or a sign-in. The first time, open RedReader once, accept its terms and choose \"Be anonymous\".",
                Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton({ RedReader.start(context) }, Modifier.padding(horizontal = 8.dp)) { Text("Open RedReader") }
        }
    }
}

@Composable
private fun PictureSheet(onDismiss: () -> Unit, onSave: () -> Unit, onShare: () -> Unit, onCopy: () -> Unit) = Sheet(onDismiss) {
    SheetRow(Icons.Download, "Save picture", "To your Downloads folder", onClick = onSave)
    SheetRow(Icons.Share, "Share picture link", onClick = onShare)
    SheetRow(Icons.Copy, "Copy picture link", onClick = onCopy)
}
