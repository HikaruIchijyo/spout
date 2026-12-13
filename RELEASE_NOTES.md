## Whalechan Daily v0.0.2 (Pre-release)

Fix release for **Whalechan Daily** (package `com.shadow.whalechan`) — a daily Whale-chan story episode app for TikTok.

### What's fixed
- **Generate now works reliably:** generates a fresh episode for today with visible loading/success/error feedback (no silent double-trigger).
- **New stories actually change:** story picker uses live sources (Hacker News, r/ProgrammersHumor, AI/LLM RSS) with seen-history so episodes don't repeat the same headline; fallback bank is larger and rotated.
- **Varied scripts & panels:** hooks/beats/punchlines now vary by story type, and panel art is picked/rotated per episode (not the same 4 images every time).
- **Copy / Share / Save / Posted feedback:** every action shows a confirmation message so it's clear it worked.
- **"Posted" clarified:** "Mark posted on TikTok" is a local tracker inside the app (it does not auto-post to TikTok).
- **Clearer flow:** first-run instructions, source story + "Open source link", regenerate button, and script-only mode that hides panel images.
- **CI runs once:** workflow triggers on version tags/manual/PR (no duplicate main+tag runs). Release artifact is named `Whalechan-Daily-v<version>.apk`.

### What's included
- **Today:** hook + swipeable 9:16 panel cards + beats + punchline + caption/hashtags, copy/share, save, mark posted.
- **Archive:** saved episodes with posted/saved status.
- **Settings:** delivery time, source toggles, language (EN/中文), script-only mode, accent theme.
- **Daily auto job:** schedules a morning episode and posts a notification (when permission is granted).
- **UI:** Stream dark/glass theme (DESIGN.md), Bricolage Grotesque + Figtree, adaptive icon.
- **Build:** signed release APK, R8 minified + resources shrunk.

### Install
1. Download `Whalechan-Daily-v0.0.2.apk` below.
2. Open it on your Android phone and allow install if prompted.
3. Grant notification permission so the daily episode alert can appear.
4. Tap **Generate today's episode**, then copy/share the caption and post to TikTok yourself.

### Notes
- Package: `com.shadow.whalechan`
- Min Android: 8.0 (API 26)
- Art/character credit: Whale-chan community fan art ([deepseek-whalechan](https://github.com/Neko3000/deepseek-whalechan), non-commercial). Not affiliated with DeepSeek.
