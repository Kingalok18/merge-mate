# MergeMate — Evaluation Results

Generated: 2026-11-20 17:54  
Repository: sample shop app (55 methods, 159 call links)  
AI: Gemini `gemini-3.5-flash-lite`  
Embeddings: Gemini `gemini-embedding-001` (768 dims)

## 1. Context-aware vs diff-only review

10 generated PRs add a parameter to a method and leave its callers unchanged (breaking); 5 do the same but update every caller (not breaking). PR titles are neutral ("Update <Class>"), so they don't give the change away.

| Mode | Breaking changes flagged | Names the affected caller | False alarms |
|---|---|---|---|
| Diff-only (AI, no repository context) | 10 / 10 | 0 / 10 | 0 / 5 |
| Context-aware: rule (call map) | 10 / 10 | 10 / 10 | 0 / 5 |
| Context-aware: AI with related code | 10 / 10 | 8 / 10 | 0 / 5 |

Callers pointed to exactly (file + line) by the rule: 16 / 16.
"Names the affected caller" = the finding mentions the class or method that still uses the old signature; without repository context the AI can only guess that *something* might break.

## 2. Retrieval quality (Ask MergeMate)

20 questions, each labelled with the file/method that answers it. Hit@5 = the right source is among the top 5 results.

| Chunking | Search | Hit@5 | Avg. search time |
|---|---|---|---|
| JavaParser method chunks | Hybrid (RRF) | 17 / 20 (85%) | 463.1 ms |
| JavaParser method chunks | Keyword only (MySQL FULLTEXT) | 16 / 20 (80%) | 8.9 ms |
| JavaParser method chunks | Vector only (embeddings) | 18 / 20 (90%) | 5.9 ms |
| 60-line chunks | Hybrid (RRF) | 19 / 20 (95%) | 23.1 ms |
| 60-line chunks | Keyword only (MySQL FULLTEXT) | 17 / 20 (85%) | 10.9 ms |
| 60-line chunks | Vector only (embeddings) | 20 / 20 (100%) | 8.8 ms |

Timing note: the first search of each question includes one network call to Gemini to embed it (~450 ms); later searches reuse the cached vector, so only the first row includes that call. The cosine comparison itself takes about 1 ms; MySQL FULLTEXT about 8 ms.

## 3. Hallucination guard

Over 10 sample PR reviews (6 AI findings) and 20 Ask MergeMate questions:

| Check | Count |
|---|---|
| AI findings blocked (file not in the PR / unknown context) | 0 |
| AI findings moved to summary only (line not changed) | 2 |
| One-click suggestions posted (passed every check) | 4 |
| RAG citations removed (pointed to a source that wasn't given) | 0 |
| RAG answers replaced: no valid citation | 0 |
| RAG questions answered "not in the project" | 0 |

## 4. Security check

| Planted secrets detected | Secrets masked before the AI | False alarms on clean look-alikes |
|---|---|---|
| 10 / 10 | 10 / 10 | 0 / 5 |

Per-case results: `docs/results/experiment4_security.csv`.
