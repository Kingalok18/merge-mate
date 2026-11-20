package com.mergemate.service.rag;

import com.mergemate.config.RagProperties;
import com.mergemate.entity.*;
import com.mergemate.service.code.IdentifierSplitter;
import com.mergemate.service.code.JavaCodeParser.ParsedFile;
import com.mergemate.service.security.SecurityCheckService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Cuts the repository into knowledge-base chunks:
 *   .java files  -> one METHOD chunk per method + one CLASS chunk per class (via JavaParser)
 *   other files  -> TEXT chunks of ~60 lines with 10 lines overlap
 *   reviews      -> one REVIEW chunk each;  build errors -> one BUILD_ERROR chunk each
 * Every chunk starts with a short header (file, class, method, lines) so both the search
 * and the AI know where it came from. Secrets are masked before anything is stored.
 */
@Component
@RequiredArgsConstructor
public class ChunkingService {

    private final SecurityCheckService securityCheck;
    private final RagProperties props;

    public List<RagChunk> javaChunks(Long repoId, ParsedFile file) {
        List<RagChunk> chunks = new ArrayList<>();
        for (var m : file.methods()) {
            String header = "File: " + file.path() + " | Class: " + m.className() + " | Method: " + m.signature()
                    + " | Lines " + m.startLine() + "-" + m.endLine();
            RagChunk c = make(repoId, ChunkType.METHOD, header + "\n" + m.source());
            c.setFilePath(file.path());
            c.setClassName(m.className());
            c.setMethodName(m.name());
            c.setSignature(truncate(m.signature(), 500));
            c.setStartLine(m.startLine());
            c.setEndLine(m.endLine());
            chunks.add(c);
        }
        for (var cls : file.classes()) {
            StringBuilder text = new StringBuilder("File: " + file.path() + " | Class: " + cls.name()
                    + " | Lines " + cls.startLine() + "-" + cls.endLine() + "\n");
            if (!cls.fields().isEmpty()) text.append("Fields: ").append(String.join(", ", cls.fields())).append('\n');
            text.append("Methods:\n");
            cls.methodSignatures().forEach(s -> text.append("- ").append(s).append('\n'));
            RagChunk c = make(repoId, ChunkType.CLASS, text.toString().stripTrailing());
            c.setFilePath(file.path());
            c.setClassName(cls.name());
            c.setStartLine(cls.startLine());
            c.setEndLine(cls.endLine());
            chunks.add(c);
        }
        return chunks;
    }

    public List<CodeReference> references(Long repoId, ParsedFile file) {
        return file.calls().stream().map(call -> {
            CodeReference r = new CodeReference();
            r.setRepoId(repoId);
            r.setCallerFile(file.path());
            r.setCallerClass(call.callerClass());
            r.setCallerMethod(call.callerMethod());
            r.setCallLine(call.line());
            r.setCalledMethod(call.calledMethod());
            r.setArgCount(call.argCount());
            r.setCallText(securityCheck.mask(call.callText()));
            return r;
        }).toList();
    }

    /** ~60-line windows with 10 lines overlap, so text cut at a boundary still appears whole once. */
    public List<RagChunk> textChunks(Long repoId, String path, String content) {
        String[] lines = content.split("\n", -1);
        int size = props.textChunkLines();
        int step = Math.max(1, size - props.textChunkOverlap());
        List<RagChunk> chunks = new ArrayList<>();
        for (int start = 0; start < lines.length; start += step) {
            int end = Math.min(start + size, lines.length);
            String body = String.join("\n", java.util.Arrays.copyOfRange(lines, start, end)).strip();
            if (!body.isEmpty()) {
                RagChunk c = make(repoId, ChunkType.TEXT,
                        "File: " + path + " | Lines " + (start + 1) + "-" + end + "\n" + body);
                c.setFilePath(path);
                c.setStartLine(start + 1);
                c.setEndLine(end);
                chunks.add(c);
            }
            if (end == lines.length) break;
        }
        return chunks;
    }

    /** Needs review.getIssues()/getAlerts() loaded (call inside a transaction). */
    public RagChunk reviewChunk(Long repoId, Review r) {
        StringBuilder text = new StringBuilder("Review of PR #" + r.getPrNumber() + ": " + r.getPrTitle()
                + " (by " + r.getAuthor() + ", commit " + shortSha(r.getCommitSha()) + ")"
                + " | Risk: " + r.getRiskLevel() + " | Score: " + (r.getScore() == null ? "-" : r.getScore() + "/10") + "\n");
        if (r.getSummary() != null) text.append("Summary: ").append(r.getSummary().replace("\n", " ")).append('\n');
        for (SecurityAlert a : r.getAlerts()) {
            text.append("Security alert: ").append(a.getAlertType()).append(" in ").append(a.getFileName())
                .append(a.getLineNumber() != null ? " line " + a.getLineNumber() : "").append('\n');
        }
        for (ReviewIssue i : r.getIssues()) {
            text.append("Issue (").append(i.getIssueType()).append(") ").append(i.getFileName())
                .append(i.getLineNumber() != null ? ":" + i.getLineNumber() : "").append(" - ").append(i.getMessage()).append('\n');
        }
        RagChunk c = make(repoId, ChunkType.REVIEW, text.toString().stripTrailing());
        c.setSourceRef(String.valueOf(r.getId()));
        return c;
    }

    public RagChunk buildErrorChunk(Long repoId, BuildError e) {
        String text = "Build error" + (e.getPrNumber() != null ? " in PR #" + e.getPrNumber() : "")
                + " (workflow " + e.getWorkflowName() + ", job " + e.getJobName() + "): " + e.getErrorType() + "\n"
                + e.getExplanation() + "\nFix: " + e.getFix();
        RagChunk c = make(repoId, ChunkType.BUILD_ERROR, text);
        c.setSourceRef(String.valueOf(e.getId()));
        return c;
    }

    /** Masks secrets and fills content, search_text and content_hash. */
    private RagChunk make(Long repoId, ChunkType type, String rawContent) {
        String content = securityCheck.mask(rawContent);
        RagChunk c = new RagChunk();
        c.setRepoId(repoId);
        c.setChunkType(type);
        c.setContent(content);
        c.setSearchText(IdentifierSplitter.expand(content));
        c.setContentHash(sha256(content));
        return c;
    }

    static String sha256(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String shortSha(String sha) {
        return sha == null ? "" : sha.substring(0, Math.min(7, sha.length()));
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
