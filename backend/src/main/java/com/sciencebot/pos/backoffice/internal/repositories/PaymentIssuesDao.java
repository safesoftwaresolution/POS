package com.sciencebot.pos.backoffice.internal.repositories;

import com.sciencebot.pos.backoffice.PaymentIssueDto;
import com.sciencebot.pos.backoffice.PaymentIssueDto.Reason;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.List;

/**
 * Read-only query over payments, plan requests and stores (native SQL, like the rest of the back office). A payment
 * activated its plan when the request is approved with that transaction as its payment reference; any other approved
 * payment is an issue, and so is every payment whose amount or currency did not match.
 */
@Repository
public class PaymentIssuesDao {

    private final JdbcClient jdbcClient;

    public PaymentIssuesDao(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<PaymentIssueDto> findAll() {
        return jdbcClient.sql("""
                        SELECT a.reference, a.provider_transaction_id, a.store_id, s.name AS store_name, a.amount_in_cents,
                               a.environment, a.finalized_at, a.status AS payment_status, r.status AS request_status
                        FROM payment_attempts a
                        JOIN stores s ON s.id = a.store_id
                        LEFT JOIN plan_requests r ON r.id = a.purpose_id AND a.purpose = 'PLAN_REQUEST'
                        WHERE a.status = 'MISMATCH'
                           OR (a.status = 'APPROVED' AND (r.id IS NULL OR r.status <> 'APPROVED'
                               OR r.payment_reference IS NULL OR r.payment_reference <> a.provider_transaction_id))
                        ORDER BY a.finalized_at DESC, a.id DESC
                        """)
                .query((rs, i) -> {
                    Timestamp finalizedAt = rs.getTimestamp("finalized_at");
                    String requestStatus = rs.getString("request_status");
                    return new PaymentIssueDto(rs.getString("reference"), rs.getString("provider_transaction_id"),
                            rs.getLong("store_id"), rs.getString("store_name"),
                            BigDecimal.valueOf(rs.getLong("amount_in_cents"), 2), rs.getString("environment"),
                            finalizedAt == null ? null : finalizedAt.toLocalDateTime(),
                            reason(rs.getString("payment_status"), requestStatus), requestStatus);
                })
                .list();
    }

    private static Reason reason(String paymentStatus, String requestStatus) {
        if ("MISMATCH".equals(paymentStatus)) {
            return Reason.AMOUNT_MISMATCH;
        }
        if (requestStatus == null) {
            return Reason.REQUEST_MISSING;
        }
        return "APPROVED".equals(requestStatus) ? Reason.APPROVED_BY_ANOTHER_PAYMENT : Reason.REQUEST_NOT_APPROVED;
    }
}
