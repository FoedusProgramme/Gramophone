# Nova Music

A lightweight, ad-free offline music player for Android, built with **Media3** and **Material 3 (Material You)**.

> **Note:** Nova Music is a personal fork of [Gramophone](https://github.com/FoedusProgramme/Gramophone) by FoedusProgramme and its contributors. Most of the foundation comes from their work.

## Features

- **Clean and minimal:** fast, no ads, no accounts, fully offline.
- **Material 3 and dynamic theming**
  - Player colors generated from the current album art.
  - Themed app icon (Android 12+).
  - Light, dark, and pure-black dark themes.
- **Local music library**
  - Fast scanning through `MediaStore`.
  - Browse by songs, albums, artists, genres, dates, folders, and filesystem.
  - Search, sorting, custom playlists, favorites, and a play queue.
  - Folder whitelist/blacklist and a minimum song length filter.
- **Synced lyrics**
  - Supports `.lrc`, `.ttml`, and `.srt`.
  - Word-by-word sync where the lyrics file provides timing.
  - Optional lyrics in the notification and status bar (status bar lyrics only on supported devices).
- **Audio**
  - ReplayGain support.
  - Playback speed and pitch control, and a sleep timer.
  - Audio signal chain view (formats, devices, sample rates).
  - Works with the system equalizer and third-party equalizer apps.

## Requirements

- JDK 21
- Android SDK with platform 37 (`compileSdk = 37`)
- Git with submodule support
- A device or emulator running Android 6.0 (API 23) or newer

## Building from source

**1. Clone with submodules**

```bash
git clone --recurse-submodules https://github.com/eyadtamer2009/Nova-Music.git
cd Nova-Music
```

If you already cloned without submodules:

```bash
git submodule update --init --recursive
```

This pulls three submodules: `media3`, `libusb-cmake`, and `farbot` (the last two live under `hificore/src/main/cpp/`).

**2. Create `package.properties`** in the repository root. The build fails without this file.

```properties
releaseType=SelfBuilt
```

**3. Build the debug APK**

```bash
./gradlew assembleDebug
```

On Windows use `gradlew.bat assembleDebug`. The APK is written to `app/build/outputs/apk/debug/`.

Release builds need signing keys supplied through `package.properties` (`NOVA_RELEASE_STORE_FILE`, `NOVA_RELEASE_STORE_PASSWORD`, `NOVA_RELEASE_KEY_ALIAS`, `NOVA_RELEASE_KEY_PASSWORD`). Never commit this file; it is already in `.gitignore`.

## Project layout

| Path | Purpose |
| --- | --- |
| `app/` | The Android application |
| `hificore/` | Native audio core (includes libusb for USB audio output) |
| `misc/` | Extra modules: ALAC decoder and audio effect helpers |
| `baselineprofile/` | Baseline profile generation for startup performance |
| `media3/` | Media3 fork, included as a submodule |
| `fastlane/` | Store metadata and release lanes (inherited from Gramophone) |

The application ID is `com.nova.novamusic`. The Kotlin source packages still use the upstream `org.akanework.gramophone` namespace.

## Known limitations

- No prebuilt releases yet; you need to build from source.
- The `media3` submodule points to a third-party fork ([nift4/media](https://github.com/nift4/media)). If that repository changes or disappears, builds may break.

## Contributing

Issues and pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md) first.

## Credits

- [Gramophone](https://github.com/FoedusProgramme/Gramophone) by FoedusProgramme and contributors, the project this is forked from.
- [AndroidX Media3](https://github.com/androidx/media) for playback.
- [nift4/media](https://github.com/nift4/media), the Media3 fork used as a submodule.

## License

Licensed under the **GNU General Public License v3.0**. See [LICENSE](LICENSE) for details.

Because this is a derivative of a GPL-3.0 project, any distributed version of Nova Music must also be released under GPL-3.0 with its source available.
