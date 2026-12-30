package app.infinityreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ReadingTest {
    private fun post(id: String, title: String = "Title $id", community: String = "Test", author: String = "someone", type: PostType = PostType.TEXT,
        url: String = "", domain: String = "", body: String = "", flair: String? = null, nsfw: Boolean = false, spoiler: Boolean = false) =
        Post(id, community, author, title, body, url, domain, type = type, flair = flair, isNsfw = nsfw, isSpoiler = spoiler)

    // --- Listing format ---

    @Test fun oneBrokenEntryDoesNotLoseThePage() {
        val page = RedditJson.parseListing("""{"kind":"Listing","data":{"after":"t3_b","children":[
            {"kind":"t3","data":{"id":"a","title":"Good"}},{"kind":"t3","data":{"title":"No id"}},{"kind":"t3"},7,null,
            {"kind":"t3","data":{"id":"b","title":"Tom &amp; Jerry &lt;3","edited":false,"created_utc":1.5}}]}}""")
        assertEquals(listOf("a", "b"), page.items.map { it.id })
        assertEquals("Tom & Jerry <3", page.items[1].title)
        assertEquals(1500L, page.items[1].createdAt)
        assertNull(page.items[1].editedAt)
        assertEquals("t3_b", page.after)
    }

    @Test fun rubbishIsReportedAsMalformedNotACrash() {
        for (bad in listOf("", "<html>blocked</html>", "[]", "{}", "{\"data\":{}}", "null", "{\"data\":{\"children\":3}}", "[".repeat(20_000))) {
            try { RedditJson.parseListing(bad); fail("accepted: ${bad.take(20)}") } catch (e: ProviderException.Malformed) { }
            try { RedditJson.parseThread(bad); fail("accepted: ${bad.take(20)}") } catch (e: ProviderException.Malformed) { }
        }
    }

    @Test fun galleryKeepsOrderAndSkipsMissingPictures() {
        val p = RedditJson.parseListing("""{"data":{"children":[{"kind":"t3","data":{"id":"g","title":"G","url":"https://x.test/gallery/g",
            "gallery_data":{"items":[{"media_id":"two"},{"media_id":"gone"},{"media_id":"one","caption":"First"}]},
            "media_metadata":{"one":{"s":{"u":"https://i.test/1.jpg?a=1&amp;b=2","x":10,"y":20}},"two":{"s":{"u":"https://i.test/2.jpg","x":30,"y":40}}}}}]}}""").items.single()
        assertEquals(PostType.GALLERY, p.type)
        assertEquals(listOf("https://i.test/2.jpg", "https://i.test/1.jpg?a=1&b=2"), p.images.map { it.url })
        assertEquals("First", p.images[1].caption)
    }

    @Test fun videoQualityNeverExceedsTheLimitUnlessItMust() {
        val v = VideoRef(listOf(VideoVariant("720p", 720, "b"), VideoVariant("360p", 360, "a")), 1280, 720, 5, true)
        assertEquals("b", v.pick(1080)!!.url); assertEquals("a", v.pick(480)!!.url); assertEquals("a", v.pick(144)!!.url)
    }

    // --- Filters ---

    @Test fun keywordsMatchWholeWords() {
        val f = PostFilter(FilterRules(keywords = listOf("cat", "elect*", "c++", " "), hideNsfw = false))
        assertEquals(HideReason.KEYWORD, f.reason(post("1", "My CAT, asleep")))
        assertNull(f.reason(post("2", "Education and concatenation")))
        assertEquals(HideReason.KEYWORD, f.reason(post("3", "Election night")))
        assertEquals(HideReason.KEYWORD, f.reason(post("4", "Learning C++ slowly")))
        assertEquals(HideReason.KEYWORD, f.reason(post("5", "Fine", body = "a cat")))
    }

    @Test fun eachRuleHidesForItsOwnReason() {
        val f = PostFilter(FilterRules(communities = listOf("r/Noise"), authors = listOf("u/Loud"), flairs = listOf("meme"), domains = listOf("www.bad.test"),
            hiddenTypes = setOf(PostType.VIDEO), hideSpoilers = true, hideRead = true))
        assertEquals(HideReason.COMMUNITY, f.reason(post("1", community = "noise")))
        assertEquals(HideReason.AUTHOR, f.reason(post("1", author = "LOUD")))
        assertEquals(HideReason.FLAIR, f.reason(post("1", flair = "Dank Memes")))
        assertEquals(HideReason.DOMAIN, f.reason(post("1", domain = "news.bad.test")))
        assertNull(f.reason(post("1", domain = "notbad.test")))
        assertEquals(HideReason.TYPE, f.reason(post("1", type = PostType.VIDEO)))
        assertEquals(HideReason.NSFW, f.reason(post("1", nsfw = true)))
        assertEquals(HideReason.SPOILER, f.reason(post("1", spoiler = true)))
        assertEquals(HideReason.READ, f.reason(post("1"), read = setOf("1")))
        assertNull(f.reason(post("1", community = "Noise"), openedCommunity = "noise"))
    }

    @Test fun duplicatesByLinkAndByTitle() {
        val d = DuplicateDetector()
        assertNull(d.check(post("1", type = PostType.LINK, url = "https://www.site.test/a?utm_source=x")))
        assertEquals("1", d.check(post("2", "Something else entirely", type = PostType.LINK, url = "https://site.test/a/")))
        assertNull(d.check(post("3", "A long enough title to compare here")))
        assertEquals("3", d.check(post("4", "a LONG enough title, to compare: here!")))
        assertNull(d.check(post("5", "Short one"))); assertNull(d.check(post("6", "Short one")))
    }

    // --- Comments ---

    private fun c(id: String, depth: Int = 0, parent: String? = null, vararg replies: CommentNode, score: Int = 1, at: Long = 0, pinned: Boolean = false) =
        Comment(id, parent, "author_$id", "body of $id", score, at, depth, replies.toList(), isPinned = pinned)

    private val tree = listOf(
        c("a", 0, "p", c("a1", 1, "a", c("a11", 2, "a1")), MoreComments("m", "a", 4, 1), score = 5, at = 10),
        c("b", 0, "p", score = 50, at = 5), c("d", 0, "p", c("d1", 1, "d"), score = 1, at = 20, pinned = true),
    )

    @Test fun flattenAndCollapse() {
        assertEquals(listOf("a", "a1", "a11", "m", "b", "d", "d1"), CommentTree.flatten(tree).map { it.node.id })
        val shut = CommentTree.flatten(tree, setOf("a"))
        assertEquals(listOf("a", "b", "d", "d1"), shut.map { it.node.id })
        assertTrue(shut[0].isCollapsed); assertEquals(6, shut[0].hiddenCount)
    }

    @Test fun jumping() {
        val rows = CommentTree.flatten(tree)
        assertEquals(4, CommentTree.nextTopLevel(rows, 0)); assertEquals(0, CommentTree.nextTopLevel(rows, -1)); assertNull(CommentTree.nextTopLevel(rows, 6))
        assertEquals(0, CommentTree.previousTopLevel(rows, 4)); assertNull(CommentTree.previousTopLevel(rows, 0))
        assertEquals(1, CommentTree.parentIndex(rows, 2)); assertEquals(0, CommentTree.parentIndex(rows, 3)); assertNull(CommentTree.parentIndex(rows, 0))
        assertNull(CommentTree.nextTopLevel(emptyList(), 0)); assertNull(CommentTree.previousTopLevel(emptyList(), 3)); assertNull(CommentTree.parentIndex(rows, 99))
    }

    @Test fun searchFindsCommentsInsideClosedThreads() {
        assertEquals(listOf("a11"), CommentTree.search(tree, "BODY OF A11"))
        assertEquals(listOf("a1", "a"), CommentTree.ancestors(tree, "a11"))
        assertTrue(CommentTree.search(tree, "  ").isEmpty())
    }

    @Test fun sortingKeepsPinnedFirstAndUnloadedRepliesLast() {
        assertEquals(listOf("d", "b", "a"), CommentTree.sort(tree, CommentSort.TOP).map { it.id })
        assertEquals(listOf("d", "a", "b"), CommentTree.sort(tree, CommentSort.NEW).map { it.id })
        val inner = (CommentTree.sort(tree, CommentSort.OLD).first { it.id == "a" } as Comment).replies
        assertTrue(inner.last() is MoreComments)
    }

    @Test fun veryDeepChainsDoNotOverflow() {
        var n = c("x0", 10_000, "x1")
        for (i in 1..10_000) n = c("x$i", 10_000 - i, "x${i + 1}", n)
        assertEquals(10_001, CommentTree.flatten(listOf(n)).size)
        assertEquals(10_000, CommentTree.countReplies(n))
    }

    // --- Links ---

    @Test fun trackingIsRemovedAndNothingElse() {
        assertEquals("https://a.test/p?id=7#top", Links.sanitize("https://a.test/p?utm_source=x&id=7&fbclid=abc#top"))
        assertEquals("https://a.test/p", Links.sanitize("https://a.test/p?utm_medium=1"))
        assertEquals("https://a.test/p?q=utm_source", Links.sanitize("https://a.test/p?q=utm_source"))
        assertEquals("https://a.test/#/x?utm_source=1", Links.sanitize("https://a.test/#/x?utm_source=1"))
    }

    @Test fun onlyOrdinaryAddressesMayLeaveTheApp() {
        for (ok in listOf("https://a.test", "http://a.test/x?y=1")) assertTrue(ok, Links.isSafeToOpen(ok))
        for (bad in listOf("javascript:alert(1)", "intent://x#Intent;end", "file:///data/x", "content://x/y", "data:text/html,x", "https://", "", "https://reddit.com@evil.test/", "market://x", "http:evil"))
            assertFalse(bad, Links.isSafeToOpen(bad))
    }

    @Test fun redditAddresses() {
        fun p(u: String) = Links.parseReddit(u)
        assertEquals(RedditLink.Front, p("https://www.reddit.com/"))
        assertEquals(RedditLink.ToFeed(FeedRef.Sub("Android"), Sort.TOP, TimeRange.WEEK), p("https://old.reddit.com/r/Android/top/?t=week"))
        assertEquals(RedditLink.ToFeed(FeedRef.Popular), p("https://reddit.com/r/popular"))
        assertEquals(RedditLink.ToFeed(FeedRef.Custom("a1+b2", listOf("a1", "b2"))), p("https://www.reddit.com/r/a1+b2/"))
        assertEquals(RedditLink.ToThread("abc123", "Android", "def4"), p("https://www.reddit.com/r/Android/comments/abc123/some_title/def4/?context=3"))
        assertEquals(RedditLink.ToThread("abc123", null, null), p("https://redd.it/abc123"))
        assertEquals(RedditLink.ToThread("abc123", null, null), p("https://www.reddit.com/comments/abc123"))
        assertEquals(RedditLink.ToFeed(FeedRef.Search("night sky", "space")), p("https://www.reddit.com/r/space/search/?q=night+sky&restrict_sr=1"))
        assertEquals(RedditLink.ToUser("some-one"), p("https://www.reddit.com/user/some-one"))
        assertTrue(p("https://www.reddit.com/r/Android/s/AbCdEf") is RedditLink.Other)
        assertTrue(p("https://www.reddit.com/r/Android/wiki/index") is RedditLink.Other)
        assertNull(p("https://notreddit.com/r/Android")); assertNull(p("https://reddit.com.evil.test/r/a")); assertNull(p("not a url"))
    }

    @Test fun builtAddressesReadBackTheSame() {
        for (ref in listOf(FeedRef.Popular, FeedRef.All, FeedRef.Sub("Android"), FeedRef.Search("a & b=c", "space"), FeedRef.Search("caf\u00e9 100%"))) {
            assertEquals(ref, (Links.parseReddit(Links.webUrl(ref)) as RedditLink.ToFeed).ref)
        }
        assertEquals("https://www.reddit.com/r/a1+b2/top/?t=month", Links.webUrl(FeedRef.Custom("Mine", listOf("a1", "b2")), Sort.TOP, TimeRange.MONTH))
    }

    @Test fun titlesFromPagesAndAddresses() {
        assertEquals("My new phone", Links.titleFromUrl("https://www.reddit.com/r/Android/comments/abc123/my_new_phone/"))
        assertNull(Links.titleFromUrl("https://www.reddit.com/r/Android/")); assertNull(Links.titleFromUrl("https://www.reddit.com/comments/abc123"))
        assertEquals("My new phone", Links.cleanTitle("My new phone : r/Android")); assertEquals("My new phone", Links.cleanTitle("My new phone - Reddit"))
        assertEquals("Ratio 3:1 explained", Links.cleanTitle("Ratio 3:1 explained"))
        assertEquals("https://redd.it/abc", Links.findReddit("Look at this: https://redd.it/abc. Good, eh? https://a.test"))
        assertNull(Links.findReddit("nothing here https://a.test"))
    }

    @Test fun communityNamesAsPeopleTypeThem() {
        for (s in listOf("Android", "r/Android", "/r/Android/", " Android ", "https://www.reddit.com/r/Android/")) assertEquals("Android", Links.communityName(s))
        for (s in listOf("", "two words", "a/b", "../x", "r/")) assertNull(s, Links.communityName(s))
    }

    // --- Markdown ---

    private fun text(s: String) = (Markdown.parse(s).single() as MdBlock.Paragraph).text

    @Test fun inlineStyles() {
        assertEquals(listOf(MdSpan("a "), MdSpan("b", setOf(MdStyle.BOLD)), MdSpan(" c "), MdSpan("d", setOf(MdStyle.ITALIC)), MdSpan(" e "), MdSpan("f", setOf(MdStyle.STRIKE))), text("a **b** c *d* e ~~f~~"))
        assertEquals(listOf(MdSpan("x", setOf(MdStyle.BOLD, MdStyle.ITALIC))), text("***x***"))
        assertEquals(listOf(MdSpan("snake_case_word")), text("snake_case_word"))
        assertEquals(listOf(MdSpan("2 * 3 * 4")), text("2 * 3 * 4"))
        assertEquals(listOf(MdSpan("a*b*", setOf(MdStyle.CODE))), text("`a*b*`"))
        assertEquals(listOf(MdSpan("*not*")), text("\\*not\\*"))
        assertEquals(listOf(MdSpan("secret", setOf(MdStyle.SPOILER))), text(">!secret!<"))
        assertEquals(listOf(MdSpan("x"), MdSpan("2 a", setOf(MdStyle.SUPER))), text("x^(2 a)"))
        assertEquals(listOf(MdSpan("bold ", setOf(MdStyle.BOLD)), MdSpan("both", setOf(MdStyle.BOLD, MdStyle.ITALIC))), text("**bold *both***"))
    }

    @Test fun linksInText() {
        assertEquals(listOf(MdSpan("here", link = "https://a.test/x_(y)")), text("[here](https://a.test/x_(y))"))
        assertEquals(listOf(MdSpan("See "), MdSpan("https://a.test/p", link = "https://a.test/p"), MdSpan(".")), text("See https://a.test/p."))
        assertEquals(listOf(MdSpan("ask "), MdSpan("r/Android", link = "r/Android"), MdSpan(" or "), MdSpan("/u/me_2", link = "u/me_2")), text("ask r/Android or /u/me_2"))
        assertEquals("either/or stays", text("either/or stays").single().text)
        assertEquals("https://www.reddit.com/wiki", text("[w](/wiki)").single().link)
    }

    @Test fun blocks() {
        val b = Markdown.parse("# Head\n\none\ntwo  \nthree\n\n> q1\n> > deep\n\n- a\n  - b\n3. c\n\n---\n\n    code *x*\n\n|a|b|\n|--|:-:|\n|1|2|3|\n|4|\n\n```\nfence\n```")
        assertEquals("Head", (b[0] as MdBlock.Heading).text.single().text)
        assertEquals("one two\nthree", (b[1] as MdBlock.Paragraph).text.single().text)
        assertTrue((b[2] as MdBlock.Quote).blocks[1] is MdBlock.Quote)
        assertEquals(listOf(0, 1, 0), b.subList(3, 6).map { (it as MdBlock.ListItem).depth }); assertEquals("3.", (b[5] as MdBlock.ListItem).marker)
        assertEquals(MdBlock.Rule, b[6]); assertEquals("code *x*", (b[7] as MdBlock.Code).text)
        val t = b[8] as MdBlock.Table
        assertEquals(2, t.header.size); assertTrue(t.rows.all { it.size == 2 }); assertTrue(t.rows[1][1].isEmpty())
        assertEquals("fence", (b[9] as MdBlock.Code).text)
    }

    @Test fun hostileTextFinishesQuickly() {
        val start = System.nanoTime()
        for (s in listOf("*".repeat(5000), "[".repeat(5000), "[a](".repeat(1500), ">".repeat(5000), "**a ".repeat(1500), "`".repeat(5000), "_a".repeat(3000), "^(".repeat(2000), "|".repeat(3000) + "\n|--|--|", ">!".repeat(3000), "~~".repeat(3000)))
            assertNotNull(Markdown.parse(s))
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue("took $ms ms", ms < 5000)
    }

    @Test fun plainTextHidesSpoilers() {
        assertEquals("The end: (spoiler) ok", Markdown.plain("The **end**: >!he left!< ok"))
    }

    @Test fun addressesForRedReader() {
        assertEquals("https://www.reddit.com/r/space/search/?q=blue+moon&restrict_sr=on", Links.forRedReader(Links.webUrl(FeedRef.Search("blue moon", "space"))))
        assertEquals("https://www.reddit.com/search/?q=blue+moon", Links.forRedReader(Links.webUrl(FeedRef.Search("blue moon"))))
        assertEquals("https://www.reddit.com/r/a1+b2/top/?t=week", Links.forRedReader(Links.webUrl(FeedRef.Custom("x", listOf("a1", "b2")), Sort.TOP, TimeRange.WEEK)))
        // The words a person typed are never rewritten, even when they look like the setting.
        assertEquals("https://www.reddit.com/r/space/search/?q=restrict_sr%3D1&restrict_sr=on", Links.forRedReader(Links.webUrl(FeedRef.Search("restrict_sr=1", "space"))))
        assertEquals("https://www.reddit.com/r/space/comments/abc/x/", Links.forRedReader("https://www.reddit.com/r/space/comments/abc/x/?utm_source=share"))
        for (bad in listOf("https://example.com/r/space/", "https://reddit.com.evil.test/r/a/", "intent://reddit.com/r/a/#Intent;end", "https://user@reddit.com/r/a/", "javascript:1", ""))
            assertEquals(bad, null, Links.forRedReader(bad))
    }
}
