# BlockShorts (dev)

A small Android app that turns a story idea into a ready-to-post short: **hook + 3 beats + punchline** rendered as **5 original blocky 9:16 frames** with a caption/hashtags.

> This is the `dev` branch experiment (kept separate so `main` / Whale-chan stays untouched).

## What it does

- **Idea or daily auto prompt**: type your own story idea, or leave it empty to use a built-in daily prompt (no API key).
- **Generates a 5-beat script**: hook / 3 beats / punchline + caption.
- **Renders original blocky frames**: 1080×1920 PNG/JPEG panels you can save to Photos (`Pictures/BlockShorts`) or share.
- **Daily schedule**: WorkManager can generate a daily episode and notify.
- **Archive / settings**: keep past episodes, mark posted/favorite, set delivery time/accent.

Nothing is posted automatically. This branch currently makes **frames + caption** (not a voiced MP4 video).

## Notes

- No Roblox assets/IP are used; frames are rendered from original simple block shapes.
- No external AI key required (template/script generator + built-in prompts).
- Dev package: `com.shadow.blockshorts` (separate install from the old `com.shadow.whalechan` Spout build).

## Build

Requires JDK 17 and Android SDK (CI builds on push/tag).

```bash
gradle :app:testDebugUnitTest
gradle :app:assembleRelease
```

## CI

GitHub Actions (`.github/workflows/android.yml`) runs tests and builds a signed release APK on pushes/tags. `v*` tags publish a prerelease APK artifact.
