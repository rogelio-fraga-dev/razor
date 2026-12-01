# Contexto de trabalho — Razor

Arquivo para retomar o trabalho de onde parou (também numa sessão nova do Claude Code).
Plano detalhado: `docs/MVP-PILOTO.md` · Visão de produto e histórico: `docs/ROADMAP.md`.

_Última atualização: 2026-11-30 (fim da noite) — passos 1, 2a e 2b prontos; próximo é o 2c. Plano em `docs/PLANO-PRODUTO-E-COBRANCA.md` §10_

---

## ONDE PARAMOS (fim da sessão de 30/11) — leia primeiro

- **Feito e no GitHub (CI verde):** passo 1 (tabela de preços no console, preço por barbearia, link de oferta — V59/V60),
  landing com clube e planos (mensal/anual) e responsiva em notebook, termos sem teste grátis para todos, passo 2a
  (regras de comissão — V61) e passo 2b (agendar melhor). Último commit: `9b1ddee`. **1061 testes passando.**
- **Próximo: 2c — aceite dos termos no cadastro** (janela com Termos e Privacidade, "Li e aceito" só depois de rolar até o
  fim, gravar versão/data/IP/navegador; quem já tem conta reaceita quando os termos mudarem). Depois: 3 design → 4 débitos
  → 5 assinatura do Razor no Asaas → 6 clube no Asaas → 7 área do cliente → 8 importação.
- **Servidor da AWS: DESLIGADO** (ordem do usuário). Não ligar sem ordem. Nunca tocar no servidor do curso.
- **Ambiente local:** postgres, backend (subido com `--no-deps`), web e site no Docker. A máquina fica sem memória fácil
  (commit ~18/19,8 GB): fechar abas/janelas antes de buildar; `tsc` com `node --max-old-space-size=1536`.
- **Asaas:** conta sandbox criada; chave só no `.env` (`ASAAS_ENV=sandbox`), nunca em arquivo versionado.
- **Decisões pendentes do usuário:** trocar para t3.small quando religar; chave para assinar commits; CNPJ, advogado dos
  termos, INPI, domínio. Áudio do Reels será regravado. 5 barbearias e grupo de suporte em aberto.
- **Regras de sempre:** repositório público — nada de nomes reais de barbearia/dono/barbeiro em arquivo ou commit; nada
  do prospect no servidor (demo dele só no localhost); fazer só o que o usuário pedir.

---

## SESSÃO DE 30/11 — onde paramos (comece por aqui)

**Plano novo:** `docs/PLANO-PRODUTO-E-COBRANCA.md` (débitos conferidos no código, melhorias, pesquisa de
concorrentes sobre dinheiro, planos por unidade, área do cliente, como testar a cobrança no sandbox do Asaas).

**Feito em 30/11:**
- Servidor do piloto desligado à tarde e **religado à noite** (backup `razor-20261130-165954.dump` antes). Conta de teste do primeiro
  prospect intacta no banco (ele não usou). Piloto **sem data** — só religar quando o usuário mandar.
- Landing e tela de cadastro: "resultado dia 02/12" → "data anunciada em breve".
- Etiqueta de custo `projeto` na AWS: já estava ativa desde 26/11.
- 28 worktrees já mesclados removidos (5,2 → 1,6 GB). Ficaram `parte-6-visual` e `agent-aef9…` (arquivos
  fora do git). Branches locais `parte-3b` e `parte-6b-pente-fino` ficaram (o classificador bloqueou apagar).
- Débitos que **já estavam resolvidos**: login em cookie httpOnly (não localStorage), limite de requisições
  na API geral, `AgendaService` com 150 linhas. Páginas legais: só falta `[CNPJ]`.

**Fim do dia 30/11:**
- **Histórico do git reescrito** (ordem do usuário): nomes reais trocados por genéricos em todos os commits e
  mensagens, scripts da demo do prospect apagados do histórico, push forçado em `master`, `parte-3b`,
  `parte-6-visual` e `parte-6b-pente-fino`. Backup do histórico antigo em
  `backups/historico-antes-reescrita-20261130.bundle` (fora do git). Os scripts locais da demo agora ficam em
  `documentos/` (fora do git). **Clones antigos do repositório não podem dar push** (histórico diferente).
  Commits antigos ainda podem ser abertos no GitHub pelo hash e pelos PRs #11–#15 (julho) até o GitHub limpar;
  para apagar de vez, pedir ao suporte do GitHub ("remove cached views / sensitive data").
