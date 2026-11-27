# RSSSplat Android preview

Native Android Views/SQLite adapter, separate from the Go/Wails desktop runtime. The feature matrix, data formats, language removal and build command are in the project README. No Gradle or NDK runtime is needed for this small Java-only app; build.py uses pinned official SDK archives, javac, D8, zipalign and apksigner.

Minimum API 26; compile/target API 36. Production manifest requests only INTERNET, disables debugging/cleartext/backup and exports only the launcher. The preview key stays outside the repository. Tests/ReaderChecks.java is a separate instrumentation harness and is not packaged in the download.

VCC final-APK checks and installed Android 16 emulator evidence are in RELEASE_EVIDENCE.md. Physical phones, TalkBack, API 26 runtime and store-account/listing readiness remain NOT RUN. The upstream App Store Compliance Guard reports no critical source findings, but its Gradle/R8 build heuristic does not match this direct D8 build; Play production optimization/account requirements need a separate store release. Do not claim this preview is store approved.
