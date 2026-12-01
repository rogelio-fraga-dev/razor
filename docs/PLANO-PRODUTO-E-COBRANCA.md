# Plano: débitos, melhorias, planos do Razor, área do cliente e cobrança (30/11/2026, atualizado à noite)

Organizado em 30/11. O piloto está **sem data**, mas o **servidor voltou a ficar ligado** (30/11, noite, ordem do
usuário): vamos subindo as mudanças e vendo o comportamento em produção. Este documento junta o
que vem agora: débitos técnicos, melhorias, os **planos por unidade** como modelo normal do Razor, a **área do
cliente** e as duas cobranças (a **assinatura do Razor** e o **dinheiro das barbearias**), com a pesquisa de
como os concorrentes fazem.

✋ = depende do dono do Razor.

---

## 1. Débitos técnicos — situação real (conferida no código em 30/11)

| # | Débito | Situação | O que fazer |
|---|---|---|---|
| 1 | Testes de navegador (Playwright E2E) | ❌ não existe | Suite mínima: login (dono/recepção/barbeiro), agenda (criar, mover, fechar comanda), cadastro por convite, site público e agendar, console. Roda no CI contra o Docker. |
| 2 | Vite 5 → 6+ (`npm audit`) | ❌ Vite 5.4 | Atualizar Vite e plugin React, conferir build e dev. Só afeta o ambiente de desenvolvimento. |
| 3 | Painel com mais de 500 kB | ❌ | Carregar telas sob demanda (`React.lazy` por rota), separar bibliotecas pesadas (gráficos, QR). |
| 4 | Testes de integração (Testcontainers) não rodam aqui | ❌ (Docker 29) | Atualizar Testcontainers (a versão nova fala com o Docker 29) ou apontar `DOCKER_HOST`; os 6 ITs voltam a rodar. |
| 5 | Login no `localStorage` | ✅ **já resolvido** | O painel usa cookie `httpOnly` + CSRF; as chaves antigas são apagadas no boot. |
| 6 | Limite de requisições só no login | ✅ **já resolvido** | Existe `ApiRateLimiter` + `RateLimitFilter` para a API geral, além do login, cadastro, agendamento público e console. |
| 7 | Rotação de segredos sem documento | ❌ | Escrever `docs/SEGREDOS.md`: lista de cada segredo, onde mora, como trocar, o que quebra ao trocar (ex.: `RAZOR_SECRETS_KEY` não pode ser trocada sem recifrar) e o roteiro de "vazou, e agora?". |
| 8 | Commits sem assinatura | ❌ | ✋ Criar uma chave (SSH ou GPG), cadastrar no GitHub e ligar `commit.gpgsign`. |
| 9 | `AgendaService` com mais de 800 linhas | ✅ **já resolvido** (150 linhas) | O maior agora é `CustomerConversationService` (1.128 linhas): dividir quando mexermos no bot. |
| 10 | Worktrees antigos (5,2 GB) | ✅ **feito em 30/11** | 28 removidos (todos já no master). Ficaram 2 com arquivos fora do git (`parte-6-visual` e um com `marketing/`). |
| 11 | Nomes reais no histórico do git (repositório público) | ✅ **feito em 30/11** | Histórico reescrito com `git filter-repo` e enviado com push forçado (ver `docs/CONTEXTO.md`). |
| 12 | `[ENTRE COLCHETES]` nas páginas legais | ✅ quase | Só falta `[CNPJ]` (termos, privacidade, cancelamento) — preencher quando houver CNPJ. |

---

## 2. Melhorias possíveis agora (sem depender de ninguém)

**Robustez**
- Alertas de erro do servidor no console já existem; falta **aviso por e-mail/WhatsApp para o dono do Razor**
  quando o backup diário falhar ou o servidor cair.
- Teste de restauração do backup automático uma vez por mês (hoje foi testado uma vez).
- `CustomerConversationService` (1.128 linhas) e `OpenAIService` (761): dividir em partes menores.

