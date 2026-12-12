# RSSsplat

**RSSsplat** is a clean-room, portable, offline-first desktop RSS, Atom, RDF, and JSON Feed reader written in Go with a standalone desktop window (Wails v2). It is designed to live in a single folder on a USB flash drive and run on **Linux** and **Windows** while sharing one portable `./data/` folder. A separate universal **macOS** app supports Apple Silicon and Intel with private per-user storage.

**Current releases: desktop and Android v0.3.14-preview** — [downloads and checks](https://mguhlin.github.io/rsssplat/).

## Features
- **No browser required:** Runs in its own standalone desktop window (OS WebView2 on Windows, WebKitGTK on Linux, WKWebView on macOS).
- **Portable USB storage:** All feeds, articles, read/star states, tags, rules, settings, favicons, and cached embedded images are stored inside `./data/` next to the binary (`--data-dir` overrides the path).
- **Read aloud:** Listen to saved article text with installed local voices, pause/resume, stop and adjustable speed. Windows uses its speech voices; Linux needs eSpeak NG; Android selects an installed offline voice.
- **Feed folders:** Multi-select subscriptions and create a topic folder during the move; rename folders and collapse groups and remove a folder while keeping its feeds and saved articles.
- **6 View Modes:** Full Articles Stream, Compact Titles List, 3-Panel Vertical Split *(default)*, Card Grid, Magazine, and Horizontal Split.
- **Offline Reading with Images & Math:** Embedded article images and favicons are cached locally in `data/media/` with a configurable LRU cap (pinned favicons and starred-article images are preserved). Bundled offline KaTeX math rendering is included with zero external CDN calls.
- **Rules Engine & Tag Shortcuts:** Automate tagging, starring, marking read, deleting, notifications, and audio chimes. Quick-tag with `Alt+1`–`Alt+5`.
- **Import & Export:** OPML 2.0 subscriptions, JSON rules (`rsssplat-rules/v1`), Firefox Bookmarks HTML, and custom locale templates — all via native OS file pickers.
- **Stable desktop navigation:** Selecting articles, changing read/star state and using the keyboard preserve your subscription sidebar position.
- **Optional desktop/Android sync:** Share subscriptions, article headers, read/unread state, stars and reading position through one writable sync file. Sync starts off; local reading never requires a cloud account.
- **Safety & Recovery:** Untrusted feed HTML is sanitized in Go (`bluemonday` allowlist) before storage; SQLite checkpoints its WAL on clean shutdown before USB ejection; destructive bulk deletes automatically snapshot `reader.db` into `data/backups/`.

## Read aloud and feed folders

Choose **Read aloud** in an open article. **Pause / Resume**, **Stop**, and **Speech speed** control playback. Speech starts only on request and stops when you leave the article or reader. Android also stops when the app leaves the foreground. Saved article text is passed to the installed speech engine on this device; RSSSplat adds no online speech service. Refresh shared-list placeholders to download their text first.

- **Windows:** Uses installed Windows speech voices through Windows PowerShell and System.Speech. Speech integration is cross-built; native Windows audio remains unqualified.
- **Linux:** Install your distribution's `espeak-ng` package (for example, `sudo apt install espeak-ng` on Debian/Ubuntu). The older `espeak` executable is also supported. No separate engine is bundled in the portable ZIP. Missing engines produce setup guidance without changing saved articles.
- **macOS:** Uses the built-in `say` engine and installed system voice. Pause/resume, Stop and speed use local system controls; no voice service or helper download is added.
- **Android:** Uses the system text-to-speech engine with an installed offline voice matching the device language. Install a voice through Android's text-to-speech settings if one is unavailable. Pause/resume repeats the current short section; it does not resume at an exact word. Long articles are split into bounded sections. Physical-device voice/audio behavior remains unqualified.

Speed is saved on the current device. Changing desktop speed restarts the article; changing Android speed restarts its current section. Playback is foreground reading, rather than a background audio service. Text over the stated read-aloud size limit produces an error and stays available to read normally.

On **desktop**, choose **Organize feeds** in the subscription sidebar, check the feeds you want, and choose **Move selected…**. In that dialog, leave **Create new folder…** selected, enter a topic name and choose **Move subscriptions**. All selected subscriptions move into the new folder together. The same picker offers existing folders and **(No folder)**. **Select all subscriptions**, **Clear**, and **Done** help manage selection. Ctrl/Cmd-click also selects feeds; Shift selects a range of visible feeds. Cancelling a move preserves the selection and makes no data changes.

On **Android**, use **⋮ → Organize feeds**, check several subscriptions, and choose **Move selected…**. Enter a **New folder name** directly in the move dialog, or use its folder picker to choose an existing destination. **Move subscriptions** creates the new topic folder and moves the selection together. Cancelling the destination dialog returns to your selected subscriptions; **Select all subscriptions / Clear** toggles the whole list.

On both platforms, creation and the batch move are one database transaction: if a selected subscription has disappeared or a destination is invalid, no subscriptions move and no new folder is left behind. Saved articles, read/unread state and stars are preserved.

Single-subscription **⋮ → Move to folder…** uses the same destination dialog, including creating a new folder. Folder menus offer **Mark Folder as Read**, **Mark Folder as Unread**, rename and **Delete Folder (keep feeds)**. These read actions apply to every saved article across all subscriptions in the folder, including entries hidden by filters or pagination. On desktop, open the folder’s **⋮** menu (or right-click its heading). On Android, long-press the folder or choose **⋮ → Folder actions**; **Undo read changes** can reverse the last folder action. Select a folder heading to read its subscriptions together. Android's **⋮ → Folders** also manages groups; its add-feed dialog offers a folder selector. OPML import/export preserves folder groups, including empty folders. Android supports one folder level.

Folder membership travels with subscriptions through optional shared-file sync. Empty folders and collapse state stay local. Folders start collapsed each time the reader opens; expanding a folder keeps it open during that session, including Android screen recreation. Subscription deletion remains a separate, confirmed action that removes saved articles.

## Miguel's Reading Selections

[Download Miguel's Reading Selections (OPML)](https://mguhlin.github.io/rsssplat/downloads/MiguelsReads_RSSsplat.opml): 58 feed subscriptions selected by Miguel, organized into five topic folders. Import through **Settings → Import OPML Subscriptions** on desktop or **Settings → Get Miguel’s Reads** on Android (or import the OPML manually). The Android preview skips the collection's one HTTP address.

## Portable USB Folder Layout

```text
RSSsplat/
├── rsssplat-linux-amd64
├── rsssplat-linux-arm64        # (optional: build natively on an ARM64 Linux host)
├── rsssplat-windows-amd64.exe
├── rsssplat-windows-arm64.exe
└── data/
    ├── reader.db          # Shared SQLite database (pure Go)
    ├── media/             # Offline cached images & favicons (<sha256>.<ext>)
    ├── backups/           # Automatic pre-delete and manual snapshots
    └── logs/              # Bounded local diagnostic log
```

> **Before ejecting your USB drive:** Close RSSsplat cleanly so SQLite finishes its WAL checkpoint into `data/reader.db`.

## Checking Your CPU Architecture
- **Linux:** `uname -m` (`x86_64` → use `rsssplat-linux-amd64`; `aarch64` / `arm64` → build & use `rsssplat-linux-arm64`).
- **Windows:** In PowerShell run `$env:PROCESSOR_ARCHITECTURE` (or in cmd run `echo %PROCESSOR_ARCHITECTURE%`): `AMD64` → `rsssplat-windows-amd64.exe`; `ARM64` → `rsssplat-windows-arm64.exe`.

## Prerequisites & Runtime Notes

Source builds use Go 1.26 or newer and Node.js 20 or newer. Go/Wails, SQLite and browser dependencies are pinned by the module and frontend lockfiles.

- **Linux (`amd64` / `arm64`):** Requires host desktop libraries `libgtk-3` and `libwebkit2gtk-4.1`.
  - To compile from source on Debian 13 (trixie) / Ubuntu 24.04+ (works on both `amd64` and `arm64` Linux hosts):
    ```bash
    sudo apt update && sudo apt install -y pkg-config libgtk-3-dev libwebkit2gtk-4.1-dev
    ./scripts/build-portable.sh
    ```
- **Windows (`amd64` & `arm64`):** Uses the OS WebView2 Evergreen Runtime (preinstalled on Windows 11 and most Windows 10 machines). Both `amd64` and `arm64` Windows `.exe` binaries cross-compile directly from Linux with zero CGo (`CGO_ENABLED=0`). For air-gapped Windows 10 machines without WebView2, keep Microsoft's official WebView2 Evergreen Standalone Installer alongside the USB folder.

## Building From Source

```bash
./scripts/build-portable.sh
```

Or run tests and fuzz checks:

```bash
go vet ./internal/...
go test -race ./...
go test -fuzz=FuzzArticleHTML -fuzztime=5s ./internal/core/sanitize
go test -fuzz=FuzzParseOPML -fuzztime=5s ./internal/core/portable
```

## Languages and SplatWorks appearance

The interface uses the shared purple/neutral SplatWorks palette, compact reader controls, visible keyboard focus, and rainbow header. Choose English, Spanish, Vietnamese, Arabic, Chinese, Hindi or Urdu in Settings. Arabic and Urdu use RTL layout. Feed text, titles, folder names and tags remain as authored. Some diagnostics and long help text can fall back to English; translations are engineering drafts awaiting native-speaker review.

Optional translations are small JSON text packs in `languages/` beside the desktop binary, not language engines compiled into it. Delete an unwanted `es.json`, `vi.json`, `ar.json`, `zh.json`, `hi.json` or `ur.json` while the app is closed. Missing packs disappear from the selector and fall back to English. Restore them from this source folder. Keep English without extra packs with `RSSSPLAT_LANGUAGES='' ./scripts/build-portable.sh`, or list only the codes you need. Download the portable ZIP for the complete set. The existing flat custom-locale import remains supported, with a full English UI template.

## macOS desktop preview

The universal `RSSSplat-macOS-universal.zip` contains **RSSsplat.app** for Apple Silicon and Intel Macs running **macOS 13 or newer**. The published preview passes native Intel launch, quit and integrity checks; its Apple Silicon runtime job did not receive a runner, so no native Apple Silicon PASS is claimed. See the linked qualification report before relying on that target. Extract it and move RSSsplat.app to Applications. It uses the system WKWebView and installed speech voice; Node, Go and a separate web browser are unnecessary for reading.

This preview has an **ad hoc integrity signature**, without an Apple Developer ID signature or notarization. A browser-downloaded copy may be blocked by Gatekeeper. Review the publisher/download before using macOS’s per-app **Privacy & Security → Open Anyway** route. Do not disable Gatekeeper globally. Managed Macs may require administrator approval. See [Apple’s instructions](https://support.apple.com/guide/mac-help/open-a-mac-app-from-an-unknown-developer-mh40616/mac).

Feeds, articles, settings, media and removable language packs are stored in `~/Library/Application Support/RSSSplat/`, outside the immutable app bundle. Replacing the application keeps this data. Deleting the application leaves the reading library in place. `--data-dir` remains available for an explicit alternate library. Optional language files are copied from the app once; removing a per-user pack while RSSsplat is closed keeps it removed. Native Application/Edit/Window menus enable standard Cmd+C/V/X/A/Z/Q shortcuts.

Automatic refresh runs while the app is open. Wi-Fi-only scheduling uses Network.framework to reject expensive, constrained and unknown routes. Manual refresh uses the current connection. Native runner launch and core tests are separate from physical-device, VoiceOver, minimum-OS and downloaded Gatekeeper qualification; see [Mac build and qualification](docs/macos.md).

Build on a Mac with Xcode command line tools, Go 1.27.4, Node 22.23.5 and `go install github.com/wailsapp/wails/v2/cmd/wails@v2.17.1`, then run `./scripts/build-macos.sh`. The workflow builds one universal ZIP, extracts those exact bytes and runs launch checks on both Apple Silicon and Intel macOS runners.

## Native Android preview

[Android download and checks](https://mguhlin.github.io/rsssplat/#android). This is a separate native Java/Android adapter; the desktop app remains Go/Wails. It does not embed a browser or expose a WebView JavaScript bridge.

| Task | Desktop | Android preview |
| --- | --- | --- |
| RSS/Atom/RDF/JSON Feed, local reading, search, read/star | Supported | Supported; HTTPS feed URLs only |
| OPML folders/import/export | Native file dialogs | Android document-provider streams |
| Seven languages, RTL, removable text packs | Supported | Supported |
| Article images | Cached locally | Native images with private offline cache; refresh older saved entries once |
| MP4, M4A, OGG, MP3 | Existing article rendering depends on OS webview codecs | Native in-app playback of feed attachments or document-selected files; codec support depends on device |
| Swipe navigation, native share, read/unread, bulk above/below | Existing keyboard and menu controls | Swipe between subscriptions or entries; share through Android; long-press an entry for scoped bulk actions and Undo |
| Optional shared-file sync | Native file picker | Writable Android document provider |
| KaTeX, six reader layouts, tags/rules, snapshots | Supported | Remain desktop features |
| Storage | Portable adjacent data folder | App-private SQLite; OPML is portable, databases are separate formats |

Android requires API 26 or newer and targets API 36. It uses Java bytecode, with no bundled native ABI libraries. Saved text, cached images and downloaded media work offline; refreshing or downloading new content needs a connection. Android v0.3.8 declares INTERNET, ACCESS_NETWORK_STATE for network-constrained jobs, and RECEIVE_BOOT_COMPLETED to retain an enabled schedule across reboot. Its exported job service is protected by Android’s signature-level BIND_JOB_SERVICE permission. The app no longer downloads APK updates, requests installation permission, or supplies an installer file provider. Backup/transfer exclusions and cleartext restrictions are explicit. Settings explains privacy and offers local data deletion.

Build with `python3 android/build.py`; official Android SDK platform/build-tools archives and a JDK are required. Verified archives are cached outside this repository. Signing material is private in the user's application-data folder and never enters source/downloads. This uses a preview signing identity, not an established store publisher identity. Use `python3 android/build.py --languages es,vi` or `--languages ''` to reduce packaged languages. On Android, Settings can remove installed text packs; the APK's original compressed assets remain until installing a smaller build. This saves kilobytes, not a large language runtime.

Run `python3 android/verify.py --preflight ../vcc/scripts/check_android_release.py --build-tools /path/to/build-tools` against the final signed bytes before publishing a download. It preserves the generic preflight findings and separately verifies the exact scheduler permissions and protected service. The release evidence distinguishes static checks, installed emulator checks, native-device gaps and upstream source-rule findings. This is an evaluation download, not Play Store qualification or a security certification.

## RSSsplat Plus for Google Play

A separate, one-time paid Android edition is being prepared as **RSSsplat Plus** (`org.splatworks.rsssplat.plus`). Its build pipeline produces a signed AAB, local split/universal test APKs, final-byte checks and a submission-readiness report. The app uses private writable storage and Play-managed updates. It is not yet available in Google Play. See the [Plus preparation guide](android/play/README.md) and [privacy policy](https://mguhlin.github.io/rsssplat/plus/privacy-policy.html). The existing direct-download edition remains available.

## Faster refresh and automatic schedules

Desktop and Android v0.3.8 refresh four feeds concurrently by default, retain saved articles when a feed fails, and report completed/total feed counts. Conditional HTTP requests skip unchanged feeds when the publisher supports ETag or Last-Modified. Android limits each feed's network work to 20 seconds across redirects and downloads; desktop retains its configurable per-feed request timeout. Desktop also coalesces shared image downloads and reuses cached image URLs during the app session, fetching again if the file was pruned or cleared.

- **Android:** Open **Settings → Automatic feed refresh**, turn on **Refresh feeds in the background**, choose **Refresh interval → 1 hour**, and leave **Wi-Fi only (unmetered)** checked. Automatic refresh starts off; its initial interval is 60 minutes. Choose 15, 30, 60, 120 or 240 minutes. Android runs the job with the reader closed and retains the schedule across reboot. Battery saving and unavailable networks can delay or skip a run; this is not an exact hourly alarm. Android force-stop suspends jobs until you open the app again. Background requests use the network assigned by Android, preventing a Wi-Fi-only job from falling back to cellular. Metered Wi-Fi is excluded. Turning the feature off or erasing local data cancels its scheduled work.
- **Desktop:** In **Settings**, set **Background refresh interval → 60 minutes**, leave **Pause automatic background sync** unchecked, and optionally check **Automatic refresh on Wi-Fi only (unmetered)**. New installations default to 60 minutes and four workers; existing interval/worker preferences are preserved. Scheduling runs while the app is open, including minimized. Wi-Fi-only detection uses NetworkManager on Linux and the Windows Internet connection profile/cost. Unknown, metered and unsupported connections wait. Automatic refresh never replaces an active manual refresh; Wi-Fi-only automatic work is cancelled if a periodic network check detects that the connection no longer qualifies. Native Windows network detection remains unqualified here.

Manual toolbar and pull-to-refresh actions use your current connection regardless of the automatic Wi-Fi preference. Optional shared-file sync remains a separate feature; background feed refresh does not open your cloud document provider or download images/media on Android.

## Pull to refresh

Android v0.3.7 lets you refresh by dragging downward in the article list when it is already at the top. Continue until **Release to refresh**, then let go. All Items refreshes every subscription; an individual subscription refreshes only that feed. Empty lists support the same gesture. Read/unread/search filters stay selected, and new entries and counts appear when the refresh completes. The toolbar refresh button follows the same scope.

Desktop v0.3.7 adds a **Pull down to refresh** handle at the top of every article-list layout. Drag it down with a mouse, touch or pen and release past the threshold. Clicking the handle or pressing Enter while it is focused also refreshes. The toolbar refresh button and keyboard shortcut remain available. Short, cancelled or sideways drags do not refresh; scrolling from farther down the list stays ordinary scrolling. A refresh in progress blocks duplicate pulls. Failed requests keep saved articles and allow another attempt.

## Read views and podcast/video playback

Desktop and Android hide read articles by default. Desktop v0.3.10 and Android v0.3.9 keep opened entries in the Unread list and Previous/Next navigation for three minutes after you leave them. Returning to an entry starts a fresh three-minute window when you leave it again. Selecting a desktop subscription starts its first article at the title; Continue reading restores a saved reading position. Long unstructured desktop feed text gains paragraph spacing while authored markup stays intact. The grace period survives closing and reopening the app; expired entries hide automatically while the list is open. Read flags and subscription unread counts update immediately. Explicit Mark read and bulk read actions still dismiss entries immediately; Mark unread cancels hiding. Use the **Unread / Read / All articles** selector on the reader screen to switch without opening Settings. **Settings → Hide read articles by default** controls the initial view on the next launch. The quick selector is a temporary view choice and does not change saved read flags. Search, starred items and subscription scopes respect the selected reading status. Android also shows the matching entry count, including entries on other pages.

Desktop now includes RSS/Atom/JSON Feed audio/video enclosures, permits remote media in its content policy, and supplies controls for ordinary MP3/M4A/OGG and other direct media links. Media starts only when you press Play. Embedded iframe videos retain a sandbox and have a visible browser watch link; YouTube and Vimeo links open their normal watch pages. Provider restrictions and host codecs can still prevent playback inside a desktop webview. Android retains iframe video addresses as native **Watch embedded video** buttons, which open the provider’s app or browser; direct media uses its native player, with a browser fallback. Android also recognizes extensionless audio elements and typed enclosure URLs, plus additional common media formats supported by the device.

Refresh affected subscriptions after upgrading to recover enclosure markup or iframe addresses omitted by older versions, where the publisher still supplies those entries. Desktop resets conditional feed headers once during upgrade so the next refresh can recover media even from an unchanged feed. Remote media needs a connection; Android media that finishes downloading remains in its bounded private cache. Physical-device and publisher-specific codec/provider compatibility vary.

## Article dates

Desktop v0.3.7 shows an absolute date and time in split lists, compact titles and cards, including search results. Stream and magazine views retain their full timestamps. List dates follow **Settings → Timestamp format**; hovering shows the full timestamp. Desktop retains its existing date inference for feeds without a publisher timestamp.

Android v0.3.7 places a date/time beneath each title in All Items, subscriptions, starred items and search results, and beneath the open article heading. Dates use the selected interface language and device time zone. RSS, Atom, RDF and JSON Feed publication dates fall back to valid update dates. An entry without a usable stored timestamp says **Date unavailable**, rather than showing an import date. Refresh feeds once to recover dates for older entries where the feed still provides them; this cannot recover dates omitted by the publisher.

## Android reading layout

Android v0.3.2 uses a compact icon toolbar and docked subscription list. Select a subscription on the left to see its entries beside it; the list no longer opens in a popup. The menu icon collapses the rail. Opening an article on a phone uses full-width reading, with Previous, Star, Read/Unread, A−, A+ and Next icons along the bottom. Share and additional actions remain in the header. On wider screens the subscription rail can stay alongside the article. Feed and entry-list scrolling is preserved when controls rerender.

**Settings → Appearance** offers System (default), Light and Dark. A−/A+ adjusts reading text from 14–30 sp and saves the size on this device, in addition to Android's own text scaling. Alternating rows default to pale purple; Settings can select pale yellow or no tint. Theme, row highlight and text-size preferences stay local. Icon controls have accessible names, tooltips and 48 dp touch areas. The release has emulator layout checks; physical-device/TalkBack qualification remains open.

## Android reading and updates

Swipe left/right in the entry list to change subscriptions, or in an article to move between entries. RTL languages reverse the direction; Previous/Next buttons are also available. Long-press an entry for read/unread and this-and-above/below actions. Bulk changes follow the current subscription/search/starred scope, include the selected entry and other pages, and offer Undo.

Share opens the system share sheet for compatible installed apps, including messaging and bookmarking apps. Embedded images render as images rather than OBJ placeholders. Refresh once to recover markup for articles saved by the older text-only preview. Settings can disable automatic remote images and clear image/media caches. MP4, M4A, OGG and MP3 attachments open a native foreground player with play/pause, seek and stop; Settings also opens a selected media file. Limits: 3 MiB per remote image, 64 MiB image cache, 256 MiB per media file and 512 MiB media cache. Device codecs determine which encodings play.

Install this preview over the existing APK using the same package/signing identity; do not uninstall first. Imported OPML subscriptions and reading state remain in the app. **Settings → Check for updates** reads release metadata and can open the official GitHub release page. Download and install through Android's ordinary controls. This replaces the preview's APK-downloading installer to remove the restricted installation permission. A Google Play edition would use Play-managed updates.

Android v0.3.1 also disconnects sync and invalidates pending work before deleting records. A cache-cleanup error cannot skip that disconnection; remaining cache files are reported for retry. The same package and signing key preserve subscriptions across an in-place upgrade.

The developer verified that v0.3.8-preview cleared Play Protect and installed successfully. This installation check does not establish Play Store approval or complete physical-device/accessibility qualification. The release remains a technical preview.


## Optional shared-file sync

1. On desktop, open Settings and create `RSSSplat-sync.json` inside a Google Drive/Dropbox folder already synchronized by your desktop client.
2. On Android, choose that **same writable file** through its document provider. A provider must support persistent read/write access; a downloaded copy or read-only link will not sync.
3. Use **Sync now** on each device initially and before switching. While connected, changes also sync automatically on foreground use and periodically. Use **Continue reading** to reopen the last shared entry.

Sync is off by default and disconnecting keeps local data. RSSSplat does not sign in to Google or Dropbox or require registered API credentials. The operating system/provider handles cloud delivery. The file includes pseudonymous device identifiers, causal counters, active read choices, feed URLs, folder names, article titles/URLs/GUIDs/publication times, read/unread flags, stars and reading positions; it does not include full article bodies, images, media, rules, tags, credentials or the database. New metadata entries fetch their content when opened/refreshed. Read counts reflect the shared metadata catalog; connected catalogs retain headers after old content is pruned. Subscription additions sync; removals stay local, avoiding remote accidental deletion. Android retains but does not import unsupported HTTP subscriptions from the shared file.

Offline edits remain local until a later successful merge. **Read/unread conflicts preserve unread** when neither device has seen the other edit. After receiving that unread state, reading again clears it; reopening an already-read story creates no new edit. Explicit Mark unread records intent even for an already-unread story. Device clocks and merge order do not choose the read flag. Other fields retain their existing deterministic last-writer policy. **Update every device to v0.3.14 or newer (Plus: 1.0.1) before syncing.** The first v1 merge saves an original-byte local recovery copy and upgrades the file to v2; older apps refuse v2. Keep an external copy before upgrading, especially on Android where the recovery copy stays app-private. [Conflict rules, upgrade and recovery](docs/sync-format-v2.md). This is not a transactional cloud database. Simultaneous provider writes, conflict-copy files, quota/network errors and provider-specific behavior can require retry. The file is readable JSON protected by your chosen storage account, not separately encrypted. Shared-file backups/provider copies survive local erase. Real Google Drive/Dropbox providers and physical phones remain unqualified; local provider and cross-runtime checks are scoped preview evidence.

Settings includes [About the Developer](https://splatworks.org/wiki/about-developer) and [Buy Me a Coffee](https://buymeacoffee.com/drawsplat). These links open in your default browser.

### Article sources and removing subscriptions

Android shows the subscription name above each open article, including articles opened from All Items, Starred Items or search. Mixed-feed lists also show each article’s source alongside its date. On desktop, the source remains visible in the article byline.

On Android, **long-press a subscription → Delete subscription**, or use **⋮ → Delete subscription** while browsing that subscription or reading one of its articles. On desktop, use the **⋮ beside a subscription → Delete Feed** (right-click also works). Confirming removes that subscription and all its saved articles, including starred articles, from this device. Other subscriptions stay intact. Optional shared-file sync respects this local removal; it does not delete the subscription on other devices or from exported OPML files. To subscribe again, add the feed or import its OPML again.
