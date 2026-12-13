# Spout

A small Android app that auto-makes a daily **dev-humor** episode for TikTok (hook + 3 beats + punchline + 9:16 panel cards + ready caption/hashtags). Spout is the whale mascot: a sticker drawn in the app, spouting water, not borrowed art.

Built with **Kotlin + Jetpack Compose (Material 3)** using the Stream dark/glass UI system (`DESIGN.md`).

## What it does

- **Auto daily episode**: a WorkManager job runs each morning to
  1. find a story from public sources (Hacker News front page, r/ProgrammersHumor, AI/LLM news RSS),
  2. score & pick a relatable/light one (skips repeats for 30 days),
  3. write a Spout bit (hook / beats / punchline / caption),
  4. assemble 5 ready-to-post 9:16 panels (hook / beats / punchline) with generated poster art,
  5. save it and post a notification.
- **Today**: swipe the panels, open the full-screen carousel, **Save panels** to Photos or **Share panels** as images, copy the caption, mark posted/saved.
- **Panels are real images**: each one is drawn at 1080×1920 and written to `Pictures/Spout` (or shared as JPEGs), so what you preview is exactly what gets posted. Preview and export share one render pipeline, so the bitmap on screen is byte-for-byte what gets saved.
- **Generation progress**: the app shows the current stage, a percentage, elapsed time and an estimated time left while it builds an episode.
- **Archive**: past episodes with posted/favorite.
- **Settings**: delivery time, sources on/off, language (EN/中文), script-only mode, accent.

Nothing is posted automatically: TikTok stays a manual upload, and "Mark posted" is only a local tracker.

## Variety

The 0.0.3 build reused lines and pictures; this one is built to avoid that:

- **Scripts have ids.** Every hook, beat and punchline carries a stable id, and the last 40 used ids are skipped when a role has anything fresh left. Each mood (bug / AI / deploy / slow / meta / generic) owns 8 hooks, 6 reactions, 8 third beats and 8 punchlines in English, 6 / 4 / 5 / 6 in 中文.
- **Stories expire.** Seen titles are dated and free up after 30 days instead of being blocked forever, and matching is whole-word, so "AI" no longer matches "said".
- **Posters are generated.** Ten seeded 1080×1920 backdrops are drawn at render time with a hand-built Spout sticker and a clear lower zone for text. Five panels step through one parity class of the ten, so panels never repeat inside an episode and two episodes in a row never share a poster.
- **Legacy art still renders.** Episodes saved by older versions stored square `.webp` keys; those are blurred to fill the frame and fitted whole on top instead of being cropped.

## Build

Requires JDK 17 and Android SDK (or just use CI).

```bash
gradle :app:testDebugUnitTest
gradle :app:assembleRelease
```

Release builds are minified/shrunk with R8 (`minifyEnabled` + `shrinkResources`). `StoryEngineTest` simulates 90 days of episodes and fails if scripts or posters start repeating.

## CI & release

GitHub Actions (`.github/workflows/android.yml`) runs the unit tests, builds the release APK on push/tag and uploads it as an artifact. Pushing a `v*` tag publishes a **prerelease** with the APK attached. It runs once per release: tags, manual dispatch, and pull requests.

## Design

UI follows [`DESIGN.md`](./DESIGN.md) (Stream system): dark-first `#0B0C0F`, warm off-white, glass cards, one accent, Bricolage Grotesque + Figtree, pill controls, icon-only floating dock, glow backdrop.

## Credits & license

- **Code**: MIT (see `LICENSE`).
- **Art**: posters and the Spout sticker are generated in the app, so there is no bundled third-party artwork in new episodes. Legacy bundled images came from the [Neko3000/deepseek-whalechan](https://github.com/Neko3000/deepseek-whalechan) project (community fan art, **non-commercial**); that credit stays for old episodes.

Package: `com.shadow.whalechan` (kept so updates install in place) · version `0.0.4` (pre-release).
