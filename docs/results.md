# MergeMate — Evaluation Results

Generated: 2026-11-20 17:41  
Repository: sample shop app (55 methods, 159 call links)  
AI: Gemini `gemini-3.5-flash-lite`  
Embeddings: Gemini `gemini-embedding-001` (768 dims)

> Re-run with `AI_FAKE=false RAG_FAKE=false` to get the real Gemini numbers for the report.

## 1. Context-aware vs diff-only review

10 generated PRs add a parameter to a method and leave its callers unchanged (breaking); 5 do the same but update every caller (not breaking).

| Mode | Breaking changes caught | False alarms |
|---|---|---|
| Diff-only (no repository context, AI only) | 10 / 10 | 0 / 5 |
| Context-aware: rule (call map) | 10 / 10 | 0 / 5 |
| Context-aware: AI with related code | 10 / 10 | 0 / 5 |

Callers pointed to exactly (file + line) by the rule: 16 / 16.

## 2. Retrieval quality (Ask MergeMate)

20 questions, each labelled with the file/method that answers it. Hit@5 = the right source is among the top 5 results.

| Chunking | Search | Hit@5 | Avg. search time |
|---|---|---|---|
| JavaParser method chunks | Hybrid (RRF) | 18 / 20 (90%) | 433.0 ms |
| JavaParser method chunks | Keyword only (MySQL FULLTEXT) | 18 / 20 (90%) | 7.5 ms |
| JavaParser method chunks | Vector only (embeddings) | 18 / 20 (90%) | 426.1 ms |
| 60-line chunks | Hybrid (RRF) | 19 / 20 (95%) | 433.6 ms |
| 60-line chunks | Keyword only (MySQL FULLTEXT) | 18 / 20 (90%) | 7.7 ms |
| 60-line chunks | Vector only (embeddings) | 20 / 20 (100%) | 425.6 ms |

## 3. Hallucination guard

Over 10 sample PR reviews (9 AI findings) and 20 Ask MergeMate questions:

| Check | Count |
|---|---|
| AI findings blocked (file not in the PR / unknown context) | 0 |
| AI findings moved to summary only (line not changed) | 1 |
| One-click suggestions posted (passed every check) | 5 |
| RAG citations removed (pointed to a source that wasn't given) | 0 |
| RAG answers replaced: no valid citation | 0 |
| RAG questions answered "not in the project" | 0 |

## 4. Security check

| Planted secrets detected | Secrets masked before the AI | False alarms on clean look-alikes |
|---|---|---|
| 10 / 10 | 10 / 10 | 0 / 5 |

Per-case results: `docs/results/experiment4_security.csv`.
