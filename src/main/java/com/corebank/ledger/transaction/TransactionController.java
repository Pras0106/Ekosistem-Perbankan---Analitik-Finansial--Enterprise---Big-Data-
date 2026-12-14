package com.corebank.ledger.transaction;

import com.corebank.ledger.transaction.dto.DepositRequest;
import com.corebank.ledger.transaction.dto.LedgerMetricResponse;
import com.corebank.ledger.transaction.dto.ReversalRequest;
import com.corebank.ledger.transaction.dto.TransactionResponse;
import com.corebank.ledger.transaction.dto.TransferRequest;
import com.corebank.ledger.transaction.dto.WithdrawalRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/transactions")
@Tag(name = "Transactions", description = "Idempotent double-entry deposits, withdrawals, transfers, and reversals")
public class TransactionController {

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @GetMapping("/metrics")
    @Operation(summary = "Export completed ledger entry metrics for analytics and fraud detection")
    @ApiResponse(responseCode = "200", description = "Completed ledger metrics retrieved")
    public ResponseEntity<java.util.List<LedgerMetricResponse>> getCompletedLedgerMetrics() {
        return ResponseEntity.ok(transactionService.getCompletedLedgerMetrics());
    }

    @PostMapping("/deposit")
    @Operation(summary = "Deposit funds into a customer account")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Deposit completed (or idempotent replay)"),
            @ApiResponse(responseCode = "400", description = "Invalid request or missing X-Idempotency-Key"),
            @ApiResponse(responseCode = "404", description = "Account not found"),
            @ApiResponse(responseCode = "422", description = "Account inactive or currency unsupported")
    })
    public ResponseEntity<TransactionResponse> deposit(
            @Parameter(description = "Unique idempotency key", required = true)
            @RequestHeader("X-Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody DepositRequest request
    ) {
        return ResponseEntity.ok(transactionService.deposit(idempotencyKey, request));
    }

    @PostMapping("/withdraw")
    @Operation(summary = "Withdraw funds from a customer account")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Withdrawal completed (or idempotent replay)"),
            @ApiResponse(responseCode = "400", description = "Invalid request or missing X-Idempotency-Key"),
            @ApiResponse(responseCode = "404", description = "Account not found"),
            @ApiResponse(responseCode = "422", description = "Insufficient funds or account inactive")
    })
    public ResponseEntity<TransactionResponse> withdraw(
            @Parameter(description = "Unique idempotency key", required = true)
            @RequestHeader("X-Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody WithdrawalRequest request
    ) {
        return ResponseEntity.ok(transactionService.withdraw(idempotencyKey, request));
    }

    @PostMapping("/transfer")
    @Operation(summary = "Transfer funds between two accounts of the same currency")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Transfer completed (or idempotent replay)"),
            @ApiResponse(responseCode = "400", description = "Invalid request or missing X-Idempotency-Key"),
            @ApiResponse(responseCode = "404", description = "Source or destination account not found"),
            @ApiResponse(responseCode = "422", description = "Insufficient funds, inactive account, or currency mismatch")
    })
    public ResponseEntity<TransactionResponse> transfer(
            @Parameter(description = "Unique idempotency key", required = true)
            @RequestHeader("X-Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TransferRequest request
    ) {
        return ResponseEntity.ok(transactionService.transfer(idempotencyKey, request));
    }

    @PostMapping("/{transactionId}/reverse")
    @Operation(summary = "Reverse a completed transaction by creating balanced contra entries")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Reversal completed (or idempotent replay)"),
            @ApiResponse(responseCode = "400", description = "Transaction already reversed or cannot be reversed"),
            @ApiResponse(responseCode = "404", description = "Transaction not found"),
            @ApiResponse(responseCode = "422", description = "Insufficient funds or inactive account for reversal")
    })
    public ResponseEntity<TransactionResponse> reverse(
            @Parameter(description = "ID of the completed transaction to reverse") @PathVariable String transactionId,
            @Parameter(description = "Unique idempotency key", required = true)
            @RequestHeader("X-Idempotency-Key") String idempotencyKey,
            @RequestBody(required = false) @Valid ReversalRequest request
    ) {
        return ResponseEntity.ok(transactionService.reverse(transactionId, idempotencyKey, request));
    }
}