**Dia a dia da barbearia**
- Marcar mais rápido no painel: buscar cliente, sugerir horário livre, repetir o último serviço.
- Agendar pelo site em uma tela só, com os próximos horários livres sugeridos.
- Gasto de IA **por barbearia e por mês** no console (base para a cota dos planos).
- Origem do cliente: link por campanha (`?origem=`), "como nos conheceu?" no bot, painel "De onde vêm os clientes".

**Venda**
- Landing no ar mesmo com o servidor desligado (seção 7, decisão ✋).
- Página de planos nova (Gestão / Gestão + IA / Rede) — escondida até o lançamento.

---

## 3. Como os concorrentes cuidam do dinheiro (pesquisa de 30/11)

### 3.1 O dinheiro DELES (como cobram a mensalidade do sistema)

| Sistema | Como cobra | Preço publicado |
|---|---|---|
| AppBarber | Por faixa de profissionais; mensal, semestral (−15%) e anual (−30%); 30 dias grátis | R$ 79,90 (1) · R$ 109,90 (2–5) · R$ 164,50 (6–15) · R$ 219,90 (15+) |
| Trinks | Por número de profissionais, mensal ou anual; 5 dias grátis | ~R$ 110/mês (1–2), R$ 76 no anual; 3+ sob consulta |
| Avec | Por faixa de profissionais, mensal ou anual | R$ 99,90 (até 2) · R$ 163,90 (até 5) mensal |
| Belasis | Plano fixo (Lite / Pro), −20% no anual | R$ 99 · R$ 189 |
| BestBarbers | Base + módulos à parte (clube, nota fiscal, totem, IA no WhatsApp) | a partir de R$ 299/mês |
| CashBarber | Mensalidade recorrente; **não pagou = acesso suspenso ou cancelado** | (não publicado) |
| Booksy / Fresha (fora do Brasil) | Por profissional (US$ 20–30 o primeiro, ~US$ 15–20 cada adicional) + comissão sobre cliente novo do marketplace (20–30%) | — |

O que se repete: **teste grátis**, **desconto no anual**, preço que cresce com o tamanho (profissionais), e
**suspensão do acesso** quando não paga. Ninguém cobra por unidade com barbeiros ilimitados — isso é um
diferencial do Razor para barbearias com equipe grande.

### 3.2 O dinheiro DOS OUTROS (o que a barbearia recebe dos clientes)

Três modelos no mercado:

1. **Gateway próprio / parceiro financeiro (CashBarber, Avec):** o sistema tem um parceiro (DOM Pagamentos,
   Celcoin; a Avec tem a Avec Pay e a "Avec Conta"). A barbearia abre conta nesse parceiro (KYC feito por ele),
   o sistema cobra taxa por transação (**CashBarber: 3,99% + R$ 1,99 no cartão; 1,99% + R$ 1,99 no Pix**) e,
   pelos termos, pode **reter e compensar** recebíveis da barbearia para cobrir taxas, estornos e chargebacks.
   É o que "prende": a barbearia não configura nada e o sistema sabe quem pagou. O sistema ganha na taxa.
2. **Integração com gateway de mercado (BestBarbers → Asaas):** cobra o assinante no cartão (e Pix/boleto),
   importa a planilha com o vencimento de cada assinante e o assinante **cadastra o cartão no primeiro acesso
   ao app** — exatamente o fluxo que decidimos.
3. **Split na maquininha (Trinks com Stone/"Belezinha", Avec Pay):** a maquininha divide o valor entre a
   barbearia e o barbeiro na hora da venda (o barbeiro precisa de conta no parceiro). A taxa da operadora é
   repassada ao profissional por regra (proporcional à comissão, tudo dele, metade ou personalizada).

**Clube recorrente na Trinks:** cobrança mensal no cartão (planos mensal, trimestral, anual); para trocar o
cartão, encerra no fim do ciclo e cria outra assinatura; acompanha a taxa de atrasados/suspensos.

### 3.3 O que isso significa para o Razor

- **Agora (sem CNPJ do Razor):** modelo 2 — cada barbearia com **conta Asaas própria**, ligada por chave de API
  (decidido em 26/11, `docs/RECORRENCIA-ASAAS.md`). O dinheiro nunca passa pelo Razor.
