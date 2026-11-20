# MergeMate — Context-Aware AI Code Review Assistant for GitHub

MergeMate reviews every pull request automatically. Unlike diff-only reviewers it **understands the whole
repository**: it parses the code with JavaParser, keeps a call map of which method calls which, and finds
related code with hybrid search. So it can say things like:

> 💥 `PriceCalculator.calculateTotal` now takes 3 parameters, but `CheckoutController.preview`
> (`CheckoutController.java:49`) still calls it with 2.

MergeMate **never approves, merges or pushes code** — it only posts comments and suggestions that a human
chooses to apply.

## Features

| Feature | How |
| --- | --- |
| Sign in with GitHub | Spring Security OAuth2 login; MergeMate issues its own JWT; each user's GitHub token is stored AES-GCM encrypted |
| Add a repository | Pick from your GitHub repos; the webhook is created automatically (signed with a random secret) |
| Context-aware review | Changed methods → callers (call map) + related code (hybrid search) → Gemini review with breaking-change detection |
| Breaking changes | Rule-based (no AI): parameter count changed / method deleted while a caller not updated in the PR still uses the old form |
| One-click fixes | GitHub "suggested changes" on the exact lines — the developer clicks **Commit suggestion** |
| Security check | AWS keys, GitHub tokens, private keys, passwords, `.env` files — **masked before anything reaches the AI** |
| Hallucination guard | AI findings must point to a real changed file/line (or a real context piece); RAG citations must exist |
| Risk level | LOW / MEDIUM / HIGH from rules + the AI's opinion, with the reasons |
| Build error explainer | Failed GitHub Actions run → last 100 log lines → plain-English explanation on the PR |
| Ask MergeMate | Questions about the code, reviews and builds, answered with numbered sources |
| Dashboard | Stats, charts, review history with filters, review details, build errors, CSV export |

## Tech stack

Java 21 · Spring Boot 4.2 (Web MVC, Data JPA, Security, OAuth2 client, Validation, RestClient) · **Spring AI 2.1**
with Google Gemini (`ChatClient`, `.entity()` structured output, `EmbeddingModel`) · MySQL 8 (FULLTEXT) ·
JavaParser 3.28 · jjwt · React 19 + Vite + Tailwind CSS 4 + Chart.js · JUnit 5, Mockito, MockMvc.

## Run it locally

**Needs:** Java 21, Maven, Node 20+, MySQL 8 (or `docker compose up -d` for the included MySQL container).

