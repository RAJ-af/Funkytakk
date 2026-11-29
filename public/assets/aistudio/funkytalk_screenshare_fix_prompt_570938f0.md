# FunkyTalk (Android) — Screen share crash + "Couldn't start" toast (Daily.co)

You are a senior Android engineer (Kotlin, Jetpack Compose, Supabase, Daily.co Android SDK). My project is attached. You built the host-only voice-room screen share (and the 1:1 chat voice calls). Both share a Daily helper. Do **not** touch the Agora code. Make **minimal, safe changes**.

## What I tested (OPPO, Android 15, release build)

1. In a voice room, as host, I tapped Share screen and picked **"Share one app"** in Android's screen-capture dialog → the app **crashed**.
2. When I picked **"Share entire screen"** → no crash, only a toast: **"Couldn't start. Try again"**.
3. The 1:1 voice call feature shows the same kind of toast ("Couldn't connect. Try again").

## Bug A — Crash in "one app" mode (client bug)

```
[CRASH] Uncaught(DefaultDispatcher-worker-13)   Screen: voice_room
android.app.ForegroundServiceStartNotAllowedException: startForegroundService() not allowed
due to mAllowStartForeground false: service com.funkytalk.app/com.example.service.ScreenShareForegroundService
  at android.content.ContextWrapper.startForegroundService
  at com.example.service.ScreenShareForegroundService$Companion.start
  at com.example.realtime.RoomScreenShareManager$startHostScreenShare$1.invokeSuspend   (runs on Dispatchers.IO/Default)
Suppressed: Compose coroutine context, Dispatchers.IO
```

### My diagnosis (verify in the code)

- With "one app", Android switches the user to the chosen app, so FunkyTalk is **in the background** when my coroutine calls `startForegroundService()`. Android 12+ blocks starting a foreground service from the background, and the exception is thrown on a worker thread and is not caught, so the app crashes.
- With "entire screen" the app stays in front, so the service starts, and the flow reaches the token call, where the next bug happens (Bug B).

### What to do

1. Start `ScreenShareForegroundService` **immediately inside the MediaProjection consent result callback** (the `ActivityResult` callback, on the main thread, while the activity is still resumed), **before any suspend / network work**. Do not start the service from a coroutine on `Dispatchers.IO/Default` after other awaits. Pass `resultCode` and the result `Intent` to the service.
2. In the service, call `startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)` first thing in `onStartCommand`, then get the `MediaProjection`. Check the manifest: `android:foregroundServiceType="mediaProjection"` and the `FOREGROUND_SERVICE_MEDIA_PROJECTION` permission (Android 14+). Follow Daily's current Android screen-share guide.
3. Wrap the service start in `try/catch` for `ForegroundServiceStartNotAllowedException` (and `SecurityException`). On failure: clean up, call `leave_screen_share` if a share was already created, and show a friendly toast. **Never crash.**
4. Make sure the "one app" flow works end to end: after the user picks an app, sharing starts and the notification with the **Stop** action shows. Tell me what the host sees and how they come back to FunkyTalk.
5. Every failure path must still end with `leave_screen_share`, leave Daily and stop the service (as in the original spec).

## Bug B — "Couldn't start / Couldn't connect. Try again" (probably server side)

In the original spec, three different server codes all show this same message: `daily_not_configured`, `daily_room_setup_failed`, `daily_token_failed`. Since **both** screen share and calls fail the same way, I suspect a shared Daily problem on the server (missing or wrong Daily secret / domain, or the Daily API call failing). I will check the Supabase edge function logs myself. Your job in the app:

1. **Log the real reason.** When `get-screenshare-token`, `start-call` or `call-token` fails, add a breadcrumb to the existing diagnostics: `[RPC] <function> failed (HTTP <status>, error=<code>)`. Use the JSON `error` code from the response body. **Never log tokens, URLs with tokens, or the JWT.**
2. If the failure is not a JSON error response (timeout, offline, parsing error, Daily SDK join error), log that too, with a different label (`[DAILY] join failed (<exception class>)`).
3. Keep the friendly toast, but make sure it appears once, and that the screen share / call UI goes back to a clean state (no stuck "Starting..." screen, no leftover service or notification).
4. Use the same safe network wrapper and offline handling as the rest of the app (no uncaught `IOException`).
5. Tell me which exact request / response field you read the error code from, so I can compare it with the Supabase logs.

## Rules for your answer

- Do not change the UI design or the Agora code. Keep changes small.
- Show the **complete updated file** (or a clear diff with file path) for every changed file, with one or two simple lines of explanation each. I write Hinglish, so keep it simple.
- If you need a file you do not have, list exactly which ones instead of guessing.

## Test checklist (give me this at the end)

1. Screen share, **one app** mode → no crash, share starts, viewer can watch, Stop works from the notification and from the room.
2. Screen share, **entire screen** mode → same.
3. Deny the capture permission → clean state, no crash, no stuck service.
4. Put the app in the background right after granting → no crash.
5. Turn the server flag off or break the token call → toast appears once, the diagnostics report shows `[RPC] ... error=<code>`.
6. Same error visibility for the 1:1 voice call flow.

## Files I am attaching

- `RoomScreenShareManager`, `ScreenShareForegroundService`, the room screen composable / ViewModel
- The shared Daily helper and the 1:1 call code (start-call / call-token callers)
- `AndroidManifest.xml`, `build.gradle.kts`
- The original prompts: `2026-11-27-room-screen-share.md`, `2026-11-28-chat-voice-calls.md`
