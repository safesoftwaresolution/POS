package com.sciencebot.pos.products;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.internal.entities.Product;
import com.sciencebot.pos.products.internal.repositories.ProductRepository;
import com.sciencebot.pos.users.internal.entities.User;
import com.sciencebot.pos.users.internal.repositories.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Pins belong to the signed-in user: each one sees only their own on the POS catalog. */
@SpringBootTest
@Transactional
class ProductPinTest {

    @Autowired
    private ProductFacade productFacade;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private UserRepository userRepository;

    private Long productId;

    @BeforeEach
    void setUp() {
        TenantContext.setStoreId(1L);
        user("pin-ana");
        user("pin-beto");
        productId = save(1L, "MINE");
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    private void user(String username) {
        User user = new User();
        user.setFullName(username);
        user.setUsername(username);
        user.setPassword("n/a");
        user.setRole("SELLER");
        user.setStoreId(1L);
        userRepository.save(user);
    }

    private void signIn(String username) {
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(username, "n/a", List.of()));
    }

    private Long save(long storeId, String suffix) {
        Product product = new Product();
        product.setStoreId(storeId);
        product.setInternalCode("PIN-" + System.nanoTime() + suffix);
        product.setName("Pin " + suffix);
        product.setCategoryId(1L);
        product.setPurchasePrice(BigDecimal.ONE);
        product.setSalePrice(BigDecimal.TEN);
        product.setActive(true);
        return productRepository.save(product).getId();
    }

    private boolean pinnedInCatalog() {
        return productFacade.listForPos().stream()
                .filter(p -> p.id().equals(productId)).findFirst().orElseThrow().pinned();
    }

    @Test
    void aPinIsSeenOnlyByTheUserWhoMadeIt_andCanBeRemoved() {
        signIn("pin-ana");
        productFacade.setPinned(productId, true);
        productFacade.setPinned(productId, true);
        assertEquals(true, pinnedInCatalog());

        signIn("pin-beto");
        assertEquals(false, pinnedInCatalog());
        productFacade.setPinned(productId, false);

        signIn("pin-ana");
        assertEquals(true, pinnedInCatalog());
        productFacade.setPinned(productId, false);
        assertEquals(false, pinnedInCatalog());
    }

    @Test
    void anotherStoresProductCannotBePinned() {
        signIn("pin-ana");
        Long other = save(2L, "OTHER");
        assertThrows(EntityNotFoundException.class, () -> productFacade.setPinned(other, true));
    }
}
