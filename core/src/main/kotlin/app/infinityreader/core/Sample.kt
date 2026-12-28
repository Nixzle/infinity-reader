package app.infinityreader.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlin.random.Random

/**
 * Invented communities, posts and comments, written out in the documented listing format so that
 * the real parser, pager and cache are exercised. Nothing here came from Reddit.
 */
class SampleSource(private val clock: Clock = Clock.System) : JsonSource {

    private class Seed(
        val community: String, val title: String, val body: String = "", val kind: PostType = PostType.TEXT,
        val flair: String? = null, val link: String = "", val spoiler: Boolean = false, val pinned: Boolean = false,
    )

    private class Entry(val id: String, val seed: Seed, val title: String, val author: String, val score: Int, val ageMinutes: Int, val comments: Int)

    private val entries: List<Entry> = build()
    private val byId = entries.associateBy { it.id }

    override suspend fun get(path: String, params: Map<String, String>): String {
        val parts = path.split('/').filter { it.isNotEmpty() }
        return when {
            parts.firstOrNull() == "comments" -> thread(byId[parts.getOrNull(1)] ?: throw ProviderException.NotFound("That post"))
            path == "/subreddits/search" -> communities(params["q"].orEmpty())
            path == "/search" -> listing(find(entries, params["q"].orEmpty()), params)
            parts.firstOrNull() == "r" && parts.size == 3 -> {
                val names = parts[1].split('+').map { it.lowercase() }.toSet()
                val pool = if (parts[1] == "popular" || parts[1] == "all") entries else entries.filter { it.seed.community.lowercase() in names }
                if (pool.isEmpty()) throw ProviderException.NotFound("r/${parts[1]}")
                if (parts[2] == "search") listing(find(pool, params["q"].orEmpty()), params) else listing(sorted(pool, parts[2], params["t"]), params)
            }
            else -> throw ProviderException.NotFound(path)
        }
    }

    private fun find(pool: List<Entry>, q: String): List<Entry> {
        val words = q.lowercase().split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return pool.filter { e -> val hay = "${e.title} ${e.seed.body} ${e.seed.community} ${e.author}".lowercase(); words.all { it in hay } }
    }

    private fun sorted(pool: List<Entry>, sort: String, t: String?): List<Entry> {
        val window = when (t) { "hour" -> 60; "day" -> 1440; "week" -> 10_080; "month" -> 43_200; else -> Int.MAX_VALUE }
        return when (sort) {
            "new" -> pool.sortedBy { it.ageMinutes }
            "top" -> pool.filter { it.ageMinutes <= window }.sortedByDescending { it.score }
            "rising" -> pool.filter { it.ageMinutes < 1440 }.sortedByDescending { it.score / (it.ageMinutes + 30.0) }
            "controversial" -> pool.filter { it.ageMinutes <= window }.sortedByDescending { it.comments.toDouble() / (it.score + 10) }
            else -> pool.sortedWith(compareByDescending<Entry> { it.seed.pinned && pool.all { p -> p.seed.community == it.seed.community } }
                .thenByDescending { it.score / Math.pow(it.ageMinutes / 60.0 + 2, 1.4) })
        }
    }

    private fun listing(all: List<Entry>, params: Map<String, String>): String {
        val limit = params["limit"]?.toIntOrNull()?.coerceIn(1, 100) ?: 25
        val from = params["after"]?.removePrefix("t3_")?.let { id -> all.indexOfFirst { it.id == id } + 1 } ?: 0
        val slice = all.drop(from).take(limit)
        val after = slice.lastOrNull()?.takeIf { from + slice.size < all.size }?.let { "t3_" + it.id }
        return wrap(slice.map(::post), after).toString()
    }

    private fun communities(q: String): String = wrap(COMMUNITIES.filter { q.isBlank() || q.lowercase() in "${it.name} ${it.title} ${it.description}".lowercase() }.map { c ->
        kind("t5", buildJsonObject {
            put("display_name", c.name.p()); put("title", c.title.p()); put("public_description", c.description.p())
            put("subscribers", JsonPrimitive(c.members)); put("over18", JsonPrimitive(false))
        })
    }, null).toString()

