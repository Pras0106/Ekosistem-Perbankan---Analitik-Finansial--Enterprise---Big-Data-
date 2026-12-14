import {
  AccountCategory,
  AccountResponse,
  AccountStatus,
  AlertStatus,
  CashflowSummaryItem,
  CreateAccountRequest,
  DepositRequest,
  FraudAlertResponse,
  LedgerEntryResponse,
  PageResponse,
  PipelineRunResponse,
  ProblemDetail,
  TransactionResponse,
  TransferRequest,
} from "@/types/banking";

const CORE_BANK_API =
  process.env.NEXT_PUBLIC_CORE_BANK_API_URL ?? "http://localhost:8080";
const ANALYTICS_API =
  process.env.NEXT_PUBLIC_ANALYTICS_API_URL ?? "http://localhost:8000";

async function handleResponse<T>(res: Response): Promise<T> {
  if (!res.ok) {
    let message = `Request failed with status ${res.status}`;
    try {
      const body = (await res.json()) as ProblemDetail;
      message = body.detail ?? body.title ?? message;
    } catch {
      // Ignore non-JSON error body
    }
    throw new Error(message);
  }
  return (await res.json()) as T;
}

// ============================================================================
// Java Core Banking API (:8080)
// ============================================================================

export async function listAccounts(params?: {
  category?: AccountCategory;
  page?: number;
  size?: number;
}): Promise<PageResponse<AccountResponse>> {
  const search = new URLSearchParams();
  if (params?.category) search.set("category", params.category);
  if (params?.page !== undefined) search.set("page", String(params.page));
  if (params?.size !== undefined) search.set("size", String(params.size));
  const qs = search.toString() ? `?${search.toString()}` : "";
  const res = await fetch(`${CORE_BANK_API}/api/v1/accounts${qs}`, {
    cache: "no-store",
  });
  return handleResponse<PageResponse<AccountResponse>>(res);
}

export async function createCustomerAccount(
  payload: CreateAccountRequest
): Promise<AccountResponse> {
  const res = await fetch(`${CORE_BANK_API}/api/v1/accounts`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });
  return handleResponse<AccountResponse>(res);
}

export async function getAccount(
  accountNumber: string
): Promise<AccountResponse> {
  const res = await fetch(
    `${CORE_BANK_API}/api/v1/accounts/${encodeURIComponent(accountNumber)}`,
    { cache: "no-store" }
  );
  return handleResponse<AccountResponse>(res);
}

export async function updateAccountStatus(
  accountNumber: string,
  status: AccountStatus
): Promise<AccountResponse> {
  const res = await fetch(
    `${CORE_BANK_API}/api/v1/accounts/${encodeURIComponent(accountNumber)}/status`,
    {
      method: "PATCH",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ status }),
    }
  );
  return handleResponse<AccountResponse>(res);
}

export async function getAccountStatement(
  accountNumber: string,
  page = 0,
  size = 20
): Promise<PageResponse<LedgerEntryResponse>> {
  const res = await fetch(
    `${CORE_BANK_API}/api/v1/accounts/${encodeURIComponent(accountNumber)}/statement?page=${page}&size=${size}`,
    { cache: "no-store" }
  );
  return handleResponse<PageResponse<LedgerEntryResponse>>(res);
}

export async function depositFunds(
  payload: DepositRequest
): Promise<TransactionResponse> {
  const res = await fetch(`${CORE_BANK_API}/api/v1/transactions/deposit`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "X-Idempotency-Key": crypto.randomUUID(),
    },
    body: JSON.stringify(payload),
  });
  return handleResponse<TransactionResponse>(res);
}

export async function transferFunds(
  payload: TransferRequest
): Promise<TransactionResponse> {
  const res = await fetch(`${CORE_BANK_API}/api/v1/transactions/transfer`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "X-Idempotency-Key": crypto.randomUUID(),
    },
    body: JSON.stringify(payload),
  });
  return handleResponse<TransactionResponse>(res);
}

// ============================================================================
// Python FastAPI Analytics & Fraud Detection API (:8000)
// ============================================================================

export async function runAnalyticsPipeline(): Promise<PipelineRunResponse> {
  const res = await fetch(`${ANALYTICS_API}/api/analytics/run-pipeline`, {
    method: "POST",
  });
  return handleResponse<PipelineRunResponse>(res);
}

export async function getDailyCashflow(
  currency?: string
): Promise<CashflowSummaryItem[]> {
  const query = currency ? `?currency=${encodeURIComponent(currency)}` : "";
  const res = await fetch(`${ANALYTICS_API}/api/analytics/cashflow${query}`, {
    cache: "no-store",
  });
  return handleResponse<CashflowSummaryItem[]>(res);
}

export async function getFraudAlerts(params?: {
  status?: AlertStatus;
  min_risk_score?: number;
}): Promise<FraudAlertResponse[]> {
  const search = new URLSearchParams();
  if (params?.status) search.set("status", params.status);
  if (params?.min_risk_score !== undefined) {
    search.set("min_risk_score", String(params.min_risk_score));
  }
  const qs = search.toString() ? `?${search.toString()}` : "";
  const res = await fetch(`${ANALYTICS_API}/api/analytics/fraud-alerts${qs}`, {
    cache: "no-store",
  });
  return handleResponse<FraudAlertResponse[]>(res);
}

export async function updateFraudAlertStatus(
  alertId: string,
  status: AlertStatus
): Promise<FraudAlertResponse> {
  const res = await fetch(
    `${ANALYTICS_API}/api/analytics/fraud-alerts/${encodeURIComponent(alertId)}`,
    {
      method: "PATCH",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ status }),
    }
  );
  return handleResponse<FraudAlertResponse>(res);
}
