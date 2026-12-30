package app.infinityreader.ui

import android.app.KeyguardManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.infinityreader.AppData
import app.infinityreader.RedReader
import app.infinityreader.BuildConfig
import app.infinityreader.canUseDynamicColour
import app.infinityreader.core.AppSettings
import app.infinityreader.core.Autoplay
import app.infinityreader.core.Backup
import app.infinityreader.core.CommentSort
import app.infinityreader.core.FeedLayout
import app.infinityreader.core.FilterRules
import app.infinityreader.core.LiveStyle
import app.infinityreader.core.OpenIn
import app.infinityreader.core.ReadIn
import app.infinityreader.core.Palette
import app.infinityreader.core.PostType
import app.infinityreader.core.Sort
import app.infinityreader.core.SwipeAction
import app.infinityreader.core.Tab
import app.infinityreader.core.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

enum class SettingsPage(val route: String, val title: String) {
    LOOK("look", "Look"), BROWSING("browsing", "Browsing"), MUTED("muted", "Muted"), PRIVACY("privacy", "Privacy"), BACKUP("backup", "Backup"), READER("reader", "Reader (sample posts)"), ABOUT("about", "About")
}

@Composable
fun SettingsScreen(data: AppData, onOpen: (SettingsPage) -> Unit) {
    val s by data.settings.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenBar("Settings")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            LinkRow(Icons.Loop, "Look", "${s.theme.label}, ${s.palette.label}") { onOpen(SettingsPage.LOOK) }
            LinkRow(Icons.Settings, "Browsing", "Tabs, links, video") { onOpen(SettingsPage.BROWSING) }
            val muted = with(s.filters) { keywords.size + communities.size + authors.size + domains.size }
            LinkRow(Icons.Filter, "Muted", if (muted == 0) "Hide posts by word, community, person or site" else "$muted muted") { onOpen(SettingsPage.MUTED) }
            LinkRow(Icons.Lock, "Privacy", "Guest data, history, app lock") { onOpen(SettingsPage.PRIVACY) }
            LinkRow(Icons.Download, "Backup", "Save or restore an encrypted copy") { onOpen(SettingsPage.BACKUP) }
            LinkRow(Icons.Reader, "Reader", "The app's own feed, shown with sample posts") { onOpen(SettingsPage.READER) }
            LinkRow(Icons.Guest, "About", "Version ${BuildConfig.VERSION_NAME}") { onOpen(SettingsPage.ABOUT) }
        }
    }
}

@Composable
fun SettingsPageScreen(page: SettingsPage, data: AppData, onBack: () -> Unit, onOpenReader: () -> Unit, onNewGuest: () -> Unit) {
    val s by data.settings.collectAsStateWithLifecycle()
    val set: ((AppSettings) -> AppSettings) -> Unit = data::change
    Column(Modifier.fillMaxSize()) {
        ScreenBar(page.title, onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            when (page) {
                SettingsPage.LOOK -> LookPage(s, set)
                SettingsPage.BROWSING -> BrowsingPage(s, set)
                SettingsPage.MUTED -> MutedPage(s, set)
                SettingsPage.PRIVACY -> PrivacyPage(s, set, data, onNewGuest)
                SettingsPage.BACKUP -> BackupPage(data)
                SettingsPage.READER -> ReaderPage(s, set, onOpenReader)
                SettingsPage.ABOUT -> AboutPage()
            }
        }
    }
}

