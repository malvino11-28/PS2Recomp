# Android runner

## Requirements

- Windows, Python 3.10 or newer, and a local Drakengard USA ISO (SLUS-20732, version 1.00)
- Android Studio or Gradle 8.9 with JDK 17 or 21
- Android SDK 34, NDK 28.2.13676358 and SDK CMake 3.22.1
- Git and network access for the initial host toolchain and CMake dependency downloads

## Building

In a recursive checkout of `malvino11-28/ANGRecompAndroid`, run these commands
from `external/PS2Recomp/android`:

```powershell
python prepare_game.py --iso "D:/path/to/Drakengard.iso"
gradle :app:assembleRelease
```

Preparation verifies the disc, extracts its files, builds the host analyzer and
recompiler, and generates the EE and VU sources. The Android build uses these
inputs in `build/game/` and the Drakengard overrides in the parent checkout's
`src/`. Preparation and APK outputs are ignored by Git. You can also open the
Android project in Android Studio after preparation.

The native target is `ps2EntryRunner` for `arm64-v8a` with minimum API 28.
The optional `-Pps2xGameRoot=D:/path/to/drakengard` still accepts a pre-generated
tree containing `src/` and `recomp/batched/`.

APK output: `android/app/build/outputs/apk/release/app-release.apk`.

## Running a game

Since there is no argv on Android, the guest ELF path comes from
`PS2X_DEFAULT_BOOT_ELF`, set via the `ps2xBootElf` Gradle property
(`android/gradle.properties`, or `-Pps2xBootElf=...` on the command line).


```powershell
$gameFiles = '/storage/emulated/0/Android/data/com.ps2x.runner/files'
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell mkdir -p $gameFiles
adb push build/game/iso_extracted/. "$gameFiles/"
```

View raylib and runtime logs with `adb logcat -s raylib ps2x`.
