import { FormEvent, useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { api, ItemSummary } from "../api";
import { AsyncState } from "../components/AsyncState";

export function ItemsPage() {
  const [items, setItems] = useState<ItemSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [name, setName] = useState("");
  const [totalStock, setTotalStock] = useState("100");
  const [creating, setCreating] = useState(false);
  const [createError, setCreateError] = useState<string | null>(null);

  const refresh = useCallback(async () => {
    try {
      const data = await api.getItems();
      setItems(data);
      setError(null);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Could not load items.");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const initialLoad = window.setTimeout(() => void refresh(), 0);
    const timer = window.setInterval(() => void refresh(), 2000);
    return () => {
      window.clearTimeout(initialLoad);
      window.clearInterval(timer);
    };
  }, [refresh]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setCreating(true);
    setCreateError(null);
    try {
      await api.createItem(name.trim(), Number(totalStock));
      setName("");
      await refresh();
    } catch (reason) {
      setCreateError(reason instanceof Error ? reason.message : "Could not create item.");
    } finally {
      setCreating(false);
    }
  }

  return (
    <section>
      <div className="page-heading">
        <div>
          <p className="eyebrow">OVERVIEW</p>
          <h1>Items</h1>
          <p className="page-subtitle">Monitor inventory and the reservations consuming it.</p>
        </div>
        <div className="live-tag"><span className="live-dot" /> Live · refreshes every 2 seconds</div>
      </div>

      <div className="card create-card">
        <div className="card-heading">
          <div><h2>Create an item</h2><p>Add inventory to your catalog.</p></div>
          <span className="card-icon">+</span>
        </div>
        <form className="create-form" onSubmit={submit}>
          <label className="field field-name">
            <span>Item name</span>
            <input value={name} onChange={(event) => setName(event.target.value)} placeholder="e.g. Studio headphones" required maxLength={255} />
          </label>
          <label className="field field-stock">
            <span>Total stock</span>
            <input type="number" min="0" value={totalStock} onChange={(event) => setTotalStock(event.target.value)} required />
          </label>
          <button className="button button-primary transition hover:-translate-y-px focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-300" type="submit" disabled={creating}>
            {creating ? "Creating…" : "Create item"}
          </button>
        </form>
        {createError && <p className="inline-error" role="alert">{createError}</p>}
      </div>

      <div className="section-heading">
        <div><h2>Inventory</h2><span className="count-pill">{items.length}</span></div>
        <span className="muted">Stock balances update automatically</span>
      </div>
      {loading || error || items.length === 0 ? (
        <AsyncState loading={loading} error={error} empty={!loading && !error && items.length === 0} emptyMessage="No items yet. Create your first item above." />
      ) : (
        <div className="table-card">
          <div className="table-scroll">
            <table>
              <thead>
                <tr><th>ITEM</th><th>TOTAL</th><th>AVAILABLE</th><th>ACTIVE HOLDS</th><th>CONFIRMED</th><th>ORDERS</th><th /></tr>
              </thead>
              <tbody>
                {items.map((item) => (
                  <tr key={item.id}>
                    <td><Link className="item-link" to={`/items/${item.id}`}>{item.name}</Link><span className="item-id">ID {item.id}</span></td>
                    <td>{item.totalStock}</td>
                    <td><span className={item.available > 0 ? "stock-value" : "stock-value stock-empty"}>{item.available}</span></td>
                    <td>{item.activeHolds}</td>
                    <td>{item.confirmedQty}</td>
                    <td>{item.orders}</td>
                    <td><Link className="row-action" to={`/items/${item.id}`}>Details <span aria-hidden="true">→</span></Link></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </section>
  );
}
