package app.infinityreader.ui

import android.net.Uri
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.infinityreader.AppData
import app.infinityreader.LiveWeb
import app.infinityreader.core.CustomFeed
import app.infinityreader.core.FeedRef
import app.infinityreader.core.Links
import app.infinityreader.core.OpenIn
import app.infinityreader.core.Post
import app.infinityreader.core.RedditLink
import app.infinityreader.core.SampleSource
import app.infinityreader.core.Tab
import app.infinityreader.core.VideoRef

private fun iconFor(t: Tab): ImageVector = when (t) {
    Tab.LIVE -> Icons.Loop
    Tab.READER -> Icons.Reader
    Tab.COMMUNITIES -> Icons.Communities
    Tab.LIBRARY -> Icons.Bookmark
    Tab.SETTINGS -> Icons.Settings
}

private fun route(t: Tab) = t.name.lowercase()

/** A feed travels between screens as its public web address, which is short, safe and already tested both ways. */
private fun feedRoute(ref: FeedRef) = "feed?at=" + Uri.encode(Links.webUrl(ref))

private fun feedFrom(address: String?, feeds: List<CustomFeed>): FeedRef {
    val ref = (address?.let(Links::parseReddit) as? RedditLink.ToFeed)?.ref ?: FeedRef.Popular
    return if (ref is FeedRef.Custom) feeds.firstOrNull { FeedRef.Custom(it.label, it.communities).key == ref.key }?.let { FeedRef.Custom(it.label, it.communities) } ?: ref else ref
}

/** How large tab labels may be: the phone's own text size, or whatever lets the longest one fit in [room]. All tabs share it. */
@Composable
private fun labelScale(tabs: List<Tab>, room: Dp): Float {
    val d = LocalDensity.current
    val style = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    return remember(tabs, room, d, style, measurer) {
        val plain = Density(d.density, 1f)
        val widest = tabs.maxOf { measurer.measure(it.label, style, softWrap = false, maxLines = 1, density = plain).size.width }
        minOf(d.fontScale, 1.25f, with(plain) { room.toPx() } / widest)
    }
}

