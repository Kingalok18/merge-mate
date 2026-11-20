package com.mergemate.service.rag;

import com.mergemate.config.RagProperties;
import com.mergemate.dto.AskResponse;
import com.mergemate.dto.SourceDto;
import com.mergemate.entity.ChatMessage;
import com.mergemate.entity.GitRepo;
import com.mergemate.entity.IndexStatus;
import com.mergemate.entity.RagChunk;
import com.mergemate.exception.ApiException;
import com.mergemate.repository.ChatMessageRepository;
import com.mergemate.service.RepoService;
import com.mergemate.service.ai.AiReviewService;
import com.mergemate.service.ai.AiReviewService.ContextPiece;
import com.mergemate.service.guard.GroundingGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Ask MergeMate (RAG):
 *  1. repo belongs to the user and its knowledge base is READY
 *  2. hybrid search -> top 5 chunks (+ callers from the call map if the question names a method)
 *  3. AI answers ONLY from them, citing [n]
 *  4. citation guard (retry once if no valid citation)
 *  5. save the question, answer and sources
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RagChatService {

    static final String NOT_FOUND = "I couldn't find this in the project's code or reviews.";
    static final String NO_RELIABLE_ANSWER = "I couldn't find a reliable answer in the project.";
    static final int MAX_CALLERS = 3;

    private final RepoService repoService;
    private final HybridSearchService hybridSearch;
    private final CallMapService callMap;
    private final AiReviewService ai;
    private final GroundingGuard guard;
    private final ChatMessageRepository chatRepository;
    private final RagProperties props;
    private final ObjectMapper objectMapper;

    public AskResponse ask(Long userId, Long repoId, String question) {
        GitRepo repo = repoService.getOwnedRepo(userId, repoId);
        if (repo.getIndexStatus() != IndexStatus.READY) {
            throw new ApiException(HttpStatus.CONFLICT, "Build the knowledge base first.");
        }

        // Hybrid search, plus the callers from the call map when the question names a method
        List<Found> found = new ArrayList<>();
        for (var hit : hybridSearch.search(repoId, question, props.topK(), null)) {
            found.add(new Found(hit.chunk(), hit.score(), hit.foundBy()));
        }
        int added = 0;
        for (RagChunk caller : callMap.callerChunksForQuestion(repoId, question, 20)) {
            if (added < MAX_CALLERS && found.stream().noneMatch(f -> f.chunk().getId().equals(caller.getId()))) {
                found.add(new Found(caller, 0, "call map"));
                added++;
            }
        }
        if (found.isEmpty()) {
            return save(userId, repoId, question, NOT_FOUND, List.of(), 0, false);
        }

        List<SourceDto> sources = new ArrayList<>();
        List<ContextPiece> pieces = new ArrayList<>();
        StringBuilder context = new StringBuilder();
        for (int i = 0; i < found.size(); i++) {
            int n = i + 1;
            SourceDto source = toSource(n, found.get(i), repo);
            sources.add(source);
            pieces.add(new ContextPiece(n, source.title()));
            context.append('[').append(n).append("] ").append(found.get(i).chunk().getContent()).append("\n\n");
        }

        // Ask, check citations, and retry once if no valid citation is left
        int removed = 0;
        String answer = null;
        for (int attempt = 1; attempt <= 2 && answer == null; attempt++) {
            Optional<String> reply = ai.answerQuestion(question, context.toString(), pieces, attempt == 2);
            if (reply.isEmpty()) break;
            if (reply.get().contains("couldn't find")) {          // the AI honestly says it's not there
                return save(userId, repoId, question, reply.get(), sources, removed, false);
            }
            GroundingGuard.CitationCheck check = guard.checkCitations(reply.get(), sources.size());
            removed += check.removed();
            if (!check.validCitations().isEmpty()) answer = check.answer();
            else log.info("Answer without valid citations (attempt {}): {}", attempt, reply.get());
        }
        if (answer == null) {
            return save(userId, repoId, question, NO_RELIABLE_ANSWER, sources, removed, false);
        }
        return save(userId, repoId, question, answer, sources, removed, true);
    }

    public List<AskResponse> history(Long userId, Long repoId) {
        repoService.getOwnedRepo(userId, repoId);
        return chatRepository.findTop50ByUserIdAndRepoIdOrderByCreatedAtDesc(userId, repoId).stream()
                .map(m -> {
                    List<SourceDto> sources = readSources(m.getSources());   // saved empty when nothing was found
                    return new AskResponse(m.getId(), m.getQuestion(), m.getAnswer(), sources,
                            m.getCitationsRemoved(), !sources.isEmpty(), m.getCreatedAt());
                })
                .toList();
    }

    private AskResponse save(Long userId, Long repoId, String question, String answer,
                             List<SourceDto> sources, int removed, boolean found) {
        ChatMessage m = new ChatMessage();
        m.setUserId(userId);
        m.setRepoId(repoId);
        m.setQuestion(question);
        m.setAnswer(answer);
        m.setSources(objectMapper.writeValueAsString(found ? sources : List.of()));
        m.setCitationsRemoved(removed);
        m = chatRepository.save(m);
        return new AskResponse(m.getId(), question, answer, found ? sources : List.of(), removed, found, m.getCreatedAt());
    }

    private List<SourceDto> readSources(String json) {
        return json == null ? List.of() : objectMapper.readValue(json, new TypeReference<List<SourceDto>>() {});
    }

    /** A chunk given to the AI, and how it was found ("keyword", "meaning", "both" or "call map"). */
    private record Found(RagChunk chunk, double score, String foundBy) {}

    private static SourceDto toSource(int n, Found hit, GitRepo repo) {
        RagChunk c = hit.chunk();
        String title = switch (c.getChunkType()) {
            case METHOD -> c.getClassName() + "." + c.getMethodName() + " (" + fileName(c.getFilePath())
                    + ":" + c.getStartLine() + "-" + c.getEndLine() + ")";
            case CLASS -> "class " + c.getClassName() + " (" + fileName(c.getFilePath()) + ")";
            case TEXT -> fileName(c.getFilePath()) + ":" + c.getStartLine() + "-" + c.getEndLine();
            case REVIEW -> "Review #" + c.getSourceRef() + ": " + firstLine(c.getContent());
            case BUILD_ERROR -> "Build error #" + c.getSourceRef() + ": " + firstLine(c.getContent());
        };
        String url = c.getFilePath() == null ? null
                : "https://github.com/" + repo.getFullName() + "/blob/" + repo.getDefaultBranch() + "/" + c.getFilePath()
                  + (c.getStartLine() != null ? "#L" + c.getStartLine() + "-L" + c.getEndLine() : "");
        return new SourceDto(n, c.getChunkType().name(), c.getFilePath(), c.getClassName(), c.getMethodName(),
                c.getStartLine(), c.getEndLine(), c.getSourceRef(), title,
                Math.round(hit.score() * 10000) / 10000.0, hit.foundBy(), url);
    }

    private static String fileName(String path) {
        return path == null ? "" : path.substring(path.lastIndexOf('/') + 1);
    }

    private static String firstLine(String text) {
        String line = text.lines().findFirst().orElse("");
        return line.length() > 90 ? line.substring(0, 90) + "…" : line;
    }
}
