package com.payflow.api;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "refunds", uniqueConstraints = {
    @UniqueConstraint(name = "uk_refund_payment_key", columnNames = {"payment_id", "idempotency_key"}),
    @UniqueConstraint(name = "uk_refund_provider_ref", columnNames = "provider_ref")
})
public class Refund {
    @Id UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false) Payment payment;
    @Column(name = "idempotency_key", nullable = false, length = 100) String idempotencyKey;
    @Column(nullable = false, precision = 14, scale = 2) BigDecimal amount;
    @Column(name = "provider_ref", nullable = false, length = 80) String providerRef;
    @Column(nullable = false) Instant createdAt;

    protected Refund() {}
    Refund(Payment payment, String key, BigDecimal amount) {
        id = UUID.randomUUID();
        this.payment = payment;
        idempotencyKey = key;
        this.amount = amount;
        providerRef = "sim_ref_" + id;
        createdAt = Instant.now();
    }
}
