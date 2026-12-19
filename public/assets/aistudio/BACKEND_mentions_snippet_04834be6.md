## @username mentions (added 2026-12-18)

Migration: `supabase/migrations/20261218_mentions.sql` · Edge Function: `supabase/functions/send-push/index.ts` (v27) · App prompt: `docs/gemini-prompts/2026-12-18-mentions.md`

- **Group chat (E2EE):** the server never sees text. The sender's app sends `"mentioned": true` per recipient inside
  `send_group_message(p_group_id, p_message_type, p_recipients)`; stored as `group_message_recipients.is_mention`.
  Members: max 5 mentioned per message (`too_many_mentions`); group admins: unlimited (`@everyone`).
  Unread-mention badge: count rows where `recipient_id = me AND is_read = false AND is_mention`.
- **Push:** `notify_message_push()` now honours `group_members.notify_level`: `all` = every message, `mentions` = only
  when `is_mention`, `none` = never; a muted group (`muted_until`) is silent even for mentions. The payload carries
  `is_mention`; `send-push` then sends "<sender> mentioned you" (content-free) with `data.is_mention = "1"`.
- **Moments:** `create_moment` and `add_moment_comment` call `private.notify_text_mentions()`, which parses `@username`
  (2-30 chars of a-z 0-9 _, max 5 per text) and inserts a `notifications` row (`type = 'mention'`, new columns
  `moment_id`, `comment_id`). Self-mentions and blocked pairs are skipped; a failure never blocks the post.
- **Voice room chat:** client-side only.
- **Helpers:** `search_mentionable_users(scope, scope_id, query, limit)` (scopes: group, room, global) and
  `resolve_mentions(usernames[])`.
- 1:1 chat has no mentions. Mentions in Moments are in-app notifications only (no push yet).
- Tested with rolled-back SQL (26 checks, all passed, including the push rules via the pg_net queue).
  Not tested: the Android app, a real FCM push, the deployed `send-push` v27 with a real mention.
