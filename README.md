# CompressOS Cine

CompressOS Cine is the entertainment-app family for Android TV, TV boxes and compatible platforms.

## Current app port

- **GaboTV Android** lives in `compresso-tv/`.
- The existing CI validates the catalog, playlist tooling, FFmpeg/FFprobe, APK build, Android lint and unit tests.
- The artifact `compressos-cine-gabotv-android-debug` is a **debug APK**, signed with the debug key. It is not a production release.
- The build manifest and SHA256 checksums travel with the APK and catalog.

## Release boundaries

- A debug APK is not a signed store release.
- Review upstream code, content-provider terms, catalog source permissions and redistribution rights before publishing.
- XuperRoku and Xupper Crystal are not included in this repository's current validated build; track them as separate ports until their source and licensing are verified.
- Psy Flow Studio and CompressOS Studio Linux are separate video-generation projects, not dependencies of this Android TV app.
