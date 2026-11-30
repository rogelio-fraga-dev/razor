// Planos e preços no console (V59): a tabela que o site mostra, as regras gerais, os links de oferta
// e o preço combinado com cada barbearia. Quem assina pelo site paga a tabela; um acordo feito fora
// do site é registrado aqui e a cobrança usa esse valor. Toda mudança exige o 2FA e vai para a Trilha.
import { useEffect, useState } from "react";
import { ApiError } from "../api/client";
import { useApi } from "../lib/useApi";
import { SkeletonRows } from "../components/Skeleton";
import { useToast } from "../components/Toast";
import { papi, dt, brl } from "./api";

export type Plan = {
  code: string; name: string; description: string | null; monthlyPrice: number; yearlyPrice: number | null;
  aiConversations: number | null; publicListed: boolean; sortOrder: number; updatedAt: string | null;
};
type Settings = {
  aiPackSize: number; aiPackPrice: number; networkDiscountPct: number; trialDays: number; setupFeeMonthly: number;
};
type Kind = "FIXED" | "DISCOUNT_PCT" | "DISCOUNT_AMOUNT";
type Cycle = "MONTHLY" | "YEARLY";
type Effective = {
  planCode: string | null; planName: string | null; billingCycle: Cycle; listPrice: number | null; price: number | null;
  source: "TABELA" | "COMBINADO" | "INTERNO" | "SEM_PLANO"; agreementId: string | null; endsOn: string | null;
  aiConversations: number | null; feesIncluded: boolean;
};
type Agreement = {
  id: string; planCode: string; billingCycle: Cycle; kind: Kind; value: number; startsOn: string; endsOn: string | null;
  aiConversations: number | null; feesIncluded: boolean; reason: string; createdAt: string; revokedAt: string | null;
};
type Offer = {
  id: string; planCode: string; billingCycle: Cycle; kind: Kind; value: number; durationMonths: number | null;
  aiConversations: number | null; feesIncluded: boolean; label: string; reason: string; expiresAt: string;
  usedAt: string | null; usedByShopName: string | null; revokedAt: string | null; createdAt: string;
};

const err = (e: unknown) => (e instanceof ApiError ? e.message : "Não foi possível concluir.");
const CYCLE: Record<Cycle, string> = { MONTHLY: "mensal", YEARLY: "anual" };
const per = (c: Cycle) => (c === "YEARLY" ? "/ano" : "/mês");
const SOURCE: Record<Effective["source"], string> = {
  TABELA: "preço da tabela", COMBINADO: "preço combinado", INTERNO: "plano interno (sem cobrança)", SEM_PLANO: "sem plano de cobrança",
};
const STATE: Record<string, { label: string; cls: string }> = {
  ABERTO: { label: "aberto", cls: "badge-green" }, USADO: { label: "usado", cls: "badge-blue" },
  EXPIRADO: { label: "vencido", cls: "badge-muted" }, CANCELADO: { label: "cancelado", cls: "badge-amber" },
};

/** "119,90" ou "119.90" → 119.9; vazio → null. */
function num(v: string): number | null {
  // "1.199,00" (com vírgula) → tira os pontos de milhar; "1199.00" (sem vírgula) fica como está.
  const raw = v.trim();
  const t = raw.includes(",") ? raw.replace(/\./g, "").replace(",", ".") : raw;
  if (t === "") return null;
  const n = Number(t);
  return Number.isFinite(n) ? n : NaN;
}
const show = (v: number | null | undefined) => (v == null ? "" : String(v).replace(".", ","));
/** Dinheiro no campo: sempre com 2 casas ("119,90", não "119,9"). */
const money2 = (v: number | null | undefined) => (v == null ? "" : Number(v).toFixed(2).replace(".", ","));

function describeDeal(kind: Kind, value: number) {
  if (kind === "FIXED") return `${brl(value)} fixo`;
  if (kind === "DISCOUNT_PCT") return `${show(value)}% de desconto`;
  return `${brl(value)} de desconto`;
}

