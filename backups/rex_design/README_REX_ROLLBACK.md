# Rex Design Rollback Guide

All original unmodified files prior to adding **Rex Design** (the iOS 26 liquid-glass inspired, rollbackable Home screen design) are saved in this folder (`backups/rex_design/`), outside `app/src/` so they are not compiled by Gradle.

## In-App Instant Rollback (Recommended)
Open **Profile → Settings → Experiments → Main Screen Design** and tap any mode to switch live with zero restart:
- **Rex Design ★** — New iOS 26 liquid-glass Home layout (same app palette, light & dark safe)
- **Open UI Remix** — Previous default layout with Live Pulse Island & spring dock
- **Minimal** — Minimalist glass layout
- **Classic** — Original Classic layout

You can also tap **Restore Backup** in the Experiments tab anytime.

## File-Level Restore Commands
Run from the project root (`/app/applet`):
- `cp backups/rex_design/ui/theme/Theme.kt app/src/main/java/com/example/ui/theme/Theme.kt`
- `cp backups/rex_design/ui/screens/home/tabs/HomeTabContent.kt app/src/main/java/com/example/ui/screens/home/tabs/HomeTabContent.kt`
- `cp backups/rex_design/ui/screens/experiments/ExperimentsHubContent.kt app/src/main/java/com/example/ui/screens/experiments/ExperimentsHubContent.kt`

And optionally delete the new additive file:
- `rm app/src/main/java/com/example/ui/screens/home/tabs/RexHomeDesign.kt`

## Quick Restore All
```bash
cp -r backups/rex_design/ui/* app/src/main/java/com/example/ui/
rm -f app/src/main/java/com/example/ui/screens/home/tabs/RexHomeDesign.kt
```
