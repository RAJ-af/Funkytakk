# Gemini prompt - Zero-PIN backup key (Block Store + server copy)

Backend is live (flag `zero_pin_backup_enabled` = false). Read `docs/AUTH_AND_BACKUP_KEY.md` first. Do NOT touch login, `verify-firebase-token`, E2EE chat keys or the vault password for local chats.

## Step 0 - audit only (no edits yet)
Find and list: where the cloud (Backblaze B2) backup key is derived today (vault password / PBKDF2), where the manifest is written, where restore reads the manifest, how the Supabase session token is obtained for Edge Function calls. Report file paths + function names. Then continue.

## Goal
Cloud backup and restore must never ask for a password or PIN. Backup files are encrypted with a random 32-byte `backup_key`.

## Build
1. `BackupKeyManager` (one class):
   - `ensureKey(userId)`: (a) local Keystore-wrapped copy -> use. (b) else Block Store read for key name `ft_backup_key_<first 16 hex of SHA-256(userId)>`. (c) else POST `backup-key` `{action:"status"}`; if `exists` -> `{action:"get"}`; if not -> generate 32 random bytes (SecureRandom), POST `put`. Cache in Keystore-wrapped storage AND write to Block Store (`setShouldBackupToCloud(true)`). Add the Block Store dependency at the latest stable version from Google Maven (do not guess a version).
   - Always compare `key_check` (HMAC-SHA256(key, "funkytalk-backup-check"), first 16 bytes, Base64 without line breaks) of a Block Store/local key with the server `key_check` from `status`. If different: server key wins (call `get`), replace the local copy. Only call `put` with `replace:true` if the user explicitly taps "Start a fresh backup".
   - Handle 401 (re-auth then retry once), 429 (wait, retry later), 503/500 (show "Backup is temporarily unavailable", retry later). Never log the key, never put it in crash reports or logcat.
2. B2 backup: encrypt every chunk/media/manifest file with AES-256-GCM using `backup_key` (fresh random 12-byte nonce per file). Manifest gets `key_scheme: "backup_key_v1"` and is uploaded LAST, after all chunks.
3. Restore: after normal login on a new phone -> `ensureKey` -> download manifest -> decrypt -> restore. No password screen anywhere in this flow. If `key_scheme` is missing (old test backups), show "This old test backup can't be restored" and offer a fresh backup. Check every HTTP status, and show a clear error if decryption fails (wrong key), never a silent stop.
4. Settings screen: remove the password field from Cloud Backup. Show "Automatic backup: ON", last backup time, and an "Back up now" button. Gate the whole new flow with the flag `zero_pin_backup_enabled` (from `get_app_flags`); flag false = old behaviour.
5. Logout: keep the Block Store entry and server key (so login on a new phone restores). Account deletion: also delete the Block Store entry for that user.
6. Multiple accounts on one phone: the key name includes the user id hash, so accounts never share a key.

## Test checklist (report results)
- Phone A: login, back up, check `status` shows `exists:true`.
- Phone B (new install, same account): login -> restore works with no password.
- Phone B with Block Store key removed: restore still works via the server key.
- Two accounts on one phone do not see each other's backup.
- Flag false: old flow unchanged.
