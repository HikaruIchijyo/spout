# Whalechan Daily

A small Android app that auto-makes a daily **Whale-chan** story episode for TikTok (hook + 3–5 beats + punchline + 9:16 panel cards + ready caption/hashtags).

Built with **Kotlin + Jetpack Compose (Material 3)** using the Stream dark/glass UI system (`DESIGN.md`).

## What it does

- **Auto daily episode**: a WorkManager job runs each morning to
  1. find a story from public sources (Hacker News front page, r/ProgrammersHumor, AI/LLM news RSS),
  2. score & pick a relatable/light one (skips repeats),
  3. write a Whale-chan bit (hook / beats / punchline / caption) in her voice,
  4. assemble 5 ready-to-post 9:16 panels (hook / beats / punchline) from bundled Whale-chan art,
  5. save it and post a notification.
- **Today**: swipe the panels, open the full-screen carousel, **Save panels** to Photos or **Share panels** as images, copy the caption, mark posted/saved.
- **Panels are real images**: each one is drawn at 1080×1920 and written to `Pictures/WhalechanDaily` (or shared as JPEGs), so what you preview is exactly what gets posted.
- **Generation progress**: the app shows the current stage, a percentage, elapsed time and an estimated time left while it builds an episode.
- **Archive**: past episodes with posted/favorite.
- **Settings**: delivery time, sources on/off, language (EN/中文), script-only mode, accent.

MVP note: story writing is rule-based and fully offline-capable (no LLM/image API key). Feeds are fetched from public RSS when available, with a built-in fallback bank.

## Build

Requires JDK 17 and Android SDK (or just use CI).

```bash
gradle :app:assembleRelease
```

Release builds are minified/shrunk with R8 (`minifyEnabled` + `shrinkResources`).

## CI & release

GitHub Actions (`.github/workflows/android.yml`) builds the release APK on push/tag and uploads it as an artifact. Pushing a `v*` tag publishes a **prerelease** with the APK attached.

## Design

UI follows [`DESIGN.md`](./DESIGN.md) (Stream system): dark-first `#0B0C0F`, warm off-white, glass cards, one accent, Bricolage Grotesque + Figtree, pill controls, icon-only floating dock, glow backdrop.

## Credits & license

- **Code**: MIT (see `LICENSE`).
- **Character/art**: Whale-chan / DeepSeek Whale-chan is a community fan creation (not officially affiliated with DeepSeek). Bundled art is from the [Neko3000/deepseek-whalechan](https://github.com/Neko3000/deepseek-whalechan) project (community fan art, **non-commercial**; see that repo's license/attribution). Please keep attribution and do not use the art commercially.

Package: `com.shadow.whalechan` · version `0.0.3` (pre-release).
