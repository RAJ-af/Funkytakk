# Gemini prompt: Leaderboard tabs and Special Offers spin wheel (connect the existing screens to the server)

Paste this whole file into Gemini (Google AI Studio). Do ONE part at a time and stop after each part so I can build and test.
The screens already exist in the app (Leaderboard with tabs and a podium, and the Special Offers spin wheel with "Skip animation"). Keep their design exactly; only replace where the data comes from.

## PART 0: audit (no code changes)

Tell me how the Leaderboard screen gets its tabs ("Voice Rooms", "Popular", "Most Logins") and its rows today, and how the spin wheel gets its slices and its "closed" state (hard coded? local queries?). Stop and show the report.

## PART A: Leaderboard from the server

All calls are Supabase RPCs, signed in. Nothing is hard coded in the app any more: tabs, order and ranks all come from the server.

1. `get_leaderboard_boards()` returns a JSON array of tabs, already in the right order: `[{ "id": 12, "title": "Popular", "metric": "followers", "period": "all_time" }, ...]`.
   Build the tab row from it (any number of tabs, horizontally scrollable). Show the first tab by default. If the list is empty show "Leaderboard is not available right now."
2. `get_leaderboard(p_board_id, p_limit)` (leave `p_limit` out, or pass 50) returns:
   `{ "ok": true, "board": {id, title, metric, period}, "generated_at": "...", "rows": [{ "rank": 1, "user_id": "<uuid>", "username": "...", "profile_name": "...", "avatar_url": "...", "score": 2, "followers": 2 }, ...] }`
   or `{ "ok": false, "error": "board_not_found" }` (the tab was switched off: reload the tab list).
   - Rows 1, 2, 3 are the podium (1 in the middle). Rows 4 and below are the list. The `rank` number comes from the server, do not compute it in the app.
   - The number next to the coin dot on the podium and the star badge in the list is `score`. The "N follower(s)" text under the username is `followers` (singular for 1, plural otherwise, "0 followers").
   - If there are fewer than 3 rows, show only the podium places that exist.
   - Title text on the podium and in the list = `profile_name`, with `@username` under it. Avatar = `avatar_url` (existing placeholder if empty).
3. Load a tab when it is opened and cache it in memory for 60 seconds; pull to refresh reloads it. Keep the "LIVE" chip as it is (do not add a realtime subscription for this).
4. Different tabs measure different things, so the label next to the score can stay generic (the score is just a number). Do not show the `metric` or `period` text to users.

I add, rename, reorder and switch tabs off in the Supabase Table Editor (`leaderboard_boards`), so the app must work with any title and any number of tabs, including ones it has never seen.

## PART B: Spin wheel from the server

1. `get_spin_wheel('special_offers')` returns
   `{ "ok": true, "code": "special_offers", "title": "...", "is_open": false, "closed_title": "...", "closed_message": "...", "spins_per_day": 1, "spins_used_today": 0, "spins_left": 1, "items": [{ "id": 3, "label": "50% OFF", "icon": "coin", "color": null }, ...] }`.
   - Draw the wheel from `items`, in the order given: one slice per item, slice 0 starts at the top and the order goes clockwise. Slice text = `label`. `icon` is one of `coin`, `gift`, `star`, `fire`, `sparkle`, `crown`, `heart`, `bolt` (map each to the existing icon assets; unknown value = `coin`). `color` is an optional `#RRGGBB` accent for the icon, use the current colours when it is null. Use any number of items from 2 to 12; the slice angle is 360 / count.
   - `is_open == false`: show exactly today's CLOSED screen (lock in the centre, "CLOSED / Soon" chip, disabled button), but with `closed_title` as the heading and `closed_message` as the text under the wheel. The wheel stays visible. The button says "Special Offers Closed" and does nothing.
   - `is_open == true` and `spins_left > 0`: the button says "Spin" and works. `spins_left == 0`: the button is disabled and says "Come back tomorrow".
2. `spin_wheel('special_offers')` is called when the user taps Spin. Result:
   - `{ "ok": true, "item": {id, label, icon, color, reward_type, reward_value}, "index": 4, "spins_left": 0 }`: animate the wheel and stop with slice number `index` under the pointer (`index` is the position in the `items` list you drew). The prize is already decided by the server, the app must never choose it. "Skip animation" jumps straight to the result.
   - Then show a result sheet by `reward_type`: `coins` = "You won +<reward_value> coins!" (refresh the wallet balance), `discount_percent` = "<reward_value>% off your next coin purchase (valid 7 days)", `coin_multiplier` = "<reward_value>x coins on your next purchase (valid 7 days)", `nothing` = "Better luck next time".
   - Errors: `wheel_closed` (switch to the closed screen), `daily_limit` (button disabled "Come back tomorrow"), `wheel_not_ready` and anything else ("Something went wrong. Please try again."). Never retry a spin automatically, and disable the Spin button while a spin is running (no double taps).
3. The server never sends the winning chances to the phone. Do not show or compute odds in the app.
4. Do not build any "use the discount" flow now: the coin store is still off. The discount result only shows the message above.

## Rules
- English texts only. Do not change the look of either screen.
- No server logic in the app: ranks, prizes, limits and open/closed all come from the RPC answers.
- Compile (`assembleDebug`) after each part and tell me what is not tested on a real phone.