- **Preços:** opções A/B/C em `docs/PLANO-PRODUTO-E-COBRANCA.md` §4.1 (recomendada B: Gestão R$ 119,90, Gestão + IA
  R$ 229,90 por unidade). **Preço por barbearia** desenhado em §4.2: tabela do site editável no console + preço
  combinado por barbearia (valor ou desconto, validade, cortesia, cota de IA, taxas incluídas) + link de oferta.

**30/11 (noite): servidor religado e, em seguida, DESLIGADO de novo por ordem do usuário** (backup razor-20261130-174547.dump). Ligar só quando ele mandar; a ideia é depois deixar ligado e ir subindo as mudanças.
Gateway confirmado: **Asaas** (comparativo e cuidados no plano §7). Controle por barbearia, gasto e proposta de
t3.small no §8; design no §9; ordem no §10 de `docs/PLANO-PRODUTO-E-COBRANCA.md`.

**ORDEM DE TRABALHO (reorganizada em 30/11, noite):** ver §10 de `docs/PLANO-PRODUTO-E-COBRANCA.md`:
1 tabela de preços (opção B) → 2 comissão do clube + agendar melhor → 3 design → 4 débitos → 5 assinatura do Razor
→ 6 clube no Asaas → 7 área do cliente → 8 importação. Conta de teste do Asaas criada (chave no `.env` local,
`ASAAS_ENV=sandbox`). Conteúdo digital (vídeos de integração etc.) em `docs/CONTEUDO-DIGITAL.md`.
**Servidor desligado.**

**Passo 1 ✅ (30/11, noite):** planos e preços no sistema.
- V59: `plan_catalog` (GESTAO 119,90 / GESTAO_IA 229,90 / PILOTO / CORTESIA), `pricing_settings`, `barbershops.billing_cycle`,
  `shop_price_agreements` (um vigente por vez), `price_offer_links` (só o hash do token). V60: trilha aceita 500 letras.
- Backend em `com.razor.api.billing` (`RazorPricingService`, `PriceMath`). **Atenção:** já existiam `service.PricingService`
  (preço de serviço) e `service.PlanPricingService` (benefício do clube) — por isso o nome `RazorPricingService`.
- Console: aba **Planos** (tabela, regras, links de oferta) e, em cada barbearia, o bloco **Preço** (plano/ciclo, combinar
  preço, voltar para a tabela, histórico). Cadastro aceita `/cadastro?oferta=TOKEN` (vale como convite).
- Plano GESTAO (sem IA): o bot não responde (`PlanFeatures.AI_BOT`, checado no `WebhookRouter`).
- Validado: 1043 testes; teste de ponta a ponta com 25 verificações (script no scratchpad, 2FA temporário ativado e
  desativado no admin local). Banco local: backup `backups/pre-v59-20261130.dump`; ficaram 2 barbearias "Teste Oferta …"
  de teste no banco local.
- **Próximo:** passo 2 (comissão do clube + agendar melhor).

**Landing (30/11, noite):** seção **Clube de assinatura** (o que existe + cobrança automática marcada "em breve") e
**Planos** de volta (Gestão / Gestão + IA / Rede, mensal/anual). O nginx da landing repassa só `GET /api/public/pricing`
ao backend (mesma origem; sobe sem o backend; sem resposta ficam os valores do HTML).

**Passo 2a ✅ (30/11, noite): regras de comissão (V61).**
- `commission_rules` por barbearia: clube **TABELA** (padrão = como antes) / **POTE** (X% da receita do clube no período,
  dividido por valor de tabela ou quantidade) / **FIXO** (R$ por atendimento coberto); o extra do assinante paga o % normal;
  `deduct_card_fee` desconta a taxa da forma de pagamento (V35, proporcional no pagamento dividido).
- `products.commission_mode` (BARBEIRO / PROPRIO / NAO) + `commission_percent`; `PUT /api/admin/products/{id}/commission`.
- Assinante = cliente com `subscription_plan_id` (pelo telefone do agendamento); o que o plano cobre vem do
  `PlanPricingService.priceFor` (mesma regra da comanda: dia da semana e cota do mês).
- **Receita do clube para o pote = prevista** (assinantes × preço do plano, proporcional aos dias) até a Central do clube
  (passo 6) registrar as mensalidades pagas — trocar em `CommissionService.clubRevenue`.
