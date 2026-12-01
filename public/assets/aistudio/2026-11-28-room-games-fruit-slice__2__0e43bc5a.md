# Gemini prompt: Party games in voice rooms, first game "Fruit Slice" (Android client)

Copy everything below the line into Gemini. The backend is DONE and deployed. This prompt is only for the app.

---

You are helping on **Funkytalk**, a native Android app (Kotlin, Jetpack Compose, Material 3, minSdk 30). Backend = Supabase (project `dulpqochkxtamqztauea`). Voice rooms already exist (Agora audio; do not touch it).

## What I want
A **party game inside a voice room**. First game: **Fruit Slice**, a 15-second swipe-to-slice game. Build it so more games can be plugged in later (a small game registry: key, title, a Composable that receives the `seed` and returns the final score).

## How it works (important, I decided this)
- **The game runs 100% inside the app.** No server calls while playing.
- The server is called only **twice per player per round**: `join_room_game` (gets the shared `seed` and the server start time) and `submit_room_game_score` (final score). Plus one fallback `finalize_room_game` call if no result shows up in time.
- Everyone in the room gets the **same seed**, so everyone gets the **same fruit in the same order at the same difficulty**. The winner is simply the highest score.

## Originality rules (Play Store)
- The name is **Fruit Slice**. Never write "Fruit Ninja". Do not copy any art, sounds or layout of other games.
- Use **emoji fruits** (🍉🍊🍎🍋🍇🍓🥝) drawn big, and a 💣 emoji as the bomb. No guns, no blood. A glowing swipe trail is enough. Sounds: optional, OFF by default, short synthesized tones only.

## Backend you can call

Feature flag: `room_games_enabled` via the existing `get_app_flags()` RPC. If false or missing, hide the Games button.

Table `room_game_types` (readable): `key, title, tier ('free'|'premium'), duration_seconds, max_score, enabled, sort_order`. Show only `tier = 'free'` games for now.

RPCs (signed-in user):
- `start_room_game(p_room_id uuid, p_game_type text)` -> `{ session_id, game_type, title, duration_seconds, join_until }`. **Host only.**
- `join_room_game(p_session_id uuid)` -> `{ session_id, game_type, seed, duration_seconds, joined_at, server_now }`. Calling it again returns the same `joined_at`: no free retry.
- `submit_room_game_score(p_session_id uuid, p_score integer)` -> `{ accepted: true, score, rank_so_far }`. Only ONCE per player.
- `finalize_room_game(p_session_id uuid)` -> `{ status, winner_id, winner_score, results }`. Only closes a game that is overdue.

Table `room_game_sessions` (read-only, Realtime enabled; people in the room can read it). Columns: `id, room_id, host_id, game_type, duration_seconds, max_score, status ('open'|'finished'|'cancelled'), join_until, winner_id, winner_score, player_count, results`.
- `results` is JSON: top 10 as `[ { user_id, name, score, rank } ]`.
- Subscribe with Realtime `postgres_changes` filtered by `room_id=eq.<room>`, and do one initial select for `status = 'open'`.

Error codes (the message of the error). Show a short friendly text for each:
`games_disabled` (hide), `host_only` ("Only the host can start a game"), `host_away`, `room_ended`, `game_in_progress` ("A game is already running"), `user_restricted`, `not_in_room`, `join_closed` ("You're late, watch this round"), `game_ended`, `vip_required` ("This game is for VIP members"; only appears later for premium games, show premium games in the list only when the server allows it), `already_played` ("You already played this round"), `not_joined`, `invalid_score`, `too_early`, `too_late` ("Your run took too long and was not counted"), `unknown_game`.

## Flow
1. **Host:** a **Games** button in the room (visible to the host only, flag on). A bottom sheet lists the free games. Tapping one calls `start_room_game`.
2. **Everyone in the room:** the open session shows a banner **"Fruit Slice is starting. Play!"** with a countdown to `join_until` (about 20 s). Tapping Play calls `join_room_game`.
3. **Play:** full-screen game. 3-2-1 countdown (at most 3 s), then the **15-second** run (`duration_seconds`), then **immediately** call `submit_room_game_score`. The server accepts a submit only when the whole run took roughly the full duration (not much faster, and not more than 25 s late), so don't pause or delay the run.
4. **After submitting:** "Waiting for others...". When the session row becomes `finished` (Realtime), show the **result sheet**: winner announcement, top 3 with scores, and "You are #N". Light confetti is nice but keep it cheap.
5. **Fallback:** if there is no `finished` row about `join_until + duration + 10 s`, call `finalize_room_game` once. If still open, check again every 5 s for at most 20 s, then stop.
6. If the person leaves the room or the app is killed mid-run: do not submit, no crash. Coming back inside the join window returns the same start time (no replay).
7. People who didn't play just see the result sheet.

## Fruit Slice rules
- **Deterministic from the seed.** Use a small documented seeded PRNG (for example mulberry32) seeded with `seed`. From it, generate the whole **spawn schedule up-front**: for each fruit `(spawn_time_ms, x position as 0..1, launch speed, type, size)`. Use **normalized coordinates (0..1)** so every screen gets the same logical game. The schedule must depend ONLY on the seed. Difficulty rises with time (more fruits, faster), not with randomness.
- Fruits fly up in an arc and fall. A swipe that crosses a fruit slices it (the two halves fall away).
- Score: slice = **+10**; slicing 2 or more fruits in one swipe within 0.3 s gives **+5 per extra fruit**; slicing a bomb = **-15** (score never below 0). No lives, the run always lasts the full time.
- **The server caps the score at 3000** (`max_score`). Design the schedule so the best possible score for ANY seed stays **under 3000**, and tell me the theoretical maximum you computed. Do not try to raise the cap.
- Don't show the seed anywhere.

## Performance (low-end Galaxy M02)
One Canvas, no per-frame allocations, few particles, 30 fps is fine. No heavy libraries.

## Hard rules
- Reuse the app's existing Supabase client and auth. Never log anything sensitive.
- No server calls during the run. No polling loops while playing.
- Don't add coins, rewards or premium games now.

## When done, give me
1. List of files changed or added.
2. The theoretical max score you computed and how.
3. A two-phone test checklist: host starts, both join, both play and submit, result sheet; join after the window; submit twice; leave the room mid-run; kill the app mid-run; flag turned off.
4. Anything you were not sure about.
