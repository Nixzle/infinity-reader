package app.infinityreader.core

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class KeepingTest {
    @get:Rule val folder = TemporaryFolder()

    private fun obj(s: String) = Json.parseToJsonElement(s) as JsonObject
    private val item = SavedItem("p1", "A title", "https://a.test", "Test", 5)

    // --- Settings ---

    private val changed = AppSettings(
        theme = ThemeMode.SCHEDULE, darkFromHour = 21, amoled = true, palette = Palette.CLAY, textScale = 1.2f, layout = FeedLayout.IMMERSIVE,
        postSwipeStart = SwipeAction.SHARE, commentIndent = 20, autoplay = Autoplay.NEVER, playbackSpeed = 1.5f, tabs = listOf(Tab.READER, Tab.SETTINGS), startTab = Tab.READER,
        appLock = true, freshGuest = true, hideSiteBar = false, readIn = ReadIn.WEBSITE, filters = FilterRules(keywords = listOf("a", "b c"), hiddenTypes = setOf(PostType.GIF), hideNsfw = false, hideRead = true),
    )

    @Test fun settingsSurviveARoundTrip() = assertEquals(changed, SettingsCodec.fromJson(SettingsCodec.toJson(changed)))

    @Test fun damagedValuesFallBackOneByOne() {
        val s = SettingsCodec.fromJson(obj("""{"version":2,"theme":"PURPLE","textScale":99,"commentIndent":"x","amoled":true,"tabs":["NOPE"],"startTab":"LIBRARY","filters":7,"future":{"a":1}}"""))
        assertEquals(ThemeMode.SYSTEM, s.theme); assertEquals(1.6f, s.textScale); assertEquals(12, s.commentIndent)
        assertTrue(s.amoled); assertEquals(AppSettings.DEFAULT_TABS, s.tabs); assertEquals(FilterRules(), s.filters)
    }

    @Test fun oldSettingsAreCarriedOver() {
        val s = SettingsCodec.fromJson(obj("""{"version":1,"black":true,"swipeStart":"SHARE","swipeEnd":"NONE","blockedWords":["x"],"layout":"COMPACT"}"""))
        assertTrue(s.amoled); assertEquals(SwipeAction.SHARE, s.postSwipeStart); assertEquals(SwipeAction.NONE, s.postSwipeEnd)
        assertEquals(listOf("x"), s.filters.keywords); assertEquals(FeedLayout.COMPACT, s.layout)
    }

    @Test fun settingsTabCanNeverBeLost() {
        val s = AppSettings(tabs = listOf(Tab.LIVE, Tab.LIVE), startTab = Tab.READER).normalised()
        assertEquals(listOf(Tab.LIVE, Tab.SETTINGS), s.tabs); assertEquals(Tab.LIVE, s.startTab)
    }

    @Test fun darkByTheClock() {
        val night = AppSettings(theme = ThemeMode.SCHEDULE, darkFromHour = 20, lightFromHour = 7)
        assertTrue(night.isDark(false, 23)); assertTrue(night.isDark(false, 3)); assertFalse(night.isDark(true, 7)); assertFalse(night.isDark(true, 12))
        val odd = night.copy(darkFromHour = 9, lightFromHour = 17)
        assertTrue(odd.isDark(false, 9)); assertFalse(odd.isDark(false, 17))
    }

    // --- Files ---

    @Test fun aDamagedFileFallsBackToThePreviousOne() {
        val f = File(folder.root, "x.json"); val s = SafeFile(f)
        assertEquals(SafeFile.Source.NONE, s.read().source)
        s.write("one"); s.write("two"); assertEquals("two", s.read().text)
        f.writeText(f.readText().dropLast(1) + "?")
        assertEquals(SafeFile.Read("one", SafeFile.Source.PREVIOUS), s.read())
        // Saving over a damaged file must not replace the good fallback with the damage.
        s.write("three"); f.writeText("garbage"); assertEquals("one", s.read().text)
    }

    @Test fun aHalfFinishedSaveIsIgnored() {
        val f = File(folder.root, "x.json"); val s = SafeFile(f); s.write("good")
        File(f.path + ".tmp").writeText("half a fi")
        assertEquals("good", s.read().text); s.write("next"); assertEquals("next", s.read().text)
    }

    @Test fun storeOpensWhateverIsOnDisk() {
        File(folder.root, "settings.json").writeBytes(ByteArray(300) { it.toByte() }); File(folder.root, "library.json").writeText("")
        val store = LocalStore(folder.root)
        assertEquals(AppSettings(), store.loadSettings()); assertEquals(LibraryData(), store.loadLibrary())
        store.save(changed); assertEquals(changed, LocalStore(folder.root).loadSettings())
        store.clear(); assertEquals(AppSettings(), store.loadSettings())
    }

    // --- Library ---

    @Test fun libraryRoundTripAndEdits() {
        var d = LibraryEdits.toggleSaved(LibraryData(), item)
        d = LibraryEdits.opened(d, item, true); d = LibraryEdits.opened(d, item.copy(at = 9), true); d = LibraryEdits.togglePin(d, "Android")
        d = LibraryEdits.putFeed(d, CustomFeed("Mine", listOf("a1", "b2"))); d = LibraryEdits.putFeed(d, CustomFeed("mine", listOf("c3")))
        d = LibraryEdits.visited(LibraryEdits.visited(d, "Android", 1), "android", 2); d = LibraryEdits.rememberScroll(d, "k", "p1:4"); d = LibraryEdits.hide(d, "z", true)
        assertEquals(d, LibraryCodec.fromJson(LibraryCodec.toJson(d)))
        assertEquals(1, d.history.size); assertEquals(9L, d.history[0].at); assertEquals(listOf(CustomFeed("mine", listOf("c3"))), d.feeds)
        assertEquals(listOf(Visit("Android", 2, 2)), d.visits)
        assertTrue(LibraryEdits.toggleSaved(d, item).saved.isEmpty()); assertTrue(LibraryEdits.togglePin(d, "ANDROID").pinned.isEmpty())
        assertEquals(LibraryData(), LibraryEdits.opened(LibraryData(), item, false)); assertTrue(LibraryEdits.hide(d, "z", false).hidden.isEmpty())
    }

    @Test fun listsHaveACeiling() {
        var d = LibraryData()
        repeat(LibraryEdits.MAX_SCROLL + 50) { d = LibraryEdits.rememberScroll(d, "k$it", "v") }
        assertEquals(LibraryEdits.MAX_SCROLL, d.scroll.size); assertFalse("k0" in d.scroll); assertTrue("k249" in d.scroll)
        d = LibraryData(read = (0 until LibraryEdits.MAX_READ).map { "$it" }.toSet())
        d = LibraryEdits.opened(d, item, true); assertEquals(LibraryEdits.MAX_READ, d.read.size); assertTrue("p1" in d.read); assertFalse("0" in d.read)
    }

    @Test fun frequentFavoursRecent() {
        val now = 100 * LibraryData.DAY
        val d = LibraryData(visits = listOf(Visit("old", 10, 0), Visit("now", 6, now), Visit("few", 1, now)))
        assertEquals(listOf("now", "old", "few"), d.frequent(now))
    }

    // --- Backup ---

    @Test fun backupOpensOnlyWithItsPassword() {
        val c = Backup.Contents(changed, LibraryData(saved = listOf(item)))
        val bytes = Backup.seal(c, "correct horse".toCharArray())
        assertEquals(c, Backup.open(bytes, "correct horse".toCharArray()))
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("A title"))
        try { Backup.open(bytes, "wrong horse".toCharArray()); fail() } catch (e: Backup.WrongPassword) { }
        assertFalse(bytes.contentEquals(Backup.seal(c, "correct horse".toCharArray())))
    }

    @Test fun tamperedOrForeignFilesAreRefused() {
        val bytes = Backup.seal(Backup.Contents(AppSettings(), LibraryData()), "correct horse".toCharArray())
        for (i in listOf(12, 30, bytes.size - 1)) {
            val bad = bytes.copyOf().also { it[i] = (it[i] + 1).toByte() }
            try { Backup.open(bad, "correct horse".toCharArray()); fail("byte $i") } catch (e: Backup.WrongPassword) { }
        }
        val greedy = bytes.copyOf().also { it[7] = 0x7f }
        for (bad in listOf(ByteArray(0), "hello".toByteArray(), bytes.copyOf(20), greedy)) try { Backup.open(bad, "correct horse".toCharArray()); fail() } catch (e: Backup.NotABackup) { }
        try { Backup.seal(Backup.Contents(AppSettings(), LibraryData()), "short".toCharArray()); fail() } catch (e: IllegalArgumentException) { }
    }

    // --- Cache and network manners ---

    private class Now(var t: Long = 1_000_000) : Clock { override fun now() = t }

    @Test fun cacheDropsDamagedEntriesAndStaysSmall() {
        val now = Now(); val c = DiskCache(folder.root, 3000, now)
        c.put("a", "hello\nworld"); assertEquals(DiskCache.Entry("hello\nworld", now.t), c.get("a"))
        folder.root.listFiles()!!.single().let { it.writeText(it.readText().replace("world", "w0rld")) }
        assertNull(c.get("a")); assertEquals(0, folder.root.listFiles()!!.size)
        repeat(20) { c.put("k$it", "x".repeat(500)) }
        assertTrue(c.size() <= 3000); c.clear(); assertEquals(0, c.size())
    }

    private fun resilient(now: Now, cache: Boolean = true, perMinute: Int = 60, slept: MutableList<Long> = ArrayList(), source: suspend (Int) -> String): ResilientSource {
        var n = 0
        return ResilientSource({ _, _ -> source(n++) }, if (cache) DiskCache(folder.newFolder(), clock = now) else null, now, { slept += it; now.t += it }, maxPerMinute = perMinute)
    }

    @Test fun shortFailuresAreRetriedWithGrowingPauses() = runBlocking {
        val slept = ArrayList<Long>()
        val r = resilient(Now(), slept = slept) { if (it < 2) throw ProviderException.Offline() else "ok" }
        assertEquals("ok", r.get("/x", emptyMap()).text); assertEquals(listOf(500L, 1000L), slept)
    }

    @Test fun permanentFailuresAreNotRetried() = runBlocking {
        var calls = 0
        val r = resilient(Now()) { calls++; throw ProviderException.Forbidden("no") }
        try { r.get("/x", emptyMap()); fail() } catch (e: ProviderException.Forbidden) { }
        assertEquals(1, calls)
    }

    @Test fun offlineShowsTheLastAnswerAndSaysSo() = runBlocking {
        val now = Now(); var online = true
        val r = resilient(now) { if (online) "saved" else throw ProviderException.Offline() }
        assertFalse(r.get("/x", mapOf("a" to "1")).fromCache)
        assertEquals(Fetched("saved", fromCache = true, stale = false), r.get("/x", mapOf("a" to "1")))
        online = false; now.t += 3_600_000
        assertEquals(Fetched("saved", fromCache = true, stale = true), r.get("/x", mapOf("a" to "1")))
        try { r.get("/other", emptyMap()); fail() } catch (e: ProviderException.Offline) { }
    }

    @Test fun slowDownIsObeyedWithoutAskingAgain() = runBlocking {
        val now = Now(); var calls = 0
        val r = resilient(now, cache = false) { calls++; if (it == 0) throw ProviderException.RateLimited(30_000) else "ok" }
        repeat(3) { try { r.get("/x", emptyMap()); fail() } catch (e: ProviderException.RateLimited) { } }
        assertEquals(1, calls); now.t += 30_000
        assertEquals("ok", r.get("/x", emptyMap()).text)
    }

    @Test fun neverMoreThanTheAllowedRequestsInAnyMinute() = runBlocking {
        val now = Now(); val times = ArrayList<Long>()
        val r = resilient(now, cache = false, perMinute = 5) { times += now.t; now.t += 100; "ok" }
        repeat(23) { r.get("/x$it", emptyMap()) }
        for (t in times) assertTrue(times.count { it in t until t + 60_000 } <= 5)
    }

    // --- Feed ---

    private val provider = Now().let { now -> ListingProvider("sample", "Sample", true, ResilientSource(SampleSource(), null, now, sleep = { now.t += it })) }
    private fun pager(ref: FeedRef, sort: Sort = Sort.HOT, rules: FilterRules = FilterRules(), read: Set<String> = emptySet(), hidden: Set<String> = emptySet()) =
        FeedPager(provider, ref, sort, TimeRange.ALL, rules, read, hidden)

    private suspend fun FeedPager.all(): FeedState { var s = FeedState(); var n = 0; while (!s.reachedEnd) { s = next(s); check(n++ < 100) }; return s }

    @Test fun pagingReachesTheEndWithoutRepeats() = runBlocking {
        for (sort in Sort.entries) for (ref in listOf(FeedRef.Popular, FeedRef.Sub("TrailNotes"), FeedRef.Custom("Two", listOf("MapMakers", "QuietBooks")))) {
            val s = pager(ref, sort).all()
            assertTrue("$ref $sort", s.posts.isNotEmpty()); assertEquals(s.posts.size, s.posts.map { it.id }.toSet().size)
        }
        val all = pager(FeedRef.Popular).all()
        assertEquals(150, all.posts.size); assertEquals(mapOf(HideReason.DUPLICATE to 1), all.hidden)
        assertEquals(PostType.entries.toSet(), all.posts.map { it.type }.toSet())
    }

    @Test fun feedKeepsLoadingWhenAWholePageIsFiltered() = runBlocking {
        val s = pager(FeedRef.Popular, rules = FilterRules(hiddenTypes = PostType.entries.toSet() - PostType.GIF)).next(FeedState())
        assertTrue(s.posts.isNotEmpty()); assertTrue(s.posts.all { it.type == PostType.GIF }); assertTrue(s.hiddenTotal > 50)
    }

    @Test fun aFailureHalfWayLosesNoPosts() = runBlocking {
        var broken = true
        val flaky = object : ContentProvider by provider {
            override suspend fun feed(ref: FeedRef, sort: Sort, time: TimeRange, after: String?, limit: Int) = when (after) {
                null -> Page(listOf(Post("a", "T", "x", "First"), Post("b", "T", "x", "Second")), "m1")
                "m1" -> if (broken) throw ProviderException.Offline() else Page(listOf(Post("c", "T", "x", "Third")), null)
                else -> error("unexpected")
            }
        }
        val p = FeedPager(flaky, FeedRef.All, Sort.HOT, TimeRange.ALL, FilterRules(), emptySet(), emptySet())
        val one = p.next(FeedState())
        assertEquals(listOf("a", "b"), one.posts.map { it.id }); assertFalse(one.reachedEnd)
        try { p.next(one); fail() } catch (e: ProviderException.Offline) { }
        broken = false
        val two = p.next(one)
        assertEquals(listOf("a", "b", "c"), two.posts.map { it.id }); assertTrue(two.reachedEnd)
    }

    @Test fun hiddenAndReadPostsStayAway() = runBlocking {
        val ids = pager(FeedRef.Popular).next(FeedState()).posts.map { it.id }
        val s = pager(FeedRef.Popular, rules = FilterRules(hideRead = true), read = setOf(ids[0]), hidden = setOf(ids[1])).next(FeedState())
        assertFalse(ids[0] in s.posts.map { it.id }); assertFalse(ids[1] in s.posts.map { it.id })
    }

    @Test fun aServiceThatRepeatsItsMarkerCannotLoopForEver() = runBlocking {
        val stuck = object : ContentProvider by provider {
            override suspend fun feed(ref: FeedRef, sort: Sort, time: TimeRange, after: String?, limit: Int) = Page(listOf(Post("same", "T", "a", "b")), "same_marker")
        }
        val s = FeedPager(stuck, FeedRef.All, Sort.HOT, TimeRange.ALL, FilterRules(), emptySet(), emptySet()).next(FeedState())
        assertTrue(s.reachedEnd); assertEquals(1, s.posts.size)
    }

    @Test fun everySampleThreadOpens() = runBlocking {
        for (p in pager(FeedRef.Popular).all().posts) {
            val t = provider.thread(p.id, CommentSort.BEST)
            assertEquals(p.id, t.post.id); assertTrue(p.id, SampleSource.isSampleId(p.id))
            val rows = CommentTree.flatten(t.comments)
            assertEquals(rows.size, rows.map { it.node.id }.toSet().size)
            assertTrue(p.id, rows.count { it.node is Comment } in 1..140)
            rows.forEach { r -> (r.node as? Comment)?.let { Markdown.parse(it.body) } }
        }
        try { provider.thread("nope", CommentSort.BEST); fail() } catch (e: ProviderException.NotFound) { }
        assertEquals(listOf("RepairBench"), provider.communities("bench").map { it.name })
        val found = pager(FeedRef.Search("kettle angle")).all().posts
        assertTrue(found.isNotEmpty()); assertTrue(found.all { "kettle" in it.title.lowercase() })
    }

    @Test fun nothingInTheSampleIsRealOrLive() = runBlocking {
        for (p in pager(FeedRef.Popular).all().posts) {
            val urls = listOf(p.url) + p.images.map { it.url } + p.video?.variants.orEmpty().map { it.url }
            assertTrue("${p.id} $urls", urls.all { it.isEmpty() || it.startsWith("sample://") || it.startsWith("asset://") || it.startsWith("file:///android_asset/") || it.startsWith("https://example.com/") })
        }
    }

    @Test fun whatWasOpenedInRedReaderIsRemembered() {
        val thread = "https://www.reddit.com/r/space/comments/abc12/a_new_moon/?utm_source=x"
        var d = LibraryEdits.went(LibraryData(), thread, 5, true)
        assertEquals(SavedItem("abc12", "A new moon", "https://www.reddit.com/r/space/comments/abc12/a_new_moon/", "space", 5), d.history.single()); assertTrue("abc12" in d.read)
        // A title that is already known is better than one guessed from an address.
        d = d.copy(saved = listOf(SavedItem("zz9", "The real title", "https://www.reddit.com/r/diy/comments/zz9/x/", "diy", 1)))
        d = LibraryEdits.went(d, "https://redd.it/zz9", 6, true)
        assertEquals("The real title", d.history.first().title); assertEquals("diy", d.history.first().community)
        d = LibraryEdits.went(d, "https://www.reddit.com/r/space/top/?t=week", 7, true); assertEquals(listOf(Visit("space", 1, 7)), d.visits)
        assertEquals(d, LibraryEdits.went(d, "https://www.reddit.com/r/popular/hot/", 8, true)); assertEquals(d, LibraryEdits.went(d, thread, 9, false))
    }
}
