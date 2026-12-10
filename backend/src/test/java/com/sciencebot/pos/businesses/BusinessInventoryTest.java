package com.sciencebot.pos.businesses;

import com.sciencebot.pos.businesses.internal.repositories.BusinessInventoryDao;
import com.sciencebot.pos.businesses.internal.services.BusinessInventoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The owner's stock view: every branch of their business and nothing else. */
@SpringBootTest
@Transactional
class BusinessInventoryTest {

    private static final long A = 72_001L;
    private static final long B = 72_002L;
    private static final long OTHER = 72_003L;

    @Autowired private BusinessInventoryDao dao;
    @Autowired private JdbcClient jdbc;

    private BusinessInventoryService service;

    @BeforeEach
    void setUp() {
        BusinessFacade facade = mock(BusinessFacade.class);
        when(facade.findByOwnerUsername("dueno")).thenReturn(Optional.of(new BusinessDto(7L, "Mi Negocio", 5L, A,
                BillingMode.SEPARATE_TAX_ID, CatalogMode.INDEPENDENT, 3,
                List.of(new BranchDto(A, "Principal", "ACTIVE", true), new BranchDto(B, "Norte", "ACTIVE", false)), null)));
        service = new BusinessInventoryService(facade, dao);
        product(A, "ARROZ-1", "Arroz", 3, true);
        product(B, "ARROZ-2", "Arroz", 8, true);
        product(B, "CAFE-1", "Café", 0, true);
        product(A, "VIEJO-1", "Viejo", 9, false);
        product(OTHER, "ARROZ-3", "Arroz ajeno", 4, true);
    }

    private void product(long storeId, String code, String name, int quantity, boolean active) {
        jdbc.sql("INSERT INTO products (store_id, internal_code, name, category_id, purchase_price, sale_price, "
                        + "quantity_available, min_stock, active, tax_rate, created_at, updated_at) "
                        + "VALUES (:s, :c, :n, 1, 1, 2, :q, 5, :act, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)")
                .param("s", storeId).param("c", code).param("n", name).param("q", quantity).param("act", active).update();
    }

    private static List<String> codes(BranchInventoryDto page) {
        return page.items().stream().map(BranchInventoryDto.Item::internalCode).toList();
    }

    @Test
    void listsTheActiveProductsOfEveryBranch_orderedByNameThenBranch() {
        BranchInventoryDto page = service.inventory("dueno", null, null, 0, 50);

        assertEquals(List.of("ARROZ-1", "ARROZ-2", "CAFE-1"), codes(page));
        assertEquals(3, page.total());
        assertEquals("Principal", page.items().get(0).storeName());
        assertEquals(8, page.items().get(1).quantityAvailable());
    }

    @Test
    void filtersByTextIgnoringCaseAndByBranch_andPaginates() {
        assertEquals(List.of("ARROZ-1", "ARROZ-2"), codes(service.inventory("dueno", " arr ", null, 0, 50)));
        assertEquals(List.of("ARROZ-2", "CAFE-1"), codes(service.inventory("dueno", null, B, 0, 50)));
        BranchInventoryDto second = service.inventory("dueno", null, null, 1, 2);
        assertEquals(List.of("CAFE-1"), codes(second));
        assertEquals(3, second.total());
    }

    @Test
    void aStoreOfAnotherBusinessIsRejected_andSoIsAUserWithoutBusiness() {
        assertThrows(AccessDeniedException.class, () -> service.inventory("dueno", null, OTHER, 0, 50));
        assertThrows(AccessDeniedException.class, () -> service.inventory("otro", null, null, 0, 50));
    }
}
