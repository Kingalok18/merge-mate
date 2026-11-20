package com.mergemate.service.code;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.MethodCallExpr;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Uses JavaParser to read a .java file into:
 *   - classes   (name, lines, fields, method signatures)
 *   - methods   (class, name, signature, number of parameters, lines, source code)
 *   - calls     (which method calls which other method, with how many arguments, on which line)
 *
 * Limitation (said honestly in the report): calls are matched by method NAME + ARGUMENT COUNT only.
 * We don't resolve types, so two different methods with the same name and argument count look the same.
 */
@Slf4j
@Component
public class JavaCodeParser {

    public record ClassInfo(String name, int startLine, int endLine, List<String> fields, List<String> methodSignatures) {}

    public record MethodInfo(String className, String name, String signature, int paramCount,
                             int startLine, int endLine, String source) {}

    public record CallInfo(String callerClass, String callerMethod, String calledMethod,
                           int argCount, int line, String callText) {}

    public record ParsedFile(String path, List<ClassInfo> classes, List<MethodInfo> methods, List<CallInfo> calls) {}

    private final JavaParser parser = new JavaParser(new ParserConfiguration()
            .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21));

    /** Empty if the file has syntax errors (it is skipped with a warning; we never crash). */
    public Optional<ParsedFile> parse(String path, String source) {
        ParseResult<CompilationUnit> result = parser.parse(source);
        if (!result.isSuccessful() || result.getResult().isEmpty()) {
            log.warn("Skipping {}: it doesn't parse ({})", path,
                    result.getProblems().isEmpty() ? "unknown error" : result.getProblem(0).getMessage());
            return Optional.empty();
        }
        CompilationUnit cu = result.getResult().get();
        String[] lines = source.split("\n", -1);

        List<ClassInfo> classes = new ArrayList<>();
        List<MethodInfo> methods = new ArrayList<>();
        List<CallInfo> calls = new ArrayList<>();

        for (TypeDeclaration<?> type : cu.findAll(TypeDeclaration.class)) {
            List<String> fields = type.getFields().stream()
                    .flatMap(f -> f.getVariables().stream())
                    .map(v -> v.getTypeAsString() + " " + v.getNameAsString())
                    .toList();
            List<String> signatures = new ArrayList<>();
            if (type instanceof RecordDeclaration rec) {     // record components act like fields
                fields = rec.getParameters().stream().map(p -> p.getTypeAsString() + " " + p.getNameAsString()).toList();
            }

            // only the methods/constructors that belong directly to this type (not to nested types)
            for (BodyDeclaration<?> member : type.getMembers()) {
                if (!(member instanceof CallableDeclaration<?> callable)) continue;
                String name = callable.getNameAsString();
                String signature = signature(callable);
                signatures.add(signature);

                int start = callable.getComment().map(c -> line(c, true)).orElse(line(callable, true));
                int end = line(callable, false);
                methods.add(new MethodInfo(type.getNameAsString(), name, signature,
                        callable.getParameters().size(), line(callable, true), end, slice(lines, start, end)));

                for (MethodCallExpr call : callable.findAll(MethodCallExpr.class)) {
                    calls.add(new CallInfo(type.getNameAsString(), name, call.getNameAsString(),
                            call.getArguments().size(), line(call, true), truncate(call.toString(), 500)));
                }
            }
            classes.add(new ClassInfo(type.getNameAsString(), line(type, true), line(type, false), fields, signatures));
        }
        return Optional.of(new ParsedFile(path, classes, methods, calls));
    }

    /** e.g. "BigDecimal calculateTotal(Cart cart, Coupon coupon)" or "PriceCalculator()" for a constructor. */
    static String signature(CallableDeclaration<?> c) {
        String params = c.getParameters().stream()
                .map(p -> p.getTypeAsString() + (p.isVarArgs() ? "..." : "") + " " + p.getNameAsString())
                .collect(Collectors.joining(", "));
        String returnType = c instanceof MethodDeclaration m ? m.getTypeAsString() + " " : "";
        return returnType + c.getNameAsString() + "(" + params + ")";
    }

    private static int line(Node node, boolean begin) {
        return node.getRange().map(r -> begin ? r.begin.line : r.end.line).orElse(0);
    }

    /** Original source lines start..end (1-based), so the chunk keeps the author's formatting. */
    private static String slice(String[] lines, int start, int end) {
        if (start < 1 || end < start) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = start; i <= Math.min(end, lines.length); i++) {
            sb.append(lines[i - 1]).append('\n');
        }
        return sb.toString().stripTrailing();
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
