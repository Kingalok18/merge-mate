# MergeMate — Diagrams for the report

All diagrams are [Mermaid](https://mermaid.js.org). GitHub renders them directly; for the report, paste a
block into https://mermaid.live and export PNG/SVG.

## 1. System architecture

```mermaid
flowchart LR
    Dev([Developer]) -->|opens PR / pushes| GH[GitHub]
    GH -->|webhook, HMAC-SHA256 signed| WH[WebhookController]
    subgraph Backend [Spring Boot backend]
        WH --> RS[PullRequestReviewService<br/>@Async]
        WH --> BS[BuildErrorService<br/>@Async]
        WH --> IS[IndexingService<br/>@Async]
        RS --> SEC[SecurityCheckService<br/>detect + mask secrets]
        RS --> CTX[ContextBuilderService<br/>JavaParser + call map]
        CTX --> BCD[BreakingChangeDetector<br/>rule, no AI]
        CTX --> HS[HybridSearchService<br/>FULLTEXT + cosine + RRF]
        RS --> AI[SpringAiReviewService<br/>ChatClient .entity]
        RS --> GG[GroundingGuard]
        RS --> RISK[RiskService]
        RS --> CB[CommentBuilder + SuggestionService]
        CHAT[RagChatService] --> HS
        CHAT --> AI
        CHAT --> GG
    end
    AI <-->|JSON| GEM[(Google Gemini)]
    IS -->|embeddings| GEM
    CB -->|summary comment + suggested changes| GH
    Backend <--> DB[(MySQL 8<br/>reviews, chunks, call map)]
    UI[React dashboard] <-->|REST + JWT| Backend
    User([User]) --> UI
```

## 2. Use case diagram

```mermaid
flowchart LR
    U([User])
    G([GitHub])
    A([Gemini AI])
    U --- UC1((Sign in with GitHub))
    U --- UC2((Add repository))
    U --- UC3((Build knowledge base))
    U --- UC4((View dashboard & reviews))
    U --- UC5((Ask MergeMate))
    U --- UC6((Export CSV))
    U --- UC7((Apply one-click suggestion))
    G --- UC8((Send PR / build events))
    G --- UC7
    UC9((Review pull request)) --- A
    UC10((Explain failed build)) --- A
    UC5 --- A
    UC3 --- A
    UC8 --> UC9
    UC8 --> UC10
```

## 3. ER diagram

```mermaid
erDiagram
    USERS ||--o{ REPOSITORIES : owns
    USERS ||--o{ CHAT_MESSAGES : asks
    REPOSITORIES ||--o{ REVIEWS : has
    REPOSITORIES ||--o{ BUILD_ERRORS : has
    REPOSITORIES ||--o{ RAG_CHUNKS : "knowledge base"
    REPOSITORIES ||--o{ CODE_REFERENCES : "call map"
    REPOSITORIES ||--o{ CHAT_MESSAGES : about
    REVIEWS ||--o{ REVIEW_ISSUES : contains
    REVIEWS ||--o{ SECURITY_ALERTS : contains
    USERS { bigint id PK
        bigint github_id UK
        string login
        text github_token_enc }
    REPOSITORIES { bigint id PK
        bigint user_id FK
        string full_name
        string webhook_secret
        bigint webhook_id
        string index_status
        int chunk_count }
    REVIEWS { bigint id PK
        bigint repo_id FK
        int pr_number
        string commit_sha
        string risk_level
        int score
        int changed_methods
        int context_chunks_used
        int breaking_changes
        int findings_blocked
        int suggestions_posted }
    REVIEW_ISSUES { bigint id PK
        bigint review_id FK
        string file_name
        int line_number
        string issue_type
        string source
        text suggested_code
        string related_file
        int related_line }
    SECURITY_ALERTS { bigint id PK
        bigint review_id FK
        string file_name
        int line_number
        string alert_type }
    BUILD_ERRORS { bigint id PK
        bigint repo_id FK
        bigint run_id UK
        string error_type
        text explanation
        text fix }
    RAG_CHUNKS { bigint id PK
        bigint repo_id
        string chunk_type
        string file_path
        string method_name
        mediumtext search_text "FULLTEXT"
        mediumblob embedding }
    CODE_REFERENCES { bigint id PK
        bigint repo_id
        string caller_file
        string caller_method
        int call_line
        string called_method
        int arg_count }
    CHAT_MESSAGES { bigint id PK
        bigint user_id FK
        bigint repo_id
        text question
        text answer
        json sources }
```

## 4. Class diagram (main services)

```mermaid
classDiagram
    class PullRequestReviewService { +reviewAsync(repoId, pr) +review(repoId, pr) Review }
    class ContextBuilderService { +build(repo, title, files, source) ReviewContext }
    class BreakingChangeDetector { +detect(changed, callersOf, changedFiles, headParsed) List~Finding~ }
    class AiReviewService { <<interface>> +review(prompt) +explainBuild(...) +answerQuestion(...) }
    class SpringAiReviewService
    class FakeAiService
    class GitHubClient { <<interface>> +listPullRequestFiles() +createIssueComment() +createReview() +getTree() }
    class RealGitHubClient
    class FakeGitHubClient
    class GroundingGuard { +checkReview(issues, files, refs) +checkCitations(answer, k) }
    class HybridSearchService { +search(repoId, query, k, types, mode) }
    class KeywordSearchService
    class VectorSearchService
    class EmbeddingService { <<interface>> +embed(texts) }
    class IndexingService { +index(repoId) +addChunk(repoId, chunk) }
    class JavaCodeParser { +parse(path, source) ParsedFile }
    AiReviewService <|.. SpringAiReviewService
    AiReviewService <|.. FakeAiService
    GitHubClient <|.. RealGitHubClient
    GitHubClient <|.. FakeGitHubClient
    PullRequestReviewService --> ContextBuilderService
    PullRequestReviewService --> AiReviewService
    PullRequestReviewService --> GroundingGuard
    PullRequestReviewService --> GitHubClient
    ContextBuilderService --> BreakingChangeDetector
    ContextBuilderService --> JavaCodeParser
    ContextBuilderService --> HybridSearchService
    HybridSearchService --> KeywordSearchService
    HybridSearchService --> VectorSearchService
    VectorSearchService --> EmbeddingService
    IndexingService --> JavaCodeParser
    IndexingService --> EmbeddingService
```

## 5. Sequence: PR opened → context-aware review

```mermaid
sequenceDiagram
    participant GH as GitHub
    participant W as WebhookController
    participant R as PullRequestReviewService
    participant C as ContextBuilder + Detector
    participant DB as MySQL
    participant AI as Gemini (Spring AI)
    GH->>W: pull_request opened (signed)
    W->>W: verify X-Hub-Signature-256
    W-->>GH: 202 Accepted
    W->>R: reviewAsync(repo, pr)
    R->>GH: list PR files (diffs)
    R->>R: DiffParser + SecurityCheck (mask secrets)
    R->>GH: file contents at base and head SHA
    R->>C: changed methods?
    C->>DB: callers (code_references) + hybrid search (rag_chunks)
    C-->>R: breaking changes (rule) + related code [C1..C8]
    R->>AI: masked diff + changed methods + related code
    AI-->>R: JSON → AiReviewResult record
    R->>R: GroundingGuard → RiskService
    R->>GH: one review with ```suggestion blocks (event COMMENT)
    R->>GH: create / update summary comment
    R->>DB: save review, issues, alerts (+ knowledge-base chunk)
```

## 6. Sequence: Ask MergeMate

```mermaid
sequenceDiagram
    participant U as User (React)
    participant C as RagController
    participant S as RagChatService
    participant H as HybridSearchService
    participant DB as MySQL
    participant AI as Gemini
    U->>C: POST /api/rag/{repo}/ask (JWT)
    C->>S: ask(user, repo, question)
    S->>H: search(question, k=5)
    H->>DB: MATCH ... AGAINST (keyword top 20)
    H->>H: cosine on cached vectors (top 20)
    H-->>S: RRF top 5 (+ callers from call map)
    S->>AI: question + numbered context [1]..[k]
    AI-->>S: answer with citations
    S->>S: GroundingGuard.checkCitations (retry once if none valid)
    S->>DB: save chat message
    S-->>U: answer + source cards (file:lines, found by)
```

## 7. Knowledge-base pipeline

```mermaid
flowchart LR
    T[Git Trees API<br/>default branch] --> F{file type}
    F -->|.java| JP[JavaParser]
    JP --> MC[METHOD chunks<br/>header + source]
    JP --> CC[CLASS chunks<br/>fields + signatures]
    JP --> CM[(code_references<br/>call map)]
    F -->|.md .yml .properties ...| TC[TEXT chunks<br/>60 lines, 10 overlap]
    RV[(saved reviews)] --> RC[REVIEW chunks]
    BE[(build errors)] --> BC[BUILD_ERROR chunks]
    MC & CC & TC & RC & BC --> M[mask secrets]
    M --> ST[search_text<br/>+ split identifiers] --> FT[(MySQL FULLTEXT)]
    M --> H{content hash<br/>unchanged?}
    H -->|yes| RE[reuse embedding]
    H -->|no| EM[Gemini embedding]
    RE & EM --> V[(embedding BLOB)]
```

## 8. Data flow diagram

Level 0:
```mermaid
flowchart LR
    Dev([Developer]) -- code changes --> GH([GitHub])
    GH -- PR & build events --> MM((MergeMate))
    MM -- comments & suggestions --> GH
    MM -- masked code, prompts --> AI([Gemini])
    AI -- reviews, explanations, vectors --> MM
    User([User]) -- questions, settings --> MM
    MM -- dashboard, answers --> User
```

Level 1:
```mermaid
flowchart TB
    E1([GitHub]) --> P1[1. Verify & route webhook]
    P1 --> P2[2. Review PR]
    P1 --> P3[3. Explain build]
    P1 --> P4[4. Build knowledge base]
    P4 --> D1[(rag_chunks / code_references)]
    D1 --> P2
    P2 --> D2[(reviews / issues / alerts)]
    P3 --> D3[(build_errors)]
    D2 --> P4
    D3 --> P4
    E2([User]) --> P5[5. Ask MergeMate]
    D1 --> P5
    P5 --> D4[(chat_messages)]
    D2 --> P6[6. Dashboard & export]
    D3 --> P6
    P6 --> E2
    P2 --> E1
    P3 --> E1
```

## 9. Activity diagram: review process

```mermaid
flowchart TD
    A([Webhook received]) --> B{signature valid?}
    B -- no --> X([401, nothing saved])
    B -- yes --> C{same commit already reviewed?}
    C -- yes --> Y([skip])
    C -- no --> D[Parse diff, scan & mask secrets]
    D --> E{knowledge base READY?}
    E -- no --> F[diff-only + note]
    E -- yes --> G[changed methods → callers → breaking-change rule<br/>+ related code via hybrid search]
    F --> H[Gemini review → JSON record]
    G --> H
    H --> I{valid JSON?}
    I -- no, retry once failed --> J[rule-based results only]
    I -- yes --> K[Grounding guard: block / move / keep]
    J --> L[Risk level]
    K --> L
    L --> M[Post suggested changes on valid lines]
    M --> N[Create or update summary comment]
    N --> O([Save review in MySQL])
```
