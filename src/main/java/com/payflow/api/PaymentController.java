package com.payflow.api;

import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;
import static com.payflow.api.PaymentDtos.*;

@RestController
@RequestMapping("/api/v1")
public class PaymentController {
    private final PaymentService service;
    private final ReconciliationService reconciliation;
    public PaymentController(PaymentService service, ReconciliationService reconciliation) {
        this.service = service;
        this.reconciliation = reconciliation;
    }
    @PostMapping("/merchants")
    @ResponseStatus(HttpStatus.CREATED)
    public MerchantResponse createMerchant(@Valid @RequestBody MerchantRequest request) {
        return service.createMerchant(request);
    }
    @PostMapping("/merchants/{merchantId}/payments")
    public ResponseEntity<PaymentResponse> createPayment(@PathVariable UUID merchantId,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody PaymentRequest request) {
        return response(service.createPayment(merchantId, key, request));
    }
    @GetMapping("/payments/{paymentId}")
    public PaymentResponse getPayment(@PathVariable UUID paymentId) { return service.getPayment(paymentId); }
    @PostMapping("/payments/{paymentId}/refunds")
    public ResponseEntity<RefundResponse> refund(@PathVariable UUID paymentId,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody RefundRequest request) {
        return response(service.refund(paymentId, key, request));
    }
    @GetMapping("/payments/{paymentId}/ledger")
    public List<LedgerResponse> getLedger(@PathVariable UUID paymentId) { return service.getLedger(paymentId); }
    @PostMapping("/reconciliation")
    public ReconciliationResponse reconcile(@Valid @RequestBody ReconciliationRequest request) {
        return reconciliation.reconcile(request);
    }
    private static <T> ResponseEntity<T> response(Result<T> result) {
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .header("Idempotent-Replay", Boolean.toString(result.replayed())).body(result.value());
    }
}
