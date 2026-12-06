# Gemini prompt: Cloud Backup restore does not work (diagnose first, then fix)

Problem: after a fresh sign-in the Backblaze cloud backup is NOT restored automatically, and entering the backup password manually does not restore it either. Backing up works (the files are in B2).

## What I verified on the server (do not change the server)
- The backup exists in B2: 1 `manifest.enc` (3091 bytes), 1 chat chunk, 2 images, 1 audio, 1 video, all uploaded correctly.
- During my restore attempts the app DID reach the server: `GET list-backups` answered 200 (3 times) and `POST download-url` answered 200, but only ONE download URL was requested per attempt (the manifest). No chat chunk and no media file was ever requested.
- So the failure happens inside the app, right after the manifest download starts: the manifest download itself, its decryption, or reading it. Nothing is wrong with the URLs the server gives.

## PART 1: diagnose (change nothing except logging), then report
Find the restore code path and answer each question with the file and line:

1. **Which HTTP client downloads from B2?** The B2 URL is a presigned URL: it already contains its own signature. If the request goes through the shared OkHttp client that adds `Authorization: Bearer <supabase token>` (or any other auth header or an `apikey` header), B2 refuses it with a 400 ("only one auth mechanism allowed"). The B2 download and upload must use a SEPARATE OkHttp client with NO auth interceptor and no extra headers, and the URL must be used exactly as given (never re-encoded, trimmed or rebuilt from parts).
2. **Is the HTTP status checked?** A non-200 answer must be an error. Right now it may be written to the temp file and fed to the decryptor.
3. **Is the downloaded size equal to the `size` from `list-backups`?** (3091 bytes for the manifest.)
4. **Decryption must work from the password alone on a fresh install.** Check what the backup side and the restore side each use: the key derivation (algorithm, iterations, salt), AES mode, IV/nonce, associated data, and the password text handling (trim, Unicode normalisation, which password: the backup password or the vault password?). The classic bug: the salt or a random key is saved only locally on the old install (or in the Android Keystore), so a new install cannot rebuild the key. The salt must be stored inside the encrypted file header or in the manifest header, never only on the device.
5. **Is the manifest uploaded LAST?** Server data shows the manifest was created BEFORE the chat chunk and media files. It must be uploaded last, after everything else succeeded.
6. **Why does nothing start automatically?** After sign-in on a device with no local chats, the app should call `list-backups` once; if it contains `manifest.enc`, show the "Restore your chats" screen that asks for the backup password. Find the condition that currently blocks this (feature flag `cloud_backup_enabled`, an old Google Drive check, "already onboarded", etc.).
7. **Manifest reading:** which fields does the restore expect, and does the backup side write exactly those names, types and version?

Add TEMPORARY safe logging at each restore step: step name, HTTP status code, the B2 error `<Code>` from the XML body if any, bytes downloaded versus the listed size, and the exception class and message. NEVER log URLs, passwords, keys or message text.

Stop after the report and show me: the failing step, the evidence (log lines), and the proposed fix. Do not fix yet.

## PART 2: fix (only after I approve the report)
- Use the separate B2 client for every B2 call (see 1).
- Make every restore step report a clear error to the user: `Download failed (<status>)`, `Wrong password or damaged backup`, `Backup format not supported`. Keep the password field open on a wrong password so I can retry; never delete anything on failure.
- Add a round-trip unit test: encrypt a sample message file with the backup code, then decrypt it with the restore code in a fresh test using ONLY the password, no stored state. It must pass.
- Auto-offer on a new install: after sign-in with no local chats, call `list-backups`; if a `manifest.enc` exists show "Restore your chats?" with a password field. The restore itself starts when the password is correct (the password is always required, restore cannot be silent). Show progress per chat. Media is downloaded when opened.
- Upload the manifest last on every backup run.

## Rules
- English texts only. Do not touch login, E2EE, the vault or the server.
- Compile (`assembleDebug`) and tell me what is not tested on a real phone.
