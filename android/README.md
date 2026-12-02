# Android runner

## Requirements

- Windows, Python 3.10 or newer, and a local Drakengard USA ISO (SLUS-20732, version 1.00)
- Android Studio or Gradle 8.9 with JDK 17 or 21
- Android SDK 34, NDK 28.2.13676358 and SDK CMake 3.22.1
- Git Bash with GNU Make available on PATH (or set `MAKE` to its executable)
- Git and network access for the initial host toolchain, FFmpeg and CMake dependency downloads

## Building

In a recursive checkout of `malvino11-28/ANGRecompAndroid`, run these commands
from `external/PS2Recomp/android`:

```powershell
python prepare_game.py --iso "D:/path/to/Drakengard.iso"
```

In Git Bash, build the local FFmpeg MPEG-2 decoder with the same NDK as Gradle:

```bash
bash prepare_ffmpeg.sh /path/to/Android/Sdk/ndk/28.2.13676358
```

Then run `gradle :app:assembleRelease` from this directory. FFmpeg's static
libraries stay under `build/ffmpeg/` and are linked into the runner.

Preparation verifies the disc, extracts its files, builds the host analyzer and
recompiler, and generates the EE and VU sources. The Android build uses these
inputs in `build/game/` and the Drakengard overrides in the parent checkout's
`src/`. Preparation and APK outputs are ignored by Git. You can also open the
Android project in Android Studio after preparation.

The native target is `ps2EntryRunner` for `arm64-v8a` with minimum API 28.
The optional `-Pps2xGameRoot=D:/path/to/drakengard` still accepts a pre-generated
tree containing `src/` and `recomp/batched/`.

APK output: `android/app/build/outputs/apk/release/app-release.apk`.

## Importing an ISO on Android

On an ARM64 phone running Android 9 or later, open **Settings > Files >
Import ISO** and select your uncompressed Drakengard USA 1.00 ISO in the
system picker. Follow the progress on that tab, then return to the launcher
and choose **Play**. The APK already contains the recompiled runner code.
The import extracts disc files and checks them against the launcher's
inventory, including the SHA-256 of the boot ELF.

Leave at least 4.1 GiB free for staging the game files, plus a small filesystem
reserve. Existing game files stay in place during preparation, and saves
are preserved. If a document provider only offers a stream, the launcher
asks before making a temporary copy and needs room for the entire ISO in
addition to the extracted files. For a provider that cannot report the size
of a streamed ISO, download it to the phone and select the local copy instead.
The app uses the selected URI and its own external files directory. Builds
with a custom boot ELF outside that directory still use manual installation.

## Removing extracted game files

Close the game, then choose **Settings > Files > Delete game files** and review
the confirmation. The launcher estimates the space it can free. It removes the
known disc files, including manually copied files at those paths, and cleans
the import workspace. The source ISO, launcher preferences and memory cards
(`mc0` and `mc1`) are preserved. An active game or import blocks removal. After
removal, you can import the ISO again.

ISO import and removal in alpha.2 were tested successfully on the Galaxy A54
(SM-A546E, Mali-G68). Snapdragon devices, including the Galaxy S23, have not
been tested. Earlier A54 builds reached gameplay, with very low frame rates
and audible dropouts.

## Manual installation

Since there is no argv on Android, the guest ELF path comes from
`PS2X_DEFAULT_BOOT_ELF`, set via the `ps2xBootElf` Gradle property
(`android/gradle.properties`, or `-Pps2xBootElf=...` on the command line).


```powershell
$gameFiles = '/storage/emulated/0/Android/data/com.ps2x.runner/files'
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell mkdir -p $gameFiles
adb push build/game/iso_extracted/. "$gameFiles/"
```

Start log collection before opening the app. Leave it running through the
logos and into gameplay, then press Ctrl+C:

```powershell
adb logcat -b main -b crash -v threadtime -T 1 -s 'ps2x:I' 'raylib:I' 'AndroidRuntime:E' 'libc:F' '*:S' | Tee-Object -FilePath .\app\build\teste-a54-log.txt
```

The log includes the first decoded MPEG picture per playback. A fresh memory
card can report `result=-4` for the missing `/BASLUS-20732` save directory.
The `[audio]` reports count frames produced by the guest, requested by the
callback and replaced with silence during each interval. `producer_hz` and
`device_hz` report frames per second over that interval. `queued` is the
current ring fill and the underrun and drop counts are cumulative.

For a 24-second comparison, run the following in a separate PowerShell window
while the game is in the same gameplay segment on each build. Keep the logcat
capture running alongside it.

```powershell
curl.exe -fsSL https://raw.githubusercontent.com/google/perfetto/main/tools/record_android_trace -o .\build\record_android_trace.py
python .\build\record_android_trace.py -n -c .\perfetto-gameplay.cfg -o .\build\a54-gameplay-after.perfetto-trace
```

The trace combines thread scheduling, native CPU samples and ATrace slices for
GS GIF processing, GS readback, texture upload, presentation/pacing, MPEG
decoding and the audio callback. Each `PS2 guest VSync` slice is one guest
VSync on the `GameThread`. Count these slices per second and compare with the
on-screen counter and the `[audio]` intervals recorded during the same trace.
