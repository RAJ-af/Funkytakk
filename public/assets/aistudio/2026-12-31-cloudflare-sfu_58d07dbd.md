# Gemini prompt: Cloudflare SFU voice (debug builds only for now)
Server is live: edge function `cf-sfu` (POST, user session). Flag `cf_sfu_enabled` is false.
Do not change Agora, login or chat. get-room-token does NOT return cloudflare yet.
Every body has `action` and `room_id`; all except new_session also have `session_id`.

1. PeerConnection with STUN `stun:stun.cloudflare.com:3478`.
2. `new_session` -> session_id.
3. Speak: add sendonly audio transceiver, createOffer, setLocalDescription, then
   `publish` {sessionDescription, mid}; set the returned sessionDescription as remote.
4. Listen: read `room_sfu_sessions` (realtime) where track_name is not null, call
   `subscribe` {publisher_session_ids}. If the reply has requiresImmediateRenegotiation:
   set its offer as remote, createAnswer, setLocalDescription, then `renegotiate`
   {sessionDescription}.
5. `leave` {mids} on exit.
Run negotiation steps one at a time. Handle every error without crashing.
Add it behind a debug-only switch, separate from the Agora code.
