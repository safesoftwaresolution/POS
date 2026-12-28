package com.sciencebot.pos.businesses.internal.services;

import com.sciencebot.pos.businesses.BranchDto;
import com.sciencebot.pos.businesses.BranchMovementCommand;
import com.sciencebot.pos.businesses.BranchPriceCommand;
import com.sciencebot.pos.businesses.BusinessFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.inventory.InventoryMovementDto;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.subscriptions.SubscriptionFacade;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.function.Supplier;

/**
 * Stock movements and price changes of a branch the owner is not working in. The JWT filter only checks the store of the session, so
 * the target branch is checked here the same way: of the owner's business, ACTIVE and not read-only. The change then
 * runs through the normal inventory or product flow with that branch as the store in context.
 * <p>Deliberately not transactional: the context must be switched before the inventory transaction starts.
 */
@Service
public class BusinessStockService {

    private final BusinessFacade businessFacade;
    private final InventoryFacade inventoryFacade;
    private final ProductFacade productFacade;
    private final SubscriptionFacade subscriptionFacade;

    public BusinessStockService(BusinessFacade businessFacade, InventoryFacade inventoryFacade,
                                ProductFacade productFacade, SubscriptionFacade subscriptionFacade) {
        this.businessFacade = businessFacade;
        this.inventoryFacade = inventoryFacade;
        this.productFacade = productFacade;
        this.subscriptionFacade = subscriptionFacade;
    }

    public InventoryMovementDto register(String ownerUsername, BranchMovementCommand command) {
        return inBranch(ownerUsername, command.storeId(), () -> inventoryFacade.registerMovement(
                command.productId(), command.movementType(), command.quantity(), command.reason()));
    }

    public void updatePrices(String ownerUsername, BranchPriceCommand command) {
        inBranch(ownerUsername, command.storeId(), () -> {
            productFacade.updatePrices(command.productId(), command.purchasePrice(), command.salePrice());
            return null;
        });
    }

    private <T> T inBranch(String ownerUsername, Long storeId, Supplier<T> change) {
        BranchDto branch = businessFacade.findByOwnerUsername(ownerUsername)
                .orElseThrow(() -> new AccessDeniedException("No eres dueño de un negocio."))
                .branches().stream()
                .filter(b -> b.storeId().equals(storeId))
                .findFirst()
                .orElseThrow(() -> new AccessDeniedException("La sucursal no pertenece a tu negocio."));
        if (!"ACTIVE".equals(branch.status())) {
            throw new AccessDeniedException("La sucursal no está activa.");
        }
        if (subscriptionFacade.isReadOnly(branch.storeId())) {
            throw new AccessDeniedException("La suscripción de la sucursal venció: solo se puede consultar.");
        }
        Long sessionStore = TenantContext.getStoreId();
        TenantContext.setStoreId(branch.storeId());
        try {
            return change.get();
        } finally {
            TenantContext.setStoreId(sessionStore);
        }
    }
}
