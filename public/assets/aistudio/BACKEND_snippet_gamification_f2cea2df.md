# Gamification step 1: XP, Levels, Daily Streak, level title and glow (2026-12-03)

Migration `supabase/migrations/20261203c_gamification_xp_levels_streak.sql` (applied). Test: `supabase/tests/20261203c_gamification_xp_levels_streak_test.sql` (rolled back, 0 failed).
App side: `docs/gemini-prompts/2026-12-03-gamification-xp-levels-streak.md`.

## How it works
- XP is given ONLY by the server. The phone cannot give itself XP.
- A "day" is a calendar day in India time (Asia/Kolkata): the day changes at midnight IST.
- Level = the highest level whose `min_xp` is at or below the user's XP (so you can change thresholds any time and levels follow).

## What you edit in the Table Editor
`gamification_levels`: `level`, `min_xp` (XP needed), `title`, `glow_color` (`#RRGGBB` or empty = no glow), `reward_coins` (coins given once when the level is reached; 0 for now, so no coins are created).
`gamification_xp_rules`: one row per action.
| action | xp | cap per day | notes |
|---|---|---|---|
| `daily_login` | 10 | 1 | the daily check-in |
| `streak_7` | 50 | 1 | extra on every 7th day in a row |
| `room_join` | 5 | 5 | first join of a room only (rejoining gives nothing), max 5 rooms a day |
| `follow` | 3 | 5 | once per person ever (unfollow + follow again gives nothing), max 5 a day |
Switch a rule off with `is_active`. A new `action` name does nothing until code gives XP for it.

## Who gives XP
- `claim_daily_checkin()` (the app calls it once per app start): streak +1 if yesterday was claimed, else the streak restarts at 1.
- Guarded triggers on `followers` and `room_participants`. They can never break following or joining a room: any error inside them is swallowed.

## Read-only for the app
`get_my_gamification()`, `get_user_levels(uuid[])` (max 100 ids). Players can read only their own rows in `user_gamification` and `xp_events`.

## Not built yet / not tested
- App side. Existing users start at 0 XP (no backfill).
- Not covered by XP yet: hosting a room, time spent in rooms, quizzes and games (needs hooks into those tables). Chat messages cannot give XP because chat is end-to-end encrypted.
- The trigger on `room_participants` could only be tested with fake rooms (the table is empty on production).
