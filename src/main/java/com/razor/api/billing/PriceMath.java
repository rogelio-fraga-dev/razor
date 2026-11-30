package com.razor.api.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * Conta do preço efetivo, sem banco: a tabela, o ciclo e um acordo opcional. Separada do
 * {@link RazorPricingService} para os testes cobrirem cada regra sem Postgres.
 */
public final class PriceMath {

    private PriceMath() {
    }

    public static final String MONTHLY = "MONTHLY";
    public static final String YEARLY = "YEARLY";

    public static final String FIXED = "FIXED";
    public static final String DISCOUNT_PCT = "DISCOUNT_PCT";
    public static final String DISCOUNT_AMOUNT = "DISCOUNT_AMOUNT";

    /** Preço de tabela do ciclo. Sem preço anual cadastrado, o anual é 12 × o mensal. */
    public static BigDecimal listPrice(BigDecimal monthly, BigDecimal yearly, String cycle) {
        if (YEARLY.equals(cycle)) {
            return round(yearly != null ? yearly : monthly.multiply(BigDecimal.valueOf(12)));
        }
        return round(monthly);
    }

    /** Aplica o acordo sobre o preço de tabela. Nunca fica negativo. */
    public static BigDecimal apply(BigDecimal list, String kind, BigDecimal value) {
        BigDecimal v = value == null ? BigDecimal.ZERO : value;
        BigDecimal out = switch (kind) {
            case FIXED -> v;
            case DISCOUNT_PCT -> list.multiply(BigDecimal.valueOf(100).subtract(v.min(BigDecimal.valueOf(100))))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            case DISCOUNT_AMOUNT -> list.subtract(v);
            default -> throw new IllegalArgumentException("Tipo de acordo inválido.");
        };
        return round(out.max(BigDecimal.ZERO));
    }

    /** O acordo vale hoje? Começou e não terminou (fim nulo = para sempre; o dia do fim ainda vale). */
    public static boolean inForce(LocalDate startsOn, LocalDate endsOn, LocalDate today) {
        return !today.isBefore(startsOn) && (endsOn == null || !today.isAfter(endsOn));
    }

    /** Fim de um preço que vale N meses a partir de {@code start}: o dia anterior ao mesmo dia N meses depois. */
    public static LocalDate endAfterMonths(LocalDate start, Integer months) {
        return months == null ? null : start.plusMonths(months).minusDays(1);
    }

    public static BigDecimal round(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
