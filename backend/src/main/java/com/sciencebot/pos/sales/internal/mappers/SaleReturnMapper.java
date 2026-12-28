package com.sciencebot.pos.sales.internal.mappers;

import com.sciencebot.pos.sales.SaleReturnDto;
import com.sciencebot.pos.sales.SaleReturnItemDto;
import com.sciencebot.pos.sales.internal.entities.SaleReturn;
import com.sciencebot.pos.sales.internal.entities.SaleItem;
import com.sciencebot.pos.sales.internal.entities.SaleReturnItem;
import com.sciencebot.pos.sales.internal.repositories.SaleItemRepository;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.services.ServiceFacade;
import com.sciencebot.pos.users.UserFacade;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.stream.Collectors;

@Component
public class SaleReturnMapper {

    private final ProductFacade productFacade;
    private final ServiceFacade serviceFacade;
    private final UserFacade userFacade;
    private final SaleItemRepository saleItemRepository;

    public SaleReturnMapper(@Lazy ProductFacade productFacade, @Lazy ServiceFacade serviceFacade,
                            @Lazy UserFacade userFacade, SaleItemRepository saleItemRepository) {
        this.saleItemRepository = saleItemRepository;
        this.productFacade = productFacade;
        this.serviceFacade = serviceFacade;
        this.userFacade = userFacade;
    }

    public SaleReturnDto toDto(SaleReturn saleReturn, String saleInvoiceNumber) {
        if (saleReturn == null) {
            return null;
        }

        String username = userFacade.findUsernameById(saleReturn.getUserId()).orElse("Desconocido");

        List<SaleReturnItemDto> itemDtos = saleReturn.getItems().stream()
                .map(this::toDto)
                .collect(Collectors.toList());

        return new SaleReturnDto(
                saleReturn.getId(),
                saleReturn.getSaleId(),
                saleInvoiceNumber,
                saleReturn.getReason(),
                saleReturn.getTotalRefund(),
                username,
                saleReturn.getCreatedAt(),
                itemDtos
        );
    }

    private SaleReturnItemDto toDto(SaleReturnItem item) {
        String productName;
        if (item.getServiceId() != null) {
            productName = serviceFacade.getById(item.getServiceId()).map(sv -> sv.name()).orElse("Servicio Desconocido");
        } else if (item.getProductId() != null) {
            productName = productFacade.getById(item.getProductId()).map(p -> p.name()).orElse("Producto Desconocido");
        } else {
            // A combo line: neither product nor service; its name is the copy kept on the sale line.
            productName = saleItemRepository.findById(item.getSaleItemId())
                    .map(SaleItem::getItemName).orElse("Combo Desconocido");
        }

        return new SaleReturnItemDto(
                item.getSaleItemId(),
                item.getProductId(),
                productName,
                item.getQuantity(),
                item.getUnitPrice(),
                item.getSubtotal(),
                item.getServiceId()
        );
    }
}
