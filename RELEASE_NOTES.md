## Whalechan Daily v0.0.3 (Pre-release)

This release makes the episode actually **postable on TikTok as a photo carousel** — panels are now real 9:16 images you can save or share, with a full-screen preview and a generation progress bar.

### New in 0.0.3
- **Save panels to Photos** — every panel is rendered as a 1080×1920 image and written to `Pictures/WhalechanDaily` in the Gallery (MediaStore, no permission needed on Android 10+).
- **Share panels as images** — the share sheet now receives the 5 panels as images (`ACTION_SEND_MULTIPLE`, in order) plus the caption, so TikTok/other apps get pictures, not just text.
- **Copy caption** stays its own button, so the flow is: Save/Share panels → Create › Photos in TikTok → paste caption.
- **Full-screen carousel** — tap a panel (or "Full screen") for an immersive, swipeable 9:16 viewer with Save / Share / Copy caption / Mark posted; tap to show/hide controls, system bars hidden.
- **WYSIWYG panels** — the carousel shows the exact bitmap that gets saved/shared (same layout, fonts, text wrapping).
- **Generation progress** — generating now shows the current stage ("Reading sources…", "Writing the Whale-chan bit…", …), a percentage, elapsed seconds and an estimated time left.
- **Faster, more reliable generation** — all RSS sources are fetched in parallel, so one dead feed can't stall the run; timeouts reduced to 6s.
- **More panel variety** — 5 unique images per episode (hero rotates too), matched to the story type.

### Still included
- **Today:** hook, swipeable panels, beats, punchline, source link, caption/hashtags.
- **Archive:** past episodes with posted/saved status.
- **Settings:** delivery time, source toggles, language (EN/中文), script-only mode, accent.
- **Daily auto job:** morning episode + notification.
- **Build:** signed release APK, R8 minified + resources shrunk.
- **CI:** one workflow run per tag (tags/manual/PR only).

### Install
1. Download `Whalechan-Daily-v0.0.3.apk` below (signed).
2. Update over the existing app (same package, higher version code).
3. On **Today**, tap **Generate new episode**, watch the progress bar.
4. Tap a panel → **Full screen** carousel → **Save panels** or **Share panels**.
5. In TikTok: **Create › Photos**, pick the 5 images in order, paste the caption from **Copy caption**, post.
6. Tap **Mark posted** in the app (a local tracker — it never uploads for you).

### Notes
- Package: `com.shadow.whalechan`
- Min Android: 8.0 (API 26)
- Files land in `Pictures/WhalechanDaily` (Gallery/Photos).
- Art/character credit: Whale-chan community fan art ([deepseek-whalechan](https://github.com/Neko3000/deepseek-whalechan), non-commercial). Not affiliated with DeepSeek or TikTok.
