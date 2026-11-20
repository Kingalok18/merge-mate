package com.mergemate.service.review;

import com.mergemate.config.ReviewProperties;
import com.mergemate.entity.ChunkType;
import com.mergemate.entity.GitRepo;
import com.mergemate.entity.IndexStatus;
import com.mergemate.entity.RagChunk;
import com.mergemate.service.code.DiffParser.FileDiff;
import com.mergemate.service.code.JavaCodeParser;
import com.mergemate.service.code.JavaCodeParser.MethodInfo;
import com.mergemate.service.code.JavaCodeParser.ParsedFile;
import com.mergemate.service.rag.CallMapService;
import com.mergemate.service.rag.HybridSearchService;
import com.mergemate.service.review.BreakingChangeDetector.ChangedMethod;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Makes the review "context-aware":
 *  1. parse the base and head version of every changed .java file (JavaParser)
 *  2. changed methods = head methods overlapping the changed lines (+ deleted methods)
 *  3. breaking changes = rule check against the call map (BreakingChangeDetector)
 *  4. related code for the AI: the callers' method chunks + hybrid search on
 *     "PR title + changed method names" (max 8 pieces, ~12,000 characters), labelled [C1], [C2], ...
 * Needs the knowledge base (READY); otherwise the review is diff-only.
 */
@Service
@RequiredArgsConstructor
public class ContextBuilderService {

    /** Where the old (base) and new (head) text of a file comes from - GitHub, or test data. */
    public interface FileSource {
        String head(String path);

        String base(String path);
    }

    public record RelatedCode(String label, String filePath, Integer startLine, Integer endLine,
                              String title, String content) {}

    public record ReviewContext(boolean available, List<ChangedMethod> changedMethods,
                                List<BreakingChangeDetector.Finding> breakingChanges, List<RelatedCode> related) {

        public String changedMethodsText() {
            if (changedMethods.isEmpty()) return "none";
            return changedMethods.stream().map(m -> m.className() + "." + m.signature()
                    + (m.deleted() ? " (deleted)" : m.signatureChanged()
                       ? " (parameters changed: was " + m.oldParamCount() + ")" : ""))
                    .collect(Collectors.joining("; "));
        }

        public String contextText() {
            if (related.isEmpty()) return "none";
            return related.stream().map(r -> "[" + r.label() + "] " + r.content()).collect(Collectors.joining("\n\n"));
        }

        public Set<String> refs() {
            return related.stream().map(RelatedCode::label).collect(Collectors.toSet());
        }
    }

    private static final int SEARCH_HITS = 3;

    private final JavaCodeParser parser;
    private final BreakingChangeDetector detector;
    private final CallMapService callMap;
    private final HybridSearchService hybridSearch;
    private final ReviewProperties props;

    public ReviewContext build(GitRepo repo, String prTitle, Map<String, FileDiff> files, FileSource source) {
        Map<String, Optional<ParsedFile>> headParsed = new HashMap<>();
        List<ChangedMethod> changed = new ArrayList<>();

        for (FileDiff file : files.values()) {
            if (!file.path().endsWith(".java")) continue;
            Optional<ParsedFile> head = parse(file.path(), "removed".equals(file.status()) ? null : source.head(file.path()));
            Optional<ParsedFile> base = parse(file.path(), "added".equals(file.status()) ? null : source.base(file.path()));
            headParsed.put(file.path(), head);
            changed.addAll(changedMethods(file, head, base));
        }

        boolean ready = repo.getIndexStatus() == IndexStatus.READY;
        if (!ready) {
            return new ReviewContext(false, changed, List.of(), List.of());
        }

        var breaking = detector.detect(changed, name -> callMap.callersOf(repo.getId(), name), files.keySet(),
                path -> headParsed.getOrDefault(path, Optional.empty()));
        return new ReviewContext(true, changed, breaking, relatedCode(repo, prTitle, changed, files.keySet()));
    }