- **Depois (com CNPJ e histórico no Asaas):** caminhar para o modelo 1 com **subcontas Asaas criadas pelo
  Razor** + split (o Razor pode ficar com uma pequena taxa por transação, como a CashBarber). Atenção: o modelo
  de subcontas exige que o Asaas apareça como instituição de pagamento (Resolução Conjunta nº 16), as contas
  novas passam por avaliação, e **o split vem bloqueado por padrão** até o Asaas liberar.
- **Taxa da maquininha na comissão:** o Razor já tem no plano (opcional, por forma de pagamento). Vale copiar
  as 4 regras de repasse que o mercado usa: proporcional à comissão, tudo do barbeiro, metade, personalizado.
- **Não reter dinheiro da barbearia** (diferente da CashBarber): é um argumento de venda e evita virar
  intermediador de pagamento sem autorização.

---

## 4. Planos do Razor (modelo normal) e "quem é pagante"

**Planos** (proposta de 26/11, preços a validar ✋):

| Plano | O que libera | Preço sugerido |
|---|---|---|
| **Gestão** | agenda, comanda, caixa, comissões, clientes, clube e cobrança recorrente, site, caderninho do barbeiro | R$ 99–119 por unidade/mês |
| **Gestão + IA** | tudo + bot no WhatsApp, com cota de conversas/mês e pacote extra | R$ 219–249 por unidade/mês |
| **Rede** (2+ unidades) | o plano escolhido em cada unidade + painel da rede, login único, clube que vale em todas | −20% da 2ª unidade em diante |

Barbeiros ilimitados em todos. Anual com desconto (o mercado usa 15–30%).

### 4.1 Opções de preço (preço normal do Razor, não é preço de piloto) — ✅ **escolhida a B em 30/11**

Referência do mercado (30/11): sistemas só de gestão ficam entre **R$ 80 e R$ 190/mês** (AppBarber, Trinks, Avec,
Belasis), quase sempre cobrando mais conforme o número de profissionais; com IA no WhatsApp, o BestBarbers parte
de **R$ 299/mês** e ainda cobra a IA à parte. Custo do Razor por unidade: IA ≈ US$ 4/mês numa barbearia normal;
o resto é servidor e suporte.

| | A — entrada agressiva | **B — equilibrada (recomendada)** | C — premium |
|---|---|---|---|
| **Gestão** (por unidade/mês) | R$ 89,90 | **R$ 119,90** | R$ 149,90 |
| **Gestão + IA** (por unidade/mês) | R$ 189,90 | **R$ 229,90** | R$ 279,90 |
| Conversas da IA inclusas/mês | 1.000 | **2.000** | 3.000 |
| Pacote extra de IA | +1.000 por R$ 39,90 | **+1.000 por R$ 39,90** | +1.000 por R$ 29,90 |
| Anual | −20% | **2 meses grátis (pague 10, use 12)** | −15% |
| **Rede** (2ª unidade em diante) | −15% | **−20%** | −25% |
| Teste grátis | 14 dias | **14 dias** | 7 dias |
| Implantação / migração assistida | grátis | **grátis no anual; R$ 197 no mensal** | R$ 397 |

Por que a B: a Gestão fica no meio do mercado, mas com **barbeiros ilimitados** (uma barbearia de 6 barbeiros
paga R$ 164,50 no AppBarber e R$ 119,90 no Razor); a Gestão + IA fica abaixo do BestBarbers sem IA. O acordo do
primeiro cliente (R$ 250 tudo incluso) entra como **preço combinado** (4.2), sem mexer na tabela.

### 4.2 Preço por barbearia (tabela do site × preço combinado)

**Regra:** quem assina pelo site paga o **preço da tabela**. O dono do Razor pode dar, pelo console, um
**preço combinado** para uma barbearia específica (um acordo feito fora do site), e o sistema cobra esse valor.

**No console:**
- **Planos → Tabela:** preço mensal e anual de cada plano, cota de IA, preço do pacote extra, % da Rede, dias de
  teste. A landing e o cadastro leem daqui; mudar aqui muda o site. Reajuste da tabela **não mexe** em quem tem
  preço combinado travado.
