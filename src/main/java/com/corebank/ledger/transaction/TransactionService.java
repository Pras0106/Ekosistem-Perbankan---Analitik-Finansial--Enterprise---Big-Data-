package com.corebank.ledger.transaction;

import com.corebank.ledger.account.Account;
import com.corebank.ledger.account.AccountRepository;
import com.corebank.ledger.audit.AuditService;
import com.corebank.ledger.common.exception.BusinessValidationException;
import com.corebank.ledger.common.exception.CurrencyMismatchException;
import com.corebank.ledger.common.exception.IdempotencyConflictException;
import com.corebank.ledger.common.exception.ResourceNotFoundException;
import com.corebank.ledger.common.util.MoneyUtils;
import com.corebank.ledger.entry.EntryType;
import com.corebank.ledger.entry.LedgerEntry;
import com.corebank.ledger.entry.LedgerEntryRepository;
import com.corebank.ledger.entry.LedgerPosting;
import com.corebank.ledger.entry.LedgerService;
import com.corebank.ledger.transaction.dto.DepositRequest;
import com.corebank.ledger.transaction.dto.LedgerMetricResponse;
import com.corebank.ledger.transaction.dto.ReversalRequest;
import com.corebank.ledger.transaction.dto.TransactionResponse;
import com.corebank.ledger.transaction.dto.TransferRequest;
import com.corebank.ledger.transaction.dto.WithdrawalRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class TransactionService {

    private static final String VAULT_ACCOUNT_PREFIX = "SYSTEM_VAULT_";

    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final LedgerService ledgerService;
    private final AuditService auditService;

    public TransactionService(
            TransactionRepository transactionRepository,
            AccountRepository accountRepository,
            LedgerEntryRepository ledgerEntryRepository,
            LedgerService ledgerService,
            AuditService auditService
    ) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.ledgerService = ledgerService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<LedgerMetricResponse> getCompletedLedgerMetrics() {
        return ledgerEntryRepository.findCompletedLedgerMetrics();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TransactionResponse deposit(String idempotencyKey, DepositRequest request) {
        Optional<TransactionResponse> existing = checkIdempotency(idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        BigDecimal amount = validatePositiveAmount(request.amount());
        Account customerAccountRef = findAccountByNumberOrThrow(request.accountNumber());
        String vaultAccountNumber = VAULT_ACCOUNT_PREFIX + customerAccountRef.getCurrency();
        Account vaultAccountRef = accountRepository.findByAccountNumber(vaultAccountNumber)
                .orElseThrow(() -> new CurrencyMismatchException(
                        "Unsupported currency for vault deposit: " + customerAccountRef.getCurrency()
                ));

        Map<String, Account> locked = lockAccountsInOrder(List.of(customerAccountRef.getId(), vaultAccountRef.getId()));
        Account customerAccount = locked.get(customerAccountRef.getId());
        Account vaultAccount = locked.get(vaultAccountRef.getId());

        Transaction tx = transactionRepository.save(Transaction.createCompleted(
                idempotencyKey.trim(),
                generateReferenceNumber("DEP"),
                TransactionType.DEPOSIT,
                null,
                request.description() != null ? request.description() : "Cash deposit to " + customerAccount.getAccountNumber()
        ));

        // Bank vault (ASSET) increases with DEBIT; customer account (LIABILITY) increases with CREDIT
        List<LedgerEntry> entries = ledgerService.recordBalancedEntries(tx, List.of(
                new LedgerPosting(vaultAccount, EntryType.DEBIT, amount),
                new LedgerPosting(customerAccount, EntryType.CREDIT, amount)
        ));

        auditService.log(
                "TRANSACTION",
                tx.getId(),
                "DEPOSIT_COMPLETED",
                "Deposited " + amount + " " + customerAccount.getCurrency() + " to " + customerAccount.getAccountNumber()
        );

        return TransactionResponse.from(tx, entries);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TransactionResponse withdraw(String idempotencyKey, WithdrawalRequest request) {
        Optional<TransactionResponse> existing = checkIdempotency(idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        BigDecimal amount = validatePositiveAmount(request.amount());
        Account customerAccountRef = findAccountByNumberOrThrow(request.accountNumber());
        String vaultAccountNumber = VAULT_ACCOUNT_PREFIX + customerAccountRef.getCurrency();
        Account vaultAccountRef = accountRepository.findByAccountNumber(vaultAccountNumber)
                .orElseThrow(() -> new CurrencyMismatchException(
                        "Unsupported currency for vault withdrawal: " + customerAccountRef.getCurrency()
                ));

        Map<String, Account> locked = lockAccountsInOrder(List.of(customerAccountRef.getId(), vaultAccountRef.getId()));
        Account customerAccount = locked.get(customerAccountRef.getId());
        Account vaultAccount = locked.get(vaultAccountRef.getId());

        Transaction tx = transactionRepository.save(Transaction.createCompleted(
                idempotencyKey.trim(),
                generateReferenceNumber("WDR"),
                TransactionType.WITHDRAWAL,
                null,
                request.description() != null ? request.description() : "Cash withdrawal from " + customerAccount.getAccountNumber()
        ));

        // Customer account (LIABILITY) decreases with DEBIT; bank vault (ASSET) decreases with CREDIT
        List<LedgerEntry> entries = ledgerService.recordBalancedEntries(tx, List.of(
                new LedgerPosting(customerAccount, EntryType.DEBIT, amount),
                new LedgerPosting(vaultAccount, EntryType.CREDIT, amount)
        ));

        auditService.log(
                "TRANSACTION",
                tx.getId(),
                "WITHDRAWAL_COMPLETED",
                "Withdrew " + amount + " " + customerAccount.getCurrency() + " from " + customerAccount.getAccountNumber()
        );

        return TransactionResponse.from(tx, entries);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TransactionResponse transfer(String idempotencyKey, TransferRequest request) {
        Optional<TransactionResponse> existing = checkIdempotency(idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        if (request.sourceAccountNumber().equals(request.destinationAccountNumber())) {
            throw new BusinessValidationException("Source and destination accounts must be different");
        }

        BigDecimal amount = validatePositiveAmount(request.amount());
        Account sourceRef = findAccountByNumberOrThrow(request.sourceAccountNumber());
        Account destRef = findAccountByNumberOrThrow(request.destinationAccountNumber());

        if (!sourceRef.getCurrency().equals(destRef.getCurrency())) {
            throw new CurrencyMismatchException(
                    "Currency mismatch between source (" + sourceRef.getCurrency()
                            + ") and destination (" + destRef.getCurrency() + ")"
            );
        }

        // Anti-deadlock rule: acquire pessimistic write locks strictly in lexicographical order of account ID
        Map<String, Account> locked = lockAccountsInOrder(List.of(sourceRef.getId(), destRef.getId()));
        Account sourceAccount = locked.get(sourceRef.getId());
        Account destAccount = locked.get(destRef.getId());

        Transaction tx = transactionRepository.save(Transaction.createCompleted(
                idempotencyKey.trim(),
                generateReferenceNumber("TRF"),
                TransactionType.TRANSFER,
                null,
                request.description() != null
                        ? request.description()
                        : "Transfer from " + sourceAccount.getAccountNumber() + " to " + destAccount.getAccountNumber()
        ));

        // Source (LIABILITY) decreases with DEBIT; destination (LIABILITY) increases with CREDIT
        List<LedgerEntry> entries = ledgerService.recordBalancedEntries(tx, List.of(
                new LedgerPosting(sourceAccount, EntryType.DEBIT, amount),
                new LedgerPosting(destAccount, EntryType.CREDIT, amount)
        ));

        auditService.log(
                "TRANSACTION",
                tx.getId(),
                "TRANSFER_COMPLETED",
                "Transferred " + amount + " " + sourceAccount.getCurrency()
                        + " from " + sourceAccount.getAccountNumber()
                        + " to " + destAccount.getAccountNumber()
        );

        return TransactionResponse.from(tx, entries);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TransactionResponse reverse(String transactionId, String idempotencyKey, ReversalRequest request) {
        Optional<TransactionResponse> existing = checkIdempotency(idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        Transaction originalTx = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found: " + transactionId));

        if (originalTx.getStatus() != TransactionStatus.COMPLETED) {
            throw new BusinessValidationException("Only COMPLETED transactions can be reversed");
        }
        if (originalTx.getTransactionType() == TransactionType.REVERSAL) {
            throw new BusinessValidationException("A reversal transaction cannot be reversed");
        }
        if (transactionRepository.existsByReversedTransactionIdAndStatus(transactionId, TransactionStatus.COMPLETED)) {
            throw new BusinessValidationException("Transaction " + transactionId + " has already been reversed");
        }

        List<LedgerEntry> originalEntries = ledgerEntryRepository.findByTransactionIdOrderByCreatedAtAsc(transactionId);
        if (originalEntries.size() < 2) {
            throw new IllegalStateException("Original transaction " + transactionId + " has invalid ledger entries");
        }

        List<String> accountIds = originalEntries.stream()
                .map(LedgerEntry::getAccountId)
                .toList();
        Map<String, Account> lockedAccounts = lockAccountsInOrder(accountIds);

        String reason = (request != null && request.reason() != null && !request.reason().isBlank())
                ? request.reason().trim()
                : "Reversal of transaction " + originalTx.getReferenceNumber();

        Transaction reversalTx = transactionRepository.save(Transaction.createCompleted(
                idempotencyKey.trim(),
                generateReferenceNumber("REV"),
                TransactionType.REVERSAL,
                originalTx.getId(),
                reason
        ));

        List<LedgerPosting> reversalPostings = originalEntries.stream()
                .map(entry -> new LedgerPosting(
                        lockedAccounts.get(entry.getAccountId()),
                        entry.getEntryType().opposite(),
                        entry.getAmount()
                ))
                .toList();

        List<LedgerEntry> reversalEntries = ledgerService.recordBalancedEntries(reversalTx, reversalPostings);

        auditService.log(
                "TRANSACTION",
                reversalTx.getId(),
                "TRANSACTION_REVERSED",
                "Reversed transaction " + originalTx.getId() + " (" + originalTx.getReferenceNumber() + "): " + reason
        );

        return TransactionResponse.from(reversalTx, reversalEntries);
    }

    private Optional<TransactionResponse> checkIdempotency(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BusinessValidationException("Header X-Idempotency-Key must not be blank");
        }

        Optional<Transaction> existingOpt = transactionRepository.findByIdempotencyKey(idempotencyKey.trim());
        if (existingOpt.isEmpty()) {
            return Optional.empty();
        }

        Transaction existing = existingOpt.get();
        if (existing.getStatus() == TransactionStatus.COMPLETED) {
            List<LedgerEntry> entries = ledgerEntryRepository.findByTransactionIdOrderByCreatedAtAsc(existing.getId());
            return Optional.of(TransactionResponse.from(existing, entries));
        }

        throw new IdempotencyConflictException(
                "Idempotency key '" + idempotencyKey + "' is associated with a non-completed transaction"
        );
    }

    /**
     * Locks all target accounts in strict lexicographical order of their primary key ID
     * to prevent lock-order inversion deadlocks under high concurrency.
     */
    private Map<String, Account> lockAccountsInOrder(Collection<String> accountIds) {
        List<String> sortedIds = accountIds.stream()
                .distinct()
                .sorted(String::compareTo)
                .toList();

        Map<String, Account> locked = new LinkedHashMap<>(sortedIds.size());
        for (String id : sortedIds) {
            Account account = accountRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Account not found with id: " + id));
            locked.put(id, account);
        }
        return locked;
    }

    private Account findAccountByNumberOrThrow(String accountNumber) {
        return accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + accountNumber));
    }

    private BigDecimal validatePositiveAmount(BigDecimal rawAmount) {
        BigDecimal normalized = MoneyUtils.normalize(rawAmount);
        if (!MoneyUtils.isPositive(normalized)) {
            throw new BusinessValidationException("Transaction amount must be strictly greater than zero");
        }
        return normalized;
    }

    private String generateReferenceNumber(String prefix) {
        long epochSeconds = OffsetDateTime.now(ZoneOffset.UTC).toEpochSecond();
        String randomSuffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return prefix + "-" + epochSeconds + "-" + randomSuffix;
    }
}
