# FunkyTalk (Android) — Offline handling + crash on reopening without internet

You are a senior Android engineer (Kotlin, Jetpack Compose, OkHttp, Supabase). My project is attached. You already fixed stale connections, timeouts and the Lottie crash in the previous round. This is a **follow-up**: the offline case is still broken. Make **minimal, safe changes**.

## What I tested (OPPO CPH2565, Android 15, release build 0.9.0-beta1)

1. Opened the app, put it in the background, then **turned the internet fully off**.
2. When I came back, the app looked **normal**. There was **no "No internet connection" popup**. Only on the **Moments** page a toast "something wrong" appeared.
3. I swiped the app away from Recents and reopened it **while still offline** → the app **crashed straight away**.

## Diagnostic report (err3, trimmed)

```
App Version: 0.9.0-beta1 (1)   Device: OPPO CPH2565 (Android 15, SDK 35)   Screen: home

#3 [ERROR] 20:08:33 UTC  Source: DeletionStatusCheck  Thread: DefaultDispatcher-worker
java.net.UnknownHostException: Unable to resolve host "<project>.supabase.co": No address associated with hostname
  at okhttp3.Dns$Companion$DnsSystem ... ConnectInterceptor ... RetryAndFollowUpInterceptor
  at com.example.SupabaseClient.authRetryInterceptor$lambda$0
  at okhttp3.internal.connection.RealCall$AsyncCall.run

#2 [CRASH] 20:08:38 UTC  Source: Uncaught(main)  Thread: main  Uptime: 58454ms
#1 [CRASH] 20:08:41 UTC  Source: Uncaught(main)  Thread: main  Uptime: 61476ms
Both: java.net.UnknownHostException (same stack as above)
Suppressed: Compose coroutine context (AndroidUiDispatcher / BroadcastFrameClock / MotionDurationScaleImpl)
```

## My diagnosis (verify against the code)

1. **Offline is not handled as a state.** The app has no connectivity monitor, so nothing shows a "No internet" popup or banner.
2. Some network calls launched from Compose / startup are **still not wrapped** (the crashes are `Uncaught(main)` with the Compose coroutine context suppressed). `UnknownHostException` is an `IOException`, so a call site that is missed crashes the app. `DeletionStatusCheck` already catches and logs it, but other startup calls do not.
3. Generic toasts like "something wrong" hide the real reason (offline vs server error).

## New evidence — second report (offline crash loop)

I tested again with the internet off and sent a new report (build still `0.9.0-beta1 (1)`, no `[NET]` breadcrumbs). What it shows:

- **Crash loop while offline.** Every cold start crashes **twice, about 3 seconds apart**, at roughly **6.5s and 9.5s after launch**. I reopened it 3 times and got the same pattern each time (09:28:45/48, 09:29:01/04, 09:29:17/20 UTC). All of them are `java.net.UnknownHostException` (`Uncaught(main)`, Compose coroutine context suppressed).
- `DeletionStatusCheck` (on splash and on home, about 0.5s and 2.5s after launch) now fails as a plain **[ERROR], not a crash**, so the try/catch there works.
- The last launch, after the internet came back, was normal. A failed Moments call was only logged as `[RPC] MomentsFeed failed (HTTP -1)` and did not crash. So the `[RPC]` wrapper works.
- The calls that crash have **no `[RPC]` breadcrumb**, so they are **outside the wrapper**. They start 4-6 seconds after the home screen appears (two different call sites, or one call retried after about 3s). The stack frames are obfuscated by R8, so I cannot see which calls they are.

Extra instructions because of this:

- Find every network call that starts on the home screen after splash (feed, presence, unread counts, wallet / coins, gifts, room list, push token registration, realtime subscribe, `RoomVoiceToken`, and so on) and route **all of them** through the same safe wrapper that Moments already uses.
- Every wrapped call must write a breadcrumb with its **own name** (`[RPC] <name> failed (<reason>)`), so the next report shows exactly which call failed.
- Make sure no loop or `delay`-based retry can run forever while offline (back off, and pause while offline until the connectivity monitor says online).
- Keep the R8 mapping file for release builds, and add `-keepattributes SourceFile,LineNumberTable` so future reports show real class and line names.

