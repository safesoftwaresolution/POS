package com.sciencebot.pos.sales.internal.mappers;

import com.sciencebot.pos.customers.CustomerFacade;
import com.sciencebot.pos.sales.SaleCorrectionDto;
import com.sciencebot.pos.sales.SaleCorrectionLineDto;
import com.sciencebot.pos.sales.internal.entities.Sale;
import com.sciencebot.pos.sales.internal.entities.SaleCorrectionRequest;
import com.sciencebot.pos.sales.internal.entities.SaleItem;
import com.sciencebot.pos.users.UserFacade;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

@Component
public class SaleCorrectionMapper {

    private final JsonMapper json = JsonMapper.builder().build();
    private final CustomerFacade customerFacade;
    private final UserFacade userFacade;

    public SaleCorrectionMapper(@Lazy CustomerFacade customerFacade, @Lazy UserFacade userFacade) {
        this.customerFacade = customerFacade;
        this.userFacade = userFacade;
    }

    public SaleCorrectionDto toDto(SaleCorrectionRequest request, Sale sale) {
        return new SaleCorrectionDto(request.getId(), sale.getId(), sale.getInvoiceNumber(), sale.getTotalAmount(),
                request.getType(), sale.getPaymentMethod(), sale.getCustomerId(), customerName(sale.getCustomerId()),
                request.getRequestedPaymentMethod(), request.getRequestedCustomerId(),
                customerName(request.getRequestedCustomerId()), request.getReason(), request.getStatus(),
                username(request.getRequestedBy()), request.getRequestedAt(), username(request.getReviewedBy()),
                request.getReviewedAt(), request.getReviewNote(),
                sale.getItems().stream().map(this::toLine).toList(), readLines(request.getRequestedItems()));
    }

    public SaleCorrectionLineDto toLine(SaleItem item) {
        return new SaleCorrectionLineDto(item.getProductId(), item.getPresentationId(), item.getServiceId(),
                item.getComboId(), item.getProductPromotionId(), item.getItemName(), item.getQuantity(),
                item.getUnitPrice(), item.isSoldByWeight());
    }

    public String writeLines(List<SaleCorrectionLineDto> lines) {
        return json.writeValueAsString(lines);
    }

    public List<SaleCorrectionLineDto> readLines(String lines) {
        return lines == null ? List.of() : json.readValue(lines, new TypeReference<List<SaleCorrectionLineDto>>() {
        });
    }

    private String customerName(Long id) {
        return id == null ? null : customerFacade.getById(id).map(c -> c.fullName()).orElse("Cliente Desconocido");
    }

    private String username(Long id) {
        return id == null ? null : userFacade.findUsernameById(id).orElse("Desconocido");
    }
}
