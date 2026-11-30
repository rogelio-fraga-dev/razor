// RAZOR · landing — navbar, reveals, demo do WhatsApp, painel animado, calculadora,
// toggle de preços, tema e ligação com o painel.
//
// Sem dependências e sem script inline (a CSP só aceita script-src 'self'). Tudo que
// anima mexe só em transform/opacity e desliga com prefers-reduced-motion.
const reduced = matchMedia("(prefers-reduced-motion: reduce)").matches;
const $ = (sel, root = document) => root.querySelector(sel);
const $$ = (sel, root = document) => [...root.querySelectorAll(sel)];
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// ---- Navbar: transparente -> sólida ao rolar; menu no celular --------------
const nav = $("#nav");
const onNavScroll = () => nav.classList.toggle("solid", scrollY > 24);
addEventListener("scroll", onNavScroll, { passive: true });
onNavScroll();

const menuBtn = $("#menu-btn");
const navLinks = $("#nav-links");
function setMenu(open) {
  navLinks.classList.toggle("open", open);
  menuBtn.setAttribute("aria-expanded", String(open));
  menuBtn.setAttribute("aria-label", open ? "Fechar menu" : "Abrir menu");
  nav.classList.toggle("solid", open || scrollY > 24);
}
menuBtn?.addEventListener("click", () => setMenu(!navLinks.classList.contains("open")));
navLinks?.addEventListener("click", (e) => { if (e.target.closest("a")) setMenu(false); });
addEventListener("keydown", (e) => { if (e.key === "Escape") setMenu(false); });

// ---- Reveal ao rolar -------------------------------------------------------
const io = new IntersectionObserver((entries) => {
  for (const e of entries) {
    if (e.isIntersecting) {
      e.target.classList.add("in");
      io.unobserve(e.target);
    }
  }
}, { threshold: 0.12, rootMargin: "0px 0px -40px 0px" });
$$(".rv").forEach((el) => io.observe(el));

// ---- Tema claro/escuro -----------------------------------------------------
const THEME_KEY = "razor.site.theme";
const store = {
  get() { try { return localStorage.getItem(THEME_KEY); } catch { return null; } },
  set(v) { try { localStorage.setItem(THEME_KEY, v); } catch { /* modo privado */ } },
};
function applySiteTheme(t) {
  document.documentElement.setAttribute("data-theme", t);
  $('meta[name="theme-color"]')?.setAttribute("content", t === "light" ? "#F6F7F9" : "#0A0A0C");
}
applySiteTheme(store.get() || "dark");
$("#theme-toggle")?.addEventListener("click", () => {
  const next = document.documentElement.getAttribute("data-theme") === "light" ? "dark" : "light";
  applySiteTheme(next);
  store.set(next);
});

// ---- Demo do WhatsApp no hero ---------------------------------------------
// Roteiro: áudio do cliente -> IA oferece horários -> cliente escolhe -> agendamento
// confirmado -> sinal por PIX -> pago. Os cartões flutuantes acendem em sincronia.
const chat = $("#chat");
const waSub = $("#wa-sub");
const narrow = matchMedia("(max-width: 520px)");
const floats = { ai: $("#f-ai"), agenda: $("#f-agenda"), pix: $("#f-pix") };
const WAVE = [0.3, 0.5, 0.8, 0.6, 0.9, 0.4, 0.7, 1, 0.6, 0.35, 0.55, 0.85, 0.5, 0.3, 0.65, 0.9, 0.45, 0.3, 0.6, 0.4];

