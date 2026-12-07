<div align="center">
  <img src="assets/asuka-logo.png" alt="AsukaMusic logo" width="144" height="144" />
  <h1>AsukaMusic</h1>
  <p><strong>A customizable, bass-reactive YouTube Music &amp; local audio client for Android</strong></p>
  <p>
    <img src="https://img.shields.io/badge/Platform-Android%207.0%2B-D01A42?style=for-the-badge&logo=android&logoColor=white" alt="Android 7.0+" />
    <img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20M3-1C1C1E?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose + Material 3" />
    <img src="https://img.shields.io/badge/Audio-Media3%20ExoPlayer-FA243C?style=for-the-badge" alt="Media3 ExoPlayer" />
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPLv3-0d1117?style=for-the-badge" alt="License" /></a>
  </p>
</div>

---

> [!NOTE]
> **AsukaMusic** is a customized Android fork inspired by [Metrolist](https://github.com/MetrolistGroup/Metrolist), redesigned with an Apple Music–inspired frosted glass aesthetic, a real-time bass-reactive Rich Player, live Sound FX, and a full **UI Studio**.

## What Makes AsukaMusic Different

### What's New (Metrolist-inspired additions)
- **Rare tracks:** search also queries YouTube's Videos filter, so uploads, live cuts and remixes missing from Spotify show up under *Rare & Videos*.
- **Cover art fixes:** album tracks inherit the album cover and the player falls back to the video frame when art is missing or fails to load.
- **Music recognition (Shazam):** tap the mic in Search to identify a song and play it.
- **Scrobbling:** ListenBrainz (user token) and Last.fm (add `LASTFM_API_KEY` / `LASTFM_SECRET` to `local.properties`); liked songs are loved on Last.fm.
- **Skip silence** and an **animated canvas** player layer (plug sources in through `CanvasProvider`).
- Cancelled requests no longer show "StandaloneCoroutine was cancelled".

### What's New in 14.2
- **Share & Start Radio:** Share any track as a YouTube Music link, or start an endless radio from a song in one tap.
- **Backup & Restore:** Export your likes, playlists, history and stats to a JSON file and restore them on any device.
- **Cover Art Everywhere:** Artwork now appears in the media notification and on the lock screen.
- **Accent Glow Backdrop:** A soft, accent-tinted gradient sits behind every screen for a more immersive look.
- **Build Fixes:** Missing `proguard-rules.pro` added and local debug builds no longer require a pre-made keystore.

### Rich Bass-Reactive Player
- **Real-Time Bass Bounce Engine:** Analyzes live PCM low-frequency energy (`BassReactiveAudioProcessor`) to drive spring-physics artwork bounce and pulsing beat rings in sync with every kick and bass note.
- **Dynamic Colored Aura:** Extracts vibrant palette hues from the active track's artwork (`ArtworkPalette`) to render animated multi-stop gradients behind the player when **Rich Player** is enabled.
- **Vinyl Spin & Custom Geometry:** Toggle smooth turntable rotation and dial in your preferred album artwork corner roundness.
- **In-Player Tools:** Built-in **Synced Lyrics**, **Playing Next** queue drawer, and **Sleep Timer**.

### UI Studio (Full Visual Customization)
- **Appearance Modes:** Switch between **System**, **Light**, **Dark**, and **Pure Black (OLED)**.
- **Accent Palettes & Material You:** Enable Android 12+ dynamic wallpaper colors or choose curated accents (**Apple Crimson**, **Spatial Violet**, **Studio Mint**, **Warm Gold**, **Ocean Cyan**).
- **Flexible Chrome:** Pick between **Frosted Capsule**, **Docked Glass**, or **Compact Card** mini-player styles, **Frosted Dock** or **Classic Bar** navigation, and **Compact Density** lists.

### Live Sound FX & Presets
- **Real-Time Audio Controls:** Fine-tune **Bass Boost**, **Playback Speed**, and **Pitch Shift** on the fly.
- **Vibe Presets:** Instant switching between **Studio Flat**, **Sub-Bass Boost**, **Slowed + Warm**, and **Nightcore**.

### Smart Playlists & Library
- **2×2 Mosaic Cover Art:** Playlists automatically generate 2×2 artwork collages from their tracks (or single-cover / branded gradient emblems).
- **Rich Playlist Editor:** Add custom descriptions, **Pin** favorite playlists to the top, reorder tracks, sort by *Custom / Title / Artist / Duration*, search inside any playlist, and queue entire mixes with **Play Next** or **Add to Queue**.
- **Quick Track Curation:** Add songs straight from your **Liked Songs** or **Recently Played** history, or save any YouTube Music playlist/album into your library in one tap.
- **Local Audio & Stats:** Import local audio files from your device and track plays and listening minutes in **Listening Pulse**.

### Resilient YouTube Playback & Optional Sign-In
- **PoToken & WebView Fallback:** Combines native InnerTube requests with BotGuard Proof-of-Origin tokens (`PoTokenProvider`) and an offscreen `WebViewStreamResolver` for reliable streaming.
- **YouTube Account Sign-In:** Optional in-app WebView Google/YouTube sign-in (`SAPISIDHASH` + session cookies) to verify sessions on cloud or restricted IPs.

---

## Tech Stack

| Layer | Technologies |
| --- | --- |
| **UI & Theme** | Kotlin, Jetpack Compose, Material 3, Custom Typography (`Plus Jakarta Sans` & `Inter`) |
| **Playback & Audio** | AndroidX Media3 (`ExoPlayer`, `MediaSessionService`), custom `BassReactiveAudioProcessor` |
| **Networking & Auth** | OkHttp, Kotlinx Serialization, Android `WebView` + `DataStore` Preferences |
| **Media & Colors** | Coil 3, AndroidX Palette KTX |

---

## Building From Source

### Requirements
- **Android Studio** (or Android SDK 36 + JDK 21)
- **Minimum Android Version:** Android 7.0 (`minSdk 24`, `targetSdk 36`)

### Build Debug APK
```sh
./gradlew :app:assembleDebug
```
The compiled APK will be output to `app/build/outputs/apk/debug/`.

---

## Attribution & Disclaimer

- Forked and reimagined from **Metrolist** (`BF667/Metrolist` / [MetrolistGroup/Metrolist](https://github.com/MetrolistGroup/Metrolist)).
- **Legal Disclaimer:** AsukaMusic is an independent open-source project and is not affiliated with, funded, authorized, or endorsed by YouTube, Google LLC, or Apple Inc. All trademarks and media copyrights belong to their respective owners. Use of YouTube Music streams is subject to YouTube's Terms of Service.
