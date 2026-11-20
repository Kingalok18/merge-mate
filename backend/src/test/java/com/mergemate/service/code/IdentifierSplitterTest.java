package com.mergemate.service.code;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IdentifierSplitterTest {

    @Test
    void splitsCamelSnakeAndAcronyms() {
        assertThat(IdentifierSplitter.split("getUserById")).isEqualTo("get user by id");
        assertThat(IdentifierSplitter.split("HTTPServer")).isEqualTo("http server");
        assertThat(IdentifierSplitter.split("MAX_RETRY_COUNT")).isEqualTo("max retry count");
        assertThat(IdentifierSplitter.split("calculateTotal2")).isEqualTo("calculate total2");
        assertThat(IdentifierSplitter.split("login")).isEqualTo("login");
    }

    @Test
    void expandAddsSplitWordsToTheText() {
        String expanded = IdentifierSplitter.expand("return priceCalculator.calculateTotal(cart, coupon);");
        assertThat(expanded)
                .startsWith("return pricecalculator.calculatetotal(cart, coupon);")
                .contains("price calculator").contains("calculate total");
    }
}