/** Prévia do preço com o acordo (a mesma conta do backend). */
function preview(plans: Plan[] | undefined, code: string, cycle: Cycle, kind: Kind, value: number | null) {
  const p = plans?.find((x) => x.code === code);
  if (!p || value == null || Number.isNaN(value)) return null;
  const list = cycle === "YEARLY" ? (p.yearlyPrice ?? p.monthlyPrice * 12) : p.monthlyPrice;
  const price = kind === "FIXED" ? value : kind === "DISCOUNT_PCT" ? list * (100 - Math.min(value, 100)) / 100 : list - value;
  return { list, price: Math.max(0, Math.round(price * 100) / 100) };
}

// ------------------------------------------------------------------ aba Planos
export function PricingTab() {
  const { data, loading, error, reload } = useApi<{ plans: Plan[]; settings: Settings }>(() => papi.get("/pricing"), []);
  return (
    <>
      <h2 style={{ margin: 0 }}>Planos e preços</h2>
      <p className="muted" style={{ margin: 0 }}>
        A tabela é o que o site mostra e o que paga quem assina sozinho. Para dar um preço especial a alguém, use um
        <b> link de oferta</b> (abaixo) ou combine o preço na página da barbearia (aba Barbearias). Mudar a tabela não
        mexe em quem tem preço combinado.
      </p>
      {!data ? (error ? <div className="error" role="alert">{error}</div> : loading ? <SkeletonRows rows={4} /> : null) : (
        <>
          <div className="pricing-grid">
            {data.plans.map((p) => <PlanCard key={p.code} plan={p} onSaved={reload} />)}
          </div>
          <SettingsCard settings={data.settings} onSaved={reload} />
          <OffersCard plans={data.plans} />
        </>
      )}
    </>
  );
}

function PlanCard({ plan, onSaved }: { plan: Plan; onSaved: () => void }) {
  const toast = useToast();
  const [f, setF] = useState({
    name: plan.name, description: plan.description ?? "", monthly: money2(plan.monthlyPrice), yearly: money2(plan.yearlyPrice),
    ai: plan.aiConversations == null ? "" : String(plan.aiConversations), publicListed: plan.publicListed,
  });
  const [busy, setBusy] = useState(false);
  const internal = plan.code === "PILOTO" || plan.code === "CORTESIA";
  const monthly = num(f.monthly);
  const yearly = num(f.yearly);
  const months = monthly && yearly ? yearly / monthly : null;

  const save = async () => {
    if (monthly == null || Number.isNaN(monthly) || (yearly != null && Number.isNaN(yearly))) { toast.error("Confira os preços."); return; }
    const ai = f.ai.trim() === "" ? null : Number(f.ai);
    if (ai != null && (!Number.isInteger(ai) || ai < 0)) { toast.error("Cota de IA: número inteiro (ou vazio para sem IA)."); return; }
    setBusy(true);
    try {
      await papi.put(`/pricing/plans/${plan.code}`, {
        name: f.name, description: f.description, monthlyPrice: monthly, yearlyPrice: yearly, aiConversations: ai, publicListed: f.publicListed,
      });
      toast.success(`${f.name}: tabela salva.`);
      onSaved();
    } catch (e) { toast.error(err(e)); } finally { setBusy(false); }
  };

  return (
    <div className={`card pricing-card${internal ? " pricing-card-internal" : ""}`}>
      <div className="card-pad stack" style={{ gap: 10 }}>
        <div className="row" style={{ justifyContent: "space-between", gap: 8 }}>
          <span className="badge badge-muted mono">{plan.code}</span>
          {internal ? <span className="badge badge-amber">interno</span> : f.publicListed ? <span className="badge badge-green">no site</span> : <span className="badge badge-muted">oculto</span>}
        </div>
        <label className="field"><span>Nome</span>
          <input className="input" value={f.name} maxLength={60} onChange={(e) => setF({ ...f, name: e.target.value })} /></label>
        <label className="field"><span>Descrição (aparece no site)</span>
          <textarea className="input" rows={4} maxLength={300} value={f.description} onChange={(e) => setF({ ...f, description: e.target.value })} /></label>
        <div className="row" style={{ gap: 10 }}>
          <label className="field" style={{ flex: 1 }}><span>Mensal (R$)</span>
            <input className="input mono" inputMode="decimal" value={f.monthly} onChange={(e) => setF({ ...f, monthly: e.target.value })} /></label>
          <label className="field" style={{ flex: 1 }}><span>Anual (R$, total)</span>
            <input className="input mono" inputMode="decimal" value={f.yearly} placeholder="sem anual" onChange={(e) => setF({ ...f, yearly: e.target.value })} /></label>
        </div>
        {months != null && !Number.isNaN(months) && (
          <span className="faint" style={{ fontSize: 12.5 }}>
            Anual = {show(Math.round(months * 10) / 10)} mensalidades ({brl((yearly ?? 0) / 12)}/mês)
          </span>
        )}
        <label className="field"><span>Conversas da IA inclusas por mês (vazio = sem IA)</span>
          <input className="input mono" inputMode="numeric" value={f.ai} onChange={(e) => setF({ ...f, ai: e.target.value })} /></label>
        {!internal && (
          <label className="row" style={{ gap: 8, fontSize: 14 }}>
            <input type="checkbox" checked={f.publicListed} onChange={(e) => setF({ ...f, publicListed: e.target.checked })} />
            Mostrar no site e no cadastro
          </label>
        )}
        <div className="row" style={{ justifyContent: "space-between", alignItems: "center", gap: 8 }}>
          <span className="faint" style={{ fontSize: 12 }}>{plan.updatedAt ? `alterado em ${dt(plan.updatedAt)}` : ""}</span>
          <button className="btn btn-primary btn-sm" disabled={busy} onClick={save}>{busy ? "Salvando…" : "Salvar"}</button>
        </div>
      </div>
    </div>
  );
}

