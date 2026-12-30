# Privacy and security

| Subject | How it is handled |
|---|---|
| Accounts and tokens | None. The app has no sign-in and stores no credentials. |
| Cookies | Reddit's website sets its own. They can be cleared at any time, or at every start. Third-party cookies are off. |
| Reporting | None in the app. The web component's own usage reporting is switched off in the manifest. |
| Permissions | Internet, network state, biometric prompt. No storage permission. |
| Web component | No file or content access, no location, no pop-up windows, no mixed content. No bridge from page scripts to the app. Only Reddit addresses load inside; others go to the browser. |
| Links from the page | Only http and https may leave. `intent:`, `file:`, `javascript:` and addresses with hidden user names are refused. |
| RedReader | When it is used, it receives the address of what was chosen, with tracking removed, and nothing else. What it does next is covered by its own privacy policy. Only real Reddit addresses are handed over. The mute list does not reach it: RedReader has its own list of blocked communities. |
| Mute list | Turned into a style sheet with every special character escaped, so a word cannot become code. Tested with hostile input. |
| History off | Nothing about what was opened is kept, including communities. |
| Stored data | Settings, saved posts and history in the app's private folder. Android cloud backup is off. |
| Backup file | AES-256-GCM, key from PBKDF2-HMAC-SHA256 with 310,000 rounds. A changed or foreign file is refused. |
| Unencrypted traffic | Refused by the network security settings. |
| Library problems | Each build checks shipped libraries against the OSV database and stops on a finding. It found CVE-2026-102554 in Guava, now fixed. |

**Known gaps.** Reddit can still recognise a guest by address and device, as it can in any browser. Data in the private folder is protected by Android, not encrypted again. No outside security review has been done.
