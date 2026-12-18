import { NavLink, Outlet } from "react-router-dom";

const links = [
  { to: "/", label: "Items", end: true },
  { to: "/simulations", label: "Simulations" },
  { to: "/benchmark", label: "Benchmark" },
];

export function AppLayout() {
  return (
    <div className="app-shell">
      <aside className="sidebar">
        <NavLink className="brand" to="/" aria-label="HoldIt home">
          <span className="brand-mark">H</span>
          <span>holdit<span className="brand-dot">.</span></span>
        </NavLink>
        <p className="nav-caption">WORKSPACE</p>
        <nav className="main-nav" aria-label="Main navigation">
          {links.map(({ to, label, end }) => (
            <NavLink key={to} to={to} end={end} className={({ isActive }) => `nav-link${isActive ? " active" : ""}`}>
              <span className="nav-indicator" />
              {label}
            </NavLink>
          ))}
        </nav>
        <div className="sidebar-footer">
          <span className="connection-dot" />
          Local API
        </div>
      </aside>
      <main className="main-content">
        <header className="topbar">
          <span className="topbar-label">Inventory &amp; reservations</span>
          <span className="environment-tag">DEVELOPMENT</span>
        </header>
        <div className="page-wrap"><Outlet /></div>
      </main>
    </div>
  );
}
