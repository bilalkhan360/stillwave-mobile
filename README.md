<p align="center">
  <img src="brand/icon-512.png" width="120" alt="Stillwave">
</p>

<h1 align="center">Stillwave</h1>

<p align="center">
  A native Android music player for the GD Studio catalogue — search, stream, lyrics,
  playlists and offline downloads, with no account and no ads.
</p>

<p align="center">
  <a href="../../releases/latest"><b>Download the latest APK</b></a>
</p>

---

## Features

| | |
|---|---|
| **Search** | Songs or playlists across 7 sources — NetEase, Migu, YouTube Music, Tidal, Spotify, Qobuz, Ximalaya. Infinite scroll, 20 per page. |
| **Discover** | Four NetEase charts (Hot Songs, New Releases, Soaring, Originals), playlist search, shuffle favourites. |
| **Player** | Background playback in a foreground service, lock-screen and notification controls, seek, shuffle, repeat off / all / one. |
| **Lyrics** | Synced LRC with translations, auto-scroll, tap a line to seek. Falls back to [lrclib.net](https://lrclib.net). |
| **Library** | Favourites, playlists (create / rename / delete), downloads and listening history — all stored on device. |
| **Downloads** | Saves audio to the app's private music folder for offline playback, with a progress notification. |
| **Quality** | 128 kbps, 320 kbps or lossless, wherever the source provides it. The player shows the real format — e.g. `FLAC · 24-bit · 88.2 kHz` — read from the stream's FLAC header. |

## Install

1. Download `Stillwave-1.0.1.apk` from [Releases](../../releases).
2. Open it on your phone and allow installing from unknown sources when prompted.
3. On Android 13+ accept the notification permission so the lock-screen controls appear.

Android 5.0 (API 21) and newer.

## How it talks to the API

The public host `music-api.gdstudio.xyz` no longer returns search results, so a plain
HTTP client cannot drive this catalogue. The endpoint the web player actually uses is
`music.gdstudio.xyz/api.php`, and it only accepts requests that carry
`X-Requested-With: XMLHttpRequest`, sit behind Cloudflare, and are signed with
`s=crc32(<id or keyword>)` — where the site's `crc32()` is obfuscated and **keyed per
page load**, so the value cannot be reproduced outside the page.

Rather than fake all of that, Stillwave keeps a hidden `WebView` parked on the site
(`WebApi.java`) and runs the same-origin `fetch('/api.php?…')` inside it. The page
signs each request with its own `crc32()`, carries the Cloudflare clearance and speaks
exactly the dialect the web player uses. Java calls it synchronously from a worker
thread, so the rest of the app just sees `Api.search(...)` return tracks.

Artwork is then loaded straight from the CDN, and a direct-HTTP path is kept as a
fallback. The cost is one WebView in memory and a one-time ~2 s warm-up on first launch.

## Build

No Gradle, no Android Studio — just `aapt2`, `javac`, `d8` and `apksigner`.

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_SDK_ROOT=/path/to/android-sdk   # build-tools 34+, platform android-34
bash build.sh
```

`build.sh` generates the launcher icons from the artwork, compiles resources, compiles
Java 8 sources against `android.jar`, dexes with `d8`, zipaligns and signs the result
into `Stillwave-<version>.apk`.

The signing key is created on first build at `build/stillwave.jks`
(password `stillwave`, alias `stillwave`). **Keep it** — Android only accepts updates
to an installed app when they are signed with the same key.

## Project layout

```
app/
  AndroidManifest.xml
  res/                       layouts, vector icons, shapes, generated launcher icons
  src/com/stillwave/app/
    Api.java                 endpoint contract, parsing, direct-HTTP fallback
    WebApi.java              hidden WebView bridge: signs and fetches inside the site
    PlayerService.java       MediaPlayer + MediaSession + foreground notification
    PlayerCtl.java           shared queue state, repeat and shuffle
    MainActivity.java        bottom navigation, mini player
    SearchSection.java       source chips, pagination, error states
    DiscoverSection.java     charts and shortcuts
    LibrarySection.java      favourites / playlists / downloads / history
    SettingsSection.java     preferences
    PlayerActivity.java      now playing + lyrics
    PlaylistActivity.java    remote and local playlists
    LrcView.java, Lrc.java   synced lyric rendering
    Store.java               SharedPreferences persistence
    ImageLoader.java         async artwork with memory + disk cache
    Downloader.java          offline saving with progress notification
brand/                       logo source (base64) + generated store art
tools/MakeIcons.java         builds every launcher and notification icon
```

## Credits & legal

Music is streamed from public third-party services and belongs to its respective
owners. Stillwave stores nothing on any server and has no affiliation with GD Studio —
it is an unofficial client for their public API. Please support the artists you love.
