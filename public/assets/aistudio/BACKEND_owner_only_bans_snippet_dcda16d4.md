## Owner-only admin bans and report privacy (2026-12-26)

Migration: `supabase/migrations/20261226_owner_only_admin_bans_and_report_privacy.sql` · App prompt: `docs/gemini-prompts/2026-12-26-ban-fixes.md`

- Owner = role `superadmin` (helpers `private.is_owner_uid(uuid)`, `private.is_superadmin()`).
- `admin_ban_user`: banning an admin needs an owner (`owner_required`); owners cannot be banned (`cannot_ban_owner`).
  `admin_unban_user` on an admin and `admin_apply_moderation_action` on an admin also need an owner. `admin_list_bans` hides admin bans from non-owners.
- Ban bypass (never blocked) is for owners only; a banned admin is blocked like anybody else.
- Reports whose subject is an admin/owner (`private.report_subject`: reported user, else the room host) are hidden from non-owner admins:
  `admin_get_report_queue`, `admin_get_report_detail`, RLS on `room_reports`, and the report actions (`admin_take_charge`, `admin_dismiss_report`,
  `admin_release_report`, `admin_reopen_report`, `admin_apply_moderation_action`) raise `report_not_found`. `private.trg_report_created` notifies owners only.
- Tested with rolled-back SQL (25 checks). NOT applied yet when this file was written: apply the migration, then re-run the checks.
