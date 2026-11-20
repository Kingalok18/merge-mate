package com.mergemate.service.rag;

import com.mergemate.config.RagProperties;
import com.mergemate.entity.*;
import com.mergemate.repository.*;
import com.mergemate.service.AuthService;
import com.mergemate.service.code.JavaCodeParser;
import com.mergemate.service.github.GitHubClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Builds a repository's knowledge base from its default branch:
 *  1. status = INDEXING                     5. reviews + build errors -> one chunk each
 *  2. list files (Git Trees API)            6. embeddings: reuse when content is unchanged
 *  3. keep text/code files, max 300         7. replace the old chunks + call map in one transaction
 *  4. .java -> JavaParser (method chunks,   8. status = READY (on error: FAILED, old data kept)
 *     class chunks, call map); others -> 60-line chunks
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IndexingService {

    private static final Set<String> EXTENSIONS = Set.of(".java", ".py", ".js", ".jsx", ".ts", ".tsx", ".html",
            ".css", ".sql", ".md", ".yml", ".yaml", ".xml", ".properties");
    private static final List<String> SKIP_DIRS = List.of("node_modules/", "target/", "build/", "dist/", ".git/");
    private static final Set<String> SKIP_FILES = Set.of("package-lock.json", "yarn.lock", "pnpm-lock.yaml");

    private final GitRepoRepository repoRepository;
    private final RagChunkRepository chunkRepository;
    private final CodeReferenceRepository referenceRepository;
    private final ReviewRepository reviewRepository;
    private final BuildErrorRepository buildErrorRepository;
    private final AuthService authService;
    private final GitHubClient gitHub;
    private final JavaCodeParser javaParser;
    private final ChunkingService chunking;
    private final EmbeddingService embeddingService;
    private final VectorSearchService vectorSearch;
    private final RagProperties props;
    private final TransactionTemplate tx;

    public record IndexResult(int chunks, int methods, int callLinks, int newEmbeddings, int skippedFiles) {}

    /** Set right away (before the background job starts) so a second click gets "already building". */
    public void markIndexing(Long repoId) {
        repoRepository.findById(repoId).ifPresent(r -> {
            r.setIndexStatus(IndexStatus.INDEXING);
            repoRepository.save(r);
        });
    }

    @Async
    public void indexAsync(Long repoId) {
        try {
            index(repoId);
        } catch (Exception e) {
            log.error("Indexing repo {} failed", repoId, e);
        }
    }

    public IndexResult index(Long repoId) {
        return index(repoId, true);
    }

    /**
     * @param methodChunks true = JavaParser method/class chunks (normal);
     *                     false = Java files cut into 60-line chunks like any text (only for the evaluation)
     */
    public IndexResult index(Long repoId, boolean methodChunks) {
        GitRepo repo = repoRepository.findWithUserById(repoId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown repository " + repoId));
        repo.setIndexStatus(IndexStatus.INDEXING);
        repoRepository.save(repo);   // keep using our copy: its owner (user) is already loaded
        try {
            IndexResult result = build(repo, methodChunks);
            repo.setIndexStatus(IndexStatus.READY);
            repo.setLastIndexedAt(LocalDateTime.now());
            repo.setChunkCount(result.chunks());
            repoRepository.save(repo);
            log.info("Indexed {}: {}", repo.getFullName(), result);
            return result;
        } catch (RuntimeException e) {
            repo.setIndexStatus(IndexStatus.FAILED);
            repoRepository.save(repo);
            throw e;
        }
    }

    private IndexResult build(GitRepo repo, boolean methodChunks) {
        Long repoId = repo.getId();
        String token = authService.getGitHubToken(repo.getUser());
        GitHubClient.RepoTree tree = gitHub.getTree(token, repo.getFullName(), repo.getDefaultBranch());

        List<RagChunk> chunks = new ArrayList<>();
        List<CodeReference> references = new ArrayList<>();
        int skipped = 0;
        for (GitHubClient.TreeFile file : selectFiles(tree.files())) {
            String content = gitHub.getFileContent(token, repo.getFullName(), file.path(), tree.commitSha());
            if (content == null || content.indexOf('\0') >= 0) {   // missing or binary
                skipped++;
                continue;
            }
            if (methodChunks && file.path().endsWith(".java")) {
                var parsed = javaParser.parse(file.path(), content);
                if (parsed.isPresent()) {
                    chunks.addAll(chunking.javaChunks(repoId, parsed.get()));
                    references.addAll(chunking.references(repoId, parsed.get()));
                    continue;
                }
                skipped++;   // doesn't parse: still searchable as plain text below
            }
            chunks.addAll(chunking.textChunks(repoId, file.path(), content));
        }

        // reviews and build errors (their issues/alerts are lazy, so read them in a transaction)
        tx.executeWithoutResult(s -> {
            reviewRepository.findByRepoId(repoId).forEach(r -> chunks.add(chunking.reviewChunk(repoId, r)));
            buildErrorRepository.findByRepoId(repoId).forEach(e -> chunks.add(chunking.buildErrorChunk(repoId, e)));
        });

        int newEmbeddings = addEmbeddings(repoId, chunks);

        tx.executeWithoutResult(s -> {
            chunkRepository.deleteByRepoId(repoId);
            referenceRepository.deleteByRepoId(repoId);
            chunkRepository.saveAll(chunks);
            referenceRepository.saveAll(references);
        });
        vectorSearch.clearCache(repoId);
        repo.setLastIndexedSha(tree.commitSha());

        int methods = (int) chunks.stream().filter(c -> c.getChunkType() == ChunkType.METHOD).count();
        return new IndexResult(chunks.size(), methods, references.size(), newEmbeddings, skipped);
    }

    /** Reuses the old vector when a chunk's content hash is unchanged; embeds only new text. */
    private int addEmbeddings(Long repoId, List<RagChunk> chunks) {
        Map<String, byte[]> existing = new HashMap<>();
        for (RagChunk old : chunkRepository.findByRepoId(repoId)) {
            if (old.getEmbedding() != null) existing.put(old.getContentHash(), old.getEmbedding());
        }
        List<RagChunk> missing = new ArrayList<>();
        for (RagChunk c : chunks) {
            byte[] reuse = existing.get(c.getContentHash());
            if (reuse != null) c.setEmbedding(reuse);
            else missing.add(c);
        }
        if (!missing.isEmpty()) {
            List<float[]> vectors = embeddingService.embed(missing.stream().map(RagChunk::getContent).toList());
            for (int i = 0; i < missing.size(); i++) {
                missing.get(i).setEmbedding(EmbeddingCodec.toBytes(vectors.get(i)));
            }
        }
        return missing.size();
    }

    /** Text/code files only, skipping build output, dependencies, lock files and big files. */
    List<GitHubClient.TreeFile> selectFiles(List<GitHubClient.TreeFile> files) {
        long maxBytes = props.maxFileKb() * 1024L;
        return files.stream()
                .filter(f -> EXTENSIONS.stream().anyMatch(f.path()::endsWith))
                .filter(f -> SKIP_DIRS.stream().noneMatch(d -> f.path().startsWith(d) || f.path().contains("/" + d)))
                .filter(f -> !SKIP_FILES.contains(f.path().substring(f.path().lastIndexOf('/') + 1)))
                .filter(f -> f.size() <= maxBytes)
                .limit(props.maxFiles())
                .toList();
    }

    /**
     * Adds one new chunk (a review or build error saved just now) to a READY knowledge base,
     * so "Which PRs had security problems?" works without re-indexing.
     */
    public void addChunk(Long repoId, RagChunk chunk) {
        GitRepo repo = repoRepository.findById(repoId).orElse(null);
        if (repo == null || repo.getIndexStatus() != IndexStatus.READY) return;
        chunk.setEmbedding(EmbeddingCodec.toBytes(embeddingService.embed(chunk.getContent())));
        chunkRepository.save(chunk);
        repo.setChunkCount(repo.getChunkCount() + 1);
        repoRepository.save(repo);
        vectorSearch.clearCache(repoId);
    }
}