function SettingsCard({ settings, onSaved }: { settings: Settings; onSaved: () => void }) {
  const toast = useToast();
  const [f, setF] = useState({
    aiPackSize: String(settings.aiPackSize), aiPackPrice: money2(settings.aiPackPrice), network: show(settings.networkDiscountPct),
    trialDays: String(settings.trialDays), setupFee: money2(settings.setupFeeMonthly),
  });
  const [busy, setBusy] = useState(false);
  const save = async () => {
    setBusy(true);
    try {
      await papi.put("/pricing/settings", {
        aiPackSize: Number(f.aiPackSize), aiPackPrice: num(f.aiPackPrice), networkDiscountPct: num(f.network),
        trialDays: Number(f.trialDays), setupFeeMonthly: num(f.setupFee),
      });
      toast.success("Regras salvas.");
      onSaved();
    } catch (e) { toast.error(err(e)); } finally { setBusy(false); }
  };
  return (
    <div className="card"><div className="card-pad stack" style={{ gap: 12 }}>
      <b>Regras gerais</b>
      <div className="pricing-settings">
        <label className="field"><span>Pacote extra de IA (conversas)</span>
          <input className="input mono" inputMode="numeric" value={f.aiPackSize} onChange={(e) => setF({ ...f, aiPackSize: e.target.value })} /></label>
        <label className="field"><span>Preço do pacote (R$)</span>
          <input className="input mono" inputMode="decimal" value={f.aiPackPrice} onChange={(e) => setF({ ...f, aiPackPrice: e.target.value })} /></label>
        <label className="field"><span>Desconto da Rede, 2ª unidade em diante (%)</span>
          <input className="input mono" inputMode="decimal" value={f.network} onChange={(e) => setF({ ...f, network: e.target.value })} /></label>
        <label className="field"><span>Teste grátis (dias)</span>
          <input className="input mono" inputMode="numeric" value={f.trialDays} onChange={(e) => setF({ ...f, trialDays: e.target.value })} /></label>
        <label className="field"><span>Implantação no plano mensal (R$; grátis no anual)</span>
          <input className="input mono" inputMode="decimal" value={f.setupFee} onChange={(e) => setF({ ...f, setupFee: e.target.value })} /></label>
      </div>
      <div><button className="btn btn-primary btn-sm" disabled={busy} onClick={save}>{busy ? "Salvando…" : "Salvar regras"}</button></div>
    </div></div>
  );
}

