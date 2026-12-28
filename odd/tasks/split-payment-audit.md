# Split payment: audit trail and N payments per sale

## Specs
- S1: "pago mixto, por ejemplo que sea 10k en efectivo y 10k en tranferencia" — a sale can be charged with several payment methods at the moment of paying (not only two).
- S2: "todo eso quede auditado" — every payment part records who took it and when, and it stays visible after the sale is corrected.
- S3: "tambien en la factura" — the electronic invoice reflects every payment part. (Pending: Alegra multi-payment must be tried in sandbox first; not implemented in this task.)
- S4 (user answer): "Cobro en el momento" — no later installments; credit (fiado) stays out of a split.

## Tasks
| ID | S | Task | Status | Evidence |
|----|---|------|--------|----------|
| T1 | S2 | V78: `sale_payments.created_at` and `created_by` (backfilled from the sale) | done | V78MigrationSqlTest |
| T2 | S1 | Backend: 2..5 payments, distinct methods | done | CashRegisterSalesIntegrationTest |
| T3 | S2 | Backend: parts exposed with who/when; a correction that clears the parts keeps them in the audit | done | SaleCorrectionIntegrationTest |
| T4 | S1,S2 | Frontend: N parts and the balance prompt in checkout, who/when in the sale detail | done | checkout.test.js; browser on dev H2 |
| T5 | S3 | Electronic invoice with every part | done | Alegra sandbox accepted cash+Nequi (VALIDATED); XML shows PaymentMeansCode [10, 42]; `AlegraSandboxSplitPaymentE2ETest` |

## Log
- L1: "ey quiero que miremos con respecto al momento de pagar que pueda ser un pago mixto, por ejemplo que sea 10k en efectivo y 10k en tranferencia, como abonos a la cuenta y todo eso quede auditado, tambien en la factura, y demas que te parece que funcione asi"
- L2: user answered "Cobro en el momento" and approved starting with audit and N payments ("Sí, empieza"), leaving the electronic invoice for after a sandbox test.
- Found: `SaleCorrectionServiceImpl.changePaymentMethod` clears `sale.payments` (orphanRemoval), so today the parts are lost when the method is corrected.
- Found: `BillingCanonicalMapper` invoices a split sale with the highest-value method only.
- L3: "paga 8k en efectivo y quedaria un saldo ... salga el saldo restante y que lo paga en tranferencia o nequi" — a cash amount below the total shows what is missing and offers the other methods; the balance goes to the chosen one (S1).
- Verification: backend 2026 tests, 0 failures (1 skipped, pre-existing); frontend 610 tests, lint, build; browser on dev H2: 8.000 cash + 5.000 Nequi + 3.500 card on 16.500, stored as MIXED with 3 parts, `recordedBy` and time.
- Not verified: PostgreSQL (V78 only ran on H2), returns of a 3-part sale in the browser, the sale detail screen with the new who/when lines, independent review.
- L4: Sandbox probe done. Note: the older `AlegraSandboxInvoiceE2ETest` is red today (DIAN rules FAB11b/FAB12b): its range bounds must be the authorized 990000000..995000000, as the new test does. Not fixed here.
- L5: Credit note on a split sale now lists every means (`CreditNoteServiceImpl.paymentDetailsOf` -> `AlegraNoteClient` -> `NoteInput.paymentMethodCodes`). Sandbox: note VALIDATED, XML PaymentMeansCode [10, 42] (`AlegraSandboxSplitPaymentE2ETest`).
