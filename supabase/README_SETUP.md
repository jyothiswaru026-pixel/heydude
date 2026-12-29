# hey Dude — Supabase Setup & Android Release Guide

## 1. Configure Secrets in AI Studio
Open the **Secrets panel in AI Studio** and set:
- `SUPABASE_URL` — Your Supabase Project URL (`https://<project-ref>.supabase.co`)
- `SUPABASE_ANON_KEY` — Your Supabase **publishable / anon** key (**NEVER** use the `service_role` key in Android!)
- Optional WebRTC TURN settings: `TURN_SERVER_URL`, `TURN_USERNAME`, `TURN_CREDENTIAL`

> Do **not** put API keys in `local.properties`. AI Studio injects them via `.env` and `BuildConfig`.

## 2. Enable Real Phone OTP Authentication
1. In **Supabase Dashboard → Authentication → Providers → Phone**, enable **Phone**.
2. Connect a real SMS provider (**Twilio**, **MessageBird**, **Vonage**, or **Textlocal**).
3. Configure OTP expiry (e.g., 300s), length (6 digits), rate limits, and optional CAPTCHA (Turnstile / hCaptcha).
4. Optional for testing: configure test phone numbers + OTP codes **only** inside Supabase Dashboard's test OTP settings (never hardcoded in the app).

## 3. Apply SQL Migrations
Run these files in order in **Supabase Dashboard → SQL Editor**:
1. `supabase/migrations/001_initial_schema.sql` (26 normalized tables + indexes + Realtime)
2. `supabase/migrations/002_functions_and_triggers.sql` (helpers, triggers, atomic RPCs, status cleanup)
3. `supabase/migrations/003_rls_policies.sql` (zero-trust RLS on every table)
4. `supabase/migrations/004_storage_buckets.sql` (5 private Storage buckets + policies)

## 4. Schedule 24-Hour Status Cleanup
Enable `pg_cron` in Supabase Extensions and schedule:
```sql
select cron.schedule('cleanup-expired-statuses', '0 * * * *', $$select public.cleanup_expired_statuses()$$);
```

## 5. Production Notes (Honest Scope)
- **WebRTC Media Engine**: Call creation, incoming/outgoing signaling, SDP/ICE exchange (`calls`, `call_participants`, `call_signals`), Realtime notifications, ringtone, mute/speaker routing are implemented via Supabase. For cross-network live audio/video streams in production, integrate a native `libwebrtc` AAR (e.g., Stream/LiveKit/WebRTC) plus a configured TURN server.
- **End-to-End Encryption**: Device EC identity keypairs (`secp256r1`) are generated and stored strictly inside **Android Keystore** with AES-256-GCM session storage. Only public keys are uploaded to `encryption_devices`. Full Signal-protocol Double Ratchet multi-device message encryption requires an audited `libsignal` integration before making production E2EE guarantees.
- **Push Notifications**: Add `google-services.json` and FCM server-side Edge Function delivery using a service-account secret stored solely inside Supabase Edge Function Secrets.

## 6. Build APK / AAB
- Debug APK: `./gradlew :app:assembleDebug`
- Release APK: `./gradlew :app:assembleRelease`
- Play Store AAB: `./gradlew :app:bundleRelease`
