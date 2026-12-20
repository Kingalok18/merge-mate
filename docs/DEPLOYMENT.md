# Deploying MergeMate (free tiers)

| Part | Where | Cost |
|---|---|---|
| Database (MySQL 8) | **Aiven** | Free plan |
| Backend (Spring Boot, Docker) | **Render** | Free web service |
| Frontend (React) | **Vercel** | Free (Hobby) |
| Keep the backend awake | **UptimeRobot** | Free |

Do the steps **in this order**. Each step says what to copy for the next one.

---

## Step 0. Put the code on GitHub
Render and Vercel deploy from a GitHub repository.
1. On GitHub create an **empty** repository, e.g. `Kingalok18/merge-mate` (no README, no .gitignore).
2. Push the project:
   ```
   cd C:\Users\aalok\Desktop\mergeMate
   git remote add origin https://github.com/Kingalok18/merge-mate.git
   git push -u origin main
   ```
   `backend/local.properties` (your real secrets) is git-ignored and is **not** pushed.

## Step 1. Database: Aiven MySQL
1. Sign up at https://aiven.io → **Create service** → **MySQL** → plan **Free** → pick a region near you → **Create**.
2. Wait until it shows **Running**, then open it and copy from **Connection information**: **Host**, **Port**, **User** (`avnadmin`) and **Password**.
3. Build your database URL (replace HOST and PORT):
   ```
   jdbc:mysql://HOST:PORT/mergemate?createDatabaseIfNotExist=true&sslMode=REQUIRED
   ```
   MergeMate creates all tables itself on first start.

## Step 2. Backend: Render (part 1)
1. Sign up at https://render.com with GitHub → **New** → **Web Service** → choose your **merge-mate** repo.
2. Settings:
   - **Name:** e.g. `mergemate-api` → your backend address will be `https://mergemate-api.onrender.com` (**copy it**)
   - **Root Directory:** `backend`
   - **Runtime / Language:** `Docker` (it finds `backend/Dockerfile`)
   - **Instance type:** `Free`
3. **Don't deploy yet.** First do Step 3 to get the GitHub keys.

