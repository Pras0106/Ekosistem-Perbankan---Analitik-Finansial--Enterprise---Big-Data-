package com.corebank.ledger.transaction.dto;

import jakarta.validation.constraints.Size;

public record ReversalRequest(
        @Size(max = 255, message = "Reason must not exceed 255 characters")
        String reason
) {
}
