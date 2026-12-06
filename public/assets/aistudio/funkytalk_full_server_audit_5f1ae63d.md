# FunkyTalk: Poora Server Audit (read-only)

Project: Funkytalk (Supabase, Mumbai) | Date: 2026-12-05 | Is audit me maine **kuch edit nahi kiya**.

Kya dekha: Supabase performance + security advisors, DB stats (pg_stat_statements, tables, indexes, connections), pg_cron, pg_net, Realtime publication, 23 edge functions ki list (2 ka code), API / Postgres logs (24 ghante), SQL functions ka security scan.

---

## 1. Scorecard

| Area | Status | Ek line me |
|------|--------|------------|
| Database health | 🟢 | 116 MB, cache hit 100%, sab tables me RLS on, sab me primary key |
| Cron jobs | 🟢 (aaj fix hua) | 8 jobs ek saath chalte the, ab 1 (`sweep_all`, 0.08-0.2 sec, sab succeeded) |
| Realtime | 🟡 | DB ki sabse badi load (71K polls, 1,000 sec, max 12.7 sec), 23 tables |
| DB size | 🟡 | 116 MB me se **85 MB sirf cron history ki khaali jagah** (bloat) |
| Edge functions | 🟢 | 23 functions, jo padhe wo sahi protected |
| SQL functions security | 🟢 | 0 admin function bina staff check ke, 0 anon-callable writer |
| App side | 🟡 | Expired token se 401 bursts, duplicate joins, galat direct queries |
| Capacity (100 users) | 🟡 | DB/API theek, risk: Realtime + free CPU + voice minutes |

---

## 2. Jo achha hai
- Mumbai region, 27 auth users, 26 profiles, 123 tables, 243 functions.
- Cache hit 100%, connections 28/60, koi table bina PK ya bina RLS ke nahi.
- Sab privileged kaam RPC (SECURITY DEFINER) se hote hain, aur scan me:
  - admin / owner / award / moderation jaise functions bina staff check ke: **0**
  - bina `auth.uid()` ke koi non-trigger writer: **0**
  - anon se chalne wala non-trigger function: **0**
- `send-push`: secret Vault me, RPC se verify, push me message ka content nahi jata. `request-account-deletion`: Firebase JWT verify + 5 min re-login + rate limit. Dono bahut achhe se bane hain.
- Aaj ke fixes ke baad `statement timeout` wale errors band ho gaye (20 errors, sab 19:16-19:25 UTC ke incident me; uske baad 0).
- Quiz bank bhara hua hai (2,993 questions).

---

## 3. Problems (severity ke hisaab se)

### 🔴 HIGH

**H1. Realtime sabse bhaari load hai**
- Realtime ka WAL query: 71,423 baar, total ~1,000 sec, ek baar 12.7 sec tak atka.
- Publication me 23 tables hain (pehle 16). Sabse zyada writes: `user_devices` (283 updates, 66 deletes), `voice_rooms` (169 updates), `room_participants`, `dm_messages`.
- `user_devices` har app open pe update hota hai. Agar app isko sunta hai sirf "remote logout" ke liye, to uski jagah app resume pe check karo.
- Hatane se pehle app code dekhna zaruri hai (kaun si screen kis table ko sunti hai).

**H2. DB ka ~73% hissa bekaar khaali jagah**
- `cron.job_run_details`: sirf 13K rows par file 85 MB. Rows delete ho gayi par file ka size chhota nahi hua.
- Fix: `VACUUM FULL cron.job_run_details;` (off-peak, kuch second table lock). Isse ~80 MB wapas milega.

**H3. App expired/invalid token bhej raha hai (401 bursts)**
- 24 ghante me ~90 requests 401 (dm_messages 24, user_public_keys 15, profiles 11, voice_rooms 11, heartbeat 7, room_invites 7...). Ek hi device se bursts me (17:05, 17:10, 17:40, 20:20 UTC).
- Matlab app purane/expire token se saari calls maar raha hai, refresh nahi karta. Ye "push se khola to kuch load nahi hua" wale bug se milta-julta hai.
- App fix: app resume pe session refresh, 401 aaye to ek baar refresh karke retry, warna login screen. Stale token se bar bar mat maaro.

### 🟡 MEDIUM

**M1. DM bhejna slow**: `dm_messages` INSERT ka mean 515 ms, max 5.1 sec (51 calls). Table pe ek hi trigger `notify_message_push` (push bhejne wala, Vault secret padhta hai). Sabse pehle wahi dekhna chahiye. (Maine uski body abhi nahi padhi.)

**M2. `import_quiz_questions` har 5 min chalta hai jabki bank bhara hai** ("stocked: every category and level has enough questions"). Har run = ek edge call + ek pg_net row. Isse har 6 ghante me kar do.

**M3. pg_net cleanup query slow** (mean 173 ms, max 23 sec) kyunki kai jobs har 5-10 min me edge functions ko call karte hain (`cloud-backup-cleanup` har 10 min, `process-account-deletions` har 10 min). Jitna kam, utna achha.

**M4. 12 "multiple permissive policies" warnings**: `support_conversations`, `support_messages`, `user_moderation_status`, `speaker_requests` me ek hi kaam ki 2 policies hain, har query dono chalati hai. Ek me jod do.

**M5. Edge functions me 13 ki JWT verification band hai** (webhook/cron wale hote hain, sahi bhi hai). Maine sirf 2 ka code padha (dono theek). Baaki 11 (`process-account-deletions`, `b2-backup`, `import-quiz-questions`, `process-media-cleanup`, `purge-report-proofs`, `notify-owner-dispute`, `send-staff-push`, `verify-email`, `beta-signup`, `landing-page`, `verify-firebase-token`) ka code nahi padha. Har ek me secret header ya apna auth check hona chahiye.

