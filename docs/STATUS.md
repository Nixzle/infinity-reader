# Status, 29 December 2026

| | Written | Compiled | Tested | On a real phone |
|---|---|---|---|---|
| `core` engine | Yes | Yes, with Kotlin 2.0.21 | 53 tests pass | No |
| `app` screens | Yes | **No** | **No** | No |
| Device journeys, `JourneyTest` | Yes | **No** | **No** | No |
| Build workflow | Yes | Not run | Not run | |
| Live Reddit website in the app | Yes | **No** | **No** | No |

The core was compiled with the compiler inside Gradle 8.14.9 and older coroutines and serialization libraries, not the versions in `gradle/libs.versions.toml`.

There are no speed, memory, battery or size figures. None have been measured.

## Known limits

- The live tab depends on Reddit's website. Reddit may show prompts to use its app, ask for a sign-in on some pages, or refuse a web view.
- Muting on the live site relies on names Reddit uses inside its pages (`shreddit-post` and its attributes). These came from general knowledge, not from checking the current site.
- Filters by post type, layouts, swipes and comment tools work only in the sample reader.
- Unloaded replies in the sample cannot be opened.
- English only.

## Next

1. Build, and fix what the compiler finds.
2. Get the core tests, lint and library check passing with the pinned versions.
3. Run `tools/device_check.sh` on an emulator.
4. Look at every picture it saves.
5. Try the live tab on a real phone.
6. Only then fill in numbers and claims.
