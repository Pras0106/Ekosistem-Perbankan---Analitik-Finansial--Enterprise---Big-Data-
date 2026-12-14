"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import {
  AlertTriangle,
  ArrowRight,
  BarChart3,
  Play,
  RefreshCw,
  ShieldAlert,
  TrendingUp,
} from "lucide-react";
import {
  getDailyCashflow,
  getFraudAlerts,
  runAnalyticsPipeline,
} from "@/lib/api";
import { CashflowSummaryItem, FraudAlertResponse } from "@/types/banking";
import { KpiCard } from "@/components/KpiCard";
import { CashflowChart } from "@/components/CashflowChart";
import { AlertStatusBadge } from "@/components/StatusBadge";

export default function ExecutiveDashboardPage() {
  const [cashflow, setCashflow] = useState<CashflowSummaryItem[]>([]);
  const [alerts, setAlerts] = useState<FraudAlertResponse[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [runningPipeline, setRunningPipeline] = useState<boolean>(false);
  const [banner, setBanner] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const loadData = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [cf, al] = await Promise.all([
        getDailyCashflow(),
        getFraudAlerts(),
      ]);
      setCashflow(cf);
      setAlerts(al);
    } catch (err) {
      setError(
        err instanceof Error
          ? err.message
          : "Failed to load analytics data from FastAPI (:8000)"
      );
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const handleRunPipeline = async () => {
    setRunningPipeline(true);
    setBanner(null);
    setError(null);
    try {
      const res = await runAnalyticsPipeline();
      setBanner(
        `Pipeline executed: ${res.processed_rows} rows analyzed, ${res.cashflow_days_updated} cashflow summaries updated, ${res.alerts_generated} alerts generated.`
      );
      await loadData();
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Failed to execute pipeline"
      );
    } finally {
      setRunningPipeline(false);
    }
  };

  const totalVolumeIdr = cashflow.reduce(
    (acc, item) => acc + item.total_volume_idr,
    0
  );
  const totalTxCount = cashflow.reduce(
    (acc, item) => acc + item.transaction_count,
    0
  );
  const activeAlerts = alerts.filter(
    (a) => a.status === "OPEN" || a.status === "INVESTIGATING"
  );
  const avgRiskScore =
    activeAlerts.length > 0
      ? activeAlerts.reduce((acc, a) => acc + a.risk_score, 0) /
        activeAlerts.length
      : 0;

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">
            Executive Cashflow &amp; Risk Dashboard
          </h1>
          <p className="text-sm text-slate-500">
            Real-time overview of customer ledger cashflow and statistical fraud
            detection
          </p>
        </div>

        <div className="flex items-center gap-3">
          <button
            onClick={() => void loadData()}
            disabled={loading}
            className="inline-flex items-center gap-2 px-3.5 py-2 rounded-lg border border-slate-300 bg-white text-sm font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50"
          >
            <RefreshCw className={`h-4 w-4 ${loading ? "animate-spin" : ""}`} />
            Refresh
          </button>
          <button
            onClick={() => void handleRunPipeline()}
            disabled={runningPipeline}
            className="inline-flex items-center gap-2 px-4 py-2 rounded-lg bg-emerald-600 text-sm font-medium text-white hover:bg-emerald-700 disabled:opacity-50"
          >
            <Play className="h-4 w-4" />
            {runningPipeline ? "Running Pandas Engine..." : "Run Analytics Pipeline"}
          </button>
        </div>
      </div>

      {banner && (
        <div className="rounded-lg bg-emerald-50 border border-emerald-200 px-4 py-3 text-sm text-emerald-800">
          {banner}
        </div>
      )}
      {error && (
        <div className="rounded-lg bg-rose-50 border border-rose-200 px-4 py-3 text-sm text-rose-800">
          {error}
        </div>
      )}

      <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-4 gap-5">
        <KpiCard
          title="Total Volume (IDR Eq.)"
          value={`Rp ${new Intl.NumberFormat("en-US", {
            maximumFractionDigits: 0,
          }).format(totalVolumeIdr)}`}
          subtitle="Normalized across all currencies"
          icon={TrendingUp}
          accentClass="text-emerald-600 bg-emerald-50"
        />
        <KpiCard
          title="Transactions Analyzed"
          value={totalTxCount.toLocaleString()}
          subtitle="Completed customer ledger entries"
          icon={BarChart3}
          accentClass="text-sky-600 bg-sky-50"
        />
        <KpiCard
          title="Active Fraud Alerts"
          value={String(activeAlerts.length)}
          subtitle="OPEN or INVESTIGATING status"
          icon={ShieldAlert}
          accentClass="text-rose-600 bg-rose-50"
        />
        <KpiCard
          title="Avg Active Risk Score"
          value={`${avgRiskScore.toFixed(1)} / 100`}
          subtitle={avgRiskScore >= 70 ? "Elevated risk level" : "Nominal risk level"}
          icon={AlertTriangle}
          accentClass="text-amber-600 bg-amber-50"
        />
      </div>

      <section className="rounded-xl bg-white border border-slate-200 p-6 shadow-sm">
        <div className="mb-4">
          <h2 className="text-lg font-semibold text-slate-900">
            Daily Cashflow (Credit vs Debit)
          </h2>
          <p className="text-xs text-slate-500">
            Aggregated by Spark + Pandas from immutable double-entry ledger
          </p>
        </div>
        <CashflowChart data={cashflow} />
      </section>

      <section className="rounded-xl bg-white border border-slate-200 p-6 shadow-sm">
        <div className="flex items-center justify-between mb-4">
          <div>
            <h2 className="text-lg font-semibold text-slate-900">
              Recent Fraud Alerts
            </h2>
            <p className="text-xs text-slate-500">
              Flagged by Modified Z-Score, IQR Outlier, or 1-Hour Velocity checks
            </p>
          </div>
          <Link
            href="/fraud-alerts"
            className="inline-flex items-center gap-1.5 text-sm font-medium text-emerald-600 hover:text-emerald-700"
          >
            Open Investigation Center <ArrowRight className="h-4 w-4" />
          </Link>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-sm text-left">
            <thead className="text-xs uppercase text-slate-500 border-b border-slate-200">
              <tr>
                <th className="py-3 pr-4">Account</th>
                <th className="py-3 pr-4">Transaction ID</th>
                <th className="py-3 pr-4">Risk Score</th>
                <th className="py-3 pr-4">Reason</th>
                <th className="py-3">Status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {alerts.slice(0, 5).map((alert) => (
                <tr key={alert.id} className="hover:bg-slate-50">
                  <td className="py-3 pr-4 font-mono font-medium text-slate-900">
                    {alert.account_number}
                  </td>
                  <td className="py-3 pr-4 font-mono text-xs text-slate-600">
                    {alert.transaction_id}
                  </td>
                  <td className="py-3 pr-4 font-semibold text-rose-600">
                    {alert.risk_score.toFixed(2)}
                  </td>
                  <td className="py-3 pr-4 text-slate-700">
                    {alert.anomaly_reason}
                  </td>
                  <td className="py-3">
                    <AlertStatusBadge status={alert.status} />
                  </td>
                </tr>
              ))}
              {alerts.length === 0 && (
                <tr>
                  <td colSpan={5} className="py-6 text-center text-slate-500">
                    No fraud alerts detected.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}
