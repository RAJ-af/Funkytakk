# Open UI Remix — Design Spec, Glossary & Stress-Test Review

**Reference Repository:** `github.com/21ar/open-ui` (`openui.lol`) — 2,400+ real-world mobile app UI interactions with `DESIGN.md` behavioral breakdowns (**Trigger -> Spatial Anchor -> Transition & Settle -> Accessibility/Edge Checks**).  
**Palette Lock:** FunkyTalk Default Palette (`Neon Luxe` via `LocalFunkyColors.current`) — works seamlessly in Dark, Light (`Neon Mist`), and Classic Mango modes with **zero hardcoded screen colors**.  
**Safety Guarantee:** Fully rollbackable from **Settings -> Experiments** with automatic pre-switch backup snapshots (`ThemeRollbackBackup`).

---

## 1. Plain-Language UI Designer Glossary (Beginner Friendly)

Every term we used while designing this UI, explained simply:

| UI Design Term | Simple Meaning | Why It Matters Here |
|---|---|---|
| **Visual Hierarchy** | Making the most important thing look boldest/biggest so your eye reads it first. | User instantly sees *Live Pulse -> Greeting -> Live Rooms -> Join* instead of everything shouting at once. |
| **Spatial Anchor** | Keeping an object attached to the same spot while it expands or moves so the brain never feels lost. | Our **Live Pulse Island** stays anchored top-center; the **Floating Dock** stays anchored bottom-center. |
| **Spring Physics** | Animations that move like real elastic objects (quick start, soft settle, tiny bounce) instead of robotic straight lines. | Inspired by `21ar/open-ui`: tapping a tab slides the glowing pill smoothly; pressing a button compresses to `0.96x` and springs back. |
| **Thumb Zone** | The bottom area of the phone screen your thumb reaches easily with one hand. | Navigation dock and primary `Join` CTAs sit where your thumb naturally lands. |
| **Progressive Disclosure** | Showing only 1 calm line by default, and revealing extra controls only when you tap. | Our **Live Pulse Island** shows a compact 40dp pill by default; tapping expands live room / song / mic-request controls inline without jumping to another screen. |
| **Affordance** | Visual clues that tell you "this can be tapped or swiped" without writing instructions. | Hairline glowing border, slight pill depth, pulsing dot for live state, and chevron arrows. |
| **Micro-interaction** | Tiny rewarding feedback when you touch something (press shrink, live audio bar pulse, vinyl spin). | Makes the app feel alive, fast, and crafted like Threads or Spotify. |
| **Contrast Ratio (4.5:1+)** | Enough difference between text color and background color so text stays readable outdoors. | Lime (`#BBEF1F`) uses Obsidian (`#0D0303`) ink; Dark Obsidian canvas uses Ice Mist (`#EFF8FF`) ink. |
| **Safe Area / Insets** | Empty buffer so UI never hides behind the camera notch, status bar, or bottom gesture bar. | `statusBarsPadding()` + `displayCutoutPadding()` on top; `navigationBarsPadding()` on bottom dock. |
| **Touch Target (48dp+)** | Minimum clickable finger area so buttons are never frustrating or half-tappable. | Every icon button, dock tab, pill chip, and primary CTA reserves at least `48.dp × 48.dp`. |
| **Reduced Motion Safety** | Respecting users who disable animations or run low-end phones by using gentle snaps instead of dizzying loops. | Animations stay subtle and bounded; continuous pulse/vinyl spin runs **only** when that state is actually visible. |
| **Remix Design** | Borrowing the *best mechanic* from top apps and adapting it to *our app's real features* instead of copying blindly. | Instead of a fake "iPhone Dynamic Island", we remixed its morphing pill into **FunkyTalk's Live Pulse Island** powered by real app state! |

---

## 2. Deep Research & `21ar/open-ui` Remix Matrix

Rather than cloning one app, we studied real interaction patterns documented in `21ar/open-ui` (`guides/apps/*/DESIGN.md`) and remixed them specifically for **FunkyTalk's actual live features**:

