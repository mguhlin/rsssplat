# RSSsplat v0.1.0 — Release Verification & Four-Gate Evidence

## Artifacts (`dist/RSSsplat/`)

| File | Target | Format / Runtime ABI | SHA-256 |
| --- | --- | --- | --- |
| `rsssplat-linux-amd64` | Linux `amd64` | ELF64 glibc, GTK 3 + WebKit2GTK 4.1 | `e9bc5596592e61a0e744eeb1c412dc5b3d78ca4000045aba5f98cf830d4c9750` |
| `rsssplat-windows-amd64.exe` | Windows `amd64` | PE32+ GUI (`CGO_ENABLED=0`), WebView2 | `0c56f72969f3dba3f06ad3bd5a4e0d7040b93d52ba6d0ed5b84d91a1b2de1161` |
| `rsssplat-windows-arm64.exe` | Windows `arm64` | PE32+ GUI (`CGO_ENABLED=0`), WebView2 | `130dc2cf4f2d96a435d6ffdfb6939a86fff3d0cd81e11d59b23c59866c8e981e` |
| `rsssplat-linux-arm64` | Linux `arm64` | Requires native ARM64 Linux build (GTK 3 + WebKit2GTK 4.1) | `NOT_BUILT_ON_AMD64_HOST` |

## Checks Executed

| Check | Kind | Result | Notes |
| --- | --- | --- | --- |
| `go vet ./internal/...` & `go vet -tags desktop,production,webkit2_41 .` | `SOURCE_REVIEW` / static | `PASS` | Zero warnings |
| `go test -race -count=1 ./internal/...` | `SYNTHETIC_UNIT` + `SYNTHETIC_INTEGRATION` | `PASS` | All 6 packages pass with `-race` (SQLite, MediaCache, Sanitizer, Rules, OPML/JSON/Firefox, End-to-End `httptest` offline sync + image rewrite + 304) |
| `go test -fuzz=FuzzArticleHTML -fuzztime=5s ./internal/core/sanitize` | `SYNTHETIC_UNIT` (fuzz) | `PASS` | 11,065 execs, 0 crashes, 0 forbidden tag escapes |
| `go test -fuzz=FuzzParseOPML -fuzztime=5s ./internal/core/portable` | `SYNTHETIC_UNIT` (fuzz) | `PASS` | 200,128 execs, 0 crashes, 0 non-http URL escapes |
| `tsc --noEmit && vite build` | Build check | `PASS` | Zero TypeScript errors; KaTeX CSS/fonts bundled offline |
| Linux binary launch & clean shutdown smoke test (`DISPLAY=:0.0`, temp `--data-dir`) | `CLEAN_INSTALL_OFFLINE` (smoke) | `PASS` | Created `reader.db` (86 KB), `media/`, `logs/rsssplat.log`; clean WAL checkpoint on shutdown (zero leftover `-wal`/`-shm` files) |
| Interactive Linux GUI gestures / assistive technology | `NATIVE_GESTURE` / `ASSISTIVE_TECH` | `NOT_RUN` | Requires interactive user walkthrough on desktop |
| Windows `amd64` / `arm64` runtime execution | `CLEAN_INSTALL_OFFLINE` | `NOT_RUN` | Cross-compiled from Linux; requires testing on Windows 10/11 |
| Linux `arm64` build & execution | `CLEAN_INSTALL_OFFLINE` | `NOT_RUN` | Build natively on ARM64 Linux host via `./scripts/build-portable.sh` |

## Four Independent Evidence Gates

| Gate | Status | Evidence & Remaining Limits |
| --- | --- | --- |
| **1. Task / Design / Accessibility** | `CONDITIONAL` | Semantic controls, explicit `aria-label`s on icon buttons, modal Tab focus-trap + focus-restore ([modal.ts](frontend/src/modal.ts)), accessible Rename Folder dialog (no `window.prompt`), `Shift+F10` keyboard context menu on sidebar items, full `prefers-reduced-motion` support, keyboard shortcuts (`j`/`k`/`s`/`m`/`v`/`r`/`/`/`1`–`6`/`Alt+1`–`5`/`Esc`), light/dark themes. Screen-reader & 200% zoom walkthrough still `NOT_RUN`. |
| **2. Privacy** | `PASS` (for declared Mode B local-utility scope) | Zero secrets/API keys, accounts, telemetry, or remote proxies. Default `"direct"` favicon fetcher + explicit inline third-party disclosure for DuckDuckGo/Google options. Confirmed `EraseAllLocalData()` clears SQLite, `media/`, `backups/`, and `logs/` cleanly. |
| **3. Security Boundaries** | `PASS` (synthetic & source) | SSRF dial guard (`SafeDialControl`) blocking loopback/private/link-local/metadata/CGNAT IPs after DNS resolution; strict `ArticleWidths` & `ArticleFontFamily` CSS allowlist; `referrerpolicy="no-referrer"` + tightened CSP; `bluemonday` allowlist + fuzzing; `os.OpenRoot` `/local-media/` confinement; native OS pickers only; `http`/`https`-only `OpenExternalURL`. |
| **4. Recoverable Delivery** | `CONDITIONAL` | Reproducible `./scripts/build-portable.sh`, SHA-256 checksums, `THIRD_PARTY_NOTICES.md`, `PRAGMA synchronous=FULL` + periodic 2-min WAL checkpoints, automatic pre-delete `VACUUM INTO` backups, user-facing `runSafe` error reporting on all async storage/export actions. Windows `amd64`/`arm64` runtime, `govulncheck`/`npm audit`, and Linux `arm64` build remain `NOT_RUN`. |

## Release Verdict

**`CONDITIONAL` (`GO` for Linux `amd64` local evaluation & portable USB testing; Windows `amd64`/`arm64` binaries are compiled and ready to test on Windows; Linux `arm64` requires compiling on an ARM64 Linux machine).**