    private fun post(e: Entry): JsonObject = kind("t3", buildJsonObject {
        val s = e.seed
        val rnd = Random(e.id.hashCode())
        put("id", e.id.p()); put("subreddit", s.community.p()); put("author", e.author.p()); put("title", e.title.p())
        put("selftext", s.body.p()); put("is_self", JsonPrimitive(s.kind == PostType.TEXT))
        put("permalink", "/r/${s.community}/comments/${e.id}/sample/".p())
        put("score", JsonPrimitive(e.score)); put("upvote_ratio", JsonPrimitive(0.71 + rnd.nextInt(28) / 100.0))
        put("num_comments", JsonPrimitive(e.comments)); put("created_utc", JsonPrimitive(clock.now() / 1000 - e.ageMinutes * 60L))
        put("edited", if (rnd.nextInt(9) == 0) JsonPrimitive(clock.now() / 1000 - e.ageMinutes * 30L) else JsonPrimitive(false))
        put("spoiler", JsonPrimitive(s.spoiler)); put("stickied", JsonPrimitive(s.pinned)); put("over_18", JsonPrimitive(false))
        put("link_flair_text", s.flair?.p() ?: JsonNull)
        val (w, h) = SIZES[rnd.nextInt(SIZES.size)]
        when (s.kind) {
            PostType.TEXT -> { put("domain", "self.${s.community}".p()); put("url", "https://example.com/sample/${e.id}".p()) }
            PostType.LINK -> {
                put("domain", s.link.substringAfter("://").substringBefore('/').p()); put("url", s.link.p())
                put("preview", preview("sample://image/${e.id}/1200x630.jpg", 1200, 630))
            }
            PostType.IMAGE -> {
                put("domain", "sample.invalid".p()); put("url", "sample://image/${e.id}/${w}x$h.jpg".p()); put("post_hint", "image".p())
                put("preview", preview("sample://image/${e.id}/${w}x$h.jpg", w, h))
            }
            PostType.GIF -> { put("domain", "sample.invalid".p()); put("url", "file:///android_asset/sample_loop.gif#${e.id}".p()); put("preview", preview("", 480, 270)) }
            PostType.GALLERY -> {
                val n = 3 + rnd.nextInt(4)
                put("domain", "sample.invalid".p()); put("url", "https://example.com/sample/gallery/${e.id}".p()); put("is_gallery", JsonPrimitive(true))
                put("gallery_data", buildJsonObject {
                    put("items", JsonArray(List(n) { i -> buildJsonObject { put("media_id", "m$i".p()); put("caption", "Picture ${i + 1} of $n".p()) } }))
                })
                put("media_metadata", buildJsonObject {
                    repeat(n) { i ->
                        val (gw, gh) = SIZES[(rnd.nextInt(SIZES.size) + i) % SIZES.size]
                        put("m$i", buildJsonObject { put("s", buildJsonObject {
                            put("u", "sample://image/${e.id}-$i/${gw}x$gh.jpg".p()); put("x", JsonPrimitive(gw)); put("y", JsonPrimitive(gh))
                        }) })
                    }
                })
            }
            PostType.VIDEO -> {
                put("domain", "sample.invalid".p()); put("url", "https://example.com/sample/video/${e.id}".p())
                put("preview", preview("sample://image/${e.id}/1280x720.jpg", 1280, 720))
                put("secure_media", buildJsonObject { put("reddit_video", buildJsonObject {
                    put("fallback_url", "asset:///sample_720.mp4".p()); put("height", JsonPrimitive(720)); put("width", JsonPrimitive(1280))
                    put("duration", JsonPrimitive(12)); put("has_audio", JsonPrimitive(true))
                    put("variants", buildJsonArray { add(buildJsonObject { put("height", JsonPrimitive(360)); put("url", "asset:///sample_360.mp4".p()) }) })
                }) })
            }
        }
    })

