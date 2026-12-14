package com.corebank.ledger.account;

import com.corebank.ledger.account.dto.AccountResponse;
import com.corebank.ledger.account.dto.CreateAccountRequest;
import com.corebank.ledger.account.dto.UpdateAccountStatusRequest;
import com.corebank.ledger.entry.LedgerService;
import com.corebank.ledger.entry.dto.LedgerEntryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;

@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts", description = "Customer account lifecycle, balance inquiry, status management, and ledger statements")
public class AccountController {

    private final AccountService accountService;
    private final LedgerService ledgerService;

    public AccountController(AccountService accountService, LedgerService ledgerService) {
        this.accountService = accountService;
        this.ledgerService = ledgerService;
    }

    @GetMapping
    @Operation(summary = "List accounts with optional category filter")
    @ApiResponse(responseCode = "200", description = "Accounts retrieved")
    public ResponseEntity<Page<AccountResponse>> listAccounts(
            @Parameter(description = "Optional account category filter (CUSTOMER or INTERNAL_GL)")
            @RequestParam(required = false) AccountCategory category,
            @PageableDefault(size = 50) Pageable pageable
    ) {
        return ResponseEntity.ok(accountService.listAccounts(category, pageable));
    }

    @PostMapping
    @Operation(summary = "Open a new customer account")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Account created successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid request payload")
    })
    public ResponseEntity<AccountResponse> createAccount(@Valid @RequestBody CreateAccountRequest request) {
        AccountResponse response = accountService.createCustomerAccount(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{accountNumber}")
    @Operation(summary = "Get account details and current balance")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Account found"),
            @ApiResponse(responseCode = "404", description = "Account not found")
    })
    public ResponseEntity<AccountResponse> getAccount(
            @Parameter(description = "Unique account number") @PathVariable String accountNumber
    ) {
        return ResponseEntity.ok(accountService.getAccountByNumber(accountNumber));
    }

    @PatchMapping("/{accountNumber}/status")
    @Operation(summary = "Freeze, activate, or close an account")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Account status updated"),
            @ApiResponse(responseCode = "404", description = "Account not found"),
            @ApiResponse(responseCode = "422", description = "Invalid status transition")
    })
    public ResponseEntity<AccountResponse> updateAccountStatus(
            @Parameter(description = "Unique account number") @PathVariable String accountNumber,
            @Valid @RequestBody UpdateAccountStatusRequest request
    ) {
        return ResponseEntity.ok(accountService.updateAccountStatus(accountNumber, request));
    }

    @GetMapping("/{accountNumber}/statement")
    @Operation(summary = "Get paginated account ledger statement with optional date range filter")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Statement retrieved"),
            @ApiResponse(responseCode = "404", description = "Account not found")
    })
    public ResponseEntity<Page<LedgerEntryResponse>> getAccountStatement(
            @Parameter(description = "Unique account number") @PathVariable String accountNumber,
            @Parameter(description = "Start timestamp (ISO-8601 UTC)")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @Parameter(description = "End timestamp (ISO-8601 UTC)")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(ledgerService.getAccountStatement(accountNumber, from, to, pageable));
    }
}
