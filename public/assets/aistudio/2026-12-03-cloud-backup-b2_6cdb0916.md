# Gemini prompt: Cloud Backup on Backblaze B2 (replaces the Google Drive backup)

Paste this whole file into Gemini (Google AI Studio). Do ONE step at a time and stop after each step so I can build and test.

## What the server already does (do not change it)

Edge Function `b2-backup` (live; the B2 secrets and the flag `cloud_backup_enabled` are switched on only after I tell you).
All calls use the signed-in Supabase session: `Authorization: Bearer <supabase access token>`.
Base URL: `https://dulpqochkxtamqztauea.supabase.co/functions/v1/b2-backup`

| Call | Request | Success response |
|---|---|---|
| `POST /upload-url` | `{category, chat_id?, file_name?, size_bytes}`. `category` = `manifest` / `chat_chunk` / `image` / `audio` / `video`. `chat_chunk` needs `chat_id` (letters, digits, `_`, `-`, max 64). All except `manifest` need `file_name` ending in `.enc` (letters, digits, `_`, `.`, `-`, max 100). `size_bytes` = the exact size of the encrypted file. | `{upload_url, object_key, expires_in: 300, headers: {"Content-Length": "<size>"}, used_bytes, quota_bytes}` |
| `POST /download-url` | `{object_key}` (a key from the list below) | `{download_url, expires_in: 300}` |
| `GET /list-backups` | none | `{objects: [{object_key, size, last_modified}], total_bytes, complete}` |

Also the RPC `get_cloud_backup_status()` (Supabase RPC, signed in) returns `{enabled, used_bytes, quota_bytes, object_count, last_backup_at}`, and `get_app_flags()` now contains `cloud_backup_enabled`.

Errors come as `{error: "<code>"}`: `backup_disabled` (403), `quota_exceeded` (413), `file_too_large` (413), `storage_full` (507), `rate_limited` (429), `invalid_*` (400), `unauthenticated` (401), `b2_not_configured` (503), `backup_service_error` (502).

How a file moves: the phone encrypts the file, calls `/upload-url`, then does an HTTP `PUT` of the encrypted bytes straight to `upload_url` (Backblaze B2). The server never sees file bytes.

Object layout in B2 (the server builds the keys, you only send category/ids):
- `backups/<user_id>/manifest.enc` is the master index.
- `backups/<user_id>/chats/<chat_id>/<file_name>.enc` are message chunks.
- `backups/<user_id>/media/images|audio|videos/<file_name>.enc` are media.

## STEP 0: audit (read-only, no code changes)

Find the existing Chat Backup module (Google Drive, vault password, Tink / AES, Room + SQLCipher export) and report:
1. How the backup file is built today (format, encryption, key derivation, what is included: DM, groups, media).
2. Which classes talk to Google Drive and which classes do the encryption. I want to keep the encryption and the vault password exactly as they are and replace ONLY the place where the bytes are stored.
3. Whether restore from Drive can stay for old backups without much code (do NOT delete the Drive restore code in this task; only stop using Drive for NEW backups).
Stop and show me the report.

## STEP 1: B2 transport layer (no UI yet)

Create `CloudBackupApi` (OkHttp, the same client and auth interceptor as the other Supabase calls) with:
- `requestUploadUrl(category, chatId?, fileName?, sizeBytes)`, `requestDownloadUrl(objectKey)`, `listBackups()`, `status()`.
- `uploadEncrypted(file: File, ...)`: ask for the URL, then `PUT` with a `RequestBody` built from the FILE with its known `contentLength()` (NOT chunked, NOT a stream of unknown length). Send `Content-Length` exactly as in `headers`. Do not add an `Authorization` header to the B2 request (the URL already carries the signature). Content-Type may be `application/octet-stream`.
- `downloadEncrypted(objectKey, targetFile)`: ask for the URL, then `GET`, write to a temp file, move it when complete.
- Timeouts: connect 10 s, read/write 60 s for B2 uploads and downloads (large media), 10 s / 25 s for the function calls. Retry a failed `PUT` up to 3 times with backoff, asking for a NEW `upload_url` each time (URLs live 5 minutes).
- NEVER log the `upload_url` / `download_url` (they contain a signature). Log only the object category and the error code.
- Map the error codes above to a small sealed class `CloudBackupError`.

Stop after this step.

## STEP 2: automatic backup (the main feature)

The user must NOT have to start backups by hand. It must feel like plain cloud backup.
- `WorkManager` periodic job once a day (flex window), constraints: network connected on Wi-Fi AND battery not low. Setting "Also use mobile data" (default OFF).
- A "Back up now" button still exists (inside Settings > Cloud Backup), but nothing requires it.
- Incremental: remember per chat the last backed-up message; upload only NEW messages as a new chunk file named `<yyyy-MM-dd>_<n>.enc`. Media: upload each media file once, `file_name` = `<media_id>.enc`. Update `manifest.enc` LAST, after everything else succeeded (the manifest is the index, so a half-finished run never points to missing files). The manifest category has no `file_name`.
- Order when space is short: manifest + messages first, then images, then audio, then video. On `quota_exceeded` stop uploading media, keep the messages backed up, and show the "storage full" text below. On `file_too_large` skip only that file. On `rate_limited` wait 10 minutes (WorkManager backoff). On `backup_disabled` do nothing and hide the Cloud Backup screen.
- Read `cloud_backup_enabled` from `get_app_flags()`; if false, hide Cloud Backup completely and schedule nothing.
- Use the same encryption and the same vault password as the old backup. The first run asks for the vault password only if it is not already unlocked.

## STEP 3: restore on a new phone

After sign-in (and vault unlock), if `listBackups()` shows a `manifest.enc`, offer "Restore your chats". Flow: download + decrypt the manifest, then each chat chunk (messages appear first), then media only when the user opens it (image / play audio or video) using `downloadEncrypted`. Show progress per chat. If the password is wrong, say so and let them retry; never delete anything on failure.

## STEP 4: Settings > Cloud Backup screen and the texts

Screen: toggle "Automatic backup", "Also use mobile data", "Back up now", and a status card: "Last backup: <time>" and "<used> MB of <quota> MB used" (from `get_cloud_backup_status()`), plus a button "Restore from cloud".

All text English only. Use these exact texts:
- Title: `Cloud Backup`
- Subtitle: `Your chats are backed up automatically and ready to restore on a new phone.`
- Small line under it: `Backups are encrypted on your phone before they are uploaded.`
- Password warning (shown once at first backup): `You need your backup password to restore. If you forget it, the backup cannot be opened by anyone, including us.`
- Storage full: `Your cloud storage is full. Messages are still backed up. Photos and videos are paused.`
- Backup failed: `Backup paused. We will try again soon.`

Do NOT write "end-to-end encrypted" in this screen, and do NOT say the backup is "not encrypted". Keep the exact lines above. Also fix the chat banner text so it says messages only: `Messages are end-to-end encrypted` (calls are not end-to-end encrypted).

## STEP 5: remove Google Drive from NEW backups

Stop offering Google Drive for backing up. Keep the Drive restore code if it is isolated (from the Step 0 report); remove the Drive backup UI entries only. Do not touch Google sign-in for login.

## Rules for every step
- Do not break chat sending, E2EE, the vault, or login.
- No secrets in the app or in logs. The app never holds a B2 key.
- Compile (`assembleDebug`) after each step and tell me what is not tested on a real phone.