    private fun thread(e: Entry): String {
        val rnd = Random(e.id.hashCode() * 31)
        var n = 0
        var budget = minOf(e.comments, 140)
        fun comment(parent: String, depth: Int, age: Int): JsonObject? {
            if (budget <= 0) return null
            budget--
            val id = e.id + "c" + n++
            val submitter = depth > 0 && rnd.nextInt(5) == 0
            val pinned = depth == 0 && n == 1 && rnd.nextInt(3) == 0
            val mine = (age * (0.4 + rnd.nextDouble() * 0.6)).toInt().coerceAtLeast(1)
            val replies = if (depth >= 7) 0 else rnd.nextInt(if (depth == 0) 5 else 3)
            val children = ArrayList<JsonElement>()
            repeat(replies) { comment(id, depth + 1, mine)?.let(children::add) }
            if (replies > 0 && rnd.nextInt(8) == 0) children += more(id, 2 + rnd.nextInt(20), rnd)
            return kind("t1", buildJsonObject {
                put("id", id.p()); put("parent_id", ((if (depth == 0) "t3_" else "t1_") + parent).p())
                put("author", (if (pinned) "sample_moderator" else if (submitter) e.author else AUTHORS[rnd.nextInt(AUTHORS.size)]).p())
                put("body", (if (pinned) PINNED else REPLIES[rnd.nextInt(REPLIES.size)]).p())
                put("score", JsonPrimitive(rnd.nextInt(-4, 420 / (depth + 1)))); put("score_hidden", JsonPrimitive(rnd.nextInt(14) == 0))
                put("created_utc", JsonPrimitive(clock.now() / 1000 - mine * 60L)); put("edited", JsonPrimitive(false))
                put("is_submitter", JsonPrimitive(submitter)); put("stickied", JsonPrimitive(pinned))
                put("distinguished", if (pinned) "moderator".p() else JsonNull)
                put("replies", if (children.isEmpty()) "".p() else wrap(children, null))
            })
        }
        val roots = ArrayList<JsonElement>()
        while (budget > 0) comment(e.id, 0, e.ageMinutes)?.let(roots::add)
        if (e.comments > 140) roots += more(e.id, e.comments - 140, rnd)
        return JsonArray(listOf(wrap(listOf(post(e)), null), wrap(roots, null))).toString()
    }

    private fun more(parent: String, count: Int, rnd: Random) = kind("more", buildJsonObject {
        put("id", "more${rnd.nextInt(1_000_000)}".p()); put("parent_id", "t1_$parent".p()); put("count", JsonPrimitive(count)); put("children", JsonArray(listOf("x".p())))
    })

    private fun build(): List<Entry> {
        val out = ArrayList<Entry>()
        val rnd = Random(20_270_112)
        val copies = 5
        repeat(copies) { round ->
            SEEDS.forEachIndexed { i, s ->
                val n = round * SEEDS.size + i
                val title = if (round == 0) s.title else s.title + FOLLOW_UPS[(i + round) % FOLLOW_UPS.size]
                val age = 6 + (round * 1700) + rnd.nextInt(1600)
                out += Entry("sample" + n.toString(36).padStart(3, '0'), if (round == 0) s else Seed(s.community, s.title, s.body, s.kind, s.flair, s.link + if (s.link.isEmpty()) "" else "/part-$round", s.spoiler),
                    title, AUTHORS[rnd.nextInt(AUTHORS.size)], (Math.pow(rnd.nextDouble(), 3.0) * 18_000).toInt() + 3, age, rnd.nextInt(3, 260))
            }
        }
        // The same link posted again elsewhere, so duplicate hiding has something to find.
        val link = out.first { it.seed.kind == PostType.LINK }
        out += Entry("sampledup", Seed("MapMakers", link.title, "", PostType.LINK, null, link.seed.link + "?utm_source=share&utm_medium=app"), link.title, "second_poster", 41, link.ageMinutes + 90, 12)
        return out
    }

    private fun wrap(children: List<JsonElement>, after: String?): JsonObject = kind("Listing", buildJsonObject {
        put("children", JsonArray(children)); put("after", after?.p() ?: JsonNull)
    })

    private fun kind(k: String, data: JsonObject) = buildJsonObject { put("kind", k.p()); put("data", data) }
    private fun preview(url: String, w: Int, h: Int) = buildJsonObject {
        put("images", JsonArray(listOf(buildJsonObject { put("source", buildJsonObject { put("url", url.p()); put("width", JsonPrimitive(w)); put("height", JsonPrimitive(h)) }) })))
    }
    private fun String.p() = JsonPrimitive(this)

