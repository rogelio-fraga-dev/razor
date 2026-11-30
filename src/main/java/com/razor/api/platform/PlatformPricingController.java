package com.razor.api.platform;

import com.razor.api.billing.PriceMath;
import com.razor.api.billing.RazorPricingService;
import com.razor.api.security.ClientIp;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Planos e preços no console (V59): tabela do site, regras gerais, preço combinado por barbearia e
 * links de oferta. Tudo que muda algo exige o 2FA ativo e entra na Trilha com o "de → para".
 */
@RestController
@RequestMapping("/api/platform")
@RequiredArgsConstructor
public class PlatformPricingController {

    private final RazorPricingService pricing;
    private final PlatformAuditLog audit;

    public record PlanBody(String name, String description, BigDecimal monthlyPrice, BigDecimal yearlyPrice,
                           Integer aiConversations, boolean publicListed) {
    }

    public record SettingsBody(int aiPackSize, BigDecimal aiPackPrice, BigDecimal networkDiscountPct, int trialDays,
                               BigDecimal setupFeeMonthly) {
    }

    public record PlanCycleBody(String plan, String billingCycle) {
    }

    // ------------------------------------------------------------------ tabela

    @GetMapping("/pricing")
    public Map<String, Object> pricing() {
        return Map.of("plans", pricing.plans(), "settings", pricing.settings());
    }

    @PutMapping("/pricing/plans/{code}")
    public ResponseEntity<Object> updatePlan(@PathVariable String code, @RequestBody PlanBody b,
                                             @AuthenticationPrincipal PlatformSecurity.PlatformPrincipal p, HttpServletRequest http) {
        requireMfa(p);
        String before = pricing.plan(code).map(x -> money(x.monthlyPrice()) + "/mês, " + money(x.yearlyPrice()) + "/ano, IA "
                + x.aiConversations()).orElse("?");
        return run(() -> {
            pricing.updatePlan(code, b.name(), b.description(), b.monthlyPrice(), b.yearlyPrice(), b.aiConversations(),
                    b.publicListed(), p.userId());
            audit.record(p.userId(), "PRICING_PLAN", null, code + ": " + before + " → " + money(b.monthlyPrice()) + "/mês, "
                    + money(b.yearlyPrice()) + "/ano, IA " + b.aiConversations() + (b.publicListed() ? "" : " (oculto)"), ClientIp.of(http));
            return null;
        });
    }

    @PutMapping("/pricing/settings")
    public ResponseEntity<Object> updateSettings(@RequestBody SettingsBody b,
                                                 @AuthenticationPrincipal PlatformSecurity.PlatformPrincipal p, HttpServletRequest http) {
        requireMfa(p);
        return run(() -> {
            pricing.updateSettings(new RazorPricingService.Settings(b.aiPackSize(), b.aiPackPrice(), b.networkDiscountPct(),
                    b.trialDays(), b.setupFeeMonthly(), null), p.userId());
            audit.record(p.userId(), "PRICING_SETTINGS", null, "pacote IA " + b.aiPackSize() + " por " + money(b.aiPackPrice())
                    + ", Rede -" + b.networkDiscountPct() + "%, teste " + b.trialDays() + " dias, implantação "
                    + money(b.setupFeeMonthly()), ClientIp.of(http));
            return null;
        });
    }

    // ------------------------------------------------------------------ preço por barbearia

