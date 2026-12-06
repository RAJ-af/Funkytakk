# Gemini prompt: Achievements (badges), Mystery Chest, Referral (app side)

Paste this whole file into Gemini (Google AI Studio). Do ONE part at a time and stop after each part so I can build and test.
The server is finished. The app only shows what the server says. Rewards are NEVER decided or given by the app.

## Server calls (Supabase RPC, signed in)

**Badges**
- `check_achievements()` returns `{ "ok": true, "new_badges": [{ "code", "name", "description", "icon_url" }] }` = only the badges unlocked right now (usually empty).
- `get_my_badges()` returns `{ "ok": true, "badges": [{ "code", "name", "description", "icon_url", "earned": true, "awarded_at": "...", "progress": { "value": 3, "threshold": 10 } | null }] }`. Earned badges come first. `icon_url` can be null (use a default badge icon).

**Chests**
- `get_my_chests()` returns `{ "ok": true, "unopened": 2, "chests": [{ "id": 7, "source": "level_up", "created_at": "..." }] }`. `source` is `level_up`, `streak_7`, `referral` or `referral_welcome`.
- `open_chest(p_chest_id)` returns `{ "ok": true, "reward": { "label": "+50 XP", "type": "xp", "value": 50, "icon": "sparkle" }, "leveled_up": false, "unopened_left": 1 }` or `{ "ok": false, "error": "chest_not_found" | "chest_empty_loot" }`. The prize is decided by the server.

**Referral**
- `get_my_referral()` returns `{ "ok": true, "enabled": true, "code": "KUBCGP4R", "referred_count": 3, "max_rewards": 20, "already_used_a_code": false, "can_enter_code": true }`.
- `redeem_referral(p_code)` returns `{ "ok": true, "chests_for_you": 1 }` or `{ "ok": false, "error": "invalid_code" | "own_code" | "already_redeemed" | "too_late" | "not_allowed" | "referrer_limit" | "referral_disabled" }`.

## PART 0: audit (no code changes)
Find the profile screen, the settings screen, the place where the daily check-in (`claim_daily_checkin`) result is handled, and any existing badge UI (the app already has `badge_catalog` / `user_badges` data). Tell me where each of the three features fits. Stop and show the report.

## PART A: Badges
1. Right after the daily check-in, and after a user joins or leaves a voice room, call `check_achievements()` in the background. For each entry in `new_badges` show a small popup: `New badge unlocked: <name>` with the icon and `<description>` (queue them if several). Never block the screen.
2. Profile > "Badges" screen from `get_my_badges()`: a grid. Earned badges in full colour with the name. Not earned badges greyed out with a progress bar and text `<value> / <threshold>` when `progress` is not null. Tap = a small sheet with name, description and (if earned) the date.

## PART B: Mystery Chest
1. Show a chest icon with a number badge (`unopened`) on the home screen or the profile (where the audit says it fits). Hidden when `unopened == 0`. Refresh after the daily check-in and after opening a chest.
2. Tap = chest screen: a big closed chest. Tap the chest to open: call `open_chest(id)` for the oldest unopened chest, play a short opening animation, then show the prize card from `reward` (`label` big, icon from `icon`: `coin`, `gift`, `star`, `fire`, `sparkle`, `crown`, `heart`, `bolt`, unknown = `gift`). If `leveled_up == true` also show the level-up celebration. If `type == "coins"` refresh the wallet. Then show `unopened_left` chests left and an "Open next" button.
3. Errors: `chest_not_found` (refresh the list), `chest_empty_loot` or anything else ("Something went wrong. Please try again."). Disable the open button while a call is running (no double taps). Never retry automatically.
4. Texts: sources are explained under the chest in small grey text: `level_up` = "Level up reward", `streak_7` = "7-day streak reward", `referral` = "Friend invite reward", `referral_welcome` = "Welcome gift".

## PART C: Referral ("Invite friends")
1. Settings or profile > "Invite friends": show `code` big with a Copy button and a Share button. Share text: `Join me on FunkyTalk! Use my invite code <code> after you sign up.` (no link needed). Show `referred_count` ("<n> friends joined"). Hide the whole screen when `enabled` is false.
2. If `can_enter_code` is true, also show a field "Have an invite code?" (8 letters or digits, auto uppercase) and a button "Apply". On success show `You got a welcome chest!` and refresh the chest count; then hide the field.
3. Error texts: `invalid_code` = "That code is not valid.", `own_code` = "You cannot use your own code.", `already_redeemed` = "You already used an invite code.", `too_late` = "Invite codes can only be used in your first days.", `not_allowed` = "This code cannot be used on this account.", `referrer_limit` = "This code has reached its limit.", `referral_disabled` = "Invites are not available right now."
3. Also offer the code field once after onboarding (the first time the home screen opens) when `can_enter_code` is true, with a "Skip" button.

## Rules
- English texts only. Keep the current look and colours.
- The app never gives rewards, XP or chests locally. Do not touch login, E2EE or the vault.
- Compile (`assembleDebug`) after each part and tell me what is not tested on a real phone.
