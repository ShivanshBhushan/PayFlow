package com.payflow.api;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payments", uniqueConstraints = {
    @UniqueConstraint(name = "uk_payment_merchant_key", columnNames = {"merchant_id", "idempotency_key"}),
    @UniqueConstraint(name = "uk_payment_provider_ref", columnNames = "provider_ref")
})
public class Payment {
    public enum Status { CAPTURED, PARTIALLY_REFUNDED, REFUNDED }
    public enum Currency { INR, USD }

    @Id UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "merchant_id", nullable = false) Merchant merchant;
    @Column(name = "idempotency_key", nullable = false, length = 100) String idempotencyKey;
    @Column(nullable = false, precision = 14, scale = 2) BigDecimal amount;
    @Column(nullable = false, precision = 14, scale = 2) BigDecimal refundedAmount;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 3) Currency currency;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24) Status status;
    @Column(name = "provider_ref", nullable = false, length = 80) String providerRef;
    @Column(nullable = false) Instant createdAt;

    protected Payment() {}
    Payment(Merchant merchant, String key, BigDecimal amount, Currency currency) {
        id = UUID.randomUUID();
        this.merchant = merchant;
        idempotencyKey = key;
        this.amount = amount;
        this.currency = currency;
        refundedAmount = BigDecimal.ZERO.setScale(2);
        status = Status.CAPTURED;
        providerRef = "sim_pay_" + id;
        createdAt = Instant.now();
    }
    void applyRefund(BigDecimal value) {
        refundedAmount = refundedAmount.add(value);
        status = refundedAmount.compareTo(amount) == 0 ? Status.REFUNDED : Status.PARTIALLY_REFUNDED;
    }
    public UUID getId() { return id; }
}
