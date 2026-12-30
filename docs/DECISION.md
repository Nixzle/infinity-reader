# Architecture decision, 29 December 2026

## The constraint

Reported consistently by several independent articles, each citing Reddit's own announcements:

| Date | What happens |
|---|---|
| 31 October 2026 | Reddit stops accepting new requests for public API access |
| 13 November 2026 | RSS ends |
| 12 January 2027 | Access starts closing for apps that have not registered |
| March 2027 | Remaining public API access ends |

Reddit's Responsible Builder Policy (updated 16 December 2026) was read directly. It requires approval before accessing Reddit data through its services, and routes new apps to its Developer Platform, whose apps are installed into communities. That is not a way to build a phone client. Reddit's developer site and API terms could not be opened from the build environment, so the dates above should be confirmed there.

## The options

| | Fork a client | Original app | Modify the official app |
|---|---|---|---|
| Works after March 2027 | No, unless Reddit makes an agreement | Yes, for the website part | Probably, until an update breaks it |
| Access is approved | No | No API used; the website is used as a browser uses it | No |
| Licence duties | AGPL-3.0 or GPL-3.0 on the whole app | Free choice | Cannot redistribute Reddit's app |
| Upkeep | 140,000 to 220,000 lines, tied to the API being closed | Small, testable core | Tied to weekly releases by someone else |
| Freedom of design | Limited by an older view-based interface | Full | Very limited |

## The decision

An original app in Kotlin and Compose, with two ways to read:

1. **Live site.** Reddit's public website in a locked-down web view, as a guest. The app identifies itself truthfully, reads nothing out of the page and leaves paid advertising alone. The only addition is a style sheet. It hides posts on the person's own mute list, Reddit's "Open App" button and, unless turned off, Reddit's own top bar.
2. **Native reader.** All screens talk to one interface, `ContentProvider`. Today it is fed by `SampleSource`. An approved source would be a new `JsonSource` and one changed line in `AppData`.

No donor code was copied. Two modules rather than many: the engine that can be tested without Android, and the app.

Plain checksummed files are used instead of a database. The data is small, and this keeps storage testable without a device.

## Reddit's "get the app" sheet

On a real phone, 29 December 2026, Reddit's site covered Popular with a sheet headed "Get the best of Reddit in the app". Reddit confirmed in May 2026 that it was testing a sheet on phones that guests who visit often cannot close. Whether this one can be closed has not been established.

The app does not hide it or undo the scroll lock that comes with it. If it can be closed, that is one tap. If it cannot, it is Reddit turning a guest away, and getting round that is outside this project's rules. A test makes sure the style sheet never touches it.

## Why not build on RedReader

It is the strongest alternative (see COMPARISON). Its code may be reused under GPL-3.0, but its access to Reddit may not: anyone who builds it needs a key of their own, and Reddit stopped giving those out on 31 October 2026.

## Left out on purpose

- Accounts, voting, commenting, posting, inbox, chat and moderation. The owner asked for guest reading only.
- Unapproved API routes: borrowed client identities, private endpoints and page scraping.
