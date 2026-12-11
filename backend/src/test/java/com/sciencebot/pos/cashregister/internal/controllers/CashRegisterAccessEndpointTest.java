package com.sciencebot.pos.cashregister.internal.controllers;

import com.sciencebot.pos.cashregister.CashRegisterAccessDto;
import com.sciencebot.pos.cashregister.CashRegisterFacade;
import com.sciencebot.pos.config.tenant.TenantContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CashRegisterAccessEndpointTest {

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void access_answers_for_the_store_of_the_caller() {
        CashRegisterFacade facade = mock(CashRegisterFacade.class);
        when(facade.getAccess(7L)).thenReturn(new CashRegisterAccessDto(true));
        TenantContext.setStoreId(7L);

        assertThat(new CashRegisterController(facade).access().getBody()).isEqualTo(new CashRegisterAccessDto(true));
    }
}