- Telas: Comissões com colunas Serviços / Clube / Produtos e cartão **Regras de comissão**; Produtos com a comissão do produto.
- Validado: 1051 testes; na demo, POTE 30% tirou R$ 58 do % e pagou R$ 85,41 de pote ao barbeiro com 2 atendimentos de
  assinante; FIXO = 15 × atendimentos; taxa (crédito 4,99% / débito 1,99%, temporárias) descontou R$ 36,96 batendo ao centavo.
  Backup `backups/pre-v61-20261130.dump`.
- **Próximo:** 2b — agendar melhor (site numa tela só com horários sugeridos; painel mais rápido).

**Passo 2b ✅ (30/11, noite): agendar melhor.**
- Motor: `AgendaAvailabilityService.proximosLivres` (mesma grade do bot e do site): por dia, o primeiro livre de cada
  período (manhã < 12h, tarde < 18h, noite) e, se sobrar vaga, outros a 1h de distância.
- Site (`/b/{slug}/agendar`, já era uma tela só): `GET /api/site/{slug}/booking/next?serviceId&professionalId` → até 6
  sugestões (3 por dia) no passo "Quando?"; um toque marca dia + hora e abre "Seus dados". A faixa de dias continua embaixo.
- Painel (Novo agendamento): `GET /api/admin/agenda/suggestions?serviceId&professionalId&date` → horários livres do
  barbeiro no dia como botões (aviso se o horário escolhido não está livre; dia cheio → próximos livres em outros dias);
  `GET /api/admin/agenda/last-visit?phone=` (204 sem histórico) → "Último: serviço com barbeiro · data" + **Repetir** e o
  aviso "Já tem horário marcado". Só leitura; gravar continua no `AgendaPanelService.create`.
- Validado: testes (grade, sugestões, último atendimento, rota pública); E2E local com 8 verificações; prints do site
  (desktop e celular) e do painel com a demo.
- **Próximo:** 2c — aceite dos termos no cadastro.

**Respostas do usuário à lista de pendências (30/11):**
- Chave da OpenAI: pode ficar a mesma do ambiente local.
- 2FA do console e rota do `inovalayer` no túnel: **já feitos** por ele.
- Reels: o áudio vai ser regravado. 5 barbearias e grupo de suporte: em aberto.
- Piloto (acompanhar, congelar, preço de fundador, encerramento, servidor, conta de teste): tudo pendente.
  Quer **só a landing no ar**, se der.
- Fase 1.1 (conta do cliente, agendar melhor, Asaas, migração, comissão): tudo pendente.
- Quer fazer **todos os débitos técnicos**, os **planos por unidade** (Gestão / Gestão + IA / Rede) como modelo
  normal do Razor com o sistema sabendo quem é pagante, a **área do cliente** (perfil, agendamentos, cancelar
  plano) e a cobrança da assinatura do Razor e das barbearias.

**Próximo (aguardando resposta):**
1. ✋ Landing grátis no GitHub Pages ou Cloudflare Pages (ele troca o apontamento de `razor.` na Cloudflare)?
2. ~~Histórico do git~~ — reescrito em 30/11.
3. ✋ Escolher A, B ou C dos preços (§4.1). ✋ Contas no sandbox do Asaas (Razor + 2 barbearias de teste).
4. Débitos sem dependência, na ordem proposta: Vite 6+ → painel em partes (lazy) → Testcontainers no Docker 29
   → `docs/SEGREDOS.md` → Playwright E2E. ✋ Assinatura de commits (chave dele no GitHub).
5. Depois: base do Asaas → assinatura do Razor (situação TESTE/ATIVA/ATRASADA/SÓ LEITURA/SUSPENSA, "Meu plano",
   console) → conta Asaas da barbearia → clube → área do cliente → importação → comissão do clube.

## PRÓXIMO: versão 1.0 em 30/11/2026 — plano em `docs/PLANO-V1.md`

**30/11 — servidor do piloto DESLIGADO por ordem do usuário** (`razor-piloto` parado; backup
`razor-20261130-165954.dump` no bucket antes de parar). O primeiro prospect não usou a conta de teste;
a conta segue no banco, intacta. Só religar quando o usuário mandar. Parado custa ~US$ 1,60/mês (disco).

**Sessão de 26/11 (fim do dia) — onde paramos:**
- No servidor do piloto: a barbearia de exemplo da instalação (V4, id 0000…0001) foi **apagada** (backup
  razor-20261126-152820.dump antes); existe só a conta de teste do primeiro prospect (plano PRO, tudo liberado,
  TRIAL até 10/12 — estender/ativar no console antes). Acessos só em documentos/ (fora do git).
