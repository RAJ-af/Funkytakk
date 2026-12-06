# Daily Missions + Language Pass (2026-12-04)

Migration `supabase/migrations/20261204_daily_missions_and_language_pass.sql` (applied; rolled-back test: 0 failed).
App side: `docs/gemini-prompts/2026-12-04-daily-missions-and-language-pass.md`.

## How it fits together
Complete a daily mission -> normal XP (levels) + **Pass XP** -> pass tiers unlock -> claim the reward. Pass XP comes ONLY from missions.
A day = India time (midnight IST). Each user gets 3 missions a day: the check-in mission + 2 random active ones. Progress is computed live from what the server saw (check-in, rooms joined, people followed), so the phone cannot fake it.

## What you edit (Table Editor)
**`mission_templates`**: `code`, `title` (`{language}` becomes the season language), `metric` (`checkin`, `room_join`, `room_join_season_lang` = joined a room in the season's language, `follow`), `target`, `xp`, `pass_xp`, `is_active`. Seeded: Open the app (20 pass XP), Join a room (30), Join 3 rooms (40), Join a {language} room (50), Follow 2 people (30). The language mission is skipped when no season is running.

**`pass_seasons`**: one row per season: `title`, `language` (must match `voice_rooms.language`, capitals do not matter), `starts_at`, `ends_at`, `tier_xp` (pass XP per tier, 120), `max_tier` (20), `claim_grace_days` (rewards claimable 3 days after the end), `is_active`. **Two active seasons can never overlap** (the database refuses it). To start the next season: add a new row with the next language and new dates, then its tiers.
**`pass_tiers`**: per season and tier: `reward_type` (`chest` = how many chests, max 5; `xp`; `coins`; `badge` with `badge_code` from `badge_catalog`), `reward_value`, `reward_label` (text shown in the app).
Seeded: "Hindi Season 1" (28 days from 2026-12-04), 20 tiers: XP on odd tiers, chests on even tiers and 5/10/15, the season badge `hindi_season_1` on tier 20. No coins anywhere (no coin ledger yet).

To change a season's rewards, edit `pass_tiers`; progress and claimed tiers of players are kept in `user_pass_progress` and `user_pass_claims`.

## Pacing
A full day of missions is about 100 to 130 pass XP, so 20 tiers x 120 pass XP is reachable in about 20 to 24 active days of a 28-day season. Change `tier_xp` or the missions' `pass_xp` if you want it faster or slower.

## Safety
- Missions and tiers are claimed once only; everything runs under a per-user lock.
- XP after a season ends is not added; claims stay possible during the grace days only.
- The room/follow activity is recorded by guarded triggers that can never break joining a room or following. Old activity rows are deleted by a daily cron (14 days; missions 30 days).

## Not built / not tested
- The app side. Seasons do not roll over by themselves: you create the next season's rows.
- No mission yet for time spent in rooms or for quizzes and games (needs reliable server-side events).
- Triggers on `room_participants` were tested with fake rooms (the table is empty in production).
