package com.corebank.ledger.transaction;

import com.corebank.ledger.account.dto.AccountResponse;
import com.corebank.ledger.account.dto.CreateAccountRequest;
import com.corebank.ledger.transaction.dto.DepositRequest;
import com.corebank.ledger.transaction.dto.ReversalRequest;
import com.corebank.ledger.transaction.dto.TransactionResponse;
import com.corebank.ledger.transaction.dto.TransferRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.oracle.OracleContainer;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ConcurrencyLedgerIntegrationTest {

    @Container
    @ServiceConnection
    static OracleContainer oracle = new OracleContainer("gvenzl/oracle-free:23-slim");

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void shouldPreventLostUpdatesAndDeadlocksUnder50ConcurrentBidirectionalTransfers() throws Exception {
        // 1. Open two IDR customer accounts
        AccountResponse accountA = createAccount("Alice", "IDR");
        AccountResponse accountB = createAccount("Bob", "IDR");

        BigDecimal initialDeposit = new BigDecimal("1000000.0000");
        deposit(accountA.accountNumber(), initialDeposit, "Initial deposit A");
        deposit(accountB.accountNumber(), initialDeposit, "Initial deposit B");

        // 2. Simulate 50 concurrent threads: 25 transferring A -> B and 25 transferring B -> A
        int threadCount = 50;
        BigDecimal transferAmount = new BigDecimal("1000.0000");
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);

        List<Future<ResponseEntity<TransactionResponse>>> futures = new ArrayList<>(threadCount);
        for (int i = 0; i < threadCount; i++) {
            final boolean aToB = (i % 2 == 0);
            final String source = aToB ? accountA.accountNumber() : accountB.accountNumber();
            final String dest = aToB ? accountB.accountNumber() : accountA.accountNumber();
            final String idempotencyKey = "concurrent-trf-" + i + "-" + UUID.randomUUID();

            Callable<ResponseEntity<TransactionResponse>> task = () -> {
                readyLatch.countDown();
                startLatch.await();
                HttpHeaders headers = new HttpHeaders();
                headers.set("X-Idempotency-Key", idempotencyKey);
                TransferRequest request = new TransferRequest(source, dest, transferAmount, "Concurrent transfer");
                return restTemplate.postForEntity(
                        "/api/v1/transactions/transfer",
                        new HttpEntity<>(request, headers),
                        TransactionResponse.class
                );
            };
            futures.add(executor.submit(task));
        }

        // Wait until all 50 threads are ready, then fire simultaneously
        assertThat(readyLatch.await(15, TimeUnit.SECONDS)).isTrue();
        startLatch.countDown();

        for (Future<ResponseEntity<TransactionResponse>> future : futures) {
            ResponseEntity<TransactionResponse> response = future.get(60, TimeUnit.SECONDS);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().status()).isEqualTo(TransactionStatus.COMPLETED);
            assertThat(response.getBody().entries()).hasSize(2);
        }

        executor.shutdown();
        assertThat(executor.awaitTermination(15, TimeUnit.SECONDS)).isTrue();

        // 3. Verify zero lost updates: 25 * 1000 sent and 25 * 1000 received on each account
        AccountResponse finalA = getAccount(accountA.accountNumber());
        AccountResponse finalB = getAccount(accountB.accountNumber());

        assertThat(finalA.balance()).isEqualByComparingTo("1000000.0000");
        assertThat(finalB.balance()).isEqualByComparingTo("1000000.0000");
        assertThat(finalA.balance().add(finalB.balance())).isEqualByComparingTo("2000000.0000");
    }

    @Test
    void shouldEnforceIdempotencyReversalAndRfc7807ErrorHandling() {
        AccountResponse accountA = createAccount("Charlie", "USD");
        AccountResponse accountB = createAccount("Diana", "USD");

        deposit(accountA.accountNumber(), new BigDecimal("500.0000"), "Initial USD deposit");

        // 1. Idempotent transfer replay
        String idemKey = "idem-transfer-" + UUID.randomUUID();
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Idempotency-Key", idemKey);
        TransferRequest transferReq = new TransferRequest(
                accountA.accountNumber(),
                accountB.accountNumber(),
                new BigDecimal("150.0000"),
                "Invoice payment"
        );

        ResponseEntity<TransactionResponse> firstResp = restTemplate.postForEntity(
                "/api/v1/transactions/transfer",
                new HttpEntity<>(transferReq, headers),
                TransactionResponse.class
        );
        ResponseEntity<TransactionResponse> replayResp = restTemplate.postForEntity(
                "/api/v1/transactions/transfer",
                new HttpEntity<>(transferReq, headers),
                TransactionResponse.class
        );

        assertThat(firstResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replayResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replayResp.getBody().id()).isEqualTo(firstResp.getBody().id());
        assertThat(getAccount(accountA.accountNumber()).balance()).isEqualByComparingTo("350.0000");
        assertThat(getAccount(accountB.accountNumber()).balance()).isEqualByComparingTo("150.0000");

        // 2. Reversal restores balances
        HttpHeaders revHeaders = new HttpHeaders();
        revHeaders.set("X-Idempotency-Key", "idem-rev-" + UUID.randomUUID());
        ResponseEntity<TransactionResponse> revResp = restTemplate.postForEntity(
                "/api/v1/transactions/" + firstResp.getBody().id() + "/reverse",
                new HttpEntity<>(new ReversalRequest("Customer requested refund"), revHeaders),
                TransactionResponse.class
        );

        assertThat(revResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(revResp.getBody().transactionType()).isEqualTo(TransactionType.REVERSAL);
        assertThat(getAccount(accountA.accountNumber()).balance()).isEqualByComparingTo("500.0000");
        assertThat(getAccount(accountB.accountNumber()).balance()).isEqualByComparingTo("0.0000");

        // 3. Insufficient funds returns RFC 7807 ProblemDetail (422)
        HttpHeaders failHeaders = new HttpHeaders();
        failHeaders.set("X-Idempotency-Key", "idem-fail-" + UUID.randomUUID());
        TransferRequest overdrawReq = new TransferRequest(
                accountA.accountNumber(),
                accountB.accountNumber(),
                new BigDecimal("9999.0000"),
                "Overdraw attempt"
        );
        ResponseEntity<ProblemDetail> errorResp = restTemplate.postForEntity(
                "/api/v1/transactions/transfer",
                new HttpEntity<>(overdrawReq, failHeaders),
                ProblemDetail.class
        );

        assertThat(errorResp.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(errorResp.getBody()).isNotNull();
        assertThat(errorResp.getBody().getTitle()).isEqualTo("Insufficient Funds");
    }

    private AccountResponse createAccount(String ownerName, String currency) {
        ResponseEntity<AccountResponse> response = restTemplate.postForEntity(
                "/api/v1/accounts",
                new CreateAccountRequest(ownerName, currency, null),
                AccountResponse.class
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    private AccountResponse getAccount(String accountNumber) {
        ResponseEntity<AccountResponse> response = restTemplate.getForEntity(
                "/api/v1/accounts/" + accountNumber,
                AccountResponse.class
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private void deposit(String accountNumber, BigDecimal amount, String description) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Idempotency-Key", "dep-" + UUID.randomUUID());
        ResponseEntity<TransactionResponse> response = restTemplate.postForEntity(
                "/api/v1/transactions/deposit",
                new HttpEntity<>(new DepositRequest(accountNumber, amount, description), headers),
                TransactionResponse.class
        );
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
