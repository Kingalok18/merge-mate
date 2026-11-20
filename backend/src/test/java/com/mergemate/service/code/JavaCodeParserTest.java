package com.mergemate.service.code;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class JavaCodeParserTest {

    private final JavaCodeParser parser = new JavaCodeParser();

    private JavaCodeParser.ParsedFile parseSample(String path) throws Exception {
        String source = new ClassPathResource("sample-data/sample-repo/" + path).getContentAsString(StandardCharsets.UTF_8);
        return parser.parse(path, source).orElseThrow();
    }

    @Test
    void methodsWithSignaturesAndLineRanges() throws Exception {
        var file = parseSample("src/main/java/com/shop/service/PriceCalculator.java");

        assertThat(file.methods()).extracting(JavaCodeParser.MethodInfo::name)
                .containsExactly("calculateSubtotal", "applyDiscount", "calculateTax", "calculateTotal");
        var total = file.methods().get(3);
        assertThat(total.signature()).isEqualTo("BigDecimal calculateTotal(Cart cart, Coupon coupon)");
        assertThat(total.paramCount()).isEqualTo(2);
        assertThat(total.startLine()).isEqualTo(40);
        assertThat(total.endLine()).isEqualTo(43);
        assertThat(total.source()).contains("applyDiscount(calculateSubtotal(cart), coupon)");

        assertThat(file.classes()).singleElement().satisfies(c -> {
            assertThat(c.name()).isEqualTo("PriceCalculator");
            assertThat(c.fields()).containsExactly("BigDecimal TAX_RATE");
        });
    }

    @Test
    void callsWithArgumentCountsAndLines() throws Exception {
        var file = parseSample("src/main/java/com/shop/controller/CheckoutController.java");

        var call = file.calls().stream().filter(c -> c.calledMethod().equals("calculateTotal")).findFirst().orElseThrow();
        assertThat(call.callerClass()).isEqualTo("CheckoutController");
        assertThat(call.callerMethod()).isEqualTo("preview");
        assertThat(call.argCount()).isEqualTo(2);
        assertThat(call.line()).isEqualTo(49);
        assertThat(call.callText()).isEqualTo("priceCalculator.calculateTotal(cart, coupon)");
    }

    @Test
    void javadocIsPartOfTheMethodChunk() throws Exception {
        var file = parseSample("src/main/java/com/shop/service/CouponService.java");
        assertThat(file.methods().getFirst().source()).startsWith("    /** Returns the coupon if the code exists");
    }

    @Test
    void recordsAndNestedTypesAreClasses() throws Exception {
        var file = parseSample("src/main/java/com/shop/controller/AuthController.java");
        assertThat(file.classes()).extracting(JavaCodeParser.ClassInfo::name)
                .contains("AuthController", "LoginRequest", "RegisterRequest");
        assertThat(file.methods()).extracting(JavaCodeParser.MethodInfo::name)
                .containsExactly("AuthController", "login", "register", "logout");   // constructor first
    }

    @Test
    void brokenFileIsSkippedNotCrashing() {
        assertThat(parser.parse("Broken.java", "public class Broken { void x( { }")).isEmpty();
    }
}
