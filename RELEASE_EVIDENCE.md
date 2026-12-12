# RSSSplat desktop and Android v0.3.15-preview release evidence

This release completes causal read/unread sync across Linux, Windows, macOS and Android, and corrects Android bulk unread from the Read-only view. Those articles stopped matching the filter after their local update, so their sync edits could be missed. The journal now includes the changed IDs retained for Undo as well as unchanged articles still in scope. The native regression fails on v0.3.14 and passes on v0.3.15.

Concurrent offline read/unread edits preserve unread. Reading after receiving that unread state supersedes it, while reopening an already-read story creates no new edit. Explicit unread records intent even for an already-unread story, including folder and bulk actions. Device clock skew and merge order do not choose the read flag. The common Go desktop core and native Java Android adapter retain full causal context and active read edits. Stars, positions and other fields retain their existing deterministic policy.

Update all devices to v0.3.15-preview or newer (Plus: 1.0.2) before reconnecting shared-file sync. Keep an external copy of the shared file. v1 import saves exact original bytes locally before replacement and refuses conversion if the backup fails; old v1 apps reject v2. Android's recovery copy stays private and can disappear with app storage. v2 files from v0.3.14 remain compatible. See [sync rules and recovery](docs/sync-format-v2.md).

Validation includes the existing skew/permutation/stale-replay checks, independent four-device full-history model, Go/Java fixtures and native Android output consumed by Go. Linux/Windows builds include the production frontend. Signed Android v0.3.15/versionCode 16 upgrades the previous signed preview and passes 275 candidate checks plus its 12-case prior-release baseline; the causal suite now has 33 checks. Plus 1.0.2/code 3 is rebuilt as an unsubmitted private Play candidate and passes the installed local-split suites. The universal Mac ZIP from source `c80b75845b4fadfa7ef3edb38b0d48dc26227b1b` passes extracted-artifact launch/quit, signature, architectures, SQLite, language-pack and unchanged-bundle checks on both macOS 15 Intel and macOS 26 Apple Silicon. [Native workflow](https://github.com/mguhlin/rsssplat/actions/runs/48986287805). Desktop navigation/folder/reading/speech regressions retain their passing evidence from the same implementation; subsequent desktop changes are version labels and sync upgrade help text.

The release adds no permissions, account, server or analytics service. Its causal metadata and local recovery copies contain private reading information. Checksummed packages retain empty portable data and exclude private signers and synthetic fixtures. Miguel's Reads remains 58 subscriptions in five folders.

Verdict: CONDITIONAL_PREVIEW. Real cloud-provider delivery and simultaneous overwrite/conflict-copy recovery, physical phones, minimum Android API 26, TalkBack, native Windows runtime, minimum macOS 13, downloaded Gatekeeper acceptance, physical audio and VoiceOver remain unqualified. The merge rule does not make provider delivery atomic. Mac signatures remain ad hoc, without Developer ID or notarization; Plus remains PREPARED_NOT_SUBMITTED. [Current machine-readable checks](docs/sync-verification.json) identify source, artifacts and native qualification scopes.

# RSSSplat desktop and Android v0.3.14-preview release evidence

Read/unread sync now preserves deliberate unread reminders across concurrent offline edits. The Go core used by Linux, Windows and macOS and the native Android Java adapter retain causal context and active read edits. Unread wins a concurrent read/unread conflict. Reading after receiving that unread state replaces it, while reopening an already-read story creates no new edit. Explicit unread, including folder/bulk actions, records intent even for an already-unread story. Device clock skew and merge order do not select the read flag. Stars, positions and other fields retain their existing deterministic policy.

All devices must upgrade before syncing: desktop and Android v0.3.14-preview; Plus candidate 1.0.1. The v2 file is refused by old apps. v1 import preserves an already-resolved baseline, with exact original bytes backed up locally before replacement; failed backup leaves the shared file untouched. Android's recovery copy stays app-private and may be removed with app storage; keep an external pre-upgrade copy. Previously discarded v1 conflicts cannot be recovered by this upgrade. See [format, recovery and delivery limits](docs/sync-format-v2.md).

Validation:

- PASS: Go race tests across all packages and vet. Tests cover skewed clocks, stale replay, a causally later read, all three-device merge permutations/groupings and a four-device independent full-history reference model over 600 operations. SQLite integration covers explicit unread intent, content/star preservation and no-op reopening. Native Android output joins correctly in Go.
- PASS: Linux amd64 and Windows amd64/arm64 builds with the production TypeScript/Vite frontend. Desktop Chromium navigation, reading, folder and speech regressions pass. Native Windows runtime remains unqualified.
- PASS: Signed Android v0.3.14-preview, versionCode 15, upgrades the previous signed preview while retaining synthetic subscriptions and saved content. The full run passes 273 candidate checks plus the separate 12-case prior-release baseline. The new 31-check suite includes ten Go/Java interoperability scenarios, clock skew, native storage, an observed later read, no-op reopening, stale replay and original-byte v1 recovery. Final bytes retain the same preview signer and pass scoped artifact checks with the existing exact scheduler permission/component review.
- PASS: Plus 1.0.1/code 2 candidate is rebuilt from common sources, verified as a signed AAB, and installed/tested through bundle-generated local splits with the same causal suite. It remains PREPARED_NOT_SUBMITTED; no Play purchase/delivery/signing or store-approval claim is made.
- PASS: The universal Mac ZIP from source `eb5ed42c2e95f243f549c8e56b0bbd83098479ef` passes native extracted-artifact checks on both macOS 15 Intel and macOS 26 Apple Silicon runners. Checks include exact digest, universal slices, ad hoc signature, embedded UI launch, clean quit, SQLite integrity, six per-user language packs and an unchanged app bundle. [Native workflow](https://github.com/mguhlin/rsssplat/actions/runs/48985271335).
- PASS: Website sync/upgrade instructions render at desktop and phone widths without horizontal overflow. Checksummed packages include empty portable data and no synthetic fixtures or private signing material. Miguel's Reads remains 58 subscriptions in five folders.

Privacy retains local reading, private optional shared metadata and the chosen provider. New causal metadata contains pseudonymous device IDs/counters and active read choices; no permission, server, account or analytics recipient is added. The task and recoverable-delivery gates pass within the stated automated scopes. The preview verdict remains CONDITIONAL: real cloud-provider races/delivery, physical phones, minimum Android API 26, TalkBack, Windows runtime, minimum macOS 13, downloaded Gatekeeper acceptance, physical audio and VoiceOver remain unqualified. Mac signing remains ad hoc, without Developer ID or notarization. This merge policy does not make provider file delivery atomic.

[Machine-readable sync checks](docs/sync-verification.json), [APK checks](docs/android-verification.json), and per-architecture Mac reports identify artifact scope. Published download digests appear in the release manifest and SHA256SUMS.txt.

# RSSSplat desktop v0.3.13-preview release evidence

This desktop release adds a universal macOS application for macOS 13+, with Apple Silicon and Intel slices, native Application/Edit/Window menus, a per-user Application Support library, removable language-pack copies, local system speech and native network-path flags for optional scheduled refresh. Desktop folder disclosure controls are now labeled buttons with keyboard activation and retained focus.

The final Mac ZIP is built from source revision `54f1d35ae0d7673441782158a9786afd7ede5839`. The build report links its exact digest, architectures and toolchain. Native Intel checks pass against the extracted ZIP: signature, architectures, bundle identity/minimum OS, executable mode/notices, native launch and quit, SQLite integrity, six language packs and an unchanged app bundle. The Apple Silicon slice is cross-built; its native launch job ended without receiving a runner, so Apple Silicon runtime qualification is NOT_RUN rather than PASS. See the matching per-architecture reports and [native workflow](https://github.com/mguhlin/rsssplat/actions/runs/48843377344).

Go race/vet checks pass on Debian 13 and the native Mac build host, including local AIFF speech rendering and per-user storage/language-copy regressions. Final Linux amd64 and Windows amd64/arm64 binaries build. Desktop Chromium checks cover collapsed startup/reopening, Space-key folder disclosure, expansion retention across refresh, both folder read/unread actions and existing reading/navigation/speech behavior. The download page passes desktop/mobile layout and maintenance-timestamp checks.

Signing is ad hoc bundle integrity, without Developer ID or Apple notarization. Minimum macOS 13 runtime, downloaded Gatekeeper acceptance, physical-device audio, VoiceOver, native picker gestures and manual Wi-Fi/Low Data Mode transitions remain unqualified. Native Windows runtime remains unqualified. The Mac preview is CONDITIONAL within this stated evidence; no signing, accessibility or security certification is claimed.

Android remains v0.3.12-preview with the previously published signed bytes. This desktop release omits an unchanged APK so Android’s updater does not announce a false upgrade. The folder/OPML changes were committed and published before Mac work began. Miguel’s Reads remains 58 subscriptions in five folders.

# RSSSplat desktop and Android v0.3.12-preview release evidence

Folders begin collapsed in each reader session. Explicit expansion stays local to that session; Android retains it through screen recreation. Desktop and Android folder actions mark every saved entry across all subscriptions in the selected folder as read or unread, independent of filters and pagination. Bulk changes preserve content and stars, cancel delayed hiding and participate in optional sync. Android retains Undo for the last bulk action.

Miguel’s Reads now publishes the supplied replacement OPML with 58 subscriptions in five folders, without an internal export timestamp.

Validation: Go race tests and vet pass; Linux amd64 and Windows amd64/arm64 binaries build; desktop Chromium folder/read-unread and navigation regressions pass. Final signed Android bytes pass the existing scoped artifact checks with the exact scheduling-permission/component review. Installed Android 16 emulator checks pass: 242 regression cases plus a 12-case previous-release baseline. This includes 48 folder/speech checks, a 126-entry/two-subscription filtered bulk-read/unread case, Undo, preserved stars/content, and collapse on reopening. Earlier System UI interruptions were resolved by restarting the disposable emulator with reduced memory; the final targeted folder suite used a clean synthetic app database. Native Windows, physical Android audio/voice, TalkBack and real provider delivery remain outside this qualification.

# RSSsplat Plus Google Play preparation

The separate paid Android edition uses application ID `org.splatworks.rsssplat.plus`, display name **RSSsplat Plus**, and initial store version `1.0.0` / versionCode `1`. A one-time Play purchase is configured as the release model. The proposed US price is $2.62 to target at least $2.22 before tax/refund adjustments under an assumed combined 15% fee; merchant enrollment, actual fees and the Play Console price remain owner actions. No price or in-app purchase logic is embedded in the reader.

The build produces an upload-key-signed AAB plus split/universal local-test APKs from that exact bundle. Build tools and their hashes are pinned. The local upload key is private outside the repository; no private key has been submitted to Google. The final Play app-signing identity, account and payments verification, purchase flow and production review are not established by local tests. No Plus APK or app bundle is published as a free public download.

| Gate | Evidence and result |
| --- | --- |
| Task/design | PASS within emulator scope: 219 native checks against bundle-generated split APKs, including 19 paid identity/storage/Play routing checks and existing reader/folder/refresh/privacy suites. Three native listing screenshots use authored sample content. Physical phones, actual speech/audio and TalkBack remain NOT_RUN. |
| Privacy | Android already uses private writable database/files/cache directories. Plus has its own application ID and storage; preference filenames are explicit to remain stable when application ID and Java namespace differ. Sync remains optional/off initially. A Plus privacy policy and a draft Data safety inventory are supplied; owner review remains required. |
| Security | PASS local artifact checks: final AAB/JAR signature, matching public upload certificate, exact app/SDK identity, final APK signature and DEX correspondence, expected scheduler permissions, no installer/billing/storage permission, no test code/keys/databases, and no direct APK updater or donation URL in Play code. Generic scheduler preflight findings remain visible with exact reviews. |
| Recoverable delivery | PASS local build/install: checksum-pinned tools, signed AAB, actual split installation, local artifact hashes and private-key custody instructions. The free direct-download channel retains its application ID, signer, update adapter and 229 upgrade/regression checks plus its 12-case prior-release baseline. The currently published free APK remains the existing release. |

Exact candidate digests and runtime counts are recorded in `android/play/verification-summary.json`. The technical candidate is **PREPARED_NOT_SUBMITTED**, rather than Store-approved. Verified account/publisher/support details, payments/tax/payout setup, fee confirmation, app-signing enrollment, Play test-track purchase/delivery/update testing, applicable closed testing and final Google review remain required. Windows Store preparation is outside this change.

## Previously published release evidence

# RSSSplat desktop and Android v0.3.11-preview release evidence

This release adds optional read aloud and feed-folder organization. Android versionCode 13 retains its package and preview certificate for an in-place upgrade from v0.3.9-preview. The source and live download page contain no maintenance timestamps. Exact release bytes and hashes are recorded in the release manifests and SHA256SUMS.txt.

| Feature / platform | Adapter and requirements | Limits / recovery | Evidence |
| --- | --- | --- | --- |
| Desktop read aloud | Installed Windows System.Speech voices via fixed PowerShell helper; Linux eSpeak NG/eSpeak via stdin | Offline engine required; missing engine guidance; pause/resume/stop; rate changes restart article; leaving stops playback | Local process lifecycle and failure tests, escaped plain text, bounded input, Chromium UI journey; Windows cross-build only |
| Android read aloud | Native TextToSpeech; selects an installed embedded voice for device language | No network voice fallback; foreground only; pause resumes current short section; rate saved locally | Installed controls, offline voice selection, Unicode chunk integrity and lifecycle state; actual synthesis/device audio NOT_RUN |
| Desktop folders | Existing SQLite/OPML model; checkbox/Ctrl/Shift multi-selection and inline new-folder move picker | Batch create/move is atomic; delete folder keeps feeds; membership eligible for optional sync | Chromium multi-select/range/select-all/clear/cancel/batch-create/existing-folder/move/rename/collapse/delete journey; SQLite atomic rollback and reading-state preservation; native Linux rendering |
| Android folders | Additive local registry; native multi-choice selection and inline new-folder move picker | Empty groups remain local; one level; collapse state retained for activity recreation; folder deletion keeps articles/stars | Installed multi-select/batch-create/existing-folder/rollback/cancel/move/rename/scope/collapse/delete/restart/import checks |

Validation:

- PASS: Go race tests across all packages, vet, production/WebKit-tagged app and speech tests, and TypeScript/Vite production build. Speech tests cover empty/oversized input, invalid rates, literal Unicode/shell-like text through stdin, pause/resume, replacement, stop, successful completion and engine failure. HTML scripts/styles/embedded media are excluded from spoken text.
- PASS: Existing desktop navigation, all six reading layouts, dates, read grace/filter behavior, media and pull-refresh checks. New UI coverage exercises folder management, speech start/pause/resume/stop/speed, read/star rerenders, mouse/keyboard navigation cancellation, card/magazine modal controls and missing-engine recovery.
- PASS: Final signed APK installed over the prior signed preview on an Android 16 x86_64 disposable emulator: 229 candidate checks plus the separate 12-case prior-release baseline. The new 35-case suite covers folder behavior and speech controls/selection/lifecycle. Synthetic fixtures and test APKs are excluded from all downloads.
- PASS: Linux amd64 production window launched under Xvfb with an isolated synthetic folder/article database, rendered the embedded interface and closed cleanly. Windows amd64 and arm64 binaries cross-compiled. Native and emulator screenshots were inspected.
- PASS_SCOPED_WITH_REVIEW: Final APK signature/alignment/preflight, retaining the generic scheduling-permission/component findings and their exact app-specific review. TTS service discovery adds a package-visibility query, no new permission.

Four gates: task behavior passes within desktop-fixture/native-Linux and installed-emulator scope; privacy retains local storage and passes saved text only to installed speech engines with no new online speech service; security keeps plain-text stdin/native TTS boundaries and existing import/rendering safeguards; recoverable delivery retains signed upgrades and checksummed whitelist packages with empty packaged data. Verdict: CONDITIONAL_PREVIEW.

Remaining limits: actual Windows speech/audio, Linux audible output, Android voice synthesis/audio, physical phones, TalkBack, minimum API 26 execution and real cloud-provider delivery are NOT_RUN. This new APK has no physical-device Play Protect or store-approval claim. Linux needs a separately installed eSpeak engine; Android needs an installed offline voice. Existing provider/codec/runtime limitations remain.

## Prior release evidence

# RSSSplat desktop v0.3.10-preview release evidence

Desktop v0.3.10 adds the three-minute read-entry grace period already shipped in Android v0.3.9. Android bytes, versionCode 12 and signing identity are unchanged. Artifact versions and SHA-256 digests are in `docs/release-manifest.json`; Android retains `docs/android-release-manifest.json` and its existing verification report.

Desktop opens an entry as read immediately, retaining its row and keyboard Previous/Next access until three minutes after leaving it. The current article remains available through a long read. Local SQLite deadlines survive a clean close/reopen, stay out of shared-file sync, and cascade with article/feed removal. Explicit Mark read, bulk read and Mark unread cancel grace as appropriate. No settings, feed content, read/star state or sync format is reset.

Selecting a subscription now starts its first article at the title. Zero reading progress scrolls to the header rather than the body; subscription selection initializes that position explicitly. Continue reading retains saved-position restoration. Long plain text runs without authored block structure receive sentence-based paragraph spacing through safe DOM text nodes. The fallback preserves every character and leaves existing headings, lists, code, tables, links and structured paragraphs intact; it does not retrieve a publisher page or invent headings. Platforms without Intl.Segmenter retain their existing rendering.

Validation:

- Go race tests, vet and Linux production/WebKit build-tag tests pass, including new SQLite checks for three-minute duration, immediate flags/counts, long active reads, expiry, reopen, single/bulk actions, scoping and cascade cleanup.
- Chromium frontend checks pass with all six layouts, keyboard backtracking through grace, simulated-clock expiry, subscription title visibility despite a nonzero saved-position fixture, paragraph text preservation, authored markup preservation, manual read reversal, sidebar/list scroll, date, media and pull-refresh regressions.
- The production Linux amd64 executable launches under Xvfb using a fresh synthetic database. Its real Wails bridge marks the first entry read, keeps the row in Unread, persists a fresh three-minute deadline on clean shutdown, and renders a visible title with separated paragraphs. The native screenshot was inspected.
- Windows amd64 and ARM64 executables are cross-built; native Windows execution is NOT_RUN. Packages include explicit binary/document/language allowlists and an empty data directory. The pre-existing development data directory is excluded.

Four gates: task behavior passes within backend, frontend and native-Linux scopes; privacy keeps grace in local portable storage and adds no requests; security keeps existing sanitization and uses safe text nodes for paragraph spacing; delivery provides checksummed Linux/Windows packages with unchanged verified Android bytes. Verdict: CONDITIONAL_PREVIEW. Windows native runtime, assistive technology, Linux ARM64 and physical Android qualification remain outside this change's evidence.

## Prior release evidence

# RSSSplat Android v0.3.9-preview release evidence

Android versionCode 12 retains the package and preview signer for an in-place upgrade from v0.3.8-preview. Desktop remains v0.3.8-preview. Exact Android bytes and SHA-256 are recorded in `docs/android-release-manifest.json` and `docs/android-verification.json`.

Opening an Android entry still marks it read and updates subscription counts immediately. A device-local SQLite grace deadline keeps it in Unread and Previous/Next navigation for three minutes after leaving it. Returning to the entry renews the window on departure, including after a long read. Deadlines survive reopening; a foreground timer removes expired entries from an open list. Read/All views retain the saved articles. Explicit single/bulk Mark read dismisses immediately, and Mark unread cancels hiding. No permission, network or sync-format changes are introduced.

The final signed APK is installed over v0.3.8 on a disposable Android 16 x86_64 emulator. 194 candidate checks pass across upgrade, layout, dates, subscriptions/removal, privacy recovery, reading/media, pull-refresh and refresh/scheduling suites, plus the separate 12-case prior-release baseline. Reading checks cover Next then Previous after a simulated long read, the configured 180,000 ms grace, immediate persisted read flags, search/star scoping, restart retention, scheduled disappearance, visible entry counts, Read/All access and explicit single/bulk actions. Expiry tests shorten the persisted deadline to exercise the real foreground callback without waiting three minutes. Synthetic data and instrumentation remain outside the release APK.

Final APK signature/alignment/debug/backup/transport checks return `PASS_SCOPED_WITH_REVIEW`. The generic scheduler permission/component findings remain unchanged, with the existing exact permission and protected-service review retained. Upgrade execution confirms signer continuity. Existing desktop artifacts are unchanged. Physical-device, TalkBack, minimum API 26 and real cloud-provider checks are NOT_RUN for this candidate. Play Protect/store approval is unverified for v0.3.9; the prior developer-reported clearance applies to v0.3.8 only.

Four gates: task behavior passes within the installed emulator scope; privacy keeps the added deadline in local app storage with erase/subscription/pruning cleanup; security retains the prior native boundaries and permission review; delivery uses a signed upgrade and checksummed final bytes. Verdict: CONDITIONAL_PREVIEW within these limits.

## Prior release evidence

# RSSSplat desktop and Android v0.3.8-preview release evidence

Desktop AppVersion/product version 0.3.8 and Android versionName 0.3.8-preview/versionCode 11 identify this release. The Android package and signing certificate are unchanged for in-place upgrades. Published hashes are in `docs/release-manifest.json`, `docs/android-release-manifest.json` and `docs/android-verification.json`.

## Refresh behavior

Android uses four concurrent fetch/parse workers with serialized SQLite commits, conditional ETag/Last-Modified requests and a 20-second network deadline per feed across redirects and body reads. Progress reports completed/total subscriptions. Failed requests retain saved text and read/star state. Cache validators are committed only with successful content updates. Cancellation and subscription-presence checks reject late results; erase disables scheduling, cancels work and clears feed validators as well as reader records. The reader and JobService use the same store and parsing code. Android still loads article images/media on demand.

Automatic Android refresh is opt-in, defaults to 60 minutes over unmetered Wi-Fi, and supports 15/30/60/120/240-minute intervals. The OS JobScheduler retains the enabled job across process exit and reboot. Android can delay work for battery/network policy; force-stop suspends jobs until reopening. On API 28+, the job requests Wi-Fi transport plus unmetered capability; API 26–27 uses the platform unmetered constraint with a separate actual-Wi-Fi check. Requests bind to the assigned/qualified network. Disabling or erasing removes scheduled work. Optional shared-file sync is separate and is not opened by the background feed job.

Desktop retains four workers by default, conditional requests, configurable network deadlines and progress; it now coalesces shared image downloads and reuses existing image files during the app session. Missing/pruned files are fetched again. New-install automatic intervals default to 60 minutes; existing preferences remain intact. Automatic work never cancels an active manual refresh. The Wi-Fi-only option checks Linux NetworkManager's primary connection and metering, or Windows' preferred Internet profile and cost. Unknown/unsupported/metered connections wait. A periodic network check cancels automatic Wi-Fi work if the route no longer qualifies. The desktop app must remain open, including minimized.

## Verification scope

- Go race tests and vet cover the core/backend, including bounded parallel fetching, ordered progress, shared-image request coalescing/refetch after pruning, hourly timing/network gates and non-interruption of active manual work.
- Frontend TypeScript/Vite production build and Chromium fixture checks cover hourly/Wi-Fi setting persistence, all six reading layouts, read/star/search/sidebar behavior, media controls and pull-refresh regression paths. The Linux production binary also launches with an isolated data directory under Xvfb; Windows amd64/arm64 are cross-built, not runtime-qualified.
- The signed APK is installed over v0.3.7 on an isolated Android 16 x86_64 emulator. 178 installed checks pass, plus a separate 12-case prior-release upgrade baseline. Existing upgrade/reader/sync/media/security, layout/preferences, date, subscription/removal, privacy recovery, reading-filter and pull-refresh suites run alongside 22 new concurrency/validators/deadline/cancellation/scheduling checks. Tests and synthetic data are excluded from release downloads.
- A separate installed integration test schedules the system job without opening the reader, kills the background process, forces the due job through Android's scheduler, confirms saved entries from this repository's own public Atom feed and confirms a subsequent real HTTPS 304 response. Reboot persistence is checked on the disposable emulator without opening the reader.
- Final signed APK checks retain the generic VCC INTERNET-only/launcher-only findings unchanged. `android/verify.py` separately checks the exact required permissions and the protected job service; the scoped result is `PASS_SCOPED_WITH_REVIEW`, not an unqualified generic-preflight pass.

The developer verified that v0.3.8-preview cleared Play Protect and installed successfully. This is a developer-reported installation check, separate from Play Store approval and full device/accessibility qualification.

## Scheduler permission and component review

INTERNET loads feeds and requested content. ACCESS_NETWORK_STATE lets the system enforce network-constrained jobs and lets the app validate Wi-Fi/unmetered connectivity. RECEIVE_BOOT_COMPLETED is required by persisted JobScheduler work. These are normal permissions; no location, Wi-Fi credentials, exact alarm, foreground-service or installer permission is requested. FeedRefreshJob is exported so Android can bind it, with the signature-level `android.permission.BIND_JOB_SERVICE` permission; ordinary third-party apps cannot invoke that service. The launcher remains the only unrestricted exported component.

Four gates: task behavior is verified within the desktop frontend/native-Linux smoke and Android emulator scopes; privacy retains local reader data and disclosed feed hosts with explicit optional scheduling; security reviews the exact network/reboot permissions and protected system service while preserving generic findings; recoverable delivery retains signed upgrades, data retention and checksummed packages. Verdict: CONDITIONAL_PREVIEW. Physical phones, TalkBack, minimum API 26 execution, native Windows/Wi-Fi-cost behavior, real cloud-provider delivery and Play Store approval remain unqualified.

Reproduce the installed upgrade suites with `android/check.py`, and the real closed-reader/reboot test with `python3 android/check-background.py --serial emulator-5556 --logs /tmp/rsssplat-background-checks --reboot-emulator` after installing the separate instrumentation APK. Final-byte permission/signature/alignment review uses `android/verify.py`; packaging refuses mismatched hashes or missing app-specific reviews.

## Prior release evidence

# RSSSplat desktop and Android v0.3.7-preview release evidence

Current hashes are in `docs/release-manifest.json`, `docs/android-release-manifest.json` and `docs/android-verification.json`. Android versionCode 10 preserves the existing package/signing identity for an in-place upgrade from v0.3.6. Desktop keeps its existing portable data folder.

## Pull-to-refresh behavior

Android entry lists accept a downward drag that begins at their scroll top. A threshold changes the prompt to Release to refresh; releasing starts the existing refresh job and shows progress. All Items refreshes all subscriptions, and an individual subscription refreshes only that feed. The toolbar uses the same scope. Empty lists can be refreshed; pulling from later pages returns to the first page. Read/search filters and subscriptions remain selected. Short, cancelled, sideways and scrolled-list gestures do not refresh. Busy gestures cannot queue another job or collapse the progress space. Open article reading and existing horizontal navigation remain separate from list refresh.

Desktop adds a top-edge drag handle to all six article-list layouts, including empty results. Mouse, touch and pen use pointer events on that dedicated target; article text selection and ordinary scrolling keep their existing behavior. Clicking the handle or focusing it and pressing Enter provides an alternative. Existing toolbar and keyboard refresh remain available. The existing feed/folder/all refresh adapter handles scope, and completion reloads the current list/counts. Busy guards reject duplicate requests; bridge failures reset progress and allow retry. New prompts are translated in all six optional packs, preserving custom/removed-pack behavior.

## Verification and limits

- Production TypeScript/Vite build and real-frontend regressions: PASS. Actual mouse and emulated touch input cover all six layouts, subscription versus All Items routing, successful list reload, short/cancelled/retracted/sideways drags, scrolled-list rejection, duplicate suppression, failed-request retry and keyboard activation. Existing read filtering/counts, preference persistence, playback, source/removal, dates and scroll/navigation cases also pass.
- Final signed APK on an Android 16 x86_64 isolated emulator: 156 checks pass, plus a separate 12-check v0.3.6 upgrade baseline. The new 21-case suite tests actual View dispatch and an emulator-injected finger pull through the outer swipe container; precise feed selection; All Items, empty and scrolled lists; cancellation; article-screen exclusion; progress/busy guards; and failure recovery with preserved saved articles and retry. The failure fixture is rejected before network access; no publisher requests are needed for these gesture checks. Existing 41 upgrade/reader/media/security, 29 subscription/sync, 27 layout/preferences, 17 date/rendering, six privacy recovery and 15 reading-filter/media cases pass.
- Final APK preflight: PASS_SCOPED, INTERNET only, unchanged signature, aligned archive and release debug/backup/cleartext restrictions. Package/signing identity and subscriptions/read/star state survive the signed upgrade.
- Go internal suite and vet: PASS. Linux amd64 production native window opens under Xvfb with isolated data; Windows amd64/arm64 cross-compile successfully.
- Physical phones, TalkBack, minimum API 26 execution, Windows runtime interaction and real cloud-provider delivery remain NOT_RUN. This remains a conditional direct-download preview, without a store approval or Play Protect clearance claim.

Four gates: task checks pass within frontend/emulator scope; privacy keeps the existing feed recipients and local data model; security adds no permissions, SDKs or native bridges; recoverable delivery retains signed upgrades and checksummed packages. Verdict: CONDITIONAL_PREVIEW within the stated device/accessibility/provider limits.

## Prior v0.3.6 evidence

# RSSSplat desktop and Android v0.3.6-preview release evidence

Current artifact identities and hashes are in `docs/release-manifest.json`, `docs/android-release-manifest.json` and `docs/android-verification.json`. Android versionCode 9 and its unchanged package/signing certificate support an in-place upgrade from v0.3.5. Desktop keeps its existing portable data folder. Install over the existing app to retain subscriptions and reading state.

## Reading status and media

Both editions default to hiding read articles, including existing settings without the new key. An explicit Settings preference can disable that default. The on-screen Unread / Read / All articles selector changes the current view independently of stored read flags. Subscription unread counts update immediately. Android displays the matching entry count across pages. Desktop preserves the open article outside the filtered split list, including after its last unread entry is read; stream/compact readers retain selected content separately. Switching filters clears selection and preserves the selected scope/search.

Desktop now renders RSS, Atom and JSON Feed media enclosures, resolves media/poster/iframe URLs, provides controls for direct audio links and allows remote media through its CSP. Media does not autoplay. Sandboxed iframe embeds use an origin referrer policy and visible normal watch-page fallbacks for YouTube/Vimeo. Older plugin-style embeds also get browser links without enabling plugins. Native Android retains iframe addresses as inert markup for Watch buttons, routes direct links and extensionless audio to its foreground native player, recognizes additional common media MIME types/extensions, and provides a browser fallback from remote playback. Android never executes iframe HTML. Publisher/provider restrictions, network access and platform codecs still determine playback.

Desktop schema v3 resets feed conditional request headers once in a transaction so the next refresh can recover enclosures even from an otherwise unchanged feed. Existing article content/read/star state is retained. Android refresh recovers iframe markup omitted by earlier releases. Only entries still supplied by the publisher can be recovered. No new Android permissions, SDKs or data-directory changes. The new controls are translated in the six optional language packs; managed upgrades retain custom and removed packs.

## Verification and limits

- Go race suite and vet: PASS. Core regressions cover default preference migration and explicit false, SQL read/unread filters, RSS/Atom/JSON enclosures, safe media normalization/controls and one-time conditional-cache recovery preserving saved articles.
- Production TypeScript/Vite frontend: PASS. The real-frontend synthetic fixture verifies default unread filtering, immediate hiding and subscription counts, Read/All views, last-entry content retention, manual read reversal and preference persistence across reloads. MP3 and H.264/AAC MP4 actually play through the frontend with the production media policy; iframe fallback URLs are checked. Existing six-layout dates/search, source/removal, keyboard, sidebar/list scroll and rapid-feed switching checks also pass. External provider playback is not universally qualified.
- Final signed Android APK, Android 16 x86_64 isolated emulator: 135 checks pass: 41 upgrade/reader/sync/media/security, 29 subscription/source/delete/sync, 27 layout/preferences, 17 dates/rendering, six privacy recovery and 15 read-filter/media cases. A separate 12-check v0.3.5 baseline seeds upgrade state. Tests verify retained subscriptions/read/star/custom/removed language packs, actual native MP3/M4A/OGG/MP4 decoding and pause, default read filtering, list counts, Read/All controls, last-entry reading and restart preference behavior. Additional media discovery checks cover extensionless URLs, WebM source classification, unsafe/missing sources, YouTube/Vimeo watch URLs and parsed feed attachments. Tests use synthetic data and are excluded from downloads.
- Final APK preflight: PASS_SCOPED, INTERNET only, signature/alignment, release debug/backup/cleartext restrictions and launcher-only export. Certificate continuity is recorded in the verification report.
- Linux amd64 built with GTK3/WebKitGTK 4.1 and its production native window launched under Xvfb with an isolated data folder; Windows amd64 and arm64 cross-compiled. Windows execution and Linux ARM execution remain NOT_RUN.
- Physical Android phones, TalkBack, minimum API 26 execution, real cloud-provider delivery and Play Protect clearance remain NOT_RUN. Existing preview/store qualification limits remain in force; no store approval claim.

Four gates: task/design checks pass within the native emulator/frontend scope; privacy retains the local-data model and existing media recipients; security retains safe URL/native rendering boundaries with final APK preflight; delivery uses signed in-place Android upgrades and checksummed portable artifacts. Verdict: CONDITIONAL_PREVIEW within the listed device/provider limits.

## Prior v0.3.5 evidence

# RSSSplat desktop and Android v0.3.5-preview release evidence

Current artifact identities and hashes are recorded in `docs/release-manifest.json`, `docs/android-release-manifest.json` and `docs/android-verification.json`. Desktop and Android retain existing data locations. The Android package and preview signing certificate are unchanged; versionCode 8 supports an in-place upgrade from v0.3.4.

## Subscription sources and removal

Android shows the actual subscription above an open article and in its toolbar, including All Items, Starred Items and search. Mixed-feed rows include the source alongside the date. Long-pressing an individual subscription exposes Delete subscription; the overflow action also works from a mixed-feed article. Confirmation explains removal of saved articles, including stars, on this device. All Items and Starred Items cannot be deleted as subscriptions. Desktop has a separate subscription-actions button and keyboard menu navigation, while retaining its existing article source byline.

Android removes a feed, its articles, HTML and undo rows in one SQLite transaction. Unrelated subscriptions retain content, read/star state and undo rows. A persistent local ignore prevents optional shared-file sync from recreating an unsubscribed feed; its remote records remain available to other devices. Explicit OPML import or adding the URL again clears that ignore. Late refresh results cannot create orphan articles. Deleted article scroll state is discarded. The updated featured OPML contains 46 subscription outlines and remains at its existing download URL.

There are no new permissions, SDKs or data-directory changes. Existing databases and optional language-pack removal/customization are retained. New labels and the removal disclosure are translated in the six optional language packs.

## Verification and limits

- Final signed Android APK, Android 16 x86_64 isolated emulator: 41 upgrade/reader/media/sync/security checks, 29 subscription-source/removal checks, 27 layout/theme/target checks, 17 publisher-date/rendering checks and six privacy-recovery checks passed (120 total). The signed upgrade starts with v0.3.4 and a 12-check synthetic baseline, then installs these final v0.3.5 bytes with existing imported feeds, read/star state, customized packs and a removed pack intact. Test APKs are separate and excluded from downloads.
- Removal checks exercise actual long-press and overflow menus, cancellation and confirmation; deletion of starred content and HTML/undo rows; preservation of other feeds and their reading state; late refresh/metadata rejection; a real local shared-file merge preserving other devices’ records; restart persistence and explicit OPML reimport. This does not qualify real Google Drive/Dropbox document providers.
- VCC final signed APK preflight: PASS_SCOPED, INTERNET only, release debug/backup/cleartext restrictions, launcher export, signature and package alignment. The unchanged certificate is recorded in the verification report. No new executable downloads or network recipients are introduced by these changes.
- Go race suite and production TypeScript/frontend build pass. Real-frontend fixtures verify All Items bylines, visible subscription menus, keyboard opening, cancel/confirm and return to All Items after deletion, plus existing absolute dates across six layouts/search and sidebar/list scroll, keyboard, read/star and rapid feed-switching regressions.
- Linux amd64 built with GTK3/WebKitGTK 4.1 and its production native window launched under Xvfb with an isolated data folder; Windows amd64/arm64 cross-compiled. Windows hardware and native ARM execution remain NOT_RUN. Existing desktop signatures/runtime prerequisites remain unchanged.
- Physical Android phones, TalkBack, minimum API 26 execution, real cloud delivery and Google Play Protect clearance remain NOT_RUN. This is a conditional technical preview, not store approval or a guarantee concerning the previously reported warning.

Release archives use explicit file allowlists, empty desktop data and optional language JSON packs. Personal databases, cached content, test apps and private signing material are excluded. The featured OPML is published separately at the user’s request.

## Retained features

Desktop and Android retain article date/time displays, the developer/support links, optional shared-file sync, multilingual interfaces and their existing reader/media features. Desktop retains its date inference for feeds without publisher timestamps; Android uses usable publisher/update dates and otherwise displays Date unavailable.

## Prior Android v0.3.2 and desktop evidence

# RSSSplat Android v0.3.2-preview release evidence

The current Android SHA-256 and package identity are in `docs/android-release-manifest.json` and `docs/android-verification.json`. Desktop remains v0.3.0-preview. This Android UI release preserves the same package/signing identity and INTERNET-only manifest; no installer provider, APK self-installer, telemetry, new SDK or runtime font download is added.

## Android reading controls and appearance

The subscription popup is replaced by a docked, scroll-preserving list. Phone article reading hides that rail by default for full width; wider layouts keep it beside the content. A compact header and bottom icon bar replace the stacked text-button rows. Icons have 48 dp targets, accessible names and tooltips. System/light/dark palettes, local 14–30 sp reading-size controls, and optional pale purple/yellow alternating entry rows are available. Publisher foreground/background text colors are removed from native body spans to keep text legible in the selected theme; links retain explicit styling.

Installed Android 16 emulator checks cover docked selection and sidebar position, over-80-percent reading viewport within the content pane, labeled icon controls, reading-size changes, alternating backgrounds and system/light/dark palette rules. Native screenshots were inspected in light/dark reading and dark settings. Upgrade tests preserve subscriptions/read/star state, a custom language pack and a deliberately removed pack, while updating an unchanged bundled pack. Existing parser, media, shared-state and cleanup-denial tests remain in the release workflow. Synthetic data only; test APKs and signing keys are excluded from downloads.

Final signed candidate checks: 41 upgrade/reader/sync/media/boundary cases, 27 layout/theme/48 dp-target cases and six cleanup-denial cases passed. The previous release's 12 baseline/parser cases established the upgrade fixture. Native 320 dp/150% system-text, actual system-night switching and wide reading/sidebar checks passed. Go race tests pass. VCC final-APK preflight returns PASS_SCOPED with INTERNET only. `android/check.py` reproduces the upgrade checks on an explicitly selected disposable emulator and requires reset consent; it never resets a physical phone.

Physical phones, TalkBack, minimum API 26 execution and real Drive/Dropbox delivery remain NOT_RUN. Play Protect clearance is unverified. These UI and local checks do not establish Google Play approval or eliminate a reported installation warning. Keep protection enabled and do not bypass an unresolved warning. Distribution remains a conditional technical preview; Play submission/account/listing prerequisites remain open.

## Prior Android v0.3.1 and desktop evidence

# RSSSplat Android v0.3.1-preview release evidence

Current Android identity and SHA-256 are in `docs/android-release-manifest.json` and `docs/android-verification.json`. Desktop remains v0.3.0-preview; its package manifest below is historical and unchanged. v0.3.1 removes REQUEST_INSTALL_PACKAGES, the APK downloader/installer and private APK provider. The update button checks metadata and opens the official release page. Package/signing identity is unchanged.

The Erase workflow now disconnects sync and invalidates pending work before deleting records. Cache/media cleanup failures are handled independently and reported. The actual UI confirmation was tested with a non-writable synthetic cache: the old v0.3.0 failed the disconnection invariant; the corrected candidate passed six recovery checks. No user records were used.

Final signed APK preflight: PASS_SCOPED, including the minimal-permissions check (INTERNET only). Installed Android 16 emulator: 12 baseline checks, 38 upgrade/reader/media/sync/boundary checks, six cleanup-denial checks. Signed v0.3.0 → v0.3.1 upgrade preserves synthetic subscription/read/star state. Existing scoped native SAF OPML tests rerun on v0.3.1. Go race/vet, production dependency audit and vulnerability checks pass; bounded HTML/OPML fuzz campaigns pass. Public/source/history secret-pattern inspection found no candidate secrets in its reviewed 146 objects/artifacts; this is not exhaustive secret detection.

## Ten-domain audit decision

| Domain | Assessment and scope |
| --- | --- |
| Malware/device abuse | Conditional: no malicious behavior confirmed by scoped source/artifact review; Google Play Protect verdict unavailable |
| Deception/MUwS | Pass scoped source: visible RSS reader, normal launcher/install/uninstall, no system impersonation or hidden service |
| Permissions/APIs | Pass scoped artifact: INTERNET only, native document grants, no installer provider; physical revocation variants remain unqualified |
| Data/privacy | Conditional: source disclosures and local erase tests pass; Play Console Data Safety and actual cloud-provider delivery not verified |
| Dynamic code/updates | Pass scoped source/artifact: no executable updater or loader; the prior installer was removed; a Play submission still requires channel-specific packaging and managed updates |
| Network/cryptography | Conditional: HTTPS/default TLS and bounded content; Android DNS precheck is not socket-level pinning, and a controlled DNS-rebinding test was not run |
| Third-party SDKs | Pass scoped Android inventory: no third-party ad/analytics SDKs or bundled native libraries; platform decoder/OS patch level varies |
| Target/platform integrity | Conditional: packaged target 36 meets the consulted Google Play phone-app floor; physical/minimum-OS tests unavailable |
| Monetization/ads | N/A: no purchases, billing or advertising in this native adapter |
| Content/safety/IP | Conditional: externally selected feeds, no hosted social/AI generation; owner audience/content-rating and store-listing evidence not supplied |

Verdict: conditional direct-download technical preview for evaluation, **Hold for Google Play submission/production promotion**. No Play Protect clearance claim. A generic installation-risk warning was reported for v0.3.0; its exact classification remains unestablished. Keep protection enabled, allow Google scanning where offered and do not bypass an unresolved warning. Zero identified policy failures in the scoped candidate does not guarantee Google acceptance. No app/appeal was submitted to Google. Workspace Marketplace and OAuth review do not clear Android warnings.

## Prior desktop / Android v0.3.0 evidence

# RSSSplat v0.3.0-preview release evidence

Exact published artifacts and SHA-256 digests are recorded in `docs/release-manifest.json` and the release `SHA256SUMS.txt`. The portable ZIP is built from an explicit whitelist, with an empty data directory and six optional text packs. It includes no user subscriptions, article databases, caches, backups, test APKs or signing keys. The featured OPML remains a separate, intentional public download.

| Check | Result and scope |
| --- | --- |
| Go race tests and vet | PASS across application, core and storage; desktop production/WebKit build tags also pass |
| Linux amd64 and Windows amd64 call-graph vulnerability scans | PASS, no vulnerabilities reported |
| Production npm dependency audit and frontend build | PASS, zero production audit findings; TypeScript and Vite build pass |
| Desktop sidebar regression | PASS with 100 synthetic subscriptions and 100 entries per selected feed: entry selection, read/star changes, keyboard selection, article-list scroll, sidebar collapse/reopen and rapid feed switching |
| Linux native app | PASS, actual Wails window with a fresh isolated database under Xvfb |
| Windows amd64/arm64 | BUILT; native execution NOT_RUN |
| Signed Android upgrade | PASS, installed published v0.2.0 APK, seeded synthetic subscription/read/star state, installed v0.3.0 over it and verified state retained |
| Android 16 emulator | PASS, 12 existing parser/installed checks plus 41 upgrade/reader/sync/media/boundary checks in separately packaged instrumentation |
| Android native media | PASS, synthetic MP3, M4A, OGG and H.264/AAC MP4 decoder preparation and play/pause; no physical-device/codec-universal claim |
| Android images | PASS, HTML-to-native image blocks, OBJ removal and inline PNG cache/decode; arbitrary publisher image hosts remain dependent on HTTPS, size and image-format support |
| Native OPML provider | PASS, actual picker import/export and folder preservation |
| Optional native shared file | PASS, actual SAF create/write/read, explicit sync, persistent reopen and disconnect; local file retained |
| Featured collection | PASS, Get Miguel’s Reads added 45 HTTPS feeds while retaining the existing synthetic subscription; the one HTTP address is skipped |
| Sync interoperability | PASS, Go-authored document decoded by installed Android; Android-authored fixture decoded by Go; deterministic offline merge, GUID identity, read counts, independent read/star changes and reading positions tested |
| Sync file authority | PASS, off connection does no shared-file work; unrelated OPML, symlink target and disconnected worker writes rejected without changing protected files |
| Android updater | PASS, wrong digest/package/signer and same-version APK rejected; higher-version same-signer fixture accepted; private provider rejects invalid token/write mode; real Android installer showed its Update/Cancel consent dialog for the synthetic fixture |
| Final signed APK preflight | CONDITIONAL_PREVIEW: all baseline checks pass except minimal-permissions, which flags REQUEST_INSTALL_PACKAGES for app-specific review; raw historical finding retained in the [v0.3.0 release attachment](https://github.com/mguhlin/rsssplat/releases/download/v0.3.0-preview/Android-verification.json) |
| Physical phones, TalkBack, API 26 runtime, real Google Drive/Dropbox delivery, Windows execution, Linux ARM64 | NOT_RUN; preview gaps |

## Updater permission review

INTERNET loads requested content and release metadata. REQUEST_INSTALL_PACKAGES implements the user's requested in-app APK update workflow. It does not grant silent installation: the user requests an update, approves its download, may need to allow this source in Android settings, and receives Android's installation confirmation. Only the fixed RSSSplat GitHub repository is considered; the APK must match the release digest, application ID, a higher version code and the currently installed signer. The update content provider is not exported and grants read-only access to one expiring token for a verified APK. Its grant cannot select arbitrary paths.

The generic VCC baseline deliberately flags permissions beyond INTERNET; its FAIL is not relabeled as an unconditional pass. This is a reviewed sideload-preview exception, not Google Play eligibility or approval. A store release needs a separate distribution/update policy and publisher review.

## Recovery and privacy limits

Sync is optional/off by default. Local databases and media remain usable without it. The selected JSON contains subscription and article metadata, read/star state and reading positions, not full bodies or media. It is readable to whoever can access that file. Provider clients manage cloud delivery, conflict copies, retention and access. Failed sync retains the local journal, but provider writes are not a cloud transaction; simultaneous edits can require retries. Removals stay local. No direct OAuth integration is claimed.

Production APKs contain Java bytecode and no native .so libraries or WebView bridge. Cleartext, debugging and backup are disabled; the launcher is the only exported app component. The private update provider explicitly grants a narrow installer read capability. App erase cannot remove exported/shared/provider copies or guarantee forensic erasure. Cached media codecs vary by device.

## Reproducing scoped checks

Run `go test -race ./...`, `go vet ./internal/...`, `./scripts/build-portable.sh`, and `scripts/check-desktop-navigation.py` against a local Vite server with Python Playwright installed. `android/build.py` builds the APK. `android/test.py` builds a separate instrumentation APK and synthetic codec/update fixtures using the same private preview signer; it requires ffmpeg, the JDK and cached official Android SDK tools. The instrumentation is never packaged in release downloads. Run `ReaderChecks`, then `UpgradeChecks`, against an isolated emulator. Upgrade retention additionally requires installing the prior published APK before seeding the legacy checks. `InstallChecks` opens a synthetic update in the OS consent UI; cancel it in the QA harness. VCC's `scripts/check_android_release.py` runs against the final signed APK, not source alone.

## Four gates

Task/design/accessibility: conditional preview, with automated navigation and native task checks; physical-device, TalkBack and minimum-OS qualification remain open. Privacy: actual recipients, optional shared-file fields, local erase and external-copy limits disclosed; no legal certification. Security: source/core tests, bounded native rendering, dependency scans and final-APK evidence with an explicit updater-permission exception. Recoverable delivery: checksummed packages, empty packaged data, signed upgrade retention, native OPML interchange and private signing custody. Verdict: CONDITIONAL_PREVIEW within these limits.

Developer links: Settings provides two explicit HTTPS actions to the developer biography and Buy Me a Coffee page. They use the existing system-browser adapters and add no Android permissions, tracking SDKs or embedded payment flow.
