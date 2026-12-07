# Auth, identity and zero-PIN backup key (corrected blueprint, 2026-12-07)

Overview of the "Chat, Auth & E2EE Architecture (Final Spec)" blueprint, adapted to what Funkytalk really runs.

## What differs from the blueprint
| Blueprint says | Funkytalk reality / decision |
|---|---|
| Auth = Supabase Auth (Email / Google OAuth) | Identity = **Firebase Auth** (email + Google) -> Edge Function `verify-firebase-token` -> Supabase session. `user_id` = Supabase uuid (`profiles.auth_user_id`). Unchanged. |
| Wrapped key in table `user_keys` | Table `public.user_backup_keys` (name avoids confusion with `user_public_keys` = E2EE identity keys). |
| Client wraps the key itself | Impossible without a PIN (Google sign-in users have no password). The **server** wraps it (`BACKUP_KEK_B64`), Edge Function `backup-key`. |
| Backup to Google Drive or B2 | B2 only (decision 2026-12-03). |
| Ably, `pending_messages`, B2+Cloudflare media | Not part of this change. Today: `dm_messages` mailbox + FCM, media on Appwrite. |

## The two layers
1. **Layer 1 - phone:** random 32-byte `backup_key` kept in Android Block Store (`shouldBackupToCloud = true`) and locally wrapped with Android Keystore. Block Store entry name is per account: `ft_backup_key_<first 16 hex of SHA-256(supabase uuid)>`.
2. **Layer 2 - server:** same key, AES-256-GCM wrapped with a per-user key derived (HKDF) from the secret `BACKUP_KEK_B64` + user id; stored in `user_backup_keys`. Client tables/RLS: none (service role only). Released only to the logged-in user, max 10 reads/hour.
3. `key_check` = first 16 bytes of HMAC-SHA256(backup_key, "funkytalk-backup-check"), base64. Lets the app confirm that the Block Store key equals the cloud key.

Honest limit: because the server wraps the key, Funkytalk can technically decrypt backups (this is the "plain cloud backup" feel he asked for). Chat messages themselves stay E2EE.

## API: `POST /functions/v1/backup-key` (Bearer = Supabase session token)
| body | result |
|---|---|
| `{action:"status"}` | `{ok, exists, key_version, key_check, created_at}` (never the key) |
| `{action:"put", backup_key:<b64 32B>, replace?:true}` | 200 `created`/`exists`/`replaced`; 409 `key_exists_different` (server key wins unless `replace`) |
| `{action:"get"}` | `{ok, backup_key, key_version, key_check}`; 404 `not_found`; 429 `rate_limited`; 500 `unwrap_failed` (KEK changed) |
| `{action:"delete"}` | `{ok, deleted}` |
Other: 401 `unauthorized`, 503 `kek_missing`.

## Setup (once)
```
openssl rand -base64 32
```
Put the result in Supabase secret `BACKUP_KEK_B64`. **Never change or lose it** (all wrapped keys become unreadable; keep a copy like `DELETION_PROOF_PEPPER`). Then turn on the flag `zero_pin_backup_enabled` only after the app update is tested on two phones.

## Delete / cleanup
`user_backup_keys.user_id` references `auth.users` with `on delete cascade`, so the account-deletion flow removes the key; `find_user_residue()` stays `{}`.

## BACKEND.md snippet
- Table `user_backup_keys`, RPCs `backup_key_put/fetch/delete` (service role only), Edge Function `backup-key` (verify_jwt true), secret `BACKUP_KEK_B64`, flag `zero_pin_backup_enabled`. Migration `20261207_backup_key_escrow.sql`.
