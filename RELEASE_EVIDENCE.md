# RSSSplat desktop and Android v0.3.4-preview release evidence

Current artifact identities and hashes are recorded in `docs/release-manifest.json`, `docs/android-release-manifest.json` and `docs/android-verification.json`. Desktop and Android retain existing data locations. The Android package and preview signing certificate are unchanged; the higher version code supports an in-place upgrade from v0.3.3.

## Developer-link update

Desktop Settings, Android Settings and the website expose About the Developer and Buy Me a Coffee. New labels are included in the six optional language packs. Current Go tests, TypeScript/production frontend builds, Android compilation/signature checks and VCC signed-APK preflight passed. Package identity and signer match v0.3.3; versionCode increased to 7. No permission or storage-location changes were made. The prior emulator suites below describe v0.3.3 and were not rerun on v0.3.4. Physical devices, Play Protect and store approval remain unqualified.

## Visible article dates

Desktop split lists, compact titles and cards now show an absolute date and time, including subscription and search results. Stream and magazine views retain full timestamps. Compact metadata respects the selected timestamp format and exposes the full value in a tooltip and semantic time element. Desktop retains its existing inference for feeds without timestamps.

Android shows a date/time beneath list titles and the open article heading, using the selected interface language and device time zone. RSS/Atom/RDF/JSON Feed publication dates can fall back to usable update dates. Missing dates remain unknown and display a translated “Date unavailable”; refreshing can recover dates still supplied by a feed. Date formatting does not fetch new content or change stored reading state.

## Verification and limits

- Prior v0.3.3 signed Android 16 emulator: 12 prior-release parser/baseline checks, 41 signed-upgrade/reader/media/sync/boundary checks, 27 layout/theme/target checks, 17 publisher-date/rendering checks, and six cleanup-denial checks passed. The date suite covers timezone offsets, RDF namespace dates, Atom/JSON fallback, unknown dates, subscription/search/star scopes, reading display, device time zone, locale and overflow handling.
- VCC final signed APK preflight: PASS_SCOPED, INTERNET only, release debug/backup/cleartext restrictions, launcher export, signature and package alignment. No added permissions, SDKs, executable downloads or date-related network recipients.
- Desktop production frontend build and Go race suite pass. Real-frontend browser fixtures verify dates in all six layouts and search, timestamp-format settings and the existing sidebar/list scroll, keyboard, read/star and rapid feed-switching regressions. Fixture UI rendering is not native assistive-technology qualification.
- Linux amd64 built with GTK3/WebKitGTK 4.1; Windows amd64/arm64 cross-compiled. Windows hardware and native ARM execution remain NOT_RUN. Existing desktop signatures/runtime prerequisites remain unchanged.
- Physical Android phones, TalkBack, minimum API 26 execution, real Google Drive/Dropbox delivery and Google Play Protect clearance remain NOT_RUN. This is a conditional technical preview, not store approval or a guarantee concerning the previously reported warning.

Release archives use explicit file allowlists, empty desktop data and optional language JSON packs. Test apps, fixtures, personal feeds/data and private signing material are excluded.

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
