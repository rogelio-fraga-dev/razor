package com.razor.api.service;

import com.razor.api.model.Barbershop;
import com.razor.api.repository.BarbershopRepository;
import com.razor.api.tenant.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * O que cada plano libera. O plano é o {@code signup_plan} da barbearia; sem plano, tudo liberado
 * (contas antigas e a demo continuam como estavam).
 *
 * <ul>
 *   <li><b>PILOTO</b> (26/11): sem cartão fidelidade, clube de assinatura e pacotes — no teste grátis
 *       não há cobrança recorrente de cliente nem benefício acumulado que depois some.</li>
 *   <li><b>GESTAO</b> (V59): tudo, menos a IA no WhatsApp — o painel funciona inteiro sem o bot.</li>
 *   <li><b>GESTAO_IA</b>, <b>CORTESIA</b> e os antigos SOLO/EQUIPE/PRO: tudo liberado.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class PlanFeatures {

    public enum Feature {
        /** Pontos por visita e cupom da cartela cheia. */
        LOYALTY,
        /** Clube de assinatura (planos e benefícios). */
        CLUB,
        /** Pacotes de cortes pagos adiantado. */
        PACKAGES,
        /** A IA atendendo no WhatsApp (o bot responde os clientes). */
        AI_BOT
    }

    public static final String PILOT = "PILOTO";
    public static final String MANAGEMENT_ONLY = "GESTAO";

    private final BarbershopRepository barbershopRepository;

    /** Funções desligadas para um plano. */
    public static Set<Feature> disabledFor(String plan) {
        String p = plan == null ? "" : plan.trim().toUpperCase(Locale.ROOT);
        if (PILOT.equals(p)) return EnumSet.of(Feature.LOYALTY, Feature.CLUB, Feature.PACKAGES);
        if (MANAGEMENT_ONLY.equals(p)) return EnumSet.of(Feature.AI_BOT);
        return EnumSet.noneOf(Feature.class);
    }

    /** Plano da barbearia atual (do contexto da requisição/mensagem), ou nulo. */
    public String currentPlan() {
        UUID shop = TenantContext.getCurrent();
        if (shop == null) return null;
        return barbershopRepository.findById(shop).map(Barbershop::getSignupPlan).orElse(null);
    }

    public boolean enabled(Feature feature) {
        return !disabledFor(currentPlan()).contains(feature);
    }
}
