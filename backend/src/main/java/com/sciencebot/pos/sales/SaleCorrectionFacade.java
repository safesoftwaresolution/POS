package com.sciencebot.pos.sales;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Review requests on registered sales: a cashier asks, an administrator applies. A sale can only be corrected while its
 * cash session is open, so a closed cash count never changes. Everything runs inside the current store.
 */
public interface SaleCorrectionFacade {

    SaleCorrectionDto request(Long saleId, RequestSaleCorrectionCommand command);

    /** Newest first; a null status lists all of them. */
    Page<SaleCorrectionDto> list(SaleCorrectionStatus status, Pageable pageable);

    SaleCorrectionDto approve(Long id, ReviewSaleCorrectionCommand command);

    SaleCorrectionDto reject(Long id, ReviewSaleCorrectionCommand command);
}
