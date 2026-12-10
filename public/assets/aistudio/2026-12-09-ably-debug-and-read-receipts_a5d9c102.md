# Gemini prompt - Ably typing / delivered ticks do not show, and add "seen" (read receipts)

Live server data (2026-12-09): flag `chat_ably_enabled` is true; Edge Function `ably-token` answers 200 every time, but it is called very often (about 30 times in 70 minutes from the test phones, normal would be about once an hour per phone plus after a new chat or block). Messages arrive (the mailbox path works), but typing, delivered and seen indicators do not appear. So either Ably refuses the connection/publish in the app, or the app never sends/handles `typing` and `ack`. "Seen" was NOT in the first prompt, so it is new work.

## Step 1 - add temporary logging, tag `FT_ABLY` (no keys, no message text)
- Every Ably connection state change (with `reason.code` and `reason.message`), every channel state change for `inbox:<uid>`.
- Every `authCallback` call with the reason (first connect / expiry / new conversation / block / retry) and the result (token received, HTTP status).
- Every publish: event name, target channel, success or the Ably error code (a 40160 means "capability denied" -> call `auth.authorize()` once and retry).
- Every received event name on `inbox:<myUid>`, with `message.clientId`.
- Print my own uid once at start (for the Ably dashboard console test).

## Step 2 - check these suspects in order and fix what you find
1. Do NOT set `clientId` in `ClientOptions`; it comes from the token (a different value gives error 40102 and a reconnect/auth loop, which would explain the many token calls).
2. The authCallback must return the `token` string from `ably-token` as it is (it is an Ably JWT), and must not request a new token on every send.
3. Channel names are exactly `inbox:<uuid>` in lower case; sender publishes to the PEER's inbox, receiver subscribes to its OWN inbox. Event names are exactly `msg`, `typing`, `ack`, `read`.
4. The receiver subscribes to ALL four event names (a subscription for `msg` only never delivers `typing` / `ack`), and the channel is attached before the first message.
5. `typing` is published (debounce 2-3 s) when the text field changes and a chat is open, and the UI shows "typing..." for 4 s after the last event.
6. `ack` is published back to `inbox:<senderUid>` right after the message is saved locally; the sender maps `cid` -> message and sets `delivered`.
7. Publishing is not blocked by `chat_ably_enabled` being read once at start (flag changes must apply without reinstall).

## Step 3 - add "seen" (WhatsApp style)
- Ticks: clock = sending, one grey = sent, two grey = delivered, two blue = seen.
- When a chat screen is open, the app is in the foreground and messages from the peer are on screen, publish `read` `{upToCid}` (or `{cids:[...]}` for a few) to `inbox:<peerUid>` once per batch; the sender marks all its messages up to that point as `seen`. Save the tick state in Room so it survives restarts.
- Setting "Read receipts" (default ON). If OFF the user neither sends `read` nor sees blue ticks from others (same as WhatsApp). Typing indicator stays on.
- If a `read` publish fails (offline), keep it queued and send it when Ably reconnects.
- A message that was already `seen` must never go back to `delivered`.

## Step 4 - report
Paste the `FT_ABLY` lines of one test (phone A types and sends, phone B open on the chat), and say which suspect it was.
