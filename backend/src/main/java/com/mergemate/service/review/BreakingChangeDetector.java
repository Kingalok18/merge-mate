package com.mergemate.service.review;

import com.mergemate.entity.CodeReference;
import com.mergemate.service.code.JavaCodeParser.CallInfo;
import com.mergemate.service.code.JavaCodeParser.ParsedFile;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.function.Function;

/**
 * Rule-based (no AI) breaking-change check:
 *   a method's parameter count changed (or the method was deleted)
 *   AND somebody still calls it with the OLD number of arguments
 *   AND that caller was not updated in this PR.
 *
 * Matching is by method name + argument count (no full type resolution - a known limitation).
 */
@Component
public class BreakingChangeDetector {

    /**
     * A method changed by the PR.
     * @param headParamCounts parameter counts of all methods with this name in the class AFTER the PR
     *                        (so an overload that keeps the old version is not "breaking")
     */
    public record ChangedMethod(String file, String className, String name, String signature,
                                int oldParamCount, Set<Integer> headParamCounts,
                                boolean signatureChanged, boolean deleted, int headStartLine) {}

    public record Finding(ChangedMethod method, String callerFile, String callerClass, String callerMethod,
                          int callerLine, int callerArgs) {

        public String message() {
            String target = "`" + method.className() + "." + method.name() + "`";
            String caller = "`" + callerClass + "." + callerMethod + "`";
            return method.deleted()
                    ? target + " was removed, but " + caller + " still calls it"
                    : target + " now takes " + newParams() + " parameter" + (newParams() == 1 ? "" : "s")
                      + ", but " + caller + " still calls it with " + callerArgs;
        }

        private int newParams() {
            return method.headParamCounts().stream().findFirst().orElse(0);
        }
    }

    /**
     * @param callersOf    method name -> calls from the call map (default branch)
     * @param changedFiles files changed in this PR
     * @param headParsed   path -> parsed head version of a changed file
     */
    public List<Finding> detect(List<ChangedMethod> changed,
                                Function<String, List<CodeReference>> callersOf,
                                Set<String> changedFiles,
                                Function<String, Optional<ParsedFile>> headParsed) {
        Map<String, Finding> findings = new LinkedHashMap<>();
        for (ChangedMethod m : changed) {
            if (!m.signatureChanged() && !m.deleted()) continue;

            for (CodeReference call : callersOf.apply(m.name())) {
                boolean insideItself = call.getCallerFile().equals(m.file()) && m.name().equals(call.getCallerMethod());
                if (insideItself || call.getArgCount() != m.oldParamCount()) continue;
                if (m.headParamCounts().contains(call.getArgCount())) continue;   // an overload still fits

                int line = call.getCallLine();
                if (changedFiles.contains(call.getCallerFile())) {
                    // the caller's file is part of this PR: look at its NEW version
                    Optional<CallInfo> stillOld = headParsed.apply(call.getCallerFile())
                            .flatMap(f -> f.calls().stream()
                                    .filter(c -> c.calledMethod().equals(m.name())
                                            && c.callerMethod().equals(call.getCallerMethod())
                                            && !m.headParamCounts().contains(c.argCount()))
                                    .findFirst());
                    if (stillOld.isEmpty()) continue;   // updated (or the call was removed)
                    line = stillOld.get().line();
                }
                findings.putIfAbsent(call.getCallerFile() + ":" + line,
                        new Finding(m, call.getCallerFile(), call.getCallerClass(), call.getCallerMethod(),
                                line, call.getArgCount()));
            }
        }
        return List.copyOf(findings.values());
    }
}
