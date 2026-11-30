package com.razor.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.razor.api.model.Appointment;
import com.razor.api.model.CashPaymentMethod;
import com.razor.api.model.Customer;
import com.razor.api.model.PaymentStatus;
import com.razor.api.model.PlanBenefit;
import com.razor.api.model.Product;
import com.razor.api.model.ProductSale;
import com.razor.api.model.Professional;
import com.razor.api.model.ServiceOffering;
import com.razor.api.repository.AppointmentRepository;
import com.razor.api.repository.CustomerRepository;
import com.razor.api.repository.PackageUsageRepository;
import com.razor.api.repository.ProductRepository;
import com.razor.api.repository.ProductSaleRepository;
import com.razor.api.repository.ProfessionalRepository;
import com.razor.api.repository.ServiceOfferingRepository;
import com.razor.api.service.CommissionService.ProfessionalCommission;
import com.razor.api.service.PricingService.ServiceCategory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.jdbc.core.JdbcTemplate;

/** Regras de comissão da V61: pote do clube, valor fixo, extra do assinante, produto e taxa. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CommissionRulesTest {

    @Mock private AppointmentRepository appointmentRepository;
    @Mock private ProfessionalRepository professionalRepository;
    @Mock private ProductSaleRepository productSaleRepository;
    @Mock private ServiceOfferingRepository serviceOfferingRepository;
    @Mock private PricingService pricingService;
    @Mock private PackageUsageRepository packageUsageRepository;
    @Mock private CommissionRulesService rulesService;
    @Mock private CustomerRepository customerRepository;
    @Mock private PlanPricingService planPricingService;
    @Mock private ProductRepository productRepository;
    @Mock private JdbcTemplate jdbc;

    private CommissionService service;

    // Mês inteiro: o pote usa a receita do mês cheio (sem proporção).
    private static final LocalDate INI = LocalDate.of(2026, 11, 1);
    private static final LocalDate FIM = LocalDate.of(2026, 11, 30);
    private static final LocalDate DIA = LocalDate.of(2026, 11, 10);
    private final UUID rafael = UUID.randomUUID();
    private final UUID bruno = UUID.randomUUID();
    private static final String ASSINANTE_1 = "5511900000001";
    private static final String ASSINANTE_2 = "5511900000002";
    private static final String AVULSO = "5511900000003";

    @BeforeEach
    void setUp() {
        service = new CommissionService(appointmentRepository, professionalRepository, productSaleRepository,
                serviceOfferingRepository, pricingService, packageUsageRepository, rulesService, customerRepository,
                planPricingService, productRepository, jdbc);
        when(professionalRepository.findByBarbershopId(any())).thenReturn(List.of(
                Professional.builder().id(rafael).name("Rafael").commissionPercent(new BigDecimal("50")).active(true).build(),
                Professional.builder().id(bruno).name("Bruno").commissionPercent(new BigDecimal("40")).active(true).build()));
        when(pricingService.quoter()).thenReturn(PricingService.Quoter.legacy(Map.of(
                ServiceCategory.SIMPLES, new BigDecimal("35.00"),
                ServiceCategory.BARBA, new BigDecimal("30.00"),
                ServiceCategory.COMBO, new BigDecimal("60.00")), null));
        when(pricingService.categorize("Corte")).thenReturn(ServiceCategory.SIMPLES);
        when(pricingService.categorize("Combo")).thenReturn(ServiceCategory.COMBO);
        when(serviceOfferingRepository.findByBarbershopId(any())).thenReturn(List.of(
                ServiceOffering.builder().id(UUID.randomUUID()).name("Corte").price(new BigDecimal("35")).build(),
                ServiceOffering.builder().id(UUID.randomUUID()).name("Combo").price(new BigDecimal("60")).build()));
        UUID plano = UUID.randomUUID();
        when(customerRepository.findByBarbershopId(any())).thenReturn(List.of(
                Customer.builder().phoneNumber(ASSINANTE_1).subscriptionPlanId(plano).build(),
                Customer.builder().phoneNumber(ASSINANTE_2).subscriptionPlanId(plano).build(),
                Customer.builder().phoneNumber(AVULSO).build()));
        // O plano cobre tudo (100% OFF) — o Combo do teste de "extra" troca isto.
        when(planPricingService.priceFor(any(), eq(PlanBenefit.TargetType.SERVICO), any(), anyString(), any(), any()))
                .thenAnswer(inv -> new PlanPricingService.PricedItem(inv.getArgument(3), inv.getArgument(4),
                        BigDecimal.ZERO.setScale(2), new BigDecimal("100"), true));
        // Clube rende R$ 200 no mês (2 assinantes × R$ 100).
        when(jdbc.queryForObject(contains("subscription_plans"), eq(BigDecimal.class), any())).thenReturn(new BigDecimal("200.00"));
        when(appointmentRepository.findWithProfessionalBetween(any(), any(), any())).thenReturn(List.of(
                appt(rafael, "Corte", ASSINANTE_1),   // coberto: 35
                appt(rafael, "Corte", AVULSO),        // avulso: 35 × 50% = 17,50
                appt(bruno, "Combo", ASSINANTE_2),    // coberto: 60
                appt(bruno, "Corte", ASSINANTE_1)));  // coberto: 35
    }

    private static Appointment appt(UUID prof, String svc, String phone) {
        return Appointment.builder().professionalId(prof).service(svc).customerPhone(phone)
                .appointmentDate(DIA).appointmentTime(LocalTime.of(10, 0)).paymentStatus(PaymentStatus.PENDENTE).build();
    }

    private void rules(String mode, String split) {
        when(rulesService.forShop(any())).thenReturn(new CommissionRulesService.Rules(mode, new BigDecimal("30"), split,
                new BigDecimal("15"), false));
    }

    private ProfessionalCommission of(List<ProfessionalCommission> l, String nome) {
        return l.stream().filter(c -> c.professionalName().equals(nome)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("TABELA (padrão): o assinante comissiona como avulso — o comportamento de antes")
    void tabela_comoAntes() {
        rules("TABELA", "VALOR");
        List<ProfessionalCommission> l = service.commissionsForPeriod(INI, FIM);
        assertThat(of(l, "Rafael").comissao()).isEqualByComparingTo("35.00"); // 70 × 50%
        assertThat(of(l, "Bruno").comissao()).isEqualByComparingTo("38.00");  // 95 × 40%
        assertThat(of(l, "Rafael").comissaoClube()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("POTE por valor: 30% de R$ 200 = R$ 60, dividido pelo valor de tabela coberto (35 × 95)")
    void pote_porValor() {
        rules("POTE", "VALOR");
        List<ProfessionalCommission> l = service.commissionsForPeriod(INI, FIM);
        ProfessionalCommission r = of(l, "Rafael");
        ProfessionalCommission b = of(l, "Bruno");
        assertThat(r.comissaoServicos()).isEqualByComparingTo("17.50"); // só o avulso
        assertThat(r.comissaoClube()).isEqualByComparingTo("16.15");    // 60 × 35/130
        assertThat(b.comissaoClube()).isEqualByComparingTo("43.85");    // 60 × 95/130
        assertThat(b.comissaoServicos()).isEqualByComparingTo("0");
        assertThat(r.atendimentosClube()).isEqualTo(1);
        assertThat(b.atendimentosClube()).isEqualTo(2);
        assertThat(r.comissao()).isEqualByComparingTo("33.65");
    }

    @Test
    @DisplayName("POTE por quantidade: cada atendimento coberto vale 1 (Rafael 1, Bruno 2)")
    void pote_porQuantidade() {
        rules("POTE", "QUANTIDADE");
        List<ProfessionalCommission> l = service.commissionsForPeriod(INI, FIM);
        assertThat(of(l, "Rafael").comissaoClube()).isEqualByComparingTo("20.00");
        assertThat(of(l, "Bruno").comissaoClube()).isEqualByComparingTo("40.00");
    }

    @Test
    @DisplayName("FIXO: R$ 15 por atendimento coberto pelo plano")
    void fixo() {
        rules("FIXO", "VALOR");
        List<ProfessionalCommission> l = service.commissionsForPeriod(INI, FIM);
        assertThat(of(l, "Rafael").comissaoClube()).isEqualByComparingTo("15.00");
        assertThat(of(l, "Bruno").comissaoClube()).isEqualByComparingTo("30.00");
        assertThat(of(l, "Rafael").comissao()).isEqualByComparingTo("32.50"); // 17,50 avulso + 15
    }

    @Test
    @DisplayName("extra do assinante: o que o plano não cobre continua com o % normal")
    void extraDoAssinante() {
        rules("FIXO", "VALOR");
        // O plano cobre só R$ 40 do Combo de R$ 60: os R$ 20 de extra pagam 40% ao Bruno.
        when(planPricingService.priceFor(any(), eq(PlanBenefit.TargetType.SERVICO), any(), eq("Combo"), any(), any()))
                .thenAnswer(inv -> new PlanPricingService.PricedItem("Combo", new BigDecimal("60.00"),
                        new BigDecimal("20.00"), new BigDecimal("66.67"), true));
        ProfessionalCommission b = of(service.commissionsForPeriod(INI, FIM), "Bruno");
        assertThat(b.comissaoServicos()).isEqualByComparingTo("8.00");  // 20 × 40%
        assertThat(b.comissaoClube()).isEqualByComparingTo("30.00");    // 2 cobertos × 15
    }

    @Test
    @DisplayName("produto: não paga, % próprio ou o % do barbeiro; taxa da maquininha sai da base se ligada")
    void produtos() {
        when(rulesService.forShop(any())).thenReturn(new CommissionRulesService.Rules("TABELA", new BigDecimal("30"), "VALOR",
                new BigDecimal("15"), true));
        when(appointmentRepository.findWithProfessionalBetween(any(), any(), any())).thenReturn(List.of());
        UUID semComissao = UUID.randomUUID();
        UUID proprio = UUID.randomUUID();
        UUID doBarbeiro = UUID.randomUUID();
        when(productRepository.findByBarbershopId(any())).thenReturn(List.of(
                Product.builder().id(semComissao).name("Água").commissionMode("NAO").build(),
                Product.builder().id(proprio).name("Pomada").commissionMode("PROPRIO").commissionPercent(new BigDecimal("10")).build(),
                Product.builder().id(doBarbeiro).name("Óleo").commissionMode("BARBEIRO").build()));
        when(productSaleRepository.findByBarbershopIdAndSaleDateBetween(any(), any(), any())).thenReturn(List.of(
                sale(semComissao, "5.00", CashPaymentMethod.DINHEIRO),
                sale(proprio, "100.00", CashPaymentMethod.DINHEIRO),
                sale(doBarbeiro, "100.00", CashPaymentMethod.CREDITO)));
        when(jdbc.queryForList(contains("payment_method_fees"), any(Object.class)))
                .thenReturn(List.of(Map.of("payment_method", "CREDITO", "fee_percent", new BigDecimal("5.00"))));

        ProfessionalCommission r = of(service.commissionsForPeriod(INI, FIM), "Rafael");
        // Pomada 100 × 10% = 10; Óleo (crédito, taxa 5%) 95 × 50% = 47,50; Água 0.
        assertThat(r.comissaoProdutos()).isEqualByComparingTo("57.50");
        assertThat(r.taxasDescontadas()).isEqualByComparingTo("2.50");
    }

    private ProductSale sale(UUID productId, String total, CashPaymentMethod m) {
        return ProductSale.builder().professionalId(rafael).productId(productId).quantity(1).total(new BigDecimal(total))
                .paymentMethod(m).saleDate(DIA).build();
    }

    @Test
    @DisplayName("receita do clube proporcional aos dias: mês cheio = valor cheio; meio mês = metade")
    void prorate() {
        assertThat(CommissionService.prorate(new BigDecimal("200"), INI, FIM)).isEqualByComparingTo("200.00");
        assertThat(CommissionService.prorate(new BigDecimal("300"), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 15)))
                .isEqualByComparingTo("150.00");
        // 16/11 a 15/12: metade de novembro (15/30) + quase metade de dezembro (15/31)
        assertThat(CommissionService.prorate(new BigDecimal("310"), LocalDate.of(2026, 11, 16), LocalDate.of(2026, 12, 15)))
                .isEqualByComparingTo("305.00");
    }

    @Test
    @DisplayName("taxa: valor líquido da taxa; sem taxa, o próprio valor")
    void net() {
        assertThat(CommissionService.net(new BigDecimal("100"), new BigDecimal("4.99"))).isEqualByComparingTo("95.01");
        assertThat(CommissionService.net(new BigDecimal("100"), null)).isEqualByComparingTo("100");
    }
}
