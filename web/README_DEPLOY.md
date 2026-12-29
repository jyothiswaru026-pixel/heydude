# hey Dude — Web & GitHub Pages Deployment Guide

This repository contains **both**:
- **Native Android App** (`app/`, `gradle/`, `build.gradle.kts`, `settings.gradle.kts`) — **preserved untouched**.
- **Responsive Web App** powered by root `/index.html` + `/web/` (relative paths configured for **`/heydude/`** on GitHub Pages).

## Option 1: GitHub Pages via GitHub Actions (Recommended)
1. Push this repository (including root `index.html`, `404.html`, `.nojekyll`, `.github/workflows/pages.yml`, and `web/`) to GitHub on branch `main`.
2. In your GitHub repo, open **Settings → Pages**.
3. Under **Build and deployment → Source**, choose **GitHub Actions**.
4. Open **Settings → Secrets and variables → Actions** and add:
   - `SUPABASE_URL` (e.g. `https://YOUR_PROJECT_REF.supabase.co`)
   - `SUPABASE_ANON_KEY` (your publishable / anon key — **never** `service_role`)
5. Run the **Deploy hey Dude Web to GitHub Pages** workflow (or push to `main`).
6. Your live site publishes to **`https://<your-username>.github.io/heydude/`**.

## Option 2: GitHub Pages from Branch Root
1. Open **Settings → Pages**.
2. Set **Source** to **Deploy from a branch** → branch `main` → folder **`/ (root)`**, then click **Save**.
3. GitHub Pages serves root `/index.html` using relative `./web/...` asset paths (with `.nojekyll` and `404.html`), loading cleanly at `https://<your-username>.github.io/heydude/`.
4. Because static branch hosting does not inject env vars, open the app and click **Configure Supabase** (or enter your public URL + publishable key in the browser connection modal).

## Supabase Setup Checklist
1. Open **Supabase → Authentication → URL Configuration** and add `https://<your-username>.github.io/heydude/` to **Site URL / Redirect URLs**.
2. Confirm `public.profiles` has RLS policies allowing authenticated users to `SELECT`, `INSERT`, and `UPDATE` where `auth.uid() = id`.
3. For private and group chats, run the SQL migrations in `supabase/migrations/` in your Supabase SQL Editor so `conversations`, `conversation_members`, `messages`, `statuses`, `calls`, and the direct/group RPCs exist.
