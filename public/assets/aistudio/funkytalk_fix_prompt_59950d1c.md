# FunkyTalk (Android) — Fix 2 production bugs + stickers "Coming soon"

You are a senior Android engineer (Kotlin, Jetpack Compose, OkHttp, Supabase). I am attaching my project files. Read them first, then fix the two bugs and do the small stickers change below with **minimal, safe changes**.

## App context

- App: **FunkyTalk**, a language exchange app with voice rooms, chat, gifts and coins.
- Version: `0.9.0-beta1`, release build (R8 on, so most stack frames show `r8-map-id-...`).
- UI: Kotlin + Jetpack Compose. Animations: `lottie-compose`.
- Backend: Supabase (custom `SupabaseClient` with an OkHttp `authRetryInterceptor`), edge functions, Firebase (push), Appwrite, Cloudinary. All on free tiers.
- Test devices (both OPPO / ColorOS, aggressive background restrictions):
  - **er1**: OPPO CPH2757, Android 16 (SDK 36), network timeout bug.
  - **err2**: OPPO CPH2565, Android 15 (SDK 35), Lottie crash.
- I am in New Delhi, India. Backend is in India, so distance is **not** the problem.

---

## Bug 1 — App shows no data / errors after opening from a push notification (er1)

### Symptoms (from me, the developer)