@Composable
private fun LookPage(s: AppSettings, set: ((AppSettings) -> AppSettings) -> Unit) {
    Choice("Theme", ThemeMode.entries, s.theme, { it.label }) { v -> set { it.copy(theme = v) } }
    if (s.theme == ThemeMode.SCHEDULE) {
        Slide("Dark from", s.darkFromHour.toFloat(), 0f..23f, 22, { "%02d:00".format(it.roundToInt()) }) { v -> set { it.copy(darkFromHour = v.roundToInt()) } }
        Slide("Light from", s.lightFromHour.toFloat(), 0f..23f, 22, { "%02d:00".format(it.roundToInt()) }) { v -> set { it.copy(lightFromHour = v.roundToInt()) } }
    }
    Toggle("Black background when dark", "Saves power on OLED screens", s.amoled) { v -> set { it.copy(amoled = v) } }
    Choice("Colours", Palette.entries.filter { it != Palette.PHONE || canUseDynamicColour }, s.palette, { it.label }) { v -> set { it.copy(palette = v) } }
    Slide("Text size", s.textScale, 0.8f..1.6f, 15, { "${(it * 100).roundToInt()}%" }) { v -> set { it.copy(textScale = (v * 20).roundToInt() / 20f) } }
    Slide("Spacing", s.spacing, 0.7f..1.5f, 7, { "${(it * 100).roundToInt()}%" }) { v -> set { it.copy(spacing = (v * 10).roundToInt() / 10f) } }
    Toggle("Vibrate on touch actions", null, s.haptics) { v -> set { it.copy(haptics = v) } }
    Toggle("Reduce motion", "Screens change without sliding", s.reduceMotion) { v -> set { it.copy(reduceMotion = v) } }
}

@Composable
private fun BrowsingPage(s: AppSettings, set: ((AppSettings) -> AppSettings) -> Unit) {
    val context = LocalContext.current
    Choice("Read Reddit in", ReadIn.entries, s.readIn, { it.label }) { v -> set { it.copy(readIn = v) } }
    if (!RedReader.isInstalled(context)) ActionRow("Get RedReader", "Free, by another developer. Native reading with no sign-in") { openOutside(context, RedReader.STORE, false) }
    SectionTitle("Reddit's website")
    Toggle("One-handed bar", "Moves the feed bar to the bottom of the screen", s.oneHanded) { v -> set { it.copy(oneHanded = v) } }
    Toggle("Hide Reddit's own top bar", "This app's bar already has search and a menu", s.hideSiteBar) { v -> set { it.copy(hideSiteBar = v) } }
    SectionTitle("Tabs")
    Tab.entries.filter { it != Tab.SETTINGS }.forEach { t ->
        CheckRow(if (t == Tab.READER) "Reader (sample posts)" else t.label, t in s.tabs) { on -> set { c -> c.copy(tabs = Tab.entries.filter { if (it == t) on else it in c.tabs }) } }
    }
    Choice("Start on", s.tabs, s.startTab, { it.label }) { v -> set { it.copy(startTab = v) } }
    if (Tab.READER in s.tabs) Choice("Open communities in", OpenIn.entries, s.openCommunitiesIn, { it.label }) { v -> set { it.copy(openCommunitiesIn = v) } }
    SectionTitle("Links")
    Toggle("Remove tracking from links", "When you share, copy or open them", s.cleanLinks) { v -> set { it.copy(cleanLinks = v) } }
    Toggle("Ask before leaving the app", "Shows the address first", s.askBeforeLeaving) { v -> set { it.copy(askBeforeLeaving = v) } }
    SectionTitle("Video")
    Note("On the live site these cover videos with sound. Reddit may still show silent previews.")
    Choice("Play videos by themselves", Autoplay.entries, s.autoplay, { it.label }) { v -> set { it.copy(autoplay = v) } }
    Toggle("Data saver", "Videos wait for a tap, in lower quality", s.dataSaver) { v -> set { it.copy(dataSaver = v) } }
}

@Composable
private fun MutedPage(s: AppSettings, set: ((AppSettings) -> AppSettings) -> Unit) {
    fun f(edit: (FilterRules) -> FilterRules) = set { it.copy(filters = edit(it.filters)) }
    Note("Muted posts are hidden on this phone only. Reddit is not told. On the live site this depends on how Reddit builds its pages, so a redesign there could stop it working until the app is updated.")
    if (LiveStyle.isFull(s.filters)) Note("Your list is longer than the live site can use. Communities, people and websites come first, then as many words as fit.")
    WordList("Words in titles", "Add * to match any ending: elect*", s.filters.keywords) { v -> f { it.copy(keywords = v) } }
    WordList("Communities", "For example r/pics", s.filters.communities) { v -> f { it.copy(communities = v) } }
    WordList("People", "For example u/name", s.filters.authors) { v -> f { it.copy(authors = v) } }
    WordList("Websites", "For example example.com", s.filters.domains) { v -> f { it.copy(domains = v) } }
}

