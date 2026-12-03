# Leaderboard tabs and Spin wheel: backend notes (2026-12-03)

Migration `supabase/migrations/20261203_leaderboard_boards_and_spin_wheel.sql` (applied). Test: `supabase/tests/20261203_leaderboard_boards_and_spin_wheel_test.sql` (rolled back, 0 failed).
App side: `docs/gemini-prompts/2026-12-03-leaderboard-and-spin-wheel.md`.

## Leaderboard: how you edit it (Supabase > Table Editor > `leaderboard_boards`)
One row = one tab.
| Column | Meaning |
|---|---|
| `title` | The tab name. Unique, ignoring capitals and extra spaces. |
| `metric` | What it ranks by: `followers`, `rooms_hosted`, `room_joins`, `minutes_in_rooms`, `logins` (list with labels in `leaderboard_metrics`). |
| `period` | `all_time`, `weekly` (last 7 days) or `monthly` (last 30 days). `logins` only supports `all_time`. |
| `sort_order` | Smaller number = tab appears earlier. |
| `show_limit` | How many people the tab shows (3 to 100). |
| `is_active` | Off = tab disappears from the app. |

- New tab: add a row with a new title.
- Typing a title that already exists does NOT create a second tab; the existing tab is re-pointed to the metric/period you typed.
- Ranks 1, 2, 3 ... are never typed. `get_leaderboard()` computes them from the score (ties: the older account first).
- Only people with a username and no deletion scheduled are ranked.
- Seeded: Voice Rooms (= voice rooms hosted, a guess: change `metric` if you meant something else), Popular (= followers), Most Logins (= sum of `login_count` over the user's devices).
- A completely new kind of ranking (a new `metric`) needs a small code change in `get_leaderboard`.

## Spin wheel: how you edit it
Wheel switch and texts: table `spin_wheels`, row `special_offers`.
- `is_open` = the main switch (starts FALSE). Optional `opens_at` / `closes_at` schedule. `spins_per_day` (1 to 20, per user, UTC day).
- `closed_title`, `closed_message` = the texts on the closed screen.

Slices: table `spin_wheel_items` (`wheel_code` = `special_offers`).
| Column | Meaning |
|---|---|
| `label` | Text on the slice (max 16 characters), e.g. `50% OFF`, `+100`. |
| `reward_type` | `coins` (credited to the wallet at once), `discount_percent` (1 to 90), `coin_multiplier` (2 to 10), `nothing`. |
| `reward_value` | The amount for that type (whole number for coins). |
| `weight` | Chance = this weight / sum of all weights. 0 = shown on the wheel but can never be won. |
| `icon` | `coin`, `gift`, `star`, `fire`, `sparkle`, `crown`, `heart`, `bolt`. |
| `color` | Optional `#RRGGBB`. |
| `sort_order` | Slice order, clockwise from the top. |
| `is_active` | Off = slice removed from the wheel. |

The wheel needs at least 2 active slices and at least one with weight above 0, otherwise a spin answers `wheel_not_ready`.
The prize is chosen on the server (`spin_wheel()`); the phone only animates. Every spin is stored in `spin_results` (also the audit trail for coins).
Discount and multiplier prizes are stored with a 7-day expiry (`expires_at`, `redeemed_at`) for the coin store, which is still off: nothing uses them yet.

## Not tested
The app side, and a real phone. Coin prizes credit `user_wallets` directly (there is no coin ledger table yet), so keep `spins_per_day` low when you open the wheel.
