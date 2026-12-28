package com.payflow.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PaymentDtos {
    private PaymentDtos() {}
    public record MerchantRequest(@NotBlank @Size(max=120) String name,
                                  @NotBlank @Email @Size(max=254) String email) {}
    public record MerchantResponse(UUID id, String name, String email, Instant createdAt) {}
    public record PaymentRequest(@NotNull @DecimalMin("0.01") @Digits(integer=12, fraction=2) BigDecimal amount,
                                 @NotNull Payment.Currency currency) {}
    public record RefundRequest(@NotNull @DecimalMin("0.01") @Digits(integer=12, fraction=2) BigDecimal amount) {}
    public record PaymentResponse(UUID id, UUID merchantId, BigDecimal amount, BigDecimal refundedAmount,
                                  Payment.Currency currency, Payment.Status status, String providerRef, Instant createdAt) {}
    public record RefundResponse(UUID id, UUID paymentId, BigDecimal amount, String providerRef, Instant createdAt) {}
    public record LedgerResponse(UUID eventId, LedgerEntry.EventType eventType, LedgerEntry.Side side,
                                 LedgerEntry.Account account, BigDecimal amount, Instant createdAt) {}
    public record Result<T>(T value, boolean replayed) {}
    public record ProviderRecord(@NotBlank @Size(max=80) String providerRef,
                                 @NotNull LedgerEntry.EventType type,
                                 @NotNull @DecimalMin("0.01") @Digits(integer=12, fraction=2) BigDecimal amount,
                                 @NotNull Payment.Currency currency) {}
    public record ReconciliationRequest(@NotNull @Size(max=10000) List<@NotNull @Valid ProviderRecord> records) {}
    public record Difference(String providerRef, String reason) {}
    public record ReconciliationResponse(int matched, List<Difference> differences) {}
}
