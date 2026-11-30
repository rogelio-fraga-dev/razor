-- Comissão do clube e regras de comissão (30/11, passo 2). Ver docs/RECORRENCIA-ASAAS.md §7 e §8.
--
-- Até aqui o corte do assinante pagava comissão como se fosse avulso (tabela × %): num clube
-- ilimitado a comissão podia passar do que o assinante pagou. Agora o dono escolhe:
--   TABELA = como antes;
--   POTE   = X% do que o clube rendeu no período vira um pote, dividido pela produtividade dos
--            barbeiros nos atendimentos cobertos pelo plano (por quantidade ou pelo valor de tabela);
--   FIXO   = valor fixo por atendimento coberto pelo plano.
-- Em POTE e FIXO, o que o plano NÃO cobre (o extra do assinante) continua com o % normal.

create table commission_rules (
    barbershop_id   uuid          primary key references barbershops(id) on delete cascade,
    club_mode       varchar(10)   not null default 'TABELA' check (club_mode in ('TABELA', 'POTE', 'FIXO')),
    pot_percent     numeric(5,2)  not null default 30.00 check (pot_percent between 0 and 100),
    pot_split       varchar(12)   not null default 'VALOR' check (pot_split in ('QUANTIDADE', 'VALOR')),
    fixed_amount    numeric(10,2) not null default 15.00 check (fixed_amount >= 0),
    -- Taxa da maquininha descontada da base da comissão (as taxas por forma de pagamento já
    -- existem em payment_method_fees, V35). Desligado = comissão sobre o valor cheio, como antes.
    deduct_card_fee boolean       not null default false,
    updated_at      timestamp     not null default now()
);

-- Comissão por produto: o % do barbeiro (como antes), um % próprio do produto, ou não paga.
alter table products add column commission_mode varchar(10) not null default 'BARBEIRO';
alter table products add constraint chk_products_commission_mode check (commission_mode in ('BARBEIRO', 'PROPRIO', 'NAO'));
alter table products add column commission_percent numeric(5,2);
alter table products add constraint chk_products_commission_percent
    check (commission_percent is null or commission_percent between 0 and 100);
