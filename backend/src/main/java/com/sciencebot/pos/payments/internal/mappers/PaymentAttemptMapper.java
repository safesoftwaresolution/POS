package com.sciencebot.pos.payments.internal.mappers;

import com.sciencebot.pos.payments.PaymentSyncDto;
import com.sciencebot.pos.payments.internal.entities.PaymentAttempt;
import org.springframework.stereotype.Component;

@Component
public class PaymentAttemptMapper {

    public PaymentSyncDto toSyncDto(PaymentAttempt attempt) {
        return new PaymentSyncDto(attempt.getReference(), attempt.getStatus(), attempt.getStatusMessage(),
                attempt.getPurpose(), attempt.getPurposeId(), attempt.getProviderTransactionId());
    }
}
