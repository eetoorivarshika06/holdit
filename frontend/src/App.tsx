import { useState } from "react";
import { Navigate, Route, Routes } from "react-router-dom";
import { SimulationResult } from "./api";
import { AppLayout } from "./components/AppLayout";
import { BenchmarkPage } from "./pages/BenchmarkPage";
import { ItemDetailPage } from "./pages/ItemDetailPage";
import { ItemsPage } from "./pages/ItemsPage";
import { SimulationPage, SimulationRun } from "./pages/SimulationPage";

export default function App() {
  const [history, setHistory] = useState<SimulationRun[]>([]);

  function addResult(result: SimulationResult) {
    setHistory((previous) => [{
      ...result,
      runId: crypto.randomUUID(),
      completedAt: new Date().toISOString(),
    }, ...previous]);
  }

  return (
    <Routes>
      <Route element={<AppLayout />}>
        <Route index element={<ItemsPage />} />
        <Route path="items/:id" element={<ItemDetailPage />} />
        <Route path="simulations" element={<SimulationPage history={history} onResult={addResult} />} />
        <Route path="benchmark" element={<BenchmarkPage />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Route>
    </Routes>
  );
}
