package com.mergemate.service.review;

import com.mergemate.entity.CodeReference;
import com.mergemate.service.code.JavaCodeParser;
import com.mergemate.service.review.BreakingChangeDetector.ChangedMethod;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BreakingChangeDetectorTest {

    private final BreakingChangeDetector detector = new BreakingChangeDetector();
    private final JavaCodeParser parser = new JavaCodeParser();

    private static CodeReference call(String file, String cls, String method, int line, int args) {
        CodeReference r = new CodeReference();
        r.setCallerFile(file);
        r.setCallerClass(cls);
        r.setCallerMethod(method);
        r.setCallLine(line);
        r.setCalledMethod("calculateTotal");
        r.setArgCount(args);
        return r;
    }

    // calculateTotal went from 2 to 3 parameters
    private final ChangedMethod changed = new ChangedMethod("src/PriceCalculator.java", "PriceCalculator",
            "calculateTotal", "BigDecimal calculateTotal(Cart cart, Coupon coupon, String region)",
            2, Set.of(3), true, false, 40);

    private final List<CodeReference> callers = List.of(
            call("src/CheckoutController.java", "CheckoutController", "preview", 49, 2),
            call("src/OrderService.java", "OrderService", "placeOrder", 42, 2));

    @Test
    void callerNotUpdatedIsFlagged() {
        var findings = detector.detect(List.of(changed), name -> callers,
                Set.of("src/PriceCalculator.java"), path -> Optional.empty());

        assertThat(findings).extracting(f -> f.callerFile() + ":" + f.callerLine())
                .containsExactly("src/CheckoutController.java:49", "src/OrderService.java:42");
        assertThat(findings.getFirst().message())
                .isEqualTo("`PriceCalculator.calculateTotal` now takes 3 parameters, but `CheckoutController.preview` still calls it with 2");
    }

    @Test
    void callerUpdatedInTheSamePrIsNotFlagged() {
        String newOrderService = """
                class OrderService {
                    void placeOrder() {
                        priceCalculator.calculateTotal(cart, coupon, "IN");
                    }
                }""";
        var findings = detector.detect(List.of(changed), name -> callers,
                Set.of("src/PriceCalculator.java", "src/OrderService.java"),
                path -> path.equals("src/OrderService.java") ? parser.parse(path, newOrderService) : Optional.empty());

        assertThat(findings).extracting(BreakingChangeDetector.Finding::callerFile)
                .containsExactly("src/CheckoutController.java");
    }

    @Test
    void overloadKeepingTheOldVersionIsNotBreaking() {
        var withOverload = new ChangedMethod("src/PriceCalculator.java", "PriceCalculator", "calculateTotal",
                "sig", 2, Set.of(2, 3), false, false, 40);
        assertThat(detector.detect(List.of(withOverload), name -> callers, Set.of(), p -> Optional.empty())).isEmpty();
    }

    @Test
    void bodyOnlyChangeIsNotBreaking() {
        var bodyOnly = new ChangedMethod("src/PriceCalculator.java", "PriceCalculator", "calculateTotal",
                "sig", 2, Set.of(2), false, false, 40);
        assertThat(detector.detect(List.of(bodyOnly), name -> callers, Set.of(), p -> Optional.empty())).isEmpty();
    }

    @Test
    void deletedMethodWithCallersIsFlagged() {
        var deleted = new ChangedMethod("src/PriceCalculator.java", "PriceCalculator", "calculateTotal",
                "sig", 2, Set.of(), false, true, 40);
        var findings = detector.detect(List.of(deleted), name -> callers, Set.of(), p -> Optional.empty());
        assertThat(findings).hasSize(2);
        assertThat(findings.getFirst().message()).contains("was removed");
    }
}