- **Barbearias → [uma] → Preço:**
  - preço efetivo hoje e de onde vem (tabela ou combinado);
  - **combinar preço:** valor fixo por mês **ou** desconto (% ou R$) sobre a tabela; plano e ciclo;
  - **validade:** para sempre (preço de fundador travado), até uma data, ou por N meses; depois volta para a tabela
    (o dono da barbearia é avisado 15 dias antes);
  - meses grátis / cortesia (preço zero com data de fim);
  - cota de IA própria (ex.: ilimitada para um parceiro);
  - **"taxas do clube incluídas"**: o Razor abate da mensalidade as taxas do Asaas que a barbearia pagou no mês
    (o caso do primeiro cliente);
  - motivo e anotação interna; tudo registrado na Trilha (quem mudou, de quanto para quanto, quando).
- **Link de oferta:** o console gera um link de cadastro com o preço combinado já embutido (assinado, com
  validade e uso único). A barbearia se cadastra pelo link e já entra com o acordo, sem ajuste manual depois.

**Na cobrança:** o valor da próxima mensalidade é sempre o **preço efetivo** (combinado válido, senão tabela).
Ao mudar o preço, o Razor atualiza a assinatura no Asaas a partir da **próxima** cobrança (nunca a do mês
corrente) e avisa o dono da barbearia.

