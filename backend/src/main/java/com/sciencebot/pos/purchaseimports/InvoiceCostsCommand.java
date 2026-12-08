package com.sciencebot.pos.purchaseimports;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

@Schema(description = "Lo necesario para calcular el costo por unidad de una revisión en curso")
public record InvoiceCostsCommand(
        Boolean amountsIncludeTax,
        BigDecimal invoiceDiscount,
        List<ConfirmInvoiceCommand.Item> items
) {}
