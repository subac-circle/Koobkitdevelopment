# Continue with Google (free)

Everything here is free: Google Cloud OAuth, Supabase Auth (free plan), Android Credential Manager.
No browser is opened: the phone shows its own Google account sheet, Google gives an ID token,
Supabase turns it into a session (`AuthRepository.signInWithGoogle`).

## 1. Google Cloud Console (once)
1. https://console.cloud.google.com -> new project "Koobkit".
2. APIs & Services -> OAuth consent screen -> External -> app name "Koobkit", your support email -> Save.
   Basic scopes only (email, profile, openid) need no Google review. Press "Publish app" so everyone can sign in
   (while it is in "Testing" only the test users you list can).
3. APIs & Services -> Credentials -> Create credentials -> OAuth client ID:
   a. **Web application**, name "Koobkit Web", Authorized redirect URI:
      `https://urbojghiysfhaeekjkrg.supabase.co/auth/v1/callback`
      -> copy the **Client ID** and the **Client secret**.
   b. **Android**, name "Koobkit Android", package name `com.egerony.app`, **SHA-1** of the key that signs the APK.
      Termux debug build (`termux/build.sh`):
      `keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android | grep SHA1`
      (the debug keystore is created by the first build). A different build key = a different SHA-1: add it too.

## 2. Supabase Dashboard
Authentication -> Providers -> Google -> Enable -> paste the Web **Client ID** and **Client secret** -> Save.
Leave "Skip nonce checks" OFF (the app sends a nonce).

## 3. The app
Add to `~/koobkit/local.properties` (the Web client ID, NOT the Android one):
`GOOGLE_WEB_CLIENT_ID=1234567890-abcdefg.apps.googleusercontent.com`
then `bash termux/build.sh`.

## Notes
* A new Google user gets a profile through the `on_auth_user_created` trigger (username generated).
  Migration `0040_google_signup_name.sql` makes the display name the Google name (optional, tested, not deployed).
* Same verified email as an existing email account: Supabase links them to one user.
* Errors: "No credential available" = no Google account on the phone, or the Android client / SHA-1 does not match;
  "not set up" = GOOGLE_WEB_CLIENT_ID missing.
