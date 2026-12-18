import { useCallback, useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { api, Hold, ItemDetails, ItemInvariant } from "../api";
import { AsyncState } from "../components/AsyncState";

function formatDate(value: string) {
  return new Date(value).toLocaleString();
}

export function ItemDetailPage() {
  const { id: rawId } = useParams();
  const id = Number(rawId);
  const [item, setItem] = useState<ItemDetails | null>(null);
  const [holds, setHolds] = useState<Hold[]>([]);
  const [invariant, setInvariant] = useState<ItemInvariant | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const refresh = useCallback(async () => {
    if (!Number.isInteger(id) || id < 1) {
      setError("This item ID is not valid.");
      setLoading(false);
      return;
    }
    try {
      const [itemData, holdData, invariantData] = await Promise.all([
        api.getItem(id),
        api.getHolds(id),
        api.getInvariant(id),
      ]);
      setItem(itemData);
      setHolds(holdData);
      setInvariant(invariantData);
      setError(null);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Could not load item details.");
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    const initialLoad = window.setTimeout(() => void refresh(), 0);
    const timer = window.setInterval(() => void refresh(), 2000);
    return () => {
      window.clearTimeout(initialLoad);
      window.clearInterval(timer);
    };
  }, [refresh]);

  if (loading || error || !item || !invariant) {
    return (
      <section>
        <Link className="back-link" to="/">← Back to items</Link>
        <AsyncState loading={loading} error={error} />
      </section>
    );
  }

  return (
    <section>
      <Link className="back-link" to="/">← Back to items</Link>
      <div className="page-heading detail-heading">
        <div><p className="eyebrow">ITEM DETAILS · ID {item.id}</p><h1>{item.name}</h1><p className="page-subtitle">Live stock position and recent reservation activity.</p></div>
        <span className="live-tag"><span className="live-dot" /> Live</span>
      </div>

      <div className="metric-grid">
        <Metric label="Available" value={item.available} emphasis />
        <Metric label="Total stock" value={item.totalStock} />
        <Metric label="Active holds" value={item.activeHolds} />
        <Metric label="Confirmed qty" value={item.confirmedQty} />
      </div>

      <div className={`invariant-card ${invariant.ok ? "invariant-ok" : "invariant-failed"}`}>
        <span className="invariant-icon">{invariant.ok ? "✓" : "!"}</span>
        <div>
          <strong>{invariant.ok ? "Invariants healthy" : "Invariant violations detected"}</strong>
          {invariant.ok ? <p>Stock and reservation records are consistent.</p> : (
            <ul>{invariant.violations.map((violation, index) => <li key={`${violation.rule}-${index}`}><b>{violation.rule}:</b> {violation.message}</li>)}</ul>
          )}
          {invariant.warnings.length > 0 && <p className="invariant-warning">Warning: {invariant.warnings.join("; ")}</p>}
        </div>
      </div>

      <div className="section-heading">
        <div><h2>Recent holds</h2><span className="count-pill">{holds.length}</span></div>
        <span className="muted">Latest reservations for this item</span>
      </div>
      {holds.length === 0 ? <AsyncState empty emptyMessage="There are no holds for this item yet." /> : (
        <div className="table-card">
          <div className="table-scroll">
            <table>
              <thead><tr><th>HOLD</th><th>USER</th><th>QTY</th><th>STATUS</th><th>CREATED</th><th>EXPIRES</th></tr></thead>
              <tbody>{holds.map((hold) => (
                <tr key={hold.id}>
                  <td className="mono">#{hold.id}</td>
                  <td>{hold.userId}</td>
                  <td>{hold.qty}</td>
                  <td><span className={`status-badge status-${hold.status.toLowerCase()}`}>{hold.status}</span></td>
                  <td>{formatDate(hold.createdAt)}</td>
                  <td>{formatDate(hold.expiresAt)}</td>
                </tr>
              ))}</tbody>
            </table>
          </div>
        </div>
      )}
    </section>
  );
}

function Metric({ label, value, emphasis = false }: { label: string; value: number; emphasis?: boolean }) {
  return <div className={`metric-card${emphasis ? " metric-emphasis" : ""}`}><span>{label}</span><strong>{value.toLocaleString()}</strong></div>;
}
