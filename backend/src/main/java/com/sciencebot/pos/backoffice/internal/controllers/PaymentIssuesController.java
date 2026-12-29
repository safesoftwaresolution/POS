package com.sciencebot.pos.backoffice.internal.controllers;

import com.sciencebot.pos.backoffice.PaymentIssueDto;
import com.sciencebot.pos.backoffice.internal.repositories.PaymentIssuesDao;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/backoffice/payments")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Back Office - Pagos en línea", description = "Pagos de planes que requieren revisión manual (solo lectura)")
public class PaymentIssuesController {

    private final PaymentIssuesDao paymentIssuesDao;

    public PaymentIssuesController(PaymentIssuesDao paymentIssuesDao) {
        this.paymentIssuesDao = paymentIssuesDao;
    }

    @GetMapping("/issues")
    @Operation(summary = "Pagos en línea por revisar",
            description = "Pagos aprobados que no activaron ningún plan y pagos con monto o moneda distintos, del más "
                    + "reciente al más antiguo. El reembolso se hace en el panel de Wompi.")
    public ResponseEntity<List<PaymentIssueDto>> issues() {
        return ResponseEntity.ok(paymentIssuesDao.findAll());
    }
}