const SCRIPT = [
  { who: "out", t: "19:42", audio: true,
    html: `<div class="audio"><span class="av">VC</span><span class="play"></span><span class="wave">${WAVE.map((h) => `<i style="--h:${h}"></i>`).join("")}<span class="track"><span class="head"></span></span></span></div><span class="audio-dur">0:07</span>` },
  { who: "in", t: "19:42", typing: 1300, float: "ai",
    html: `<span class="transcript"><b>Transcrição:</b> “fala, tem horário amanhã depois das 18h? corte e barba”</span>Tenho sim! Amanhã com o <b>Diego</b>, que faz corte e barba:<div class="slots"><span>18h30</span><span data-pick>19h</span><span>19h30</span></div>` },
  { who: "out", t: "19:43", html: "19h fechou 👊", pick: true },
  { who: "in", t: "19:43", typing: 1200, float: "agenda",
    html: `<div class="confirm"><span class="c-head">✅ AGENDADO</span><div class="c-row"><span>Quando</span>Qui · 19h</div><div class="c-row"><span>Serviço</span>Corte + Barba</div><div class="c-row"><span>Barbeiro</span>Diego</div><div class="c-row"><span>Valor</span>R$ 60,00</div></div>` },
  { who: "in", t: "19:43", typing: 900,
    html: `Pra garantir seu horário, o sinal é <b>R$ 15</b> (abatido no dia):<div class="pixbox"><b>PIX copia e cola</b>00020126580014br.gov.bcb.pix…5204000053039865802BR</div>` },
  { who: "out", t: "19:44", html: "pago ✅" },
  { who: "in", t: "19:44", typing: 900, float: "pix",
    html: "Sinal recebido, tá garantido! Amanhã te mando a confirmação. Até lá 🤝" },
];

function bubble(m) {
  const el = document.createElement("div");
  el.className = `msg ${m.who}`;
  el.innerHTML = `${m.html}<span class="t">${m.t}</span>`;
  return el;
}
function show(el) {
  chat.appendChild(el);
  requestAnimationFrame(() => requestAnimationFrame(() => el.classList.add("show")));
}
// Mantém só o que cabe na tela: o resto já "subiu" e sai do DOM.
function trim() {
  while (chat.children.length > 6) chat.firstElementChild.remove();
}

async function playChat() {
  if (!chat) return;
  if (reduced) {
    SCRIPT.slice(1).forEach((m) => { const el = bubble(m); el.classList.add("show"); chat.appendChild(el); });
    $("[data-pick]", chat)?.classList.add("pick");
    (narrow.matches ? [floats.pix] : Object.values(floats)).forEach((f) => f?.classList.add("on"));
    return;
  }
  await sleep(700);
  for (;;) {
    chat.innerHTML = "";
    Object.values(floats).forEach((f) => f?.classList.remove("on"));
    for (const m of SCRIPT) {
      if (m.typing) {
        const typing = bubble({ who: "in", html: "<i></i><i></i><i></i>", t: "" });
        typing.classList.add("typing");
        typing.querySelector(".t").remove();
        waSub.textContent = "digitando…";
        waSub.classList.add("typing-on");
        show(typing);
        await sleep(m.typing);
        typing.remove();
        waSub.textContent = "online";
        waSub.classList.remove("typing-on");
      } else {
        await sleep(600);
      }
      if (m.pick) $("[data-pick]", chat)?.classList.add("pick");
      show(bubble(m));
      trim();
      if (m.float && floats[m.float]) {
        // Em tela estreita não há espaço em volta do telefone: um cartão de cada vez.
        if (narrow.matches) Object.values(floats).forEach((f) => f?.classList.remove("on"));
        floats[m.float].classList.add("on");
      }
      await sleep(m.audio ? 2700 : 1500);
    }
    await sleep(4200);
  }
}
playChat();

// Inclinação do palco 3D seguindo o ponteiro (só em desktop com mouse).
const stage = $("#stage");
const stageIn = $("#stage-in");
if (stage && !reduced && matchMedia("(hover: hover) and (min-width: 961px)").matches) {
  stage.addEventListener("pointermove", (e) => {
    const r = stage.getBoundingClientRect();
    const px = (e.clientX - r.left) / r.width - 0.5;
    const py = (e.clientY - r.top) / r.height - 0.5;
    stageIn.style.setProperty("--ry", `${-14 + px * 16}deg`);
    stageIn.style.setProperty("--rx", `${6 - py * 10}deg`);
  });
  stage.addEventListener("pointerleave", () => {
    stageIn.style.removeProperty("--ry");
    stageIn.style.removeProperty("--rx");
  });
}

// ---- Animações guiadas pela rolagem ----------------------------------------
// Uma única passada por frame: o painel "deita" e endireita ao entrar na tela, e a
// linha do fluxo da IA vai sendo preenchida.
const mock = $("#mock");
const mockStage = $("#mock-stage");
const flow = $("#flow");
const flowFill = $("#flow-fill");
const clamp01 = (v) => Math.max(0, Math.min(1, v));

