package com.razor.api.controller;

import com.razor.api.billing.RazorPricingService;
import com.razor.api.config.RazorProperties;
import com.razor.api.dto.SignupRequest;
import com.razor.api.model.Barbershop;
import com.razor.api.model.TenantUser;
import com.razor.api.security.JwtService;
import com.razor.api.security.SessionCookies;
import com.razor.api.service.BarbershopProvisioningService.Provisioned;
import com.razor.api.service.SignupService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Cadastro sozinho pela landing (V49): {@code POST /api/signup} cria a barbearia em TRIAL e o
 * usuario dono e ja devolve a sessao aberta — mesmo cookie HttpOnly e mesmo token CSRF novo do
 * {@code POST /api/auth/login}, para o dono cair direto no assistente guiado sem digitar a senha
 * de novo.
 *
 * <p>Publico por definicao. Freios: limite por IP por hora no {@code RateLimitFilter}, honeypot e
 * e-mail unico no {@link SignupService}. Desligavel por config ({@code razor.signup.enabled}):
 * desligado responde 404, como se a rota nao existisse.
 */
@RestController
@RequestMapping("/api/signup")
@RequiredArgsConstructor
public class SignupController {

    private final SignupService signupService;
    private final JwtService jwtService;
    private final SessionCookies sessionCookies;
    private final CsrfTokenRepository csrfTokenRepository;
    private final RazorProperties properties;
    private final RazorPricingService pricing;

    /** Mesmo formato do login (o painel monta a sessao igual) + o que o assistente precisa. */
    public record SignupResponse(UUID barbershopId, String role, String name, String email,
                                 String slug, String status, LocalDateTime trialEndsAt) {
    }

    @PostMapping
    public ResponseEntity<Object> signup(@Valid @RequestBody SignupRequest request, HttpServletRequest http,
                                         HttpServletResponse httpResponse) {
        if (!properties.getSignup().isEnabled()) {
            return ResponseEntity.notFound().build();
        }
        // Link de oferta (V59): reservado antes do cadastro (dois cadastros com o mesmo link, só um
        // leva) e vale como convite. Se o cadastro falhar, o link volta a valer.
        RazorPricingService.Offer offer = null;
        if (request.offer() != null && !request.offer().isBlank()) {
            offer = pricing.reserveOffer(request.offer()).orElse(null);
            if (offer == null) {
                return ResponseEntity.status(HttpStatus.GONE).body(Map.of("error",
                        "Este link de oferta não vale mais (já foi usado, cancelado ou venceu). Fale com a gente."));
            }
            request = request.withPlan(offer.planCode());
        } else if (properties.getSignup().inviteOnly() && !sameCode(properties.getSignup().getInviteCode(), request.invite())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error",
                    "No piloto o cadastro é por convite. Use o link que você recebeu ou fale com a gente no Instagram."));
        }
        try {
            Provisioned p;
            try {
                p = signupService.signup(request);
            } catch (RuntimeException e) {
                if (offer != null) pricing.releaseOffer(offer.id());
                throw e;
            }
            if (offer != null) {
                try {
                    pricing.bindOffer(offer, p.shop().getId());
                } catch (RuntimeException e) {
                    // A conta já existe: não derruba o cadastro. O console mostra o link como usado e o
                    // preço pode ser combinado à mão na barbearia.
                    org.slf4j.LoggerFactory.getLogger(SignupController.class)
                            .error("[OFERTA] Cadastro feito, mas o preço da oferta {} não foi gravado: {}", offer.id(), e.getMessage());
                }
            }
            TenantUser owner = p.owner();
            Barbershop shop = p.shop();
            // Token CSRF novo junto com a sessao, como no login: um XSRF-TOKEN plantado antes da
            // autenticacao nao sobrevive a ela.
            csrfTokenRepository.saveToken(csrfTokenRepository.generateToken(http), http, httpResponse);
            return ResponseEntity.status(HttpStatus.CREATED)
                    .header(HttpHeaders.SET_COOKIE, sessionCookies.issue(jwtService.issue(owner)).toString())
                    .body(new SignupResponse(shop.getId(), owner.getRole().name(), owner.getName(),
                            owner.getEmail(), shop.getSlug(), shop.getStatus(), shop.getTrialEndsAt()));
        } catch (SignupService.SuspectedBotException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** Para a página de cadastro saber se está aberta, só por convite ou fechada. */
    @org.springframework.web.bind.annotation.GetMapping("/status")
    public Map<String, Object> status() {
        var s = properties.getSignup();
        return Map.of("enabled", s.isEnabled(), "inviteOnly", s.isEnabled() && s.inviteOnly());
    }

    private static boolean sameCode(String expected, String given) {
        if (given == null) return false;
        return java.security.MessageDigest.isEqual(expected.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8),
                given.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** JSON quebrado (ou texto fora de UTF-8): mesma resposta {@code {error}}, sem stack do Spring. */
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<Object> unreadable() {
        return ResponseEntity.badRequest().body(Map.of("error", "Não consegui ler o cadastro. Confira os campos."));
    }

    /**
     * Campo faltando ou invalido: a primeira mensagem, em portugues, no formato {@code {error}} do
     * resto da API — o padrao do Spring devolveria um JSON tecnico que a tela nao sabe mostrar.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Object> invalid(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getDefaultMessage())
                .filter(m -> m != null && !m.isBlank())
                .findFirst()
                .orElse("Confira os campos do cadastro.");
        return ResponseEntity.badRequest().body(Map.of("error", msg));
    }
}
