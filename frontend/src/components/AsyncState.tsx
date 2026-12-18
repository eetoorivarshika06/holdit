interface AsyncStateProps {
  loading?: boolean;
  error?: string | null;
  empty?: boolean;
  emptyMessage?: string;
}

export function AsyncState({
  loading = false,
  error,
  empty = false,
  emptyMessage = "Nothing to show yet.",
}: AsyncStateProps) {
  if (loading) {
    return <div className="state-card"><span className="spinner" /> Loading data…</div>;
  }
  if (error) {
    return <div className="state-card state-error" role="alert">{error}</div>;
  }
  if (empty) {
    return <div className="state-card">{emptyMessage}</div>;
  }
  return null;
}