- Another user sends a message, I get a push notification, I open the app, and **nothing loads** (empty screens, no data, sometimes errors).
- If I **force stop** the app and reopen it, everything works normally.
- It mostly happens when 2 users are using the app at the same time (the other user's actions trigger pushes, so the app is often in the background).

### Diagnostic report (trimmed)

```
App Version: 0.9.0-beta1 (1)   Device: OPPO CPH2757 (Android 16, SDK 36)   Screen: home

#3 [ERROR] 19:05:55 UTC  Source: RoomVoiceToken
java.net.SocketTimeoutException: timeout
  at okhttp3.internal.http2.Http2Stream$StreamTimeout...
  at okhttp3.internal.http2.Http2ExchangeCodec...
  at okhttp3.internal.http.CallServerInterceptor.intercept
  at okhttp3.internal.http.RetryAndFollowUpInterceptor.intercept
  at com.example.SupabaseClient.authRetryInterceptor$lambda$0
  at okhttp3.internal.connection.RealCall$AsyncCall.run

#2 [CRASH] 19:06:06 UTC  Source: Uncaught(main)  Message: timeout
#1 [CRASH] 19:06:09 UTC  Source: Uncaught(main)  Message: timeout
(same SocketTimeoutException stack as above; Suppressed: Compose coroutine context
 AndroidUiDispatcher / BroadcastFrameClock / MotionDurationScaleImpl)
```

### My diagnosis (verify it against the code)

1. The app was in the background, so OkHttp's **pooled HTTP/2 connection went stale** (dead socket). On resume, all requests reuse it and hang until the read timeout, so everything fails at once. A force stop creates a new process and a new connection, which is why it then works.
2. The `SocketTimeoutException` is **not caught** inside a coroutine launched from Compose (`Uncaught(main)`), so the whole app crashes instead of showing a retry state.
3. After a push-open, the home screen and realtime subscriptions are not refreshed or reconnected.

### What to do

1. **Harden the OkHttp client** (in `SupabaseClient` and any other client used for edge functions such as `RoomVoiceToken`):
   - `pingInterval(15s)`, sensible `connectTimeout` / `readTimeout` / `callTimeout`, `retryOnConnectionFailure(true)`.
   - Evict the connection pool (`connectionPool.evictAll()`) when the app returns to the foreground (use `ProcessLifecycleOwner` / `Lifecycle.Event.ON_START`) and when the network changes (`ConnectivityManager.NetworkCallback`, `onAvailable` / `onLost`).
2. **Retry**: add a small retry with backoff (e.g. 2 retries, 500ms then 1500ms) for **idempotent GET** requests only. Do not auto-retry POST/PATCH unless it is safe.
3. **Never crash on network errors**: wrap every network call in `try/catch` (catch `IOException` / `SocketTimeoutException`, **rethrow `CancellationException`**). Convert failures into a UI state (Loading / Error with a Retry button) instead of an uncaught exception. Add a `CoroutineExceptionHandler` to the top-level scopes as a last safety net.
4. **Refresh on resume and on push-open**: when the app comes to the foreground or is opened from a notification, refetch the home data and chat list, and reconnect Supabase Realtime channels (check the channel status and resubscribe if it is not `SUBSCRIBED`).
5. **Auth refresh safety**: review `authRetryInterceptor`. Make sure the token refresh is **single-flight** (one refresh at a time, guarded by a mutex or synchronized block), so parallel requests do not all refresh at once, and that it cannot block forever. Make sure a timeout during refresh does not clear the session.
6. **Push handling**: check the FCM service. It must not leave the app in a half-initialised state when the process was alive but frozen.
7. Tell me if any Supabase / edge function setting is also worth checking (for example `RoomVoiceToken` cold start or timeout), but do not change the backend unless I ask.

---

## Bug 2 — Crash on the home screen: Lottie NullPointerException (err2)

### Diagnostic report (trimmed)

```
App Version: 0.9.0-beta1 (1)   Device: OPPO CPH2565 (Android 15, SDK 35)   Screen: home

#1 [CRASH] 19:23:42 UTC  Uptime: 494647ms (about 8 min after launch)
#2 [CRASH] 17:43:08 UTC  Uptime: 311618ms (about 5 min after launch)

java.lang.NullPointerException: Attempt to invoke virtual method
'com.airbnb.lottie.animation.keyframe.FloatKeyframeAnimation
 com.airbnb.lottie.model.animatable.AnimatableFloatValue.createAnimation()' on a null object reference
  at com.airbnb.lottie.animation.content.PolystarContent.<init>
  at com.airbnb.lottie.model.content.PolystarShape.toContent
  at com.airbnb.lottie.animation.content.ContentGroup.contentsFromModels
  at com.airbnb.lottie.animation.content.ContentGroup.<init>
  at com.airbnb.lottie.model.content.ShapeGroup.toContent
  at com.airbnb.lottie.model.layer.ShapeLayer.<init>
  at com.airbnb.lottie.model.layer.BaseLayer.forModel
  at com.airbnb.lottie.model.layer.CompositionLayer.<init>
  at com.airbnb.lottie.LottieDrawable.buildCompositionLayer
  at com.airbnb.lottie.LottieDrawable.setComposition
  at com.airbnb.lottie.compose.LottieAnimationKt$LottieAnimation$2.invoke
  ... Compose draw pipeline (DrawBackgroundModifier, BorderModifierNode, RippleNode) ...
```

(The report was cut at 20,000 characters, but both crashes start with the same trace.)

### My diagnosis (verify it)

One of the Lottie JSON animations has a **polystar** shape (`"ty":"sr"`, a star or polygon) with a missing property (for example inner radius / inner roundness / outer roundness), so `PolystarContent` gets a null value when the composition is built at draw time. It crashes only when that animation is shown (roughly 5-8 min into the session, so probably a gift / coin / reward / celebration animation on the home screen).

### What to do

1. Search all Lottie files (`res/raw`, `assets`, and any remote Lottie URLs the app loads) for `"ty":"sr"`.
2. Find **which animation** is used on the home screen and fits this crash, and tell me the file name and why (which polystar property is missing or null).
3. Give me a fix for that JSON (or a small Python / Kotlin script that finds and repairs polystar shapes with missing fields, for example by adding the missing property with a safe default, or by converting the shape). If it cannot be repaired safely, tell me exactly how to re-export it (LottieFiles or After Effects: convert the star to a normal shape path / "Convert to Bezier path", no polystar).
4. Update `lottie-compose` to the latest stable version if it helps, and show the Gradle change.
5. Add a safety net so one bad animation can never crash the app again: for example validate or pre-parse remote or local compositions with `LottieCompositionFactory` (and its failure listener) before showing them, and fall back to a static icon or nothing if loading fails.

---

## Task 3 — Stickers: show "Coming soon" for now (small UI change)

I will add stickers later using the KLIPY API through a Supabase edge function (the API key will stay on the server, never in the app). That backend is not ready, so for now the sticker feature must show **"Coming soon"**.

1. Find **every place** where stickers appear in the app (chat input sticker button/tab, custom FunkyTalk keyboard sticker tab, comments, any sticker store or sticker pack screen).
2. Do **not** delete the sticker code. Put it behind **one single flag**, for example `const val STICKERS_ENABLED = false` (or a field in `BuildConfig` / a small `FeatureFlags` object), so I can turn it on later by changing one value.
3. While the flag is `false`:
   - No sticker network calls, no KLIPY calls and no API key anywhere in the app.
   - Tapping the sticker button/tab shows a small, friendly **"Coming soon"** state (a chip or a bottom sheet) in the existing yellow Gen Z style. It must never crash and never show an empty or broken list.
4. Keep the sticker data layer behind a small interface (for example `StickerRepository`) so I can plug in the KLIPY edge function later without touching the UI. Do not build the KLIPY integration now.

---

## Rules for your answer

- Do **not** change the UI design, colors, layout or copy. Only fix the bugs.
- Keep changes small. Prefer editing existing functions over rewriting files.
- For every file you change, show the **complete updated file** (or a clear diff with file path), not vague snippets.
- Explain each change in one or two simple lines. I write Hinglish, so keep the explanations simple.
- If you need a file you do not have (for example `SupabaseClient.kt`, the Home screen / ViewModel, the FCM service, `build.gradle.kts`, a Lottie JSON), **list exactly which files you need** instead of guessing.
- Do not add new libraries unless truly necessary, and tell me if you do.
- At the end, give me a short **test checklist**: (1) background the app 5+ min, send a push from a second device, open from the notification and confirm data loads without force stop; (2) toggle airplane mode / Wi-Fi to mobile data and back; (3) show the animation that crashed and confirm there is no crash; (4) tap every sticker entry point and confirm it shows "Coming soon" with no crash and no network call.

## Files I am attaching

- `SupabaseClient.kt` and any OkHttp / Retrofit / Ktor setup
- Home screen composable and its ViewModel
- FCM / push notification service
- Application class
- `build.gradle.kts` (app + version catalog)
- All Lottie JSON files used in the app
- Files that contain the sticker UI (chat input, keyboard sticker tab, comments)
- `er1.md` and `err2.md` (full diagnostic reports)
