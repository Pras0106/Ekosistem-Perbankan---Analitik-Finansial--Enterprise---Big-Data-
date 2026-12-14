export type AccountCategory = "CUSTOMER" | "INTERNAL_GL";
export type AccountType = "ASSET" | "LIABILITY" | "REVENUE" | "EXPENSE";
export type AccountStatus = "ACTIVE" | "FROZEN" | "CLOSED";
export type EntryType = "DEBIT" | "CREDIT";
export type TransactionType = "TRANSFER" | "DEPOSIT" | "WITHDRAWAL" | "REVERSAL";
export type TransactionStatus = "COMPLETED" | "FAILED";
export type AlertStatus = "OPEN" | "INVESTIGATING" | "RESOLVED" | "FALSE_POSITIVE";

export interface AccountResponse {
  id: string;
  accountNumber: string;
  ownerName: string;
  accountCategory: AccountCategory;
  accountType: AccountType;
  currency: string;
  balance: number;
  status: AccountStatus;
  createdAt: string;
}

export interface CreateAccountRequest {
  ownerName: string;
  currency: string;
  accountNumber?: string;
}

export interface LedgerEntryResponse {
  id: string;
  transactionId: string;
  accountId: string;
  entryType: EntryType;
  amount: number;
  balanceAfter: number;
  createdAt: string;
}

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

export interface DepositRequest {
  accountNumber: string;
  amount: number;
  description?: string;
}

export interface TransferRequest {
  sourceAccountNumber: string;
  destinationAccountNumber: string;
  amount: number;
  description?: string;
}

export interface TransactionResponse {
  id: string;
  idempotencyKey: string;
  referenceNumber: string;
  transactionType: TransactionType;
  reversedTransactionId: string | null;
  description: string | null;
  status: TransactionStatus;
  createdAt: string;
  entries: LedgerEntryResponse[];
}

export interface CashflowSummaryItem {
  summary_date: string;
  currency: string;
  total_debit: number;
  total_credit: number;
  net_volume: number;
  total_volume_idr: number;
  transaction_count: number;
}

export interface FraudAlertResponse {
  id: string;
  transaction_id: string;
  account_number: string;
  risk_score: number;
  anomaly_reason: string;
  status: AlertStatus;
  detected_at: string;
  updated_at: string;
}

export interface PipelineRunResponse {
  processed_rows: number;
  cashflow_days_updated: number;
  alerts_generated: number;
  executed_at: string;
}

export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
}
