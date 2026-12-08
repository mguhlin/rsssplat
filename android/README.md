# RSSSplat Android preview

Native Android Views/SQLite adapter, separate from the Go/Wails desktop runtime. The feature matrix, data formats, language removal and build command are in the project README. No Gradle or NDK runtime is needed for this small Java-only app; build.py uses pinned official SDK archives, javac, D8, zipalign and apksigner.

Opening an entry marks it read immediately, with a three-minute local grace period after leaving it before it disappears from Unread and Previous/Next navigation. Reopening it renews the window on departure. Grace deadlines survive app restarts, and expired entries hide automatically from an open list. Explicit read/bulk actions dismiss immediately; Mark unread cancels hiding.

Settings offers opt-in periodic background refresh, defaulting to 60 minutes over unmetered Wi-Fi. FeedRefresh uses four download workers and conditional requests; FeedRefreshJob persists the schedule through the system JobScheduler. ReaderStore keeps foreground and background data semantics identical.

Minimum API 26; compile/target API 36. Production requests INTERNET, ACCESS_NETWORK_STATE and RECEIVE_BOOT_COMPLETED. The launcher is exported; the exported FeedRefreshJob requires Android’s signature-level BIND_JOB_SERVICE permission. Debugging, cleartext and backup remain disabled. The preview key stays outside the repository. Tests/ReaderChecks.java is a separate instrumentation harness and is not packaged in the download.

VCC final-APK checks and installed Android 16 emulator evidence are in RELEASE_EVIDENCE.md. Physical phones, TalkBack, API 26 runtime and store-account/listing readiness remain NOT RUN. The upstream App Store Compliance Guard reports no critical source findings, but its Gradle/R8 build heuristic does not match this direct D8 build; Play production optimization/account requirements need a separate store release. Do not claim this preview is store approved.

## Google Play paid edition

The separate **RSSsplat Plus** build is prepared through `python3 android/play/build.py`. It produces an upload-signed app bundle and bundle-generated local-test APKs, with the Play update adapter and the application ID `org.splatworks.rsssplat.plus`. Android already uses app-private writable storage; Plus has its own database and caches alongside the free edition. See [Play preparation and signing custody](play/README.md) for the proposed proceeds-based pricing, validation and remaining owner/Store actions. It has not been submitted or approved.