// ------------------------------------------------------------------ links de oferta
function OffersCard({ plans }: { plans: Plan[] }) {
  const { data, reload } = useApi<{ offer: Offer; state: string }[]>(() => papi.get("/offers"), []);
  const toast = useToast();
  const [creating, setCreating] = useState(false);
  const [link, setLink] = useState<string | null>(null);

  return (
    <div className="card"><div className="card-pad stack" style={{ gap: 12 }}>
      <div className="row" style={{ justifyContent: "space-between", gap: 8, flexWrap: "wrap" }}>
        <div>
          <b>Links de oferta</b>
          <p className="muted" style={{ margin: "4px 0 0", fontSize: 13.5 }}>
            Combinou um preço por fora? Gere um link: a barbearia se cadastra por ele e já entra com o preço combinado.
            Cada link vale para um cadastro só.
          </p>
        </div>
        {!creating && <button className="btn btn-primary btn-sm" onClick={() => { setCreating(true); setLink(null); }}>Novo link</button>}
      </div>
      {link && (
        <div className="offer-created" role="status">
          <span>Link criado. <b>Copie agora</b>: ele não aparece de novo.</span>
          <code className="mono">{link}</code>
          <button className="btn btn-ghost btn-sm" onClick={() => { void navigator.clipboard?.writeText(link); toast.success("Link copiado."); }}>Copiar</button>
        </div>
      )}
      {creating && (
        <DealForm plans={plans} offer onCancel={() => setCreating(false)} onSubmit={async (body) => {
          const r = await papi.post<{ path: string }>("/offers", body);
          setLink(`${window.location.origin}${r.path}`);
          setCreating(false);
          reload();
        }} />
      )}
      {!data ? <SkeletonRows rows={2} /> : data.length === 0 ? <p className="muted" style={{ margin: 0 }}>Nenhum link ainda.</p> : (
        <div className="table-wrap"><table className="table">
          <thead><tr><th>Para quem</th><th>Plano</th><th>Preço</th><th>Por quanto tempo</th><th>Situação</th><th></th></tr></thead>
          <tbody>
            {data.map(({ offer: o, state }) => (
              <tr key={o.id}>
                <td><b>{o.label}</b><div className="faint" style={{ fontSize: 12 }}>{o.reason}</div></td>
                <td>{o.planCode} · {CYCLE[o.billingCycle]}</td>
                <td>{describeDeal(o.kind, o.value)}{o.feesIncluded ? " · taxas inclusas" : ""}</td>
                <td>{o.durationMonths ? `${o.durationMonths} meses` : "para sempre"}</td>
                <td>
                  <span className={`badge ${STATE[state]?.cls ?? "badge-muted"}`}>{STATE[state]?.label ?? state}</span>
                  <div className="faint" style={{ fontSize: 12 }}>
                    {state === "USADO" ? (o.usedByShopName ?? "cadastro feito") : state === "ABERTO" ? `vence ${dt(o.expiresAt)}` : ""}
                  </div>
                </td>
                <td>{state === "ABERTO" && (
                  <button className="btn btn-ghost btn-sm" onClick={async () => {
                    if (!window.confirm(`Cancelar o link de ${o.label}?`)) return;
                    try { await papi.post(`/offers/${o.id}/revoke`); toast.success("Link cancelado."); reload(); } catch (e) { toast.error(err(e)); }
                  }}>Cancelar</button>
                )}</td>
              </tr>
            ))}
          </tbody>
        </table></div>
      )}
    </div></div>
  );
}

