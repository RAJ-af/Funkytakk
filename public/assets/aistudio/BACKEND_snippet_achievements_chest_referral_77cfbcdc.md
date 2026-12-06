# Gamification step 2: Achievements, Mystery Chest, Referral (2026-12-03)

Migration `supabase/migrations/20261203d_achievements_chest_referral.sql` (applied). Test: `supabase/tests/20261203d_achievements_chest_referral_test.sql` (rolled back).
App side: `docs/gemini-prompts/2026-12-03-achievements-chest-referral.md`.

## 1) Achievements (badges)
Uses the existing `badge_catalog` and `user_badges`. New table `achievement_rules`: one row = one badge that unlocks by itself.
`badge_code` (= `badge_catalog.code`), `metric` (`followers`, `following`, `rooms_joined`, `rooms_hosted`, `minutes_in_rooms`, `best_streak`, `level`, `xp`), `threshold`, `is_active`.
Seeded 10 badges: First Room, Room Regular (20 rooms), Chatterbox (100 minutes), First Host, Rising Voice (10 followers), Crowd Magnet (50), Social Butterfly (follow 10), Week Warrior (7-day streak), Unstoppable (30), Star Level (level 10).
To add one: add a row in `badge_catalog` (name, description, optional `icon_url`), then a row in `achievement_rules`. Your old hand-given badges (early_adopter, popular, generous, founder) are untouched.
The app calls `check_achievements()` after the check-in and after room joins; a badge is never given twice.

## 3) Mystery Chest
- `chest_sources`: which events give a chest and how many (`level_up`, `streak_7`, `referral`, `referral_welcome`; switch off with `is_active`).
- `chest_loot`: what a chest can hold (`label`, `reward_type` xp or coins, `reward_value`, `weight`, `icon`). Seeded XP prizes (+20, +50, +100). **Coin prizes are seeded with weight 0 = never given**: set a weight above 0 only when you want chests to create coins (there is no coin ledger yet).
- Chests are given automatically by a guarded trigger on `user_gamification` (level up, every 7th streak day), never more than 50 unopened per user. The prize is chosen on the server; a chest is used up only when a prize was really given.

## 4) Referral
- `referral_settings` (one row): `is_enabled`, `max_account_age_days` (a new user can enter a code only in the first 7 days), `max_rewards_per_referrer` (20).
- Each user gets an 8-character code by `get_my_referral()`. `redeem_referral(code)`: once per person ever, not your own code, refused when both accounts share a device (`user_devices.device_id`), refused after the referrer limit. Reward: one chest for the referrer, one welcome chest for the new user (sources `referral`, `referral_welcome`; change the number in `chest_sources`).
- Since chest XP is the only default prize, fake-account farming gains XP only. Keep coin prizes at weight 0 until you add a stronger check (for example reward only after the new user checks in on 2 different days).

## Not tested
The app side, a real phone, and the room-based badges with real room data (`room_participants` is empty on production; the rolled-back test covered streak/level/chest/referral and the badge unlock flow).
Test note: one expectation in the first run was wrong (the oldest profile already owns a real badge), corrected in the file; every other check passed.
