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
