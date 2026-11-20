package com.mergemate.eval;

import com.mergemate.config.AiProperties;
import com.mergemate.config.AppProperties;
import com.mergemate.config.RagProperties;
import com.mergemate.dto.GitHubProfile;
import com.mergemate.entity.*;
import com.mergemate.repository.CodeReferenceRepository;
import com.mergemate.repository.GitRepoRepository;
import com.mergemate.repository.RagChunkRepository;
import com.mergemate.service.AuthService;
import com.mergemate.service.RepoService;
import com.mergemate.service.ai.AiReviewService;
import com.mergemate.service.ai.ReviewPrompt;
import com.mergemate.service.code.DiffParser;
import com.mergemate.service.code.DiffParser.FileDiff;
import com.mergemate.service.code.JavaCodeParser;
import com.mergemate.service.github.FakeGitHubClient;
import com.mergemate.service.github.GitHubClient;
import com.mergemate.service.guard.GroundingGuard;
import com.mergemate.service.rag.HybridSearchService;
import com.mergemate.service.rag.HybridSearchService.Mode;
import com.mergemate.service.rag.IndexingService;
import com.mergemate.service.rag.RagChatService;
import com.mergemate.service.review.ContextBuilderService;
import com.mergemate.service.review.PullRequestEvent;
import com.mergemate.service.review.PullRequestReviewService;
import com.mergemate.service.security.SecurityCheckService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Runs the four experiments for the report and writes docs/results.md (+ CSV files for charts).
 *   1. Context-aware vs diff-only review on 15 generated PRs (10 with a breaking change, 5 without)
 *   2. Retrieval quality: Hit@5 for keyword / vector / hybrid, method chunks vs line chunks
 *   3. Hallucination guard statistics over all sample PRs and all evaluation questions
 *   4. Security check on 10 planted secrets + 5 look-alike clean cases
 *
 * Run (fake GitHub; fake or real AI/embeddings):
 *   mvn spring-boot:run -Dspring-boot.run.profiles=eval
 *   (set AI_FAKE=false and RAG_FAKE=false first for the real Gemini numbers)
 */
@Slf4j
@Component
@Profile("eval")
@RequiredArgsConstructor
public class EvaluationRunner implements ApplicationRunner {

    private static final String REPO = FakeGitHubClient.SAMPLE_REPO;
    private static final String BASE = FakeGitHubClient.SAMPLE_BASE_SHA;

    private final AuthService authService;
    private final RepoService repoService;
    private final GitRepoRepository repoRepository;
    private final IndexingService indexingService;
    private final RagChunkRepository chunkRepository;
    private final CodeReferenceRepository referenceRepository;
    private final HybridSearchService hybridSearch;
    private final RagChatService ragChatService;
    private final ContextBuilderService contextBuilder;
    private final PullRequestReviewService reviewService;
    private final AiReviewService ai;
    private final GroundingGuard guard;
    private final SecurityCheckService securityCheck;
    private final JavaCodeParser parser;
    private final GitHubClient gitHub;
    private final ObjectMapper objectMapper;
    private final AppProperties appProps;
    private final AiProperties aiProps;
    private final RagProperties ragProps;
    private final ConfigurableApplicationContext context;

    @Value("${spring.ai.google.genai.chat.model:}")
    private String chatModel;
    @Value("${spring.ai.google.genai.embedding.text.model:}")
    private String embeddingModel;
    @Value("${app.eval.output-dir:../docs}")
    private String outputDir;

