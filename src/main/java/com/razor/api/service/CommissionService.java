package com.razor.api.service;

import com.razor.api.model.Appointment;
import com.razor.api.model.Customer;
import com.razor.api.model.PlanBenefit;
import com.razor.api.model.Product;
import com.razor.api.model.Professional;
import com.razor.api.model.ProductSale;
import com.razor.api.model.ServiceOffering;
import com.razor.api.model.PackageUsage;
import com.razor.api.repository.AppointmentRepository;
import com.razor.api.repository.CustomerRepository;
import com.razor.api.repository.PackageUsageRepository;
import com.razor.api.repository.ProductRepository;
import com.razor.api.repository.ProductSaleRepository;
import com.razor.api.repository.ProfessionalRepository;
import com.razor.api.repository.ServiceOfferingRepository;
import com.razor.api.tenant.TenantContext;
import com.razor.api.util.AppointmentDates;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Comissoes por profissional (Fase 2 — paridade de gestao). Para cada agendamento atribuido a um
 * barbeiro, a comissao = valor do servico (do catalogo, via {@link PricingService}) x percentual
 * de comissao do barbeiro (ou do servico, V27). Sempre escopado no tenant atual.
 *
 * <p><b>Regras de comissao (V61)</b>, configuradas pelo dono em {@link CommissionRulesService}:
 * <ul>
 *   <li><b>Clube</b> — o que o plano do assinante cobre pode pagar como avulso (TABELA, o padrao
 *       e o comportamento antigo), entrar num <b>pote</b> (X% do que o clube rendeu no periodo,
 *       dividido pela produtividade) ou pagar um <b>valor fixo</b> por atendimento. O extra do
 *       assinante (o que o plano nao cobre) continua com o % normal.</li>
 *   <li><b>Produto</b> — cada produto paga o % de produto do barbeiro, um % proprio ou nada.</li>
 *   <li><b>Taxa da maquininha</b> — opcional: a base da comissao e o valor liquido da taxa da
 *       forma de pagamento (V35), proporcional quando a comanda foi paga em partes.</li>
 * </ul>
 *
 * <p>As dependencias das regras sao opcionais: sem elas (testes antigos), o calculo e o de antes.
 * A receita do clube para o pote, ate a Central do clube registrar as mensalidades pagas, e a
 * prevista: assinantes ativos x preco do plano, proporcional aos dias do periodo.
 */
@Slf4j
@Service
public class CommissionService {

    private static final BigDecimal CEM = new BigDecimal("100");

    private final AppointmentRepository appointmentRepository;
    private final ProfessionalRepository professionalRepository;
    private final ProductSaleRepository productSaleRepository;
    private final ServiceOfferingRepository serviceOfferingRepository;
    private final PricingService pricingService;
    private final PackageUsageRepository packageUsageRepository;
    private final CommissionRulesService rulesService;
    private final CustomerRepository customerRepository;
    private final PlanPricingService planPricingService;
    private final ProductRepository productRepository;
    private final JdbcTemplate jdbc;

    @Autowired
    public CommissionService(AppointmentRepository appointmentRepository, ProfessionalRepository professionalRepository,
                             ProductSaleRepository productSaleRepository, ServiceOfferingRepository serviceOfferingRepository,
                             PricingService pricingService, PackageUsageRepository packageUsageRepository,
                             CommissionRulesService rulesService, CustomerRepository customerRepository,
                             PlanPricingService planPricingService, ProductRepository productRepository, JdbcTemplate jdbc) {
        this.appointmentRepository = appointmentRepository;
        this.professionalRepository = professionalRepository;
        this.productSaleRepository = productSaleRepository;
        this.serviceOfferingRepository = serviceOfferingRepository;
        this.pricingService = pricingService;
        this.packageUsageRepository = packageUsageRepository;
        this.rulesService = rulesService;
        this.customerRepository = customerRepository;
        this.planPricingService = planPricingService;
        this.productRepository = productRepository;
        this.jdbc = jdbc;
    }

