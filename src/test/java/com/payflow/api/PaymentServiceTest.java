package com.payflow.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import static com.payflow.api.PaymentDtos.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class PaymentServiceTest {
    @Autowired PaymentService service;
    @Autowired ReconciliationService reconciliation;
    @Autowired PaymentRepository payments;
    @Autowired RefundRepository refunds;
    @Autowired LedgerRepository ledger;
    @Autowired MerchantRepository merchants;

    private UUID merchant() {
        return service.createMerchant(new MerchantRequest("Test merchant", UUID.randomUUID() + "@example.com")).id();
    }
    private PaymentRequest request(String amount) {
        return new PaymentRequest(new BigDecimal(amount), Payment.Currency.INR);
    }
    @Test
    void repeatedPaymentUsesOriginalIdAndOnlyOneLedgerPair() {
        UUID merchant = merchant();
        var first = service.createPayment(merchant, "order-1", request("100.00"));
        var second = service.createPayment(merchant, "order-1", request("100.00"));
        assertThat(first.replayed()).isFalse();
        assertThat(second.replayed()).isTrue();
        assertThat(second.value().id()).isEqualTo(first.value().id());
        assertThat(service.getLedger(first.value().id())).hasSize(2);
    }
    @Test
    void reusingPaymentKeyWithDifferentPayloadFails() {
        UUID merchant = merchant();
        service.createPayment(merchant, "order-2", request("100.00"));
        assertThatThrownBy(() -> service.createPayment(merchant, "order-2", request("99.00")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
    }
    @Test
    void refundReplayDoesNotReduceBalanceTwiceAndOverRefundFails() {
        UUID payment = service.createPayment(merchant(), "order-3", request("100.00")).value().id();
        var first = service.refund(payment, "refund-1", new RefundRequest(new BigDecimal("40.00")));
        var second = service.refund(payment, "refund-1", new RefundRequest(new BigDecimal("40.00")));
        assertThat(second.value().id()).isEqualTo(first.value().id());
        assertThat(second.replayed()).isTrue();
        assertThat(service.getPayment(payment).refundedAmount()).isEqualByComparingTo("40.00");
        assertThatThrownBy(() -> service.refund(payment, "refund-2", new RefundRequest(new BigDecimal("61.00"))))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("409");
        assertThat(service.getLedger(payment)).hasSize(4);
        service.refund(payment, "refund-3", new RefundRequest(new BigDecimal("60.00")));
        assertThat(service.getPayment(payment).status()).isEqualTo(Payment.Status.REFUNDED);
        var entries = service.getLedger(payment);
        assertThat(entries).hasSize(6);
        BigDecimal debits = entries.stream().filter(e -> e.side() == LedgerEntry.Side.DEBIT)
                .map(LedgerResponse::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credits = entries.stream().filter(e -> e.side() == LedgerEntry.Side.CREDIT)
                .map(LedgerResponse::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debits).isEqualByComparingTo(credits);
    }
    @Test
    void concurrentPaymentRetriesShareOneId() throws Exception {
        UUID merchant = merchant();
        int workers = 8;
        ExecutorService executor = Executors.newFixedThreadPool(workers);
        CountDownLatch ready = new CountDownLatch(workers);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<UUID>> futures = new ArrayList<>();
            for (int i = 0; i < workers; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Start timeout");
                    return service.createPayment(merchant, "parallel-order", request("25.00")).value().id();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            Set<UUID> ids = new HashSet<>();
            for (Future<UUID> future : futures) ids.add(future.get(30, TimeUnit.SECONDS));
            assertThat(ids).hasSize(1);
            assertThat(service.getLedger(ids.iterator().next())).hasSize(2);
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }
    @Test
    void concurrentRefundsCannotExceedPayment() throws Exception {
        UUID payment = service.createPayment(merchant(), "parallel-refund", request("100.00")).value().id();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<Boolean> one = () -> attemptRefund(payment, "a", start);
            Callable<Boolean> two = () -> attemptRefund(payment, "b", start);
            Future<Boolean> a = executor.submit(one);
            Future<Boolean> b = executor.submit(two);
            start.countDown();
            assertThat(List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
            assertThat(service.getPayment(payment).refundedAmount()).isEqualByComparingTo("70.00");
        } finally { executor.shutdownNow(); }
    }
    private boolean attemptRefund(UUID payment, String key, CountDownLatch start) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        try {
            service.refund(payment, key, new RefundRequest(new BigDecimal("70.00")));
            return true;
        } catch (ResponseStatusException e) {
            if (e.getStatusCode().value() == 409) return false;
            throw e;
        }
    }
    @Test
    void reconciliationIdentifiesMismatchAndUnknownReferences() {
        var p = service.createPayment(merchant(), "recon-order", request("100.00")).value();
        var report = new ReconciliationRequest(List.of(
                new ProviderRecord(p.providerRef(), LedgerEntry.EventType.CAPTURE, new BigDecimal("99.00"), Payment.Currency.INR),
                new ProviderRecord("unknown", LedgerEntry.EventType.CAPTURE, BigDecimal.ONE, Payment.Currency.INR)));
        var result = reconciliation.reconcile(report);
        assertThat(result.differences()).contains(new Difference(p.providerRef(), "VALUE_MISMATCH"),
                new Difference("unknown", "MISSING_IN_INTERNAL"));
    }
}
