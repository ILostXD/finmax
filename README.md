<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/finmax_logo_white.png">
  <img src="assets/finmax_logo_black.png" alt="finmax" width="420">
</picture>

**A Jellyfin client for Android TV, phones and tablets.**

[![Latest release](https://img.shields.io/github/v/release/ILostXD/finmax?style=flat-square&color=7E49B3&label=release)](https://github.com/ILostXD/finmax/releases/latest)
[![License](https://img.shields.io/github/license/ILostXD/finmax?style=flat-square&color=000000)](LICENSE)
![Android 8.0+](https://img.shields.io/badge/Android%20%2F%20Android%20TV-8.0%2B-000000?style=flat-square&logo=android)
![Jellyfin 10.10+](https://img.shields.io/badge/Jellyfin-10.10%2B-7E49B3?style=flat-square&logo=jellyfin&logoColor=white)

[Download](https://github.com/ILostXD/finmax/releases/latest) · [Installation](#installation) · [Features](#features) · [Building](#building)

<br>

<img src="docs/screenshots/home.jpg" alt="finmax home screen" width="88%">

</div>

> [!NOTE]
> finmax is in alpha. Please report problems in [Issues](https://github.com/ILostXD/finmax/issues).
>
> Most of its code is written with AI (Claude). Features are tried on a real TV and phone, and releases go through automated tests.

## Features

**Browsing**
- Featured carousel and Netflix-style rows, with previews that play when a card stays focused and continue in the player without restarting.
- Details pages with background clips, full cast and crew, seasons and episodes, and a page for each cast member.
- Ratings as stars, as Rotten Tomatoes scores, or both.
- Continue Watching and Next Up, optionally merged into one row. Home rows can be reordered and hidden.
- Movies and shows with sorting, filters and genres; collections, playlists and My List. Any row opens as a full page.
- Hold a card for its menu: play, My List, mark watched, rate, or take it off Continue Watching.
- *Pick for me*: say how much time you have and what mood you're in, and get three titles you haven't seen.
- A history of everything watched. Watched marks and progress update everywhere at once.

**Phones and tablets**
- The same app and design, laid out for touch, upright or sideways.
- Pull a page down to load it again.
- A movie starts playing on its page, and Play carries on from there. Scroll down and its buttons move into the top bar.
- Three tab bar styles: solid, see-through, or a floating glass pill.
- A player with touch controls and double-tap to skip. Leave the app and the film carries on in a small window.

**Phone and TV together**
- Send a film from the phone to the TV and back; it carries on from the same second.
- Use the phone as a remote, with a timeline, a D-pad and the phone's keyboard.
- Pair with a Google TV or Android TV once, and the phone can also turn it on and open finmax there.

**Search and Discover**
- One search for your library and for titles you don't have yet, with type, genre, watched and sorting filters.
- Discover: trending, popular and upcoming titles, requested through Seerr, Jellyseerr or HolyArrs.
- With HolyArrs, trailers play right on a title's page. On a phone, mobile data is used only if you allow it.
- Pages for actors and crew with everything else they were in, also what isn't in your library.

**Playback**
- Direct play wherever the device can decode the file; the server converts only what it can't.
- Two engines: ExoPlayer, and mpv for styled ASS/SSA subtitles, selected automatically.
- A sleep timer: after a while, or at the end of the episode.
- Refresh-rate matching, episode queue, skipping intros, recaps and credits, trickplay thumbnails.
- AC3, E-AC3 and DTS audio decoded on the device when it has no decoder of its own.

**Subtitles**
- Delay adjustment during playback, remembered per title and track.
- A sync assistant that detects constant offsets, frame-rate mismatches and different cuts, and suggests better-matching subtitles from Jellyfin or Bazarr.
- *Subtitles are bad…* in the player: fix the timing, switch track, or get another file while the film plays on.
- Size, position, background and drop shadow options.

**With HolyArrs (optional)**
- A Requests page where pictures fill with colour as they download, and a message when something is ready.
- Report a bad copy from the player or the details page. Managers can pick a replacement.
- After a movie, season or show, finmax can offer to delete it. It always asks first, and you can undo.
- Save a subtitle timing fix for every device.

Seerr, Jellyseerr and Bazarr keep working as before. Without HolyArrs, none of its buttons appear.

**Also included**
- Profiles with optional PIN locks, picked over art from your own library. finmax can ask who's watching every time it opens.
- A short setup on the first start for languages, playback and looks.
- Screensaver, in the app and as the Android TV screensaver.
- In-app updates from GitHub releases.
- Quick Connect sign-in and local server discovery.

## Screenshots

### TV

<table>
<tr>
<td><img src="docs/screenshots/details.jpg" alt="Movie details"></td>
<td><img src="docs/screenshots/home-rows.jpg" alt="Home rows"></td>
</tr>
<tr>
<td><img src="docs/screenshots/profiles.jpg" alt="Choosing a profile"></td>
<td><img src="docs/screenshots/search.jpg" alt="Search over the library and Discover"></td>
</tr>
<tr>
<td><img src="docs/screenshots/discover.jpg" alt="Discover"></td>
<td><img src="docs/screenshots/series.jpg" alt="Series details"></td>
</tr>
<tr>
<td><img src="docs/screenshots/requests.jpg" alt="Requests on their way"></td>
<td><img src="docs/screenshots/pick.jpg" alt="Pick for me"></td>
</tr>
</table>

### Phone

<table>
<tr>
<td><img src="docs/screenshots/phone-home.jpg" alt="Home on a phone"></td>
<td><img src="docs/screenshots/phone-details.jpg" alt="Movie details on a phone"></td>
<td><img src="docs/screenshots/phone-search.jpg" alt="Search on a phone"></td>
<td><img src="docs/screenshots/phone-discover.jpg" alt="Discover on a phone"></td>
<td><img src="docs/screenshots/phone-profiles.jpg" alt="Choosing a profile on a phone"></td>
</tr>
</table>

## Installation

**On a TV**

1. Install **Downloader** (by AFTVnews) from the Google Play Store on the TV.
2. Allow it to install apps: *Settings → Apps → Security & restrictions → Unknown sources*.
3. In Downloader, enter:
   ```
   https://github.com/ILostXD/finmax/releases/latest/download/finmax.apk
   ```
4. Install the app, open it and sign in to your Jellyfin server.

**On a phone or tablet**

Open [the latest finmax.apk](https://github.com/ILostXD/finmax/releases/latest/download/finmax.apk) in the browser, allow the browser to install apps when Android asks, and sign in.

New versions can be installed from *Settings → About & updates*.

With ADB:

```bash
adb install -r finmax.apk
```

## Requirements

- Android TV, Google TV, or an Android phone or tablet; Android 8.0 or newer
- Jellyfin server 10.10 or newer
- Optional: Seerr or Jellyseerr for Discover, Bazarr for subtitle downloads, or [HolyArrs](https://github.com/HolyArrs/HolyArrs) for both

## Building

Requires JDK 17 and the Android SDK (platform 36).

```bash
./gradlew :app:assembleRelease
```

```bash
./gradlew :core:test :app:testDebugUnitTest
```

Use release builds on TV hardware; debug builds are considerably slower.

## Built with

Kotlin, Jetpack Compose for TV, Media3, [libmpv-android](https://github.com/jarnedemeulemeester/libmpv-android), the [Jellyfin Kotlin SDK](https://github.com/jellyfin/jellyfin-sdk-kotlin), Coil and OkHttp. [Wholphin](https://github.com/damontecres/Wholphin) served as the functional reference.

finmax is not affiliated with Jellyfin, Netflix, Seerr or HolyArrs.

## License

[GPL-3.0](LICENSE)
