package com.sciencebot.pos.sales;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface SaleFacade {
    SaleDto registerSale(CreateSaleCommand command);

    /**
     * Registra una venta de forma idempotente. Si {@code idempotencyKey} no es nulo y ya
     * existe una venta con esa clave, devuelve la venta original sin crear un duplicado
     * ni descontar inventario de nuevo.
     */
    SaleDto registerSale(CreateSaleCommand command, String idempotencyKey);

    /** Recupera una venta por su clave de idempotencia (para resolver reenvios concurrentes). */
    Optional<SaleDto> findByIdempotencyKey(String idempotencyKey);

    /**
     * Una venta del local actual. Un {@code SELLER} solo obtiene las que él registró; las de otro vendedor
     * responden como inexistentes.
     */
    Optional<SaleDto> getById(Long id);

    /** Id del usuario al que se limita la consulta: presente solo si el usuario actual es {@code SELLER}. */
    Optional<Long> restrictedSellerId();

    Page<SaleDto> searchSales(
            Long customerId,
            LocalDateTime dateFrom,
            LocalDateTime dateTo,
            Pageable pageable
    );

    /**
     * Registra la devolución de uno o varios ítems de una venta ya registrada. La venta
     * original nunca se modifica; repone stock por cada ítem devuelto y calcula el monto a
     * reembolsar a partir del precio al que se vendió cada línea.
     */
    SaleReturnDto registerReturn(Long saleId, CreateSaleReturnCommand command);

    /** Devoluciones registradas sobre una venta, más recientes primero. */
    List<SaleReturnDto> getReturnsBySale(Long saleId);

    /**
     * For billing, inside the transaction that reserves an invoice: locks the sale until it commits, so it cannot be
     * corrected in between, and refuses a voided one.
     */
    void lockForInvoicing(Long storeId, Long saleId);
}
