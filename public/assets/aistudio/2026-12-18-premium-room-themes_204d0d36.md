# Premium room themes (Android) — 2026-12-18
Builds on `docs/gemini-prompts/2026-12-17-room-themes.md`. Backend is done; do not change it.

## New backend facts
- `room_themes.is_premium` (boolean). Premium today: `aurora`, `neon`, `forest`, `rose`.
- RPC `get_room_theme_access()` -> `{ premium_requires_vip, can_use_premium }`.
  - `premium_requires_vip = false` (today): every host can use every theme; show NO lock.
  - `premium_requires_vip = true` and `can_use_premium = false`: premium themes are locked for this host.
- `set_room_theme` has a new error message: `vip_required`.
- Free themes always work for everyone. Everyone in the room still SEES the room's current theme, even a premium one,
  whether or not they are VIP. Only choosing premium is restricted.

## UI
1. In the host's theme sheet, call `get_room_theme_access()` when the sheet opens.
2. If `premium_requires_vip && !can_use_premium`: show a small crown/"VIP" badge on premium cards. Preview still works
   locally (let the host try it), but the "Apply to everyone" button turns into "Get VIP" (open the VIP screen if it
   exists, otherwise toast "Premium themes are for VIP hosts").
3. If the server still answers `vip_required`, show the same message.
4. If not locked (today): premium cards look normal; optionally show a tiny crown icon only.