## Step 3. A GitHub OAuth App for the deployed version
Keep your current OAuth app for local use and make a **new** one for the cloud. An OAuth app allows only one callback address.
1. https://github.com/settings/developers → **OAuth Apps** → **New OAuth App**
   - **Application name:** `MergeMate`
   - **Homepage URL:** `https://mergemate-api.onrender.com` (you'll change it to the Vercel address in Step 6)
   - **Authorization callback URL:** `https://mergemate-api.onrender.com/login/oauth2/code/github`
2. **Register application** → copy the **Client ID** → **Generate a new client secret** → copy it (it's shown only once).

## Step 4. Backend: Render (part 2), environment variables
In the Render service → **Environment** → add:

| Key | Value |
|---|---|
| `DB_URL` | the URL from Step 1 |
| `DB_USER` | `avnadmin` |
| `DB_PASSWORD` | Aiven password |
| `GITHUB_CLIENT_ID` | from Step 3 |
| `GITHUB_CLIENT_SECRET` | from Step 3 |
| `JWT_SECRET` | a new random string, 48+ characters (see below) |
| `TOKEN_KEY` | another new random string, 48+ characters |
| `GEMINI_API_KEY` | your Gemini key |
| `GEMINI_MODEL` | `gemini-3.5-flash-lite` |
| `GEMINI_EMBEDDING_MODEL` | `gemini-embedding-001` |
| `GITHUB_FAKE` | `false` |
| `AI_FAKE` | `false` |
| `RAG_FAKE` | `false` |
| `PUBLIC_URL` | `https://mergemate-api.onrender.com` |
| `FRONTEND_URL` | `http://localhost:5173` for now; changed in Step 6 |

Make random strings in PowerShell (run twice):
```
-join ((48..57)+(65..90)+(97..122) | Get-Random -Count 48 | % {[char]$_})
```

Then, under **Settings → Health Check Path**, set `/api/auth/config`, and click **Deploy**.
- The first build takes about 5–10 minutes. Wait for **"Started MergeMateApplication"** in the logs.
- Check: open `https://mergemate-api.onrender.com/api/auth/config`. You should see `{"demoLogin":false,"githubLoginPath":"/oauth2/authorization/github"}`.

## Step 5. Frontend: Vercel
1. Sign up at https://vercel.com with GitHub → **Add New → Project** → import **merge-mate**.
2. Settings:
   - **Root Directory:** `frontend`
   - **Framework preset:** `Vite` (auto-detected)
   - **Environment Variables:** `VITE_API_URL` = `https://mergemate-api.onrender.com` (no slash at the end)
3. **Deploy** → copy your address, e.g. `https://mergemate.vercel.app`.

## Step 6. Connect the two
1. **Render → Environment:** set `FRONTEND_URL` = your Vercel address (no slash at the end) → **Save** (Render redeploys).
2. **GitHub OAuth App** (from Step 3): set **Homepage URL** to the Vercel address → **Update application**.

## Step 7. Keep the backend awake (important for webhooks)
A free Render service **sleeps after 15 minutes** with no traffic, and waking up takes about a minute. GitHub waits only 10 seconds for a webhook reply, so a sleeping backend **misses PR events**.
1. Sign up at https://uptimerobot.com → **New monitor** → type **HTTP(s)**.
2. URL: `https://mergemate-api.onrender.com/api/auth/config`, interval **5 minutes** → **Create**.

## Step 8. Use it
1. Open your **Vercel address** → **Sign in with GitHub** → authorize.
2. **Repositories → Add repository** → pick `the-mergemate-demo` → the webhook should show **Connected** (now pointing at Render, no ngrok needed).
3. **Build knowledge base** → wait for **Ready**.
4. On GitHub, delete the **old ngrok webhook** from the demo repo (**Settings → Webhooks**), so it doesn't fail every time.
5. Open a new pull request → MergeMate's review should appear within seconds.

---

## If something doesn't work

| What you see | Fix |
|---|---|
| GitHub says **"redirect_uri is not associated with this application"** | The OAuth app's callback must be exactly `https://<render-name>.onrender.com/login/oauth2/code/github` (https, no slash at the end) |
| Login works but the page shows **"Could not reach the server"** / a CORS error in the browser console | `FRONTEND_URL` on Render must exactly match the Vercel address (https, no slash at the end); `VITE_API_URL` on Vercel must be the Render address. After changing `VITE_API_URL`, **redeploy** the frontend |
| Render log: **"Real mode (GITHUB_FAKE=false) needs these set…"** | A secret is missing: check `JWT_SECRET`, `TOKEN_KEY`, `GITHUB_CLIENT_ID` |
| Render log: **database connection / SSL errors** | Check `DB_URL` (it must contain `sslMode=REQUIRED`), the user and the password; the Aiven service must be **Running** |
| Render: **"Out of memory"** / restarts | Lower memory use by setting `JAVA_TOOL_OPTIONS` = `-XX:MaxRAMPercentage=55 -XX:+UseSerialGC -Xss512k -XX:TieredStopAtLevel=1`, or use a paid instance |
| A PR got no review | The backend was asleep or restarting. Check UptimeRobot; on GitHub, **Settings → Webhooks → Recent Deliveries → Redeliver**, or push a new commit |
| The first page load takes ~1 minute | Normal on the free plan after sleeping |

## Free-tier limits to know
- **Render free:** sleeps after 15 minutes idle (UptimeRobot fixes this), 512 MB RAM, slow cold starts.
- **Aiven free MySQL:** small (1 GB storage), fine for a demo.
- **Gemini free key:** limits per minute and per day. Building a big knowledge base can hit them; MergeMate then waits and retries, and search falls back to keywords.
