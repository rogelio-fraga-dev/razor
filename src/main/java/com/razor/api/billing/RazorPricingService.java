package com.razor.api.billing;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Planos e preços do Razor (V59): a tabela que o site mostra, o preço combinado com uma barbearia
 * e o link de oferta. O preço que a cobrança vai usar sai de um lugar só: {@link #effective(UUID)}.
 *
 * <p>Regra: quem assina pelo site paga a tabela; um acordo feito fora do site é registrado aqui pelo
 * dono do Razor e vale enquanto estiver no prazo. Reajuste da tabela não mexe em quem tem acordo.
 */
@Service
public class RazorPricingService {

    private static final ZoneId BR = ZoneId.of("America/Sao_Paulo");
    /** Planos que geram cobrança. PILOTO e CORTESIA são internos (preço zero). */
    public static final Set<String> PAID_PLANS = Set.of("GESTAO", "GESTAO_IA");
    public static final Set<String> INTERNAL_PLANS = Set.of("PILOTO", "CORTESIA");
    private static final Set<String> CYCLES = Set.of(PriceMath.MONTHLY, PriceMath.YEARLY);
    private static final Set<String> KINDS = Set.of(PriceMath.FIXED, PriceMath.DISCOUNT_PCT, PriceMath.DISCOUNT_AMOUNT);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final Clock clock;

    @Autowired
    public RazorPricingService(JdbcTemplate jdbc) {
        this(jdbc, Clock.system(BR));
    }

    RazorPricingService(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ tipos

    public record Plan(String code, String name, String description, BigDecimal monthlyPrice, BigDecimal yearlyPrice,
                       Integer aiConversations, boolean publicListed, int sortOrder, LocalDateTime updatedAt) {
    }

    public record Settings(int aiPackSize, BigDecimal aiPackPrice, BigDecimal networkDiscountPct, int trialDays,
                           BigDecimal setupFeeMonthly, LocalDateTime updatedAt) {
    }

    public record Agreement(UUID id, UUID barbershopId, String planCode, String billingCycle, String kind, BigDecimal value,
                            LocalDate startsOn, LocalDate endsOn, Integer aiConversations, boolean feesIncluded,
                            String reason, LocalDateTime createdAt, LocalDateTime revokedAt) {
    }

    /**
     * Preço que vale hoje para uma barbearia.
     *
     * @param source TABELA (paga a tabela), COMBINADO (acordo vigente), INTERNO (piloto/cortesia, zero)
     *               ou SEM_PLANO (conta antiga, sem plano de cobrança)
     */
    public record EffectivePrice(String planCode, String planName, String billingCycle, BigDecimal listPrice,
                                 BigDecimal price, String source, UUID agreementId, LocalDate endsOn,
                                 Integer aiConversations, boolean feesIncluded) {
    }

    public record AgreementInput(String planCode, String billingCycle, String kind, BigDecimal value, LocalDate startsOn,
                                 LocalDate endsOn, Integer aiConversations, boolean feesIncluded, String reason) {
    }

    public record OfferInput(String planCode, String billingCycle, String kind, BigDecimal value, Integer durationMonths,
                             Integer aiConversations, boolean feesIncluded, String label, String reason, int validDays) {
    }

    public record Offer(UUID id, String planCode, String billingCycle, String kind, BigDecimal value, Integer durationMonths,
                        Integer aiConversations, boolean feesIncluded, String label, String reason, LocalDateTime expiresAt,
                        LocalDateTime usedAt, UUID usedByShop, String usedByShopName, LocalDateTime revokedAt,
                        UUID createdBy, LocalDateTime createdAt) {
        public String state(LocalDateTime now) {
            if (revokedAt != null) return "CANCELADO";
            if (usedAt != null) return "USADO";
            if (!expiresAt.isAfter(now)) return "EXPIRADO";
            return "ABERTO";
        }
    }

    /** Link recém-criado: o token aparece só aqui (o banco guarda o hash). */
    public record CreatedOffer(UUID id, String token, LocalDateTime expiresAt) {
    }

    /** O que a página de cadastro mostra de uma oferta (sem dado interno). */
    public record OfferPreview(String planCode, String planName, String billingCycle, BigDecimal listPrice,
                               BigDecimal price, Integer durationMonths, LocalDateTime expiresAt) {
    }

    // ------------------------------------------------------------------ tabela

    public List<Plan> plans() {
        return jdbc.query("select * from plan_catalog order by sort_order, code", (rs, i) -> plan(rs));
    }

    public List<Plan> publicPlans() {
        return plans().stream().filter(Plan::publicListed).toList();
    }

    public Optional<Plan> plan(String code) {
        return plans().stream().filter(p -> p.code().equals(code)).findFirst();
    }

    @Transactional
    public void updatePlan(String code, String name, String description, BigDecimal monthly, BigDecimal yearly,
                           Integer aiConversations, boolean publicListed, UUID by) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty() || n.length() > 60) throw new IllegalArgumentException("Informe o nome do plano (até 60 letras).");
        if (monthly == null || monthly.signum() < 0) throw new IllegalArgumentException("Preço mensal inválido.");
        if (yearly != null && yearly.signum() < 0) throw new IllegalArgumentException("Preço anual inválido.");
        if (aiConversations != null && aiConversations < 0) throw new IllegalArgumentException("Cota de IA inválida.");
        String d = description == null ? null : description.trim();
        if (d != null && d.length() > 300) throw new IllegalArgumentException("Descrição com no máximo 300 letras.");
        int rows = jdbc.update("""
                update plan_catalog set name = ?, description = ?, monthly_price = ?, yearly_price = ?, ai_conversations = ?,
                       public_listed = ?, updated_at = now(), updated_by = ? where code = ?""",
                n, d, PriceMath.round(monthly), yearly == null ? null : PriceMath.round(yearly), aiConversations,
                publicListed, by, code);
        if (rows == 0) throw new IllegalArgumentException("Plano não encontrado.");
    }

    public Settings settings() {
        return jdbc.queryForObject("select * from pricing_settings where id = 1", (rs, i) -> new Settings(
                rs.getInt("ai_pack_size"), rs.getBigDecimal("ai_pack_price"), rs.getBigDecimal("network_discount_pct"),
                rs.getInt("trial_days"), rs.getBigDecimal("setup_fee_monthly"), ts(rs, "updated_at")));
    }

    @Transactional
    public void updateSettings(Settings s, UUID by) {
        if (s.aiPackSize() <= 0) throw new IllegalArgumentException("O pacote extra precisa ter pelo menos 1 conversa.");
        if (s.aiPackPrice() == null || s.aiPackPrice().signum() < 0) throw new IllegalArgumentException("Preço do pacote inválido.");
        if (s.networkDiscountPct() == null || s.networkDiscountPct().signum() < 0
                || s.networkDiscountPct().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalArgumentException("Desconto da Rede entre 0 e 100%.");
        }
        if (s.trialDays() < 0 || s.trialDays() > 90) throw new IllegalArgumentException("Teste grátis de 0 a 90 dias.");
        if (s.setupFeeMonthly() == null || s.setupFeeMonthly().signum() < 0) throw new IllegalArgumentException("Implantação inválida.");
        jdbc.update("""
                update pricing_settings set ai_pack_size = ?, ai_pack_price = ?, network_discount_pct = ?, trial_days = ?,
                       setup_fee_monthly = ?, updated_at = now(), updated_by = ? where id = 1""",
                s.aiPackSize(), PriceMath.round(s.aiPackPrice()), PriceMath.round(s.networkDiscountPct()), s.trialDays(),
                PriceMath.round(s.setupFeeMonthly()), by);
    }

    // ------------------------------------------------------------------ preço efetivo

    public EffectivePrice effective(UUID shopId) {
        Map<String, Object> shop = jdbc.queryForList(
                "select signup_plan, billing_cycle from barbershops where id = ?", shopId).stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Barbearia não encontrada."));
        Map<String, Plan> catalog = plans().stream().collect(Collectors.toMap(Plan::code, Function.identity()));
        LocalDate today = LocalDate.now(clock);
        Optional<Agreement> open = openAgreement(shopId).filter(a -> PriceMath.inForce(a.startsOn(), a.endsOn(), today));
        if (open.isPresent()) {
            Agreement a = open.get();
            Plan p = catalog.get(a.planCode());
            BigDecimal list = PriceMath.listPrice(p.monthlyPrice(), p.yearlyPrice(), a.billingCycle());
            return new EffectivePrice(p.code(), p.name(), a.billingCycle(), list, PriceMath.apply(list, a.kind(), a.value()),
                    "COMBINADO", a.id(), a.endsOn(), a.aiConversations() != null ? a.aiConversations() : p.aiConversations(),
                    a.feesIncluded());
        }
        String planCode = (String) shop.get("signup_plan");
        String cycle = (String) shop.get("billing_cycle");
        Plan p = planCode == null ? null : catalog.get(planCode);
        if (p == null) {
            return new EffectivePrice(planCode, null, cycle, null, null, "SEM_PLANO", null, null, null, false);
        }
        BigDecimal list = PriceMath.listPrice(p.monthlyPrice(), p.yearlyPrice(), cycle);
        if (INTERNAL_PLANS.contains(p.code())) {
            return new EffectivePrice(p.code(), p.name(), cycle, list, BigDecimal.ZERO.setScale(2), "INTERNO", null, null,
                    p.aiConversations(), false);
        }
        return new EffectivePrice(p.code(), p.name(), cycle, list, list, "TABELA", null, null, p.aiConversations(), false);
    }

    // ------------------------------------------------------------------ preço combinado

    public Optional<Agreement> openAgreement(UUID shopId) {
        return jdbc.query("select * from shop_price_agreements where barbershop_id = ? and revoked_at is null",
                (rs, i) -> agreement(rs), shopId).stream().findFirst();
    }

    public List<Agreement> agreements(UUID shopId) {
        return jdbc.query("select * from shop_price_agreements where barbershop_id = ? order by created_at desc limit 50",
                (rs, i) -> agreement(rs), shopId);
    }

    /**
     * Combina um preço com a barbearia. Encerra o acordo anterior e passa a barbearia para o plano e o
     * ciclo do acordo (a cobrança usa o preço a partir da próxima mensalidade).
     */
    @Transactional
    public UUID createAgreement(UUID shopId, AgreementInput in, UUID by) {
        validate(in.planCode(), in.billingCycle(), in.kind(), in.value(), in.aiConversations());
        String reason = in.reason() == null ? "" : in.reason().trim();
        if (reason.length() < 3) throw new IllegalArgumentException("Escreva o motivo do acordo (fica na trilha).");
        if (reason.length() > 500) throw new IllegalArgumentException("Motivo com no máximo 500 letras.");
        LocalDate start = in.startsOn() != null ? in.startsOn() : LocalDate.now(clock);
        if (in.endsOn() != null && in.endsOn().isBefore(start)) throw new IllegalArgumentException("O fim não pode ser antes do início.");
        if (jdbc.queryForList("select 1 from barbershops where id = ?", shopId).isEmpty()) {
            throw new IllegalArgumentException("Barbearia não encontrada.");
        }
        jdbc.update("update shop_price_agreements set revoked_at = now(), revoked_by = ? where barbershop_id = ? and revoked_at is null",
                by, shopId);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into shop_price_agreements (id, barbershop_id, plan_code, billing_cycle, kind, value, starts_on, ends_on,
                       ai_conversations, fees_included, reason, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, shopId, in.planCode(), in.billingCycle(), in.kind(), PriceMath.round(in.value()), Date.valueOf(start),
                in.endsOn() == null ? null : Date.valueOf(in.endsOn()), in.aiConversations(), in.feesIncluded(), reason, by);
        jdbc.update("update barbershops set signup_plan = ?, billing_cycle = ?, updated_at = now() where id = ?",
                in.planCode(), in.billingCycle(), shopId);
        return id;
    }

    /** Encerra o acordo vigente: a barbearia volta a pagar a tabela do plano dela. */
    @Transactional
    public boolean revokeAgreement(UUID shopId, UUID by) {
        return jdbc.update("update shop_price_agreements set revoked_at = now(), revoked_by = ? where barbershop_id = ? and revoked_at is null",
                by, shopId) > 0;
    }

    /** Plano e ciclo pela tabela (sem acordo), trocados pelo console. */
    @Transactional
    public void setPlanAndCycle(UUID shopId, String planCode, String cycle) {
        String p = planCode == null || planCode.isBlank() ? null : planCode.trim().toUpperCase(Locale.ROOT);
        if (p != null && !p.matches("SOLO|EQUIPE|PRO") && plan(p).isEmpty()) throw new IllegalArgumentException("Plano inválido.");
        String c = cycle == null ? PriceMath.MONTHLY : cycle.trim().toUpperCase(Locale.ROOT);
        if (!CYCLES.contains(c)) throw new IllegalArgumentException("Ciclo inválido (mensal ou anual).");
        jdbc.update("update barbershops set signup_plan = ?, billing_cycle = ?, updated_at = now() where id = ?", p, c, shopId);
    }

    // ------------------------------------------------------------------ link de oferta

    @Transactional
    public CreatedOffer createOffer(OfferInput in, UUID by) {
        validate(in.planCode(), in.billingCycle(), in.kind(), in.value(), in.aiConversations());
        String label = in.label() == null ? "" : in.label().trim();
        if (label.length() < 2 || label.length() > 120) throw new IllegalArgumentException("Diga para quem é o link (até 120 letras).");
        String reason = in.reason() == null ? "" : in.reason().trim();
        if (reason.length() < 3 || reason.length() > 500) throw new IllegalArgumentException("Escreva o motivo da oferta.");
        if (in.durationMonths() != null && (in.durationMonths() < 1 || in.durationMonths() > 120)) {
            throw new IllegalArgumentException("Duração de 1 a 120 meses (ou para sempre).");
        }
        if (in.validDays() < 1 || in.validDays() > 60) throw new IllegalArgumentException("O link vale de 1 a 60 dias.");
        byte[] raw = new byte[24];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        UUID id = UUID.randomUUID();
        LocalDateTime expires = LocalDateTime.now(clock).plusDays(in.validDays());
        jdbc.update("""
                insert into price_offer_links (id, token_hash, plan_code, billing_cycle, kind, value, duration_months,
                       ai_conversations, fees_included, label, reason, expires_at, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, hash(token), in.planCode(), in.billingCycle(), in.kind(), PriceMath.round(in.value()), in.durationMonths(),
                in.aiConversations(), in.feesIncluded(), label, reason, Timestamp.valueOf(expires), by);
        return new CreatedOffer(id, token, expires);
    }

    public List<Offer> offers() {
        return jdbc.query("""
                select o.*, b.name as used_by_shop_name from price_offer_links o
                  left join barbershops b on b.id = o.used_by_shop
                 order by o.created_at desc limit 100""", (rs, i) -> offer(rs));
    }

    @Transactional
    public boolean revokeOffer(UUID id) {
        return jdbc.update("update price_offer_links set revoked_at = now() where id = ? and used_at is null and revoked_at is null", id) > 0;
    }

    /** Oferta válida para a página de cadastro mostrar, sem marcar como usada. */
    public Optional<OfferPreview> preview(String token) {
        return validOffer(token).map(o -> {
            Plan p = plan(o.planCode()).orElseThrow();
            BigDecimal list = PriceMath.listPrice(p.monthlyPrice(), p.yearlyPrice(), o.billingCycle());
            return new OfferPreview(p.code(), p.name(), o.billingCycle(), list, PriceMath.apply(list, o.kind(), o.value()),
                    o.durationMonths(), o.expiresAt());
        });
    }

    /**
     * Reserva a oferta para um cadastro (atômico: dois cadastros com o mesmo link, só um leva). Se o
     * cadastro falhar, {@link #releaseOffer(UUID)} devolve o link.
     */
    @Transactional
    public Optional<Offer> reserveOffer(String token) {
        if (token == null || token.isBlank() || token.length() > 80) return Optional.empty();
        List<UUID> ids = jdbc.queryForList("""
                update price_offer_links set used_at = now()
                 where token_hash = ? and used_at is null and revoked_at is null and expires_at > now()
                returning id""", UUID.class, hash(token.trim()));
        if (ids.isEmpty()) return Optional.empty();
        return jdbc.query("select o.*, null as used_by_shop_name from price_offer_links o where o.id = ?",
                (rs, i) -> offer(rs), ids.get(0)).stream().findFirst();
    }

    @Transactional
    public void releaseOffer(UUID offerId) {
        jdbc.update("update price_offer_links set used_at = null, used_by_shop = null where id = ? and used_by_shop is null", offerId);
    }

    /** Depois do cadastro: liga a oferta à barbearia nova e cria o acordo com o preço combinado. */
    @Transactional
    public UUID bindOffer(Offer o, UUID shopId) {
        jdbc.update("update price_offer_links set used_by_shop = ? where id = ?", shopId, o.id());
        LocalDate start = LocalDate.now(clock);
        return createAgreement(shopId, new AgreementInput(o.planCode(), o.billingCycle(), o.kind(), o.value(), start,
                PriceMath.endAfterMonths(start, o.durationMonths()), o.aiConversations(), o.feesIncluded(),
                "Link de oferta (" + o.label() + "): " + o.reason()), o.createdBy());
    }

    private Optional<Offer> validOffer(String token) {
        if (token == null || token.isBlank() || token.length() > 80) return Optional.empty();
        LocalDateTime now = LocalDateTime.now(clock);
        return jdbc.query("select o.*, null as used_by_shop_name from price_offer_links o where o.token_hash = ?",
                (rs, i) -> offer(rs), hash(token.trim())).stream().filter(o -> "ABERTO".equals(o.state(now))).findFirst();
    }

    // ------------------------------------------------------------------ apoio

    private void validate(String planCode, String cycle, String kind, BigDecimal value, Integer ai) {
        if (planCode == null || plan(planCode).isEmpty()) throw new IllegalArgumentException("Plano inválido.");
        if (cycle == null || !CYCLES.contains(cycle)) throw new IllegalArgumentException("Ciclo inválido (mensal ou anual).");
        if (kind == null || !KINDS.contains(kind)) throw new IllegalArgumentException("Tipo de preço inválido.");
        if (value == null || value.signum() < 0) throw new IllegalArgumentException("Valor inválido.");
        if (PriceMath.DISCOUNT_PCT.equals(kind) && value.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalArgumentException("Desconto de no máximo 100%.");
        }
        if (ai != null && ai < 0) throw new IllegalArgumentException("Cota de IA inválida.");
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Plan plan(ResultSet rs) throws SQLException {
        return new Plan(rs.getString("code"), rs.getString("name"), rs.getString("description"), rs.getBigDecimal("monthly_price"),
                rs.getBigDecimal("yearly_price"), (Integer) rs.getObject("ai_conversations"), rs.getBoolean("public_listed"),
                rs.getInt("sort_order"), ts(rs, "updated_at"));
    }

    private static Agreement agreement(ResultSet rs) throws SQLException {
        return new Agreement((UUID) rs.getObject("id"), (UUID) rs.getObject("barbershop_id"), rs.getString("plan_code"),
                rs.getString("billing_cycle"), rs.getString("kind"), rs.getBigDecimal("value"), rs.getDate("starts_on").toLocalDate(),
                rs.getDate("ends_on") == null ? null : rs.getDate("ends_on").toLocalDate(), (Integer) rs.getObject("ai_conversations"),
                rs.getBoolean("fees_included"), rs.getString("reason"), ts(rs, "created_at"), ts(rs, "revoked_at"));
    }

    private static Offer offer(ResultSet rs) throws SQLException {
        return new Offer((UUID) rs.getObject("id"), rs.getString("plan_code"), rs.getString("billing_cycle"), rs.getString("kind"),
                rs.getBigDecimal("value"), (Integer) rs.getObject("duration_months"), (Integer) rs.getObject("ai_conversations"),
                rs.getBoolean("fees_included"), rs.getString("label"), rs.getString("reason"), ts(rs, "expires_at"),
                ts(rs, "used_at"), (UUID) rs.getObject("used_by_shop"), rs.getString("used_by_shop_name"), ts(rs, "revoked_at"),
                (UUID) rs.getObject("created_by"), ts(rs, "created_at"));
    }

    private static LocalDateTime ts(ResultSet rs, String col) throws SQLException {
        Timestamp t = rs.getTimestamp(col);
        return t == null ? null : t.toLocalDateTime();
    }

    LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
