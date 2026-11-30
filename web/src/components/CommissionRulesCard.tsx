// Regras de comissão (V61): como o atendimento coberto pelo clube paga o barbeiro e se a taxa da
// maquininha sai da base. Fica na tela de Comissões; só o dono vê (a rota já é só do dono).
import { useEffect, useState } from "react";
import { api, ApiError } from "../api/client";
import type { CommissionRules } from "../api/types";
import { useApi } from "../lib/useApi";
import { useToast } from "./Toast";
import { Switch } from "./Modal";
import { Link } from "react-router";

const MODES: { id: CommissionRules["clubMode"]; title: string; text: string }[] = [
  {
    id: "TABELA",
    title: "Como avulso",
    text: "O corte do assinante paga o % normal sobre o preço de tabela, como se ele tivesse pago o corte. Simples, mas num clube ilimitado a comissão pode passar do que o assinante pagou.",
  },
  {
    id: "POTE",
    title: "Pote do clube",
    text: "Uma parte do que o clube rendeu no período vira um pote, dividido entre os barbeiros conforme os atendimentos de assinante que cada um fez.",
  },
  {
    id: "FIXO",
    title: "Valor fixo por atendimento",
    text: "Cada atendimento coberto pelo plano paga um valor fixo ao barbeiro, não importa o serviço.",
  },
];

/** "30,5" → 30.5 */
const num = (v: string) => Number(v.replace(",", "."));

export function CommissionRulesCard({ onSaved }: { onSaved: () => void }) {
  const { data, reload } = useApi<CommissionRules>(() => api.get("/api/admin/commission-rules"), []);
  const toast = useToast();
  const [open, setOpen] = useState(false);
  const [f, setF] = useState<{ clubMode: CommissionRules["clubMode"]; pot: string; split: CommissionRules["potSplit"]; fixed: string; fee: boolean } | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (data) {
      setF({
        clubMode: data.clubMode, pot: String(data.potPercent).replace(".", ","), split: data.potSplit,
        fixed: Number(data.fixedAmount).toFixed(2).replace(".", ","), fee: data.deductCardFee,
      });
    }
  }, [data]);

  if (!data || !f) return null;

  const summary =
    data.clubMode === "POTE"
      ? `Clube: pote de ${String(data.potPercent).replace(".", ",")}% dividido por ${data.potSplit === "VALOR" ? "valor" : "quantidade"}`
      : data.clubMode === "FIXO"
        ? `Clube: R$ ${Number(data.fixedAmount).toFixed(2).replace(".", ",")} por atendimento`
        : "Clube: como avulso";

  const save = async () => {
    const pot = num(f.pot);
    const fixed = num(f.fixed);
    if (f.clubMode === "POTE" && !(pot >= 0 && pot <= 100)) return toast.error("O pote vai de 0 a 100%.");
    if (f.clubMode === "FIXO" && !(fixed >= 0)) return toast.error("Informe o valor fixo.");
    setBusy(true);
    try {
      await api.put("/api/admin/commission-rules", {
        clubMode: f.clubMode, potPercent: Number.isFinite(pot) ? pot : data.potPercent, potSplit: f.split,
        fixedAmount: Number.isFinite(fixed) ? fixed : data.fixedAmount, deductCardFee: f.fee,
      });
      toast.success("Regras de comissão salvas. Os valores acima já usam as regras novas.");
      reload();
      onSaved();
      setOpen(false);
    } catch (e) {
      toast.error(e instanceof ApiError ? e.message : "Não foi possível salvar.");
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="card rules-card">
      <div className="card-head">
        <div>
          <h3>Regras de comissão</h3>
          <p className="muted" style={{ margin: "2px 0 0", fontSize: 13.5 }}>
            {summary} · taxa da maquininha {data.deductCardFee ? "descontada" : "não descontada"}
          </p>
        </div>
        <button className="btn btn-ghost btn-sm" onClick={() => setOpen(!open)} aria-expanded={open}>
          {open ? "Fechar" : "Ajustar"}
        </button>
      </div>

      {open && (
        <div className="card-pad stack" style={{ gap: 18 }}>
          <fieldset className="rules-modes">
            <legend>Atendimento coberto pelo clube</legend>
            {MODES.map((m) => (
              <label key={m.id} className={`rules-mode ${f.clubMode === m.id ? "active" : ""}`}>
                <input type="radio" name="clubMode" checked={f.clubMode === m.id} onChange={() => setF({ ...f, clubMode: m.id })} />
                <span>
                  <b>{m.title}</b>
                  <small>{m.text}</small>
                </span>
              </label>
            ))}
          </fieldset>

          {f.clubMode === "POTE" && (
            <div className="rules-row">
              <label className="field">
                <span className="field-label">Quanto do clube vira pote (%)</span>
                <input className="input" inputMode="decimal" value={f.pot} onChange={(e) => setF({ ...f, pot: e.target.value })} style={{ maxWidth: 140 }} />
              </label>
              <label className="field">
                <span className="field-label">Dividido por</span>
                <select className="input" value={f.split} onChange={(e) => setF({ ...f, split: e.target.value as CommissionRules["potSplit"] })}>
                  <option value="VALOR">valor de tabela (corte + barba pesa mais que só corte)</option>
                  <option value="QUANTIDADE">quantidade (cada atendimento conta igual)</option>
                </select>
              </label>
              <p className="faint" style={{ margin: 0, fontSize: 13 }}>
                Exemplo: o clube rendeu R$ 10.000 no mês e o pote é 30% → R$ 3.000 divididos entre os barbeiros. Por enquanto
                a base é a receita prevista do clube (assinantes × preço do plano); quando a cobrança automática entrar, passa a
                ser o que foi pago de verdade.
              </p>
            </div>
          )}
          {f.clubMode === "FIXO" && (
            <label className="field">
              <span className="field-label">Valor por atendimento coberto (R$)</span>
              <input className="input" inputMode="decimal" value={f.fixed} onChange={(e) => setF({ ...f, fixed: e.target.value })} style={{ maxWidth: 160 }} />
            </label>
          )}
          {f.clubMode !== "TABELA" && (
            <p className="muted" style={{ margin: 0, fontSize: 13.5 }}>
              O que o plano <b>não</b> cobre (o extra do assinante, ex.: plano só de corte e ele fez barba) continua pagando o %
              normal do serviço ou do barbeiro.
            </p>
          )}

          <div className="stack" style={{ gap: 6 }}>
            <Switch checked={f.fee} onChange={(v) => setF({ ...f, fee: v })} label="Descontar a taxa da maquininha da comissão" />
            <p className="faint" style={{ margin: 0, fontSize: 13 }}>
              A comissão passa a ser calculada sobre o valor que sobra depois da taxa da forma de pagamento (débito, crédito,
              PIX). As taxas ficam em <Link to="/expenses">Despesas e DRE → Taxas da maquininha</Link>. Pagamento dividido usa a
              taxa de cada parte.
            </p>
          </div>

          <p className="faint" style={{ margin: 0, fontSize: 13 }}>
            Comissão de cada produto (% do barbeiro, % próprio ou não paga) fica na tela <Link to="/products">Produtos</Link>.
          </p>

          <div className="row" style={{ gap: 8 }}>
            <button className="btn btn-primary" disabled={busy} onClick={save}>{busy ? "Salvando…" : "Salvar regras"}</button>
            <button className="btn btn-ghost" disabled={busy} onClick={() => setOpen(false)}>Cancelar</button>
          </div>
        </div>
      )}
    </div>
  );
}
