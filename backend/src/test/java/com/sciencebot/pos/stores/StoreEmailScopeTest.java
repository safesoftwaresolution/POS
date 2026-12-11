package com.sciencebot.pos.stores;

import com.sciencebot.pos.stores.internal.entities.StoreEntity;
import com.sciencebot.pos.stores.internal.repositories.StoreRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The query behind "an email can only be shared inside one business". */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class StoreEmailScopeTest {

    @Autowired private StoreRepository stores;

    private void save(String email, Long businessId) {
        StoreEntity store = new StoreEntity();
        store.setName("Local");
        store.setEmail(email);
        store.setBusinessId(businessId);
        stores.saveAndFlush(store);
    }

    @Test
    void anEmailUsedOnlyInTheBusinessIsNotUsedOutsideIt() {
        save("shared@x.co", 7L);
        save("shared@x.co", 7L);

        assertFalse(stores.existsByEmailOutsideBusiness("shared@x.co", 7L));
        assertTrue(stores.existsByEmailOutsideBusiness("shared@x.co", 8L));
    }

    @Test
    void aStandaloneStoreCountsAsOutsideEveryBusiness() {
        save("solo@x.co", null);

        assertTrue(stores.existsByEmailOutsideBusiness("solo@x.co", 7L));
    }
}
