package app.infinityreader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.infinityreader.AppData
import app.infinityreader.core.CustomFeed
import app.infinityreader.core.FeedRef
import app.infinityreader.core.LibraryEdits
import app.infinityreader.core.Links
import app.infinityreader.core.SavedItem

/** Large general communities, offered so the first visit is not an empty page. */
private val WELL_KNOWN = listOf("AskReddit", "worldnews", "todayilearned", "technology", "science", "movies", "gaming", "pics", "food", "books", "space", "DIY", "explainlikeimfive", "sports")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommunitiesScreen(data: AppData, onOpen: (FeedRef) -> Unit) {
    val library by data.library.collectAsStateWithLifecycle()
    val look = LocalLook.current
    var typed by rememberSaveable { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CustomFeed?>(null) }
    fun go() {
        val name = Links.communityName(typed)
        if (name == null) wrong = true else { typed = ""; onOpen(FeedRef.Sub(name)) }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenBar("Communities") { IconAction(Icons.Add, "New custom feed") { editing = CustomFeed("", emptyList()) } }
        LazyColumn(Modifier.weight(1f)) {
            item {
                OutlinedTextField(
                    typed, { typed = it; wrong = false }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), singleLine = true, label = { Text("Go to a community") }, prefix = { Text("r/") },
                    isError = wrong, supportingText = if (wrong) ({ Text("Use letters, numbers and _ only") }) else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, autoCorrectEnabled = false), keyboardActions = KeyboardActions(onGo = { go() }),
                )
            }
            if (library.feeds.isNotEmpty()) {
                item { SectionTitle("Custom feeds") }
                items(library.feeds, key = { "f" + it.label }) { f ->
                    PlaceRow(f.label, f.communities.joinToString(", ") { "r/$it" }, onOpen = { onOpen(FeedRef.Custom(f.label, f.communities)) }) {
                        IconAction(Icons.Settings, "Edit ${f.label}") { editing = f }
                    }
                }
            }
            if (library.pinned.isNotEmpty()) {
                item { SectionTitle("Pinned") }
                items(library.pinned, key = { "p$it" }) { c ->
                    PlaceRow("r/$c", null, onOpen = { onOpen(FeedRef.Sub(c)) }) {
                        IconAction(Icons.PinFilled, "Unpin r/$c", tint = MaterialTheme.colorScheme.primary) { look.buzz(); data.edit { LibraryEdits.togglePin(it, c) } }
                    }
                }
            }
            val often = library.frequent(System.currentTimeMillis(), 12).filterNot { f -> library.pinned.any { it.equals(f, true) } }
            if (often.isNotEmpty()) {
                item { SectionTitle("Often opened") }
                items(often, key = { "o$it" }) { c ->
                    PlaceRow("r/$c", null, onOpen = { onOpen(FeedRef.Sub(c)) }) { IconAction(Icons.Pin, "Pin r/$c") { look.buzz(); data.edit { LibraryEdits.togglePin(it, c) } } }
                }
            }
            item {
                SectionTitle("Well-known communities")
                FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WELL_KNOWN.forEach { c -> SuggestionChip(onClick = { onOpen(FeedRef.Sub(c)) }, label = { Text("r/$c") }) }
                }
            }
        }
    }
    editing?.let { FeedEditor(it, onDismiss = { editing = null }, onDelete = { data.edit { l -> LibraryEdits.removeFeed(l, it.label) }; editing = null }) { made ->
        data.edit { l -> LibraryEdits.putFeed(if (it.label.isNotEmpty()) LibraryEdits.removeFeed(l, it.label) else l, made) }
        editing = null
    } }
}

@Composable
private fun PlaceRow(title: String, detail: String?, onOpen: () -> Unit, action: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).heightIn(min = 56.dp).padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        action()
    }
}

@Composable
private fun FeedEditor(feed: CustomFeed, onDismiss: () -> Unit, onDelete: () -> Unit, onSave: (CustomFeed) -> Unit) {
    var name by remember { mutableStateOf(feed.label) }
    var list by remember { mutableStateOf(feed.communities.joinToString(", ")) }
    val names = list.split(',', '\n', '+').filter { it.isNotBlank() }
    val good = names.mapNotNull(Links::communityName).distinctBy { it.lowercase() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (feed.label.isEmpty()) "New custom feed" else "Edit feed") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(list, { list = it }, label = { Text("Communities") }, supportingText = { Text(if (good.size < names.size) "Some names are not valid and will be left out" else "Separate names with commas") })
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank() && good.isNotEmpty(), onClick = { onSave(CustomFeed(name.trim(), good)) }) { Text("Save") } },
        dismissButton = {
            Row {
                if (feed.label.isNotEmpty()) TextButton(onClick = onDelete) { Text("Delete feed", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(data: AppData, onOpen: (SavedItem) -> Unit) {
    val library by data.library.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val look = LocalLook.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    val all = if (tab == 0) library.saved else library.history
    val shown = remember(all, query) { if (query.isBlank()) all else all.filter { it.title.contains(query.trim(), true) || it.community.contains(query.trim(), true) } }
    Column(Modifier.fillMaxSize()) {
        ScreenBar("Library") { if (all.isNotEmpty()) IconAction(Icons.Delete, if (tab == 0) "Clear saved" else "Clear history") { asking = true } }
        PrimaryTabRow(selectedTabIndex = tab) {
            Tab(tab == 0, { tab = 0 }, text = { Text("Saved") })
            Tab(tab == 1, { tab = 1 }, text = { Text("History") })
        }
        if (all.isEmpty()) {
            if (tab == 0) Message(Icons.Bookmark, "Nothing saved yet", "Open a post and tap the bookmark. Saved posts stay on this phone, with no account.")
            else Message(Icons.Reader, "No history yet", if (look.settings.keepHistory) "Posts you open are listed here, on this phone only." else "History is turned off in Settings.")
        } else {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), singleLine = true, label = { Text(if (tab == 0) "Search saved" else "Search history") })
            LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it.id }) { i ->
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(i) }.padding(start = 20.dp, end = 6.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(i.title.ifBlank { "Post" }, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text(listOf(if (i.community.isEmpty()) "" else "r/${i.community}", age(i.at)).filter { it.isNotEmpty() }.joinToString("  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (tab == 0) IconAction(Icons.BookmarkFilled, "Remove from saved", tint = MaterialTheme.colorScheme.primary) { look.buzz(); data.edit { LibraryEdits.toggleSaved(it, i) } }
                        else IconAction(Icons.Share, "Share") { shareLink(context, i.url, i.title, look.settings.cleanLinks) }
                    }
                }
            }
        }
    }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(if (tab == 0) "Remove all saved posts?" else "Clear your history?") },
        text = { Text(if (tab == 0) "${library.saved.size} saved posts will be removed from this phone. This cannot be undone." else "The posts and communities you opened will be forgotten on this phone. Saved posts and pins stay. This cannot be undone.") },
        confirmButton = { TextButton(onClick = { data.edit { if (tab == 0) it.copy(saved = emptyList()) else it.copy(history = emptyList(), read = emptySet(), visits = emptyList(), scroll = emptyMap()) }; asking = false }) { Text(if (tab == 0) "Remove all" else "Clear history", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { asking = false }) { Text("Keep") } },
    )
}