@Composable
private fun PrivacyPage(s: AppSettings, set: ((AppSettings) -> AppSettings) -> Unit, data: AppData, onNewGuest: () -> Unit) {
    val context = LocalContext.current
    var erasing by remember { mutableStateOf(false) }
    Note("You browse as a guest. There is no account in this app, no advertising code and no usage reporting. Reddit's own site still sets its own cookies, as it would in a browser.")
    Toggle("New guest every time", "Clears cookies and site data when the app starts", s.freshGuest) { v -> set { it.copy(freshGuest = v) } }
    ActionRow("Start again as a new guest", "Clears cookies and site data now", onClick = onNewGuest)
    Toggle("Keep history", "Posts and communities you opened, on this phone", s.keepHistory) { v -> set { it.copy(keepHistory = v) } }
    SectionTitle("Lock")
    Toggle("Lock the app", "Uses your fingerprint, face or screen lock", s.appLock) { v ->
        if (v && context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure != true) toast(context, "Set a screen lock on your phone first")
        else set { it.copy(appLock = v) }
    }
    Toggle("Hide in recent apps", "Also blocks screenshots", s.hideInRecents) { v -> set { it.copy(hideInRecents = v) } }
    SectionTitle("Data")
    ActionRow("Erase everything in this app", "Settings, saved posts, history and guest data", danger = true) { erasing = true }
    if (erasing) AlertDialog(
        onDismissRequest = { erasing = false }, title = { Text("Erase everything?") },
        text = { Text("Settings, saved posts, custom feeds, history and guest data will be removed from this phone. This cannot be undone.") },
        confirmButton = { TextButton({ data.eraseEverything(); onNewGuest(); erasing = false; toast(context, "Erased") }) { Text("Erase", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ erasing = false }) { Text("Keep") } },
    )
}

@Composable
private fun BackupPage(data: AppData) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Kept across the app lock, which closes while the file picker is open.
    var target by rememberSaveable { mutableStateOf<Uri?>(null) }
    var source by rememberSaveable { mutableStateOf<Uri?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { target = it; problem = null }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source = it; problem = null }

    Note("A backup holds your settings, muted lists, saved posts, custom feeds and history. It is encrypted with a password you choose. Without that password nobody can open it, and it cannot be recovered.")
    ActionRow("Make a backup", "Choose where to keep the file") { create.launch("infinity-reader.backup") }
    ActionRow("Restore a backup", "Replaces what is in the app now") { pick.launch(arrayOf("*/*")) }

    target?.let { uri ->
        PasswordDialog("Choose a password", confirm = "Save backup", twice = true, busy, problem, { target = null }) { password ->
            busy = true
            scope.launch {
                val done = runCatching {
                    val bytes = data.backup(password)
                    withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) } }
                }
                password.fill(' ')
                busy = false
                if (done.isSuccess) { target = null; toast(context, "Backup saved") } else problem = "The file could not be written."
            }
        }
    }
    source?.let { uri ->
        PasswordDialog("Backup password", confirm = "Restore", twice = false, busy, problem, { source = null }) { password ->
            busy = true
            scope.launch {
                val done = runCatching {
                    // Read at most the largest size a backup can have.
                    val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { it.readAtMost(33 * 1024 * 1024) } }
                    data.restore(bytes, password)
                }
                password.fill(' ')
                busy = false
                when (done.exceptionOrNull()) {
                    null -> { source = null; toast(context, "Backup restored") }
                    is Backup.WrongPassword -> problem = "That password does not open this backup."
                    is Backup.NotABackup -> problem = "This file is not a backup from this app."
                    else -> problem = "The file could not be read."
                }
            }
        }
    }
}

