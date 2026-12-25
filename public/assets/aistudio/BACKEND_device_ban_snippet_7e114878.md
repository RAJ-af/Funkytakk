## Account ban + device ban (added 2026-12-21)

Migration: `supabase/migrations/20261221_account_and_device_ban.sql` · Rollout + Edge patch: `docs/DEVICE_BAN_ROLLOUT.md` · App prompt: `docs/gemini-prompts/2026-12-21-device-ban.md`

- Tables: `account_bans` (per user, `expires_at` NULL = permanent, `lifted_at`), `device_signals` (hashed device signals per account),
  `banned_devices` (survives account deletion, keyed hash of the banned account only), `device_ban_events` (observe-mode log). RLS on, no client access.
- Signals are SHA-256 hex from the app; the server re-hashes them with the Vault pepper `device_ban_pepper` (never change it).
- RPCs: `admin_ban_user(target, hours|NULL, reason, ban_account, ban_device)`, `admin_unban_user`, `admin_list_bans`
  (admin only); `register_device_signals`, `get_my_ban_status` (logged-in users); `check_login_ban` (service role, for the Edge Function).
- Flags (all false): `account_ban_enforce`, `device_ban_enforce`, `block_emulators`, `block_cloned_apps`.
  Enforcing an account ban sets `auth.users.banned_until`, deletes the user's sessions, revokes `user_devices`, removes push tokens.
- Existing `user_devices` (login alerts) is unrelated and untouched. Existing `admin_apply_moderation_action` suspend (1-90 h, in-app restriction) is unchanged.
- Account deletion: `purge_user_data` also removes `device_signals` and `device_ban_events`; `banned_devices` is kept on purpose.
- Tested with rolled-back SQL (30 checks, all passed): hashing, ban/unban, observe vs enforce, admin bypass, expiry, emulator flag, permissions, purge.
  Not tested: the Android app, the Edge Function (not changed), real login of a banned user, real GoTrue refusal of a banned_until user.
