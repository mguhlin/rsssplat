# RSSsplat

**RSSsplat** is a clean-room, portable, offline-first desktop RSS, Atom, RDF, and JSON Feed reader written in Go with a standalone desktop window (Wails v2). It is designed to live in a single folder on a USB flash drive and run on both **Linux** and **Windows** while sharing one portable `./data/` folder.

## Features
- **No browser required:** Runs in its own standalone desktop window (OS WebView2 on Windows, WebKitGTK on Linux).
- **Portable USB storage:** All feeds, articles, read/star states, tags, rules, settings, favicons, and cached embedded images are stored inside `./data/` next to the binary (`--data-dir` overrides the path).
- **6 View Modes:** Full Articles Stream, Compact Titles List, 3-Panel Vertical Split *(default)*, Card Grid, Magazine, and Horizontal Split.
- **Offline Reading with Images & Math:** Embedded article images and favicons are cached locally in `data/media/` with a configurable LRU cap (pinned favicons and starred-article images are preserved). Bundled offline KaTeX math rendering is included with zero external CDN calls.
- **Rules Engine & Tag Shortcuts:** Automate tagging, starring, marking read, deleting, notifications, and audio chimes. Quick-tag with `Alt+1`–`Alt+5`.
- **Import & Export:** OPML 2.0 subscriptions, JSON rules (`rsssplat-rules/v1`), Firefox Bookmarks HTML, and custom locale templates — all via native OS file pickers.
- **Safety & Recovery:** Untrusted feed HTML is sanitized in Go (`bluemonday` allowlist) before storage; SQLite checkpoints its WAL on clean shutdown before USB ejection; destructive bulk deletes automatically snapshot `reader.db` into `data/backups/`.

## Miguel's Reading Selections

[Download Miguel's Reading Selections (OPML)](https://mguhlin.github.io/rsssplat/downloads/MiguelsReads_RSSsplat.opml): 46 feed subscriptions selected by Miguel. Import through **Settings → Import OPML Subscriptions** on desktop or **Settings → Import OPML** on Android. The Android preview skips the collection's one HTTP address.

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

## Native Android preview

[Android download and checks](https://mguhlin.github.io/rsssplat/#android). This is a separate native Java/Android adapter; the desktop app remains Go/Wails. It does not embed a browser or expose a WebView JavaScript bridge.

| Task | Desktop | Android preview |
| --- | --- | --- |
| RSS/Atom/RDF/JSON Feed, local reading, search, read/star | Supported | Supported; HTTPS feed URLs only |
| OPML folders/import/export | Native file dialogs | Android document-provider streams |
| Seven languages, RTL, removable text packs | Supported | Supported |
| Images, KaTeX, six reader layouts, tags/rules, snapshots | Supported | Not included in this preview |
| Storage | Portable adjacent data folder | App-private SQLite; OPML is portable, databases are separate formats |

Android requires API 26 or newer and targets API 36. It uses Java bytecode, with no bundled native ABI libraries. Saved text works offline; refreshing needs a connection. Only INTERNET permission is declared; backup/transfer exclusions and cleartext restrictions are explicit. Settings explains privacy and offers local data deletion.

Build with `python3 android/build.py`; official Android SDK platform/build-tools archives and a JDK are required. Verified archives are cached outside this repository. Signing material is private in the user's application-data folder and never enters source/downloads. This uses a preview signing identity, not an established store publisher identity. Use `python3 android/build.py --languages es,vi` or `--languages ''` to reduce packaged languages. On Android, Settings can remove installed text packs; the APK's original compressed assets remain until installing a smaller build. This saves kilobytes, not a large language runtime.

Run the VCC APK preflight against the final signed bytes before publishing a download. The release evidence distinguishes static checks, installed emulator checks, native-device gaps and upstream source-rule findings. This is an evaluation download, not Play Store qualification or a security certification.
