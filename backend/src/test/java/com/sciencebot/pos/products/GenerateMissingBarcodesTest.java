package com.sciencebot.pos.products;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.internal.entities.Product;
import com.sciencebot.pos.products.internal.repositories.ProductRepository;
import com.sciencebot.pos.products.internal.services.BarcodeGenerator;
import com.sciencebot.pos.products.internal.services.PresentationService;
import com.sciencebot.pos.products.internal.services.ProductServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GenerateMissingBarcodesTest {

    private static final Long STORE_ID = 1L;

    @Mock
    private ProductRepository productRepository;
    @Mock
    private PresentationService presentations;

    @InjectMocks
    private ProductServiceImpl productService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        TenantContext.setStoreId(STORE_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void builtCodesAreValidEan13() {
        // First code: 200 + 000000001 + check digit 5 (2*1 + 1*3 = 5 -> 10 - 5).
        assertEquals("2000000000015", BarcodeGenerator.build(1));
        assertEquals(13, BarcodeGenerator.build(123456789).length());
        assertEquals(123456789L, BarcodeGenerator.sequenceOf(BarcodeGenerator.build(123456789)));
    }

    @Test
    void sequenceOfIgnoresForeignCodes() {
        assertEquals(0, BarcodeGenerator.sequenceOf("7701234567890"));
        assertEquals(0, BarcodeGenerator.sequenceOf("200123"));
        assertEquals(0, BarcodeGenerator.sequenceOf(null));
    }

    @Test
    void numberingRunsOut() {
        assertThrows(IllegalArgumentException.class, () -> BarcodeGenerator.build(BarcodeGenerator.MAX_SEQUENCE + 1));
    }

    @Test
    void assignsDistinctCodesOnlyToProductsWithoutOne() {
        Product a = product(1L);
        Product b = product(2L);
        when(productRepository.findByStoreIdAndBarcodeIsNullOrderById(STORE_ID)).thenReturn(List.of(a, b));
        when(productRepository.findBarcodesWithPrefix(STORE_ID, "200")).thenReturn(List.of());
        when(presentations.barcodesWithPrefix(STORE_ID, "200")).thenReturn(List.of());

        int generated = productService.generateMissingBarcodes();

        assertEquals(2, generated);
        assertEquals(BarcodeGenerator.build(1), a.getBarcode());
        assertEquals(BarcodeGenerator.build(2), b.getBarcode());
        assertNotEquals(a.getBarcode(), b.getBarcode());
        verify(productRepository).saveAll(List.of(a, b));
    }

    @Test
    void continuesAfterCodesAlreadyUsedByProductsAndPresentations() {
        Product a = product(1L);
        when(productRepository.findByStoreIdAndBarcodeIsNullOrderById(STORE_ID)).thenReturn(List.of(a));
        when(productRepository.findBarcodesWithPrefix(STORE_ID, "200")).thenReturn(List.of(BarcodeGenerator.build(5)));
        when(presentations.barcodesWithPrefix(STORE_ID, "200")).thenReturn(List.of(BarcodeGenerator.build(9)));

        productService.generateMissingBarcodes();

        assertEquals(BarcodeGenerator.build(10), a.getBarcode());
    }

    @Test
    void doesNothingWhenEveryProductHasABarcode() {
        when(productRepository.findByStoreIdAndBarcodeIsNullOrderById(STORE_ID)).thenReturn(List.of());

        assertEquals(0, productService.generateMissingBarcodes());
        verify(productRepository, never()).saveAll(org.mockito.ArgumentMatchers.any());
    }

    private static Product product(Long id) {
        Product product = new Product();
        product.setId(id);
        product.setStoreId(STORE_ID);
        return product;
    }
}