/** Formulário do acordo (preço combinado na barbearia) e do link de oferta — mesmos campos. */
function DealForm({ plans, offer, initialPlan, initialCycle, onSubmit, onCancel }: {
  plans: Plan[]; offer?: boolean; initialPlan?: string | null; initialCycle?: Cycle;
  onSubmit: (body: Record<string, unknown>) => Promise<void>; onCancel: () => void;
}) {
  const toast = useToast();
  const sellable = plans.filter((p) => p.code !== "PILOTO");
  const [f, setF] = useState({
    planCode: initialPlan && sellable.some((p) => p.code === initialPlan) ? initialPlan : "GESTAO_IA",
    billingCycle: (initialCycle ?? "MONTHLY") as Cycle, kind: "FIXED" as Kind, value: "",
    duration: "forever" as "forever" | "months" | "until", months: "12", until: "", ai: "", feesIncluded: false,
    label: "", reason: "", validDays: "14",
  });
  const [busy, setBusy] = useState(false);
  const value = num(f.value);
  const pv = preview(plans, f.planCode, f.billingCycle, f.kind, value);

  const submit = async () => {
    if (value == null || Number.isNaN(value)) { toast.error("Informe o valor."); return; }
    const ai = f.ai.trim() === "" ? null : Number(f.ai);
    const body: Record<string, unknown> = {
      planCode: f.planCode, billingCycle: f.billingCycle, kind: f.kind, value, aiConversations: ai,
      feesIncluded: f.feesIncluded, reason: f.reason,
    };
    if (offer) {
      Object.assign(body, {
        label: f.label, validDays: Number(f.validDays),
        durationMonths: f.duration === "months" ? Number(f.months) : null,
      });
    } else {
      const today = new Date().toISOString().slice(0, 10);
      let endsOn: string | null = null;
      if (f.duration === "until") endsOn = f.until || null;
      if (f.duration === "months") {
        const d = new Date(`${today}T12:00:00`);
        d.setMonth(d.getMonth() + Number(f.months)); d.setDate(d.getDate() - 1);
        endsOn = d.toISOString().slice(0, 10);
      }
      Object.assign(body, { startsOn: today, endsOn });
    }
    setBusy(true);
    try { await onSubmit(body); toast.success(offer ? "Link criado." : "Preço combinado salvo."); }
    catch (e) { toast.error(err(e)); } finally { setBusy(false); }
  };

  return (
    <div className="deal-form stack" style={{ gap: 10 }}>
      {offer && (
        <label className="field"><span>Para quem é (só você vê)</span>
          <input className="input" maxLength={120} value={f.label} placeholder="ex.: barbearia do centro, indicação do João" onChange={(e) => setF({ ...f, label: e.target.value })} /></label>
      )}
      <div className="deal-grid">
        <label className="field"><span>Plano</span>
          <select className="input" value={f.planCode} onChange={(e) => setF({ ...f, planCode: e.target.value })}>
            {sellable.map((p) => <option key={p.code} value={p.code}>{p.name}</option>)}
          </select></label>
        <label className="field"><span>Ciclo</span>
          <select className="input" value={f.billingCycle} onChange={(e) => setF({ ...f, billingCycle: e.target.value as Cycle })}>
            <option value="MONTHLY">mensal</option><option value="YEARLY">anual</option>
          </select></label>
        <label className="field"><span>Como</span>
          <select className="input" value={f.kind} onChange={(e) => setF({ ...f, kind: e.target.value as Kind })}>
            <option value="FIXED">valor fixo</option><option value="DISCOUNT_PCT">% de desconto</option><option value="DISCOUNT_AMOUNT">R$ de desconto</option>
          </select></label>
        <label className="field"><span>{f.kind === "DISCOUNT_PCT" ? "Desconto (%)" : "Valor (R$)"}</span>
          <input className="input mono" inputMode="decimal" value={f.value} onChange={(e) => setF({ ...f, value: e.target.value })} /></label>
      </div>
      {pv && (
        <div className="deal-preview">
          Tabela {brl(pv.list)}{per(f.billingCycle)} → <b>{brl(pv.price)}{per(f.billingCycle)}</b>
          {pv.list > 0 && pv.price < pv.list ? <span className="faint"> ({Math.round((1 - pv.price / pv.list) * 100)}% abaixo da tabela)</span> : null}
        </div>
      )}
      <div className="deal-grid">
        <label className="field"><span>Vale por</span>
          <select className="input" value={f.duration} onChange={(e) => setF({ ...f, duration: e.target.value as typeof f.duration })}>
            <option value="forever">para sempre (travado)</option>
            <option value="months">alguns meses</option>
            {!offer && <option value="until">até uma data</option>}
          </select></label>
        {f.duration === "months" && (
          <label className="field"><span>Meses</span>
            <input className="input mono" inputMode="numeric" value={f.months} onChange={(e) => setF({ ...f, months: e.target.value })} /></label>
        )}
        {f.duration === "until" && (
          <label className="field"><span>Até</span>
            <input className="input" type="date" value={f.until} onChange={(e) => setF({ ...f, until: e.target.value })} /></label>
        )}
        <label className="field"><span>Cota de IA própria (vazio = a do plano)</span>
          <input className="input mono" inputMode="numeric" value={f.ai} onChange={(e) => setF({ ...f, ai: e.target.value })} /></label>
        {offer && (
          <label className="field"><span>O link vale por (dias)</span>
            <input className="input mono" inputMode="numeric" value={f.validDays} onChange={(e) => setF({ ...f, validDays: e.target.value })} /></label>
        )}
      </div>
      <label className="row" style={{ gap: 8, fontSize: 14 }}>
        <input type="checkbox" checked={f.feesIncluded} onChange={(e) => setF({ ...f, feesIncluded: e.target.checked })} />
        Taxas do clube incluídas (o Razor abate da mensalidade as taxas do gateway que a barbearia pagar no mês)
      </label>
      <label className="field"><span>Motivo (fica na Trilha)</span>
        <input className="input" maxLength={500} value={f.reason} placeholder="ex.: cliente fundador, acordo fechado na visita" onChange={(e) => setF({ ...f, reason: e.target.value })} /></label>
      <div className="row" style={{ gap: 8 }}>
        <button className="btn btn-primary btn-sm" disabled={busy} onClick={submit}>{busy ? "Salvando…" : offer ? "Gerar link" : "Salvar preço combinado"}</button>
        <button className="btn btn-ghost btn-sm" disabled={busy} onClick={onCancel}>Cancelar</button>
      </div>
    </div>
  );
}

