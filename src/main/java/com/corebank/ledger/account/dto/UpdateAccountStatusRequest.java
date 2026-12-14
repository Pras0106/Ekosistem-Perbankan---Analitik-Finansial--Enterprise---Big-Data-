package com.corebank.ledger.account.dto;

import com.corebank.ledger.account.AccountStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateAccountStatusRequest(
        @NotNull(message = "Status is required")
        AccountStatus status
) {
}
