package com.payflow.api;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static com.payflow.api.PaymentDtos.*;
import static com.payflow.api.LedgerEntry.EventType;

@Service
public class ReconciliationService {
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    public ReconciliationService(PaymentRepository payments, RefundRepository refunds) {
        this.payments = payments;
        this.refunds = refunds;
    }

    // Compare a complete simulated provider snapshot, not a partial/day-specific report.
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ReconciliationResponse reconcile(ReconciliationRequest request) {
        Map<String, ProviderRecord> external = new TreeMap<>();
        for (ProviderRecord record : request.records()) {
            if (external.putIfAbsent(record.providerRef(), record) != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Duplicate provider reference in report");
            }
        }
        Map<String, ProviderRecord> internal = new TreeMap<>();
        for (Payment p : payments.findAll()) {
            internal.put(p.providerRef, new ProviderRecord(p.providerRef, EventType.CAPTURE, p.amount, p.currency));
        }
        for (Refund r : refunds.findAll()) {
            Payment p = payments.findById(r.payment.getId()).orElseThrow();
            internal.put(r.providerRef, new ProviderRecord(r.providerRef, EventType.REFUND, r.amount, p.currency));
        }
        List<Difference> differences = new ArrayList<>();
        int matched = 0;
        for (var item : internal.entrySet()) {
            ProviderRecord expected = item.getValue();
            ProviderRecord actual = external.remove(item.getKey());
            if (actual == null) differences.add(new Difference(item.getKey(), "MISSING_IN_PROVIDER"));
            else if (actual.type() != expected.type() || actual.currency() != expected.currency()
                    || actual.amount().compareTo(expected.amount()) != 0) {
                differences.add(new Difference(item.getKey(), "VALUE_MISMATCH"));
            } else matched++;
        }
        external.keySet().forEach(ref -> differences.add(new Difference(ref, "MISSING_IN_INTERNAL")));
        return new ReconciliationResponse(matched, List.copyOf(differences));
    }
}
