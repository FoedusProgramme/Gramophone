# Nova Music

A modern, lightweight, and sleek offline music player for Android built with **Media3** and **Material 3 (Material You)** design principles.

## ✨ Features
- **Clean & Minimalistic:** Light, fast, and completely ad-free experience.
- **Material 3 & Dynamic Theming:**
  - Adaptive player UI colors extracted dynamically from album art (Monet).
  - Themed app icon support (Android 12+).
- **Smart Music Library:**
  - Fast local music scanning via `MediaStore`.
  - Search and browse by Songs, Albums, Artists, Folders, and Filesystem.
  - Natural sorting and custom playlist support.
- **Synced Lyrics:**
  - Supports `.lrc`, `.ttml`, and `.srt` formats.
  - Smooth word/syllable karaoke-style synchronization.
- **Audio Quality:**
  - Full support for ReplayGain 2.0.
  - Seamless integration with system and third-party Equalizer apps.

## Credits & Acknowledgments
This project is a personal fork and customization built upon the incredible open-source work of **[Gramophone](https://github.com)** by **[FoedusProgramme](https://github.com)** and its contributors. Huge thanks to them for creating such a clean, well-architected foundation!

## 🛠️ Building from Source

### 1. Clone & Submodules
This project relies on git submodules (such as Media3). Initialize them before building:
```bash
git submodule update --init --recursive
```

### 2. Package Configuration
Create a file named `package.properties` in the root directory of the repository and add the following line:
```properties
releaseType=SelfBuilt
```

### 3. Build APK
Run the Gradle wrapper to assemble the debug APK:
```bash
./gradlew assembleDebug
```

## 📄 License
This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see the [LICENSE](./LICENSE) file for details.