## Tasks

1. **Find all uncaught network paths.** Search the whole project for network calls that can run without a `try/catch`: startup / splash / home checks (`DeletionStatusCheck`, session / auth check, push token registration, `RoomVoiceToken`), Moments, chat, store, profile. List them, then fix them at the root with **one central helper** (for example `safeApiCall { }` returning a sealed `Result`) that catches `IOException` (`UnknownHostException`, `SocketTimeoutException`, `ConnectException`, `SSLException`) and auth/HTTP errors, and **always rethrows `CancellationException`**. Use it everywhere.
2. **Safety net, without hiding real bugs.** Add a `CoroutineExceptionHandler` to every scope (ViewModel scopes, `rememberCoroutineScope`, Application scope) that handles **only network-type exceptions** (log + UI error state). Other exceptions must still crash so I can see real bugs.
3. **Global connectivity monitor.** Use `ConnectivityManager.registerDefaultNetworkCallback` and check `NET_CAPABILITY_INTERNET` + `NET_CAPABILITY_VALIDATED`. Expose a `StateFlow<Boolean>` (online / offline), with a small debounce (about 1s) so quick flapping does not spam the UI.
4. **Offline popup / banner.** When offline, show a clear "No internet connection" message in the existing yellow Gen Z style (a top banner or small popup that does not block the app). It disappears by itself when internet is back. When internet returns: refetch the current screen's data, reconnect Supabase Realtime, and evict the OkHttp connection pool (reuse what you built in the last round).
5. **Cold start while offline must never crash.** Startup checks (session check, `DeletionStatusCheck`, etc.) must treat a network failure as "unknown, try again later". It must **never** be treated as "user is logged out", "account deleted" or "session invalid", and it must **never clear the saved session**. The app should open normally, show cached data if there is any (or an offline empty state with a **Retry** button), and load properly once internet is back.
6. **Better error messages.** Replace the generic "something wrong" toast (especially on Moments) with: offline → "No internet connection"; server / other → "Something went wrong. Tap to retry" with a Retry action. Do not show repeated toasts for the same failure.
7. **Diagnostics.** Add breadcrumbs to the existing diagnostic report for connectivity changes (`[NET] offline` / `[NET] online`) and for screen load failures. Also show a clear build identifier in the report (for example bump `versionName` to `0.9.0-beta2` and include `versionCode`) so I can tell which build a report came from.

## Rules for your answer

- Do **not** change UI design, colors, layout or copy, except for the new offline banner / popup and the retry states.
- Keep changes small and show the **complete updated file** (or a clear diff with file path) for every changed file.
- Explain each change in one or two simple lines. I write Hinglish, so keep it simple.
- If you need a file you do not have, **list exactly which files you need** instead of guessing.
- Do not add new libraries unless truly necessary, and tell me if you do.

## Test checklist (give me this at the end)

1. App open on Moments → turn internet off → offline banner appears; no crash; error state has a Retry button.
2. Internet back on → banner disappears; Moments reloads; no force stop needed.
3. Swipe the app from Recents **while offline** → reopen → no crash; app opens in offline state.
4. Cold start offline, then turn internet on → the app recovers by itself, and I am still logged in (session not cleared).
5. Wi-Fi off but mobile data on (and the reverse) → app keeps working.
6. Airplane mode on / off several times quickly → no crash, no repeated toast spam.

## Files I am attaching

- `err3.md` (full diagnostic report)
- `SupabaseClient.kt` and the OkHttp setup
- Application class and the startup / splash flow (including `DeletionStatusCheck`)
- Home screen + ViewModel, Moments screen + ViewModel
- Any other ViewModel or screen that makes network calls
