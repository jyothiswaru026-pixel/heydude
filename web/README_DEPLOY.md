# hey Dude — Web Deployment Guide

This repository contains **both**:
- **Native Android App** at the repository root (`app/`, `gradle/`, `build.gradle.kts`, `settings.gradle.kts`) — **preserved untouched**.
- **Responsive Web App** inside `web/` (`index.html`, `styles.css`, `js/`, `package.json`, `build.mjs`).

## Environment Variables
Configure these public variables on your hosting provider (never use a `service_role` or secret key):
- `SUPABASE_URL` (or `VITE_SUPABASE_URL`)
- `SUPABASE_ANON_KEY` (or `VITE_SUPABASE_ANON_KEY`)

## Deploy to Vercel
1. Import this GitHub repository in Vercel.
2. Set **Root Directory** to `web`.
3. Add `SUPABASE_URL` and `SUPABASE_ANON_KEY` in **Project Settings → Environment Variables**.
4. Vercel uses `web/vercel.json` (`npm run build` → `dist`) automatically. Click **Deploy**.

## Deploy to Netlify
1. Connect this GitHub repository in Netlify.
2. Set **Base directory** to `web`, **Build command** to `npm run build`, and **Publish directory** to `dist`.
3. Add `SUPABASE_URL` and `SUPABASE_ANON_KEY` under **Site configuration → Environment variables**.
4. Click **Deploy site**.

## Deploy to Cloudflare Pages
1. Connect the GitHub repo, set **Root directory** to `web`.
2. Build command: `npm run build`, Output directory: `dist`.
3. Add `SUPABASE_URL` and `SUPABASE_ANON_KEY`, then deploy.

## Supabase Auth & RLS Checklist
- Add your deployed website URL to **Supabase → Authentication → URL Configuration → Site URL / Redirect URLs**.
- Ensure `public.profiles` has RLS policies allowing authenticated users to `SELECT`, `INSERT`, and `UPDATE` their own row (`auth.uid() = id`).
- For test OTP login, keep numbers in **Authentication → Providers → Phone → Test Phone Numbers and OTPs** with no `+` or spaces and a future expiration date.
