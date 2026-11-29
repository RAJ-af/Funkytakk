# Gemini prompt: 1:1 voice calls inside chat (Android client)

Copy everything below the line into Gemini. The backend is DONE and deployed. This prompt is only for the app.

---

You are helping on **Funkytalk**, a native Android app (Kotlin, Jetpack Compose, Material 3, minSdk 30). Backend = Supabase (project `dulpqochkxtamqztauea`). Chats are end-to-end encrypted on the device. Voice rooms use Agora; **do not touch the Agora code**.

## What I want
A **1:1 voice call** button inside a chat. Call audio travels over **Daily.co** (audio only). If the app already has a Daily module for screen share, reuse it; if not, create one shared Daily helper that both features can use.

## Rules that matter (never break these)
- **No recording, no transcript** in V1. Never record call audio. Never write "end-to-end encrypted" anywhere on the call UI (calls go through Daily's servers).
- **Nobody joins Daily until the callee accepts.** Ringing is done with Supabase Realtime + a push. This keeps missed calls at 0 Daily minutes.
- **Every exit path must call `end_call`** (hang up, app killed, error, screen closed, 45 s no answer). That is what stops the minute counter.
- Don't create a new Supabase client or auth flow. Never log tokens. Keep it light for a low-end Galaxy M02.
- Feature flag: read `calls_enabled` with the existing `get_app_flags()` RPC. If false or missing, hide the call button.

## Backend you can call

### Edge Function `start-call` (POST, normal user JWT)
Body: `{ "callee_id": "<uuid>" }` -> `{ "call_id": "uuid", "ring_seconds": 45, "pushed": 1 }`

### Edge Function `call-token` (POST, normal user JWT)
- Callee accepts: `{ "call_id": "...", "action": "answer" }`
- Caller joins after being accepted (or a side reconnects): `{ "call_id": "...", "action": "join" }`

Success: `{ "provider":"DAILY", "call_id", "is_caller", "other_user_id", "daily_room_name", "room_url", "domain", "token", "heartbeat_seconds": 20 }`

### Error responses: `{ "error": "<code>" }`
| code | show |
|---|---|
| calls_disabled | hide the feature |
| no_conversation | "You can only call people you chat with" |
| user_unavailable | "This person can't be called right now" (never say blocked) |
| user_restricted | "Calls are not available for your account" |
| already_in_call | "You're already in a call" |
| callee_busy | "They're on another call" |
| rate_limited | "Too many calls, try again in a few minutes" |
| daily_quota_reached | "Calls are resting for now, try later" |
| call_ended | close the call screen quietly |
| call_not_found / unauthenticated | existing generic handling |
| daily_not_configured / daily_room_setup_failed / daily_token_failed | "Couldn't connect. Try again" |

### Direct RPCs (Supabase, signed-in user)
- `end_call(p_call_id uuid)`: caller cancels while ringing, callee declines while ringing, either hangs up in a call. Returns `{status}`.
- `call_heartbeat(p_call_id uuid)`: every **20 s** while in a call. Returns `{status}`. If status is not `accepted`, leave Daily and close.
- `get_active_call()`: returns `null` or `{ call_id, status ('ringing'|'accepted'), is_caller, created_at, answered_at, other_user_id, other_name, other_avatar_url, other_country_code }`. Call it when the app starts or opens from a call push.
- `report_call(p_call_id uuid, p_category text, p_reason text)`: reports the OTHER person. Use the same categories as the existing report screen.
- Existing `block_user` for Block.

### Table `dm_calls` (read-only, Realtime enabled, RLS: only the two people in the call)
Columns: `id, caller_id, callee_id, status ('ringing','accepted','declined','missed','cancelled','ended','failed'), created_at, answered_at, ended_at, end_reason`.
Use Realtime `postgres_changes` on this table for **my** calls (`caller_id = me` or `callee_id = me`).

## Flows

### Caller
1. Call icon in the chat header (only if flag on). Ask RECORD_AUDIO permission first if needed.
2. Call `start-call`. Show **Calling...** screen with Cancel.
3. Watch the row via Realtime: `accepted` -> call `call-token {action:"join"}` -> join Daily audio -> **Connected** screen. `declined / missed / failed / cancelled` -> close with a short message ("Declined", "No answer").
4. Client timer: if still `ringing` after 45 s, call `end_call` and show "No answer".
5. Cancel button -> `end_call`.

### Callee (app open)
Realtime shows a row with `callee_id = me, status = 'ringing'` -> full-screen **Incoming call** UI (name, avatar, flag, Accept / Decline). Ringtone and vibration while it shows. Accept -> `call-token {action:"answer"}` -> join Daily. Decline -> `end_call`. Stop everything after 45 s.

### Callee (app closed or in background)
The server sends a **data-only, high-priority FCM message**: `{ type:"call", call_id, caller_id, caller_name, ring_seconds }`.
- In `FirebaseMessagingService.onMessageReceived`, if `type == "call"`: build a **full-screen-intent notification** on a new high-importance channel `calls` (category call, Accept and Decline actions, `setTimeoutAfter(45000)` so it disappears when the ring ends). Tapping or the full-screen intent opens the Incoming call UI. Ignore messages older than 45 s.
- On opening, call `get_active_call()` to confirm the call is still ringing; if it is `null`, just close.
- Follow the current Android rules for full-screen intents and the foreground service type for voice calls (Android 14/15). Pick the simplest option that is allowed and tell me which one you chose.

### In a call
- Join Daily using `room_url` + `token`: **microphone ON, camera OFF**, no video at all. Do NOT use Daily for anything else.
- Heartbeat every 20 s.
- Run a **foreground service** with an ongoing notification ("Funkytalk call", Hang up action) so audio keeps working in the background.
- Back arrow does NOT end the call: it shrinks the call to a green **Return to call** bar at the top of the app.
- Hang up -> `end_call`, leave Daily, stop service. Do the same if Daily disconnects for more than 20 s, or the other side ends (status changes).
- Audio: voice-communication audio mode, speaker toggle, route to Bluetooth if connected, audio focus handled properly.
- Set `FLAG_SECURE` on the call screen (blocks screenshots and screen recording of the screen). Tell me honestly what this does NOT protect against.

## Call screen UI (from my mockup, with changes)
Dark screen, big round avatar with the country flag badge, name, timer with the small waveform icon, red hang-up button.
Bottom bar: **Speaker, Mute, More (three dots), End**.
- **No Record button. No Add person button.**
- **More** menu: **Report** and **Block**. Report calls `report_call`.
- Mute: when muted the button changes colour and a small "Muted" label shows.
- Status text under the name: Calling... / Ringing... / Connecting... / Reconnecting... / Call ended.
- **Speaking glow:** when the other person talks, a soft ripple/glow animates around the avatar (use Daily's active-speaker or audio-level event). Keep it light.
- Don't copy the iPhone status bar or the white bottom bar from the mockup; this is Android.
- Placeholder in the layout for a future "Notes" button, but do not build it now.

## When done, give me
1. List of files changed or added.
2. How you checked the full-screen-intent and foreground-service rules.
3. A two-phone test checklist: normal call, decline, no answer (45 s), caller cancels, callee app killed (push rings), hang up from each side, kill the app mid-call, background the app mid-call, mute and speaker, report and block from a call, flag turned off.
4. Anything you were not sure about.

## Do NOT build now
Transcript, recording, group calls, video calls, call history screen.