    /** Head methods whose lines overlap the changed lines, plus methods that exist only in base (deleted). */
    static List<ChangedMethod> changedMethods(FileDiff file, Optional<ParsedFile> head, Optional<ParsedFile> base) {
        List<MethodInfo> headMethods = head.map(ParsedFile::methods).orElse(List.of());
        List<MethodInfo> baseMethods = base.map(ParsedFile::methods).orElse(List.of());
        List<ChangedMethod> result = new ArrayList<>();

        for (MethodInfo m : headMethods) {
            boolean touched = file.addedLines().keySet().stream().anyMatch(l -> l >= m.startLine() && l <= m.endLine());
            if (!touched) continue;
            Set<Integer> headCounts = paramCounts(headMethods, m.className(), m.name());
            // signature changed = an old version (parameter count) of this method no longer exists
            Optional<MethodInfo> removedVersion = sameName(baseMethods, m.className(), m.name()).stream()
                    .filter(b -> !headCounts.contains(b.paramCount())).findFirst();
            boolean signatureChanged = removedVersion.isPresent();
            int oldCount = removedVersion.map(MethodInfo::paramCount).orElse(m.paramCount());
            result.add(new ChangedMethod(file.path(), m.className(), m.name(), m.signature(), oldCount, headCounts,
                    signatureChanged, false, m.startLine()));
        }
        for (MethodInfo b : baseMethods) {
            if (sameName(headMethods, b.className(), b.name()).isEmpty()) {
                result.add(new ChangedMethod(file.path(), b.className(), b.name(), b.signature(), b.paramCount(),
                        Set.of(), false, true, b.startLine()));
            }
        }
        return result;
    }

    /** Caller chunks first (they show how the method is used), then search hits. Capped by count and size. */
    private List<RelatedCode> relatedCode(GitRepo repo, String prTitle, List<ChangedMethod> changed, Set<String> changedFiles) {
        Map<Long, RagChunk> chunks = new LinkedHashMap<>();
        for (ChangedMethod m : changed) {
            for (var call : callMap.callersOf(repo.getId(), m.name())) {
                if (call.getCallerFile().equals(m.file()) && m.name().equals(call.getCallerMethod())) continue;
                callMap.chunkContaining(repo.getId(), call).ifPresent(c -> chunks.putIfAbsent(c.getId(), c));
            }
        }
        String query = prTitle + " " + changed.stream().map(ChangedMethod::name).distinct().collect(Collectors.joining(" "));
        for (var hit : hybridSearch.search(repo.getId(), query, SEARCH_HITS,
                Set.of(ChunkType.METHOD, ChunkType.CLASS, ChunkType.TEXT))) {
            // the PR already shows changed files; context is about the REST of the repository
            if (hit.chunk().getFilePath() == null || !changedFiles.contains(hit.chunk().getFilePath())) {
                chunks.putIfAbsent(hit.chunk().getId(), hit.chunk());
            }
        }

        List<RelatedCode> related = new ArrayList<>();
        int chars = 0;
        for (RagChunk c : chunks.values()) {
            if (related.size() >= props.maxContextChunks() || chars + c.getContent().length() > props.maxContextChars()) break;
            String label = "C" + (related.size() + 1);
            String title = (c.getClassName() != null ? c.getClassName() + (c.getMethodName() != null ? "." + c.getMethodName() : "") : c.getFilePath())
                    + " (" + c.getFilePath() + (c.getStartLine() != null ? ":" + c.getStartLine() + "-" + c.getEndLine() : "") + ")";
            related.add(new RelatedCode(label, c.getFilePath(), c.getStartLine(), c.getEndLine(), title, c.getContent()));
            chars += c.getContent().length();
        }
        return related;
    }

    private Optional<ParsedFile> parse(String path, String source) {
        return source == null ? Optional.empty() : parser.parse(path, source);
    }

    private static List<MethodInfo> sameName(List<MethodInfo> methods, String className, String name) {
        return methods.stream().filter(x -> x.className().equals(className) && x.name().equals(name)).toList();
    }

    private static Set<Integer> paramCounts(List<MethodInfo> methods, String className, String name) {
        return sameName(methods, className, name).stream().map(MethodInfo::paramCount).collect(Collectors.toSet());
    }
}
