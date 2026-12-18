import { useEffect, useState } from "react";
import { api, BenchmarkResult } from "../api";
import { AsyncState } from "../components/AsyncState";

export function BenchmarkPage() {
  const [results, setResults] = useState<BenchmarkResult[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.getBenchmarkResults()
      .then(setResults)
      .catch((reason: unknown) => setError(reason instanceof Error ? reason.message : "Could not load benchmark results."))
      .finally(() => setLoading(false));
  }, []);

  const maxRequests = Math.max(...results.map((result) => result.requestsPerSecond), 0);

  return (
    <section>
      <div className="page-heading">
        <div><p className="eyebrow">PERFORMANCE</p><h1>Benchmarks</h1><p className="page-subtitle">Measured throughput and latency across reservation strategies.</p></div>
        {results.length > 0 && <span className="environment-tag">POSTGRESQL 16</span>}
      </div>

      {loading || error || results.length === 0 ? (
        <AsyncState loading={loading} error={error} empty={!loading && !error && results.length === 0} emptyMessage="No benchmark results yet. Run the backend benchmark profile to publish results here." />
      ) : (
        <>
          <div className="card chart-card">
            <div className="card-heading"><div><h2>Requests per second</h2><p>Relative throughput across benchmark scenarios.</p></div><span className="chart-legend"><i /> Requests / second</span></div>
            <div className="bar-chart">
              {results.map((result, index) => {
                const width = maxRequests > 0 ? Math.max((result.requestsPerSecond / maxRequests) * 100, 1) : 0;
                return (
                  <div className="bar-row" key={`${result.strategy}-${result.scenario}-${index}`}>
                    <div className="bar-label"><b>{result.strategy.replaceAll("_", " ")}</b><span>{result.scenario} · {result.threads} threads</span></div>
                    <div className="bar-track"><div className={`bar-fill bar-${result.strategy.toLowerCase()}`} style={{ width: `${width}%` }} /></div>
                    <strong className="bar-value">{result.requestsPerSecond.toFixed(1)}</strong>
                  </div>
                );
              })}
            </div>
          </div>
          <div className="section-heading"><div><h2>Benchmark results</h2><span className="count-pill">{results.length}</span></div><span className="muted">Median values over measured runs</span></div>
          <div className="table-card">
            <div className="table-scroll">
              <table>
                <thead><tr><th>STRATEGY</th><th>SCENARIO</th><th>THREADS</th><th>REQ/S</th><th>P50 MS</th><th>P95 MS</th><th>P99 MS</th><th>SUCCESS</th><th>SOLD OUT</th><th>GAVE UP</th><th>ERRORS</th><th>OVERSOLD</th><th>INVARIANT</th></tr></thead>
                <tbody>{results.map((result, index) => (
                  <tr key={`${result.strategy}-${result.scenario}-${index}`}>
                    <td>{result.strategy.replaceAll("_", " ")}</td><td>{result.scenario}</td><td>{result.threads}</td>
                    <td>{result.requestsPerSecond.toFixed(1)}</td><td>{result.p50Millis.toFixed(1)}</td><td>{result.p95Millis.toFixed(1)}</td><td>{result.p99Millis.toFixed(1)}</td>
                    <td>{Math.round(result.successfulHolds)}</td><td>{Math.round(result.soldOutRejections)}</td><td>{Math.round(result.optimisticGiveUps)}</td><td>{Math.round(result.errors)}</td>
                    <td><span className={`result-badge ${result.oversold > 0 ? "result-bad" : "result-good"}`}>{Math.round(result.oversold)}</span></td>
                    <td><span className={`status-badge ${result.invariantPassed ? "status-confirmed" : "status-expired"}`}>{result.invariantPassed ? "PASS" : "FAIL"}</span></td>
                  </tr>
                ))}</tbody>
              </table>
            </div>
          </div>
        </>
      )}
    </section>
  );
}