    /**
     * Comissao consolidada de um profissional num periodo.
     *
     * <p>{@code faturamento} e o dos <b>servicos</b>; produtos vendidos vem separados em
     * {@code produtos}/{@code faturamentoProdutos}. A {@code comissao} e a soma das partes:
     * servicos ({@code comissaoServicos}, avulsos e extras de assinante), clube
     * ({@code comissaoClube}, pote ou fixo) e produtos ({@code comissaoProdutos}).
     * {@code taxasDescontadas} e quanto a taxa da maquininha tirou da base (so com a regra ligada).
     */
    public record ProfessionalCommission(
            UUID professionalId,
            String professionalName,
            BigDecimal commissionPercent,
            int atendimentos,
            BigDecimal faturamento,
            BigDecimal productCommissionPercent,
            int produtos,
            BigDecimal faturamentoProdutos,
            BigDecimal comissao,
            int atendimentosClube,
            BigDecimal comissaoServicos,
            BigDecimal comissaoClube,
            BigDecimal comissaoProdutos,
            BigDecimal taxasDescontadas) {

        /** Forma antiga (sem as partes): tudo como servico/produto, sem clube nem taxa. */
        public ProfessionalCommission(UUID professionalId, String professionalName, BigDecimal commissionPercent,
                                      int atendimentos, BigDecimal faturamento, BigDecimal productCommissionPercent,
                                      int produtos, BigDecimal faturamentoProdutos, BigDecimal comissao) {
            this(professionalId, professionalName, commissionPercent, atendimentos, faturamento,
                    productCommissionPercent, produtos, faturamentoProdutos, comissao, 0, comissao,
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }
    }

    public List<ProfessionalCommission> commissionsForDay(LocalDate date) {
        return commissionsForPeriod(date, date);
    }

    /**
     * Comissoes por profissional no intervalo [start, end] (inclusive). Considera apenas
     * agendamentos com barbeiro atribuido; agendamentos sem profissional sao ignorados.
     */
    public List<ProfessionalCommission> commissionsForPeriod(LocalDate start, LocalDate end) {
        UUID shop = TenantContext.getCurrent();
        CommissionRulesService.Rules rules = rulesService != null ? rulesService.forShop(shop)
                : CommissionRulesService.Rules.defaults();
        Map<UUID, Professional> profs = professionalRepository.findByBarbershopId(shop).stream()
                .collect(Collectors.toMap(Professional::getId, p -> p, (a, b) -> a));
        PricingService.Quoter precos = pricingService.quoter();

        List<ServiceOffering> catalogo = serviceOfferingRepository.findByBarbershopId(shop);
        if (catalogo == null) catalogo = List.of();
        // Percentual proprio de cada servico (V27), por nome — o agendamento guarda o nome.
        Map<String, BigDecimal> pctPorServico = catalogo.stream()
                .filter(s -> s.getCommissionPercent() != null)
                .collect(Collectors.toMap(
                        s -> s.getName().trim().toLowerCase(Locale.ROOT),
                        ServiceOffering::getCommissionPercent,
                        (a, b) -> a));
        Map<String, ServiceOffering> servicoPorNome = catalogo.stream()
                .collect(Collectors.toMap(s -> s.getName().trim().toLowerCase(Locale.ROOT), s -> s, (a, b) -> a));

        // Periodo filtrado no banco (indice barbershop_id, professional_id, appointment_date).
        List<Appointment> doPeriodo = appointmentRepository.findWithProfessionalBetween(shop, start, end);
        if (doPeriodo == null) doPeriodo = List.of();
        Map<Long, List<PackageUsage>> usosDePacote = packageUsagesByAppointment(shop, doPeriodo);

        boolean clubeSeparado = !CommissionRulesService.TABELA.equals(rules.clubMode()) && planPricingService != null;
        Map<String, Customer> assinantes = clubeSeparado ? subscribersByPhone(shop) : Map.of();
        Map<String, BigDecimal> taxaPorForma = rules.deductCardFee() ? feesByMethod(shop) : Map.of();
        Map<Long, BigDecimal> taxaPorAgendamento = rules.deductCardFee() ? feeByAppointment(shop, doPeriodo, taxaPorForma) : Map.of();

        Map<UUID, Acumulador> porProf = new LinkedHashMap<>();
        for (Appointment ag : doPeriodo) {
            // Falta nao gera faturamento nem comissao (mesma regra do resumo financeiro).
            if (!ReportService.countsAsRevenue(ag)) continue;
            UUID pid = ag.getProfessionalId();

            BigDecimal tabela = precos.price(ag.getService());
            // Pacote pre-pago (V34): o que foi pago pelo pacote entra pelo valor unitario do
            // pacote (preco / usos), nao pelo preco de tabela — foi isso que entrou por ele.
            BigDecimal valor = applyPackageValue(tabela, ag.getId() == null ? null : usosDePacote.get(ag.getId()));
            Acumulador acc = porProf.computeIfAbsent(pid, k -> new Acumulador());
            acc.atendimentos++;
            acc.faturamento = acc.faturamento.add(valor);

            // A comissao do servico e apurada aqui, atendimento a atendimento, porque cada
            // servico pode ter percentual proprio (V27). Sem percentual proprio, vale o do
            // barbeiro — o comportamento anterior.
            Professional prof = profs.get(pid);
            BigDecimal servicePct = pctPorServico.get(nomeServico(ag));
            BigDecimal pct = servicePct != null ? servicePct : percentOf(prof);
            BigDecimal taxa = ag.getId() == null ? null : taxaPorAgendamento.get(ag.getId());

            // Clube (V61): a parte coberta pelo plano sai do % e vai para o pote ou para o fixo.
            BigDecimal coberto = clubeSeparado ? coveredAmount(ag, valor, assinantes, servicoPorNome) : BigDecimal.ZERO;
            if (coberto.signum() > 0) {
                acc.atendimentosClube++;
                acc.pesoClube = acc.pesoClube.add(CommissionRulesService.QUANTIDADE.equals(rules.potSplit()) ? BigDecimal.ONE : coberto);
                if (CommissionRulesService.FIXO.equals(rules.clubMode())) {
                    acc.comissaoClube = acc.comissaoClube.add(rules.fixedAmount());
                }
            }
            BigDecimal base = valor.subtract(coberto).max(BigDecimal.ZERO);
            // A taxa descontada e a diferenca entre a comissao cheia e a liquida — assim as duas
            // colunas batem ao centavo (calcular a taxa a parte acumulava arredondamento).
            BigDecimal cheia = base.multiply(pct).divide(CEM, 2, RoundingMode.HALF_UP);
            BigDecimal liquida = net(base, taxa).multiply(pct).divide(CEM, 2, RoundingMode.HALF_UP);
            acc.taxas = acc.taxas.add(cheia.subtract(liquida));
            acc.comissaoServicos = acc.comissaoServicos.add(liquida);
        }

        // Pote do clube: X% do que o clube rendeu no periodo, dividido pelo peso de cada barbeiro.
        if (clubeSeparado && CommissionRulesService.POTE.equals(rules.clubMode())) {
            BigDecimal pesoTotal = porProf.values().stream().map(a -> a.pesoClube).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal pote = clubRevenue(shop, start, end).multiply(rules.potPercent()).divide(CEM, 2, RoundingMode.HALF_UP);
            if (pesoTotal.signum() > 0 && pote.signum() > 0) {
                for (Acumulador a : porProf.values()) {
                    if (a.pesoClube.signum() == 0) continue;
                    a.comissaoClube = a.comissaoClube.add(pote.multiply(a.pesoClube).divide(pesoTotal, 2, RoundingMode.HALF_UP));
                }
            }
        }

        // Vendas de balcao atribuidas a um barbeiro (V21). Venda sem barbeiro nao gera comissao.
        // Cada produto paga o % do barbeiro, um % proprio ou nada (V61).
        Map<UUID, Product> produtosPorId = productsById(shop);
        List<ProductSale> vendas = productSaleRepository.findByBarbershopIdAndSaleDateBetween(shop, start, end);
        for (ProductSale venda : vendas == null ? List.<ProductSale>of() : vendas) {
            UUID pid = venda.getProfessionalId();
            if (pid == null) continue;
            Acumulador acc = porProf.computeIfAbsent(pid, k -> new Acumulador());
            acc.produtos += venda.getQuantity();
            acc.faturamentoProdutos = acc.faturamentoProdutos.add(venda.getTotal());
            Professional p = profs.get(pid);
            BigDecimal pctProduto = productPercent(venda.getProductId() == null ? null : produtosPorId.get(venda.getProductId()), p);
            BigDecimal taxa = venda.getPaymentMethod() == null ? null : taxaPorForma.get(venda.getPaymentMethod().name());
            BigDecimal cheia = venda.getTotal().multiply(pctProduto).divide(CEM, 2, RoundingMode.HALF_UP);
            BigDecimal liquida = net(venda.getTotal(), taxa).multiply(pctProduto).divide(CEM, 2, RoundingMode.HALF_UP);
            acc.taxas = acc.taxas.add(cheia.subtract(liquida));
            acc.comissaoProdutos = acc.comissaoProdutos.add(liquida);
        }

        List<ProfessionalCommission> resultado = new ArrayList<>();
        for (Map.Entry<UUID, Acumulador> entry : porProf.entrySet()) {
            Professional p = profs.get(entry.getKey());
            Acumulador a = entry.getValue();
            String nome = p != null ? p.getName() : "Sem barbeiro";
            BigDecimal pct = (p != null && p.getCommissionPercent() != null) ? p.getCommissionPercent() : BigDecimal.ZERO;
            // Sem percentual proprio de produto, vale o de servico (V23).
            BigDecimal produtoPct = p != null ? p.effectiveProductCommissionPercent() : BigDecimal.ZERO;

            BigDecimal servicos = a.comissaoServicos.setScale(2, RoundingMode.HALF_UP);
            BigDecimal clube = a.comissaoClube.setScale(2, RoundingMode.HALF_UP);
            BigDecimal produtos = a.comissaoProdutos.setScale(2, RoundingMode.HALF_UP);
            resultado.add(new ProfessionalCommission(entry.getKey(), nome, pct,
                    a.atendimentos, a.faturamento.setScale(2, RoundingMode.HALF_UP), produtoPct,
                    a.produtos, a.faturamentoProdutos.setScale(2, RoundingMode.HALF_UP),
                    servicos.add(clube).add(produtos), a.atendimentosClube, servicos, clube, produtos,
                    a.taxas.setScale(2, RoundingMode.HALF_UP)));
        }
        resultado.sort(Comparator.comparing(ProfessionalCommission::professionalName, String.CASE_INSENSITIVE_ORDER));
        return resultado;
    }

    /** Relatorio textual das comissoes de hoje, para o painel do admin. */
    public String getComissoesDoDiaText() {
        LocalDate hoje = AppointmentDates.today();
        List<ProfessionalCommission> comissoes = commissionsForDay(hoje);
        String cabecalho = "💈 *Comissões de " + AppointmentDates.formatDate(hoje) + "*";

        if (comissoes.isEmpty()) {
            return cabecalho + "\n\n_Nenhum atendimento com barbeiro atribuído hoje._";
        }

        StringBuilder sb = new StringBuilder(cabecalho).append("\n━━━━━━━━━━━━━━━━━━\n");
        BigDecimal total = BigDecimal.ZERO;
        for (ProfessionalCommission c : comissoes) {
            sb.append(String.format("👤 *%s* — %d atend.%n", c.professionalName(), c.atendimentos()));
            sb.append(String.format("   Serviços: R$ %.2f (%s%%)%n",
                    c.faturamento(), formatPercent(c.commissionPercent())));
            if (c.produtos() > 0) {
                sb.append(String.format("   Produtos: R$ %.2f (%d un., %s%%)%n",
                        c.faturamentoProdutos(), c.produtos(),
                        formatPercent(c.productCommissionPercent())));
            }
            if (c.comissaoClube().signum() > 0) {
                sb.append(String.format("   Clube: R$ %.2f (%d atend.)%n", c.comissaoClube(), c.atendimentosClube()));
            }
            sb.append(String.format("   Comissão: *R$ %.2f*%n", c.comissao()));
            total = total.add(c.comissao());
        }
        sb.append("━━━━━━━━━━━━━━━━━━\n💰 *Total de comissões: R$ ")
                .append(String.format("%.2f", total)).append("*");
        return sb.toString();
    }

    // ------------------------------------------------------------------ clube (V61)

    /** Assinantes da barbearia (cliente com plano), pelo telefone — o agendamento guarda o telefone. */
    private Map<String, Customer> subscribersByPhone(UUID shop) {
        if (customerRepository == null) return Map.of();
        List<Customer> todos = customerRepository.findByBarbershopId(shop);
        if (todos == null) return Map.of();
        Map<String, Customer> out = new HashMap<>();
        for (Customer c : todos) {
            if (c.getSubscriptionPlanId() != null && c.getPhoneNumber() != null) out.put(c.getPhoneNumber(), c);
        }
        return out;
    }

    /**
     * Quanto do atendimento o plano do assinante cobriu: preco cheio menos o que ele pagaria pelo
     * plano naquele dia (mesma regra da comanda, inclusive dia da semana e cota do mes).
     */
    private BigDecimal coveredAmount(Appointment ag, BigDecimal valor, Map<String, Customer> assinantes,
                                     Map<String, ServiceOffering> servicoPorNome) {
        Customer c = ag.getCustomerPhone() == null ? null : assinantes.get(ag.getCustomerPhone());
        ServiceOffering s = servicoPorNome.get(nomeServico(ag));
        if (c == null || s == null || ag.getAppointmentDate() == null || valor.signum() <= 0) return BigDecimal.ZERO;
        try {
            PlanPricingService.PricedItem priced = planPricingService.priceFor(c, PlanBenefit.TargetType.SERVICO, s.getId(),
                    s.getName(), valor, ag.getAppointmentDate());
            if (priced == null || !priced.discounted()) return BigDecimal.ZERO;
            return valor.subtract(priced.finalPrice()).max(BigDecimal.ZERO);
        } catch (RuntimeException e) {
            log.warn("[COMISSAO] Nao consegui ver o beneficio do plano do atendimento {}: {}", ag.getId(), e.getMessage());
            return BigDecimal.ZERO;
        }
    }

    /**
     * O que o clube rendeu no periodo. Ate a Central do clube registrar as mensalidades pagas, e a
     * receita prevista: soma dos planos dos assinantes ativos, proporcional aos dias de cada mes.
     */
    BigDecimal clubRevenue(UUID shop, LocalDate start, LocalDate end) {
        if (jdbc == null) return BigDecimal.ZERO;
        BigDecimal mensal = jdbc.queryForObject("""
                select coalesce(sum(p.price), 0) from customers c
                  join subscription_plans p on p.id = c.subscription_plan_id and p.barbershop_id = c.barbershop_id
                 where c.barbershop_id = ? and p.active""", BigDecimal.class, shop);
        if (mensal == null || mensal.signum() == 0) return BigDecimal.ZERO;
        return prorate(mensal, start, end);
    }

    /** Valor mensal proporcional aos dias do periodo, mes a mes (um mes inteiro = o valor cheio). */
    static BigDecimal prorate(BigDecimal mensal, LocalDate start, LocalDate end) {
        BigDecimal total = BigDecimal.ZERO;
        YearMonth ym = YearMonth.from(start);
        while (!ym.atDay(1).isAfter(end)) {
            LocalDate ini = start.isAfter(ym.atDay(1)) ? start : ym.atDay(1);
            LocalDate fim = end.isBefore(ym.atEndOfMonth()) ? end : ym.atEndOfMonth();
            long dias = fim.toEpochDay() - ini.toEpochDay() + 1;
            if (dias > 0) {
                total = total.add(mensal.multiply(BigDecimal.valueOf(dias)).divide(BigDecimal.valueOf(ym.lengthOfMonth()), 2, RoundingMode.HALF_UP));
            }
            ym = ym.plusMonths(1);
        }
        return total;
    }

    // ------------------------------------------------------------------ taxa da maquininha (V61)

    /** Taxa (%) por forma de pagamento cadastrada pelo dono (V35). */
    private Map<String, BigDecimal> feesByMethod(UUID shop) {
        if (jdbc == null) return Map.of();
        Map<String, BigDecimal> out = new HashMap<>();
        jdbc.queryForList("select payment_method, fee_percent from payment_method_fees where barbershop_id = ?", shop)
                .forEach(r -> out.put((String) r.get("payment_method"), (BigDecimal) r.get("fee_percent")));
        return out;
    }

    /**
     * Taxa efetiva (%) de cada atendimento fechado numa comanda: a media das taxas das partes do
     * pagamento, pesada pelo valor de cada parte (dinheiro = 0%).
     */
    private Map<Long, BigDecimal> feeByAppointment(UUID shop, List<Appointment> ags, Map<String, BigDecimal> fees) {
        if (jdbc == null || fees.isEmpty()) return Map.of();
        List<Long> ids = ags.stream().map(Appointment::getId).filter(Objects::nonNull).toList();
        if (ids.isEmpty()) return Map.of();
        Map<Long, BigDecimal[]> soma = new HashMap<>(); // [valor, valor x taxa]
        String in = ids.stream().map(x -> "?").collect(Collectors.joining(","));
        List<Object> args = new ArrayList<>();
        args.add(shop);
        args.addAll(ids);
        jdbc.queryForList("""
                select c.appointment_id, m.payment_method, m.amount
                  from comandas c
                  join cash_movements m on (m.comanda_id = c.id or m.id = c.cash_movement_id)
                 where c.barbershop_id = ? and c.status = 'FECHADA' and m.type = 'VENDA'
                   and c.appointment_id in (""" + in + ")", args.toArray())
                .forEach(r -> {
                    Long ag = ((Number) r.get("appointment_id")).longValue();
                    BigDecimal valor = (BigDecimal) r.get("amount");
                    BigDecimal taxa = fees.getOrDefault((String) r.get("payment_method"), BigDecimal.ZERO);
                    BigDecimal[] acc = soma.computeIfAbsent(ag, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
                    acc[0] = acc[0].add(valor);
                    acc[1] = acc[1].add(valor.multiply(taxa));
                });
        Map<Long, BigDecimal> out = new HashMap<>();
        soma.forEach((ag, v) -> {
            if (v[0].signum() > 0) out.put(ag, v[1].divide(v[0], 4, RoundingMode.HALF_UP));
        });
        return out;
    }

    /** Valor liquido da taxa (%); sem taxa, o proprio valor. */
    static BigDecimal net(BigDecimal valor, BigDecimal taxaPercent) {
        if (taxaPercent == null || taxaPercent.signum() <= 0) return valor;
        return valor.multiply(CEM.subtract(taxaPercent)).divide(CEM, 2, RoundingMode.HALF_UP);
    }

    // ------------------------------------------------------------------ produto (V61)

    private Map<UUID, Product> productsById(UUID shop) {
        if (productRepository == null) return Map.of();
        List<Product> todos = productRepository.findByBarbershopId(shop);
        if (todos == null) return Map.of();
        return todos.stream().collect(Collectors.toMap(Product::getId, p -> p, (a, b) -> a));
    }

    /** % de comissao de um produto: proprio, nenhum, ou o de produto do barbeiro (padrao). */
    static BigDecimal productPercent(Product produto, Professional barbeiro) {
        String modo = produto == null || produto.getCommissionMode() == null ? "BARBEIRO" : produto.getCommissionMode();
        if ("NAO".equals(modo)) return BigDecimal.ZERO;
        if ("PROPRIO".equals(modo) && produto.getCommissionPercent() != null) return produto.getCommissionPercent();
        return barbeiro != null ? barbeiro.effectiveProductCommissionPercent() : BigDecimal.ZERO;
    }

    // ------------------------------------------------------------------ apoio

    /** Usos de pacote dos agendamentos do periodo, agrupados por agendamento. */
    private Map<Long, List<PackageUsage>> packageUsagesByAppointment(UUID shop, List<Appointment> agendamentos) {
        List<Long> ids = agendamentos.stream().map(Appointment::getId).filter(Objects::nonNull).toList();
        if (ids.isEmpty()) return Map.of();
        List<PackageUsage> usos = packageUsageRepository.findByBarbershopIdAndAppointmentIdIn(shop, ids);
        if (usos == null || usos.isEmpty()) return Map.of();
        return usos.stream().collect(Collectors.groupingBy(PackageUsage::getAppointmentId));
    }

    /**
     * Troca, na base do atendimento, o preco de tabela do que o pacote pagou pelo valor unitario
     * do pacote. O resto do atendimento (ex.: a barba fora do pacote) continua pelo preco cheio.
     */
    static BigDecimal applyPackageValue(BigDecimal valor, List<PackageUsage> usos) {
        if (usos == null || usos.isEmpty()) return valor;
        BigDecimal base = valor;
        for (PackageUsage u : usos) {
            BigDecimal qtd = BigDecimal.valueOf(u.getUses());
            base = base.subtract(u.getOriginalPrice().multiply(qtd)).add(u.getUnitValue().multiply(qtd));
        }
        return base.max(BigDecimal.ZERO);
    }

    private String nomeServico(com.razor.api.model.Appointment a) {
        return a.getService() == null ? "" : a.getService().trim().toLowerCase(Locale.ROOT);
    }

    private BigDecimal percentOf(Professional p) {
        return (p != null && p.getCommissionPercent() != null) ? p.getCommissionPercent() : BigDecimal.ZERO;
    }

    private String formatPercent(BigDecimal pct) {
        return pct.stripTrailingZeros().toPlainString();
    }

    private static final class Acumulador {
        private int atendimentos = 0;
        private BigDecimal faturamento = BigDecimal.ZERO;
        private BigDecimal comissaoServicos = BigDecimal.ZERO;
        private int produtos = 0;
        private BigDecimal faturamentoProdutos = BigDecimal.ZERO;
        private BigDecimal comissaoProdutos = BigDecimal.ZERO;
        private int atendimentosClube = 0;
        private BigDecimal pesoClube = BigDecimal.ZERO;
        private BigDecimal comissaoClube = BigDecimal.ZERO;
        private BigDecimal taxas = BigDecimal.ZERO;
    }
}
