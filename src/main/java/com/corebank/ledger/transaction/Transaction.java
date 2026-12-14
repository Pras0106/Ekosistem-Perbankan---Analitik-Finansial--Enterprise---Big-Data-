package com.corebank.ledger.transaction;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Append-only immutable financial transaction record.
 */
@Entity
@Table(name = "transactions")
public class Transaction {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "idempotency_key", length = 64, nullable = false, unique = true, updatable = false)
    private String idempotencyKey;

    @Column(name = "reference_number", length = 50, nullable = false, unique = true, updatable = false)
    private String referenceNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", length = 20, nullable = false, updatable = false)
    private TransactionType transactionType;

    @Column(name = "reversed_transaction_id", length = 36, updatable = false)
    private String reversedTransactionId;

    @Column(name = "description", length = 255, updatable = false)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 20, nullable = false, updatable = false)
    private TransactionStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected Transaction() {
        // Required by JPA
    }

    public static Transaction createCompleted(
            String idempotencyKey,
            String referenceNumber,
            TransactionType transactionType,
            String reversedTransactionId,
            String description
    ) {
        Transaction tx = new Transaction();
        tx.id = UUID.randomUUID().toString();
        tx.idempotencyKey = idempotencyKey;
        tx.referenceNumber = referenceNumber;
        tx.transactionType = transactionType;
        tx.reversedTransactionId = reversedTransactionId;
        tx.description = description;
        tx.status = TransactionStatus.COMPLETED;
        tx.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        return tx;
    }

    public String getId() {
        return id;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getReferenceNumber() {
        return referenceNumber;
    }

    public TransactionType getTransactionType() {
        return transactionType;
    }

    public String getReversedTransactionId() {
        return reversedTransactionId;
    }

    public String getDescription() {
        return description;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