    @GetMapping("/shops/{id}/price")
    public Map<String, Object> shopPrice(@PathVariable UUID id) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("effective", pricing.effective(id));
        out.put("agreements", pricing.agreements(id));
        return out;
    }

    @PostMapping("/shops/{id}/plan-cycle")
    public ResponseEntity<Object> planCycle(@PathVariable UUID id, @RequestBody PlanCycleBody b,
                                            @AuthenticationPrincipal PlatformSecurity.PlatformPrincipal p, HttpServletRequest http) {
        requireMfa(p);
        return run(() -> {
            pricing.setPlanAndCycle(id, b.plan(), b.billingCycle());
            audit.record(p.userId(), "SHOP_PLAN", id, b.plan() + " · " + b.billingCycle(), ClientIp.of(http));
            return null;
        });
    }

    @PostMapping("/shops/{id}/price-agreement")
    public ResponseEntity<Object> createAgreement(@PathVariable UUID id, @RequestBody RazorPricingService.AgreementInput b,
                                                  @AuthenticationPrincipal PlatformSecurity.PlatformPrincipal p, HttpServletRequest http) {
        requireMfa(p);
        RazorPricingService.EffectivePrice before = pricing.effective(id);
        return run(() -> {
            UUID agreement = pricing.createAgreement(id, b, p.userId());
            RazorPricingService.EffectivePrice after = pricing.effective(id);
            audit.record(p.userId(), "SHOP_PRICE_AGREEMENT", id, describe(before) + " → " + describe(after)
                    + (b.endsOn() == null ? " (para sempre)" : " (até " + b.endsOn() + ")") + " · " + b.reason(), ClientIp.of(http));
            return Map.of("id", agreement, "effective", after);
        });
    }

    @PostMapping("/shops/{id}/price-agreement/revoke")
    public ResponseEntity<Object> revokeAgreement(@PathVariable UUID id,
                                                  @AuthenticationPrincipal PlatformSecurity.PlatformPrincipal p, HttpServletRequest http) {
        requireMfa(p);
        RazorPricingService.EffectivePrice before = pricing.effective(id);
        return run(() -> {
            if (!pricing.revokeAgreement(id, p.userId())) throw new IllegalArgumentException("Não há preço combinado vigente.");
            audit.record(p.userId(), "SHOP_PRICE_REVOKE", id, describe(before) + " → " + describe(pricing.effective(id)),
                    ClientIp.of(http));
            return null;
        });
    }

    // ------------------------------------------------------------------ links de oferta

    @GetMapping("/offers")
    public List<Map<String, Object>> offers() {
        var now = java.time.LocalDateTime.now(java.time.ZoneId.of("America/Sao_Paulo"));
        return pricing.offers().stream().map(o -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("offer", o);
            m.put("state", o.state(now));
            return m;
        }).toList();
    }

    @PostMapping("/offers")
    public ResponseEntity<Object> createOffer(@RequestBody RazorPricingService.OfferInput b,
                                              @AuthenticationPrincipal PlatformSecurity.PlatformPrincipal p, HttpServletRequest http) {
        requireMfa(p);
        return run(() -> {
            RazorPricingService.CreatedOffer c = pricing.createOffer(b, p.userId());
            audit.record(p.userId(), "OFFER_CREATE", null, b.label() + ": " + b.planCode() + " " + b.kind() + " " + b.value()
                    + (b.durationMonths() == null ? " para sempre" : " por " + b.durationMonths() + " meses"), ClientIp.of(http));
            // O token só sai aqui: o banco guarda o hash.
            return Map.of("id", c.id(), "path", "/cadastro?oferta=" + c.token(), "expiresAt", c.expiresAt());
        });
    }

    @PostMapping("/offers/{id}/revoke")
    public ResponseEntity<Object> revokeOffer(@PathVariable UUID id,
                                              @AuthenticationPrincipal PlatformSecurity.PlatformPrincipal p, HttpServletRequest http) {
        requireMfa(p);
        return run(() -> {
            if (!pricing.revokeOffer(id)) throw new IllegalArgumentException("Esse link já foi usado ou cancelado.");
            audit.record(p.userId(), "OFFER_REVOKE", null, id.toString(), ClientIp.of(http));
            return null;
        });
    }

    // ------------------------------------------------------------------ apoio

    private static String describe(RazorPricingService.EffectivePrice e) {
        if (e.price() == null) return "sem plano";
        return e.planCode() + " " + money(e.price()) + (PriceMath.YEARLY.equals(e.billingCycle()) ? "/ano" : "/mês")
                + " (" + e.source().toLowerCase() + ")";
    }

    private static String money(BigDecimal v) {
        return v == null ? "—" : "R$ " + v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString().replace('.', ',');
    }

    private static ResponseEntity<Object> run(Supplier<Object> action) {
        try {
            Object body = action.get();
            return body == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(body);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Valores inválidos para o banco (confira o plano e os números)."));
        }
    }

    private static void requireMfa(PlatformSecurity.PlatformPrincipal p) {
        if (p == null || !p.mfaEnabled()) throw new PlatformExceptionHandler.MfaRequiredException();
    }
}