// ------------------------------------------------------------------ preço de uma barbearia
export function ShopPricePanel({ shopId, shopName, onChanged }: { shopId: string; shopName: string; onChanged: () => void }) {
  const { data, reload } = useApi<{ effective: Effective; agreements: Agreement[] }>(() => papi.get(`/shops/${shopId}/price`), [shopId]);
  const plans = useApi<{ plans: Plan[]; settings: Settings }>(() => papi.get("/pricing"), []).data?.plans;
  const toast = useToast();
  const [editing, setEditing] = useState(false);
  const [plan, setPlan] = useState<string>("");
  const [cycle, setCycle] = useState<Cycle>("MONTHLY");
  const [showHistory, setShowHistory] = useState(false);

  useEffect(() => {
    if (data) { setPlan(data.effective.planCode ?? ""); setCycle(data.effective.billingCycle ?? "MONTHLY"); }
  }, [data]);

  if (!data || !plans) return <SkeletonRows rows={2} />;
  const e = data.effective;
  const refresh = () => { reload(); onChanged(); };

  return (
    <div className="shop-price stack" style={{ gap: 10 }}>
      <div className="shop-price-head">
        <div>
          <span className="muted" style={{ fontSize: 12.5, textTransform: "uppercase", letterSpacing: ".06em" }}>Preço</span>
          <div className="shop-price-value">
            {e.price == null ? <span className="muted">sem plano de cobrança</span> : <>{brl(e.price)}<small>{per(e.billingCycle)}</small></>}
          </div>
          <div className="faint" style={{ fontSize: 12.5 }}>
            {e.planName ?? e.planCode ?? "—"} · {SOURCE[e.source]}
            {e.source === "COMBINADO" && e.listPrice != null && <> · tabela {brl(e.listPrice)}</>}
            {e.source === "COMBINADO" && <> · {e.endsOn ? `até ${new Date(`${e.endsOn}T12:00:00`).toLocaleDateString("pt-BR")}` : "para sempre"}</>}
            {e.aiConversations != null && <> · IA {e.aiConversations.toLocaleString("pt-BR")} conversas/mês</>}
            {e.feesIncluded && <> · taxas do clube inclusas</>}
          </div>
        </div>
        <div className="row" style={{ gap: 8, flexWrap: "wrap" }}>
          {!editing && <button className="btn btn-primary btn-sm" onClick={() => setEditing(true)}>Combinar preço</button>}
          {e.source === "COMBINADO" && !editing && (
            <button className="btn btn-ghost btn-sm" onClick={async () => {
              if (!window.confirm(`Encerrar o preço combinado de ${shopName}? Ela volta a pagar a tabela.`)) return;
              try { await papi.post(`/shops/${shopId}/price-agreement/revoke`); toast.success("Voltou para a tabela."); refresh(); } catch (x) { toast.error(err(x)); }
            }}>Voltar para a tabela</button>
          )}
        </div>
      </div>

      {!editing && e.source !== "COMBINADO" && (
        <div className="row" style={{ gap: 8, flexWrap: "wrap", alignItems: "flex-end" }}>
          <label className="field"><span>Plano</span>
            <select className="input" value={plan} onChange={(x) => setPlan(x.target.value)}>
              <option value="">sem plano (tudo liberado)</option>
              {plans.map((p) => <option key={p.code} value={p.code}>{p.name}</option>)}
              {["SOLO", "EQUIPE", "PRO"].includes(plan) && <option value={plan}>{plan} (antigo)</option>}
            </select></label>
          <label className="field"><span>Ciclo</span>
            <select className="input" value={cycle} onChange={(x) => setCycle(x.target.value as Cycle)}>
              <option value="MONTHLY">mensal</option><option value="YEARLY">anual</option>
            </select></label>
          <button className="btn btn-ghost btn-sm" disabled={plan === (e.planCode ?? "") && cycle === e.billingCycle} onClick={async () => {
            try { await papi.post(`/shops/${shopId}/plan-cycle`, { plan, billingCycle: cycle }); toast.success("Plano alterado."); refresh(); } catch (x) { toast.error(err(x)); }
          }}>Salvar plano</button>
        </div>
      )}

      {editing && (
        <DealForm plans={plans} initialPlan={e.planCode} initialCycle={e.billingCycle} onCancel={() => setEditing(false)} onSubmit={async (body) => {
          await papi.post(`/shops/${shopId}/price-agreement`, body);
          setEditing(false);
          refresh();
        }} />
      )}

      {data.agreements.length > 0 && (
        <div>
          <button className="btn btn-ghost btn-sm" onClick={() => setShowHistory(!showHistory)} aria-expanded={showHistory}>
            {showHistory ? "Esconder" : "Ver"} histórico de preços ({data.agreements.length})
          </button>
          {showHistory && (
            <ul className="price-history">
              {data.agreements.map((a) => (
                <li key={a.id}>
                  <b>{a.planCode} · {describeDeal(a.kind, a.value)}</b> ({CYCLE[a.billingCycle]}) · de {new Date(`${a.startsOn}T12:00:00`).toLocaleDateString("pt-BR")}
                  {a.endsOn ? ` até ${new Date(`${a.endsOn}T12:00:00`).toLocaleDateString("pt-BR")}` : " para sempre"}
                  {a.revokedAt ? <span className="faint"> · encerrado em {dt(a.revokedAt)}</span> : <span className="badge badge-green" style={{ marginLeft: 6 }}>vigente</span>}
                  <div className="faint" style={{ fontSize: 12 }}>{a.reason} · criado em {dt(a.createdAt)}</div>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </div>
  );
}
