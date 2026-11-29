<div align="center">

<img src=".github/logo-light.png" width="128" height="128" alt="Kitsu">

# Kitsu

**A music player for the files you actually own.**<br>
Local library, careful sound, no account and no cloud in between.

[![Latest release](https://img.shields.io/github/v/release/loklifay/kitsu?style=for-the-badge&labelColor=2f2f36&include_prereleases&label=release&color=8b5cf6)](https://github.com/loklifay/kitsu/releases/latest)
[![License: GPL-3.0-or-later](https://img.shields.io/badge/license-GPL--3.0--or--later-f97316?style=for-the-badge&labelColor=2f2f36)](LICENSE)
![Android 8+](https://img.shields.io/badge/Android-8%2B-3DDC84?style=for-the-badge&labelColor=2f2f36&logo=android&logoColor=white)
<br>
[![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Media3](https://img.shields.io/badge/Media3-34A853?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com/media/media3)

[**Download**](#download) · [Features](#what-it-does) · [Formats](#formats) · [Privacy](#privacy)

**English** · [Русский](README.ru.md)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/preview-dark.webp">
  <img src=".github/preview-light.webp" width="100%" alt="Kitsu: home, albums, an album and the player">
</picture>

</div>

---

## <picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/sparkles.svg"><img src=".github/icons/light/sparkles.svg" width="24" height="24" align="absmiddle" alt=""></picture>&nbsp;What it does

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/sliders-horizontal.svg"><img src=".github/icons/light/sliders-horizontal.svg" width="18" height="18" align="top" alt=""></picture> **Sound you can shape**<br>
A parametric equalizer with as many bands as you like, AutoEQ headphone profiles, and three output profiles: full processing in 32-bit float, a pure path that leaves the decoder's output untouched, or hardware offload to save battery.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/gauge.svg"><img src=".github/icons/light/gauge.svg" width="18" height="18" align="top" alt=""></picture> **Even loudness**<br>
Reads ReplayGain and R128 tags, measures files without them itself (EBU R128), and can write the result back into the tags.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/blend.svg"><img src=".github/icons/light/blend.svg" width="18" height="18" align="top" alt=""></picture> **Seamless transitions**<br>
Gapless playback and crossfade, with a smart mode that keeps an album played in order seamless and skips the silence at a track's end.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/library.svg"><img src=".github/icons/light/library.svg" width="18" height="18" align="top" alt=""></picture> **Handles a big library**<br>
Tens of thousands of tracks by album, artist, genre, composer or folder tree. CUE sheets split a disc image into real tracks, and several artists per track are understood.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/mic-vocal.svg"><img src=".github/icons/light/mic-vocal.svg" width="18" height="18" align="top" alt=""></picture> **Synced lyrics**<br>
From the file, a `.lrc` beside it or LRCLIB, shown right in the player. Write your own, shift the timing per track, and publish to LRCLIB.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/tag.svg"><img src=".github/icons/light/tag.svg" width="18" height="18" align="top" alt=""></picture> **Edits tags**<br>
A tag editor for single tracks and whole selections, covers included, with missing details filled in from MusicBrainz.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/scissors.svg"><img src=".github/icons/light/scissors.svg" width="18" height="18" align="top" alt=""></picture> **Trims tracks**<br>
Cut a long intro or a hidden track off a file and keep its tags.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/list-music.svg"><img src=".github/icons/light/list-music.svg" width="18" height="18" align="top" alt=""></picture> **Playlists that keep themselves**<br>
Smart playlists built from rules, plus import and export of M3U, M3U8 and PLS.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/wifi.svg"><img src=".github/icons/light/wifi.svg" width="18" height="18" align="top" alt=""></picture> **Wi-Fi transfer**<br>
Upload and manage music from a browser on the same network, PIN-protected.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/cast.svg"><img src=".github/icons/light/cast.svg" width="18" height="18" align="top" alt=""></picture> **Plays elsewhere too**<br>
Chromecast, Android Auto, home-screen widgets, quick settings tiles and an always-on display.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/headphones.svg"><img src=".github/icons/light/headphones.svg" width="18" height="18" align="top" alt=""></picture> **Knows your headphones**<br>
Settings per output device, remappable headset buttons, and gestures for when the phone is in your pocket.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/radio.svg"><img src=".github/icons/light/radio.svg" width="18" height="18" align="top" alt=""></picture> **Radio and streams**<br>
Internet radio stations and direct audio links saved next to your library.

<picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/chart-column.svg"><img src=".github/icons/light/chart-column.svg" width="18" height="18" align="top" alt=""></picture> **Listening statistics**<br>
What you play most, kept on the device, and optional scrobbling to ListenBrainz.

The interface is in English and Russian.

## <picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/file-music.svg"><img src=".github/icons/light/file-music.svg" width="24" height="24" align="absmiddle" alt=""></picture>&nbsp;Formats

| Kind | Formats |
| --- | --- |
| Lossy | MP3, AAC (`.m4a`, `.aac`), Ogg Vorbis, Opus |
| Lossless | FLAC, WAV, up to 32-bit / 384 kHz |
| Playlists | M3U, M3U8, PLS |
| Lyrics | LRC, Enhanced LRC |
| Disc images | CUE beside the image, or embedded in FLAC |

AIFF, WMA, APE and ALAC are not supported: Media3 has no extractor for them.

## <picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/download.svg"><img src=".github/icons/light/download.svg" width="24" height="24" align="absmiddle" alt=""></picture>&nbsp;Download

Builds are on the [Releases](https://github.com/loklifay/kitsu/releases/latest) page. Kitsu needs
Android 8.0 or newer on an ARM phone or tablet. Each release is built and signed by GitHub Actions from
its tag, with `SHA256SUMS.txt` and the R8 mapping beside the APK.

<details>
<summary><picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/hammer.svg"><img src=".github/icons/light/hammer.svg" width="18" height="18" align="absmiddle" alt=""></picture>&nbsp;<b>Building from source</b></summary>

<br>

You need the Android SDK. Gradle provisions the JDK it runs on (21) by itself.

```sh
git clone https://github.com/loklifay/kitsu
cd kitsu
./gradlew :app:assembleDebug
```

A release build is signed from the `KITSU_RELEASE_*` Gradle properties (or a local `.env`) and refuses
to build without them.

Every change has to pass `./gradlew :app:compileDebugKotlin :app:ktlintCheck :app:detekt :app:testDebugUnitTest`.
The Wi-Fi transfer page lives in `wifi-web/` and is built with [Bun](https://bun.sh):
`bun install`, then `bun run embed` writes it into the app's assets.

</details>

## <picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/shield-check.svg"><img src=".github/icons/light/shield-check.svg" width="24" height="24" align="absmiddle" alt=""></picture>&nbsp;Privacy

Kitsu has no accounts, no analytics and no advertising. Your library, playback history, statistics and
settings stay on the device. The app goes online only to:

- look up covers at iTunes, Deezer and MusicBrainz and fill in tags from MusicBrainz, once you switch
  that on, sending artist, album or track names
- find lyrics at LRCLIB by title, artist, album and length when a track has none of its own, and
  publish lyrics you synced yourself only when you ask it to
- scrobble to ListenBrainz, once you switch it on and enter your token
- play the radio stations and links you add.

Wi-Fi transfer and Chromecast serve your files to your own local network only while they run. A settings
backup never carries the ListenBrainz token or the Wi-Fi PIN.

## <picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/activity.svg"><img src=".github/icons/light/activity.svg" width="24" height="24" align="absmiddle" alt=""></picture>&nbsp;Status

Kitsu is developed by one person and has been tested on a limited set of devices. Expect rough edges,
and please [report them](https://github.com/loklifay/kitsu/issues/new/choose). The log the form asks for
is under Settings › Advanced › Logs. Pull requests are rarely accepted, so open an issue first, see
[CONTRIBUTING.md](CONTRIBUTING.md). Security issues go to [SECURITY.md](SECURITY.md), not the tracker.
What changed in each release is in its notes on the [Releases](https://github.com/loklifay/kitsu/releases)
page.

## <picture><source media="(prefers-color-scheme: dark)" srcset=".github/icons/dark/scale.svg"><img src=".github/icons/light/scale.svg" width="24" height="24" align="absmiddle" alt=""></picture>&nbsp;License

Copyright © 2026 loklifay. Kitsu is free software under the
[GNU General Public License v3.0 or later](LICENSE), with an additional permission to link with
Google Play services for Chromecast support, see [NOTICE](NOTICE). Contributions are made under the
[Contributor License Agreement](CLA.md), see [CONTRIBUTING.md](CONTRIBUTING.md).

---

<div align="center">
<sub>Built with Kotlin, Compose and Media3, for people who still keep their music in files.<br>
If Kitsu plays your library well, a ⭐ helps others find it.</sub>
</div>
