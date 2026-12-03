# Compresso TV 0.01
Reference architecture: GABOTV Roku SceneGraph HomeScreen, VideoPlayer, SettingsScreen, SetupScreen, M3UTask, HdCatalogTask. Independent implementation; original assets/providers not redistributed.
Android HomeScreen wraps existing first-party web UI locally; native VideoPlayer uses Media3. Catalog discovery separated from playback, candidate gate checks HD progressive and language. Source list: public broadcaster endpoints France 24 and DW, indexed by iptv-org; no proxy or restream. Geographic availability and distribution terms require review before public/commercial release. Audio tags absent means disabled, not guessed. Local fallback catalog deliberately disabled. No device tests yet. M3U import, VOD/series queue, credits detection, parental controls and full settings are deferred; existing settings prototype is not functional. Android API 23+ intended; actual device compatibility requires testing.


## CI artifact ledger

The `GaboTV Android` workflow completed successfully on 2026-12-02 (run `46932916646`). Artifact `GaboTV-Android-debug` contains the debug APK, SHA256 file, generated catalog JSON and lint report. CI ran catalog and playlist unit tests, JavaScript syntax validation, FFmpeg/FFprobe smoke test, Gradle lint/unit tests and catalog audit. It did not run an emulator or physical Android TV device test. The APK is debug-signed, not release-signed.
