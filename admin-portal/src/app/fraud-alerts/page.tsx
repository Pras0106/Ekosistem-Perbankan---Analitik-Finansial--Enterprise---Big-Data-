"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { CheckCircle2, Lock, Play, RefreshCw, Search, ShieldX } from "lucide-react";
import {
  getFraudAlerts,
  runAnalyticsPipeline,
  updateAccountStatus,
  updateFraudAlertStatus,
} from "@/lib/api";
import { AlertStatus, FraudAlertResponse } from "@/types/banking";
import { AlertStatusBadge } from "@/components/StatusBadge";

const STATUS_FILTERS: Array<AlertStatus | "ALL"> = [
  "ALL",
  "OPEN",
  "INVESTIGATING",
  "RESOLVED",
  "FALSE_POSITIVE",
];

export default function FraudAlertsPage() {
  const [alerts, setAlerts] = useState<FraudAlertResponse[]>([]);
  const [statusFilter, setStatusFilter] = useState<AlertStatus | "ALL">("ALL");
  const [minRiskScore, setMinRiskScore] = useState<string>("");
  const [loading, setLoading] = useState<boolean>(true);
  const [scanning, setScanning] = useState<boolean>(false);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const loadAlerts = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const parsedMin =
        minRiskScore.trim() !== "" ? Number(minRiskScore) : undefined;
      const data = await getFraudAlerts({
        status: statusFilter === "ALL" ? undefined : statusFilter,
        min_risk_score:
          parsedMin !== undefined && !Number.isNaN(parsedMin)
            ? parsedMin
            : undefined,
      });
      setAlerts(data);
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Failed to fetch fraud alerts"
      );
    } finally {
      setLoading(false);
    }
  }, [statusFilter, minRiskScore]);

  useEffect(() => {
    void loadAlerts();
  }, [loadAlerts]);

  const handleScanAndRefresh = useCallback(async () => {
    setScanning(true);
    setFeedback(null);
    setError(null);
    try {
      const res = await runAnalyticsPipeline();
      setFeedback(
        `Fraud scan completed: ${res.processed_rows} entries analyzed, ${res.alerts_generated} alerts detected.`
      );
      await loadAlerts();
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Failed to run fraud scan"
      );
    } finally {
      setScanning(false);
    }
  }, [loadAlerts]);

  const hasScannedOnMount = useRef(false);

  useEffect(() => {
    if (hasScannedOnMount.current) return;
    hasScannedOnMount.current = true;
    let active = true;
    const initialScan = async () => {
      try {
        await runAnalyticsPipeline();
        if (active) {
          await loadAlerts();
        }
      } catch {
        // Initial loadAlerts() will surface connection errors if :8000 is down
      }
    };
    void initialScan();
    return () => {
      active = false;
    };
  }, [loadAlerts]);

  const handleUpdateAlertStatus = async (
    alertId: string,
    newStatus: AlertStatus
  ) => {
    setBusyId(alertId);
    setFeedback(null);
    setError(null);
    try {
      await updateFraudAlertStatus(alertId, newStatus);
      setFeedback(`Alert ${alertId} marked as ${newStatus}.`);
      await loadAlerts();
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Failed to update alert status"
      );
    } finally {
      setBusyId(null);
    }
  };

  const handleFreezeAccount = async (
    alertId: string,
    accountNumber: string
  ) => {
    setBusyId(alertId);
    setFeedback(null);
    setError(null);
    try {
      await updateAccountStatus(accountNumber, "FROZEN");
      await updateFraudAlertStatus(alertId, "INVESTIGATING");
      setFeedback(
        `Account ${accountNumber} has been FROZEN in Core Banking (:8080) and alert set to INVESTIGATING.`
      );
      await loadAlerts();
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Failed to freeze account"
      );
    } finally {
      setBusyId(null);
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">
            Fraud Investigation Center
          </h1>
          <p className="text-sm text-slate-500">
            Review statistical anomalies, update audit disposition, or freeze
            compromised accounts directly in Core Banking
          </p>
        </div>

        <div className="flex items-center gap-2.5">
          <button
            onClick={() => void loadAlerts()}
            disabled={loading || scanning}
            className="inline-flex items-center gap-2 px-3.5 py-2 rounded-lg border border-slate-300 bg-white text-sm font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50"
          >
            <RefreshCw className={`h-4 w-4 ${loading ? "animate-spin" : ""}`} />
            Refresh
          </button>
          <button
            onClick={() => void handleScanAndRefresh()}
            disabled={scanning || loading}
            className="inline-flex items-center gap-2 px-4 py-2 rounded-lg bg-emerald-600 text-sm font-medium text-white hover:bg-emerald-700 disabled:opacity-50"
          >
            <Play className="h-4 w-4" />
            {scanning ? "Scanning..." : "Run Fraud Scan"}
          </button>
        </div>
      </div>

      <div className="rounded-xl bg-white border border-slate-200 p-4 flex flex-wrap items-center gap-4 shadow-sm">
        <div className="flex items-center gap-2">
          <span className="text-xs font-semibold uppercase text-slate-500">
            Status:
          </span>
          <div className="flex flex-wrap gap-1.5">
            {STATUS_FILTERS.map((st) => (
              <button
                key={st}
                onClick={() => setStatusFilter(st)}
                className={`px-3 py-1.5 rounded-lg text-xs font-medium transition-colors ${
                  statusFilter === st
                    ? "bg-slate-900 text-white"
                    : "bg-slate-100 text-slate-700 hover:bg-slate-200"
                }`}
              >
                {st}
              </button>
            ))}
          </div>
        </div>

        <div className="flex items-center gap-2 ml-auto">
          <Search className="h-4 w-4 text-slate-400" />
          <input
            type="number"
            min={0}
            max={100}
            placeholder="Min Risk Score (0-100)"
            value={minRiskScore}
            onChange={(e) => setMinRiskScore(e.target.value)}
            className="w-48 px-3 py-1.5 rounded-lg border border-slate-300 text-sm focus:outline-none focus:ring-2 focus:ring-emerald-500"
          />
        </div>
      </div>

      {feedback && (
        <div className="rounded-lg bg-emerald-50 border border-emerald-200 px-4 py-3 text-sm text-emerald-800">
          {feedback}
        </div>
      )}
      {error && (
        <div className="rounded-lg bg-rose-50 border border-rose-200 px-4 py-3 text-sm text-rose-800">
          {error}
        </div>
      )}

      <div className="rounded-xl bg-white border border-slate-200 shadow-sm overflow-x-auto">
        <table className="w-full text-sm text-left">
          <thead className="text-xs uppercase text-slate-500 bg-slate-50 border-b border-slate-200">
            <tr>
              <th className="py-3.5 px-4">Account Number</th>
              <th className="py-3.5 px-4">Transaction ID</th>
              <th className="py-3.5 px-4">Risk Score</th>
              <th className="py-3.5 px-4">Anomaly Reason</th>
              <th className="py-3.5 px-4">Status</th>
              <th className="py-3.5 px-4 text-right">Auditor Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {alerts.map((alert) => {
              const isBusy = busyId === alert.id;
              return (
                <tr key={alert.id} className="hover:bg-slate-50">
                  <td className="py-3.5 px-4 font-mono font-semibold text-slate-900">
                    {alert.account_number}
                  </td>
                  <td className="py-3.5 px-4 font-mono text-xs text-slate-600">
                    {alert.transaction_id}
                  </td>
                  <td className="py-3.5 px-4">
                    <span
                      className={`font-bold ${
                        alert.risk_score >= 75
                          ? "text-rose-600"
                          : "text-amber-600"
                      }`}
                    >
                      {alert.risk_score.toFixed(2)}
                    </span>
                  </td>
                  <td className="py-3.5 px-4 text-slate-700 max-w-md">
                    {alert.anomaly_reason}
                  </td>
                  <td className="py-3.5 px-4">
                    <AlertStatusBadge status={alert.status} />
                  </td>
                  <td className="py-3.5 px-4">
                    <div className="flex items-center justify-end gap-2">
                      <button
                        disabled={isBusy}
                        onClick={() =>
                          void handleUpdateAlertStatus(alert.id, "RESOLVED")
                        }
                        className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md bg-emerald-50 text-emerald-700 hover:bg-emerald-100 text-xs font-medium disabled:opacity-50"
                      >
                        <CheckCircle2 className="h-3.5 w-3.5" />
                        Resolve
                      </button>
                      <button
                        disabled={isBusy}
                        onClick={() =>
                          void handleUpdateAlertStatus(
                            alert.id,
                            "FALSE_POSITIVE"
                          )
                        }
                        className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md bg-slate-100 text-slate-700 hover:bg-slate-200 text-xs font-medium disabled:opacity-50"
                      >
                        <ShieldX className="h-3.5 w-3.5" />
                        False Positive
                      </button>
                      <button
                        disabled={isBusy}
                        onClick={() =>
                          void handleFreezeAccount(
                            alert.id,
                            alert.account_number
                          )
                        }
                        className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md bg-rose-600 text-white hover:bg-rose-700 text-xs font-medium disabled:opacity-50"
                      >
                        <Lock className="h-3.5 w-3.5" />
                        Freeze Account
                      </button>
                    </div>
                  </td>
                </tr>
              );
            })}
            {alerts.length === 0 && (
              <tr>
                <td colSpan={6} className="py-8 text-center text-slate-500">
                  No fraud alerts match the current filter.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}
