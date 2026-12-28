# PayFlow

A merchant payment processing backend built around a simple question: how do you process retries and concurrent requests without recording the same payment twice?

PayFlow is a local learning project that models payment capture, partial and full refunds, ledger entries and reconciliation. The payment provider is simulated; no real money moves and no card details are collected.

## Tech stack

Java 21, Spring Boot, Spring Data JPA, Hibernate, PostgreSQL, Maven, REST APIs, JUnit 5 and H2 for integration tests.

## What is included

- Merchant registration and payment initiation with an `Idempotency-Key` header.
- Payment status lookup, partial refunds and full refunds.
- Database uniqueness constraints and pessimistic row locking to serialize conflicting writes.
- Paired debit/credit ledger entries written in the same database transaction as each payment or refund.
- A reconciliation endpoint that compares a full simulated provider report against local records and reports missing or mismatched records.
- Tests for idempotency, concurrent retries, over-refund prevention, ledger balance and reconciliation.

## Architecture

```mermaid
flowchart TD
    C[REST client] --> API[PaymentController]
    API --> S[PaymentService]
    API --> R[ReconciliationService]
    S --> M[MerchantRepository]
    S --> P[PaymentRepository]
    S --> F[RefundRepository]
    S --> L[LedgerRepository]
    R --> P
    R --> F
    M --> DB[(PostgreSQL)]
    P --> DB
    F --> DB
    L --> DB
```

```mermaid
erDiagram
    MERCHANTS ||--o{ PAYMENTS : owns
    PAYMENTS ||--o{ REFUNDS : has
    PAYMENTS ||--o{ LEDGER_ENTRIES : records
```

### Payment flow

1. Validate the amount, currency and idempotency key.
2. Acquire a database write lock on the merchant row.
3. Look up the merchant-specific key. Return the existing payment for an identical retry; reject a changed payload with HTTP 409.
4. For a new payment, simulate capture and persist the payment and two ledger entries in one transaction.
5. Return HTTP 201 for creation or 200 for a replay. The `Idempotent-Replay` response header distinguishes them.

Refunds lock the payment row rather than the merchant row. They check the payment-specific refund key and the remaining refundable amount before updating the payment and writing two reversing ledger entries. A transaction rollback prevents partial database changes.

### Design decisions

| Decision | Reason | Trade-off |
|---|---|---|
| BigDecimal | Avoid binary floating-point errors for money | Validate scale and currency precision |
| Unique idempotency keys scoped to merchant/payment | Enforce duplicate protection at the database level | Requires a stable client-generated key |
| Pessimistic locking | Avoid races during retries and competing refunds | Payment creation serializes per merchant; throughput is limited for hot merchants |
| One DB transaction per local operation | Persist payment state and ledger entries together | A real external provider cannot participate in this transaction |
| Paired ledger entries | Keep debit and credit totals balanced per event | A real accounting system needs more accounts, audit controls and currency-specific balances |
| Full report reconciliation | Make mismatches visible with a small, clear algorithm | Not suitable for production-sized reports or incremental settlement |

The ledger records a simulated capture as a debit to provider clearing and a credit to merchant payable; refunds reverse the entry. Currency is inherited from the payment. Entries are append-only through the application API, not immutable against direct DB changes. This is not a full accounting or settlement system.

## Run locally

Requirements: JDK 21, Maven 3.9+, PostgreSQL, and optionally `jq` for the shell example.

Create a local database using `psql` as a PostgreSQL administrator:

```sql
CREATE ROLE payflow LOGIN PASSWORD 'local_dev_password';
CREATE DATABASE payflow OWNER payflow;
```

From the project root:

```bash
export DB_URL='jdbc:postgresql://localhost:5432/payflow'
export DB_USER='payflow'
export DB_PASSWORD='local_dev_password'
mvn spring-boot:run
```

The application listens at `http://127.0.0.1:8080` by default. Hibernate creates/updates the development tables. For a real deployment, use versioned migrations instead. Do not use the example password outside local development or commit secrets to Git.

## API reference

| Method | Path | Description |
|---|---|---|
| POST | `/api/v1/merchants` | Create merchant |
| POST | `/api/v1/merchants/{merchantId}/payments` | Capture a simulated payment |
| GET | `/api/v1/payments/{paymentId}` | Payment status |
| POST | `/api/v1/payments/{paymentId}/refunds` | Refund a captured amount |
| GET | `/api/v1/payments/{paymentId}/ledger` | Ledger entries |
| POST | `/api/v1/reconciliation` | Compare a complete provider report |

### Example requests

Run these in a second terminal while the app is running. The examples use `jq` to extract IDs.

```bash
BASE=http://127.0.0.1:8080/api/v1
MERCHANT=$(curl -sS -X POST "$BASE/merchants" \
  -H 'Content-Type: application/json' \
  -d '{"name":"Demo Store","email":"demo@example.com"}' | jq -r '.id')

PAYMENT=$(curl -sS -X POST "$BASE/merchants/$MERCHANT/payments" \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: order-1001' \
  -d '{"amount":1250.00,"currency":"INR"}')
PAYMENT_ID=$(echo "$PAYMENT" | jq -r '.id')
echo "$PAYMENT" | jq

# Same key and payload should return the same payment ID (HTTP 200).
curl -i -X POST "$BASE/merchants/$MERCHANT/payments" \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: order-1001' \
  -d '{"amount":1250.00,"currency":"INR"}'

# Partial refund
curl -sS -X POST "$BASE/payments/$PAYMENT_ID/refunds" \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: refund-1001' \
  -d '{"amount":250.00}' | jq

curl -sS "$BASE/payments/$PAYMENT_ID" | jq
curl -sS "$BASE/payments/$PAYMENT_ID/ledger" | jq
```

For reconciliation, POST the **complete** provider snapshot as JSON. Replace the example provider reference with the real `providerRef` from a simulated payment/refund response. Omitted existing records will be flagged as missing.

```json
{
  "records": [
    {
      "providerRef": "sim_pay_REPLACE_WITH_ACTUAL_ID",
      "type": "CAPTURE",
      "amount": 1250.00,
      "currency": "INR"
    }
  ]
}
```

Expected error semantics: HTTP 400 for invalid requests, 404 for missing entities, and 409 for conflicting idempotency payloads or refunds exceeding the captured balance. Valid currencies in this demo are INR and USD.

## Tests

```bash
mvn clean verify
```

Tests use H2 in PostgreSQL compatibility mode, including an eight-thread same-key scenario and competing refunds. A GitHub Actions workflow runs the test suite on push and pull requests. The H2 results do not prove PostgreSQL locking behavior or production throughput. Run an additional concurrency test against PostgreSQL before making claims about real DB behavior. No benchmark or coverage percentage is claimed here.

## Limitations / next steps

This is a learning-oriented backend, not a production payment gateway. It has no authentication, authorization, actual payment provider, PCI handling, asynchronous provider webhooks, durable retry worker, settlement engine, or full audit trail. Reconciliation is a manual endpoint, not a scheduled job. It uses a simulated successful capture/refund flow rather than a provider failure state machine. Add authentication and merchant isolation before exposing any endpoint publicly. Use an outbox or durable workflow with provider-side idempotency for external side effects; a database transaction alone cannot ensure exactly-once processing across a real network.

See `docs/DEVELOPMENT_GUIDE.md` for a local setup checklist, tests to run, and publishing instructions.