**Na tela "Meu plano" da barbearia:** aparece só o valor dela e até quando vale ("Preço de fundador: R$ 99,90
para sempre"); a tabela não é mostrada a quem tem acordo.

**No banco** (ideia): `plan_catalog` (tabela de preços, versionada), `shop_price_agreement` (barbearia, plano,
ciclo, tipo valor/desconto, valor, início, fim, cota de IA, taxas incluídas, motivo, criado por) e
`price_offer_links` (link assinado, validade, usado em). O preço efetivo é calculado num lugar só.

**O que o sistema precisa saber de cada barbearia** (substitui o `signup_plan` solto de hoje):
- `plano` (GESTAO / GESTAO_IA / PILOTO / CORTESIA) e `ciclo` (mensal / anual);
- `situacao_da_assinatura`: **TESTE → ATIVA → ATRASADA → SÓ LEITURA → SUSPENSA → CANCELADA**;
- data do teste, próxima cobrança, último pagamento, id do cliente/assinatura no Asaas do Razor;
- cota de IA do mês e quanto já usou.

**Régua quando não paga** (o mercado suspende; o Razor faz em degraus para não parar a barbearia de repente):
- D−3: aviso no painel e no WhatsApp do dono ("sua mensalidade vence dia X").
- D0 não pagou: faixa amarela + link de pagamento.
- D+5: **ATRASADA** — faixa vermelha, bot e agenda seguem funcionando.
- D+10: **SÓ LEITURA** — vê tudo e exporta os dados, mas não cria agendamento novo; o bot responde e encaminha
  para a barbearia ("estamos sem agenda online no momento").
- D+30: **SUSPENSA**. Os dados ficam guardados 90 dias (LGPD: depois apaga ou devolve, como diz o termo).
- Pagou → volta para ATIVA na hora (webhook).

**Onde isso aparece:** Configurações → "Meu plano" (plano, próxima cobrança, trocar de plano, cartão, notas,
cancelar), faixa no topo do painel, e no console: lista de barbearias com situação, MRR, atrasadas, cancelamentos.

**Liberar por plano** (`PlanFeatures` já existe e só conhece o PILOTO): trocar a lista fixa por uma tabela
plano → funções (IA, clube, pacotes, fidelidade, rede, cota).

---

## 5. Área do cliente (o cliente da barbearia)

Conta **por barbearia**, entrar com celular → **código de 6 dígitos no WhatsApp** → criar senha (detalhado em
`docs/PLANO-V1.md`, seção 1.1).

O que o cliente vê e faz:
- **Perfil:** nome, celular, aniversário, preferências (barbeiro de costume, observações), foto opcional;
  apagar a conta (LGPD).
- **Agendamentos:** próximos (remarcar, cancelar dentro da regra da barbearia), histórico com valor e barbeiro.
- **Clube:** plano atual, benefícios usados no mês, próxima cobrança, **trocar o cartão**, mudar de plano,
  **cancelar o plano** (benefício vale até o fim do mês pago; motivo opcional) e reativar.
- **Pacotes:** saldo de cortes.
- **Pagamentos:** mensalidades pagas/pendentes, link para pagar a atrasada.
- Segurança: código vale 5 min, limite de tentativas e envios, sessão separada do painel, log.

---

## 6. Cobrança: como vamos construir e TESTAR sem dinheiro de verdade

São duas cobranças diferentes, no mesmo gateway (Asaas), em contas diferentes:

| | Assinatura do Razor | Clube das barbearias |
|---|---|---|
| Quem paga | a barbearia | o cliente da barbearia |
| Conta que recebe | conta Asaas **do Razor** (CPF agora; CNPJ depois para nota e PIX Automático) | conta Asaas **da barbearia** (CNPJ dela) |
| Como o Razor fala com o Asaas | uma chave, a do Razor | uma chave por barbearia, guardada cifrada |

**Ambiente de teste (sandbox do Asaas):**
1. ✋ Criar **contas de sandbox** em `sandbox.asaas.com` (grátis, sem documentos): uma "Razor" e duas
   "barbearias de teste". Cada uma gera a sua chave de API de teste.
2. O backend ganha `ASAAS_ENV=sandbox|production`: em sandbox usa `api-sandbox.asaas.com` e recusa chaves de produção
   (e vice-versa). As chaves ficam só no `.env` local, fora do git.
3. **Webhook no local:** o Asaas precisa alcançar o backend. Usar um túnel temporário só para testes (o
   Cloudflare Tunnel que já existe, com um hostname de teste) e um token no cabeçalho do webhook.
4. **Cartões de teste** do sandbox (aprovado, recusado) e, no painel do sandbox, o botão de "confirmar
   pagamento" para Pix/boleto. Assim se testa: assinatura nova, cobrança recusada → régua de atraso, baixa
   manual, troca de cartão, cancelamento.
5. **Tempo:** a régua (D+5, D+10…) roda por um agendador; nos testes, um "relógio" injetável deixa simular
   "daqui a 10 dias" sem esperar.
6. **Testes automáticos** sem internet: um servidor falso do Asaas (WireMock) para o CI; o sandbox de verdade
   só nos testes manuais.
7. Fim: o teste de **R$ 5 real** em produção, com estorno, antes do primeiro cliente.

**Ordem sugerida de construção:**
1. Base do Asaas (cliente HTTP, sandbox/produção, webhook com token, eventos registrados e idempotentes).
2. **Assinatura do Razor** (planos, situação, régua, "Meu plano", console) — é mais simples (uma conta só) e
   já valida toda a base.
3. Ligação da conta da barbearia (chave cifrada, conferência, webhook automático).
4. Clube recorrente + Central do clube + baixa manual.
5. Área do cliente (login por código, agendamentos, clube, trocar cartão, cancelar).
6. Importação da planilha + "falta reativar" + pop-up único.
7. Comissão do clube (pote) e taxa da maquininha na comissão.

---

## 7. Gateway: por que o Asaas (comparativo de 30/11)

| Gateway | Vantagens | Desvantagens |
|---|---|---|
| **Asaas** ✅ escolhido | Feito para cobrança recorrente de pequena empresa; assinatura no cartão, **PIX Automático** e boleto; **baixa manual nativa** ("recebido em dinheiro"); sem mensalidade, tarifas publicadas (cartão ~2,99% + R$ 0,49; Pix ~R$ 0,99–1,99); **sandbox grátis e aberto**; subcontas + split para o futuro; instituição de pagamento autorizada pelo Banco Central; um concorrente (BestBarbers) e muitas barbearias já usam | Relatos de **conta bloqueada e saldo retido** em "reanálise" (KYC) e suporte lento (Reclame Aqui); split **bloqueado por padrão** em conta nova; subconta nova em avaliação (sem assinatura, teto R$ 2.000); sem "Conectar com Asaas" (a chave de API é colada) |
| Mercado Pago | Marca conhecida; muita barbearia já tem a maquininha Point; "Conectar" por OAuth; novas tentativas automáticas no cartão; split com `marketplace_fee` | **Sem baixa manual** nativa; assinatura pela API pensada para cartão; **PIX Automático pela API pouco documentado** (e exige CNPJ com 6+ meses); taxas maiores sem negociação; também tem relatos de bloqueio |
| Pagar.me (Stone) | Split avançado e robusto; grupo Stone (maquininhas) | Credenciamento comercial, voltado a empresa maior; taxas negociadas caso a caso; Pix só em contas configuradas; mais burocrático para começar |
| Iugu | Referência em SaaS/recorrência; subcontas e split nativos; PIX Automático | Preço sob consulta / mensalidade (~R$ 149); foco em empresas maiores |
| Vindi | Especialista em recorrência (novas tentativas inteligentes) | Mensalidade ~R$ 299; split só no plano Pro (faturamento alto) |
| Efí (ex-Gerencianet) | API de Pix forte; sem mensalidade | Pix ~R$ 3,50 por recebimento; menos usado para assinatura no cartão em sistemas de nicho |
| Stripe | Melhor API do mercado; Connect para plataformas | No Brasil: Pix limitado, sem baixa manual, taxas de cartão maiores; pensado para fora do país |

**Conclusão:** o Asaas continua sendo a melhor escolha **para agora**: é o único que junta assinatura no cartão +
PIX Automático + baixa manual + sandbox aberto + sem mensalidade, e cabe em CPF/CNPJ pequeno. Pagar.me, Iugu e
Vindi fazem sentido quando o Razor tiver volume.

**Segurança: o que fazer para reduzir o risco (vale para qualquer gateway):**
1. **O dinheiro nunca passa pelo Razor:** cada barbearia na própria conta, no próprio CNPJ. Um bloqueio afeta uma
   barbearia, não todas, e o Razor não vira intermediador de pagamento.
2. **Transferência automática diária** da conta Asaas para o banco da barbearia: pouco saldo parado = pouco a
   reter se houver reanálise.
3. Cadastro certinho (CNPJ regular na Receita, documentos, endereço): a maior causa de reanálise é cadastro
   irregular. Chargeback baixo: termos do clube claros e cancelamento fácil.
4. Chave de API **sem permissão de transferência/saque**, guardada cifrada.
5. **O Razor fala com o gateway por uma interface própria** (`PaymentGateway`): se o Asaas der problema, dá para
   ligar o Mercado Pago numa barbearia sem reescrever o sistema. A baixa manual e as mensalidades ficam no Razor
   (fonte da verdade), não no gateway.

## 8. Produção ligada e controle por barbearia

**30/11 (noite):** o servidor foi religado e depois **desligado de novo** a pedido do usuário. Quando ele mandar
ligar, a ideia é deixar ligado e ir subindo as mudanças (push no master → deploy automático com rollback).

**Gasto medido (AWS, etiqueta `projeto=razor`):** 26/11 US$ 1,13 (parcial) · 27, 28 e 29/11 US$ 2,09 por dia ·
30/11 US$ 0,82 (até desligar), **≈ US$ 8,20 no total**. Crédito restante na conta: **US$ 165,65** (vence 05/2027,
vale também para o curso).
- Ligado o mês todo na máquina atual (c7i-flex.large, 4 GB): **~US$ 63/mês**. O crédito acaba por volta de
  **fevereiro de 2027**; depois disso é cobrança no cartão.
- ✋ **Proposta:** trocar para **t3.small** (2 GB + swap; o sistema usou ~1 GB com tudo ligado): **~US$ 17/mês**, e o
  crédito chega até maio. A troca leva ~5 min com a máquina parada. Subir de novo quando entrarem várias barbearias.
- Ajustar o orçamento (`razor-piloto`, avisos em US$ 5/10) para o novo valor mensal, senão o aviso dispara todo mês.

**Desligar uma barbearia só (já existe):** no console, aba Barbearias → **Suspender** bloqueia o login do painel e o
bot daquela barbearia; **Reativar** volta. Dá para ter 10 e suspender 4 deixando 6 funcionando. O que falta:
- **Ações em massa**: marcar várias e suspender, reativar ou estender o teste de uma vez.
- **Níveis de desligamento**, para não ser tudo ou nada:
  - *Bot pausado*: o painel funciona, o WhatsApp não responde sozinho;
  - *Só leitura*: vê e exporta, não cria agendamento (o mesmo degrau da régua de cobrança);
  - *Suspensa*: sem login e sem bot (o de hoje);
  - *Desconectar o WhatsApp*: derruba a sessão da Evolution daquela barbearia (libera memória do servidor).
- Motivo e data em cada mudança (já vai para a Trilha) e aviso automático ao dono da barbearia.
- A régua de cobrança (§4) usa exatamente esses níveis: atrasou → só leitura → suspensa.

## 9. Design: console e painel das barbearias

**Já feito (26/11):** o **menu do botão direito na agenda** está no ar. Clicar com o botão direito num horário
abre fechar comanda, abrir comanda, compareceu/faltou, sinal, WhatsApp e cancelar
(`web/src/components/agenda/AgendaContextMenu.tsx`).

**Como vamos fazer:**
1. **Auditoria visual:** fotografar todas as telas (console e painel; computador e celular; tema claro e escuro)
   com o Playwright, listar o que está feio ou confuso, e mostrar antes de mexer.
2. **Console (prioridade, é onde ficam os preços):**
   - Visão geral com os números do negócio: barbearias por situação (teste, ativa, atrasada, suspensa), receita
     do mês (MRR), custo de IA, alertas.
   - Barbearias em tabela com filtros, busca e **ações em massa**; página de cada barbearia com abas: Resumo,
     **Preço**, Uso, WhatsApp, Anotações, Trilha.
   - Nova aba **Planos** (tabela de preços, opção B).
3. **Painel da barbearia: atalhos rápidos:**
   - Cartão rápido ao passar o mouse (ou segurar, no celular) no horário: cliente, telefone, último corte,
     assinante 💎, valor, observação, faltas anteriores.
   - Botão direito também na lista de clientes e nas comandas.
   - Atalhos de teclado na agenda (N = novo horário, setas = trocar dia, H = hoje).
   - Revisar a agenda no celular (toque longo = menu do botão direito).
   - Os itens antigos do ROADMAP que ainda fazem sentido (perfil completo do barbeiro, limite de agendamentos
     por cliente) entram na auditoria.

## 10. Ordem de trabalho (reorganizada em 30/11, noite)

Conta de teste do Asaas: ✅ criada pelo usuário em 30/11 (chave `chave-teste-razor` no `.env` local, conferida:
funciona no sandbox e é recusada na produção). Comissão do clube e agendar melhor **subiram** (pedido do usuário).

| # | Bloco |
|---|---|
| 1 | ✅ **30/11** — **Tabela de preços no console** (opção B) + preço combinado por barbearia + link de oferta + planos de verdade no sistema (V59/V60). A landing ainda não mostra preços (seção escondida até o lançamento; o endpoint público `/api/public/pricing` já existe) |
| 2 | ✅ 2a (30/11): comissão (V61) · ✅ 2b (30/11): agendar melhor (próximos livres no site; livres do barbeiro, repetir último e aviso de horário marcado no painel) — **Comissão do clube** (pote por produtividade ou fixo por atendimento; coberto × extra na comanda; comissão por produto; taxa da maquininha opcional) + **agendar melhor** (site numa tela só com horários sugeridos; painel mais rápido) |
| 2c | **Aceite dos termos no cadastro** (pedido de 30/11): ao criar conta abre uma janela com os Termos de uso e a Política de privacidade; o botão "Li e aceito" só libera depois de **rolar até o fim**; grava o aceite (versão dos termos, data/hora, IP e navegador) para ter prova (LGPD); quando os termos mudarem, quem já tem conta aceita a versão nova no próximo login. O mesmo vale para os termos do clube na área do cliente (passo 7) |
| 3 | **Design**: auditoria → console (visão geral, barbearias com ações em massa e níveis de desligamento, Planos) → atalhos do painel |
| 4 | Débitos: Vite 6+ → painel em partes → Testcontainers → `docs/SEGREDOS.md` → Playwright |
| 5 | Base do Asaas (interface `PaymentGateway`) + assinatura do Razor + régua + "Meu plano" |
| 6 | Conta Asaas da barbearia + clube + Central do clube (+ tutoriais 1, 2, 3, 5, 6 de `docs/CONTEUDO-DIGITAL.md`) |
| 7 | Área do cliente |
| 8 | Importação da planilha + reativação dos assinantes antigos (+ tutorial 7) |

Conteúdo digital (vídeos de integração, material de venda, ajuda): levantamento em `docs/CONTEUDO-DIGITAL.md`.

## 11. Decisões pendentes ✋

1. ~~Landing no ar sem servidor~~: servidor religado em 30/11, a landing segue nele.
   **Nova:** trocar a máquina para t3.small (§8) e ajustar o orçamento.
2. ~~Histórico do git com nomes reais~~ — reescrito em 30/11.
3. **Assinatura de commits:** criar a chave e cadastrar no GitHub.
4. ~~Preços finais~~ — **opção B** escolhida em 30/11 (editável depois no console).
5. ~~Contas de sandbox do Asaas~~: conta Razor criada em 30/11 (as 2 de barbearia de teste ficam para o passo 6).
6. CNPJ (necessário para nota fiscal ao primeiro cliente e para o PIX Automático na conta do Razor).

## Fontes da pesquisa (30/11)
- CashBarber — termos de uso: https://sistemacashbarber.com.br/termos-de-uso
- AppBarber — planos e preços: https://appbarber-appbeleza.zendesk.com/hc/pt-br/articles/360001701331-Planos-e-Pre%C3%A7os-do-Sistema
- Trinks — clube de assinaturas: https://ajuda.trinks.com/clube-de-assinaturass · desconto da operadora: https://ajuda.trinks.com/configurar-desconto-da-operadora · barbearias: https://negocios.trinks.com/negocios/barbearias/
- Avec — planos: https://negocios.avec.app/avec-planos · split: https://negocios.avec.app/split-de-pagamentos-para-salao-e-clinica
- Belasis — preços: https://www.belasis.com.br/en/precos
- BestBarbers — clube: https://www.bestbarbers.app/clube-de-assinaturas · sistema: https://www.bestbarbers.app/sistema-para-barbearia
- Asaas — subcontas: https://docs.asaas.com/docs/creating-subaccounts · split: https://docs.asaas.com/docs/split-de-pagamentos
- Booksy × Fresha: https://pabau.com/blog/fresha-vs-booksy/ · https://twizzlo.com/articles/fresha-vs-booksy/
- Gateways (30/11, noite): comparativos https://nacao.digital/blog/como-escolher-gateway-de-pagamento/ ·
  https://mindconsulting.com.br/2026/07/gateways-pagamento-online-brasil-comparativo-2026/ ·
  https://www.abacatepay.com/blog/melhores-apis-de-pagamento-brasil · Asaas no Reclame Aqui (bloqueios/reanálise):
  https://www.reclameaqui.com.br/asaas-gestao-financeira/conta-bloqueada-e-saldo-retido-para-reanalise-sem-suporte_ChifuX7y6Pf4JXVU/ ·
  Mercado Pago assinaturas: https://www.mercadopago.com.br/developers/pt/docs/subscriptions/integration-configuration/subscription-associated-plan ·
  Mercado Pago split: https://www.mercadopago.com.br/blog/split-de-pagamento-checkout-divisao-comissoes ·
  Pagar.me Pix: https://docs.pagar.me/reference/pix-2 · Iugu split: https://dev.iugu.com/docs/split-de-pagamento ·
  Vindi: https://pluga.co/vindi/
