## Premium room themes (added 2026-12-18)

Migration: `supabase/migrations/20261218_premium_room_themes.sql` · App prompt: `docs/gemini-prompts/2026-12-18-premium-room-themes.md`

- `room_themes.is_premium` marks premium themes (aurora, neon, forest, rose).
- Flag `premium_themes_require_vip`: `false` (now) = every host can use every theme; `true` = premium only for hosts
  where `private.is_vip(host_id)` is true. `private.is_vip()` is still a stub returning false: build real VIP first.
- Enforced in `set_room_theme()` and in the `voice_rooms` trigger (error `vip_required`). Everyone in a room still sees
  the room's current theme. If VIP expires, the current premium theme stays until the host changes it.
- `get_room_theme_access()` tells the app whether to show locks.
- Tested with rolled-back SQL (10 checks, all passed). Not tested: the Android app.