### 🟢 LOW

**L1. 6 jode duplicate jaise indexes** (`user_moderation_status`, `room_reports`, `moments`, `moment_comments`). Tiny tables hain, par saaf kar do. Pehle definitions dekho (kuch partial index ho sakte hain).
**L2. 120 "unused index"**: abhi data kam hai, to ye normal hai. Kuch mat hatao, 500 users ke baad dobara dekhna.
**L3. `discoverable_profiles` SECURITY DEFINER view** (advisor me ERROR): shayad jaan-boojh ke hai (Discover ke liye). Hatane se Discover khaali ho sakta hai, test karke hi badlo.
**L4. 4 trigger functions anon se REST pe chalne layak**: `guard_identity_key_unique`, `sync_feedback_replies_count`, `sync_feedback_votes_count`, `sync_moment_comment_likes_count`. Revoke safe hai.
**L5. 2 private functions me mutable search_path** (`india_today`, `make_referral_code`).
**L6. Leaked password protection off**: sirf tab matter karta hai jab Supabase Auth ke passwords use ho rahe hon (login Firebase se hai).
**L7. 53 tables me RLS on par policy nahi**: ye theek hai agar sirf server/RPC se use hote hain. (Neeche app bugs dekho.)

---

## 4. App side bugs (logs se mile)

| Error (24 ghante) | Kitni baar | Matlab |
|-------------------|-----------|--------|
| 401 bursts (expired token) | ~90 | Session refresh nahi ho raha (H3) |
| `speaker_requests_room_id_user_id_key` duplicate | 7 | Speaker request do baar ja rahi hai. Upsert ya pehle check |
| `room_participants_room_user_unique` duplicate / 409 | 4 | Room join do baar. Join idempotent banao |
| `permission denied for table gift_transactions` | 4 | App seedha table padh raha hai. RPC se lo ya policy/grant do |
| `permission denied for table profiles` | 6 | Kisi purane/guest client se direct query |
| `column users.username does not exist` | 6 | App purani query chala raha hai (`users.username` ab nahi hai) |
| `invalid input syntax for uuid: ""` aur `"guest"` | 4 | Khaali ya "guest" id query me ja rahi hai |
| RLS violation `room_messages` | 6 | Room me bina participant/muted ke message bhejna. Saaf error dikhao |
| `/auth/v1/user` 504 | 2 | Sirf incident ke time (19:16-19:25 UTC) |

Ye errors aaj ke RLS badlaav se **pehle** shuru ho chuke the (04:01, 13:02, 13:24 UTC), to inka kaaran mere changes nahi hain.

---

## 5. Safe fixes jo main kar sakta hoon (abhi apply NAHI hue)

```sql
-- H2: bloat hatao (off-peak me, alag chalao)
vacuum full cron.job_run_details;

-- L4: trigger functions ko REST se hatao
revoke execute on function public.guard_identity_key_unique()       from public, anon, authenticated;
revoke execute on function public.sync_feedback_replies_count()     from public, anon, authenticated;
revoke execute on function public.sync_feedback_votes_count()       from public, anon, authenticated;
revoke execute on function public.sync_moment_comment_likes_count() from public, anon, authenticated;

-- M2: quiz import har 6 ghante me
select cron.alter_job(job_id := (select jobid from cron.job where jobname='import_quiz_questions'),
                      schedule := '0 */6 * * *');

-- L1: duplicate index dekho (drop se pehle definition check karo)
select indexname, indexdef from pg_indexes where schemaname='public'
 and indexname in ('user_moderation_status_expires_idx','idx_user_moderation_status_expires_at',
                   'room_reports_status_created_idx','room_reports_status_created_at_idx');
```

Jo app code dekhe bina nahi kar sakta: Realtime tables hatana (H1), M4 ki policies merge karna (policy ki body padhni hogi), M1 (trigger dekhna).

---

## 6. Jo is audit me cover NAHI hua (honest limits)
- **CPU / disk IO / memory graph** (Dashboard -> Reports -> Database): mere paas nahi. Spikes ki wajah ka pakka sabut yahi dega.
- Plan / compute size aur billing, Realtime quotas, Auth settings (dashboard me hi dikhte hain).
- 11 edge functions ka code, aur edge functions ka execution time.
- App ka code. Sirf wo dekha jo Supabase tak pahunchta hai.
- Firebase, Cloudinary, Agora/Daily, Appwrite, Backblaze ka dashboard.

---

## 7. 100 users ka verdict (ab tak ke asli data se)
- **DB + API:** theek chalega, ab cron spike nahi hai. Free CPU ki seema ek anishchit cheez hai.
- **Realtime:** sabse bada risk. Sirf active screens pe subscribe karo, aur chhote events Broadcast se bhejo.
- **Voice:** 20K minutes total, sabse jaldi khatam hone wali cheez.
- Pro plan lena launch se pehle sabse sasta bachav hai.

## 8. Next steps (order me)
1. Section 5 ke safe fixes apply karo (bolo to main kar dunga).
2. App me token refresh + duplicate join + galat queries ke fixes (Section 4).
3. App code se Realtime subscriptions ki list nikalo, phir tables hatao (H1).
4. 3-4 din baad Reports -> Database ka CPU graph dekho.
5. Launch se pehle k6 se 100-user load test.