- Entregue: menu do botão direito na agenda (fechar comanda, compareceu/faltou, sinal, WhatsApp, cancelar),
  comissão própria por serviço, card "Recorrência do clube".
- Decidido: Asaas; assinantes antigos recadastram o cartão uma vez (mesmo dia e preço); novos escolhem cartão ou
  PIX Automático; comissão 100% configurável pelo dono (pote do clube, serviço, produto, extra, taxa da maquininha).
- Ideias registradas (2027): planos por unidade (Gestão / Gestão + IA / Rede), rede de unidades, IA escolhe o
  barbeiro, caderninho do barbeiro, link por campanha + painel de origem + anúncios Meta.
- CNPJ: MEI não serve (software fora da lista); ME no Simples + contabilidade online, ou Inova Simples (ver com contador).
- Usuário pediu **não implementar nada** além do que mandar; o plano completo está em PLANO-V1.md + RECORRENCIA-ASAAS.md.
- Regra: o repositório é **público** — nenhum nome real de barbearia/dono/barbeiro em arquivo versionado ou commit.

**Sessão de 26/11 (tarde):** demonstração local para o primeiro prospect (detalhes só em documentos/, fora do git —
o repositório é público: nada de nome de barbearia, dono ou barbeiro real em arquivo versionado).
- Entregue no master: card "Recorrência do clube" (GET /api/admin/plans/summary) e **comissão própria por serviço**
  na tela Serviços (o cálculo já usava V27; vazio = % do barbeiro).
