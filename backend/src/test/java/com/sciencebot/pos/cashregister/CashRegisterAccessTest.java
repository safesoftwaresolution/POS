package com.sciencebot.pos.cashregister;

import com.sciencebot.pos.cashregister.internal.entities.CashRegisterSettings;
import com.sciencebot.pos.cashregister.internal.mappers.CashSessionMapper;
import com.sciencebot.pos.cashregister.internal.repositories.CashRegisterReadDao;
import com.sciencebot.pos.cashregister.internal.repositories.CashRegisterSettingsRepository;
import com.sciencebot.pos.cashregister.internal.repositories.CashSessionRepository;
import com.sciencebot.pos.cashregister.internal.repositories.CashSessionTotalRepository;
import com.sciencebot.pos.cashregister.internal.services.CashRegisterServiceImpl;
import com.sciencebot.pos.audit.AuditFacade;
import com.sciencebot.pos.stores.StoreFacade;
import com.sciencebot.pos.users.UserFacade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** The platform administrator turns the requirement on store by store; every store starts without it. */
class CashRegisterAccessTest {

    private CashRegisterSettingsRepository settings;
    private StoreFacade stores;
    private CashRegisterServiceImpl service;

    @BeforeEach
    void setUp() {
        settings = mock(CashRegisterSettingsRepository.class);
        stores = mock(StoreFacade.class);
        service = new CashRegisterServiceImpl(mock(CashSessionRepository.class), mock(CashSessionTotalRepository.class),
                settings, mock(CashRegisterReadDao.class), new CashSessionMapper(), mock(UserFacade.class),
                mock(AuditFacade.class), stores, 24,
                mock(com.sciencebot.pos.cashregister.internal.repositories.CashMovementRepository.class),
                mock(com.sciencebot.pos.finance.FinanceFacade.class));
    }

    @Test
    void aStoreWithoutSettingsDoesNotRequireSessions() {
        when(settings.findById(5L)).thenReturn(Optional.empty());

        assertFalse(service.getAccess(5L).required());
        verify(stores).getById(5L);
    }

    @Test
    void turningItOnPersistsTheRequirementForThatStoreOnly() {
        when(settings.findById(5L)).thenReturn(Optional.empty());

        assertTrue(service.setRequired(5L, true).required());

        ArgumentCaptor<CashRegisterSettings> saved = ArgumentCaptor.forClass(CashRegisterSettings.class);
        verify(settings).save(saved.capture());
        assertEquals(5L, saved.getValue().getStoreId());
        assertTrue(saved.getValue().isRequired());
        assertNotNull(saved.getValue().getUpdatedAt());
    }

    @Test
    void anUnknownStoreIsRejectedBeforeAnythingIsSaved() {
        when(stores.getById(99L)).thenThrow(new jakarta.persistence.EntityNotFoundException("Local no encontrado"));

        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> service.setRequired(99L, true));
        verify(settings, never()).save(any());
    }
}
