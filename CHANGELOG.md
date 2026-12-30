# Changelog

Versions are MAJOR.MINOR.PATCH. The build number rises with every release and is never reused.

## 0.2.0, build 10 (30 December 2026)

- **Native reading, with no website and no sign-in.** When RedReader is installed, everything chosen here opens in it: feeds, sorts, custom feeds, searches, saved posts and shared links. The Reddit tab becomes a home page of places to go. Back returns to it.
- Reddit's website is not loaded at all in that case, so its "Open App" button and app sheet are gone with it. Settings, Browsing, or the menu, switches back to the website.
- Without RedReader the app works as before.

## 0.1.1, build 9 (30 December 2026)

- Reddit's own top bar is hidden on the live site, because this app has one already. Settings, Browsing turns it back on.
- Reddit's "Open App" button is hidden.
- Tab names are never cut off on narrow screens or with large or bold text. Seen on a real phone: "Communities" lost its last letter.

Reddit's "Get the best of Reddit in the app" sheet is not touched. See docs/DECISION.md.

## 0.1.0, build 7 (29 December 2026)

First version: guest browsing of Reddit's website with native controls, and a native reader with sample posts.
