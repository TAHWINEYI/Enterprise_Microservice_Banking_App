package com.bfsi.account.controller;

import com.bfsi.account.service.AccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;

    @GetMapping
    public ResponseEntity<List<AccountResponse>> listAccounts() {
        return ResponseEntity.ok(accountService.getAllAccounts());
    }

    @GetMapping("/{id}")
    public ResponseEntity<AccountResponse> getAccount(@PathVariable String id) {
        return ResponseEntity.ok(accountService.getAccount(id));
    }

    @GetMapping("/{id}/balance")
    public ResponseEntity<BalanceResponse> getBalance(@PathVariable String id) {
        return ResponseEntity.ok(accountService.getBalance(id));
    }

    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(@Valid @RequestBody CreateAccountRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(accountService.createAccount(request));
    }

    /**
     * Internal endpoint — called only by the Transaction Service.
     * Validates the X-Gateway-Request header to ensure calls arrive via the gateway.
     */
    @PostMapping("/internal/transfer")
    public ResponseEntity<Void> internalTransfer(
            @RequestParam String fromId,
            @RequestParam String toId,
            @RequestParam BigDecimal amount,
            @RequestHeader(value = "X-Gateway-Request", required = false) String gatewayHeader) {

        if (!"true".equals(gatewayHeader)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        accountService.transfer(fromId, toId, amount);
        return ResponseEntity.ok().build();
    }
}
