# Compresso TV
Independent Android TV port plan; original Roku ZIP declares copyright 2026 and no explicit license was found. No original assets or code bundled.

Web prototype: web/index.html (no streaming). Catalog candidates disabled pending rights and ffprobe validation. Target 1280x720 progressive, ES/EN audio.

Android: Java + Media3 ExoPlayer; current beta is a small Android TV shell with local WebView UI and native Media3 playback. GitHub Actions workflow `Compresso TV Android Beta` passed on 2026-12-02 (run 46900039142) and published artifact `CompressoTV-beta-0.01`: debug APK, SHA256 file and generated catalog JSON. This is a debug build, not a release-signed APK. No physical Android TV device test is recorded. The larger root `app/` Android Studio project is separate and is not built by this workflow.
