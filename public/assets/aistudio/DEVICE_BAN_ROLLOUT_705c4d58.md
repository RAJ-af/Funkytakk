# Account ban + device ban: staged rollout

Migration: `supabase/migrations/20261221_account_and_device_ban.sql` (applied 2026-12-21, all enforce flags `false`).

## What it does
- **Account ban**: 1..87600 hours or permanent (`p_duration_hours = NULL`). The account is never deleted; the user just cannot log in.
- **Device ban** goes with the account ban (admin toggle, default ON): the account's hashed device signals are copied to `banned_devices`.
  A banned device is refused for ANY account. Bans survive account deletion (only keyed hashes are kept).
- Admins/superadmins are never blocked and cannot be banned.
- Temporary bans lift themselves (`auth.users.banned_until` / `expires_at`).

## Stages (nothing breaks until you flip a flag)
| Stage | What | State |
|---|---|---|
| 1 | Tables + RPCs + flags, everything off ("observe") | DONE |
| 2 | App sends device signals (`register_device_signals`) and ban screen; admin ban UI (see `docs/gemini-prompts/2026-12-21-device-ban.md`) | waiting for Gemini |
| 3 | `verify-firebase-token` calls `check_login_ban` and answers 403 `account_banned` / `device_banned` | waiting for OWNER OK |
| 4 | Look at `device_ban_events` (would_block rows), then flip flags | later |

Flip order: `device_ban_enforce` and `account_ban_enforce` last, after stage 3 is live and tested on one test account.
```sql
update public.app_flags set value = 'true'::jsonb where key = 'account_ban_enforce';
```
Bans made BEFORE `account_ban_enforce` was switched on are only recorded. After flipping, apply them once:
```sql
select private.apply_account_ban(user_id, expires_at) from public.account_bans where lifted_at is null and (expires_at is null or expires_at > now());
```
Rollback: set the flag back to `false`; to free an already-banned account run `update auth.users set banned_until = null where id = '<uuid>'` or use `admin_unban_user`.

## Stage 3: Edge Function patch (NOT deployed yet)
In `verify-firebase-token`, after the Firebase token is verified:
1. Read `signals` (object of SHA-256 hex strings: `widevine_id`, `android_id`, `device_key`) and `meta` (object) from the request body. Unknown fields are ignored today, so the app can send them before the function changes.
2. Existing user (we know `supabaseUserId`) or new signup (`null`):
   `const { data: ban } = await admin.rpc('check_login_ban', { p_user_id: supabaseUserId ?? null, p_signals: signals, p_meta: meta });`
3. `if (ban?.blocked === true)` return **403** with `{ error: ban.scope === 'account' ? 'account_banned' : 'device_banned', scope, reason, expires_at }` BEFORE creating the user or minting a session.
4. The app must treat these 403 codes as final (no retry loop) and show the ban screen. Without this patch a banned account gets the generic `session_mint_failed` (503, the app retries).
5. If the RPC itself fails, log and let the login continue (never lock out everybody because of a ban-check error).

## Known limits (be honest with users and yourself)
- A JWT already issued stays valid until it expires (up to 1 hour); sessions are deleted so it cannot be refreshed.
- `android_id` and `widevine_id` change after a factory reset; `device_key` changes on reinstall. A determined user with a new phone or a rooted spoofing tool can return. Play Integrity would be a later hardening.
- Banned users cannot open the in-app support chat (they cannot log in): decide an appeal path (for example a support email shown on the ban screen).
- Accounts that never sent device signals have nothing to device-ban: `admin_ban_user` returns `no_device_signals_recorded: true`.
