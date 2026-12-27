# Supabase Auth setup (Phase 3)

## 1. Database
Migrations `0001_identity`, `0002_tournaments_sport_leagues`, `0003_hardening`, `0004_games_accounts_media` and `0005_matches_admin`
are ALREADY APPLIED
to the Supabase project `egerony` (ref `urbojghiysfhaeekjkrg`, eu-west-1). Do not run them again.
If you ever create a new project, run the files in `migrations/` in order in the SQL Editor.

After you sign up in the app and confirm your email:
1. Run `seed_first_owner.sql` (edit the email) to become Owner.
2. Optional test data: `seed_demo.sql` (demo tournaments). Or create them in the app (Profile > Create tournament).

Live Sports uses the `live-scores` Edge Function (already deployed) - no database tables.

## 2. Authentication -> Providers -> Email
- Enable Email provider
- **Confirm email: ON**
- Minimum password length: **8** (matches the app)

## 3. Authentication -> URL Configuration
- **Site URL:** `egerony://auth/callback`
- **Redirect URLs** (add both, exact):
  - `egerony://auth/callback`
  - `egerony://auth/callback/reset`

The app uses PKCE. Sign-up links return to `egerony://auth/callback`;
password-reset links return to `egerony://auth/callback/reset`.

## 4. Emails
Supabase's built-in email service is meant for testing: very low hourly limits and
restrictions on who can receive mail. For real users configure a custom SMTP
provider under Authentication -> SMTP Settings before launch.

## 5. App config (local.properties, never committed)
```
SUPABASE_URL=https://xxxx.supabase.co
SUPABASE_ANON_KEY=<anon / publishable key>
```
Use ONLY the anon (public) key in the app. The service-role key never goes in the APK.

## 6. Quick test checklist
- Sign up -> verify screen appears -> email arrives -> tap link -> app opens signed in
- Wrong password -> Somali error message
- Forgot password -> email -> link -> "Password cusub" screen -> save -> Home
- Profile -> edit name/phone -> Kaydi -> reopen app, values persist
- Try changing your role from the app: it must be impossible
