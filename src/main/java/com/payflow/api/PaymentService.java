package com.payflow.api;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import static com.payflow.api.PaymentDtos.*;
import static com.payflow.api.LedgerEntry.*;

@Service
public class PaymentService {
    private final MerchantRepository merchants;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final LedgerRepository ledger;

    public PaymentService(MerchantRepository merchants, PaymentRepository payments,
                          RefundRepository refunds, LedgerRepository ledger) {
        this.merchants = merchants;
        this.payments = payments;
        this.refunds = refunds;
        this.ledger = ledger;
    }

    @Transactional
    public MerchantResponse createMerchant(MerchantRequest request) {
        Merchant m = merchants.save(new Merchant(request.name().trim(), request.email().trim()));
        return new MerchantResponse(m.id, m.name, m.email, m.createdAt);
    }

    @Transactional
    public Result<PaymentResponse> createPayment(UUID merchantId, String key, PaymentRequest request) {
        checkKey(key);
        BigDecimal amount = money(request.amount());
        // Lock the parent row before checking the key. A competing request waits until commit.
        Merchant merchant = merchants.lockById(merchantId).orElseThrow(() -> missing("Merchant"));
        Optional<Payment> prior = payments.findByMerchant_IdAndIdempotencyKey(merchantId, key);
        if (prior.isPresent()) {
            Payment p = prior.get();
            if (p.amount.compareTo(amount) != 0 || p.currency != request.currency()) {
                throw conflict("Idempotency key was used with a different payment request");
            }
            return new Result<>(view(p), true);
        }
        // Simulated capture: no real provider or money movement.
        Payment payment = payments.save(new Payment(merchant, key, amount, request.currency()));
        post(payment, payment.id, EventType.CAPTURE, Account.PROVIDER_CLEARING, Account.MERCHANT_PAYABLE, amount);
        return new Result<>(view(payment), false);
    }

    @Transactional(readOnly = true)
    public PaymentResponse getPayment(UUID paymentId) {
        return view(payments.findById(paymentId).orElseThrow(() -> missing("Payment")));
    }

    @Transactional
    public Result<RefundResponse> refund(UUID paymentId, String key, RefundRequest request) {
        checkKey(key);
        BigDecimal amount = money(request.amount());
        // Serialize balance changes to the same payment, even for different refund keys.
        Payment payment = payments.lockById(paymentId).orElseThrow(() -> missing("Payment"));
        Optional<Refund> prior = refunds.findByPayment_IdAndIdempotencyKey(paymentId, key);
        if (prior.isPresent()) {
            Refund r = prior.get();
            if (r.amount.compareTo(amount) != 0) throw conflict("Idempotency key was used with a different refund amount");
            return new Result<>(view(r), true);
        }
        if (payment.refundedAmount.add(amount).compareTo(payment.amount) > 0) {
            throw conflict("Refund exceeds the remaining captured amount");
        }
        Refund refund = refunds.save(new Refund(payment, key, amount));
        payment.applyRefund(amount); // managed entity: JPA dirty checking persists the change
        post(payment, refund.id, EventType.REFUND, Account.MERCHANT_PAYABLE, Account.PROVIDER_CLEARING, amount);
        return new Result<>(view(refund), false);
    }

    @Transactional(readOnly = true)
    public List<LedgerResponse> getLedger(UUID paymentId) {
        if (!payments.existsById(paymentId)) throw missing("Payment");
        return ledger.findByPayment_IdOrderByCreatedAtAsc(paymentId).stream()
                .map(e -> new LedgerResponse(e.eventId, e.eventType, e.side, e.account, e.amount, e.createdAt)).toList();
    }

    private void post(Payment payment, UUID eventId, EventType type, Account debit, Account credit, BigDecimal amount) {
        ledger.saveAll(List.of(new LedgerEntry(payment, eventId, type, Side.DEBIT, debit, amount),
                               new LedgerEntry(payment, eventId, type, Side.CREDIT, credit, amount)));
    }
    private static PaymentResponse view(Payment p) {
        return new PaymentResponse(p.id, p.merchant.getId(), p.amount, p.refundedAmount, p.currency, p.status, p.providerRef, p.createdAt);
    }
    private static RefundResponse view(Refund r) {
        return new RefundResponse(r.id, r.payment.getId(), r.amount, r.providerRef, r.createdAt);
    }
    private static BigDecimal money(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.scale() > 2 || amount.precision() - amount.scale() > 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Amount must be positive with up to 12 integer and 2 fractional digits");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }
    private static void checkKey(String key) {
        if (key == null || key.isBlank() || key.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key must contain 1–100 characters");
        }
    }
    private static ResponseStatusException missing(String entity) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, entity + " not found");
    }
    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
