package com.sciencebot.pos.products;

import com.sciencebot.pos.categories.CategoryDto;
import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.products.internal.entities.Product;
import com.sciencebot.pos.products.internal.repositories.ProductRepository;
import com.sciencebot.pos.products.internal.services.PresentationService;
import com.sciencebot.pos.products.internal.services.ProductServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A product that already moved (a sale, a purchase, an adjustment) keeps how it is sold, even with no stock left. */
@ExtendWith(MockitoExtension.class)
class WeighedProductFlagTest {

    @Mock private ProductRepository productRepository;
    @Mock private CategoryFacade categoryFacade;
    @Mock private PresentationService presentations;
    @Mock private InventoryFacade inventoryFacade;
    @InjectMocks private ProductServiceImpl productService;

    @BeforeEach
    void setUp() {
        TenantContext.setStoreId(1L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void aProductWithMovementsCannotSwitchToWeightEvenWithoutStock() {
        Product product = new Product();
        product.setId(7L);
        product.setStoreId(1L);
        product.setQuantityAvailable(0);
        when(productRepository.findById(7L)).thenReturn(Optional.of(product));
        when(categoryFacade.getById(1L)).thenReturn(Optional.of(mock(CategoryDto.class)));
        when(inventoryFacade.hasMovements(7L)).thenReturn(true);

        UpdateProductCommand command = new UpdateProductCommand("Carne", null, 1L, null, new BigDecimal("1"),
                new BigDecimal("2"), null, 0, null, null, null, true, null);

        assertEquals("No se puede cambiar la venta por peso de un producto que ya tiene stock, ventas, compras o "
                        + "movimientos de inventario: crea otro producto",
                assertThrows(IllegalArgumentException.class, () -> productService.updateProduct(7L, command)).getMessage());
        verify(productRepository, never()).save(any());
    }
}
