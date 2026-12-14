"use client";

import { FormEvent, useCallback, useEffect, useState } from "react";
import {
  ArrowLeftRight,
  ArrowDownToLine,
  PlusCircle,
  Search,
  Lock,
  Unlock,
  RefreshCw,
  Users,
} from "lucide-react";
import {
  createCustomerAccount,
  depositFunds,
  getAccount,
  getAccountStatement,
  listAccounts,
  transferFunds,
  updateAccountStatus,
} from "@/lib/api";
import {
  AccountResponse,
  LedgerEntryResponse,
} from "@/types/banking";
import { AccountStatusBadge } from "@/components/StatusBadge";

export default function AccountsLedgerPage() {
  // Customer Accounts List State
  const [accounts, setAccounts] = useState<AccountResponse[]>([]);
  const [loadingAccounts, setLoadingAccounts] = useState<boolean>(true);

  // Search & Inspector State
  const [searchNumber, setSearchNumber] = useState<string>("");
  const [account, setAccount] = useState<AccountResponse | null>(null);
  const [entries, setEntries] = useState<LedgerEntryResponse[]>([]);
  const [loadingInspector, setLoadingInspector] = useState<boolean>(false);

  // Create Account Form
  const [ownerName, setOwnerName] = useState<string>("");
  const [currency, setCurrency] = useState<string>("IDR");

  // Deposit Form
  const [depAccount, setDepAccount] = useState<string>("");
  const [depAmount, setDepAmount] = useState<string>("");

  // Transfer Form
  const [trfSource, setTrfSource] = useState<string>("");
  const [trfDest, setTrfDest] = useState<string>("");
  const [trfAmount, setTrfAmount] = useState<string>("");

  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const loadAccounts = useCallback(async () => {
    setLoadingAccounts(true);
    try {
      const page = await listAccounts({ category: "CUSTOMER", size: 50 });
      setAccounts(page.content);
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Failed to load customer accounts"
      );
    } finally {
      setLoadingAccounts(false);
    }
  }, []);

  useEffect(() => {
    void loadAccounts();
  }, [loadAccounts]);

  const inspectAccount = async (targetAccountNumber: string) => {
    if (!targetAccountNumber.trim()) return;
    setLoadingInspector(true);
    setError(null);
    try {
      const [acc, stmt] = await Promise.all([
        getAccount(targetAccountNumber.trim()),
        getAccountStatement(targetAccountNumber.trim(), 0, 25),
      ]);
      setAccount(acc);
      setEntries(stmt.content);
      setSearchNumber(acc.accountNumber);
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Failed to inspect account"
      );
      setAccount(null);
      setEntries([]);
    } finally {
      setLoadingInspector(false);
    }
  };

  const handleSearch = (e: FormEvent) => {
    e.preventDefault();
    void inspectAccount(searchNumber);
  };

  const handleCreateAccount = async (e: FormEvent) => {
    e.preventDefault();
    setMessage(null);
    setError(null);
    try {
      const created = await createCustomerAccount({ ownerName, currency });
      setMessage(
        `Created account ${created.accountNumber} for ${created.ownerName} (${created.currency}).`
      );
      setOwnerName("");
      await Promise.all([
        inspectAccount(created.accountNumber),
        loadAccounts(),
      ]);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to create account");
    }
  };

  const handleDeposit = async (e: FormEvent) => {
    e.preventDefault();
    setMessage(null);
    setError(null);
    try {
      const tx = await depositFunds({
        accountNumber: depAccount.trim(),
        amount: Number(depAmount),
        description: "Portal deposit simulation",
      });
      setMessage(`Deposit completed. Reference: ${tx.referenceNumber}`);
      setDepAmount("");
      await loadAccounts();
      if (account?.accountNumber === depAccount.trim()) {
        await inspectAccount(depAccount.trim());
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Deposit failed");
    }
  };

  const handleTransfer = async (e: FormEvent) => {
    e.preventDefault();
    setMessage(null);
    setError(null);
    try {
      const tx = await transferFunds({
        sourceAccountNumber: trfSource.trim(),
        destinationAccountNumber: trfDest.trim(),
        amount: Number(trfAmount),
        description: "Portal transfer simulation",
      });
      setMessage(`Transfer completed. Reference: ${tx.referenceNumber}`);
      setTrfAmount("");
      await loadAccounts();
      if (
        account &&
        (account.accountNumber === trfSource.trim() ||
          account.accountNumber === trfDest.trim())
      ) {
        await inspectAccount(account.accountNumber);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Transfer failed");
    }
  };

  const handleToggleFreeze = async () => {
    if (!account) return;
    setMessage(null);
    setError(null);
    const nextStatus = account.status === "ACTIVE" ? "FROZEN" : "ACTIVE";
    try {
      const updated = await updateAccountStatus(
        account.accountNumber,
        nextStatus
      );
      setAccount(updated);
      setMessage(
        `Account ${updated.accountNumber} status changed to ${updated.status}.`
      );
      await loadAccounts();
    } catch (err) {
      setError(
        err instanceof Error ? err.message : "Failed to update account status"
      );
    }
  };

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-slate-900">
          Core Banking Ledger &amp; Account Inspector
        </h1>
        <p className="text-sm text-slate-500">
          Open customer accounts, simulate idempotent deposits &amp; transfers,
          and inspect immutable double-entry ledger statements
        </p>
      </div>

      {message && (
        <div className="rounded-lg bg-emerald-50 border border-emerald-200 px-4 py-3 text-sm text-emerald-800">
          {message}
        </div>
      )}
      {error && (
        <div className="rounded-lg bg-rose-50 border border-rose-200 px-4 py-3 text-sm text-rose-800">
          {error}
        </div>
      )}

      {/* Action Forms Grid */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
        <form
          onSubmit={handleCreateAccount}
          className="rounded-xl bg-white border border-slate-200 p-5 shadow-sm space-y-3"
        >
          <div className="flex items-center gap-2 font-semibold text-slate-900">
            <PlusCircle className="h-4 w-4 text-emerald-600" />
            <h2>Open Customer Account</h2>
          </div>
          <input
            required
            type="text"
            placeholder="Owner Full Name"
            value={ownerName}
            onChange={(e) => setOwnerName(e.target.value)}
            className="w-full px-3 py-2 rounded-lg border border-slate-300 text-sm"
          />
          <select
            value={currency}
            onChange={(e) => setCurrency(e.target.value)}
            className="w-full px-3 py-2 rounded-lg border border-slate-300 text-sm bg-white"
          >
            <option value="IDR">IDR (Indonesian Rupiah)</option>
            <option value="USD">USD (US Dollar)</option>
          </select>
          <button
            type="submit"
            className="w-full py-2 rounded-lg bg-slate-900 text-white text-sm font-medium hover:bg-slate-800"
          >
            Create Account
          </button>
        </form>

        <form
          onSubmit={handleDeposit}
          className="rounded-xl bg-white border border-slate-200 p-5 shadow-sm space-y-3"
        >
          <div className="flex items-center gap-2 font-semibold text-slate-900">
            <ArrowDownToLine className="h-4 w-4 text-sky-600" />
            <h2>Simulate Deposit</h2>
          </div>
          <input
            required
            type="text"
            placeholder="Account Number"
            value={depAccount}
            onChange={(e) => setDepAccount(e.target.value)}
            className="w-full px-3 py-2 rounded-lg border border-slate-300 text-sm"
          />
          <input
            required
            type="number"
            step="0.0001"
            min="0.0001"
            placeholder="Amount"
            value={depAmount}
            onChange={(e) => setDepAmount(e.target.value)}
            className="w-full px-3 py-2 rounded-lg border border-slate-300 text-sm"
          />
          <button
            type="submit"
            className="w-full py-2 rounded-lg bg-sky-600 text-white text-sm font-medium hover:bg-sky-700"
          >
            Execute Deposit
          </button>
        </form>

        <form
          onSubmit={handleTransfer}
          className="rounded-xl bg-white border border-slate-200 p-5 shadow-sm space-y-3"
        >
          <div className="flex items-center gap-2 font-semibold text-slate-900">
            <ArrowLeftRight className="h-4 w-4 text-emerald-600" />
            <h2>Simulate Transfer</h2>
          </div>
          <div className="grid grid-cols-2 gap-2">
            <input
              required
              type="text"
              placeholder="Source Acc #"
              value={trfSource}
              onChange={(e) => setTrfSource(e.target.value)}
              className="w-full px-3 py-2 rounded-lg border border-slate-300 text-sm"
            />
            <input
              required
              type="text"
              placeholder="Dest Acc #"
              value={trfDest}
              onChange={(e) => setTrfDest(e.target.value)}
              className="w-full px-3 py-2 rounded-lg border border-slate-300 text-sm"
            />
          </div>
          <input
            required
            type="number"
            step="0.0001"
            min="0.0001"
            placeholder="Amount"
            value={trfAmount}
            onChange={(e) => setTrfAmount(e.target.value)}
            className="w-full px-3 py-2 rounded-lg border border-slate-300 text-sm"
          />
          <button
            type="submit"
            className="w-full py-2 rounded-lg bg-emerald-600 text-white text-sm font-medium hover:bg-emerald-700"
          >
            Execute Transfer
          </button>
        </form>
      </div>

      {/* Customer Accounts Directory */}
      <section className="rounded-xl bg-white border border-slate-200 p-6 shadow-sm space-y-4">
        <div className="flex items-center justify-between gap-4">
          <div className="flex items-center gap-2 font-semibold text-slate-900">
            <Users className="h-4 w-4 text-slate-700" />
            <h2>Customer Accounts ({accounts.length})</h2>
          </div>
          <button
            type="button"
            onClick={() => void loadAccounts()}
            disabled={loadingAccounts}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-slate-200 text-xs font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50"
          >
            <RefreshCw
              className={`h-3.5 w-3.5 ${loadingAccounts ? "animate-spin" : ""}`}
            />
            Refresh
          </button>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-sm text-left">
            <thead className="text-xs uppercase text-slate-500 border-b border-slate-200">
              <tr>
                <th className="py-2.5 pr-4">Account Number</th>
                <th className="py-2.5 pr-4">Owner Name</th>
                <th className="py-2.5 pr-4">Currency</th>
                <th className="py-2.5 pr-4 text-right">Balance</th>
                <th className="py-2.5 pr-4">Status</th>
                <th className="py-2.5 text-right">Action</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {accounts.map((acc) => {
                const isSelected = account?.accountNumber === acc.accountNumber;
                return (
                  <tr
                    key={acc.id}
                    onClick={() => void inspectAccount(acc.accountNumber)}
                    className={`cursor-pointer transition-colors ${
                      isSelected ? "bg-slate-100" : "hover:bg-slate-50"
                    }`}
                  >
                    <td className="py-2.5 pr-4 font-mono font-medium text-slate-900">
                      {acc.accountNumber}
                    </td>
                    <td className="py-2.5 pr-4 text-slate-700">
                      {acc.ownerName}
                    </td>
                    <td className="py-2.5 pr-4 text-slate-600">
                      {acc.currency}
                    </td>
                    <td className="py-2.5 pr-4 text-right font-mono font-semibold text-slate-900">
                      {new Intl.NumberFormat("en-US", {
                        minimumFractionDigits: 4,
                        maximumFractionDigits: 4,
                      }).format(acc.balance)}
                    </td>
                    <td className="py-2.5 pr-4">
                      <AccountStatusBadge status={acc.status} />
                    </td>
                    <td className="py-2.5 text-right">
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          void inspectAccount(acc.accountNumber);
                        }}
                        className="px-2.5 py-1 rounded bg-slate-900 text-white text-xs font-medium hover:bg-slate-800"
                      >
                        Inspect
                      </button>
                    </td>
                  </tr>
                );
              })}
              {!loadingAccounts && accounts.length === 0 && (
                <tr>
                  <td
                    colSpan={6}
                    className="py-6 text-center text-slate-500"
                  >
                    No customer accounts found yet. Create one using the form
                    above.
                  </td>
                </tr>
              )}
              {loadingAccounts && accounts.length === 0 && (
                <tr>
                  <td
                    colSpan={6}
                    className="py-6 text-center text-slate-500"
                  >
                    Loading customer accounts...
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </section>

      {/* Account Search & Ledger Statement */}
      <section className="rounded-xl bg-white border border-slate-200 p-6 shadow-sm space-y-5">
        <form onSubmit={handleSearch} className="flex flex-wrap gap-3">
          <div className="relative flex-1 min-w-[240px]">
            <Search className="h-4 w-4 text-slate-400 absolute left-3 top-3" />
            <input
              type="text"
              placeholder="Search account number (e.g. 101234567890 or SYSTEM_VAULT_IDR)"
              value={searchNumber}
              onChange={(e) => setSearchNumber(e.target.value)}
              className="w-full pl-9 pr-3 py-2 rounded-lg border border-slate-300 text-sm"
            />
          </div>
          <button
            type="submit"
            disabled={loadingInspector}
            className="px-4 py-2 rounded-lg bg-slate-900 text-white text-sm font-medium hover:bg-slate-800 disabled:opacity-50"
          >
            {loadingInspector ? "Loading..." : "Inspect Ledger"}
          </button>
        </form>

        {account && (
          <div className="space-y-4">
            <div className="rounded-lg bg-slate-50 border border-slate-200 p-4 flex flex-wrap items-center justify-between gap-4">
              <div className="space-y-1">
                <div className="flex items-center gap-2.5">
                  <span className="font-mono text-lg font-bold text-slate-900">
                    {account.accountNumber}
                  </span>
                  <AccountStatusBadge status={account.status} />
                  <span className="text-xs px-2 py-0.5 rounded bg-slate-200 text-slate-700">
                    {account.accountCategory} / {account.accountType}
                  </span>
                </div>
                <p className="text-sm text-slate-600">
                  Owner: <span className="font-medium">{account.ownerName}</span>
                </p>
              </div>

              <div className="flex items-center gap-4">
                <div className="text-right">
                  <p className="text-xs uppercase text-slate-500 font-semibold">
                    Current Balance
                  </p>
                  <p className="text-2xl font-bold font-mono text-slate-900">
                    {account.currency}{" "}
                    {new Intl.NumberFormat("en-US", {
                      minimumFractionDigits: 4,
                      maximumFractionDigits: 4,
                    }).format(account.balance)}
                  </p>
                </div>

                {account.status !== "CLOSED" && (
                  <button
                    onClick={() => void handleToggleFreeze()}
                    className={`inline-flex items-center gap-1.5 px-3 py-2 rounded-lg text-xs font-semibold ${
                      account.status === "ACTIVE"
                        ? "bg-rose-600 text-white hover:bg-rose-700"
                        : "bg-emerald-600 text-white hover:bg-emerald-700"
                    }`}
                  >
                    {account.status === "ACTIVE" ? (
                      <>
                        <Lock className="h-3.5 w-3.5" /> Freeze
                      </>
                    ) : (
                      <>
                        <Unlock className="h-3.5 w-3.5" /> Activate
                      </>
                    )}
                  </button>
                )}
              </div>
            </div>

            <div className="overflow-x-auto">
              <table className="w-full text-sm text-left">
                <thead className="text-xs uppercase text-slate-500 border-b border-slate-200">
                  <tr>
                    <th className="py-2.5 pr-4">Timestamp (UTC)</th>
                    <th className="py-2.5 pr-4">Transaction ID</th>
                    <th className="py-2.5 pr-4">Entry Type</th>
                    <th className="py-2.5 pr-4 text-right">Amount</th>
                    <th className="py-2.5 text-right">Balance After</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {entries.map((entry) => (
                    <tr key={entry.id} className="hover:bg-slate-50">
                      <td className="py-2.5 pr-4 text-xs text-slate-600">
                        {new Date(entry.createdAt).toISOString()}
                      </td>
                      <td className="py-2.5 pr-4 font-mono text-xs text-slate-700">
                        {entry.transactionId}
                      </td>
                      <td className="py-2.5 pr-4">
                        <span
                          className={`px-2 py-0.5 rounded text-xs font-semibold ${
                            entry.entryType === "CREDIT"
                              ? "bg-emerald-100 text-emerald-800"
                              : "bg-rose-100 text-rose-800"
                          }`}
                        >
                          {entry.entryType}
                        </span>
                      </td>
                      <td className="py-2.5 pr-4 text-right font-mono">
                        {entry.amount.toFixed(4)}
                      </td>
                      <td className="py-2.5 text-right font-mono font-semibold text-slate-900">
                        {entry.balanceAfter.toFixed(4)}
                      </td>
                    </tr>
                  ))}
                  {entries.length === 0 && (
                    <tr>
                      <td
                        colSpan={5}
                        className="py-6 text-center text-slate-500"
                      >
                        No ledger entries recorded for this account yet.
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>
        )}
      </section>
    </div>
  );
}
