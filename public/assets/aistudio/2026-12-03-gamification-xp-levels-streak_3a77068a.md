# Gemini prompt: XP, Levels, Daily Streak and avatar glow (app side)

Paste this whole file into Gemini (Google AI Studio). Do ONE part at a time and stop after each part so I can build and test.
The server is finished. The app only shows what the server says. XP is NEVER calculated or given by the app.

## Server calls (Supabase RPC, signed in)

1. `claim_daily_checkin()` returns (always `ok: true`):
   `{ "ok": true, "claimed": true, "xp_gained": 10, "streak_bonus": false, "leveled_up": false, "coins_reward": 0, "xp": 10, "level": 1, "title": "Newbie", "glow_color": null, "next_level": {"level": 2, "title": "Explorer", "min_xp": 50}, "xp_into_level": 10, "xp_for_next": 50, "streak_days": 1, "best_streak": 1, "claimed_today": true }`
   `claimed: false` means today was already counted (safe to call many times). `next_level` and `xp_for_next` are `null` at the top level.
2. `get_my_gamification()` returns the same status fields (without `claimed`, `xp_gained`, ...), for the profile screen.
3. `get_user_levels(p_user_ids uuid[])` (max 100 ids per call) returns an object keyed by user id: `{ "<uuid>": { "level": 5, "title": "Rising Star", "glow_color": "#8BC34A" }, ... }`. `glow_color` is `null` for low levels (no glow). People without XP come back as level 1.

## PART 0: audit (no code changes)
Tell me where the app opens after login (the first screen where a once-per-day call fits), which screens show avatars (home room cards, inside a room, profile, leaderboard, chat list), and whether there is a shared Avatar composable/widget I can wrap. Stop and show the report.

## PART A: daily check-in and level card
1. After login, once per app start (not on every screen), call `claim_daily_checkin()` in the background. Never block the screen on it; if it fails, ignore it silently.
2. If `claimed == true`: show a small non-blocking popup/toast for 3 seconds: `Day <streak_days> streak 🔥  +<xp_gained> XP`. If `streak_bonus == true` add the line `7-day bonus!`.
3. If `leveled_up == true`: show a level-up celebration (a simple confetti animation and the card `Level <level> · <title>`). If `coins_reward > 0` add `+<coins_reward> coins` and refresh the wallet balance.
4. Profile screen (own profile): a "Level" card with `Lv <level> · <title>`, a progress bar `xp_into_level / xp_for_next` with the text `<xp> XP` (when `next_level` is null show a full bar and `Max level`), and `🔥 <streak_days> day streak (best <best_streak>)`. Data: `get_my_gamification()`, refreshed when the profile opens and after a check-in.

## PART B: avatar glow and level badge everywhere
1. Create ONE reusable `LevelAvatar` wrapper around the existing avatar. Input: the user id (and the existing avatar). It looks up the level info and draws:
   - a soft glow ring in `glow_color` around the avatar (nothing when `glow_color` is null),
   - a tiny round badge with the level number at the bottom-right corner (only from level 2 upward).
2. A `LevelRepository` collects the user ids that are visible on screen, asks `get_user_levels` in batches of up to 100 ids, and caches the answers in memory for 10 minutes. No call per avatar, no call for ids already cached.
3. Use it in: room participant lists and room cards, profile pages, the leaderboard rows and podium, and the chat list. Show the `title` text only on profile pages and under the name inside a room (small grey text).
4. If the call fails, show the plain avatar (no glow, no badge). Never block or delay screens waiting for levels.

## Rules
- English texts only. Keep the existing look and colours; the glow colour always comes from the server.
- The app never adds XP or levels locally. The streak number is whatever the server returns.
- Do not touch login, E2EE or the vault. Compile (`assembleDebug`) after each part and tell me what is not tested on a real phone.