- Primeiro cliente pagante planejado para **janeiro/2027**, **R$ 250/mês tudo incluso** (o Razor absorve as taxas),
  pagante + validador. Fase 1.1 (conta do cliente com código no WhatsApp → senha; agendar melhor; recorrência
  **Asaas** com baixa manual; importação da CashBarber + pop-up único de reativação; **pote do clube**: X% do
  recebido dividido por produtividade) na 2ª quinzena de dezembro. Detalhes: docs/PLANO-V1.md (seção "Próxima
  fase 1.1") e **docs/RECORRENCIA-ASAAS.md**.

**Próxima fase pedida em 26/11 (no plano):** agendar horário melhor; área do cliente com código pelo WhatsApp;
recorrência automática (Asaas/Mercado Pago, cartão e PIX Automático); importar planilha da CashBarber e, no primeiro
acesso do cliente que tinha clube, pop-up único para cadastrar o cartão e refazer a assinatura. Demo do prospect
no ambiente local (scripts e fotos em documentos/, fora do git).

**Andamento (26/11, madrugada):** itens 1 a 10 do plano feitos e no ar (ver "Andamento" no plano). Piloto: cadastro
só por convite, plano PILOTO sem fidelidade/clube/pacotes, feedback obrigatório, console com Barbearias/Feedback/
Relatório. Migrações novas V57 (feedback, anotação) e V58 (plano PILOTO, situação SUSPENDED).

Lançamento do piloto (5 barbearias) em 30/11. Cronograma e itens (deploy automático, preços fora da landing,
páginas legais em CPF, termo de adesão, pente fino visual, telas do dia a dia, feedback obrigatório, console
com controle total, versão/Sobre/Novidades) no plano.
- **Nome/marca/domínio (decisão adiada, detalhes no plano):** "RAZOR" sozinha é arriscada no INPI (registrada na
  classe 9, indeferida na 42). Domínio preferido **razorapp.com.br** + **razorgestao.com.br** de reserva (✋ registrar).
  Avisos: marca composta com termo descritivo tem o mesmo risco (usar marca mista + especialista); "Razor" soa
  "barbearia" para a expansão a salões/estética.

## FOCO ATUAL (25/11, noite): piloto MONTADO e DESLIGADO + pente fino do bot

- **AWS montada; ficou ligada de 25/11 23h30 até 30/11 17h; DESLIGADA em 30/11 por ordem do usuário.**
  Túnel Cloudflare `razor-teste` ok (landing `razor.`, painel `app-razor.`, HTTPS). Antes: montada e parada. Detalhes, custos e o
  que falta para abrir em `docs/PILOTO-AWS.md`. Servidor `razor-piloto` (c7i-flex.large), sem porta de
  entrada, backup diário no S3 testado. **Só ligar com "pode abrir o piloto".** Falta ✋ o token do túnel
  da Cloudflare e ✋ a chave da OpenAI do piloto. Segredos de produção: `.env.piloto` (fora do git).
- **Pente fino do bot:** `scripts/bot-sim.py` simula 42 conversas pelo webhook local (números
  fictícios, sem WhatsApp); 4 rodadas em `docs/testes/`. Correções no master (`70db53d`).
- **Estimativa OpenAI:** ~US$ 0,0006 por mensagem de cliente; 5 barbearias × 2 semanas ≈ US$ 9–18
  (recomendado colocar US$ 20 com limite).
- **CUIDADO local:** `docker compose up backend` SOBE A EVOLUTION junto (dependência) e ela reconecta o
  número real. Use `--no-deps` ao subir/reconstruir o backend.

## Antes (25/11): Parte 6 — upgrade visual e vídeos ✅ (vídeos entregues)

O usuário pausou o piloto e pediu: **upgrade visual → vídeo do professor → Reels**. Tudo entregue em 25/11.
Branch/worktree `parte-6-visual` (`.claude/worktrees/parte-6-visual`), no GitHub e **no master** (merge `0b5eec8`, 25/11).

- **Upgrade visual (pronto):** landing com a cena fixa "Um dia na barbearia", título linha a linha,
  luz nos cartões e placar na calculadora (`site/motion.css`); modelos de site com a frase que acende
  e a foto que revela; painel com transição de tela, KPIs contando, gráfico que se desenha e carimbo
  PAGO. Regras de tela em `docs/DESIGN.md`. Referências em `c:/projetos/curso-sistema/DESIGN`.
- **Vídeos prontos** em `C:/projetos/razor/videos/` (fora do git):
  - `razor-professor.mp4` — 4min27, voz do dono, **sem música** (a pedido).
  - `razor-reels-so-voz.mp4` — 35 s vertical, voz do dono, sem música (ele põe a trilha dele).
  - `razor-reels.mp4` — mesma coisa com o blues de fundo (só para comparar).
- **Como os vídeos são feitos** (pasta `video/`):
  - Telas do professor: Playwright (`professor/record.mjs`, `tools/rec-lib.mjs`), desktop 1600x900.
  - Telas do Reels: `reels/record.mjs` + `tools/rec-sharp.mjs` (screencast do Chrome em 3x; o
    recordVideo do Playwright grava em px CSS e fica borrado no celular).
  - Voz: o dono gravou; `tools/prep-voice.py` corta e normaliza para `public/professor/voice/`.
    Falas do Reels em `public/reels/voz1..5.wav`. A voz de IA (Piper, `tools/tts.py`) ficou só
    como ritmo das gravações (`public/professor/durations.json`).
  - Remotion edita (`src/Professor.tsx`, `src/Reels.tsx`); `npm run render:professor` /
    `render:reels` (concorrência 1: com 2 o Windows ficou sem memória). Música desligada no código
    (`MUSIC = false`); trilha em `public/music/` (Jimmy Blythe, 1924, domínio público).
  - `public/`, `out/` e `recordings/` ficam fora do git. Áudios e gravação de tela originais do dono
    ficam em `C:/projetos/razor/roteiros/` (fora do git; nomes de arquivo com dado pessoal).
  - ffmpeg completo: `imageio-ffmpeg` (pip); o do Remotion não tem setpts/drawtext/tile.
- **Dados demo:** `scripts/seed-demo.sql` + `scripts/seed-demo-extra.sql`; recarregados no fim do dia
  (backups em `backups/antes-*-20261125-*.dump`).
- **Bot corrigido (25/11):** o gpt-4o-mini às vezes escrevia "Agendamento Confirmado / Como deseja
  pagar?" sem a tag `[NOVO_AGENDAMENTO]` (nada gravado). Agora escala para o modelo forte e, se ainda
  faltar a tag, pede o SIM de novo (`OpenAIService.claimsBookingWithoutTag`). Testado ao vivo: agendou.
- **CUIDADO — Evolution:** subir o `--profile bot` reconecta sozinho a sessão do número real
  (instância `DemoNavalhaWpp`) e o bot responde qualquer pessoa. Deixar PARADO; só ligar quando o
  usuário pedir e desligar quando ele terminar.
- **Próximo:** ✋ o usuário publica o Reels (com a música dele) e junta os interessados; depois
  retomar a ordem (piloto na AWS só quando ele mandar montar).

## Onde estamos

- **Fase:** MVP. Até aqui só local. **Decidido em 23/11:** piloto de **1 semana** com 2–3 barbearias em
  `razor.<domínio pessoal>` na AWS (conta do curso, plano gratuito), o mais barato possível. A estrutura é
  montada e fica **DESLIGADA até o usuário dizer "pode abrir o piloto"**. Nada é criado na AWS antes de ele
  mandar montar. Jurídico, CNPJ, marca e domínio próprio só depois do piloto.
- **Ordem combinada:** Partes 4, 3 e 3c ✅ → **piloto na AWS** (montar só quando o usuário mandar) → pré-lançamento → Parte 8 → débitos. Partes **7, 9 e 6 (vídeo)** só
  quando o usuário mandar (22/11).
- **Regra de execução:** no máximo 2 frentes por vez; cada parte termina com testes + build +
  Docker no ar + push antes de abrir a próxima.
- **master:** merge da Parte 4 (`68fc4ec`) + docs.

| Parte | Migração | Situação |
|---|---|---|
| 1 — Bot correto e ligado ao painel | V46 | ✅ master |
| 2 — Painel e tema claro | (V48 não usada) | ✅ master |
| 5 — Cadastro, assistente, páginas legais, og:image | V49 | ✅ master (19/11) |
| 4 — Automações | V47 | ✅ master (23/11) |
| 3a — Monitoramento, alertas, storage de fotos | V50 | ✅ master (23/11) |
| 3b — Console da plataforma (`/plataforma`, 2FA) | V51 | ✅ master (23/11) |
| 3c — 2FA com QR, carência, recuperação, sessões | V56 | ✅ master (23/11) |
| **8 — Onda 2** (área do cliente, metas, multiunidade) | V52–V54 | 🟡 **próxima** |
| 7, 9 — WhatsApp oficial, salões/estética | V52–V55 | ⏸ só quando o usuário mandar |
| 6 — Vídeos: Reels + tutoriais "Como configurar o site" e "Como configurar a IA" (landing, Ajuda e 1º acesso) | — | ⏸ por último, quando o usuário mandar |

## O que foi feito em 23/11 (Parte 4)

1. Worktree `agent-a893800d6accfaad7`: `git merge master`; teste antigo ajustado ao contrato novo da
   lista de espera; mock de `CustomerPreferencesService` faltando no teste da conversa.
2. **Faltava ligar tudo:** criado `AutomationScheduler` (expira ofertas a cada 1 min; relatório
   semanal e campanhas a cada 15 min por barbearia) e `AdminAutomationController`
   (`GET/PUT /api/admin/settings/automations`, `POST .../preview`, só dono).
3. Bugs achados: "amanhã" virava período *manhã* na lista de espera; "quero marcar pro meu
   aniversário dia 12/03" era engolido como cadastro de aniversário; JPQL com enum aninhado em
   `AutomationSendRepository` derrubava o boot.
4. `spring.flyway.out-of-order: true` — a V47 entra depois da V49. (Não existe V48.)
5. 22 testes novos → **979 verdes**. Painel: aba **Configurações → Automações**; build ok.
6. Validação: cópia do banco local num Postgres descartável, jar com a Evolution apontada para uma
   porta morta; rodada de campanha e relatório semanal exercitados (ficaram FAILED, nada saiu).
   Jar e container derrubados depois.
7. Banco local: backup `backups/pre-v47-20261123-1243.dump`; V47 aplicada; stack no ar
   (backend/web/site). **Evolution (`--profile bot`) segue parada.**

### Atenção — WhatsApp
- O relatório semanal vem **ligado por padrão** (segunda 8h, recupera no mesmo dia) e vai para os
  admins do tenant. O admin cadastrado no tenant demo é um número real de pessoa: com a Evolution
  parada, as tentativas desta semana falham e param após 3; com o bot conectado, o relatório **vai**
  para esse número na próxima segunda — desligue em Configurações → Automações se não quiser.
- Lista de espera automática também vem ligada: um cancelamento oferece a vaga a quem está na fila.
- Campanhas vêm desligadas.

## O que foi feito em 23/11 (Parte 3a — monitoramento, V50)

1. Worktree `agent-a7c84d8b86e8eb264`: merge do master (3 conflitos, todos "os dois lados
   acrescentaram": sinais de saúde + escalonamento da IA + presença "digitando").
2. Corrigido: JPQL com enum aninhado no `SystemIncidentRepository` e construtor ambíguo do
   `OperatorNotifier` (os dois derrubavam o boot — achados subindo o jar); horários dos incidentes
   no fuso de São Paulo.
3. Painel: faixa de alerta (dono e recepção; barbeiro não) e card **Saúde do sistema** na aba Status.
4. 12 testes novos → **1001 verdes**. V50 validada numa cópia do banco local (backup
   `backups/pre-v50-20261123-1331.dump`) com a Evolution "morta": abriu `EVOLUTION_UNAVAILABLE`
   como incidente de plataforma; permissões conferidas. V50 aplicada no banco local; stack no ar.
5. Por volta de 13:10 o Docker parou todos os containers (inclusive de outro projeto) por fora —
   religado só o do Razor.
6. Como a Evolution está parada, o painel local mostra a faixa "serviço de WhatsApp fora do ar" —
   é o monitor funcionando; some quando o `--profile bot` subir.

## O que foi feito em 23/11 (Parte 3b — console da plataforma, V51)

1. Worktree `.claude/worktrees/parte-3b` (branch `parte-3b`). Backend em `com.razor.api.platform`:
   `PlatformAuthService` (login em 2 passos + TOTP), `SecretCipher` (AES-GCM), `AiRuntime` (chave e
   modelos trocáveis sem reiniciar), `AiUsageRecorder` (tokens/custo em lote), `ConversationEventRecorder`
   (IA fora / agendamento não salvo), `PlatformConsoleService` (visão geral, saúde, conversas,
   métricas, caixa), `PlatformAuditLog` (trilha LGPD). Web: `web/src/platform/*`, rota `/plataforma`.
2. Achados só subindo o jar: ciclo de beans (filtro da plataforma ↔ `PasswordEncoder`) e SQL de
   text block concatenado sem espaço (`?group by`). Corrigidos.
3. 14 testes novos (TOTP com os vetores da RFC 6238, cifra, separação dos tokens, fluxo de login,
   custo, máscara, heurística) → **1015 verdes**.
4. Validação numa cópia do banco local (backup `backups/pre-v51-20261123-1502.dump`): admin criado no
   boot, 2FA de ponta a ponta (senha/código errados, reuso de código e desafio como sessão recusados),
   filtros de conversa, CSRF, métricas (tempo de resposta), caixa, chave da IA cifrada, trilha e
   isolamento entre sessão do console e do painel. Jar e container derrubados depois.

### Como entrar no console (local)
- Variáveis no `.env` (não vai para o git): `RAZOR_SECRETS_KEY` (`openssl rand -base64 32`),
  `RAZOR_PLATFORM_ADMIN_EMAIL`, `RAZOR_PLATFORM_ADMIN_PASSWORD` (12+). Sem a chave o console fica desligado.
- Abrir `http://localhost:3000/plataforma`, entrar com e-mail/senha e, no primeiro acesso, cadastrar a
  chave mostrada no app autenticador (Google Authenticator, Authy…). Perdeu o celular: no banco,
  `update platform_users set totp_enabled=false` e entrar de novo.
- **Não troque o `RAZOR_SECRETS_KEY` depois de usar:** o que foi cifrado com a chave antiga fica
  ilegível (a IA volta para a chave do ambiente e o 2FA precisa ser refeito).

## O que foi feito em 23/11 (Parte 3c — acesso ao console, V56)

- Worktree `.claude/worktrees/parte-3c`. O erro no Authy era a chave mudando a cada tentativa antes de
  confirmar — agora a chave em configuração é estável e separada da ativa.
- QR code gerado no servidor (dependência `com.google.zxing:core`), carência de 7 dias com aviso,
  bloqueio de ações sensíveis sem 2FA, configuração forçada depois do prazo, códigos de recuperação,
  sessões no banco (`platform_sessions`) com expiração por inatividade (30 min) e aviso no painel,
  "lembrar este aparelho" (30 dias), aba Segurança, sair de todos. Trilha com os eventos novos.
- Validado numa cópia do banco local, todos os cenários pela API; 1019 testes.
- **Para entrar agora:** `http://localhost:3000/plataforma`, e-mail `admin@razor.local` e a senha que
  está em `RAZOR_PLATFORM_ADMIN_PASSWORD` no `.env`. Entra só com a senha; a faixa amarela leva à aba
  Segurança para ler o QR.

## Próximo passo: piloto na AWS (só quando o usuário mandar montar)

### Depois: piloto na AWS

Plano completo em `docs/MVP-PILOTO.md` (seção "Piloto na AWS"): 1 EC2 t3.small só do Razor, Cloudflare Tunnel
para `razor.<domínio>` (HTTPS, sem IP fixo e sem porta aberta), SSM, backup no S3, orçamento próprio.
Desligada custa ~US$ 1,30/mês (só o disco); ligada uma semana ~US$ 4–5 + OpenAI. **Nunca tocar no servidor
do curso**, que roda na mesma conta (o usuário de CLI tem acesso de administrador).

### Parte 8 — Onda 2 (depois do pré-lançamento)

Área do cliente no site (V52: código pelo WhatsApp, ver/remarcar/cancelar, pacote, clube), metas e
ranking com comissão variável (V53), multiunidade (V54), botão "Reservar" no Instagram.

## Lista do que falta (resumo — detalhes em `docs/MVP-PILOTO.md`)

✋ = depende do usuário.

1. **Montar o piloto na AWS — só com "pode montar":** revisar produção (memória, swap, logs, `setup-ec2.sh`);
   criar `razor-*` com tag `projeto=razor` (security group fechado, papel SSM, bucket de backup, orçamento
   US$ 5/10, EC2 t3.small 16 GB sem IP fixo); ✋ token da Cloudflare (ou túnel criado no painel); Docker +
   Cloudflare Tunnel em `razor.<domínio>`; segredos de produção; ✋ chave da OpenAI do piloto com limite;
   subir e testar tudo; backup + restauração; **desligar**.
2. **Abrir o piloto — só com "pode abrir o piloto":** ✋ 2–3 barbearias e acordo simples; ligar; cadastrar e
   conectar WhatsApp; ✋ grupo de suporte.
3. **Semana do piloto:** acompanhar o console todo dia, anotar pedidos, corrigir o urgente.
4. **Encerramento:** backup final, relatório em `docs/`, ✋ desligar/manter/apagar.
5. **Pré-lançamento:** ✋ jurídico/LGPD com advogado, ✋ CNPJ (contador), ✋ marca e registro de software no
   INPI, ✋ domínio `.com.br` + e-mail, cobrança da assinatura, ✋ WhatsApp oficial, ✋ o que fazer quando o
   plano gratuito da AWS acabar (05/2027, vale também para o curso).
6. **Parte 8:** área do cliente (V52), metas/ranking (V53), multiunidade (V54), "Reservar" no Instagram.
7. **Débitos:** Playwright E2E, Vite 6+ (`npm audit`), code-split do painel, ITs com Testcontainers nesta máquina.
8. **Só quando o usuário mandar:** Parte 7 (WhatsApp oficial), Parte 9 (salões/estética), resto da Parte 6
   (tutoriais "Como configurar o site" e "Como configurar a IA"; o Reels e o vídeo do professor já saíram).

**Pendente do usuário agora:** ✋ publicar o Reels; ✋ testar o 2FA novo em `http://localhost:3000/plataforma`
(`admin@razor.local`, senha em `RAZOR_PLATFORM_ADMIN_PASSWORD` no `.env`).

## Pendências fora das partes

- **Legal:** preencher `[ENTRE COLCHETES]` em `site/termos.html`, `privacidade.html`,
  `cancelamento.html` e revisar com advogado antes de divulgar.
- **Domínio (no final):** trocar `og:url`, `og:image`, `twitter:image`, `canonical` em
  `site/index.html`; Play Store via TWA; subdomínio por barbearia; HTTPS e deploy.
- **Decisões:** cobrança da assinatura (o fim do teste grátis hoje não bloqueia nada),
  pagamentos para barbearias, NFS-e, empresa/marca (INPI).
- **Débitos:** `npm audit` (esbuild/vite → vite 6+); ITs com Testcontainers não rodam nesta
  máquina (Docker 29); bundle do painel > 500 kB (code-split).

## Ambiente local

- Painel :3000 (proxy /api) · backend :8081 · site :8000 · Evolution :8080 (`--profile bot`)
  · Postgres :5433 (`barberbot_db` / `barberbot_user`).
- Logins demo: `dono@` / `recepcao@` / `barbeiro@navalhademo.local`, senha `demo12345`.
- Subir: `docker compose up -d --build backend web site` e `docker compose --profile bot up -d`.
- Antes de migração no banco local: `pg_dump -Fc` para `backups/`.
- Testes de backend: `./mvnw test "-DargLine=-Xmx768m -XX:+UseSerialGC"` (memória da máquina é curta).
- Worktree novo precisa de `npm ci` em `web/` antes do build do painel.
- Worktrees de agente antigos se acumulam em `.claude/worktrees/` (≈26); os já mesclados podem
  ser removidos com `git worktree remove` quando quiser liberar disco.