| Source Pattern (`21ar/open-ui`) | Trigger | Spatial Anchor | Transition & Settle | How We **Remixed** It for FunkyTalk |
|---|---|---|---|---|
| **Kann Curvy Bottom Tab** (`Shots 0998` / `Snippets 066`) | Tap tab icon | Floating bottom glass capsule (`widthIn(max = 560.dp)`) | Active indicator pill **slides horizontally** with spring physics (overshoot-free damped spring) while icon scales slightly on settle. | **OpenUiFloatingPillDock**: 5–6 tabs with `48.dp+` touch zones, shared sliding Volt Lime→Lime capsule indicator, crisp Canvas icons, subtle crimson unread badges, safe `navigationBarsPadding()`. |
| **Apple Dynamic Island** + **open-ui morphing pill anatomy** | Auto on live event / Tap to expand | Top-center below status bar & camera cutout | Compact pill (`40dp` tall) expands smoothly via `animateContentSize(spring)` + `AnimatedContent` crossfade; never pushes the screen aggressively or fakes data. | **OpenUiMorphingPulseIsland** — driven by **100% real app state**, resolved in strict priority order:<br>1. **Active Room Song** (if playing/paused in current room)<br>2. **Active Voice Room** (connected room + mic live/muted + quick Return)<br>3. **Pending Mic Requests** (host alert: `"N mic requests"`)<br>4. **Active Game / Searching Match** (live game hub lobby/searching state)<br>5. **Idle Live Pulse** (`"X live · Y friends online"` — clean ambient indicator that jumps to Discover/Rooms, hides extra clutter when offline). |
| **Threads Audio Vinyl Slide** (`Shots 1964`) | Song status == `playing` | Left slot inside Live Pulse Island | Mini vinyl disc rotates smoothly **only while `isPlaying == true`**; pauses instantly when paused/stopped. | Used directly inside our **Live Pulse Island** when `GameHubRepository.songState` is active! Zero fake equalizer when nothing is playing. |
| **Threads Like & Count-Up** (`Shots 0609`) | Count changes (online friends / live listeners / mic requests) | Inside numeric badge pills | Vertical digit cross-slide (`AnimatedContent` with subtle slide+fade) when counts update. | Used for live pulse counts so online/listener updates feel crisp instead of flickering abruptly. |
| **Bevel Personality Picker & Fold Depth** | Press/tap cards | Surface card with hairline gradient border | Subtle **tactile press compression** (`0.97f` spring scale) + restrained glass surface depth (`glassSurfaceColor()`). | Applied to **OpenUiRemixSurfaceCard**, **OpenUiTactileButton**, **Leaderboard/Spin quick tiles**, and **LiveVoiceRoomCard** (Open UI mode). |
| **Clubhouse / Mymind Pills** (`Shots 0694`, `Shots 0422`) | Horizontal swipe or tap | Language filter chip strip | Clean pill spacing, `48.dp` min tap height, hairline border when unselected, solid `ctaGradient` when active. | Upgrades Home feel while keeping the **exact same filter logic** and right-side visual balance. |
| **Duolingo Tactile Button Depth** | Press down & release | Primary `Join` / `Create Room` / `Return` buttons | Lower rim shadow compresses slightly on press with spring release; high-contrast `onMango` ink. | **OpenUiTactileButton** using `funkyColors.ctaGradient` + `funkyColors.onMango`. |

---

## 3. Default Colour Palette Token Contract

Every Open UI Remix component reads **only** `LocalFunkyColors.current` (never hardcoded screen hex values):

- **Background Canvas:** `funkyColors.bg` + `minimalAmbientBackground()` orbs (already tuned in `Theme.kt`).
- **Surface / Card:** `funkyColors.glassSurfaceColor(alpha)`
- **Hairline Border:** `funkyColors.accentBorderBrush(0.28f)` for focal/live cards; `funkyColors.line` for quiet cards.
- **Primary CTA Fill:** `funkyColors.ctaGradient` (Volt Lime `#BBEF1F -> #CEF746` on Neon Luxe).
- **Primary CTA Ink:** `funkyColors.onMango` (Obsidian `#0D0303` on Volt Lime — WCAG contrast > 14:1!).
- **Live / Secondary Accent:** `funkyColors.secondaryAccent` (Crimson `#FF0055` on Neon Luxe — badges, LIVE dot, alerts).
- **Text Primary / Secondary:** `funkyColors.ink` (`#EFF8FF` dark / `#0D0303` light) / `funkyColors.mute`.
- **Online / Ready:** `funkyColors.ok` (`#34D399` dark / `#16A34A` light).

**Why this matters:** If the user switches between **Neon Luxe Dark**, **Neon Mist Light**, **Nordic Mint**, or **Classic Warm Mango**, the Open UI Remix layout automatically adapts cleanly without broken text contrast!

---

## 4. Designer Stress-Test Review (Run BEFORE Writing Code)

