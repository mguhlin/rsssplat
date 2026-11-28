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
| Final signed APK preflight | CONDITIONAL_PREVIEW: all baseline checks pass except minimal-permissions, which flags REQUEST_INSTALL_PACKAGES for app-specific review; raw finding retained in `docs/android-verification.json` |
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
