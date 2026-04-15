package com.bfsi.transaction.controller;

import com.bfsi.transaction.model.TransactionDtos.PaymentRequest;
import com.bfsi.transaction.model.TransactionDtos.PaymentResponse;
import com.bfsi.transaction.service.TransactionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/transactions")
@RequiredArgsConstructor
public class TransactionController {

    private final TransactionService transactionService;

    /**
     * POST /transactions
     * Initiate a payment. Idempotency key in the request body ensures
     * exactly-once processing even if the client retries on timeout.
     */
    @PostMapping
    public ResponseEntity<PaymentResponse> createPayment(
            @Valid @RequestBody PaymentRequest request,
            @RequestHeader(value = "X-Auth-User-Id", required = false) String userId) {

        PaymentResponse response = transactionService.processPayment(request);

        // 200 for idempotent replays, 201 for new transactions
        HttpStatus status = response.isDuplicate()
            ? HttpStatus.OK
            : (response.getStatus().equals("SETTLED") ? HttpStatus.CREATED : HttpStatus.UNPROCESSABLE_ENTITY);

        return ResponseEntity.status(status).body(response);
    }

    /**
     * GET /transactions/{id}
     * Retrieve a transaction by its ID.
     */
    @GetMapping("/{id}")
    public ResponseEntity<PaymentResponse> getTransaction(@PathVariable String id) {
        return ResponseEntity.ok(transactionService.getTransaction(id));
    }

    /**
     * GET /transactions/account/{accountId}
     * Paginated transaction history for an account.
     */
    @GetMapping("/account/{accountId}")
    public ResponseEntity<Page<PaymentResponse>> getAccountTransactions(
            @PathVariable String accountId,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {

        PageRequest pageRequest = PageRequest.of(page, Math.min(size, 100),
            Sort.by(Sort.Direction.DESC, "createdAt"));
        return ResponseEntity.ok(transactionService.getAccountTransactions(accountId, pageRequest));
    }
}
