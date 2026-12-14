package com.corebank.ledger.account;

import com.corebank.ledger.account.dto.AccountResponse;
import com.corebank.ledger.account.dto.CreateAccountRequest;
import com.corebank.ledger.account.dto.UpdateAccountStatusRequest;
import com.corebank.ledger.audit.AuditService;
import com.corebank.ledger.common.exception.BusinessValidationException;
import com.corebank.ledger.common.exception.ResourceNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;

@Service
public class AccountService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final AccountRepository accountRepository;
    private final AuditService auditService;

    public AccountService(AccountRepository accountRepository, AuditService auditService) {
        this.accountRepository = accountRepository;
        this.auditService = auditService;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AccountResponse createCustomerAccount(CreateAccountRequest request) {
        String accountNumber = resolveAccountNumber(request.accountNumber());
        if (accountRepository.existsByAccountNumber(accountNumber)) {
            throw new BusinessValidationException("Account number already exists: " + accountNumber);
        }

        Account account = Account.createCustomerAccount(accountNumber, request.ownerName().trim(), request.currency());
        Account saved = accountRepository.save(account);

        auditService.log(
                "ACCOUNT",
                saved.getId(),
                "ACCOUNT_CREATED",
                "Created customer account " + saved.getAccountNumber() + " (" + saved.getCurrency() + ")"
        );

        return AccountResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public Page<AccountResponse> listAccounts(AccountCategory category, Pageable pageable) {
        Page<Account> accounts = category != null
                ? accountRepository.findByAccountCategoryOrderByCreatedAtDesc(category, pageable)
                : accountRepository.findAllByOrderByCreatedAtDesc(pageable);
        return accounts.map(AccountResponse::from);
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccountByNumber(String accountNumber) {
        Account account = accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + accountNumber));
        return AccountResponse.from(account);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AccountResponse updateAccountStatus(String accountNumber, UpdateAccountStatusRequest request) {
        Account account = accountRepository.findByAccountNumberForUpdate(accountNumber)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + accountNumber));

        AccountStatus previousStatus = account.getStatus();
        account.updateStatus(request.status());
        Account saved = accountRepository.save(account);

        auditService.log(
                "ACCOUNT",
                saved.getId(),
                "ACCOUNT_STATUS_UPDATED",
                "Account " + saved.getAccountNumber() + " status changed from " + previousStatus + " to " + saved.getStatus()
        );

        return AccountResponse.from(saved);
    }

    private String resolveAccountNumber(String requestedNumber) {
        if (requestedNumber != null && !requestedNumber.isBlank()) {
            return requestedNumber.trim();
        }
        String candidate;
        do {
            long suffix = 1_000_000_000L + (Math.abs(RANDOM.nextLong()) % 9_000_000_000L);
            candidate = "10" + suffix;
        } while (accountRepository.existsByAccountNumber(candidate));
        return candidate;
    }
}
