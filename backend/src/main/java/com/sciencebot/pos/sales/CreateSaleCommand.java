package com.sciencebot.pos.sales;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Schema(description = "Datos requeridos para registrar una nueva venta")
public record CreateSaleCommand(
        @Schema(description = "ID del cliente (opcional — null para venta a consumidor final; obligatorio si el pago es CREDIT)", example = "3")
        Long customerId,
        @Schema(description = "Efectivo recibido del cliente (se ignora si el pago es CREDIT)", example = "50000.00", requiredMode = Schema.RequiredMode.REQUIRED)
        BigDecimal cashReceived,
        @Schema(description = "Emitir automáticamente a DIAN (opcional — false para solo guardar en POS y emitir manualmente después)", example = "false")
        @com.fasterxml.jackson.annotation.JsonAlias("sendToFactus") Boolean sendElectronicInvoice,
        @jakarta.validation.constraints.NotEmpty @jakarta.validation.Valid
        @Schema(description = "Lista de productos a vender", requiredMode = Schema.RequiredMode.REQUIRED)
        List<CreateSaleItemCommand> items,
        @Schema(description = "Código del método de pago (valor del tema PAYMENT_METHODS: CASH, NEQUI, CARD, TRANSFER, CREDIT...). Por defecto CASH. "
                + "CREDIT = fiado: el total se suma a la deuda del cliente en vez de cobrarse.", example = "CASH")
        String paymentMethod,
        @Schema(description = "Solo para CREDIT: fecha límite de pago acordada con el cliente (por defecto, 30 días desde hoy)", example = "2026-12-01")
        LocalDate creditDueDate,
        @Schema(description = "Total que vio el cajero (opcional). Si no coincide con el que dan los precios actuales, la venta se rechaza.", example = "25000")
        BigDecimal totalAmount,
        @Schema(description = "Descuento en dinero sobre todo el tiquete (opcional). Un vendedor tiene el tope que fije su local.", example = "2000")
        BigDecimal discountAmount,
        @Schema(description = "Opcional: de dos a cinco medios de pago distintos (sin CREDIT) que sumen el total; `cashReceived` es el efectivo entregado para la parte en CASH")
        List<SalePaymentCommand> payments,
        @Schema(description = "Opcional: promoción del local que se aplica a todo el tiquete. El servidor toma su valor y lo suma "
                + "al descuento; requiere las promociones encendidas en el local.", example = "4")
        Long promotionId
) {
    /** Venta sin promoción. */
    public CreateSaleCommand(Long customerId, BigDecimal cashReceived, Boolean sendElectronicInvoice,
                             List<CreateSaleItemCommand> items, String paymentMethod, LocalDate creditDueDate,
                             BigDecimal totalAmount, BigDecimal discountAmount, List<SalePaymentCommand> payments) {
        this(customerId, cashReceived, sendElectronicInvoice, items, paymentMethod, creditDueDate, totalAmount,
                discountAmount, payments, null);
    }

    public CreateSaleCommand(Long customerId, BigDecimal cashReceived, Boolean sendElectronicInvoice,
                             List<CreateSaleItemCommand> items, String paymentMethod, LocalDate creditDueDate,
                             BigDecimal totalAmount) {
        this(customerId, cashReceived, sendElectronicInvoice, items, paymentMethod, creditDueDate, totalAmount, null, null);
    }

    /** Venta de un cliente que no informa el total mostrado. */
    public CreateSaleCommand(Long customerId, BigDecimal cashReceived, Boolean sendElectronicInvoice,
                             List<CreateSaleItemCommand> items, String paymentMethod, LocalDate creditDueDate) {
        this(customerId, cashReceived, sendElectronicInvoice, items, paymentMethod, creditDueDate, null, null, null);
    }

    /** Venta sin fecha de pago acordada (la mayoría de las ventas: contado). */
    public CreateSaleCommand(Long customerId, BigDecimal cashReceived, Boolean sendElectronicInvoice,
                             List<CreateSaleItemCommand> items, String paymentMethod) {
        this(customerId, cashReceived, sendElectronicInvoice, items, paymentMethod, null, null, null, null);
    }
}
