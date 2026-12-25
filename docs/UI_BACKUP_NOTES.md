# UI Backup Notes (Pre-Open UI Remix Snapshot)

**Backup Date:** 2026-12-25  
**Purpose:** Preserve the exact pre-redesign UI modes (`MODERN_MINIMAL` and `CLASSIC`) and default colour palette so the owner can roll back anytime with 1 tap inside the app or revert cleanly in code.

---

## 1. Existing UI Modes Preserved Untouched

Neither existing UI mode is deleted or overwritten. Both remain 100% intact behind `MainScreenUiMode` in `app/src/main/java/com/example/ui/theme/Theme.kt`:

| Mode | Enum Value | Description |
|---|---|---|
| **Minimalist (Previous Default)** | `MainScreenUiMode.MODERN_MINIMAL` | Frosted glass cards, flat capsule `HomeBottomBar` dock, editorial `HomeGreetingCard`, compact `LiveVoiceRoomCard` (`164.dp`), minimalist Discover/Chats/Profile headers. |
| **Classic (Original Old UI)** | `MainScreenUiMode.CLASSIC` | Full-width bottom bar with divider, warm Cream `#FFF8E7` + Mango `#FFB627` (or Cocoa Dark `#16120D` + Mango `#FFB627`), shadowed `HomeGreetingCard`, taller `LiveVoiceRoomCard` (`214.dp`). |
| **Open UI Remix (New)** | `MainScreenUiMode.OPEN_UI_REMIX` | New rollbackable UI built from `21ar/open-ui` interaction principles using the exact same default colour palette tokens. |

---

## 2. Default Colour Palette Backup (`Neon Luxe`)

All values live in `app/src/main/java/com/example/ui/theme/Theme.kt`:

- **Canvas (Dark):** `NeonLuxeObsidian = #0D0303`
- **Primary Accent:** `NeonLuxeVoltLime = #BBEF1F`
- **Secondary Accent:** `NeonLuxeCrimson = #FF0055`
- **Text / Ice Mist:** `NeonLuxeIceMist = #EFF8FF`
- **Light Surface (Ice Mist mode):** `bg = #EFF8FF`, `surface = #FFFFFF`, `ink = #0D0303`
- **Classic Light Fallback:** `bg = #FFF8E7`, `surface = #FFFFFF`, `soft = #FFEFC2`, `mango = #FFB627`, `ink = #2B2118`
- **Classic Dark Fallback:** `bg = #16120D`, `surface = #231D15`, `soft = #3A2D12`, `mango = #FFB627`, `ink = #FFF3DC`

---

## 3. Files Touched & Safety Boundary

New files added (safe to remove/ignore when rolled back):
- `docs/UI_BACKUP_NOTES.md` (this backup record)
- `docs/OPEN_UI_REDESIGN_SPEC.md` (full designer research, glossary, remix matrix, and stress-test)
- `app/src/main/java/com/example/ui/components/OpenUiDesignSystem.kt` (spring motion tokens, `OpenUiMorphingPulseIsland`, `OpenUiFloatingPillDock`, `OpenUiTactileButton`, `OpenUiRemixSurfaceCard`, pure Canvas icons)
- `app/src/test/java/com/example/OpenUiExperimentAndIslandTest.kt` (unit tests for mode routing, island priority, rollback snapshot)

Existing files with strictly opt-in branches (`uiExperiments.useOpenUi*`):
- `app/src/main/java/com/example/ui/theme/Theme.kt` (adds `OPEN_UI_REMIX` enum + 4 toggles + auto-snapshot rollback before mode switch)
- `app/src/main/java/com/example/ui/screens/experiments/ExperimentsHubContent.kt` (adds 3rd preview card + Open UI toggles + 1-tap rollback buttons)
- `app/src/main/java/com/example/ui/screens/HomeScreen.kt` (mounts `OpenUiMorphingPulseIsland` above tabs when `useLivingIsland` is true)
- `app/src/main/java/com/example/ui/screens/home/components/HomeBottomBar.kt` (routes to `OpenUiFloatingPillDock` when `useRemixedDock` is true)
- `app/src/main/java/com/example/ui/screens/home/components/HomeHeader.kt` (adds compact responsive Open UI header branch that never clips on 360dp phones)
- `app/src/main/java/com/example/ui/screens/home/components/HomeGreetingCard.kt` (adds Open UI remix editorial greeting + tactile quick-action pills)
- `app/src/main/java/com/example/ui/screens/home/components/LiveVoiceRoomCard.kt` (adds Open UI remix layered voice room card with tactile press-scale & audio-bar pulse)

**Untouched critical files:**
- `VoiceRoomScreen.kt` (preserved untouched to avoid JVM 64KB method bytecode limit)
- `app/build.gradle.kts` (`signingConfigs` / `debug.keystore` untouched)
- `RoomSongsUi.kt`, `GameHubRepository.kt`, `RoomSongPlayerController.kt` (untouched)

---

## 4. How to Roll Back (In-App — 1 Tap, No Restart)

1. Open **Profile** tab -> **Settings** -> **Experiments** (Labs).
2. Under **Main Screen Design**, tap:
   - **Minimalist** (previous default UI), or
   - **Classic (Old)** (original warm Cream/Mango or Neon Old UI).
3. Or under **Rollback & Backup**, tap:
   - **Restore Backup** — restores the exact theme + dark/light + UI mode saved right before switching into Open UI Remix.
   - **Rollback Classic** — resets immediately to Classic Cream + Old UI.
4. Or toggle individual pieces under **Open UI Remix Controls**:
   - **Live Pulse Island** (on/off)
   - **Spring Floating Dock** (on/off)
   - **Remixed Home Cards** (on/off)
   - **Tactile Header & Filters** (on/off)

## 5. How to Roll Back (In Code / Git)

Because `MODERN_MINIMAL` and `CLASSIC` branches remain completely intact:
- Set `UiExperimentConfig.uiMode` default in `Theme.kt` back to `MainScreenUiMode.MODERN_MINIMAL` (or `CLASSIC`), or
- `git checkout --` the edited files listed in Section 3.
