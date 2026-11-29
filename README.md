# Levyra for macOS

This is an independent fork of [Levyra](https://github.com/LUC4N3X/Levyra-deepsound) by LUC4N3X.

It adds macOS support to the desktop app and ships a native macOS app:

- a macOS app bundle and DMG with libVLC and the Java runtime bundled;
- Now Playing and media key integration, the macOS menu bar, and `levyra://` deep links;
- CoreAudio output selection, including exclusive (hog) mode with automatic sample-rate matching.

Download the DMG from [Releases](https://github.com/marcocebrian/Levyra-mac/releases). The [macOS guide](docs/macos.md) covers installation and building from source. The app isn't signed or notarized, so macOS will ask you to confirm the first launch.

Everything else, including the Android, Windows and Linux apps, comes from upstream. Report issues that aren't specific to macOS to the [original project](https://github.com/LUC4N3X/Levyra-deepsound).

Licensed under the [GNU GPL v3.0](LICENSE), like the original project. See the [Legal Notice](docs/legal/LEGAL.md).
