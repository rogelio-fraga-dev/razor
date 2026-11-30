package com.razor.api.service;

import com.razor.api.tenant.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Regras de comissão da barbearia (V61): como o atendimento coberto pelo clube paga o barbeiro
 * (como avulso, pote por produtividade ou valor fixo) e se a taxa da maquininha sai da base.
 * Sem linha no banco valem os padrões, que reproduzem o comportamento de antes (TABELA, sem taxa).
 */
@Service
@RequiredArgsConstructor
public class CommissionRulesService {

    public static final String TABELA = "TABELA";
    public static final String POTE = "POTE";
    public static final String FIXO = "FIXO";
    public static final String QUANTIDADE = "QUANTIDADE";
    public static final String VALOR = "VALOR";

    private final JdbcTemplate jdbc;

    /**
     * @param clubMode      TABELA (como avulso), POTE ou FIXO
     * @param potPercent    % do que o clube rendeu no período que vira o pote
     * @param potSplit      QUANTIDADE (cada atendimento conta 1) ou VALOR (pesa o preço de tabela)
     * @param fixedAmount   R$ por atendimento coberto, no modo FIXO
     * @param deductCardFee taxa da forma de pagamento (V35) sai da base da comissão
     */
    public record Rules(String clubMode, BigDecimal potPercent, String potSplit, BigDecimal fixedAmount,
                        boolean deductCardFee) {
        public static Rules defaults() {
            return new Rules(TABELA, new BigDecimal("30.00"), VALOR, new BigDecimal("15.00"), false);
        }
    }

    public Rules current() {
        return forShop(TenantContext.getCurrent());
    }

    public Rules forShop(UUID shop) {
        return jdbc.queryForList("select * from commission_rules where barbershop_id = ?", shop).stream().findFirst()
                .map(CommissionRulesService::fromRow).orElseGet(Rules::defaults);
    }

    @Transactional
    public Rules save(Rules in) {
        String mode = norm(in.clubMode());
        if (!Set.of(TABELA, POTE, FIXO).contains(mode)) throw new IllegalArgumentException("Escolha como o clube paga a comissão.");
        String split = norm(in.potSplit());
        if (!Set.of(QUANTIDADE, VALOR).contains(split)) throw new IllegalArgumentException("Escolha como o pote é dividido.");
        BigDecimal pct = in.potPercent() == null ? BigDecimal.ZERO : in.potPercent();
        if (pct.signum() < 0 || pct.compareTo(new BigDecimal("100")) > 0) throw new IllegalArgumentException("O pote vai de 0 a 100%.");
        BigDecimal fixed = in.fixedAmount() == null ? BigDecimal.ZERO : in.fixedAmount();
        if (fixed.signum() < 0) throw new IllegalArgumentException("O valor fixo não pode ser negativo.");
        jdbc.update("""
                insert into commission_rules (barbershop_id, club_mode, pot_percent, pot_split, fixed_amount, deduct_card_fee, updated_at)
                values (?, ?, ?, ?, ?, ?, now())
                on conflict (barbershop_id) do update set club_mode = excluded.club_mode, pot_percent = excluded.pot_percent,
                    pot_split = excluded.pot_split, fixed_amount = excluded.fixed_amount,
                    deduct_card_fee = excluded.deduct_card_fee, updated_at = now()""",
                TenantContext.getCurrent(), mode, pct.setScale(2, RoundingMode.HALF_UP), split,
                fixed.setScale(2, RoundingMode.HALF_UP), in.deductCardFee());
        return current();
    }

    private static Rules fromRow(Map<String, Object> r) {
        return new Rules((String) r.get("club_mode"), (BigDecimal) r.get("pot_percent"), (String) r.get("pot_split"),
                (BigDecimal) r.get("fixed_amount"), Boolean.TRUE.equals(r.get("deduct_card_fee")));
    }

    private static String norm(String v) {
        return v == null ? "" : v.trim().toUpperCase(Locale.ROOT);
    }
}
