## Ghost Mode (added 2026-12-17)

Migration: `supabase/migrations/20261217_ghost_mode.sql` · App prompt: `docs/gemini-prompts/2026-12-17-ghost-mode.md`

A user can appear offline to everyone while staying online.

- Table `user_ghost_mode(user_id, enabled, since)`: RLS on, no client access; only the RPCs below write it.
- RPCs: `get_my_ghost_mode()`, `set_ghost_mode(boolean)` (errors: `vip_required`, `ghost_disabled`).
- Masking happens at read time in `discoverable_profiles` (`is_online`, `last_seen`) and `get_group_members` (`presence_status`).
  `profiles.presence_status/last_seen` stay truthful so voice-room host logic keeps working.
- Flags in `app_flags`: `ghost_mode_enabled` (feature on/off), `ghost_mode_requires_vip` (false = everyone, true = VIP only).
- VIP check is `private.is_vip(uuid)` (stub returning false today). Build real VIP by changing only that function.
  Before setting `ghost_mode_requires_vip=true`, make sure `private.is_vip` works, or nobody can use Ghost Mode.
- Account deletion: `purge_user_data` also deletes the `user_ghost_mode` row.
- Known gap (stage 2): other users can still read the real `profiles.last_seen/presence_status` columns directly
  (table is readable by everyone). The app must read presence only through the masked sources above.
  Blocking those columns is planned after the app is audited.
- Tested with rolled-back SQL (19 checks, all passed). Not tested: the Android app, Ably presence, real devices.