/** The spoken name is never affected by [scale]. */
@Composable
private fun TabLabel(text: String, scale: Float) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, scale)) { Text(text, maxLines = 1, softWrap = false) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Shell(
    data: AppData, live: LiveWeb?, liveUnavailable: Boolean, onNewGuest: () -> Unit, incoming: String?, onIncomingShown: () -> Unit, leaving: String?, onLeavingDone: () -> Unit,
    onRetryLive: () -> Unit, onNative: ((String) -> Unit)?, inSmallWindow: Boolean, onVideo: (VideoRef?) -> Unit, onSmallWindow: () -> Unit, onOutside: (String) -> Unit,
) {
    val settings by data.settings.collectAsStateWithLifecycle()
    val library by data.library.collectAsStateWithLifecycle()
    val look = LocalLook.current
    val nav = rememberNavController()
    val start = rememberSaveable { route(settings.startTab) }
    val entry by nav.currentBackStackEntryAsState()
    val here = entry?.destination?.route
    val tab = Tab.entries.firstOrNull { route(it) == here }

    fun go(t: Tab) = nav.navigate(route(t)) {
        popUpTo(nav.graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    /** Opens Reddit itself: in RedReader when [onNative] is given, otherwise on the website in this app. */
    fun openLive(url: String) { if (onNative != null) onNative(url) else { live?.open(url); go(Tab.LIVE) } }
    fun openFeed(ref: FeedRef) {
        if (settings.openCommunitiesIn == OpenIn.READER && Tab.READER in settings.tabs) nav.navigate(feedRoute(ref)) else openLive(Links.webUrl(ref))
    }
    /** A link inside a sample post: communities open in the reader, everything else outside. */
    fun openLink(target: String) {
        when {
            target.startsWith("r/") -> nav.navigate(feedRoute(FeedRef.Sub(target.drop(2))))
            target.startsWith("u/") -> openLive(Links.WEB + "/user/" + target.drop(2) + "/")
            Links.isReddit(target) -> openLive(target)
            else -> onOutside(target)
        }
    }

    LaunchedEffect(incoming, live, onNative == null) {
        val link = incoming ?: return@LaunchedEffect
        if (live == null && onNative == null) return@LaunchedEffect
        openLive(link)
        onIncomingShown()
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val twoPanes = maxWidth >= 840.dp
        val showTabs = tab != null && !inSmallWindow && settings.tabs.size > 1
        // Side buttons and camera cut-outs in landscape. Pictures and video may use the whole screen.
        val sides = if (here?.startsWith("media") == true) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        Row(Modifier.fillMaxSize().then(sides)) {
            if (wide && showTabs) NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                val scale = labelScale(settings.tabs, 74.dp)
                Spacer(Modifier.weight(1f))
                settings.tabs.forEach { t -> NavigationRailItem(t == tab, { if (t == tab && t == Tab.LIVE) live?.toTop() else { look.buzz(); go(t) } }, { Icon(iconFor(t), null) }, label = { TabLabel(t.label, scale) }) }
                Spacer(Modifier.weight(1f))
            }
            Column(if (wide && showTabs) Modifier.weight(1f).navigationBarsPadding() else Modifier.weight(1f)) {
                Box(Modifier.weight(1f)) {
                    Destinations(nav, start, data, live, liveUnavailable, onNative != null, onNewGuest, twoPanes, inSmallWindow, library.feeds, onRetryLive, onVideo, onSmallWindow, ::openFeed, ::openLive, ::openLink)
                }
                if (!wide && showTabs && !WindowInsets.isImeVisible) BoxWithConstraints {
                    // Tabs share the width and keep 8 dp between them. The other 4 dp is so that rounding never cuts a letter.
                    val scale = labelScale(settings.tabs, maxWidth / settings.tabs.size - 12.dp)
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        settings.tabs.forEach { t -> NavigationBarItem(t == tab, { if (t == tab && t == Tab.LIVE) live?.toTop() else { look.buzz(); go(t) } }, { Icon(iconFor(t), null) }, label = { TabLabel(t.label, scale) }) }
                    }
                }
            }
        }
    }

    if (leaving != null) AlertDialog(
        onDismissRequest = onLeavingDone, title = { Text("Leave the app?") }, text = { Text(if (settings.cleanLinks) Links.sanitize(leaving) else leaving) },
        confirmButton = { TextButton({ onOutside(leaving); onLeavingDone() }) { Text("Open in browser") } }, dismissButton = { TextButton(onLeavingDone) { Text("Stay") } },
    )
}

@Composable
private fun Destinations(
    nav: NavHostController, start: String, data: AppData, live: LiveWeb?, liveUnavailable: Boolean, native: Boolean, onNewGuest: () -> Unit, twoPanes: Boolean, inSmallWindow: Boolean, feeds: List<CustomFeed>,
    onRetryLive: () -> Unit, onVideo: (VideoRef?) -> Unit, onSmallWindow: () -> Unit, onFeed: (FeedRef) -> Unit, onLive: (String) -> Unit, onLink: (String) -> Unit,
) {
    val look = LocalLook.current
    val media: (Post, Int) -> Unit = { p, i -> data.remember(p); nav.navigate("media/${p.id}/$i") }
    val community: (String) -> Unit = { nav.navigate(feedRoute(FeedRef.Sub(it))) }
    val back: () -> Unit = { nav.popBackStack() }

    @Composable fun feed(ref: FeedRef, onBack: (() -> Unit)?) {
        if (!twoPanes) {
            ReaderFeedScreen(data, ref, onBack, { nav.navigate("thread/${it.id}") }, media, community, onLive)
            return
        }
        var chosen by rememberSaveable(ref.key) { mutableStateOf<String?>(null) }
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(0.44f)) { ReaderFeedScreen(data, ref, onBack, { chosen = it.id }, media, community, onLive) }
            VerticalDivider(Modifier.fillMaxHeight().width(1.dp))
            Box(Modifier.weight(0.56f)) {
                val id = chosen
                if (id == null) Message(Icons.Reader, "Choose a post", "It opens here, beside the list.")
                else androidx.compose.runtime.key(id) { ReaderThreadScreen(data, id, null, media, community, onLink) }
            }
        }
    }

    NavHost(
        nav, start,
        enterTransition = { if (look.motion && targetState.destination.route !in TABS) slideInHorizontally { it / 5 } + fadeIn() else EnterTransition.None },
        exitTransition = { if (look.motion && targetState.destination.route !in TABS) fadeOut() else ExitTransition.None },
        popEnterTransition = { if (look.motion && initialState.destination.route !in TABS) fadeIn() else EnterTransition.None },
        popExitTransition = { if (look.motion && initialState.destination.route !in TABS) slideOutHorizontally { it / 5 } + fadeOut() else ExitTransition.None },
    ) {
        composable(route(Tab.LIVE)) { if (native) HomeScreen(data, onLive) else LiveScreen(live, liveUnavailable, data, onRetryLive, onNewGuest) }
        composable(route(Tab.READER)) { feed(FeedRef.Popular, null) }
        composable(route(Tab.COMMUNITIES)) { CommunitiesScreen(data, onFeed) }
        composable(route(Tab.LIBRARY)) {
            LibraryScreen(data) { i -> if (data.provider.isSample && SampleSource.isSampleId(i.id)) nav.navigate("thread/${i.id}") else onLive(i.url) }
        }
        composable(route(Tab.SETTINGS)) { SettingsScreen(data) { nav.navigate("settings/${it.route}") } }
        composable("settings/{page}") { e ->
            val page = SettingsPage.entries.firstOrNull { it.route == e.arguments?.getString("page") } ?: SettingsPage.ABOUT
            SettingsPageScreen(page, data, back, onOpenReader = { nav.navigate(feedRoute(FeedRef.Popular)) }, onNewGuest = onNewGuest)
        }
        composable("feed?at={at}") { e -> feed(remember(e, feeds) { feedFrom(e.arguments?.getString("at"), feeds) }, back) }
        composable("thread/{id}") { e -> ReaderThreadScreen(data, e.arguments?.getString("id").orEmpty(), back, media, community, onLink) }
        composable("media/{id}/{n}") { e ->
            MediaScreen(data, e.arguments?.getString("id").orEmpty(), e.arguments?.getString("n")?.toIntOrNull() ?: 0, inSmallWindow, onVideo, onSmallWindow, back)
        }
    }
}

private val TABS = Tab.entries.map(::route)
