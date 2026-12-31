## Game hub (2026-12-31)
Altare `sg-sgp11.altare.global:28949`, env `PORT=28949`.
On a move: set PORT, update `app_flags.games_hub_url`, update the uptime monitor URL.
Known gap: the hub is plain HTTP, and `room-song` sends GAME_HUB_SECRET to it in a header.
