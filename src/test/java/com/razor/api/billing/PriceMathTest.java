package com.razor.api.billing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PriceMathTest {

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    @Test
    @DisplayName("Tabela: mensal é o mensal; anual usa o preço anual ou 12 × o mensal")
    void listPrice() {
        assertThat(PriceMath.listPrice(bd("119.90"), bd("1199.00"), "MONTHLY")).isEqualByComparingTo("119.90");
        assertThat(PriceMath.listPrice(bd("119.90"), bd("1199.00"), "YEARLY")).isEqualByComparingTo("1199.00");
        assertThat(PriceMath.listPrice(bd("119.90"), null, "YEARLY")).isEqualByComparingTo("1438.80");
    }

    @Test
    @DisplayName("Acordo: valor fixo, % de desconto e R$ de desconto, nunca negativo")
    void apply() {
        BigDecimal list = bd("229.90");
        assertThat(PriceMath.apply(list, "FIXED", bd("250"))).isEqualByComparingTo("250.00");
        assertThat(PriceMath.apply(list, "DISCOUNT_PCT", bd("20"))).isEqualByComparingTo("183.92");
        assertThat(PriceMath.apply(list, "DISCOUNT_PCT", bd("100"))).isEqualByComparingTo("0.00");
        assertThat(PriceMath.apply(list, "DISCOUNT_AMOUNT", bd("30"))).isEqualByComparingTo("199.90");
        assertThat(PriceMath.apply(list, "DISCOUNT_AMOUNT", bd("500"))).isEqualByComparingTo("0.00");
        assertThatThrownBy(() -> PriceMath.apply(list, "OUTRO", bd("1"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Vigência: vale do início ao fim (inclusive); fim nulo é para sempre")
    void inForce() {
        LocalDate start = LocalDate.of(2026, 12, 1);
        LocalDate end = LocalDate.of(2027, 2, 28);
        assertThat(PriceMath.inForce(start, end, LocalDate.of(2026, 11, 30))).isFalse();
        assertThat(PriceMath.inForce(start, end, start)).isTrue();
        assertThat(PriceMath.inForce(start, end, end)).isTrue();
        assertThat(PriceMath.inForce(start, end, end.plusDays(1))).isFalse();
        assertThat(PriceMath.inForce(start, null, LocalDate.of(2040, 1, 1))).isTrue();
    }

    @Test
    @DisplayName("N meses de preço: termina na véspera do mesmo dia N meses depois")
    void endAfterMonths() {
        assertThat(PriceMath.endAfterMonths(LocalDate.of(2026, 12, 1), 3)).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(PriceMath.endAfterMonths(LocalDate.of(2026, 12, 1), null)).isNull();
    }

    @Test
    @DisplayName("O token do link nunca vai para o banco: só o SHA-256 (64 hex)")
    void tokenHash() {
        assertThat(RazorPricingService.hash("abc")).hasSize(64)
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }
}
