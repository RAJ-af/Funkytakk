# @username mentions (Android) — 2026-12-18

## Where mentions exist
| Place | Who does the work |
|---|---|
| Group chat (E2EE) | App marks mentioned people in `send_group_message`; server stores a flag and controls push |
| Moments (post text and comments/replies) | Server parses `@username` from plain text and creates an in-app notification |
| Voice room text chat | App only (suggestions + highlight), no server notification |
| 1:1 chat | No mentions (only two people) |

Usernames are lowercase. A mention in text is `@` + 2-30 chars of `a-z 0-9 _`. Always insert the lowercase username.

## Backend you can call (do NOT change it)
- `search_mentionable_users(p_scope, p_scope_id, p_query, p_limit)` -> rows `{user_id, username, profile_name, avatar_url}`
  - `'group'` + group uuid: joined members of that group (you must be a member)
  - `'room'` + room uuid: people currently in that voice room (you must be in it)
  - `'global'` + null: any user by username prefix, minimum 2 characters (use for Moments)
  - Blocked users never appear. Errors: `not_a_member`, `not_a_participant`, `invalid_scope`, `invalid_scope_id`.
  - For group/room you may instead filter the member list you already have in memory (faster). Same rules.
- `resolve_mentions(p_usernames text[])` -> `{username, user_id, profile_name, avatar_url}` for tapping a mention to open a profile.

## UI (English text only)
1. Every composer above: typing `@` opens a small suggestion popup above the keyboard (avatar + name + @username),
   filtered as the user keeps typing. Tapping inserts `@username ` and styles it (accent color, bold) inside the field.
2. Rendering: in message bubbles, moment text and comments, highlight every `(^|[^A-Za-z0-9_.])@([a-z0-9_]{2,30})`
   in the accent color. Tapping one calls `resolve_mentions([username])` and opens that profile.
   If the highlighted name is MY username, also give the whole bubble a soft accent tint.

## Group chat details (important: messages are end-to-end encrypted)
- The mention stays inside the encrypted text as plain `@username`. In addition, when sending, add
  `"mentioned": true` to the recipient objects of every mentioned person in `p_recipients`
  (example: `{"recipient_id": "<uuid>", "ciphertext": "...", "nonce": "...", "mentioned": true}`).
  Everyone else: leave the field out. Never mark the sender.
- Match typed `@username` text against the loaded member list so a manually typed mention also counts.
- Group ADMINS also get an `@everyone` option at the top of the popup: it marks ALL other recipients `mentioned: true`.
  Normal members: max 5 mentioned people per message. Server error `too_many_mentions` -> toast
  "You can mention up to 5 people in one message".
- Chat list: show a small `@` badge on a group row while the user has unread mentions there. Query (own inbox only):
  `group_message_recipients` where `recipient_id = me AND is_read = false AND is_mention = true`, count per `group_id`.
  Tapping the badge or opening the chat should jump to the first unread mention.
- Group notification setting `notify_level` already has `all`, `mentions`, `none`. `mentions` now really works:
  the user gets a push only when mentioned. A muted group is silent even for mentions.
- Push: the FCM message for a mention has body `"<sender> mentioned you"` and data `is_mention = "1"`
  (plus the usual `group_id`). Tapping it opens the group and jumps to the mention. Pushes never contain message text.

## Moments (posts, comments, replies)
- Composer: suggestions from `search_mentionable_users('global', null, query)`. Send the text exactly as typed
  (`add_moment_comment`, `create_moment` unchanged). The server notifies the mentioned people (max 5 per text,
  blocked people skipped, never yourself).
- Notifications screen: new type `mention` (rows from the `notifications` table, new columns `moment_id` and
  `comment_id`). Show the `message` text. Tap -> open that moment; if `comment_id` is set, scroll to that comment.
  Do not push-notify these; the in-app list is enough for now.

## Voice room chat
- Suggestions from the people currently in the room (`search_mentionable_users('room', roomId, query)` or the local
  participant list). Plain text `@username` in the message. Highlight it for everyone, and give the mentioned person's
  screen a subtle highlight + light haptic when the message arrives. No server call needed.

## Report back
List the files where group messages are built (where `p_recipients` is assembled), where moment/comment composers are,
and where the voice room chat input is, so we can double check each place has the `@` popup.
