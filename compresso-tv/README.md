# Compresso TV
Independent Android TV port plan; original Roku ZIP declares copyright 2026 and no explicit license was found. No original assets or code bundled.

Web prototype: web/index.html (no streaming). Catalog candidates disabled pending rights and ffprobe validation. Target 1280x720 progressive, ES/EN audio.

Android: Kotlin + Media3 ExoPlayer; typed catalog Channel/Movie/Series/Season/Episode; ordered MediaItem queue within season, natural end transition; optional credits detector only in final 120 seconds, sustained text/low-motion evidence, user confirmation initially, no skip on uncertainty. Remote key down/up monotonic timing >3000 ms triggers one bounded ±60 second seek; cancel on focus loss. Search via star/menu fallback; favorites persisted by stable ID and grouped by type. Test last episode, mixed seasons, long press, false credit positives, search and persistence. GitHub Actions Android SDK/Gradle build, lint, unit tests, emulator smoke test, debug APK artifact. APK and engine pending.