1. **Settings** — copy `backend/local.properties.example` to `backend/local.properties` and fill it in
   (this file is git-ignored). See [Settings](#settings-environment-variables) below.
2. **Backend**
   ```
   cd backend
   mvn spring-boot:run                                    # http://localhost:8080
   mvn spring-boot:run -Dspring-boot.run.profiles=demo    # same + 30 demo reviews for the charts
   ```
3. **Frontend**
   ```
   cd frontend
   npm install
   npm run dev                                            # http://localhost:5173
   ```
4. Open http://localhost:5173 → **Sign in with GitHub** (or **Continue as demo user** in offline mode).

### Offline demo (no GitHub, no Gemini)

With `GITHUB_FAKE=true`, `AI_FAKE=true`, `RAG_FAKE=true` (the defaults) everything runs offline on the sample
shop app in `backend/src/main/resources/sample-data/`:

```
# backend running, then from the project root:
node scripts/send-webhook.mjs breaking-change      # PR that forgets to update a caller
node scripts/send-webhook.mjs aws-key-leak         # PR with a leaked AWS key
node scripts/send-webhook.mjs failing-test         # failed GitHub Actions build
```
Sample PRs: `clean-small-change`, `feature-without-tests`, `aws-key-leak`, `sql-injection`, `large-change`,
`readme-only`, `hallucinated-finding`, `breaking-change`, `breaking-change-all-updated`, `null-check-bug`.
Sample builds: `failing-test`, `compile-error`. Build the knowledge base on the Repositories page first for
context-aware reviews and Ask MergeMate.

### Real GitHub (live demo)

1. `ngrok config add-authtoken <token>` (once), then `powershell -File scripts\start-ngrok.ps1`.
2. In `backend/local.properties`: `PUBLIC_URL=https://<your-id>.ngrok-free.app`, `GITHUB_FAKE=false`,
   `AI_FAKE=false`, `RAG_FAKE=false`. Restart the backend.
3. Sign in with GitHub → Repositories → **Add repository** (webhook is created) → **Build knowledge base**.
4. Open pull requests on that repository: a breaking signature change, a fake AWS key
   (e.g. `AKIAIOSFODNN7EXAMPLE`), a failing test. MergeMate comments within a few seconds.
5. For the build explainer, the repo needs a GitHub Actions workflow, e.g. `.github/workflows/ci.yml` running `mvn -B verify`.

## Settings (environment variables)

All can go in `backend/local.properties` (git-ignored) or be real environment variables.

| Name | Needed | Default | What |
| --- | --- | --- | --- |
| `DB_PASSWORD` | yes | `root` | MySQL password (`DB_URL`, `DB_USER` default to local `mergemate` / `root`) |
| `JWT_SECRET` | real mode | placeholder | ≥ 32 random characters; signs login tokens |
| `TOKEN_KEY` | real mode | placeholder | random string; encrypts users' GitHub tokens |
| `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET` | for GitHub sign-in | – | OAuth App, callback `http://localhost:8080/login/oauth2/code/github` |
| `GEMINI_API_KEY` | when `AI_FAKE`/`RAG_FAKE` = false | – | free key from Google AI Studio |
| `GEMINI_MODEL` | no | `gemini-3.5-flash-lite` | chat model |
| `GEMINI_EMBEDDING_MODEL` | no | `gemini-embedding-001` | embedding model (768 dims) |
| `PUBLIC_URL` | for real webhooks | `http://localhost:8080` | address GitHub can reach (ngrok / Render) |
| `FRONTEND_URL` | no | `http://localhost:5173` | for CORS and the login redirect |
| `GITHUB_FAKE` / `AI_FAKE` / `RAG_FAKE` | no | `true` | offline sample data / canned AI / offline embeddings |
| `VITE_API_URL` (frontend `.env`) | no | `http://localhost:8080` | backend address used by the browser |

In real mode (`GITHUB_FAKE=false`) the backend refuses to start with the placeholder `JWT_SECRET` / `TOKEN_KEY`.

## Tests and evaluation

```
cd backend
mvn test                                                   # 128 tests (uses a mergemate_test database)
mvn spring-boot:run -Dspring-boot.run.profiles=eval        # writes docs/results.md + docs/results/*.csv
```
Set `AI_FAKE=false` and `RAG_FAKE=false` before the evaluation run to measure real Gemini; the report states
which mode produced the numbers. Experiments: context-aware vs diff-only breaking-change detection, Hit@5 of
keyword / vector / hybrid search with method vs line chunks, hallucination-guard statistics, secret detection.

## Deployment (optional)

- **Database:** Aiven MySQL free tier → set `DB_URL=jdbc:mysql://<host>:<port>/mergemate?sslMode=REQUIRED`, `DB_USER`, `DB_PASSWORD`.
- **Backend:** Render → new Web Service from `backend/Dockerfile`; add the settings above as environment
  variables; `PUBLIC_URL` = the Render URL, `FRONTEND_URL` = the Vercel URL. Update the GitHub OAuth App's
  callback to `https://<render-url>/login/oauth2/code/github`.
- **Frontend:** Vercel → root `frontend`, env `VITE_API_URL=https://<render-url>` (`vercel.json` handles routing).

## Project structure

```
backend/   Spring Boot app
  config/      security, AI, properties, FULLTEXT index, demo seeder
  controller/  REST API          entity/ repository/ dto/
  service/     review/ (pipeline, context, breaking changes, suggestions, risk, comment)
               code/ (DiffParser, JavaCodeParser, IdentifierSplitter)   rag/ (indexing, hybrid search, chat)
               ai/ (Spring AI + fake)   github/ (real + fake client)   guard/   security/   build/
  eval/        EvaluationRunner
  resources/   application.yml, prompts/*.st, sample-data/ (sample repo, PRs, build logs, eval questions)
frontend/  React app (pages: Login, Dashboard, Repositories, Reviews, Review Detail, Build Errors, Ask MergeMate)
docs/      diagrams.md, results.md
scripts/   send-webhook.mjs, make-fixture-diff.sh, start-ngrok.ps1
```

## Known limitations

- Calls are matched by **method name + argument count** (no full type resolution); two different methods with
  the same name and argument count look the same. Future work: JavaParser Symbol Solver.
- Only Java gets method-level understanding; other languages are indexed as 60-line text chunks.
- MySQL FULLTEXT ignores words shorter than 3 characters and common stopwords.
- Vectors are compared in Java (fine for thousands of chunks); a vector database (e.g. PgVector) is future work.
- Comments are posted with the signed-in user's GitHub account (an OAuth App, not a GitHub App bot).
