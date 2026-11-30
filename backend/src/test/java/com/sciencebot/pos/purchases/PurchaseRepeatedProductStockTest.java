package com.sciencebot.pos.purchases;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.internal.entities.Product;
import com.sciencebot.pos.products.internal.repositories.ProductRepository;
import com.sciencebot.pos.suppliers.CreateSupplierCommand;
import com.sciencebot.pos.suppliers.SupplierFacade;
import com.sciencebot.pos.users.UserDto;
import com.sciencebot.pos.users.UserFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * An invoice may list the same product twice at different costs. Saving the product entity for the second
 * cost must not write back the stock it had before the first line was added.
 */
@SpringBootTest
class PurchaseRepeatedProductStockTest {

    private static final long STORE = 61_001L;

    @Autowired
    private PurchaseFacade purchases;
    @Autowired
    private SupplierFacade suppliers;
    @Autowired
    private ProductRepository products;

    @MockitoBean(extraInterfaces = UserDetailsService.class)
    private UserFacade users;

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void bothLinesReachTheStock() {
        TenantContext.setStoreId(STORE);
        UserDto user = mock(UserDto.class);
        when(user.id()).thenReturn(1L);
        when(users.findByUsername("admin")).thenReturn(Optional.of(user));
        long supplierId = suppliers.createSupplier(
                new CreateSupplierCommand("Doble línea", "NIT-" + STORE, null, null, null, null)).id();
        var product = new Product();
        product.setStoreId(STORE);
        product.setInternalCode("TWICE-1");
        product.setName("Repetido");
        product.setCategoryId(1L);
        product.setPurchasePrice(BigDecimal.ONE);
        product.setSalePrice(new BigDecimal("100"));
        product.setQuantityAvailable(10);
        product.setActive(true);
        long productId = products.save(product).getId();

        purchases.registerPurchase(new CreatePurchaseCommand(supplierId, "T-1", List.of(
                new CreatePurchaseItemCommand(productId, 5, new BigDecimal("10")),
                new CreatePurchaseItemCommand(productId, 3, new BigDecimal("12")))));

        assertEquals(18, products.findStockById(productId));
    }
}