    companion object {
        /** Longer than any real Reddit id, so the two can never be confused. */
        fun isSampleId(id: String): Boolean = id.startsWith("sample") && id.length in 9..10

        val COMMUNITIES = listOf(
            Community("TrailNotes", "Trail Notes", "Day walks, long walks and what went wrong on them.", 48_210),
            Community("TinyKitchens", "Tiny Kitchens", "Good food from one ring and a wobbly shelf.", 131_900),
            Community("NightSkyLog", "Night Sky Log", "What you saw, when, and with what.", 27_455),
            Community("RepairBench", "Repair Bench", "Fix it, or find out why you can't.", 88_032),
            Community("MapMakers", "Map Makers", "Maps drawn by hand, by code and by accident.", 19_704),
            Community("QuietBooks", "Quiet Books", "Slow reading and patient recommendations.", 64_118),
            Community("PocketGardens", "Pocket Gardens", "Balconies, window boxes and one brave tomato.", 72_640),
        )

        private val SIZES = listOf(1600 to 1067, 1200 to 1600, 1600 to 900, 1400 to 1400, 1080 to 1920)
        private val AUTHORS = listOf(
            "ferry_timetable", "moss_and_gravel", "second_kettle", "lantern_fish", "odd_socks_club", "paper_barometer", "hush_harbour",
            "copper_kelp", "left_at_the_oak", "wobbly_shelf", "north_by_nearly", "biscuit_tin_radio", "slow_puncture", "tide_table_tom",
        )
        private val FOLLOW_UPS = listOf(" (an update)", ", one month on", ": what I would change", ", second attempt", ": your questions answered", ", now with measurements")
        private const val PINNED = "**Sample thread.** Everything here is invented so the reader can be tested without a live connection.\n\n1. No real people are quoted\n2. Links go to example.com"

        private val SEEDS = listOf(
            Seed("TrailNotes", "Three days on the coast path with a tent that turned out to be a two-person sail", "The forecast said *light winds*. The forecast was wrong.\n\n## Day one\n\nStarted at the ferry, walked **19 km**, slept badly.\n\n## Day two\n\n- Found a hut\n- Shared soup with a retired surveyor\n- Learned what a *trig point* is\n\n> Peg the windward side first. Always.\n\nI wrote that on my hand and will not forget it.", flair = "Trip report"),
            Seed("TrailNotes", "First light from the saddle this morning", kind = PostType.IMAGE, flair = "Photo"),
            Seed("TrailNotes", "The whole ridge in six pictures, west to east", kind = PostType.GALLERY, flair = "Photo"),
            Seed("TrailNotes", "How much water do you really carry for a full day in summer?", "I take three litres and always bring one home. My partner takes one and always finishes mine.\n\nWhat is your actual number, and how hot is it where you walk?", flair = "Question"),
            Seed("TrailNotes", "Read this first: how we write trip reports", "Say where, when, how far and what you would do differently. Photos are welcome, exact locations of fragile places are not.", flair = "Guide", pinned = true),
            Seed("TinyKitchens", "One-pan lentils that taste like you own a second pan", "| Thing | Amount |\n|---|---|\n| Brown lentils | 200 g |\n| Onion | 1 large |\n| Cumin | 2 tsp |\n| Lemon | Half |\n\nFry the onion for longer than feels reasonable. Twenty minutes. Add the cumin for the last one, then lentils and 600 ml of water. Lemon at the end, *not before*.", flair = "Recipe"),
            Seed("TinyKitchens", "I measured every drawer and rebuilt the whole thing around a chopping board", kind = PostType.GALLERY, flair = "Before and after"),
            Seed("TinyKitchens", "Flatbread on a camping stove, start to finish", kind = PostType.VIDEO, flair = "Video"),
            Seed("TinyKitchens", "What is the one gadget you would replace the same day it broke?", "Mine is a bench scraper. It cost almost nothing and it is a knife, a spatula and a small bulldozer.", flair = "Question"),
            Seed("TinyKitchens", "Why your onions burn before they brown: heat, sugar and pan size", kind = PostType.LINK, link = "https://example.com/kitchen/browning-onions", flair = "Article"),
            Seed("NightSkyLog", "Four hours of the southern sky from a car park", kind = PostType.IMAGE, flair = "Photo"),
            Seed("NightSkyLog", "Satellite train crossing during a long exposure", kind = PostType.GIF, flair = "Clip"),
            Seed("NightSkyLog", "Beginner's log: what I could see with cheap binoculars in one month", "**Moon**: craters along the shadow line are far better than a full moon.\n\n**Jupiter**: four moons on a steady night. Lean on a fence post.\n\n**Orion's nebula**: a smudge, but *my* smudge.\n\nTotal cost was a second-hand pair and a lot of cold fingers.", flair = "Log"),
            Seed("NightSkyLog", "The ending of the comet story, for those who missed last week", ">!It broke into three pieces and the smallest one was the brightest.!<\n\nI did not expect that.", spoiler = true, flair = "News"),
            Seed("RepairBench", "Kettle that only worked when held at an angle, now works upright", "The base contact had a hairline crack in the solder.\n\n```\nresistance upright : open\nresistance tilted  : 0.4 ohm\nafter reflow       : 0.3 ohm\n```\n\nTen minutes of work after two years of tilting.", flair = "Fixed"),
            Seed("RepairBench", "Taking a stuck zip apart without ruining the jacket", kind = PostType.VIDEO, flair = "How to"),
            Seed("RepairBench", "Is it worth fixing a twenty-year-old lamp with a perished cable?", "The switch is fine, the brass is lovely, the cable crumbles when I look at it. I can get the right parts for the price of a sandwich.\n\nWhat should I check **before** I plug it in again?", flair = "Question"),
            Seed("RepairBench", "Every screw from a dead printer, sorted by size", kind = PostType.IMAGE, flair = "Photo"),
            Seed("MapMakers", "I walked every street in my suburb and drew it from memory afterwards", kind = PostType.IMAGE, flair = "Hand drawn"),
            Seed("MapMakers", "How contour lines were drawn before anyone could fly over a hill", kind = PostType.LINK, link = "https://example.com/maps/contours-before-flight", flair = "Article"),
            Seed("MapMakers", "Five attempts at the same island", kind = PostType.GALLERY, flair = "Process"),
            Seed("MapMakers", "What makes a map feel old? A short list", "1. Uneven line weight\n2. Lettering that bends with the coast\n3. Empty places left **empty**\n4. A border that took longer than the map\n\nPaper colour is last. It does the least work.", flair = "Discussion"),
            Seed("QuietBooks", "Books where almost nothing happens and you still stayed up late", "Looking for the kind where someone moves house, or a season changes, and that is the plot.\n\nThings I liked: long descriptions of weather, letters, people who are good at a craft.", flair = "Recommend me"),
            Seed("QuietBooks", "My shelf after a year of one in, one out", kind = PostType.IMAGE, flair = "Shelf"),
            Seed("QuietBooks", "Reading aloud changed how I hear bad sentences", "Not a rule, only something I noticed. If I run out of breath, the sentence was too long. If I get bored, so was the chapter.", flair = "Discussion"),
            Seed("PocketGardens", "The brave tomato, day 1 to day 74", kind = PostType.GALLERY, flair = "Progress"),
            Seed("PocketGardens", "Bees working the thyme, slowed down", kind = PostType.VIDEO, flair = "Video"),
            Seed("PocketGardens", "Which herbs forgive a week away in January?", "Going away, no neighbour to ask, north-facing balcony. Rosemary will be fine. I am worried about everything else.\n\nSee also r/TrailNotes, which is the reason I am away.", flair = "Question"),
            Seed("PocketGardens", "Rain gauge made from a jar, a ruler and optimism", kind = PostType.IMAGE, flair = "Build"),
            Seed("PocketGardens", "A plain guide to soil in containers, and why it sinks", kind = PostType.LINK, link = "https://example.com/garden/container-soil", flair = "Article"),
        )

        private val REPLIES = listOf(
            "This is the most useful thing I have read all week.",
            "I did exactly this and it held for about four years. The fifth year was my own fault.",
            "Small correction: it is the *other* side. Ask me how I know.",
            "> Peg the windward side first.\n\nPrinting this and taping it to the inside of the bag.",
            "Counterpoint: **don't**. Leave it a day, look at it again, then decide.",
            "How long did it take, start to finish? I have a free Sunday and too much confidence.",
            "Took me three tries. The first two are holding a door open now.",
            "Do you have a picture of the back? That is always where the truth is.",
            "There is a good explanation at [this page](https://example.com/notes/why-it-works), about halfway down.",
            "I would add one step:\n\n1. Stop\n2. Have a cup of tea\n3. Carry on",
            "The trick is `slow, then slower`. Nobody believes it until they try.",
            "My grandmother did it this way and she was right about most things.",
            "Genuine question: does it matter which way round it goes, or is that just habit?",
            "It matters. Heat rises, water falls, and glue does whatever it likes.",
            "Saving this for later, which means I will find it again in ~~two weeks~~ three years.",
            "I disagree, but politely. In a damp climate that would be soft by Tuesday.",
            "Fair point. I live somewhere dry and forget that other places have weather.",
            "The ending surprised me: >!it was the spare part all along!<",
            "Came here to say this. You said it better.",
            "What a lovely piece of work. The corner joints especially.",
            "If you do it again, measure from the middle. It hides the error at both ends.",
            "Numbers, because I was curious:\n\n- first try: 41 minutes\n- second try: 26\n- third try: 25, so that is the floor",
            "I read this out loud to the dog and he agrees with you.",
            "Thank you for writing down what went wrong. Most people only post the good photo.",
            "Same here. Mine still squeaks, but now it squeaks *with purpose*.",
            "Have you asked over at r/RepairBench? Somebody there will have the exact part in a tin.",
        )
    }
}
