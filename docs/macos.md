# RSSSplat macOS desktop preview

The Mac adapter preserves the Go/Wails v2.17.1 reader, portable OPML/sync formats, embedded frontend, six layouts, folder read/unread actions and offline saved content. The deliverable is a universal app ZIP for macOS 13+, using WKWebView. It adds no account, hosted processing, telemetry or new content recipients. The browser-downloaded preview has an ad hoc integrity signature, without Developer ID or Apple notarization.

| Task | Mac adapter | Evidence and limits |
| --- | --- | --- |
| Native reader, menus and quit | WKWebView; Application/Edit/Window menus | Extracted-artifact launch PASS on macOS 15 Intel and macOS 26 Apple Silicon; full native picker/VoiceOver gestures remain unqualified |
| Writable reading library | Application Support/RSSSplat; explicit --data-dir override | Tests preserve Linux/Windows portability and keep normal/translocated Mac bundles immutable |
| Optional languages | Six small per-user text packs seeded once | Tests preserve edited and deliberately removed packs; bundle remains unchanged |
| Read aloud | /usr/bin/say, plain stdin, local system voice; signals for pause/resume | Native tests render an AIFF file locally; actual speakers/voice quality remain unqualified |
| Wi-Fi-only scheduling | Native Network.framework satisfied/Wi-Fi/expensive/constrained path flags | Unknown/timeouts fail closed; real Wi-Fi and Low Data Mode transitions remain unqualified |
| Packaging | Universal arm64/x86_64 executable, custom bundle ID/icon/minimum OS, notices, ad hoc signature | ZIP digest, extraction, architecture slices and signature verified before and after launch |

The build workflow uses native macOS runners, pinned Go/Node/Wails versions and immutable action revisions. `macOS-build.json` links the ZIP digest to its source revision and toolchain, without a maintenance timestamp. Per-architecture check reports identify the exact ZIP, host and performed checks. An app-source commit alone does not qualify the distributed bytes.

Four evidence gates: task/design retains the reader and native menus with the stated UI qualification gaps; privacy retains local reading and existing optional feed/sync recipients; security preserves safe feed rendering and narrow native adapters while leaving publisher trust/notarization open; recoverable delivery keeps data outside the replaceable bundle and checks the extracted artifact. The preview verdict is CONDITIONAL within native Intel and Apple Silicon runner checks. Publisher trust/notarization and the stated device/accessibility qualification remain open. Minimum macOS 13 runtime, downloaded quarantine/Gatekeeper acceptance, physical-device audio and VoiceOver remain NOT_RUN.

The architecture and checks follow [Miguel Guhlin’s VCC Go App Builder](https://mguhlin.github.io/vcc/skills/go-app-builder/SKILL.md), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The application remains MIT-licensed; third-party components retain their own licenses.

The v0.3.15-preview universal ZIP uses the same causal read/unread policy as Linux, Windows and Android. [Sync rules and coordinated upgrade](sync-format-v2.md). Native artifact checks: [workflow](https://github.com/mguhlin/rsssplat/actions/runs/48986287805), [Intel report](macOS-checks-x86_64.json), [Apple Silicon report](macOS-checks-arm64.json).