function measureCol() {
  const cols = $$(".ag-col", mock).filter((c) => c.offsetParent !== null);
  if (cols.length >= 2) {
    const d = cols[1].getBoundingClientRect().left - cols[0].getBoundingClientRect().left;
    mock.style.setProperty("--colw", `${d}px`);
  }
}

let ticking = false;
function onScrollFrame() {
  ticking = false;
  const vh = innerHeight;
  if (mock && mockStage) {
    const r = mockStage.getBoundingClientRect();
    // t = 1 quando o topo do painel está no pé da tela; 0 quando chegou a 25% do topo
    const t = clamp01((r.top - vh * 0.2) / (vh * 0.7));
    mock.style.setProperty("--t", t.toFixed(3));
  }
  if (flow && flowFill) {
    const r = flow.getBoundingClientRect();
    const p = clamp01((vh * 0.75 - r.top) / (r.height + vh * 0.2));
    flowFill.style.setProperty("--p", p.toFixed(3));
  }
}
function requestFrame() {
  if (!ticking) { ticking = true; requestAnimationFrame(onScrollFrame); }
}
if (!reduced) {
  addEventListener("scroll", requestFrame, { passive: true });
  addEventListener("resize", requestFrame);
  onScrollFrame();
} else {
  mock?.style.setProperty("--t", "0");
  flowFill?.style.setProperty("--p", "1");
}

// O painel só anima enquanto está visível (economiza bateria no celular).
if (mock) {
  measureCol();
  addEventListener("resize", measureCol);
  new IntersectionObserver((entries) => {
    for (const e of entries) {
      if (e.isIntersecting) mock.classList.add("seen");
      mock.classList.toggle("play", e.isIntersecting && !reduced);
    }
  }, { threshold: 0.25 }).observe(mock);
}

// ---- Calculadora de faltas -------------------------------------------------
// O valor recuperado rola dígito a dígito, como um placar. Cada dígito é uma coluna 0–9
// que desliza; vírgula, ponto e "R$" ficam parados. Com movimento reduzido, texto puro.
function odometer(el, text, suffix = "") {
  if (!el) return;
  if (reduced) { el.innerHTML = text + suffix; return; }
  let box = el.querySelector(".odo");
  if (!box || box.dataset.shape !== text.replace(/\d/g, "0")) {
    box = document.createElement("span");
    box.className = "odo";
    box.dataset.shape = text.replace(/\d/g, "0");
    box.setAttribute("aria-hidden", "true");
    for (const ch of text) {
      const d = document.createElement("span");
      if (/\d/.test(ch)) {
        d.className = "odo-d";
        d.innerHTML = "0123456789".split("").map((n) => `<span>${n}</span>`).join("");
      } else {
        d.textContent = ch === " " ? " " : ch;
      }
      box.appendChild(d);
    }
    el.innerHTML = "";
    el.appendChild(box);
    const sr = document.createElement("span");
    sr.className = "sr";
    el.appendChild(sr);
    el.insertAdjacentHTML("beforeend", suffix);
  }
  const digits = text.replace(/\D/g, "").split("");
  box.querySelectorAll(".odo-d").forEach((d, i) => { d.style.transform = `translateY(${-digits[i] * 1.1}em)`; });
  el.querySelector(".sr").textContent = text;
}

const brl = (v) => "R$ " + Math.round(v).toLocaleString("pt-BR");
const calcInputs = {
  cortes: $("#c-cortes"), ticket: $("#c-ticket"), faltas: $("#c-faltas"), rec: $("#c-rec"),
};
function paintRange(el) {
  const pct = ((el.value - el.min) / (el.max - el.min)) * 100;
  el.style.setProperty("--pct", `${pct}%`);
}
function calc() {
  const { cortes, ticket, faltas, rec } = calcInputs;
  if (!cortes) return;
  const n = +cortes.value, tk = +ticket.value, pf = +faltas.value / 100, pr = +rec.value / 100;
  const qtdFaltas = Math.round(n * pf);
  const perdida = qtdFaltas * tk;
  const recuperada = perdida * pr;
  $("#o-cortes").textContent = n.toLocaleString("pt-BR");
  $("#o-ticket").textContent = brl(tk);
  $("#o-faltas").textContent = `${faltas.value}%`;
  $("#o-rec").textContent = `${rec.value}%`;
  $("#r-faltas").textContent = qtdFaltas.toLocaleString("pt-BR");
  $("#r-perdida").textContent = brl(perdida);
  odometer($("#r-mes"), brl(recuperada), "<small>/mês</small>");
  $("#r-ano").textContent = `≈ ${brl(recuperada * 12)} em 12 meses`;
  Object.values(calcInputs).forEach(paintRange);
}
Object.values(calcInputs).forEach((el) => el?.addEventListener("input", calc));
$("#calc")?.addEventListener("submit", (e) => e.preventDefault());
calc();

