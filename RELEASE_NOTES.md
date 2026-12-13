## Spout v0.0.4 (Pre-release)

Whalechan Daily is now **Spout**, with a new name, icon and a story engine that stops repeating itself.

### New name, new look

- Renamed to **Spout** everywhere: app name, repo, launcher icon, notification icon, notification text and gallery folder (`Pictures/Spout`).
- New adaptive icon: whale with a water spout, plus a monochrome layer for themed icons.
- Your installed app updates in place — the package stays `com.shadow.whalechan`.

### No more repeating scripts

- Every hook, beat and punchline now has a stable id; the last 40 used ids are skipped when a role has fresh options left.
- Each mood (bug / AI / deploy / slow / meta / generic) has 8 hooks, 6 reactions, 8 third beats and 8 punchlines (6 / 4 / 5 / 6 in 中文), instead of the old handful.
- Story matching is whole-word, so "AI" no longer matches "said" and similar titles stop slipping through.
- Seen stories are dated and free up after 30 days instead of being blocked forever.

### Generated poster art

- Panels no longer cover-crop square comic art that had someone else's text baked in. Ten seeded 1080×1920 posters are drawn in the app: gradient water backdrop, bubbles, a hand-built Spout sticker and a clean lower zone for the caption text.
- Five panels step through one half of the ten variants, so no episode repeats a poster and two episodes in a row never share one.
- Episodes saved by older versions still open: their square art is blurred to fill the frame and fitted whole on top.
- Preview and export use the same renderer, so what you see is exactly the JPEG that gets saved or shared.

### Smaller things

- Panel 1 now shows where the episode came from: **Source: Feed** or **Source: Joke bank**.
- New unit test simulates 90 days of episodes and fails the build if scripts or posters start repeating. CI runs it before every release.

### Install

1. Download `Spout-v0.0.4.apk` below (signed).
2. Open it and tap Install/Update; it upgrades the existing app.
3. Open Spout and tap **Generate now** for a fresh episode.

Notes:

- Package: `com.shadow.whalechan` (unchanged so updates install in place)
- Panels land in `Pictures/Spout` (Gallery/Photos)
- Nothing is posted automatically; TikTok is still a manual upload, and "Mark posted" is a local tracker
- Legacy bundled art credit: Whale-chan community fan art ([deepseek-whalechan](https://github.com/Neko3000/deepseek-whalechan), non-commercial). Not affiliated with DeepSeek or TikTok.
