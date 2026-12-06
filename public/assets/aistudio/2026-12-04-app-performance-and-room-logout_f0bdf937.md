# Gemini prompt: app freezes / chat loads slowly / logout leaves the room open (diagnose first)

What happened (2026-12-04, about 00:45 to 00:55 IST): a friend created a voice room and then the app hung for me; chat data loaded slowly or not at all for several users; a host logged out, the online tag went away, but the room stayed open.
Server findings (do not change the server): in that window the database was overloaded: statement timeouts, auth 504 errors, cron jobs that could not start, and the Realtime polling query taking 10 to 12 seconds. So part of the slowness was the server being too small, and I am dealing with that separately. I also fixed the room closing on the server (a host going offline now closes the room after 3 minutes). The app must also behave well when the server is slow. Cloudflare CDN will NOT fix this (chat and rooms are live, per-user data over authenticated API and WebSocket; a CDN only helps static files).

## PART 0: audit (no code changes), then report
1. **Logout:** what runs on logout? Does it leave or end the voice room the user hosts or sits in (`leave room` / `end room` call) BEFORE the session and presence are cleared? Does it set presence to offline? Show the order of steps.
2. **After a room is created or joined:** which Realtime channels/subscriptions are opened (list each: table, filter), and are they all closed when leaving? Count how many channels exist at the same time on the room screen. Look for refetch loops: a Realtime event that triggers a full reload of rooms, members or messages, which triggers another event.
3. **Main thread:** anything heavy on the main/UI thread when entering a room (JSON parsing of big lists, image decoding, database work, E2EE crypto, audio SDK init)? Look for `runBlocking`, synchronous crypto, large lists without paging.
4. **Chat loading:** how are chat messages loaded? Page size, whether the local cache is shown first, timeouts, retry policy (exponential backoff with a limit, never a tight retry loop), and what the user sees when the server is slow (spinner forever vs. a message with a Retry button).
5. **Network:** request timeouts per call (connect/read), and whether many requests are fired in parallel at startup or on room entry.

Stop and show the report with the file and line for each finding, ranked by likely impact.

## PART 1: fix (only after I approve the report)
- Logout: first leave/end the hosted room (best effort, with a 3-second timeout), then set presence offline, then clear the session. A failure must never block the logout.
- Close Realtime channels when leaving a screen; at most one channel per screen where possible; debounce refetches triggered by events (at least 500 ms) and never refetch the whole list for one changed row.
- Move heavy work off the main thread; page long lists (50 items per page).
- Chat: show cached messages immediately, load fresh ones in the background, a 10-second timeout, at most 3 retries with backoff, and an error state with a Retry button instead of an endless spinner.
- Add simple timing logs (screen open to first content) without any personal data.

## Rules
- English texts only. Do not touch login, E2EE, the vault or the server. Compile (`assembleDebug`) and tell me what is not tested on a real phone.
