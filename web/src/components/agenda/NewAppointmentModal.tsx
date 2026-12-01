// Novo agendamento a partir de um horário vazio da grade: barbeiro, data e hora já vêm do clique.
// O cliente é buscado na base (nome ou telefone) ou cadastrado na hora pelo telefone.
//
// Atalhos (passo 2b): escolhido o cliente, aparece o último atendimento dele com "Repetir" (serviço
// e barbeiro de antes) e o aviso se ele já tem horário marcado; e embaixo da data, os horários
// livres do barbeiro no dia como botões — se o dia está cheio, os próximos livres em outros dias.
// Tudo é sugestão: gravar continua no backend, que confere o horário de novo.
import { useEffect, useState } from "react";
import { Modal, Switch } from "../Modal";
import { FormError } from "../FormError";
import { api, ApiError } from "../../api/client";
import { useApi } from "../../lib/useApi";
import { phoneBr } from "../../lib/agenda";
import type { AgendaPro, Customer, PageMeta, ServiceOffering } from "../../api/types";

interface LastVisit {
  service: string | null;
  serviceId: string | null;
  professionalId: string | null;
  professionalName: string | null;
  date: string | null;
  upcomingDate: string | null;
  upcomingTime: string | null;
  upcomingService: string | null;
}

interface Suggestions {
  date: string;
  durationMinutes: number;
  free: string[];
  next: { date: string; time: string }[];
}

/** "2026-12-03" → "qua 03/12" (ou "hoje"/"amanhã"). */
function shortDay(iso: string): string {
  const [y, m, d] = iso.split("-").map(Number);
  const day = new Date(y, m - 1, d);
  const now = new Date();
  const diff = Math.round((day.getTime() - new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime()) / 86400000);
  if (diff === 0) return "hoje";
  if (diff === 1) return "amanhã";
  const w = new Intl.DateTimeFormat("pt-BR", { weekday: "short" }).format(day).replace(".", "");
  return `${w} ${String(d).padStart(2, "0")}/${String(m).padStart(2, "0")}`;
}

export interface NewSlot {
  date: string;
  time: string;
  professionalId: string;
}

