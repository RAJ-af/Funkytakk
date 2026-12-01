## Party games in voice rooms (score based)

**Files**
- `supabase/migrations/20261128_room_games_score_framework.sql`
- `docs/gemini-prompts/2026-11-28-room-games-fruit-slice.md`
(no Edge Function needed: everything is SQL RPCs)

**Model (from the user):** the game RUNS INSIDE THE APP. The server is called only twice per player per round: `join_room_game` (shared seed + server start time) and `submit_room_game_score` (final score). The winner is the highest score. The server fixes the seed once, so every player gets the same game at the same difficulty.

**Tables**
- `room_game_types(key, title, tier free|premium, duration_seconds, max_score, enabled, sort_order)`: readable by signed-in users. First row: `reflex_slice` ("Fruit Slice", free, 15 s, max 3000).
- `room_game_sessions`: one open game per room; Realtime; readable by people in the room. Holds `seed`, `join_until`, `status`, `winner_id`, `winner_score`, `player_count`, `results` (top 10 JSON).
- `room_game_scores`: server only (no client access).

**RPCs (signed-in):** `start_room_game` (host only), `join_room_game`, `submit_room_game_score`, `finalize_room_game` (closes an overdue game). Cron `sweep_room_games` (every minute) closes overdue games and cancels games of ended rooms.

**Checks on a submitted score:** the player must have joined; one submit only; score between 0 and the game's `max_score`; the run must have taken about the full duration (not more than 2 s faster, not more than 25 s slower than the server start time). The result is announced immediately when the join window is closed and everyone who joined has submitted.

**Known limit (honest):** the score comes from the phone. A modified app can still send a believable score below the cap. This is acceptable for free games with no prizes. Games where coins are at stake (the Live Quiz prize pool, any paid game) must be checked on the server (the server holds the answers).

**Flag:** `room_games_enabled` (default false).

**Premium games and VIP (migration `20261128b_room_games_vip_gate.sql`)**
- Decision: premium games are free for everyone while testing; in production they are for VIP members only.
- Flag `premium_games_require_vip` (default false). When true, the HOST must be VIP to start a premium game (error `vip_required`); everyone in the room can still play. If players should need VIP too, add the same check to `join_room_game`.
- There is no VIP membership system yet (`vip_enabled` is false), so `private.is_vip(uid)` is a placeholder returning false. Replace its body when VIP exists. Until then keep `premium_games_require_vip` = false, otherwise no premium game can start.
- Tested (rolled back): testing mode starts a premium game; production mode refuses a non-VIP host; free games are unaffected.

**Turn on**
```sql
update public.app_flags set value = 'true'::jsonb where key = 'room_games_enabled';
```

---

## ADDENDUM 2026-11-28: Party games (paste into NEW_CHAT_CONTEXT.md)

**Decisions (from the user)**
- Games run inside the app; the server only fixes the seed/seat once and takes the final score. Winner = highest score.
- Lineup. Economy (free): Number Guess / Higher-Lower (server picks a user per turn, secret number locked on the server, each number only once); Reflex game, changed from gun/target to a fruit-slicing game. Premium: Emoji Song Guess (Hindi songs, 4 options, no audio), Draw & Guess, Live Quiz + 50-question GK event (free to join, leaderboard, 800-coin prize pool, coins in-app only), Word Impostor (his message was cut off here; rest of the lineup still missing).
- Own name "Fruit Slice" and own art (never "Fruit Ninja").

**Backend: DONE and deployed (flag OFF):** the score framework above, with `reflex_slice` as the only game type.
- Tested with rolled-back SQL blocks: flag off, unknown game, host only, one open game per room, outsider cannot join, same seed for all, rejoin gives the same start (no retry), too early, invalid score, late join, double submit, auto-announce, overdue empty game, too-late submit, sweeper.
- NOT tested: the Android game, Realtime delivery to real phones.

**Next:** give Gemini `docs/gemini-prompts/2026-11-28-room-games-fruit-slice.md`; then Number Guess (turn-based, server secret); premium games after the meaning of "premium" is decided (coins cost / VIP / later).

---

## Number Guess (turn based, secret on the server)

**Files**
- `supabase/migrations/20261128c_number_guess.sql`
- `docs/gemini-prompts/2026-11-28-room-games-number-guess.md`

**Rules (confirmed by the user):** the server locks one secret number (1 to 100). Each turn the server randomly picks one player (nobody repeats until everyone has had a turn). The player says a number and the server answers higher or lower. A number can only be said once. Whoever says the secret number wins. 15 s per turn, a missed turn is skipped. After 40 turns with no winner the game ends and the secret is revealed.

**Tables**
- `room_number_games`: public game state (Realtime; readable by people in the room). `revealed_secret` stays NULL until the game is over.
- `room_number_secrets`: the secret. No client access, not in Realtime.
- `room_number_players`: server only.
- `room_number_guesses`: live feed (Realtime; readable by people in the room). `unique (game_id, guess)` is what enforces "a number only once".
- `room_game_types` got a `mode` column: `score` (Fruit Slice, `start_room_game`) or `turn` (`number_guess`, `start_number_game`). `start_room_game` now refuses `turn` games.