// ---- Toggle mensal/anual (mostra o equivalente mensal E o total do ano) ----
const tgM = $("#tg-m");
const tgA = $("#tg-a");
function setPeriod(annual) {
  tgM.classList.toggle("active", !annual);
  tgA.classList.toggle("active", annual);
  tgM.setAttribute("aria-pressed", String(!annual));
  tgA.setAttribute("aria-pressed", String(annual));
  $$(".plan").forEach((plan) => {
    const val = $(".val", plan);
    const note = $(".p-total", plan);
    if (!val) return;
    val.textContent = "R$ " + val.dataset[annual ? "a" : "m"];
    if (note) {
      // No mensal o cartão já mostra quanto sai no anual — o anual não fica escondido atrás do botão.
      note.textContent = annual
        ? `R$ ${val.dataset.total} por ano · pague 10 meses, leve 12`
        : `ou R$ ${val.dataset.a}/mês no plano anual (R$ ${val.dataset.total}/ano)`;
      note.hidden = false;
    }
  });
}
if (tgM) setPeriod(false);
let annualOn = false;
tgM?.addEventListener("click", () => { annualOn = false; setPeriod(false); });
tgA?.addEventListener("click", () => { annualOn = true; setPeriod(true); });

// ---- Preços da tabela do console (V59) ---------------------------------------
// O nginx da landing repassa só esta rota ao backend (mesma origem, sem CORS). Se o backend
// estiver fora, ou a página for aberta do disco, ficam os valores escritos no HTML.
const brNum = (v) => Number(v).toLocaleString("pt-BR", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const setText = (sel, text) => $$(sel).forEach((el) => { el.textContent = text; });
if (location.protocol.startsWith("http")) {
  fetch("/api/public/pricing", { headers: { Accept: "application/json" } })
    .then((r) => (r.ok ? r.json() : null))
    .then((data) => {
      if (!data || !Array.isArray(data.plans)) return;
      data.plans.forEach((pl) => {
        const val = $(`.plan[data-plan="${pl.code}"] .val`);
        if (!val || pl.monthlyPrice == null) return;
        const yearly = pl.yearlyPrice ?? pl.monthlyPrice * 12;
        val.dataset.m = brNum(pl.monthlyPrice);
        val.dataset.a = brNum(yearly / 12);
        val.dataset.total = brNum(yearly);
        if (pl.code === "GESTAO_IA" && pl.aiConversations != null) setText(".js-ai", pl.aiConversations.toLocaleString("pt-BR"));
      });
      if (data.aiPackSize) setText(".js-pack", Number(data.aiPackSize).toLocaleString("pt-BR"));
      if (data.aiPackPrice != null) setText(".js-pack-price", "R$ " + brNum(data.aiPackPrice));
      if (data.networkDiscountPct != null) setText(".js-network", String(Number(data.networkDiscountPct)).replace(".", ","));
      if (data.trialDays != null) setText(".js-trial", String(data.trialDays));
      if (data.setupFeeMonthly != null) setText(".js-setup", "R$ " + brNum(data.setupFeeMonthly).replace(",00", ""));
      setPeriod(annualOn);
    })
    .catch(() => { /* sem backend: valores do HTML */ });
}

// ---- Inclinação sutil nos cartões (desktop) --------------------------------
if (!reduced && matchMedia("(hover: hover)").matches) {
  $$(".b-card, .plan").forEach((card) => {
    card.addEventListener("pointermove", (e) => {
      const r = card.getBoundingClientRect();
      const px = (e.clientX - r.left) / r.width - 0.5;
      const py = (e.clientY - r.top) / r.height - 0.5;
      card.style.transform = `perspective(900px) rotateX(${-py * 3}deg) rotateY(${px * 3}deg) translateY(-3px)`;
      card.style.setProperty("--mx", `${(px + 0.5) * 100}%`);
      card.style.setProperty("--my", `${(py + 0.5) * 100}%`);
    });
    card.addEventListener("pointerleave", () => { card.style.transform = ""; });
  });
}

// ---- Título do topo: linhas que sobem de dentro de uma máscara ---------------
const heroTitle = $(".hero h1");
if (heroTitle && !reduced) {
  const lines = heroTitle.innerHTML.split(/<br\s*\/?>/i);
  heroTitle.innerHTML = lines.map((l, i) => `<span class="ln"><span style="--i:${i}">${l.trim()}</span></span>`).join("");
  heroTitle.classList.add("lined");
}

// ---- Um dia na barbearia: palco preso + capítulos pela rolagem --------------
// A trilha tem 420vh; o progresso dentro dela escolhe um dos quatro capítulos.
const day = $("#um-dia");
const dayTrack = $("#day-track");
// Tela muito baixa (ex.: notebook com zoom alto, celular deitado): nem compacta a cena cabe presa,
// então fica a versão estática, uma tela embaixo da outra.
const dayFits = innerHeight >= 540;
if (day && dayTrack && !reduced && dayFits) {
  day.classList.add("live");
  const steps = $$(".day-step", day);
  const screens = $$(".dd-screen", day);
  const rail = $("#dd-rail");
  const url = $("#dd-url");
  const URLS = ["agenda", "comandas", "caixa", "retention"];
  const count = $("#dd-count");
  let current = -1;
  let countRun = 0;
  const countUp = () => {
    if (!count) return;
    const to = +count.dataset.to;
    const run = ++countRun;
    const t0 = performance.now();
    const tick = (now) => {
      if (run !== countRun) return;
      const k = Math.min(1, (now - t0) / 1100);
      const eased = 1 - Math.pow(1 - k, 3);
      count.textContent = brl(to * eased);
      if (k < 1) requestAnimationFrame(tick);
    };
    requestAnimationFrame(tick);
  };
  const setStep = (i) => {
    if (i === current) return;
    current = i;
    steps.forEach((s, k) => s.classList.toggle("on", k === i));
    screens.forEach((s, k) => s.classList.toggle("on", k === i));
    if (url) url.textContent = `app.razor.com.br/${URLS[i]}`;
    if (i === 2) countUp();
  };
  const onDay = () => {
    const r = dayTrack.getBoundingClientRect();
    const total = r.height - innerHeight;
    const p = clamp01(-r.top / (total || 1));
    rail?.style.setProperty("--p", p.toFixed(3));
    setStep(Math.min(3, Math.floor(p * 4)));
  };
  let dayTick = false;
  addEventListener("scroll", () => {
    if (!dayTick) { dayTick = true; requestAnimationFrame(() => { dayTick = false; onDay(); }); }
  }, { passive: true });
  addEventListener("resize", onDay);
  onDay();
}

// ---- Ligação com o painel (login e planos) ----------------------------------
// O endereço do painel muda por ambiente: Vite em dev (:5173), container próprio no
// Docker (:3000), domínio próprio em produção. Vem do config.js, que o container reescreve
// a partir de RAZOR_PANEL_URL — cravar aqui só funcionava na máquina de quem desenvolve.
//
// O fallback existe para quem abre o index.html direto do disco, sem servidor: aí não há
// container para gerar o config.js.
const PANEL_URL = (() => {
  const configured = window.RAZOR_CONFIG?.panelUrl;
  if (configured) return configured;
  const host = location.hostname;
  const isDev = host === "localhost" || host === "127.0.0.1" || host === "";
  return isDev ? "http://localhost:5173" : "/app";
})();

// "Entrar" e qualquer outro link marcado com data-panel apontam para o painel.
$$("[data-panel]").forEach((el) => {
  el.setAttribute("href", PANEL_URL);
});

// CTAs dos planos: levam ao cadastro do painel (V49) já dizendo qual plano o visitante
// escolheu. O plano só fica registrado como interesse — não há cobrança no teste grátis.
$$("[data-cta]").forEach((el) => {
  el.setAttribute("href", `${PANEL_URL}/cadastro?plano=${encodeURIComponent(el.dataset.cta)}`);
});
