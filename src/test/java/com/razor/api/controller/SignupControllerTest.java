package com.razor.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.razor.api.config.RazorProperties;
import com.razor.api.dto.SignupRequest;
import com.razor.api.model.Barbershop;
import com.razor.api.model.TenantUser;
import com.razor.api.model.UserRole;
import com.razor.api.security.JwtService;
import com.razor.api.security.SessionCookies;
import com.razor.api.service.BarbershopProvisioningService.Provisioned;
import com.razor.api.service.SignupService;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

@ExtendWith(MockitoExtension.class)
@DisplayName("POST /api/signup — cadastro com login automático")
class SignupControllerTest {

    @Mock private SignupService signupService;
    @Mock private JwtService jwtService;
    @Mock private com.razor.api.billing.RazorPricingService pricing;

    private RazorProperties properties;
    private SignupController controller;

    @BeforeEach
    void setUp() {
        properties = new RazorProperties();
        controller = new SignupController(signupService, jwtService, new SessionCookies(properties),
                CookieCsrfTokenRepository.withHttpOnlyFalse(), properties, pricing);
    }

    private SignupRequest req() {
        return new SignupRequest("Barbearia do Zé", "José", "ze@loja.com", "senha1234", "21970001111",
                "Niterói", "solo", null);
    }

    @Test
    @DisplayName("201 com a sessão já aberta (cookie HttpOnly) e um XSRF-TOKEN novo")
    void signup_logsIn() {
        UUID shopId = UUID.randomUUID();
        Barbershop shop = Barbershop.builder().id(shopId).slug("barbearia-do-ze").status(Barbershop.STATUS_TRIAL)
                .trialEndsAt(LocalDateTime.of(2026, 12, 2, 10, 0)).build();
        TenantUser owner = TenantUser.builder().id(UUID.randomUUID()).barbershopId(shopId).email("ze@loja.com")
                .name("José").role(UserRole.OWNER).build();
        when(signupService.signup(any())).thenReturn(new Provisioned(shop, owner));
        when(jwtService.issue(owner)).thenReturn("jwt-token");

        MockHttpServletResponse http = new MockHttpServletResponse();
        ResponseEntity<Object> resp = controller.signup(req(), new MockHttpServletRequest(), http);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String cookie = resp.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(cookie).startsWith(SessionCookies.NAME + "=jwt-token").contains("HttpOnly");
        assertThat(http.getCookie("XSRF-TOKEN")).isNotNull();
        SignupController.SignupResponse body = (SignupController.SignupResponse) resp.getBody();
        assertThat(body.role()).isEqualTo("OWNER");
        assertThat(body.slug()).isEqualTo("barbearia-do-ze");
        assertThat(body.status()).isEqualTo("TRIAL");
        // o token nunca vai no corpo
        assertThat(body.toString()).doesNotContain("jwt-token");
    }

    @Test
    @DisplayName("desligado por config: 404 e nada é criado")
    void signup_disabled() {
        properties.getSignup().setEnabled(false);

        ResponseEntity<Object> resp = controller.signup(req(), new MockHttpServletRequest(), new MockHttpServletResponse());

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        verify(signupService, never()).signup(any());
    }

    @Test
    @DisplayName("honeypot: 400 genérico, sem sessão")
    void signup_honeypot() {
        when(signupService.signup(any())).thenThrow(new SignupService.SuspectedBotException());

        ResponseEntity<Object> resp = controller.signup(req(), new MockHttpServletRequest(), new MockHttpServletResponse());

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).isNull();
    }

    @Test
    @DisplayName("piloto por convite: sem o código certo é 403; status diz que é só por convite")
    void signup_inviteOnly() {
        properties.getSignup().setInviteCode("piloto-abc");
        ResponseEntity<Object> sem = controller.signup(req(), new MockHttpServletRequest(), new MockHttpServletResponse());
        assertThat(sem.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        SignupRequest errado = new SignupRequest("B", "J", "a@b.com", "senha1234", "21970001111", "Rio", "piloto", null, "outro");
        assertThat(controller.signup(errado, new MockHttpServletRequest(), new MockHttpServletResponse()).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(controller.status()).containsEntry("enabled", true).containsEntry("inviteOnly", true);
    }

    private static com.razor.api.billing.RazorPricingService.Offer offer() {
        return new com.razor.api.billing.RazorPricingService.Offer(UUID.randomUUID(), "GESTAO_IA", "MONTHLY", "FIXED",
                new java.math.BigDecimal("250.00"), null, null, true, "primeiro cliente", "acordo de janeiro",
                LocalDateTime.now().plusDays(7), LocalDateTime.now(), null, null, null, UUID.randomUUID(), LocalDateTime.now());
    }

    @Test
    @DisplayName("link de oferta: vale como convite, troca o plano pelo da oferta e grava o preço combinado")
    void signup_withOffer() {
        properties.getSignup().setInviteCode("piloto-abc");
        var o = offer();
        when(pricing.reserveOffer("tok")).thenReturn(java.util.Optional.of(o));
        UUID shopId = UUID.randomUUID();
        Barbershop shop = Barbershop.builder().id(shopId).slug("b").status(Barbershop.STATUS_TRIAL).build();
        TenantUser owner = TenantUser.builder().id(UUID.randomUUID()).barbershopId(shopId).email("ze@loja.com")
                .name("José").role(UserRole.OWNER).build();
        org.mockito.ArgumentCaptor<SignupRequest> sent = org.mockito.ArgumentCaptor.forClass(SignupRequest.class);
        when(signupService.signup(sent.capture())).thenReturn(new Provisioned(shop, owner));
        when(jwtService.issue(owner)).thenReturn("jwt");

        SignupRequest r = new SignupRequest("Barbearia do Zé", "José", "ze@loja.com", "senha1234", "21970001111",
                "Niterói", "solo", null, null, "tok");
        ResponseEntity<Object> resp = controller.signup(r, new MockHttpServletRequest(), new MockHttpServletResponse());

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(sent.getValue().plan()).isEqualTo("GESTAO_IA");
        verify(pricing).bindOffer(o, shopId);
    }

    @Test
    @DisplayName("link de oferta usado/vencido: 410 e nada é criado")
    void signup_offerGone() {
        when(pricing.reserveOffer("velho")).thenReturn(java.util.Optional.empty());
        SignupRequest r = new SignupRequest("B", "J", "a@b.com", "senha1234", "21970001111", "Rio", null, null, null, "velho");
        assertThat(controller.signup(r, new MockHttpServletRequest(), new MockHttpServletResponse()).getStatusCode())
                .isEqualTo(HttpStatus.GONE);
        verify(signupService, never()).signup(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("cadastro falhou: o link de oferta volta a valer")
    void signup_offerReleasedOnFailure() {
        var o = offer();
        when(pricing.reserveOffer("tok")).thenReturn(java.util.Optional.of(o));
        when(signupService.signup(org.mockito.ArgumentMatchers.any()))
                .thenThrow(new com.razor.api.service.ConflictException("Este e-mail já tem conta. Entre pelo login."));
        SignupRequest r = new SignupRequest("B", "J", "a@b.com", "senha1234", "21970001111", "Rio", null, null, null, "tok");
        try {
            controller.signup(r, new MockHttpServletRequest(), new MockHttpServletResponse());
        } catch (RuntimeException expected) {
            // o handler global transforma em 409; aqui só importa devolver o link
        }
        verify(pricing).releaseOffer(o.id());
    }
}
