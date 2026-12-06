# Gemini prompt: Daily Missions and Language Pass (app side)

Paste this whole file into Gemini (Google AI Studio). Do ONE part at a time and stop after each part so I can build and test.
The server is finished. The app only shows what the server says. XP, pass XP and rewards are NEVER decided or given by the app.

## Server calls (Supabase RPC, signed in)

**Missions**
- `get_daily_missions()` returns `{ "ok": true, "day": "2026-12-04", "season": { "id": 1, "title": "Hindi Season 1", "language": "Hindi" } | null, "missions": [{ "code": "join_room", "title": "Join a Hindi room", "target": 1, "progress": 0, "done": false, "claimed": false, "xp": 10, "pass_xp": 30 }] }`. Always 3 missions per day; they change at midnight India time. Titles are final text (the language name is already inside).
- `claim_mission(p_code)` returns `{ "ok": true, "xp": 10, "pass_xp": 30, "leveled_up": false }` or `{ "ok": false, "error": "not_completed" | "already_claimed" | "mission_not_found" }`.

**Language Pass**
- `get_language_pass()` returns `{ "ok": true, "active": false }` when no season is running, otherwise:
  `{ "ok": true, "active": true, "live": true, "season": { "id", "code", "title", "language", "starts_at", "ends_at", "seconds_left" }, "pass_xp": 250, "tier": 2, "tier_xp": 120, "max_tier": 20, "xp_into_tier": 10, "tiers": [{ "tier": 1, "reward_type": "xp" | "chest" | "coins" | "badge", "reward_value": 25, "reward_label": "+25 XP", "status": "claimed" | "claimable" | "locked" }] }`.
  `live: false` means the season has ended but rewards can still be claimed for a few days (no more pass XP can be earned).
- `claim_pass_tier(p_tier)` returns `{ "ok": true, "tier": 1, "reward": { "type", "value", "label" }, "leveled_up": false }` or `{ "ok": false, "error": "tier_not_reached" | "already_claimed" | "tier_not_found" | "no_season" }`.

## PART 0: audit (no code changes)
Tell me where "today's missions" and a "Language Pass" entry fit best (home screen card? profile? a new tab?), and which screens already show XP/level and the chest icon. Stop and show the report.

## PART A: Daily missions
1. A "Today's missions" card (home screen, per the audit): 3 rows, each with the title, a progress bar `progress / target`, `+<xp> XP` and `+<pass_xp> Pass XP` chips, and a button. The button is disabled and grey while `done == false`, a green "Claim" when `done && !claimed`, and a check mark "Claimed" when `claimed`.
2. Tap Claim: call `claim_mission(code)`; on success show `+<xp> XP · +<pass_xp> Pass XP` and refresh the card, the XP bar and the pass bar. If `leveled_up` show the level-up celebration already in the app. Disable the button while the call runs (no double taps). Errors: `not_completed` (refresh the card), anything else ("Something went wrong. Please try again.").
3. Refresh the missions when the home screen opens, after joining/leaving a voice room, after following someone, and after the daily check-in. A small countdown "New missions at midnight" is optional.

## PART B: Language Pass screen
1. Entry card: `<season.title>` with a progress ring/bar `xp_into_tier / tier_xp`, `Tier <tier> / <max_tier>`, and the time left from `seconds_left` ("12d 4h left"). Hide the whole feature when `active == false`.
2. Pass screen: a vertical (or horizontal) track of all `tiers`. Each tier shows its number, `reward_label` and an icon by `reward_type` (`xp` = star, `chest` = chest, `coins` = coin, `badge` = badge). Status styles: `locked` = grey with a lock, `claimable` = glowing with a "Claim" button, `claimed` = check mark. Scroll to the first claimable tier on open. Top of the screen: the season language in large text, e.g. "Hindi Season".
3. Claim: `claim_pass_tier(tier)`, then show the reward card (`reward.label`), refresh the pass, the chest count (if `chest`), the wallet (if `coins`) and the badge list (if `badge`). If `leveled_up` show the level-up celebration. Disable the button while the call runs.
4. If `live == false`, show a banner "Season ended. You can still claim your rewards for a few days." and no "earn Pass XP" hints.
5. Explain in one line under the title how it works: "Complete daily missions to earn Pass XP and unlock rewards."
6. When a new season starts the server just returns the new season (new language, new tiers). Nothing in the app is hard coded to Hindi.

## Rules
- English texts only. Keep the current look and colours.
- The app never gives rewards locally. Do not touch login, E2EE or the vault.
- Compile (`assembleDebug`) after each part and tell me what is not tested on a real phone.
