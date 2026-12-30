package app.infinityreader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LookTest {
    @Test fun everyPaletteIsReadable() {
        for (p in Palette.entries) for (dark in listOf(false, true)) for (black in listOf(false, true)) {
            val s = Colours.scheme(p, dark, black)
            val where = "$p dark=$dark black=$black"
            val pairs = mapOf(
                "primary" to (s.onPrimary to s.primary), "primaryContainer" to (s.onPrimaryContainer to s.primaryContainer), "accent" to (s.onAccent to s.accent),
                "accentContainer" to (s.onAccentContainer to s.accentContainer), "error" to (s.onError to s.error), "errorText" to (s.error to s.surface),
            ) + listOf(s.background, s.surface, s.surfaceRaised, s.surfaceHigh).flatMapIndexed { i, b ->
                listOf("text$i" to (s.text to b), "quiet$i" to (s.textQuiet to b), "link$i" to (s.primary to b))
            }
            for ((name, c) in pairs) assertTrue("$where $name ${Colours.contrast(c.first, c.second)}", Colours.contrast(c.first, c.second) >= 4.5)
            assertTrue(where, Colours.contrast(s.outline, s.surface) >= 3.0)
            s.threads.forEach { assertTrue("$where line", Colours.contrast(it, s.surface) >= 2.0) }
            if (dark && black) assertEquals(0xFF000000.toInt(), s.background)
        }
    }

    @Test fun knownColours() {
        assertEquals(0xFFFF0000.toInt(), Colours.hsl(0f, 1f, 0.5f)); assertEquals(0xFF0000FF.toInt(), Colours.hsl(240f, 1f, 0.5f))
        assertEquals(21.0, Colours.contrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.01)
    }

    @Test fun muteListBecomesAStyleRule() {
        val css = LiveStyle.css(FilterRules(keywords = listOf("cat", "two words", "elect*"), communities = listOf("r/Noise", "../bad"), authors = listOf("u/some_one"), domains = listOf("www.a.test")))
        assertTrue("shreddit-post[post-title~=\"cat\" i]" in css); assertTrue("[post-title*=\"two\\20 words\" i]" in css); assertTrue("[post-title*=\"elect\" i]" in css)
        assertTrue("[subreddit-prefixed-name=\"r\\2f Noise\" i]" in css); assertTrue("[author=\"some\\5f one\" i]" in css); assertTrue("[domain=\"a\\2e test\" i]" in css)
        assertFalse("bad" in css); assertEquals("", LiveStyle.css(FilterRules()))
    }

    @Test fun redditsBarAndAppButtonAreHiddenButItsAppSheetIsNot() {
        val both = LiveStyle.page(AppSettings(filters = FilterRules(keywords = listOf("cat"))))
        for (part in listOf("#open-app-header-cta", "reddit-header-small", "header:has(#open-app-header-cta)", "post-title~=\"cat\"")) assertTrue(part, part in both)
        val kept = LiveStyle.page(AppSettings(hideSiteBar = false))
        assertTrue("#open-app-header-cta" in kept); assertFalse("reddit-header" in kept); assertFalse("header:has" in kept)
        // Reddit can use its sheet to turn guests away. Hiding it, or freeing the scroll it locks, would be getting round that.
        for (css in listOf(both, kept)) for (wall in listOf("configured-xpromo", "scroll-lock", "scroll-is-blocked", "bottom-sheet")) assertFalse(wall, wall in css)
        assertEquals(both.count { it == '{' }, both.count { it == '}' })
    }

    @Test fun aMutedWordCannotBreakOutOfTheRule() {
        for (evil in listOf("\"]{}*{display:none}", "</style><script>alert(1)</script>", "\\", "a\"b", "x\u0000\u2028y*", "');alert(1);('", "}")) {
            val css = LiveStyle.css(FilterRules(keywords = listOf(evil), authors = listOf(evil), domains = listOf(evil)))
            assertEquals(evil, 1, css.count { it == '{' }); assertEquals(evil, 1, css.count { it == '}' })
            assertEquals(evil, 0, css.count { it == '<' }); assertEquals(evil, css.split("[").size - 1, css.split("\" i]").size - 1)
            assertFalse("alert(" in css)
            val script = LiveStyle.script(css)
            assertFalse('\n' in script); assertFalse("</" in script); assertFalse('\u2028' in script)
        }
    }

    @Test fun aHugeMuteListIsCapped() {
        val huge = FilterRules(keywords = List(5000) { "w$it" }, communities = listOf("LastOne"), authors = listOf("lastperson"), domains = listOf("last.test"))
        val css = LiveStyle.css(huge)
        assertTrue(css.length < 300_000); assertTrue(LiveStyle.isFull(huge))
        // However many words there are, the communities, people and sites still count.
        assertTrue("LastOne" in css); assertTrue("lastperson" in css); assertTrue("last\\2e test" in css)
        val ordinary = FilterRules(keywords = List(60) { "w$it" }, communities = listOf("a1"))
        assertFalse(LiveStyle.isFull(ordinary)); assertTrue("\"w59\"" in LiveStyle.css(ordinary))
    }
}
