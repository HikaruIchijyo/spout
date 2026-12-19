# BlockShorts (dev)

A small Android app that turns a story idea into a ready-to-post short: **hook + 3 beats + punchline** rendered as a **real animated 9:16 MP4 video** with a caption/hashtags.

> This is the `dev` branch experiment (kept separate so `main` / Whale-chan stays untouched).

## What it does

- **Idea or daily auto prompt**: type your own story idea, or leave it empty to use a built-in daily prompt (no API key, no network needed to generate).
- **Generates a 5-beat script**: hook / 3 beats / punchline + caption.
- **Renders an animated MP4 on-device**: 540×960, 24 fps, ~15 s, encoded with the phone's hardware H.264 encoder. No download, no AI video key, no server.
- **Save or share the video**: save to Photos (`Movies/BlockShorts`) or share the `video/mp4` file to TikTok, Reels or Shorts; copy the caption separately.
- **Full-screen player**: tap the preview to play and loop the short, with beat markers and save/share controls.
- **Daily schedule**: WorkManager can generate a daily episode, render its video while the phone is idle and notify.
- **Archive / settings**: keep past episodes, mark posted/favorite, set delivery time/accent.

Nothing is posted automatically. The video is made from original blocky shapes — no Roblox assets, characters or branding.

## Notes

- Frames are drawn cheaply with Canvas 2D and encoded with `MediaCodec`/`MediaMuxer`, so generation works offline and does not heat the phone with 3D rendering.
- No external AI key required (template/script generator + built-in prompts).
- Dev package: `com.shadow.blockshorts` (separate install from the old `com.shadow.whalechan` Spout build).

## Build

Requires JDK 17 and Android SDK (CI builds on push/tag).

```bash
gradle :app:testDebugUnitTest
gradle :app:assembleRelease
```

## CI

GitHub Actions (`.github/workflows/android.yml`) runs tests and builds a signed, R8-minified release APK on pushes/tags. `v*` tags publish a prerelease APK artifact.
