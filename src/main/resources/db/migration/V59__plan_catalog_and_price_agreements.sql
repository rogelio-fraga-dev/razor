-- Planos do Razor como modelo normal (30/11): tabela de preços editável no console, preço combinado
-- por barbearia e link de oferta. Os valores iniciais são a "opção B" escolhida pelo dono.
-- Ver docs/PLANO-PRODUTO-E-COBRANCA.md §4.

-- 1) Tabela de preços (o que o site mostra e o que quem assina pelo site paga).
create table plan_catalog (
    code              varchar(20)   primary key,
    name              varchar(60)   not null,
    description       varchar(300),
    monthly_price     numeric(10,2) not null check (monthly_price >= 0),
    -- Valor total do plano anual (pago de uma vez ou parcelado); nulo = sem opção anual.
    yearly_price      numeric(10,2) check (yearly_price is null or yearly_price >= 0),
    -- Conversas da IA inclusas por mês; nulo = plano sem o bot.
    ai_conversations  integer       check (ai_conversations is null or ai_conversations >= 0),
    -- Aparece no site / cadastro. Planos internos (PILOTO, CORTESIA) não aparecem.
    public_listed     boolean       not null default true,
    sort_order        integer       not null default 0,
    updated_at        timestamp     not null default now(),
    updated_by        uuid
);

insert into plan_catalog (code, name, description, monthly_price, yearly_price, ai_conversations, public_listed, sort_order) values
  ('GESTAO',    'Gestão',
   'Agenda, comandas, caixa, comissões, clientes, clube com cobrança recorrente, site e app do barbeiro. Barbeiros ilimitados.',
   119.90, 1199.00, null, true, 1),
  ('GESTAO_IA', 'Gestão + IA',
   'Tudo do Gestão + a IA no WhatsApp: atende, agenda, escolhe o barbeiro, cobra o sinal, confirma e chama de volta.',
   229.90, 2299.00, 2000, true, 2),
  ('PILOTO',    'Piloto',
   'Teste do piloto: sem cartão fidelidade, clube e pacotes.',
   0.00, null, 2000, false, 90),
  ('CORTESIA',  'Cortesia',
   'Conta liberada sem cobrança (parceiro, demonstração).',
   0.00, null, 2000, false, 91);

-- 2) Regras gerais de preço (uma linha só).
create table pricing_settings (
    id                     smallint      primary key default 1 check (id = 1),
    ai_pack_size           integer       not null default 1000 check (ai_pack_size > 0),
    ai_pack_price          numeric(10,2) not null default 39.90 check (ai_pack_price >= 0),
    -- Desconto da 2ª unidade em diante (plano Rede), em %.
    network_discount_pct   numeric(5,2)  not null default 20.00 check (network_discount_pct between 0 and 100),
    trial_days             integer       not null default 14 check (trial_days between 0 and 90),
    -- Implantação/migração assistida: grátis no anual, este valor no mensal.
    setup_fee_monthly      numeric(10,2) not null default 197.00 check (setup_fee_monthly >= 0),
    updated_at             timestamp     not null default now(),
    updated_by             uuid
);
insert into pricing_settings (id) values (1);

-- 3) Plano e ciclo de cobrança de cada barbearia.
alter table barbershops drop constraint if exists chk_barbershops_signup_plan;
alter table barbershops add constraint chk_barbershops_signup_plan
    check (signup_plan is null or signup_plan in ('SOLO', 'EQUIPE', 'PRO', 'PILOTO', 'GESTAO', 'GESTAO_IA', 'CORTESIA'));
alter table barbershops add column billing_cycle varchar(10) not null default 'MONTHLY';
alter table barbershops add constraint chk_barbershops_billing_cycle check (billing_cycle in ('MONTHLY', 'YEARLY'));

-- 4) Preço combinado com uma barbearia (acordo feito fora do site). No máximo um vigente por vez:
--    criar um novo encerra o anterior (revoked_at).
create table shop_price_agreements (
    id                uuid          primary key,
    barbershop_id     uuid          not null references barbershops(id) on delete cascade,
    plan_code         varchar(20)   not null references plan_catalog(code),
    billing_cycle     varchar(10)   not null default 'MONTHLY' check (billing_cycle in ('MONTHLY', 'YEARLY')),
    -- FIXED = valor fixo por ciclo; DISCOUNT_PCT = % sobre a tabela; DISCOUNT_AMOUNT = R$ a menos.
    kind              varchar(20)   not null check (kind in ('FIXED', 'DISCOUNT_PCT', 'DISCOUNT_AMOUNT')),
    value             numeric(10,2) not null check (value >= 0),
    starts_on         date          not null,
    -- Nulo = para sempre (preço de fundador travado).
    ends_on           date,
    ai_conversations  integer       check (ai_conversations is null or ai_conversations >= 0),
    -- "Tudo incluso": as taxas do gateway do clube são abatidas da mensalidade do Razor.
    fees_included     boolean       not null default false,
    reason            varchar(500)  not null,
    created_by        uuid,
    created_at        timestamp     not null default now(),
    revoked_at        timestamp,
    revoked_by        uuid,
    check (kind <> 'DISCOUNT_PCT' or value <= 100),
    check (ends_on is null or ends_on >= starts_on)
);
create index idx_price_agreements_shop on shop_price_agreements (barbershop_id, created_at desc);
create unique index uq_price_agreements_one_open on shop_price_agreements (barbershop_id) where revoked_at is null;

-- 5) Link de oferta: cadastro que já entra com o preço combinado. Só o hash do token fica no banco.
create table price_offer_links (
    id                uuid          primary key,
    token_hash        varchar(64)   not null unique,
    plan_code         varchar(20)   not null references plan_catalog(code),
    billing_cycle     varchar(10)   not null default 'MONTHLY' check (billing_cycle in ('MONTHLY', 'YEARLY')),
    kind              varchar(20)   not null check (kind in ('FIXED', 'DISCOUNT_PCT', 'DISCOUNT_AMOUNT')),
    value             numeric(10,2) not null check (value >= 0),
    -- Quanto tempo o preço vale depois do cadastro; nulo = para sempre.
    duration_months   integer       check (duration_months is null or duration_months between 1 and 120),
    ai_conversations  integer       check (ai_conversations is null or ai_conversations >= 0),
    fees_included     boolean       not null default false,
    -- Para quem é (só para o dono do Razor se lembrar; não aparece para a barbearia).
    label             varchar(120)  not null,
    reason            varchar(500)  not null,
    expires_at        timestamp     not null,
    used_at           timestamp,
    used_by_shop      uuid          references barbershops(id) on delete set null,
    revoked_at        timestamp,
    created_by        uuid,
    created_at        timestamp     not null default now(),
    check (kind <> 'DISCOUNT_PCT' or value <= 100)
);
create index idx_offer_links_created on price_offer_links (created_at desc);
