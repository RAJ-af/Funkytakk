# Account ban + device ban (Android) — 2026-12-21
Backend is live (migration `20261221_account_and_device_ban.sql`). Do not change it. All enforcement flags are OFF,
so build and test freely; nothing blocks anybody until the owner turns flags on. English text only.

## Part A: send device signals (every user)
1. Build 3 signals, each a lowercase SHA-256 hex string (64 chars) of the raw value:
   - `widevine_id`: `MediaDrm(UUID edef8ba9-79d6-4ace-a3c8-27dcd51d21ed)` property `deviceUniqueId` (Base64/bytes -> SHA-256). Skip if it fails.
   - `android_id`: `Settings.Secure.ANDROID_ID`. Skip if null.
   - `device_key`: a random UUID created once and stored in EncryptedSharedPreferences/Keystore-protected storage. (Changes on reinstall.)
   Never send raw values and never log them.
2. `meta` object (all optional): `brand`, `model`, `os_version`, `app_version`, `is_emulator` (bool), `is_cloned` (bool), `sig_mismatch` (bool).
   - `is_emulator`: Build.FINGERPRINT/MODEL/MANUFACTURER/HARDWARE/PRODUCT contain generic, emulator, goldfish, ranchu, sdk_gphone, Genymotion, etc.
   - `is_cloned`: app runs under a non-owner user id (Process.myUserHandle() != owner) or the data dir path is not `/data/user/0/<package>` or the package name differs from the expected one.
   - `sig_mismatch`: SHA-256 of our signing certificate != the expected release value (a BuildConfig constant; ignore it in debug builds).
3. After every successful login AND once on app start (and then at most once a day) call
   `register_device_signals(p_signals = {widevine_id, android_id, device_key}, p_meta = {...})`.
   It returns `{allowed, blocked, would_block, scope, reason, expires_at, ...}`.
   - `allowed == false`: sign out (Firebase + Supabase), clear local session, show the Ban screen (Part B), do not retry.
   - `would_block == true` but `allowed == true`: do nothing visible (observe mode).
4. Also add `signals` and `meta` (same objects) to the JSON body of the existing request to the `verify-firebase-token` Edge Function.
   The function ignores unknown fields today and will use them in a later stage.
5. Handle the new login error responses (HTTP 403, JSON `error` = `account_banned` or `device_banned`, plus `reason`, `expires_at`)
   as FINAL: show the Ban screen, never retry in a loop (503 `session_mint_failed` is the only retryable one).
6. On app start also call `get_my_ban_status()`; if `account_banned` is true, show the Ban screen and sign out.

## Part B: Ban screen (full screen, minimal, no back navigation)
- Title: "Account suspended" (temporary) or "Account banned" (permanent). For `device_banned` or `scope = device`: "This device is banned".
- Text: the `reason` if present; "Until <local date and time>" if `expires_at` is set, otherwise "This ban is permanent."
- A "Contact support" button that opens an email to the support address (put the address in one constant; ask the owner for it).
- Nothing else is tappable except closing the app. Make sure the user cannot reach any other screen while this state is active.

## Part C: Admin ban UI (Moderation Center, admin/superadmin only)
- On a user's profile / report screen add "Ban user". Dialog:
  - Duration picker: 1 week (168), 2 weeks (336), 1 month (720), 3 months (2160), 6 months (4320), 1 year (8760), Permanent (send null). Values are HOURS.
  - Reason (optional text).
  - Toggle "Ban account" (default ON) and toggle "Also ban this device" (default ON). At least one must stay on.
  - Button "Ban" -> `admin_ban_user(p_target_user_id, p_duration_hours, p_reason, p_ban_account, p_ban_device)`.
- Read the result and tell the admin the truth:
  - `account_ban_enforced == false` -> "Ban saved, but ban enforcement is not switched on yet."
  - `no_device_signals_recorded == true` -> "No device recorded for this user yet, only the account was banned."
  - otherwise "Banned until <expires_at>" or "Permanently banned".
- Errors (message text): `admin_required`, `cannot_ban_self`, `cannot_ban_admin`, `nothing_to_ban`, `target_user_not_found`,
  `duration_must_be_1_to_87600_hours_or_null_for_permanent`. Show a short plain message for each.
- New tab "Bans" in the Moderation Center: list from `admin_list_bans()` (name, @username, reason, since, until or "Permanent",
  a "Device" chip) with an "Unban" button -> `admin_unban_user(p_target_user_id)` after a confirmation.

## Report back
Which files read the device ids, where login is called, and how the Ban screen is blocked from back navigation.
