import { AccountStatus, AlertStatus } from "@/types/banking";

const ALERT_STYLES: Record<AlertStatus, string> = {
  OPEN: "bg-rose-100 text-rose-800 border-rose-200",
  INVESTIGATING: "bg-amber-100 text-amber-800 border-amber-200",
  RESOLVED: "bg-emerald-100 text-emerald-800 border-emerald-200",
  FALSE_POSITIVE: "bg-slate-100 text-slate-700 border-slate-200",
};

const ACCOUNT_STYLES: Record<AccountStatus, string> = {
  ACTIVE: "bg-emerald-100 text-emerald-800 border-emerald-200",
  FROZEN: "bg-rose-100 text-rose-800 border-rose-200",
  CLOSED: "bg-slate-200 text-slate-700 border-slate-300",
};

export function AlertStatusBadge({ status }: { status: AlertStatus }) {
  return (
    <span
      className={`inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-semibold border ${ALERT_STYLES[status]}`}
    >
      {status}
    </span>
  );
}

export function AccountStatusBadge({ status }: { status: AccountStatus }) {
  return (
    <span
      className={`inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-semibold border ${ACCOUNT_STYLES[status]}`}
    >
      {status}
    </span>
  );
}
