package com.corebank.ledger.entry;

import com.corebank.ledger.account.Account;
import com.corebank.ledger.account.AccountRepository;
import com.corebank.ledger.common.exception.ResourceNotFoundException;
import com.corebank.ledger.common.util.MoneyUtils;
import com.corebank.ledger.entry.dto.LedgerEntryResponse;
import com.corebank.ledger.transaction.Transaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class LedgerService {

    private final LedgerEntryRepository ledgerEntryRepository;
    private final AccountRepository accountRepository;

    public LedgerService(LedgerEntryRepository ledgerEntryRepository, AccountRepository accountRepository) {
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.accountRepository = accountRepository;
    }

    /**
     * Records a balanced set of double-entry ledger postings (sum of DEBIT == sum of CREDIT)
     * and updates each locked account's balance atomically.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<LedgerEntry> recordBalancedEntries(Transaction transaction, List<LedgerPosting> postings) {
        if (postings == null || postings.size() < 2) {
            throw new IllegalArgumentException("Double-entry transaction requires at least 2 postings");
        }

        BigDecimal totalDebit = MoneyUtils.zero();
        BigDecimal totalCredit = MoneyUtils.zero();

        for (LedgerPosting posting : postings) {
            BigDecimal amount = MoneyUtils.normalize(posting.amount());
            if (!MoneyUtils.isPositive(amount)) {
                throw new IllegalArgumentException("Posting amount must be strictly positive");
            }
            if (posting.entryType() == EntryType.DEBIT) {
                totalDebit = totalDebit.add(amount);
            } else {
                totalCredit = totalCredit.add(amount);
            }
        }

        if (totalDebit.compareTo(totalCredit) != 0) {
            throw new IllegalStateException(
                    "Unbalanced double-entry journal for transaction " + transaction.getId()
                            + ": DEBIT=" + totalDebit + ", CREDIT=" + totalCredit
            );
        }

        List<LedgerEntry> entries = new ArrayList<>(postings.size());
        for (LedgerPosting posting : postings) {
            BigDecimal balanceAfter = posting.account().applyEntry(posting.entryType(), posting.amount());
            entries.add(LedgerEntry.create(
                    transaction.getId(),
                    posting.account().getId(),
                    posting.entryType(),
                    posting.amount(),
                    balanceAfter
            ));
        }

        return ledgerEntryRepository.saveAll(entries);
    }

    @Transactional(readOnly = true)
    public Page<LedgerEntryResponse> getAccountStatement(
            String accountNumber,
            OffsetDateTime from,
            OffsetDateTime to,
            Pageable pageable
    ) {
        Account account = accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + accountNumber));

        return ledgerEntryRepository.findAccountStatement(account.getId(), from, to, pageable)
                .map(LedgerEntryResponse::from);
    }
}
