# StillZero

A minimalist **New Year bad-habit counter** for Android. Start Day 1 at `0`, and pause 7 seconds before every slip.

Built on January 1, 2027 as a quiet, distraction-free companion for breaking a bad habit in the new year — no streaks to gamify, no accounts, no noise. Just you, the number, and seven seconds to reconsider.

## How It Works

1. **Mark it before you do it.** Whenever you're about to give in to a bad habit, open **StillZero** first.
2. **Take the 7-second pause.** Press and hold anywhere on the screen for 7 full seconds. A pure-white curtain slowly rises across the display with subtle second-by-second haptics and ascending tones — creating intentional friction that breaks autopilot and makes you think about what you're about to do. Release early and the curtain quietly drops back down.
3. **Final confirmation.** At 7 seconds, the screen blurs behind a crisp prompt (`0 → 1` — *"Increase count?"*), giving you one final moment to tap **Cancel** and stay at zero, or **Confirm** to log it honestly.

## Features

- **Pure monochrome UI** — edge-to-edge `#000000` and `#FFFFFF` Jetpack Compose design with zero clutter or ads.
- **Bundled geometric sans-serif (`DM Sans`)** — crisp, balanced numerals (`tnum` aligned, unslashed `0`).
- **Real-time inverted chrome** — the top-left back arrow flips cleanly from white to black pixel-for-pixel along the rising curtain edge.
- **Hardware-accelerated blur** — smooth `18dp` Gaussian background blur behind the confirmation sheet on Android 12+ (with a darker scrim fallback on Android 8–11).
- **Synthesized tactile feedback** — lightweight programmatic PCM sine-wave tones (`AudioTrack`) and haptics with zero bundled audio assets.
- **Offline & private** — synchronous local `SharedPreferences` storage; zero internet permission, zero analytics, zero tracking.
- **Tiny footprint** — ~791 KB universal release APK (Android 8.0+ / `minSdk 26`).

## Download & Install

Grab the latest installable APK from the [Releases page](https://github.com/piiyuuush/still-zero/releases/latest) (`MinimalCounter.apk`, labeled `StillZero-v1.0.0.apk`) and open it on your Android phone, or install via ADB:

```bash
adb install -r MinimalCounter.apk
```

*(Personal release builds are signed with the Android debug key for direct sideloading.)*

## Build from Source

Requirements: JDK 17+ and Android SDK (`compileSdk 35`, `minSdk 26`).

```bash
./gradlew testDebugUnitTest assembleDebug
./gradlew assembleRelease
```

The shrunk release APK is generated at `app/build/outputs/apk/release/app-release.apk`.

## License

This project is licensed under the **MIT License** — see the [LICENSE](LICENSE) file for details.
