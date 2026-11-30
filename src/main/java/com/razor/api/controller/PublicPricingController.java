package com.razor.api.controller;

import com.razor.api.billing.RazorPricingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Preços públicos (V59): o que o site e a tela de cadastro mostram, lidos da tabela do console.
 * Só planos marcados como públicos; nada de acordo, oferta ou dado interno.
 */
@RestController
@RequiredArgsConstructor
public class PublicPricingController {

    private final RazorPricingService pricing;

    public record PublicPlan(String code, String name, String description, java.math.BigDecimal monthlyPrice,
                             java.math.BigDecimal yearlyPrice, Integer aiConversations) {
    }

    @GetMapping("/api/public/pricing")
    public ResponseEntity<Map<String, Object>> pricing() {
        var s = pricing.settings();
        List<PublicPlan> plans = pricing.publicPlans().stream()
                .map(p -> new PublicPlan(p.code(), p.name(), p.description(), p.monthlyPrice(), p.yearlyPrice(), p.aiConversations()))
                .toList();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePublic())
                .body(Map.of("plans", plans, "aiPackSize", s.aiPackSize(), "aiPackPrice", s.aiPackPrice(),
                        "networkDiscountPct", s.networkDiscountPct(), "trialDays", s.trialDays(),
                        "setupFeeMonthly", s.setupFeeMonthly()));
    }

    /** Prévia do link de oferta para a tela de cadastro. Link inválido, usado ou vencido = 404. */
    @GetMapping("/api/signup/offer/{token}")
    public ResponseEntity<Object> offer(@PathVariable String token) {
        return pricing.preview(token).<ResponseEntity<Object>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(404).body(Map.of("error", "Este link de oferta não vale mais.")));
    }
}
