package com.corebank.ledger.account.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateAccountRequest(
        @NotBlank(message = "Owner name is required")
        @Size(max = 100, message = "Owner name must not exceed 100 characters")
        String ownerName,

        @NotBlank(message = "Currency is required")
        @Pattern(regexp = "^[A-Z]{3}$", message = "Currency must be a 3-letter uppercase ISO code (e.g. IDR, USD)")
        String currency,

        @Size(max = 20, message = "Account number must not exceed 20 characters")
        String accountNumber
) {
}
