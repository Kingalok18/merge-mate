package com.mergemate.service.rag;

import com.mergemate.entity.CodeReference;
import com.mergemate.entity.RagChunk;
import com.mergemate.repository.CodeReferenceRepository;
import com.mergemate.repository.RagChunkRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Uses the call map (code_references, built by JavaParser) to find the methods that call a given method.
 * Search alone can miss a caller that doesn't "look like" the question; the call map never does.
 */
@Service
@RequiredArgsConstructor
public class CallMapService {

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{3,}");

    private final CodeReferenceRepository referenceRepository;
    private final RagChunkRepository chunkRepository;

    /** The calls to methodName, from the call map. */
    public List<CodeReference> callersOf(Long repoId, String methodName) {
        return referenceRepository.findByRepoIdAndCalledMethod(repoId, methodName);
    }

    /** The METHOD chunk that contains a given call (the calling method's source). */
    public Optional<RagChunk> chunkContaining(Long repoId, CodeReference call) {
        return chunkRepository.findMethodChunkAt(repoId, call.getCallerFile(), call.getCallerMethod(), call.getCallLine());
    }

    /**
     * For a question like "Who calls calculateTotal?": the method chunks of every caller of every
     * method named in the question (camelCase names only, so plain words like "login" are skipped).
     */
    public List<RagChunk> callerChunksForQuestion(Long repoId, String question, int max) {
        Map<Long, RagChunk> found = new LinkedHashMap<>();
        Matcher m = IDENTIFIER.matcher(question);
        while (m.find()) {
            String name = m.group();
            if (name.equals(name.toLowerCase())) continue;   // not a code name
            for (CodeReference call : callersOf(repoId, name)) {
                chunkContaining(repoId, call).ifPresent(c -> found.putIfAbsent(c.getId(), c));
                if (found.size() >= max) return List.copyOf(found.values());
            }
        }
        return List.copyOf(found.values());
    }
}