**RPCs (signed-in):** `start_number_game` (host only, host plays too), `join_number_game` (20 s window), `number_game_tick` (any room member; advances time-based steps, idempotent), `submit_number_guess`, `get_number_game_state`. Cron `sweep_number_games` (every minute): advances games nobody ticked, cancels abandoned games (60 s without any tick) and games of ended rooms.

**Why clients call `number_game_tick`:** turns last 15 s but cron runs every minute, so the phones trigger the time-based steps (join window over, turn missed) and cron is only the safety net.

**Tested (rolled back):** clients cannot read secrets/players tables; host only; score-start refuses the turn game; one game per room; secret hidden while playing; outsider cannot join; join window; fair turns (everyone has one turn before anyone gets a second); not-your-turn; invalid numbers (0, 101); a number cannot repeat; expired turn; timeout recorded and next player chosen; correct guess wins and reveals the secret; no guess after the end; max turns; player leaves the room (cancelled); abandoned game cancelled by the sweeper.

**Not tested:** the Android game, Realtime delivery to real phones, three phones with real timing.

**Flag:** same `room_games_enabled` (false). Free game (no VIP).

## ADDENDUM 2026-11-28 (paste into NEW_CHAT_CONTEXT.md)
- Number Guess backend DONE and deployed (flag OFF), rules as above. Gemini prompt: `docs/gemini-prompts/2026-11-28-room-games-number-guess.md`.
- Premium decision: free for everyone while testing; in production only the HOST needs VIP (placeholder `private.is_vip` returns false until VIP is built; keep `premium_games_require_vip` false until then).
- Remaining lineup (premium): Emoji Song Guess, Draw & Guess, Live Quiz + GK event, Word Impostor (message was cut off after "then a"; ask the user for the rest).

---

## Emoji Song Guess (premium, graded by the server)

**Files**
- `supabase/migrations/20261128d_emoji_song_guess.sql`
- `docs/gemini-prompts/2026-11-28-room-games-emoji-song-guess.md`

**Game:** emoji clues for a Hindi song, 4 options, 8 questions x 12 s, NO audio, NO lyrics (only song titles and original emoji clues). Premium: free while `premium_games_require_vip` is false; in production the host must be VIP.

**Why it is different from Fruit Slice:** the answers never leave the server. The app gets the 8 questions (emoji clue + 4 options, no answers), sends the chosen option indexes once, and the SERVER grades them and computes the score. So the score cannot be faked. Still only 3 calls per player: `join_room_game`, `get_emoji_song_questions`, `submit_emoji_song_answers`.

**Tables / columns**
- `emoji_song_bank(id, clue, title, enabled)`: no client access. 37 starter songs. The 3 wrong options of each question are other titles from the bank, picked from the session seed, so all players see the same questions and the same option order. To add songs: insert rows (`clue`, `title`). More rows = more variety.
- `room_game_types.grading` (`client` or `server`). `emoji_song`: premium, 96 s, max score 1200, grading `server`. `submit_room_game_score` now refuses server-graded games (`use_graded_submit`), so nobody can submit a made-up score for this game.

**RPCs (signed-in):** `get_emoji_song_questions(session)` (only for a player who joined and has not submitted), `submit_emoji_song_answers(session, answers)`.

**Score:** per correct answer 100 + round(50 x (12000 - ms) / 12000), with ms clamped to 800..12000 (so a fake 0 ms still counts as 0.8 s). Max 8 x 147 = 1176 (cap 1200).

**Checks:** the run must take at least 8 s and at most duration + 25 s; at most 8 answers; each question must belong to the session; no duplicate questions; option index 0 to 3.

**Tested (rolled back):** clients cannot read the bank; same 8 questions for both players; 4 options each; no answer key in the response; a player who did not join cannot fetch; generic score submit refused; foreign question, duplicate question and option 7 refused; exact scores (8 correct at 3 s = 1104; 4 correct at a fake 0 ms = 588); double submit refused; too early (0 s), too late (200 s); empty answers give 0; auto-announce winner; free game and VIP gate still work.

**Not tested:** the Android game, real phones.

**Before release:** read through the 37 emoji clues and check they are fair and recognisable. Song titles are facts and the clues are original; there are no lyrics and no audio, so there is no licensing issue from the content itself (still your call for the Play Store listing).

## ADDENDUM 2026-11-28 (paste into NEW_CHAT_CONTEXT.md)
- Emoji Song Guess backend DONE and deployed (flag OFF), the first premium game (user's choice). Gemini prompt: `docs/gemini-prompts/2026-11-28-room-games-emoji-song-guess.md`.
- Remaining premium games: Draw & Guess, Live Quiz + 50-question GK event (800-coin prize pool, needs server grading, same pattern as Emoji Song), Word Impostor (user's message was cut off after "then a").
