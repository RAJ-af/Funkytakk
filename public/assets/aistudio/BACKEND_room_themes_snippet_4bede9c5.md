## Voice room themes (added 2026-12-17)

Migration: `supabase/migrations/20261217_voice_room_themes.sql` · App prompt: `docs/gemini-prompts/2026-12-17-room-themes.md`

The room host picks a theme and everyone in the room sees it.

- Catalog table `room_themes(key, name, sort_order, is_active, config jsonb)`: read-only for logged-in users (RLS shows active themes only).
  Add or retire themes from the Supabase dashboard; never delete a row, set `is_active=false`. 9 themes are seeded.
- `voice_rooms.theme_key` (default `'default'`, FK to `room_themes`) and `theme_updated_at`.
- RPC `set_room_theme(room_id, theme_key)`: host or staff (moderator/admin/superadmin) only, room must be live,
  max one change per 2 s. Errors: `not_host`, `room_ended`, `theme_not_found`, `too_fast`, `themes_disabled`, `room_not_found`, `unauthenticated`.
- A trigger on `voice_rooms` also rejects a direct UPDATE to an unknown or inactive theme (the host can update their own room row).
- Delivery: `voice_rooms` is in the Realtime publication, so the change reaches all listeners as a row UPDATE.
- Flag `room_themes_enabled` switches the feature off.
- Tested with rolled-back SQL (15 checks plus a separate staff check, all passed). Not tested: the Android app, Realtime delivery to real devices.
