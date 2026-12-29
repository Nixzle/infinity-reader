# Infinity Reader

An Android app for reading Reddit as a guest. No account, no advertising code, no usage reporting.

**State: 0.1.0, built and tested on an emulator, not yet on a real phone.** See [docs/STATUS.md](docs/STATUS.md) for exactly what has and has not been checked.

- **Reddit** tab: Reddit's own public website inside the app, with native controls around it: feeds, sorting, pinned communities, custom feeds, saved posts, history, muted words, clean links, find in page and an app lock.
- **Reader** tab (off by default): the app's own feed, comments and media viewer. It shows invented sample posts, because Reddit stopped accepting new API clients on 31 October 2026.

Independent project. Not made by, connected with or approved by Reddit.

## Build

JDK 21 and the Android SDK are needed. Everything else is fetched at the versions in `gradle/libs.versions.toml`.

```
./gradlew :core:test            # engine tests, no Android needed
./gradlew :app:assembleDebug    # app/build/outputs/apk/debug
```

Android 10 (API 29) or later. Signing, installing, upgrading and going back: [docs/RELEASING.md](docs/RELEASING.md).

## Layout

- `core/` plain Kotlin: listing parser, source interface, cache, retry and rate limit, filters, comment tree, Markdown, links, settings, storage, encrypted backup, colours. No Android imports.
- `app/` Jetpack Compose screens and the web component.
- `tools/` device checks, vulnerability check, library update report.

No licence has been chosen yet, so all rights are reserved. Third-party notices are in [NOTICE](NOTICE).
