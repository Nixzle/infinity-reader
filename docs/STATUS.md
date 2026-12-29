# Status, 29 December 2026

| | Written | Compiled | Tested | On a real phone |
|---|---|---|---|---|
| `core` engine | Yes | Yes | 54 tests pass | No |
| `app` screens, native reader | Yes | Yes | 11 journeys pass on an emulator | No |
| Live tab: controls, waiting and no-connection screens | Yes | Yes | Pass on an emulator | No |
| Live tab: **Reddit's pages loading and working** | Yes | Yes | **No** | **No** |
| App lock, small-window video, saving pictures, backup files | Yes | Yes | **No** | **No** |

## Build 0.1.0 (7)

Source `2864f03597ae`. Signed APK SHA-256 `8c445bffc1a0799ea7969334b1d6c0602025a628c42c9f2c4d9d386a32b9f1ed`.

Checked on an Android 15 emulator with no route to the internet: install, start, upgrade over an earlier build, opening a Reddit link, being stopped by the system, low memory, turning, a tablet-sized screen, a theme change, and 4,000 random touches. No crash or freeze. Lint has no errors. 127 shipped libraries checked against OSV, none with a known problem.

| Measured on the emulator | |
|---|---|
| Cold start, median of 12 | 595 ms |
| Warm start, median of 12 | 186 ms |
| Memory after start, no page loaded | 63 MB |
| APK | 5.5 MB |

These compare one build with the next. They say nothing about a real phone. Scrolling, battery and network use have not been measured.

## Known limits

- **Reddit refused the build server.** In early test runs the emulator reached Reddit by mistake, and Reddit answered "You've been blocked by network security". That is usual for data-centre addresses. Whether a home or mobile connection is served has to be tried on a phone. The tests are now cut off from the internet by a firewall.
- Muting on the live site relies on names Reddit uses inside its pages (`shreddit-post` and its attributes). They have not been checked against the current site.
- The autoplay settings may not stop silent previews on the live site.
- Post-type filters, layouts, swipes and comment tools work only in the sample reader.
- Android 10 or later. English only.

## Next

1. Try the live tab on a real phone: Popular, sorting, search, back, full-screen video, saving a picture, muting a word.
2. Try app lock, small-window video, and a backup made and restored.
3. Record the phone, Android version and results here.