export function NewAppointmentModal({
  slot,
  pros,
  onClose,
  onCreated,
}: {
  slot: NewSlot;
  pros: AgendaPro[];
  onClose: () => void;
  onCreated: () => void;
}) {
  const services = useApi<ServiceOffering[]>(() => api.get("/api/admin/services"), []);
  const [query, setQuery] = useState("");
  const [results, setResults] = useState<Customer[]>([]);
  const [name, setName] = useState("");
  const [phone, setPhone] = useState("");
  const [serviceId, setServiceId] = useState("");
  const [professionalId, setProfessionalId] = useState(slot.professionalId);
  const [date, setDate] = useState(slot.date);
  const [time, setTime] = useState(slot.time);
  const [notify, setNotify] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [last, setLast] = useState<LastVisit | null>(null);
  const [sugg, setSugg] = useState<Suggestions | null>(null);

  const activePros = pros.filter((p) => p.active);
  const activeServices = (services.data ?? []).filter((s) => s.active);

  useEffect(() => {
    if (!serviceId && activeServices.length > 0) setServiceId(activeServices[0].id);
  }, [activeServices, serviceId]);

  // Busca na base com uma pausa curta entre teclas — não dispara uma requisição por letra.
  useEffect(() => {
    const q = query.trim();
    if (q.length < 2) {
      setResults([]);
      return;
    }
    let alive = true;
    const t = setTimeout(() => {
      api
        .get<PageMeta<Customer>>(`/api/admin/customers?q=${encodeURIComponent(q)}&size=5`)
        .then((page) => alive && setResults(page.items))
        .catch(() => alive && setResults([]));
    }, 250);
    return () => {
      alive = false;
      clearTimeout(t);
    };
  }, [query]);

  // Último atendimento e próximo horário do telefone (digitado ou escolhido na busca).
  const phoneDigits = phone.replace(/\D/g, "");
  useEffect(() => {
    if (phoneDigits.length < 10) {
      setLast(null);
      return;
    }
    let alive = true;
    const t = setTimeout(() => {
      api
        .get<LastVisit | undefined>(`/api/admin/agenda/last-visit?phone=${encodeURIComponent(phoneDigits)}`)
        .then((v) => alive && setLast(v ?? null))
        .catch(() => alive && setLast(null));
    }, 250);
    return () => {
      alive = false;
      clearTimeout(t);
    };
  }, [phoneDigits]);

  // Horários livres do barbeiro no dia, pela duração do serviço.
  useEffect(() => {
    if (!serviceId || !professionalId || !date) {
      setSugg(null);
      return;
    }
    let alive = true;
    const qs = new URLSearchParams({ serviceId, professionalId, date });
    api
      .get<Suggestions>(`/api/admin/agenda/suggestions?${qs}`)
      .then((r) => alive && setSugg(r))
      .catch(() => alive && setSugg(null));
    return () => {
      alive = false;
    };
  }, [serviceId, professionalId, date]);

  const lastProActive = !!last?.professionalId && activePros.some((p) => p.id === last.professionalId);
  const canRepeat = !!last?.serviceId && activeServices.some((s) => s.id === last.serviceId);
  const repeat = () => {
    if (!last) return;
    if (last.serviceId) setServiceId(last.serviceId);
    if (lastProActive && last.professionalId) setProfessionalId(last.professionalId);
  };
  const isRepeated = canRepeat && serviceId === last?.serviceId && (!lastProActive || professionalId === last?.professionalId);
  const hhmm = time.slice(0, 5);
  const timeIsFree = !sugg || sugg.free.includes(hhmm);
  const proName = activePros.find((p) => p.id === professionalId)?.name ?? "o barbeiro";

  const pick = (c: Customer) => {
    setName(c.name ?? "");
    setPhone(c.phone);
    setQuery("");
    setResults([]);
  };

  const save = async () => {
    setSaving(true);
    setError(null);
    try {
      await api.post("/api/admin/agenda/appointments", {
        customerName: name.trim(),
        customerPhone: phone,
        serviceId: serviceId || null,
        professionalId,
        date,
        time,
        notifyCustomer: notify,
      });
      onCreated();
    } catch (e) {
      setError(e instanceof ApiError ? e.message : "Erro ao agendar.");
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      title="Novo agendamento"
      onClose={onClose}
      footer={
        <>
          <button className="btn btn-ghost" onClick={onClose} disabled={saving}>Cancelar</button>
          <button
            className="btn btn-primary"
            onClick={save}
            disabled={saving || !name.trim() || !phone.trim() || !serviceId}
          >
            {saving ? "Agendando…" : "Agendar"}
          </button>
        </>
      }
    >
      <div className="stack">
        <div className="field">
          <label>
            Buscar cliente
            <input
              className="input"
              value={query}
              placeholder="nome ou telefone de quem já é cliente"
              onChange={(e) => setQuery(e.target.value)}
              autoComplete="off"
            />
          </label>
          {results.length > 0 && (
            <ul className="ag-results" aria-label="Clientes encontrados">
              {results.map((c) => (
                <li key={c.id}>
                  <button type="button" className="ag-result" onClick={() => pick(c)}>
                    <span>{c.name || "Sem nome"}</span>
                    <span className="mono muted">{phoneBr(c.phone)}</span>
                    {c.planName && <span className="badge badge-plan">💎 {c.planName}</span>}
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>

        {last && (last.upcomingDate || last.service) && (
          <div className="ag-last" role="status">
            {last.upcomingDate && (
              <p className="ag-last-warn">
                Já tem horário marcado: <b>{shortDay(last.upcomingDate)} às {last.upcomingTime}</b>
                {last.upcomingService ? ` (${last.upcomingService})` : ""}.
              </p>
            )}
            {last.service && (
              <div className="ag-last-row">
                <span>
                  Último: <b>{last.service}</b>
                  {last.professionalName ? ` com ${last.professionalName}` : ""}
                  {last.date ? ` · ${shortDay(last.date)}` : ""}
                </span>
                {canRepeat ? (
                  <button type="button" className="btn btn-ghost btn-sm" onClick={repeat} disabled={isRepeated}>
                    {isRepeated ? "✓ Repetido" : "Repetir"}
                  </button>
                ) : (
                  <span className="faint" style={{ fontSize: 12.5 }}>serviço fora do catálogo</span>
                )}
              </div>
            )}
          </div>
        )}

        <div className="ag-grid2">
          <div className="field">
            <label>
              Nome
              <input className="input" value={name} onChange={(e) => setName(e.target.value)} placeholder="ex.: João Souza" />
            </label>
          </div>
          <div className="field">
            <label>
              WhatsApp
              <input
                className="input"
                value={phone}
                inputMode="tel"
                onChange={(e) => setPhone(e.target.value)}
                placeholder="(11) 99999-0000"
              />
            </label>
          </div>
        </div>

        <div className="field">
          <label>
            Serviço
            <select className="input" value={serviceId} onChange={(e) => setServiceId(e.target.value)}>
              {services.loading && <option value="">Carregando…</option>}
              {activeServices.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name} · {s.durationMinutes} min
                </option>
              ))}
            </select>
          </label>
          {services.error && <span className="error">Não foi possível carregar os serviços ({services.error}).</span>}
        </div>

        <div className="ag-grid3">
          <div className="field">
            <label>
              Barbeiro
              <select className="input" value={professionalId} onChange={(e) => setProfessionalId(e.target.value)}>
                {activePros.map((p) => (
                  <option key={p.id} value={p.id}>{p.name}</option>
                ))}
              </select>
            </label>
          </div>
          <div className="field">
            <label>
              Data
              <input className="input" type="date" value={date} onChange={(e) => setDate(e.target.value)} />
            </label>
          </div>
          <div className="field">
            <label>
              Horário
              <input className="input" type="time" step={1800} value={time} onChange={(e) => setTime(e.target.value)} />
            </label>
          </div>
        </div>

        {sugg && (
          <div className="ag-free">
            {sugg.free.length > 0 ? (
              <>
                <p className="ag-free-title">
                  Livres com {proName} · {shortDay(sugg.date)} · {sugg.durationMinutes} min
                </p>
                <div className="ag-free-list" role="radiogroup" aria-label="Horários livres">
                  {sugg.free.map((t) => (
                    <button
                      type="button"
                      key={t}
                      role="radio"
                      aria-checked={hhmm === t}
                      className={`chip-btn ${hhmm === t ? "active" : ""}`}
                      onClick={() => setTime(t)}
                    >
                      {t}
                    </button>
                  ))}
                </div>
                {!timeIsFree && (
                  <p className="ag-free-warn">
                    {hhmm} não aparece livre para {proName}. Escolha um horário acima, senão o agendamento pode ser recusado.
                  </p>
                )}
              </>
            ) : (
              <>
                <p className="ag-free-warn">Nenhum horário livre com {proName} em {shortDay(sugg.date)}.</p>
                {sugg.next.length > 0 && (
                  <>
                    <p className="ag-free-title">Próximos livres</p>
                    <div className="ag-free-list" aria-label="Próximos horários livres">
                      {sugg.next.map((n) => (
                        <button
                          type="button"
                          key={`${n.date} ${n.time}`}
                          className="chip-btn"
                          onClick={() => {
                            setDate(n.date);
                            setTime(n.time);
                          }}
                        >
                          {shortDay(n.date)} {n.time}
                        </button>
                      ))}
                    </div>
                  </>
                )}
              </>
            )}
          </div>
        )}

        <Switch checked={notify} onChange={setNotify} label="Confirmar para o cliente pelo WhatsApp" />
        <FormError>{error}</FormError>
      </div>
    </Modal>
  );
}