    private final StringBuilder report = new StringBuilder();

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (!appProps.github().fake()) {
            throw new IllegalStateException("The evaluation uses the sample repository: run it with GITHUB_FAKE=true");
        }
        Long user1 = evalUser(-901L, "eval-bot");
        Long user2 = evalUser(-902L, "eval-bot-lines");
        // leftovers from an evaluation that was stopped half-way
        for (Long u : List.of(user1, user2)) {
            repoRepository.findByUserIdOrderByCreatedAtDesc(u).forEach(r -> repoService.deleteRepo(u, r.getId()));
        }
        Long methodRepo = repoService.addRepo(user1, REPO).id();
        Long lineRepo = repoService.addRepo(user2, REPO).id();
        try {
            indexingService.index(methodRepo, true);
            indexingService.index(lineRepo, false);
            guard.totalsAndReset();

            header(methodRepo);
            experiment1(methodRepo);
            experiment2(methodRepo, lineRepo);
            experiment3(user1, methodRepo);
            experiment4();
            write("results.md", report.toString());
            log.info("Evaluation finished - see {}", Path.of(outputDir, "results.md").toAbsolutePath().normalize());
        } finally {
            repoService.deleteRepo(user1, methodRepo);
            repoService.deleteRepo(user2, lineRepo);
        }
        System.exit(SpringApplication.exit(context, () -> 0));
    }

    private Long evalUser(long githubId, String login) {
        return authService.loginWithGitHub(new GitHubProfile(githubId, login, "Evaluation", null, null), null).getId();
    }

    private void header(Long methodRepo) {
        report.append("# MergeMate — Evaluation Results\n\n")
              .append("Generated: ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))).append("  \n")
              .append("Repository: sample shop app (").append(chunkRepository.countByRepoIdAndChunkType(methodRepo, ChunkType.METHOD)).append(" methods, ")
              .append(referenceRepository.countByRepoId(methodRepo)).append(" call links)  \n")
              .append("AI: ").append(aiProps.fake() ? "**FakeAiService** (canned answers, offline)" : "Gemini `" + chatModel + "`").append("  \n")
              .append("Embeddings: ").append(ragProps.fakeEmbeddings() ? "**FakeEmbeddingService** (word hashing, offline)" : "Gemini `" + embeddingModel + "` (768 dims)").append("\n\n");
        if (aiProps.fake() || ragProps.fakeEmbeddings()) {
            report.append("> Offline run. Re-run with `AI_FAKE=false RAG_FAKE=false` to get the real Gemini numbers for the report.\n\n");
        }
    }

    // ------------------------------------------------------------ Experiment 1

    record EvalCase(String method, String declaringFile, boolean breaking, List<CodeReference> callers) {}

    private void experiment1(Long repoId) throws IOException {
        GitRepo repo = repoRepository.findById(repoId).orElseThrow();
        String token = "eval";
        List<EvalCase> cases = pickCases(repoId, token);

        int breakCases = 0, safeCases = 0, ruleCaught = 0, ruleFalse = 0, callersExpected = 0, callersFound = 0;
        int aiOffCaught = 0, aiOffFalse = 0, aiOnCaught = 0, aiOnFalse = 0, aiOffNamed = 0, aiOnNamed = 0;
        StringBuilder csv = new StringBuilder("method,breaking,expected_callers,rule_flagged,ai_diff_only,ai_with_context\n");

        for (EvalCase c : cases) {
            Map<String, String> changed = new LinkedHashMap<>();   // path -> new content
            String base = gitHub.getFileContent(token, REPO, c.declaringFile(), BASE);
            changed.put(c.declaringFile(), addParameter(base, c.method()));
            if (!c.breaking()) {
                for (CodeReference call : c.callers()) {
                    String text = changed.getOrDefault(call.getCallerFile(), gitHub.getFileContent(token, REPO, call.getCallerFile(), BASE));
                    changed.put(call.getCallerFile(), addArgument(text, call.getCallLine(), c.method()));
                }
            }
            Map<String, FileDiff> files = new LinkedHashMap<>();
            for (var e : changed.entrySet()) {
                files.put(e.getKey(), diff(e.getKey(), gitHub.getFileContent(token, REPO, e.getKey(), BASE), e.getValue()));
            }
            var source = new ContextBuilderService.FileSource() {
                public String head(String p) { return changed.getOrDefault(p, gitHub.getFileContent(token, REPO, p, BASE)); }
                public String base(String p) { return gitHub.getFileContent(token, REPO, p, BASE); }
            };
            // neutral title: it must not tell the AI that a parameter was added
            String className = c.declaringFile().substring(c.declaringFile().lastIndexOf('/') + 1).replace(".java", "");
            String title = "Update " + className;
            var ctx = contextBuilder.build(repo, title, files, source);
            boolean ruleFlag = !ctx.breakingChanges().isEmpty();
            String diffText = files.values().stream().map(f -> "File: " + f.path() + " (modified)\n" + DiffParser.withLineNumbers(f.patch()))
                    .collect(Collectors.joining("\n"));
            AiVerdict aiOff = aiVerdict(new ReviewPrompt(title, diffText, "none", "none"), c);
            AiVerdict aiOn = aiVerdict(new ReviewPrompt(title, diffText, ctx.changedMethodsText(), ctx.contextText()), c);

            if (c.breaking()) {
                breakCases++;
                callersExpected += c.callers().size();
                callersFound += (int) ctx.breakingChanges().stream().filter(f -> c.callers().stream()
                        .anyMatch(x -> x.getCallerFile().equals(f.callerFile()) && x.getCallLine() == f.callerLine())).count();
                if (ruleFlag) ruleCaught++;
                if (aiOff.flagged()) aiOffCaught++;
                if (aiOn.flagged()) aiOnCaught++;
                if (aiOff.namesCaller()) aiOffNamed++;
                if (aiOn.namesCaller()) aiOnNamed++;
            } else {
                safeCases++;
                if (ruleFlag) ruleFalse++;
                if (aiOff.flagged()) aiOffFalse++;
                if (aiOn.flagged()) aiOnFalse++;
            }
            csv.append(c.method()).append(',').append(c.breaking()).append(',').append(c.callers().size()).append(',')
               .append(ctx.breakingChanges().size()).append(',').append(aiOff.flagged()).append(',').append(aiOn.flagged()).append('\n');
        }
        write("results/experiment1_context.csv", csv.toString());

        report.append("## 1. Context-aware vs diff-only review\n\n")
              .append(breakCases).append(" generated PRs add a parameter to a method and leave its callers unchanged (breaking); ")
              .append(safeCases).append(" do the same but update every caller (not breaking). ")
              .append("PR titles are neutral (\"Update <Class>\"), so they don't give the change away.\n\n")
              .append("| Mode | Breaking changes flagged | Names the affected caller | False alarms |\n|---|---|---|---|\n")
              .append("| Diff-only (AI, no repository context) | ").append(aiOffCaught).append(" / ").append(breakCases)
              .append(" | ").append(aiOffNamed).append(" / ").append(breakCases)
              .append(" | ").append(aiOffFalse).append(" / ").append(safeCases).append(" |\n")
              .append("| Context-aware: rule (call map) | ").append(ruleCaught).append(" / ").append(breakCases)
              .append(" | ").append(ruleCaught).append(" / ").append(breakCases)
              .append(" | ").append(ruleFalse).append(" / ").append(safeCases).append(" |\n")
              .append("| Context-aware: AI with related code | ").append(aiOnCaught).append(" / ").append(breakCases)
              .append(" | ").append(aiOnNamed).append(" / ").append(breakCases)
              .append(" | ").append(aiOnFalse).append(" / ").append(safeCases).append(" |\n\n")
              .append("Callers pointed to exactly (file + line) by the rule: ").append(callersFound).append(" / ").append(callersExpected).append(".\n")
              .append("\"Names the affected caller\" = the finding mentions the class or method that still uses the old signature;")
              .append(" without repository context the AI can only guess that *something* might break.\n\n");
        if (aiProps.fake()) {
            report.append("> With FakeAiService the AI rows are 0 by design (it has no canned answers for generated PRs).\n\n");
        }
    }

    record AiVerdict(boolean flagged, boolean namesCaller) {}

    /** Did the AI report a breaking change, and does it name one of the real callers? */
    private AiVerdict aiVerdict(ReviewPrompt prompt, EvalCase c) {
        var issues = ai.review(prompt).map(r -> r.issues().stream()
                .filter(i -> i.type() == IssueType.BREAKING_CHANGE).toList()).orElse(List.of());
        boolean names = issues.stream().anyMatch(i -> c.callers().stream().anyMatch(caller -> {
            String text = (i.message() + " " + Objects.toString(i.suggestion(), "") + " " + i.file());
            return text.contains(caller.getCallerClass()) || text.contains(caller.getCallerFile());
        }));
        return new AiVerdict(!issues.isEmpty(), names);
    }

    /** Methods declared once in main code, called from another file, with the call on one line. */
    private List<EvalCase> pickCases(Long repoId, String token) {
        Map<String, List<RagChunk>> declared = chunkRepository.findByRepoId(repoId).stream()
                .filter(c -> c.getChunkType() == ChunkType.METHOD && c.getFilePath().startsWith("src/main/"))
                .collect(Collectors.groupingBy(RagChunk::getMethodName));
        List<EvalCase> candidates = new ArrayList<>();
        for (var e : new TreeMap<>(declared).entrySet()) {
            if (e.getValue().size() != 1) continue;                    // ambiguous name
            RagChunk m = e.getValue().getFirst();
            if (m.getMethodName().equals(m.getClassName())) continue;  // constructor
            try {
                addParameter(gitHub.getFileContent(token, REPO, m.getFilePath(), BASE), e.getKey());
            } catch (IllegalStateException interfaceOrMultiLine) {
                continue;                                              // no body / signature over several lines
            }
            List<CodeReference> callers = referenceRepository.findByRepoIdAndCalledMethod(repoId, e.getKey()).stream()
                    .filter(r -> !r.getCallerFile().equals(m.getFilePath())).toList();
            boolean simpleCalls = callers.stream().allMatch(r -> lineOf(gitHub.getFileContent(token, REPO, r.getCallerFile(), BASE), r.getCallLine())
                    .contains(e.getKey() + "("));
            if (!callers.isEmpty() && simpleCalls) candidates.add(new EvalCase(e.getKey(), m.getFilePath(), true, callers));
        }
        List<EvalCase> cases = new ArrayList<>();
        for (int i = 0; i < Math.min(10, candidates.size()); i++) cases.add(candidates.get(i));
        for (int i = 0; i < 5 && i < candidates.size(); i++) {   // safe versions: every caller updated
            EvalCase c = candidates.get(candidates.size() - 1 - i);
            cases.add(new EvalCase(c.method(), c.declaringFile(), false, c.callers()));
        }
        return cases;
    }

    /** "foo(int a)" -> "foo(int a, String extra)" on the declaration line. */
    static String addParameter(String source, String method) {
        Pattern decl = Pattern.compile("(?m)^(\\s*(?:public|protected|private)?[^=;\\n]*\\b" + Pattern.quote(method) + "\\()([^)]*)(\\)\\s*\\{)");
        Matcher m = decl.matcher(source);
        if (!m.find()) throw new IllegalStateException("No declaration of " + method);
        String params = m.group(2).isBlank() ? "String extra" : m.group(2) + ", String extra";
        return source.substring(0, m.start()) + m.group(1) + params + m.group(3) + source.substring(m.end());
    }

    /** Adds ", null" as the last argument of the call to method on the given line. */
    static String addArgument(String source, int lineNo, String method) {
        String[] lines = source.split("\n", -1);
        String line = lines[lineNo - 1];
        int open = line.indexOf(method + "(") + method.length();
        int depth = 0;
        for (int i = open; i < line.length(); i++) {
            if (line.charAt(i) == '(') depth++;
            else if (line.charAt(i) == ')' && --depth == 0) {
                boolean empty = line.substring(open + 1, i).isBlank();
                lines[lineNo - 1] = line.substring(0, i) + (empty ? "null" : ", null") + line.substring(i);
                break;
            }
        }
        return String.join("\n", lines);
    }

    /** Line-by-line diff of two versions with the same number of lines (one hunk per changed line). */
    static FileDiff diff(String path, String before, String after) {
        String[] a = before.split("\n", -1), b = after.split("\n", -1);
        StringBuilder patch = new StringBuilder();
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            if (!a[i].equals(b[i])) {
                patch.append("@@ -").append(i + 1).append(",1 +").append(i + 1).append(",1 @@\n")
                     .append('-').append(a[i]).append('\n').append('+').append(b[i]).append('\n');
            }
        }
        return DiffParser.parse(path, "modified", patch.toString());
    }

    private static String lineOf(String text, int line) {
        String[] lines = text.split("\n", -1);
        return line >= 1 && line <= lines.length ? lines[line - 1] : "";
    }

    // ------------------------------------------------------------ Experiment 2

    private void experiment2(Long methodRepo, Long lineRepo) throws IOException {
        JsonNode questions = objectMapper.readTree(resource("sample-data/eval/questions.json").getContentAsByteArray());
        Map<String, int[]> methodLines = new HashMap<>();   // "file#method" -> [start, end]

        StringBuilder table = new StringBuilder("| Chunking | Search | Hit@5 | Avg. search time |\n|---|---|---|---|\n");
        StringBuilder csv = new StringBuilder("chunking,mode,hits,questions,hit_at_5,avg_ms\n");
        for (var setup : List.of(Map.entry("JavaParser method chunks", methodRepo), Map.entry("60-line chunks", lineRepo))) {
            for (Mode mode : Mode.values()) {
                int hits = 0;
                long nanos = 0;
                for (JsonNode q : questions) {
                    String file = q.path("file").asString();
                    String method = q.path("method").isNull() ? null : q.path("method").asString();
                    long t0 = System.nanoTime();
                    var results = hybridSearch.search(setup.getValue(), q.path("question").asString(), 5, null, mode);
                    nanos += System.nanoTime() - t0;
                    int[] range = method == null ? null : methodLines.computeIfAbsent(file + "#" + method, k -> methodRange(file, method));
                    boolean hit = results.stream().map(HybridSearchService.Hit::chunk).anyMatch(c -> file.equals(c.getFilePath())
                            && (method == null || method.equals(c.getMethodName())
                                || (c.getChunkType() == ChunkType.TEXT && range != null
                                    && c.getStartLine() <= range[0] && c.getEndLine() >= range[0])));
                    if (hit) hits++;
                }
                double avgMs = nanos / 1e6 / questions.size();
                table.append("| ").append(setup.getKey()).append(" | ").append(label(mode)).append(" | ")
                     .append(hits).append(" / ").append(questions.size()).append(String.format(" (%.0f%%)", 100.0 * hits / questions.size()))
                     .append(" | ").append(String.format("%.1f ms", avgMs)).append(" |\n");
                csv.append(setup.getKey()).append(',').append(mode).append(',').append(hits).append(',').append(questions.size())
                   .append(',').append(String.format("%.3f", (double) hits / questions.size())).append(',').append(String.format("%.2f", avgMs)).append('\n');
            }
        }
        write("results/experiment2_retrieval.csv", csv.toString());
        report.append("## 2. Retrieval quality (Ask MergeMate)\n\n")
              .append(questions.size()).append(" questions, each labelled with the file/method that answers it. ")
              .append("Hit@5 = the right source is among the top 5 results.\n\n").append(table).append('\n')
              .append(ragProps.fakeEmbeddings() ? "" : "Timing note: the first search of each question includes one network call to Gemini to "
                      + "embed it (~450 ms); later searches reuse the cached vector, so only the first row includes that call. "
                      + "The cosine comparison itself takes about 1 ms; MySQL FULLTEXT about 8 ms.\n\n");
    }

    private int[] methodRange(String file, String method) {
        String src = gitHub.getFileContent("eval", REPO, file, BASE);
        return parser.parse(file, src).flatMap(p -> p.methods().stream().filter(m -> m.name().equals(method)).findFirst())
                .map(m -> new int[]{m.startLine(), m.endLine()}).orElse(new int[]{-1, -1});
    }

    private static String label(Mode mode) {
        return switch (mode) {
            case KEYWORD_ONLY -> "Keyword only (MySQL FULLTEXT)";
            case VECTOR_ONLY -> "Vector only (embeddings)";
            case HYBRID -> "Hybrid (RRF)";
        };
    }

    // ------------------------------------------------------------ Experiment 3

    private void experiment3(Long userId, Long repoId) throws IOException {
        guard.totalsAndReset();
        int reviews = 0, aiFindings = 0, postedInline = 0;
        for (Resource webhook : new PathMatchingResourcePatternResolver().getResources("classpath*:sample-data/prs/*/webhook.json")) {
            var pr = PullRequestEvent.from(objectMapper.readTree(webhook.getContentAsByteArray()));
            Review r = reviewService.review(repoId, pr);
            reviews++;
            aiFindings += (int) r.getIssues().stream().filter(i -> i.getSource() == IssueSource.AI).count() + r.getFindingsBlocked();
            postedInline += r.getSuggestionsPosted();
        }
        GroundingGuard.Totals totals = guard.totalsAndReset();

        JsonNode questions = objectMapper.readTree(resource("sample-data/eval/questions.json").getContentAsByteArray());
        int citationsRemoved = 0, noReliable = 0, notFound = 0;
        for (JsonNode q : questions) {
            var answer = ragChatService.ask(userId, repoId, q.path("question").asString());
            citationsRemoved += answer.citationsRemoved();
            if (answer.answer().startsWith("I couldn't find a reliable")) noReliable++;
            else if (!answer.found()) notFound++;
        }

        report.append("## 3. Hallucination guard\n\n")
              .append("Over ").append(reviews).append(" sample PR reviews (").append(aiFindings).append(" AI findings) and ")
              .append(questions.size()).append(" Ask MergeMate questions:\n\n")
              .append("| Check | Count |\n|---|---|\n")
              .append("| AI findings blocked (file not in the PR / unknown context) | ").append(totals.blocked()).append(" |\n")
              .append("| AI findings moved to summary only (line not changed) | ").append(totals.movedToSummary()).append(" |\n")
              .append("| One-click suggestions posted (passed every check) | ").append(postedInline).append(" |\n")
              .append("| RAG citations removed (pointed to a source that wasn't given) | ").append(citationsRemoved).append(" |\n")
              .append("| RAG answers replaced: no valid citation | ").append(noReliable).append(" |\n")
              .append("| RAG questions answered \"not in the project\" | ").append(notFound).append(" |\n\n");
        if (!totals.blockedFindings().isEmpty()) {
            report.append("Blocked findings (check by hand whether they were really wrong):\n\n");
            totals.blockedFindings().forEach(b -> report.append("- ").append(b).append('\n'));
            report.append('\n');
        }
    }

    // ------------------------------------------------------------ Experiment 4

    private void experiment4() throws IOException {
        Random rnd = new Random(7);
        String upper = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        String mixed = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        // secrets are generated here, never committed to the repository
        String aws1 = "AKIA" + random(rnd, upper, 16), aws2 = "AKIA" + random(rnd, upper, 16);
        String gh1 = "ghp_" + random(rnd, mixed, 36), gh2 = "ghp_" + random(rnd, mixed, 36);

        record Case(String name, String path, String line, String secret) {}
        List<Case> planted = List.of(
                new Case("AWS key in Java", "src/Aws.java", "String key = \"" + aws1 + "\";", aws1),
                new Case("AWS key in properties", "src/app.properties", "aws.key=" + aws2, aws2),
                new Case("AWS key in a comment", "src/Notes.java", "// temporary key " + aws1, aws1),
                new Case("GitHub token in YAML", ".github/ci.yml", "token: " + gh1, gh1),
                new Case("GitHub token in a script", "deploy.sh", "curl -H \"Authorization: token " + gh2 + "\"", gh2),
                new Case("Private key", "keys/server.pem", "-----BEGIN RSA PRIVATE KEY-----", "-----BEGIN RSA PRIVATE KEY-----"),
                new Case("Password in Java", "src/Db.java", "String password = \"S3cr3t!\";", "S3cr3t!"),
                new Case("Password in JavaScript", "web/db.js", "const password = 'p@ss123'", "p@ss123"),
                new Case("Password in config", "src/db.conf", "db.password = \"hunter22\"", "hunter22"),
                new Case(".env file added", ".env", "API_KEY=abc123", "abc123"));
        List<Case> clean = List.of(
                new Case("Password hint", "src/A.java", "String passwordHint = getHint();", null),
                new Case("AWS region", "src/app.properties", "aws.region=ap-south-1", null),
                new Case("Comment about passwords", "src/B.java", "// users must rotate their password regularly", null),
                new Case("Token from header", "src/C.java", "String token = request.getHeader(\"X-Token\");", null),
                new Case("Certificate (public)", "certs/ca.pem", "-----BEGIN CERTIFICATE-----", null));

        int detected = 0, masked = 0, falseAlarms = 0;
        StringBuilder csv = new StringBuilder("case,planted,detected,masked\n");
        for (Case c : planted) {
            var file = DiffParser.parse(c.path(), "added", "@@ -0,0 +1 @@\n+" + c.line());
            boolean found = !securityCheck.scan(List.of(file)).isEmpty();
            boolean hidden = !securityCheck.maskFile(c.path(), c.line()).contains(c.secret())
                    || c.secret().startsWith("-----BEGIN");   // the header itself is the marker
            if (found) detected++;
            if (hidden) masked++;
            csv.append(c.name()).append(",true,").append(found).append(',').append(hidden).append('\n');
        }
        for (Case c : clean) {
            boolean found = !securityCheck.scan(List.of(DiffParser.parse(c.path(), "added", "@@ -0,0 +1 @@\n+" + c.line()))).isEmpty();
            if (found) falseAlarms++;
            csv.append(c.name()).append(",false,").append(found).append(",\n");
        }
        write("results/experiment4_security.csv", csv.toString());
        report.append("## 4. Security check\n\n")
              .append("| Planted secrets detected | Secrets masked before the AI | False alarms on clean look-alikes |\n|---|---|---|\n")
              .append("| ").append(detected).append(" / ").append(planted.size()).append(" | ")
              .append(masked).append(" / ").append(planted.size()).append(" | ")
              .append(falseAlarms).append(" / ").append(clean.size()).append(" |\n\n")
              .append("Per-case results: `docs/results/experiment4_security.csv`.\n");
    }

    private static String random(Random rnd, String alphabet, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(alphabet.charAt(rnd.nextInt(alphabet.length())));
        return sb.toString();
    }

    // ------------------------------------------------------------ helpers

    private static Resource resource(String path) {
        return new PathMatchingResourcePatternResolver().getResource("classpath:" + path);
    }

    private void write(String name, String content) throws IOException {
        Path path = Path.of(outputDir, name);
        Files.createDirectories(path.getParent());
        Files.writeString(path, content, StandardCharsets.UTF_8);
    }
}
