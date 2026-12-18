import { FormEvent, useState } from "react";
import { api, SimulationRequest, SimulationResult, Strategy } from "../api";
import { AsyncState } from "../components/AsyncState";

interface SimulationRun extends SimulationResult {
  runId: string;
  completedAt: string;
}

interface SimulationPageProps {
  history: SimulationRun[];
  onResult: (result: SimulationResult) => void;
}

const strategies: Strategy[] = ["NAIVE", "PESSIMISTIC_LOCK", "OPTIMISTIC_VERSION"];

export function SimulationPage({ history, onResult }: SimulationPageProps) {
  const [strategy, setStrategy] = useState<Strategy>("PESSIMISTIC_LOCK");
  const [threads, setThreads] = useState("200");
  const [stock, setStock] = useState("100");
  const [rounds, setRounds] = useState("1");
  const [running, setRunning] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setRunning(true);
    setError(null);
    const input: SimulationRequest = {
      strategy,
      threads: Number(threads),
      stock: Number(stock),
      rounds: Number(rounds),
    };
    try {
      const result = await api.runSimulation(input);
      onResult(result);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Simulation failed.");
    } finally {
      setRunning(false);
    }
  }

  return (
    <section>
      <div className="page-heading">
        <div><p className="eyebrow">LOAD LAB</p><h1>Simulations</h1><p className="page-subtitle">Compare reservation strategies under concurrent requests.</p></div>
      </div>

      <div className="simulation-layout">
        <div className="card simulation-form-card">
          <div className="card-heading"><div><h2>Configure a run</h2><p>Each run creates a fresh test item.</p></div><span className="card-icon">↗</span></div>
          <form onSubmit={submit} className="simulation-form">
            <label className="field">
              <span>Reservation strategy</span>
              <select value={strategy} onChange={(event) => setStrategy(event.target.value as Strategy)}>
                {strategies.map((value) => <option key={value} value={value}>{value.replaceAll("_", " ")}</option>)}
              </select>
            </label>
            <div className="form-grid">
              <label className="field"><span>Concurrent threads</span><input type="number" min="1" max="1000" value={threads} onChange={(event) => setThreads(event.target.value)} required /></label>
              <label className="field"><span>Stock</span><input type="number" min="1" value={stock} onChange={(event) => setStock(event.target.value)} required /></label>
            </div>
            <label className="field"><span>Rounds <small>(max 10)</small></span><input type="number" min="1" max="10" value={rounds} onChange={(event) => setRounds(event.target.value)} required /></label>
            <button type="submit" className="button button-primary button-wide transition hover:-translate-y-px focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-300" disabled={running}>
              {running ? <><span className="button-spinner" /> Running simulation…</> : "Run simulation"}
            </button>
          </form>
          {error && <div className="inline-error" role="alert">{error}</div>}
          <p className="form-note">Large thread counts may take a little while to complete.</p>
        </div>

        <div className="card simulation-info">
          <span className="info-symbol">i</span>
          <h3>What does this measure?</h3>
          <p>The simulation sends concurrent hold requests against a new item, then checks the final stock invariant.</p>
          <div className="info-stat"><span>Maximum threads</span><b>1,000</b></div>
          <div className="info-stat"><span>Maximum rounds</span><b>10</b></div>
        </div>
      </div>

      <div className="section-heading">
        <div><h2>Session history</h2><span className="count-pill">{history.length}</span></div>
        <span className="muted">Results stay until this page is refreshed</span>
      </div>
      {history.length === 0 ? <AsyncState empty emptyMessage="No simulation runs in this session. Configure a run above to get started." /> : (
        <div className="table-card">
          <div className="table-scroll">
            <table>
              <thead><tr><th>STRATEGY</th><th>THREADS</th><th>STOCK</th><th>SUCCESS</th><th>REJECTED</th><th>GAVE UP</th><th>REQ/S</th><th>P95 MS</th><th>OVERSOLD</th><th>INVARIANT</th></tr></thead>
              <tbody>{history.map((run) => (
                <tr key={run.runId}>
                  <td><span className="strategy-name">{run.strategy.replaceAll("_", " ")}</span><span className="item-id">{new Date(run.completedAt).toLocaleTimeString()}</span></td>
                  <td>{run.threads}</td><td>{run.stock}</td><td>{run.successful}</td><td>{run.rejected}</td><td>{run.gaveUp}</td>
                  <td>{run.requestsPerSecond.toFixed(1)}</td><td>{run.p95Millis.toFixed(1)}</td>
                  <td><span className={`result-badge ${run.oversold > 0 ? "result-bad" : "result-good"}`}>{run.oversold}</span></td>
                  <td><span className={`status-badge ${run.invariantOk ? "status-confirmed" : "status-expired"}`}>{run.invariantOk ? "PASS" : "FAIL"}</span></td>
                </tr>
              ))}</tbody>
            </table>
          </div>
        </div>
      )}
    </section>
  );
}

export type { SimulationRun };