private fun java.io.InputStream.readAtMost(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (out.size() < max) {
        val n = read(buffer)
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}

@Composable
private fun PasswordDialog(title: String, confirm: String, twice: Boolean, busy: Boolean, problem: String?, onDismiss: () -> Unit, onDone: (CharArray) -> Unit) {
    var one by remember { mutableStateOf("") }
    var two by remember { mutableStateOf("") }
    val short = twice && one.isNotEmpty() && one.length < 8
    val differs = twice && two.isNotEmpty() && one != two
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() }, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(one, { one = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = short || problem != null, supportingText = { Text(problem ?: if (twice) "At least 8 characters" else "") })
                if (twice) OutlinedTextField(two, { two = it }, label = { Text("Password again") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = differs, supportingText = { Text(if (differs) "The two are different" else "") })
            }
        },
        confirmButton = {
            if (busy) CircularProgressIndicator(Modifier.size(28.dp))
            else TextButton({ onDone(one.toCharArray()) }, enabled = one.isNotEmpty() && (!twice || (one.length >= 8 && one == two))) { Text(confirm) }
        },
        dismissButton = { if (!busy) TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ReaderPage(s: AppSettings, set: ((AppSettings) -> AppSettings) -> Unit, onOpenReader: () -> Unit) {
    Note("The reader is this app's own feed, comments and media viewer. Reddit closed its public interface to new apps on 31 October 2026, so the reader shows invented sample posts. These settings apply to the reader only.")
    ActionRow("Open the reader", "Browse the sample posts", onClick = onOpenReader)
    SectionTitle("Feed")
    Choice("Layout", FeedLayout.entries, s.layout, { it.label }) { v -> set { it.copy(layout = v) } }
    Choice("Sort", Sort.entries, s.feedSort, { it.label }) { v -> set { it.copy(feedSort = v) } }
    Choice("Swipe right on a post", SwipeAction.entries - listOf(SwipeAction.COLLAPSE, SwipeAction.COPY), s.postSwipeStart, { it.label }) { v -> set { it.copy(postSwipeStart = v) } }
    Choice("Swipe left on a post", SwipeAction.entries - listOf(SwipeAction.COLLAPSE, SwipeAction.COPY), s.postSwipeEnd, { it.label }) { v -> set { it.copy(postSwipeEnd = v) } }
    Toggle("Remember my place", null, s.rememberScroll) { v -> set { it.copy(rememberScroll = v) } }
    SectionTitle("Hide in the feed")
    PostType.entries.forEach { t -> CheckRow("Hide " + typeName(t), t in s.filters.hiddenTypes) { on -> set { c -> c.copy(filters = c.filters.copy(hiddenTypes = if (on) c.filters.hiddenTypes + t else c.filters.hiddenTypes - t)) } } }
    CheckRow("Hide posts I have opened", s.filters.hideRead) { on -> set { it.copy(filters = it.filters.copy(hideRead = on)) } }
    CheckRow("Hide repeated posts", s.filters.hideDuplicates) { on -> set { it.copy(filters = it.filters.copy(hideDuplicates = on)) } }
    CheckRow("Hide spoilers", s.filters.hideSpoilers) { on -> set { it.copy(filters = it.filters.copy(hideSpoilers = on)) } }
    CheckRow("Hide adult posts", s.filters.hideNsfw) { on -> set { it.copy(filters = it.filters.copy(hideNsfw = on)) } }
    SectionTitle("Comments")
    Choice("Sort comments", CommentSort.entries, s.commentSort, { it.label }) { v -> set { it.copy(commentSort = v) } }
    Slide("Reply indent", s.commentIndent.toFloat(), 4f..28f, 11, { "${it.roundToInt()}" }) { v -> set { it.copy(commentIndent = v.roundToInt()) } }
    Toggle("Coloured thread lines", null, s.colouredThreadLines) { v -> set { it.copy(colouredThreadLines = v) } }
    Toggle("Start with replies closed", null, s.collapseReplies) { v -> set { it.copy(collapseReplies = v) } }
    Choice("Swipe right on a comment", COMMENT_SWIPES, s.commentSwipeStart, { it.label }) { v -> set { it.copy(commentSwipeStart = v) } }
    Choice("Swipe left on a comment", COMMENT_SWIPES, s.commentSwipeEnd, { it.label }) { v -> set { it.copy(commentSwipeEnd = v) } }
    SectionTitle("Media")
    Toggle("Start videos without sound", null, s.startMuted) { v -> set { it.copy(startMuted = v) } }
    Choice("Best video quality", listOf(360, 720, 1080, 2160), s.maxVideoHeight, { "Up to ${it}p" }) { v -> set { it.copy(maxVideoHeight = v) } }
    Choice("Playback speed", listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f), s.playbackSpeed, { "$it×" }) { v -> set { it.copy(playbackSpeed = v) } }
    Toggle("Load pictures ahead", "Uses more data, feels faster", s.preloadMedia) { v -> set { it.copy(preloadMedia = v) } }
}

private val COMMENT_SWIPES = listOf(SwipeAction.NONE, SwipeAction.COLLAPSE, SwipeAction.COPY, SwipeAction.SHARE)

fun typeName(t: PostType) = when (t) {
    PostType.TEXT -> "text posts"; PostType.LINK -> "links"; PostType.IMAGE -> "pictures"; PostType.GALLERY -> "galleries"; PostType.GIF -> "GIFs"; PostType.VIDEO -> "videos"
}

@Composable
private fun AboutPage() {
    val context = LocalContext.current
    val look = LocalLook.current
    Note("Infinity Reader ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n\nAn independent app. It is not made by, connected with or approved by Reddit. Reddit's pages, names and marks belong to Reddit.")
    SectionTitle("Built with")
    Note("Jetpack Compose, AndroidX, Media3 and Coil, under the Apache License 2.0.\nKotlin and its libraries, under the Apache License 2.0.\nLora typeface, © 2011 The Lora Project Authors, under the SIL Open Font License 1.1.")
    ActionRow("Open Font License", "openfontlicense.org") { openOutside(context, "https://openfontlicense.org", look.settings.cleanLinks) }
    ActionRow("Apache License 2.0", "apache.org") { openOutside(context, "https://www.apache.org/licenses/LICENSE-2.0", look.settings.cleanLinks) }
}

// --- Rows ---

@Composable
private fun Note(text: String) = Text(text, Modifier.padding(horizontal = 20.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun LinkRow(icon: ImageVector, title: String, detail: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(18.dp))
        Labels(title, detail, Modifier.weight(1f))
    }
}

@Composable
private fun Labels(title: String, detail: String?, modifier: Modifier = Modifier, danger: Boolean = false) = Column(modifier) {
    Text(title, style = MaterialTheme.typography.bodyLarge, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ActionRow(title: String, detail: String?, danger: Boolean = false, onClick: () -> Unit) =
    Labels(title, detail, Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 10.dp), danger)

@Composable
private fun Toggle(title: String, detail: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch) { look.buzz(); onChange(it) }.heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Labels(title, detail, Modifier.weight(1f).padding(end = 12.dp))
        Switch(on, onCheckedChange = null)
    }
}

