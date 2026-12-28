## app_bootstrap (2026-12-28)
One RPC for startup data. SECURITY INVOKER, authenticated only.
Returns only sections whose md5 differs from `p_known`.
A failing section is listed in `errors` and does not break the rest.
When you change a wrapped RPC's name or arguments, update this function too.