| # | Stress Scenario | Risk Found in Audit | Fix Built into Open UI Remix |
|---|---|---|---|
| 1 | **Small 360dp / 320dp phones (Header Clipping!)** | In existing `HomeHeader.kt`, up to **5 icons × 48dp = 240dp+** squeeze `"FunkyTalk"` down to ~76dp so buttons risk clipping or looking jammed. | Open UI header caps right-side icon actions smoothly: collapses secondary spacing (`0.dp` extra gap around `48.dp` hit boxes housing crisp `36.dp` visuals), lets title shrink cleanly with `maxLines = 1` + `TextOverflow.Ellipsis`, and hides the subtitle line on ultra-narrow widths (`maxWidth < 340.dp`). **Zero clipped buttons!** |
| 2 | **6-Tab Dock (with Games Hub enabled) on 360dp phones** | 6 tabs × 48dp = 288dp inside padded capsule (`360 - 24 = 336dp`). Plenty of room, **unless** fixed horizontal padding overflows. | `OpenUiFloatingPillDock` uses `Modifier.weight(1f)` per tab inside `Row(fillMaxWidth())`, so all 5 or 6 tabs share width evenly with guaranteed `>= 48.dp` touch target and zero clipping! |
| 3 | **Top Camera Cutout / Notch & Gesture Bar** | A top floating island could collide with the punch-hole camera or status bar clock. | Island sits inside `Scaffold`'s safe content flow (or `statusBarsPadding()` + `displayCutoutPadding()`), **never** overlapping system bars! Dock uses `navigationBarsPadding()` so it floats cleanly above gesture bars & 3-button nav. |
| 4 | **Font Scale 1.3x (Accessibility Large Text)** | Fixed-height pills (`height(40.dp)`) clip text at 1.3x font scale! | Use `heightIn(min = 40.dp)` / `heightIn(min = 48.dp)` (never rigid `height()` on text rows), `maxLines = 1` + `TextOverflow.Ellipsis` on single-line labels, and flexible `weight(1f)` columns. |
| 5 | **Long Usernames / Room Titles / Song Titles** | Unbounded strings push right-side badges (`Join`, `LIVE`, `Return`) off screen! | Every title/subtitle inside Island, Header, Greeting, and Room Card uses `Modifier.weight(1f)` + `maxLines = 1` + `TextOverflow.Ellipsis`. Right-side CTAs/flags are anchored **last** so they never get pushed off-screen. |
| 6 | **Empty / Offline / Loading States** | Fake "12 online" or spinning animations with no real data destroy trust. | Live Pulse Island shows **real** counts only (`roomsList.size`, `onlineFriendsCount`, `activeRoomId`, `songState`, `searchingGame`). When offline, shows a calm `"Offline · browsing cached rooms"` pill (no broken action). |
| 7 | **Double-Tap & Accidental Taps** | Rapid taps on `Join` or dock tabs feel jittery or duplicate requests. | Tactile press-scale uses spring settlement with immediate visual response; navigation switches tabs deterministically; no dead-end buttons. |
| 8 | **Light Mode & Dark Mode Contrast** | Volt Lime text on Ice Mist light background is unreadable! | Always use `funkyColors.inkAccent` (which `Theme.kt` already darkens to `#5D8200` in Light Mode) for accent text, and `funkyColors.onMango` for text inside gradient buttons. |
| 9 | **Rollback Safety & Backup** | User might prefer the previous Minimalist or Classic UI after testing Open UI Remix. | Switching to `OPEN_UI_REMIX` auto-saves the previous state into `AppThemeManager.rollbackBackup` (`ThemeRollbackBackup`). **Experiments tab** displays 3 visual cards (**Open UI Remix**, **Minimalist**, **Classic**) + **Restore Backup** + individual toggles! |
| 10 | **JVM 64KB Method Limit (`VoiceRoomScreen`)** | Adding UI directly to `VoiceRoomScreen(...)` previously caused `MethodTooLargeException`. | **Zero edits to `VoiceRoomScreen.kt`.** All Open UI components live in standalone `OpenUiDesignSystem.kt` and modular Home components. |

---

## 5. Rollout Verification Plan

1. Save backup notes (`docs/UI_BACKUP_NOTES.md`) + this spec (`docs/OPEN_UI_REDESIGN_SPEC.md`) **first**.
2. Extend `Theme.kt` (`MainScreenUiMode.OPEN_UI_REMIX`, per-feature toggles, automatic rollback backup snapshot on mode switch).
3. Update `ExperimentsHubContent.kt` with 3-way visual mode selector + Open UI feature toggles + prominent 1-tap rollback card.
4. Build `OpenUiDesignSystem.kt` with pure Canvas icons (zero `material.icons` imports), spring motion specs, **Live Pulse Island**, **Spring Floating Pill Dock**, **Tactile Button**, and **Surface Card**.
5. Wire strictly opt-in branches in `HomeScreen.kt`, `HomeBottomBar.kt`, `HomeHeader.kt`, `HomeGreetingCard.kt`, `LiveVoiceRoomCard.kt`.
6. Add JVM unit tests (`OpenUiExperimentAndIslandTest.kt`) covering UI mode flags, island priority resolver, and rollback snapshot contract.
7. Run Gradle unit tests + verify zero regressions on prior 29 tests.
