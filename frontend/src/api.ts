export type HoldStatus = "ACTIVE" | "CONFIRMED" | "EXPIRED";
export type Strategy = "NAIVE" | "PESSIMISTIC_LOCK" | "OPTIMISTIC_VERSION";

export interface ItemSummary {
  id: number;
  name: string;
  totalStock: number;
  available: number;
  activeHolds: number;
  confirmedQty: number;
  expiredQty: number;
  orders: number;
}

export interface ItemDetails {
  id: number;
  name: string;
  totalStock: number;
  activeHolds: number;
  confirmedQty: number;
  available: number;
}

export interface Hold {
  id: number;
  itemId: number;
  userId: string;
  qty: number;
  status: HoldStatus;
  expiresAt: string;
  createdAt: string;
}

export interface InvariantViolation {
  rule: string;
  expected: string;
  actual: string;
  message: string;
}

export interface ItemInvariant {
  itemId: number;
  ok: boolean;
  violations: InvariantViolation[];
  warnings: string[];
}

export interface SimulationRequest {
  strategy: Strategy;
  threads: number;
  stock: number;
  rounds: number;
}

export interface SimulationResult {
  strategy: Strategy;
  threads: number;
  stock: number;
  successful: number;
  rejected: number;
  gaveUp: number;
  oversold: number;
  requestsPerSecond: number;
  p95Millis: number;
  invariantOk: boolean;
  itemId: number;
}

export interface BenchmarkResult {
  strategy: string;
  scenario: string;
  threads: number;
  requestsPerSecond: number;
  p50Millis: number;
  p95Millis: number;
  p99Millis: number;
  successfulHolds: number;
  soldOutRejections: number;
  optimisticGiveUps: number;
  errors: number;
  oversold: number;
  invariantPassed: boolean;
  invariantPasses: number;
}

const apiBaseUrl = (import.meta.env.VITE_API_URL || "http://localhost:8080").replace(/\/+$/, "");

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`${apiBaseUrl}${path}`, {
      ...init,
      headers: {
        Accept: "application/json",
        ...(init?.body ? { "Content-Type": "application/json" } : {}),
        ...init?.headers,
      },
    });
  } catch {
    throw new Error(`Could not connect to the API at ${apiBaseUrl}. Check that the backend is running.`);
  }

  if (!response.ok) {
    const body: unknown = await response.json().catch(() => undefined);
    const message =
      typeof body === "object" && body !== null && "message" in body && typeof body.message === "string"
        ? body.message
        : `Request failed (${response.status} ${response.statusText})`;
    throw new Error(message);
  }

  return response.json() as Promise<T>;
}

export const api = {
  getItems: () => request<ItemSummary[]>("/api/items"),
  createItem: (name: string, totalStock: number) =>
    request<{ id: number; name: string; totalStock: number }>("/api/items", {
      method: "POST",
      body: JSON.stringify({ name, totalStock }),
    }),
  getItem: (id: number) => request<ItemDetails>(`/api/items/${id}`),
  getHolds: (id: number) => request<Hold[]>(`/api/items/${id}/holds`),
  getInvariant: (id: number) => request<ItemInvariant>(`/api/items/${id}/invariant`),
  runSimulation: (input: SimulationRequest) =>
    request<SimulationResult>("/api/simulations", {
      method: "POST",
      body: JSON.stringify(input),
    }),
  getBenchmarkResults: () => request<BenchmarkResult[]>("/api/benchmark/results"),
};
