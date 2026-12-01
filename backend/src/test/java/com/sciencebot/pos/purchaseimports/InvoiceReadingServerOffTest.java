package com.sciencebot.pos.purchaseimports;

import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The platform administrator may prepare stores before the server switch is turned on. */
@SpringBootTest
class InvoiceReadingServerOffTest {

    @Autowired
    private InvoiceReadingAccessFacade access;

    @MockitoBean
    private StoreFacade stores;

    @Test
    void aStoreCanBeEnabled_andTheSwitchIsReportedOff() {
        when(stores.getById(any())).thenReturn(mock(StoreDto.class));

        assertThat(access.set(73_900L, true)).isEqualTo(new InvoiceReadingAccessDto(true, false));
    }
}
