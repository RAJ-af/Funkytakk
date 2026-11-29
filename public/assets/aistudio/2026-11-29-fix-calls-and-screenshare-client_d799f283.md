# Gemini prompt: fix 4 client problems found in the first call and screen-share test

Copy everything below the line into Gemini (the same chat that built calls and screen share). The backend is fine; these are app-side problems seen in the Error Finder breadcrumbs and screenshots.

---

I tested calls and screen share on a real phone (Oppo, Android 15, app v0.9.0-beta2). Here is what the breadcrumbs showed and what I need fixed.

## 1. Screen share: Daily join fails (app bug)
Breadcrumb (twice, at 20:01:10 and 20:01:34):
`[DAILY] join failed (RequestError(msg=Invalid client settings: JsonApiError { message: "`sendSettings ...`
The server side worked: `get-screenshare-token` returned 200 with a valid room and token both times. The Daily SDK rejects the **client settings the app passes at join**, specifically the `sendSettings` part (the screen video send/publishing settings).

Please:
1. Find where the app builds the client settings / publishing settings for `join` (screen video, camera, microphone).
2. **Join with the simplest valid settings first**: camera OFF, microphone OFF, no custom `sendSettings` or screen publishing settings at join.
3. **After** the join succeeds, apply the screen publishing settings (Daily's `ScreenVideoPublishingSettingsUpdate` and its send settings), using only values that exist in the **current Daily Android reference** (a preset or one valid encoding; do not invent field names or values; remember Daily's advice to send only ONE screen-video layer). Target about 720p and 15 fps if the SDK allows it.
4. Wrap step 3 in try/catch. If it fails, log the exact Daily error and **continue the share with default settings** (do not abort the join).
5. For **voice calls** (audio only) pass no `sendSettings` or publishing settings at all.
6. Keep calling `leave_screen_share` on every failure path (it already works: both failed attempts were closed correctly after 3 seconds).

## 2. Calls: "Couldn't connect" because the request timed out
Breadcrumb at 20:03:40: `[RPC] start-call failed (SocketTimeoutException)`. The server needed 3 to 8 seconds for this function because every call woke a cold server instance (I have already made the server much faster and it now answers as soon as the call exists). But the app should also be patient:
1. Use at least **10 s connect timeout and 25 s read/call timeout** for the Edge Function requests `start-call`, `call-token` and `get-screenshare-token` (a cold start can take a few seconds).
2. While waiting, show "Calling..." / "Connecting..." instead of failing quickly.
3. If a request still times out, **do not treat the call as failed blindly**: call `get_active_call()` once; if it returns a ringing call, continue as normal; if it returns null, show the error.

## 3. Better breadcrumbs
The breadcrumbs only show the exception class. For failed Edge Function requests also log the **HTTP status and the server `error` code** from the JSON body (for example `calls_disabled`, `no_conversation`, `daily_token_failed`). Never log tokens.

## 4. Wrong privacy text in the chat screen (important)
The chat banner says: "Messages and calls are end-to-end encrypted. No one outside of this chat can read or listen to them."
**Calls are not end-to-end encrypted** (the audio goes through Daily's servers). Change the text to talk about **messages only**, for example: "Messages are end-to-end encrypted. No one outside of this chat can read them." Search the whole app (strings, Compose texts, onboarding, settings, store descriptions in the repo) for any other place that says calls are end-to-end encrypted and fix it too.

## When done, give me
1. List of files changed.
2. For problem 1: which exact setting was invalid, and what you changed.
3. A short re-test checklist for two phones (host screen share and viewer; call start, answer, hang up).
4. Anything you were not sure about.