@Composable
private fun CheckRow(title: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox, onValueChange = onChange).heightIn(min = 48.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Checkbox(on, onCheckedChange = null)
    }
}

@Composable
private fun <T> Choice(title: String, options: List<T>, value: T, name: (T) -> String, onChange: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ActionRow(title, name(value)) { open = true }
    if (open) AlertDialog(
        onDismissRequest = { open = false }, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { o ->
                    Row(Modifier.fillMaxWidth().selectable(o == value, role = Role.RadioButton) { onChange(o); open = false }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(o == value, onClick = null)
                        Text(name(o), Modifier.padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton({ open = false }) { Text("Close") } },
    )
}

@Composable
private fun Slide(title: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, name: (Float) -> String, onChange: (Float) -> Unit) {
    var live by remember(value) { mutableStateOf(value) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(name(live), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(live, { live = it }, Modifier.semantics { contentDescription = title; stateDescription = name(live) }, valueRange = range, steps = steps, onValueChangeFinished = { onChange(live) })
    }
}

@Composable
private fun WordList(title: String, hint: String, words: List<String>, onChange: (List<String>) -> Unit) {
    var text by remember { mutableStateOf("") }
    fun add() {
        val w = text.trim()
        if (w.isNotEmpty() && words.none { it.equals(w, true) }) onChange(words + w)
        text = ""
    }
    SectionTitle(title)
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(text, { text = it.take(80) }, Modifier.weight(1f).testTag("mute-$title"), singleLine = true, label = { Text(hint) },
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { add() }), keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done))
        IconAction(Icons.Add, "Mute this", enabled = text.isNotBlank()) { add() }
    }
    words.forEach { w ->
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(w, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            IconAction(Icons.Close, "Stop muting $w") { onChange(words - w) }
        }
    }
}
