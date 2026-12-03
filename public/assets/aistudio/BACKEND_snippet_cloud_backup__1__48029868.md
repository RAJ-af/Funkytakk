# Cloud Backup (Backblaze B2): backend notes (2026-12-03)

Replaces the Google Drive chat backup. The phone encrypts everything (.enc); the server and B2 only hold opaque blobs.

## Parts
- Migration `supabase/migrations/20261203_cloud_backup_b2.sql`
  - Flags: `cloud_backup_enabled` (false), `cloud_backup_user_quota_mb` (500), `cloud_backup_max_file_mb` (100), `cloud_backup_total_cap_gb` (9).
  - Table `cloud_backup_objects` (ledger, one row per object; cascades from `auth.users`), table `cloud_backup_delete_queue`.
  - RPC `cloud_backup_reserve` and `cloud_backup_sync` (service role only), `get_cloud_backup_status()` (signed-in users).
  - Cron `cloud-backup-cleanup` (every 10 min) calls the function with `x-push-secret` to delete queued files from B2.
- Edge Function `supabase/functions/b2-backup/` (`index.ts`, `sigv4.ts`), `verify_jwt` off on purpose (cron has no JWT; user routes check the bearer token themselves).
- Tests: `supabase/tests/20261203_cloud_backup_b2_test.sql` (rolled back), `b2_sigv4_test.mjs` (AWS documentation examples), `b2_backup_function_test.mjs` (mocked B2/Supabase).

## Supabase secrets to set (values from Backblaze)
`B2_KEY_ID`, `B2_APP_KEY`, `B2_BUCKET_NAME` (= `fun-funkytalk-back-up`), `B2_ENDPOINT` (e.g. `s3.us-east-005.backblazeb2.com`, with or without `https://`), `B2_REGION` (e.g. `us-east-005`). Optional: `B2_SIGN_CONTENT_LENGTH` = `false` only if B2 rejects uploads because of the signed Content-Length.

## Backblaze setup checklist
1. Bucket private. Application key restricted to this one bucket, with capabilities `listBucket`/`listFiles`, `readFiles`, `writeFiles`, `deleteFiles`.
2. Bucket lifecycle rule: "Keep only the last version of the file". Without it every overwrite of `manifest.enc` and every delete keeps old versions that still count as storage.
3. Billing: first 10 GB free; B2 has no hard stop. Our own caps (`cloud_backup_total_cap_gb`) stop new uploads before the free limit.

## How limits work
Space is reserved in SQL BEFORE a URL is handed out: flag, max file size, per-user quota, total cap, 600 new keys per 10 minutes. Presigned PUT URLs sign the exact `Content-Length`, so a phone cannot upload more than it reserved. `list-backups` re-syncs the ledger with the real B2 content.

## Account deletion
Deleting the auth user cascades the ledger rows; a trigger queues each object key into `cloud_backup_delete_queue`; the cron job then deletes the real files from B2. Not tested with a real account deletion yet.

## Real B2 test (2026-12-03, function v10)
Job `selftest` (cron/server only, header `x-push-secret`; run it with `select private.call_edge('b2-backup', '{"job":"selftest"}'::jsonb);` and read `net._http_response`). Result: signed PUT, list, GET with equal bytes, oversize upload refused (403, the signed Content-Length works), delete, gone after delete: all passed. `cloud_backup_enabled` was switched on after this.
Found on the way: the secret `B2_ENDPOINT` had no `https://` and the names `B2_ENDPOINT` / `B2_REGION` had a hidden zero-width character. The function now accepts both. When convenient re-create those two secrets with clean names.

## Not tested
The app side, the cron cleanup against real queued deletes, and a real account deletion.
