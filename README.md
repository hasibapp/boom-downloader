# Boom Downloader (single-AAR yt-dlp + Python + FFmpeg + aria2c)

Kotlin + XML (ViewBinding) Android app bundling **Python 3.12 + yt-dlp + FFmpeg + aria2c** in one AAR:
`io.github.farimarwat:youtubedl-boom:1.0.24` (plus `youtubedl-boom-commons:1.3`).

## Features
- First launch unpacks Python, FFmpeg and aria2c from the AAR into `noBackupFilesDir` (no extra asset download).
- `YoutubeDL.getInstance().updateYoutubeDL(context, channel)` updates yt-dlp **inside the app** from STABLE / NIGHTLY / MASTER GitHub channels; the UI has an "yt-dlp আপডেট করুন" button and channel selector.
- URL metadata/format listing via `YoutubeDL.getInfo(YoutubeDLRequest(...))`.
- Fast multi-connection downloads via bundled aria2c (`--downloader <nativeLibraryDir>/libaria2c.so`, `-x 2..8`, `-k 1M`), FFmpeg merge/extract (`--ffmpeg-location <nativeLibraryDir>/libffmpeg.so`), queue, cancel, retry, foreground service notification, Wi-Fi-only switch.
- Completed files published to `Downloads/BoomDownloader` via MediaStore (Android 10+) or `WRITE_EXTERNAL_STORAGE` (Android 9 and below).

## Build
GitHub Actions (`.github/workflows/build.yml`) runs `gradle assembleDebug` on push to `main`, uploads the APK artifact, and attaches `app-debug.apk` to `v*` tags.

```bash
gradle assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk` (~105 MB, arm64-v8a + armeabi-v7a).

## Key code
- `Engine.kt` — `YoutubeDL.init(withFfmpeg = true, withAria2c = true)` and `YoutubeDL.updateYoutubeDL(...)`
- `DownloadService.kt` — queued downloads, aria2c/FFmpeg args, progress notification, cancellation
- `FormatOptions.kt` — yt-dlp `-f` presets built from `VideoInfo.formats`
- `Storage.kt` — MediaStore publishing

## Legal note
Only download content you own or have permission to download. YouTube's ToS prohibits downloading, and such apps are not allowed on Google Play.
