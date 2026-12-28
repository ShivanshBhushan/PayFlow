package com.payflow.api;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ledger_entries", uniqueConstraints = @UniqueConstraint(
    name = "uk_ledger_event_side", columnNames = {"event_id", "side"}))
public class LedgerEntry {
    public enum Side { DEBIT, CREDIT }
    public enum Account { PROVIDER_CLEARING, MERCHANT_PAYABLE }
    public enum EventType { CAPTURE, REFUND }

    @Id UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false) Payment payment;
    @Column(name = "event_id", nullable = false) UUID eventId;
    @Enumerated(EnumType.STRING) @Column(nullable = false) EventType eventType;
    @Enumerated(EnumType.STRING) @Column(name = "side", nullable = false) Side side;
    @Enumerated(EnumType.STRING) @Column(nullable = false) Account account;
    @Column(nullable = false, precision = 14, scale = 2) BigDecimal amount;
    @Column(nullable = false) Instant createdAt;

    protected LedgerEntry() {}
    LedgerEntry(Payment payment, UUID eventId, EventType type, Side side, Account account, BigDecimal amount) {
        id = UUID.randomUUID();
        this.payment = payment;
        this.eventId = eventId;
        this.eventType = type;
        this.side = side;
        this.account = account;
        this.amount = amount;
        createdAt = Instant.now();
    }
}
