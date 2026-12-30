package app.infinityreader

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.infinityreader.core.AppSettings
import app.infinityreader.core.CustomFeed
import app.infinityreader.core.FeedLayout
import app.infinityreader.core.FeedRef
import app.infinityreader.core.FilterRules
import app.infinityreader.core.LibraryData
import app.infinityreader.core.Palette
import app.infinityreader.core.PostType
import app.infinityreader.core.ReadIn
import app.infinityreader.core.Tab
import app.infinityreader.core.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Runs on a device with its network switched off (tools/device_check.sh refuses to start otherwise). Only invented sample posts are used. */
@RunWith(AndroidJUnit4::class)
class JourneyTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val reader get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ReaderApp
    private val data get() = reader.data

    @Before fun clean() {
        rule.runOnUiThread {
            data.edit { LibraryData() }
            data.forgetFeeds()
            data.change { AppSettings(tabs = Tab.entries, theme = ThemeMode.LIGHT) }
        }
        rule.waitForIdle()
    }

    private fun picture(name: String) {
        rule.waitForIdle()
        val shot = rule.onRoot().captureToImage().asAndroidBitmap()
        File(reader.getExternalFilesDir("shots"), "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitFor(m: SemanticsMatcher, ms: Long = 15_000) = rule.waitUntil(ms) { rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
    private fun tab(name: String) { rule.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick(); rule.waitForIdle() }
    private fun openReader() { tab("Reader"); waitFor(hasTestTag("feed")) }
    private fun settings(edit: (AppSettings) -> AppSettings) { rule.runOnUiThread { data.change(edit) }; rule.waitForIdle() }
    private fun count(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size

    @Test fun startsAsAGuestAndExplainsWhenOffline() {
        waitFor(hasText("Try again"), 40_000)
        rule.onNodeWithText("Reddit did not open").assertIsDisplayed()
        picture("live-offline")
        rule.onNodeWithContentDescription("More").performClick()
        rule.onNodeWithText("Start again as a new guest").assertIsDisplayed()
        shootScreen("live-menu")
    }

    @Test fun chooserOffersFeedsSortAndPins() {
        settings { it }
        rule.runOnUiThread { data.edit { it.copy(pinned = listOf("space"), feeds = listOf(CustomFeed("Evening", listOf("books", "science")))) } }
        waitFor(hasContentDescription("Search Reddit"))
        rule.onNode(SemanticsMatcher("chooser") { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == "Choose a feed" }).performClick()
        waitFor(hasText("Evening"))
        rule.onNodeWithText("What most people are reading").assertIsDisplayed()
        rule.onNodeWithText("Controversial").assertExists()
        rule.onNodeWithText("r/space").assertExists()
        Thread.sleep(500)
        shootScreen("live-feeds")
    }

    private fun shootScreen(name: String) {
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(reader.getExternalFilesDir("shots"), "$name.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun readAThread() {
        openReader()
        rule.onNodeWithText("Sample posts, not real Reddit").assertIsDisplayed()
        Thread.sleep(1200)
        picture("feed-cards")
        val first = data.feed(FeedRef.Popular, data.settings.value.feedSort, data.settings.value.feedTime).state.value.posts.first { it.type == PostType.TEXT && it.commentCount > 30 }
        val at = data.feed(FeedRef.Popular, data.settings.value.feedSort, data.settings.value.feedTime).state.value.posts.indexOf(first)
        rule.onNodeWithTag("feed").performScrollToIndex(at)
        rule.onAllNodes(hasContentDescription(first.title, substring = true)).onFirst().performClick()
        waitFor(hasContentDescription("Next thread"))
        picture("thread")
        rule.onNodeWithTag("thread").performScrollToIndex(1)
        picture("thread-comments")
        rule.onNodeWithContentDescription("Next thread").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Next thread").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Previous thread").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Search comments").performClick()
        rule.onNodeWithText("Search comments").performTextInput("the")
        waitFor(hasText("1 of", substring = true))
        rule.onNodeWithContentDescription("Next match").performClick()
        picture("thread-search")
        rule.onNodeWithContentDescription("Close search").performClick()
        rule.onNodeWithContentDescription("Save").performClick()
        rule.waitUntil(5000) { data.library.value.saved.any { it.id == first.id } }
        assertTrue(first.id in data.library.value.read)
        rule.onNodeWithContentDescription("Back").performClick()
        waitFor(hasTestTag("feed"))
        tab("Library")
        rule.onNodeWithText(first.title).assertIsDisplayed()
        picture("library")
    }

    @Test fun everyLayoutDraws() {
        openReader()
        for (l in FeedLayout.entries) {
            settings { it.copy(layout = l) }
            waitFor(hasTestTag(when (l) { FeedLayout.GALLERY -> "gallery"; FeedLayout.IMMERSIVE -> "immersive"; else -> "feed" }))
            Thread.sleep(1200)
            picture("layout-" + l.name.lowercase())
        }
    }

    @Test fun scrollingLoadsEveryPage() {
        openReader()
        val feed = data.feed(FeedRef.Popular, data.settings.value.feedSort, data.settings.value.feedTime)
        rule.waitUntil(60_000) {
            rule.onNodeWithTag("feed").performScrollToIndex(feed.state.value.posts.size - 1)
            feed.state.value.reachedEnd
        }
        assertTrue(feed.state.value.posts.size >= 140)
        assertEquals(feed.state.value.posts.size, feed.state.value.posts.map { it.id }.toSet().size)
    }

    @Test fun swipesSaveAndHideWithUndo() {
        openReader()
        fun posts() = data.feed(FeedRef.Popular, data.settings.value.feedSort, data.settings.value.feedTime).state.value.posts
        val post = posts().first()
        rule.onAllNodes(hasContentDescription(post.title, substring = true)).onFirst().performTouchInput { swipeRight(startX = width * 0.2f, endX = width * 0.9f) }
        rule.waitUntil(5000) { data.library.value.saved.any { it.id == post.id } }
        rule.onAllNodes(hasContentDescription(post.title, substring = true)).onFirst().performTouchInput { swipeLeft(startX = width * 0.9f, endX = width * 0.2f) }
        rule.waitUntil(5000) { post.id in data.library.value.hidden }
        assertFalse(posts().any { it.id == post.id })
        rule.onNodeWithText("Undo").performClick()
        rule.waitUntil(5000) { posts().firstOrNull()?.id == post.id }
        assertFalse(post.id in data.library.value.hidden)
    }

    @Test fun picturesAndVideoOpenFullScreen() {
        settings { it.copy(filters = FilterRules(hiddenTypes = PostType.entries.toSet() - PostType.GALLERY)) }
        openReader()
        rule.onAllNodes(SemanticsMatcher("picture") { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == "View full screen" }).onFirst().performClick()
        waitFor(hasContentDescription("Save picture"))
        rule.onNodeWithTag("media").performTouchInput { swipeLeft() }
        waitFor(hasText("2 of", substring = true))
        picture("viewer")
        rule.onNodeWithContentDescription("Back").performClick()
        settings { it.copy(filters = FilterRules(hiddenTypes = PostType.entries.toSet() - PostType.VIDEO)) }
        waitFor(SemanticsMatcher("video") { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == "Play video" })
        rule.onAllNodes(SemanticsMatcher("video") { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == "Play video" }).onFirst().performClick()
        waitFor(hasContentDescription("Play in a small window"))
        Thread.sleep(2500)
        shootScreen("video")
        rule.onNodeWithText("720p").performClick()
        rule.onNodeWithText("360p").performClick()
        rule.onNodeWithText("360p").assertExists()
        rule.onNodeWithContentDescription("Turn sound on").performClick()
        rule.onNodeWithContentDescription("Turn sound off").assertExists()
    }

    @Test fun muteListWorksAndSurvivesRecreation() {
        tab("Settings")
        rule.onNodeWithText("Muted").performClick()
        rule.onNodeWithTag("mute-Words in titles").performTextInput("kettle")
        rule.onNodeWithTag("mute-Words in titles").performImeAction()
        rule.waitUntil(5000) { data.settings.value.filters.keywords == listOf("kettle") }
        picture("muted")
        rule.activityRule.scenario.recreate()
        waitFor(hasContentDescription("Stop muting kettle"))
        val s = data.feed(FeedRef.Search("kettle"), data.settings.value.feedSort, data.settings.value.feedTime)
        rule.runOnUiThread { s.refresh() }
        rule.waitUntil(5000) { s.state.value.reachedEnd }
        assertTrue(s.state.value.posts.none { "kettle" in it.title.lowercase() })
    }

    @Test fun everySettingsPageOpens() {
        for (p in listOf("Look", "Browsing", "Muted", "Privacy", "Backup", "Reader", "About")) {
            tab("Settings")
            if (p == "Reader") rule.onNodeWithText("The app's own feed, shown with sample posts").performScrollTo().performClick() else rule.onAllNodesWithText(p).onFirst().performScrollTo().performClick()
            rule.onNodeWithContentDescription("Back").assertIsDisplayed()
            picture("settings-" + p.lowercase())
            rule.onNodeWithContentDescription("Back").performClick()
            rule.waitForIdle()
        }
    }

    @Test fun communitiesAndCustomFeeds() {
        tab("Communities")
        rule.onNodeWithContentDescription("New custom feed").performClick()
        rule.onNode(isDialog()).assertExists()
        rule.onNodeWithText("Name").performTextInput("Evening")
        rule.onAllNodes(hasText("Communities") and androidx.compose.ui.test.hasSetTextAction()).onFirst().performTextInput("books, r/science, not a name")
        rule.onNodeWithText("Some names are not valid and will be left out").assertExists()
        rule.onNodeWithText("Save").performClick()
        rule.waitUntil(5000) { data.library.value.feeds.singleOrNull()?.communities == listOf("books", "science") }
        rule.onNodeWithText("Evening").assertIsDisplayed()
        picture("communities")
    }

    private fun frontApp() = InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow?.packageName?.toString()
    private fun waitForApp(name: String) {
        val end = System.currentTimeMillis() + 20_000
        while (frontApp() != name && System.currentTimeMillis() < end) Thread.sleep(200)
        assertEquals(name, frontApp())
    }

    /** Skipped unless the real RedReader is on the device. tools/device_check.sh installs it and runs this. */
    @Test fun homeOpensPlacesInRedReader() {
        assumeTrue("RedReader is not installed", RedReader.isInstalled(reader))
        settings { it.copy(tabs = AppSettings.DEFAULT_TABS, theme = ThemeMode.DARK) }
        waitFor(hasTestTag("home"))
        assertEquals("Reddit's website is not loaded", 0, count("live"))
        picture("home")
        rule.onNodeWithText("Top").performClick()
        rule.onNodeWithText("This week").performClick()
        // Choosing a sort opens nothing by itself. Android's first answer about which app is in front can take a moment.
        Thread.sleep(2000)
        waitForApp(reader.packageName)
        rule.onNodeWithText("Popular").performClick()
        waitForApp(RedReader.PACKAGE)
        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        waitForApp(reader.packageName)
        tab("Communities")
        rule.onNodeWithText("r/space").performScrollTo().performClick()
        waitForApp(RedReader.PACKAGE)
        assertEquals(listOf("space"), data.library.value.visits.map { it.community })
        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        waitForApp(reader.packageName)
        settings { it.copy(readIn = ReadIn.WEBSITE) }
        tab("Reddit")
        waitFor(hasTestTag("live"))
    }

    /** tools/device_check.sh runs this again on small screens with large and bold text. */
    @Test fun tabLabelsAreNeverCut() {
        for (tabs in listOf(AppSettings.DEFAULT_TABS, Tab.entries.toList())) {
            settings { it.copy(tabs = tabs, theme = ThemeMode.DARK) }
            val screen = reader.resources.configuration.run { "${screenWidthDp}dp-x$fontScale-bold${if (android.os.Build.VERSION.SDK_INT >= 31) fontWeightAdjustment else 0}" }
            val sizes = mutableListOf<String>()
            val cut = mutableListOf<String>()
            for (t in tabs) {
                val label = rule.onNode(hasText(t.label) and hasAnyAncestor(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)), useUnmergedTree = true).fetchSemanticsNode()
                val laid = mutableListOf<TextLayoutResult>()
                rule.runOnUiThread { label.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(laid) }
                val r = laid.single()
                // The width the letters want, whatever they were given.
                val wanted = r.multiParagraph.maxIntrinsicWidth
                sizes += "${t.label}: letters $wanted px, given ${r.size.width} px, most it could have ${r.layoutInput.constraints.maxWidth} px, text scale ${r.layoutInput.density.fontScale}"
                if (wanted > r.size.width + 1) cut += t.label
            }
            shootScreen("tabs-${tabs.size}-$screen")
            File(reader.getExternalFilesDir("shots"), "tabs-${tabs.size}-$screen.txt").writeText(sizes.joinToString("\n") + "\n")
            assertEquals(sizes.joinToString("\n"), emptyList<String>(), cut)
        }
    }

    private fun LiveWeb.ask(script: String): String {
        val answered = CountDownLatch(1)
        var answer = ""
        rule.runOnUiThread { view.evaluateJavascript(script) { answer = it.trim('"'); answered.countDown() } }
        answered.await(5, TimeUnit.SECONDS)
        return answer
    }

    /** The page is invented, with the names Reddit is reported to use. That Reddit still uses them can only be seen on Reddit. */
    @Test fun theStyleSheetHidesWhatItShouldAndNothingElse() {
        val page = """<!DOCTYPE html><html><body class="rpl-scroll-lock">
            <reddit-header-small id="bar"><header><a id="open-app-header-cta">Open App</a></header></reddit-header-small>
            <shreddit-post id="kettle" post-title="My new kettle"></shreddit-post><shreddit-post id="other" post-title="My new teapot"></shreddit-post>
            <configured-xpromo-modal id="sheet">Get the app</configured-xpromo-modal><script>window.ready = 1</script></body></html>"""
        fun LiveWeb.shown(id: String) = ask("getComputedStyle(document.getElementById('$id')).display") != "none"
        fun LiveWeb.show() {
            rule.runOnUiThread { view.loadDataWithBaseURL("https://www.reddit.com/r/test/", page, "text/html", "utf-8", null) }
            rule.waitUntil(20_000) { ask("window.ready === 1 && document.readyState") == "complete" }
        }
        var made: LiveWeb? = null
        rule.runOnUiThread { made = LiveWeb.create(rule.activity, data, false) {} }
        val live = made!!
        try {
            val muted = AppSettings(filters = FilterRules(keywords = listOf("kettle")))
            rule.runOnUiThread { live.apply(muted) }
            live.show()
            assertFalse("Reddit's bar", live.shown("bar")); assertFalse("the muted post", live.shown("kettle"))
            assertTrue("other posts", live.shown("other")); assertTrue("Reddit's app sheet is not ours to hide", live.shown("sheet"))
            assertEquals("rpl-scroll-lock", live.ask("document.body.className"))
            // Changed while the page is open.
            rule.runOnUiThread { live.apply(AppSettings(hideSiteBar = false)) }
            rule.waitUntil(5_000) { live.shown("bar") }
            assertFalse("the Open App button", live.shown("open-app-header-cta")); assertTrue("no longer muted", live.shown("kettle"))
        } finally {
            rule.runOnUiThread { live.destroy() }
        }
    }

    @Test fun everyThemeAndVeryLargeText() {
        openReader()
        for (p in Palette.entries) for (dark in listOf(false, true)) {
            settings { it.copy(palette = p, theme = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, amoled = dark && p == Palette.GRAPHITE) }
            Thread.sleep(300)
            picture("theme-${p.name.lowercase()}-${if (dark) "dark" else "light"}")
        }
        settings { it.copy(textScale = 1.6f, spacing = 1.5f, palette = Palette.FERN, theme = ThemeMode.DARK) }
        picture("large-text-feed")
        tab("Settings")
        picture("large-text-settings")
        assertEquals(0, count("feed"))
    }
}
