package com.sciencebot.pos.stores;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.internal.entities.PlanEntity;
import com.sciencebot.pos.stores.internal.entities.PlanExtraPack;
import com.sciencebot.pos.stores.internal.entities.StoreDocumentEntity;
import com.sciencebot.pos.stores.internal.entities.StoreEntity;
import com.sciencebot.pos.stores.internal.mappers.PlanMapper;
import com.sciencebot.pos.stores.internal.mappers.StoreMapper;
import com.sciencebot.pos.stores.internal.repositories.StoreCategoryRepository;
import com.sciencebot.pos.stores.internal.repositories.StoreDocumentRepository;
import com.sciencebot.pos.stores.internal.repositories.StorePurgeDao;
import com.sciencebot.pos.stores.internal.repositories.StoreRepository;
import com.sciencebot.pos.stores.internal.services.StoreServiceImpl;
import com.sciencebot.pos.notifications.NotificationFacade;
import com.sciencebot.pos.storage.StorageFacade;
import com.sciencebot.pos.storage.StorageUploadResult;
import com.sciencebot.pos.users.UserDto;
import com.sciencebot.pos.users.UserFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.mockito.Spy;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class StoreServiceImplTest {

    @Mock private StoreRepository storeRepository;
    @Mock private StoreCategoryRepository categoryRepository;
    @Mock private StoreDocumentRepository documentRepository;
    @Mock private StoreMapper storeMapper;
    @Spy private PlanMapper planMapper = new PlanMapper();
    @Mock private UserFacade userFacade;
    @Mock private StorageFacade storageFacade;
    @Mock private com.sciencebot.pos.storage.PrivateStorageFacade privateStorage;
    @Mock private NotificationFacade notificationFacade;
    @Mock private com.sciencebot.pos.stores.internal.repositories.StoreStatusAuditRepository statusAuditRepository;
    @Mock private com.sciencebot.pos.stores.internal.repositories.StoreStatusAuditQueryDao statusAuditQueryDao;
    @Mock private com.sciencebot.pos.stores.internal.repositories.StorePurgeDao storePurgeDao;
    @Mock private com.sciencebot.pos.stores.internal.repositories.StoreUserAuditRepository storeUserAuditRepository;
    @Mock private com.sciencebot.pos.stores.internal.repositories.PlanRepository planRepository;
    @Mock private com.sciencebot.pos.stores.internal.repositories.PlanExtraPackRepository planExtraPackRepository;
    @Mock private com.sciencebot.pos.stores.internal.services.StoreApprovalMailer approvalMailer;
    @Mock private com.sciencebot.pos.settings.SettingsFacade settingsFacade;
    @Mock private org.springframework.context.ApplicationEventPublisher eventPublisher;
    @Mock private com.sciencebot.pos.stores.PlanStoreResolver planStores;
    @InjectMocks private StoreServiceImpl storeService;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    void getMetrics_ReturnsAggregatedMetrics() {
        when(storeRepository.count()).thenReturn(10L);
        when(storeRepository.countByStatus("ACTIVE")).thenReturn(7L);
        when(storeRepository.countByStatus("INACTIVE")).thenReturn(1L);
        when(storeRepository.countByStatus("PENDING_VERIFICATION")).thenReturn(1L);
        when(storeRepository.countByStatus("SUSPENDED")).thenReturn(1L);
        when(storeRepository.countByEmailVerifiedTrue()).thenReturn(6L);

        StoreMetricsDto metrics = storeService.getMetrics();

        assertNotNull(metrics);
        assertEquals(10L, metrics.totalStores());
        assertEquals(7L, metrics.activeStores());
        assertEquals(1L, metrics.inactiveStores());
        assertEquals(1L, metrics.pendingVerification());
        assertEquals(1L, metrics.suspended());
        assertEquals(6L, metrics.emailVerified());
    }

    @Test
    void createStore_Success() {
        CreateStoreCommand command = new CreateStoreCommand("Tienda 1", 1L, "3001234567", "tienda1@test.com", "https://tienda1.com", "Calle 1", "900123");
        when(storeRepository.existsByEmail("tienda1@test.com")).thenReturn(false);

        StoreEntity saved = new StoreEntity();
        saved.setId(1L);
        saved.setName("Tienda 1");
        saved.setEmail("tienda1@test.com");
        when(storeRepository.save(any(StoreEntity.class))).thenReturn(saved);

        StoreDto dto = new StoreDto(1L, "Tienda 1", 1L, "Retail", "3001234567", "tienda1@test.com", "https://tienda1.com", "Calle 1", "900123", "PENDING_VERIFICATION", false, null, null, "BASIC", "RETAIL", "DEFAULT", java.util.List.of("RETAIL"), java.util.List.of());
        when(storeMapper.toDto(any(), any())).thenReturn(dto);

        StoreDto result = storeService.createStore(command);
        assertNotNull(result);
        assertEquals(1L, result.id());
        assertEquals("Tienda 1", result.name());
        verify(storeRepository, times(1)).save(any(StoreEntity.class));
    }

    @Test
    void changeStatus_ValidStatus_Success() {
        StoreEntity entity = new StoreEntity();
        entity.setId(1L);
        entity.setStatus("PENDING_VERIFICATION");

        when(storeRepository.findById(1L)).thenReturn(Optional.of(entity));
        when(storeRepository.save(any())).thenReturn(entity);
        when(storeMapper.toDto(any(), any())).thenReturn(new StoreDto(1L, "Tienda", null, null, null, "t@test.com", null, null, null, "ACTIVE", false, null, null, "BASIC", "RETAIL", "DEFAULT", java.util.List.of("RETAIL"), java.util.List.of()));

        StoreDto result = storeService.changeStatus(1L, "ACTIVE");
        assertNotNull(result);
        assertEquals("ACTIVE", result.status());
    }

    private StoreEntity storeInStatus(String status) {
        StoreEntity entity = new StoreEntity();
        entity.setId(1L);
        entity.setName("Arqueo");
        entity.setEmail("local@test.com");
        entity.setStatus(status);
        when(storeRepository.findById(1L)).thenReturn(Optional.of(entity));
        when(storeRepository.save(any())).thenReturn(entity);
        when(storeMapper.toDto(any(), any())).thenReturn(new StoreDto(1L, "Arqueo", null, null, null, "local@test.com", null, null, null, "ACTIVE", false, null, null, "BASIC", "RETAIL", "DEFAULT", java.util.List.of("RETAIL"), java.util.List.of()));
        return entity;
    }

    @Test
    void changeStatus_ApprovingAPendingStore_EmailsItsAdministrators() {
        storeInStatus("PENDING_VERIFICATION");
        when(userFacade.listActiveByStoreAndRoles(1L, List.of("ADMINISTRATOR"))).thenReturn(List.of(
                new UserDto(7L, "Dueno", "dueno", "dueno@test.com", "ADMINISTRATOR", true, 1L, true)));

        storeService.changeStatus(1L, "ACTIVE");

        verify(approvalMailer).sendApproved("Arqueo", List.of("dueno@test.com"));
    }

    @Test
    void changeStatus_ApprovingAStoreWithoutAdministrators_FallsBackToTheStoreEmail() {
        storeInStatus("PENDING_VERIFICATION");
        when(userFacade.listActiveByStoreAndRoles(1L, List.of("ADMINISTRATOR"))).thenReturn(List.of());

        storeService.changeStatus(1L, "ACTIVE");

        verify(approvalMailer).sendApproved("Arqueo", List.of("local@test.com"));
    }

    @Test
    void changeStatus_ReactivatingASuspendedStoreOrSuspendingOne_SendsNoApprovalEmail() {
        storeInStatus("SUSPENDED");
        storeService.changeStatus(1L, "ACTIVE");

        storeInStatus("ACTIVE");
        storeService.changeStatus(1L, "SUSPENDED");

        verifyNoInteractions(approvalMailer);
    }

    @Test
    void changeStatus_ApprovingAPendingStore_PublishesStoreApprovedEvent() {
        storeInStatus("PENDING_VERIFICATION");

        storeService.changeStatus(1L, "ACTIVE");

        verify(eventPublisher).publishEvent(new StoreApprovedEvent(1L, "Arqueo"));
    }

    @Test
    void changeStatus_ApprovingARejectedStoreDirectly_PublishesStoreApprovedEventButSendsNoApprovalEmail() {
        storeInStatus("REJECTED");

        storeService.changeStatus(1L, "ACTIVE");

        verify(eventPublisher).publishEvent(new StoreApprovedEvent(1L, "Arqueo"));
        verifyNoInteractions(approvalMailer);
    }

    @Test
    void changeStatus_AnyOtherTransition_PublishesNoStoreApprovedEvent() {
        storeInStatus("SUSPENDED");
        storeService.changeStatus(1L, "ACTIVE");

        storeInStatus("INACTIVE");
        storeService.changeStatus(1L, "ACTIVE");

        storeInStatus("ACTIVE");
        storeService.changeStatus(1L, "ACTIVE");

        storeInStatus("PENDING_VERIFICATION");
        storeService.changeStatus(1L, "PENDING_VERIFICATION");

        storeInStatus("PENDING_VERIFICATION");
        storeService.changeStatus(1L, "REJECTED");

        storeInStatus("ACTIVE");
        storeService.changeStatus(1L, "SUSPENDED");

        verifyNoInteractions(eventPublisher);
    }

    @Test
    void changeStatus_InvalidStatus_ThrowsException() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> storeService.changeStatus(1L, "INVALID"));
        assertTrue(ex.getMessage().contains("Estado invalido"));
    }

    @Test
    void registerOwnStore_Success_AssignsStoreToOwner() {
        CreateStoreCommand command = new CreateStoreCommand("Tienda 1", 1L, "3001234567", "tienda1@test.com", "https://tienda1.com", "Calle 1", "900123");
        UserDto owner = new UserDto(5L, "Carlos", "carlos", "carlos@test.com", "ADMINISTRATOR", true, null, true);
        when(userFacade.findByUsername("carlos")).thenReturn(Optional.of(owner));
        when(storeRepository.existsByEmail("tienda1@test.com")).thenReturn(false);

        StoreEntity saved = new StoreEntity();
        saved.setId(9L);
        saved.setName("Tienda 1");
        when(storeRepository.save(any(StoreEntity.class))).thenReturn(saved);
        when(storeMapper.toDto(any(), any())).thenReturn(
                new StoreDto(9L, "Tienda 1", 1L, "Retail", "3001234567", "tienda1@test.com", "https://tienda1.com", "Calle 1", "900123", "PENDING_VERIFICATION", false, null, null, "BASIC", "RETAIL", "DEFAULT", java.util.List.of("RETAIL"), java.util.List.of()));

        StoreDto result = storeService.registerOwnStore("carlos", command);

        assertNotNull(result);
        assertEquals(9L, result.id());
        verify(userFacade, times(1)).assignStore(5L, 9L);
        verify(settingsFacade).seedSettings(9L, new com.sciencebot.pos.settings.SettingsDto(
                "Tienda 1", "Calle 1", "3001234567", "900123", "tienda1@test.com", null));
    }

    @Test
    void registerOwnStore_OwnerAlreadyHasStore_ThrowsException() {
        CreateStoreCommand command = new CreateStoreCommand("Tienda 1", 1L, "3001234567", "tienda1@test.com", "https://tienda1.com", "Calle 1", "900123");
        UserDto owner = new UserDto(5L, "Carlos", "carlos", "carlos@test.com", "ADMINISTRATOR", true, 2L, true);
        when(userFacade.findByUsername("carlos")).thenReturn(Optional.of(owner));

        assertThrows(IllegalArgumentException.class, () -> storeService.registerOwnStore("carlos", command));
        verify(storeRepository, never()).save(any());
    }

    @Test
    void registerOwnStore_NotAdministrator_ThrowsAccessDenied() {
        CreateStoreCommand command = new CreateStoreCommand("Tienda 1", 1L, "3001234567", "tienda1@test.com", "https://tienda1.com", "Calle 1", "900123");
        UserDto owner = new UserDto(5L, "Sofia", "sofia", "sofia@test.com", "SELLER", true, 1L, true);
        when(userFacade.findByUsername("sofia")).thenReturn(Optional.of(owner));

        assertThrows(AccessDeniedException.class, () -> storeService.registerOwnStore("sofia", command));
    }

    @Test
    void rejectStore_WithReason_Success() {
        StoreEntity entity = new StoreEntity();
        entity.setId(1L);
        entity.setStatus("PENDING_VERIFICATION");

        when(storeRepository.findById(1L)).thenReturn(Optional.of(entity));
        when(storeRepository.save(any())).thenReturn(entity);
        when(storeMapper.toDto(any(), any())).thenReturn(
                new StoreDto(1L, "Tienda", null, null, null, "t@test.com", null, null, null, "REJECTED", false, "Documentos incompletos", null, "BASIC", "RETAIL", "DEFAULT", java.util.List.of("RETAIL"), java.util.List.of()));

        StoreDto result = storeService.rejectStore(1L, "Documentos incompletos");

        assertNotNull(result);
        assertEquals("REJECTED", result.status());
        assertEquals("Documentos incompletos", result.rejectionReason());
    }

    @Test
    void rejectStore_EmailsItsAdministratorsWithTheReason() {
        storeInStatus("PENDING_VERIFICATION");
        when(userFacade.listActiveByStoreAndRoles(1L, List.of("ADMINISTRATOR"))).thenReturn(List.of(
                new UserDto(7L, "Dueno", "dueno", "dueno@test.com", "ADMINISTRATOR", true, 1L, true)));

        storeService.rejectStore(1L, "Falta el NIT");

        verify(approvalMailer).sendRejected("Arqueo", "Falta el NIT", List.of("dueno@test.com"));
    }

    @Test
    void resubmitOwnStore_RejectedStore_GoesBackToPendingClearsTheReasonAndAudits() {
        StoreEntity store = storeInStatus("REJECTED");
        store.setRejectionReason("Falta el NIT");
        when(userFacade.findByUsername("dueno")).thenReturn(Optional.of(
                new UserDto(7L, "Dueno", "dueno", "dueno@test.com", "ADMINISTRATOR", true, 1L, true)));

        storeService.resubmitOwnStore("dueno");

        assertEquals("PENDING_VERIFICATION", store.getStatus());
        assertNull(store.getRejectionReason());
        verify(storeRepository).save(store);
        verify(statusAuditRepository).save(argThat(a -> "REJECTED".equals(a.getPreviousStatus())
                && "PENDING_VERIFICATION".equals(a.getNewStatus())));
    }

    @Test
    void resubmitOwnStore_StoreThatIsNotRejected_IsRefused() {
        StoreEntity store = storeInStatus("PENDING_VERIFICATION");
        when(userFacade.findByUsername("dueno")).thenReturn(Optional.of(
                new UserDto(7L, "Dueno", "dueno", "dueno@test.com", "ADMINISTRATOR", true, 1L, true)));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> storeService.resubmitOwnStore("dueno"));

        assertEquals("Solo un local rechazado se puede reenviar a revisión.", ex.getMessage());
        assertEquals("PENDING_VERIFICATION", store.getStatus());
        verify(storeRepository, never()).save(any());
    }

    private StoreEntity storeWithStatus(String status) {
        StoreEntity store = new StoreEntity();
        store.setId(5L);
        store.setName("Tienda Rechazada");
        store.setEmail("rechazada@test.com");
        store.setTaxId("900555");
        store.setStatus(status);
        store.setRejectionReason("Documentos ilegibles");
        return store;
    }

    private UserDto candidateOwner(boolean verified, Long storeId, String role) {
        return new UserDto(21L, "Dueno Libre", "dueno.libre", "libre@test.com", role, true, storeId, verified);
    }

    @Test
    void assignOwner_Success_AssignsAndAuditsWithSnapshot() {
        when(storeRepository.findById(5L)).thenReturn(Optional.of(storeWithStatus("ACTIVE")));
        when(userFacade.getById(21L)).thenReturn(candidateOwner(true, null, "ADMINISTRATOR"));
        when(userFacade.listActiveByStoreAndRoles(5L, List.of("ADMINISTRATOR"))).thenReturn(List.of());

        storeService.assignOwner(5L, 21L);

        verify(userFacade).assignStore(21L, 5L);
        var captor = org.mockito.ArgumentCaptor.forClass(com.sciencebot.pos.stores.internal.entities.StoreUserAuditEntity.class);
        verify(storeUserAuditRepository).save(captor.capture());
        assertEquals("OWNER_ASSIGNED", captor.getValue().getAction());
        assertEquals(5L, captor.getValue().getStoreId());
        assertEquals("Tienda Rechazada", captor.getValue().getStoreName());
        assertEquals(21L, captor.getValue().getUserId());
        assertEquals("dueno.libre", captor.getValue().getUsername());
        assertEquals("ADMINISTRATOR", captor.getValue().getRole());
    }

    @Test
    void assignOwner_StoreAlreadyHasAnAdministrator_IsRefused() {
        when(storeRepository.findById(5L)).thenReturn(Optional.of(storeWithStatus("ACTIVE")));
        when(userFacade.getById(21L)).thenReturn(candidateOwner(true, null, "ADMINISTRATOR"));
        when(userFacade.listActiveByStoreAndRoles(5L, List.of("ADMINISTRATOR")))
                .thenReturn(List.of(candidateOwner(true, 5L, "ADMINISTRATOR")));

        assertThrows(IllegalArgumentException.class, () -> storeService.assignOwner(5L, 21L));

        verify(userFacade, never()).assignStore(anyLong(), anyLong());
        verifyNoInteractions(storeUserAuditRepository);
    }

    @Test
    void assignOwner_UserAlreadyHasStoreOrIsNotAdministratorOrUnverified_IsRefused() {
        when(storeRepository.findById(5L)).thenReturn(Optional.of(storeWithStatus("ACTIVE")));

        when(userFacade.getById(21L)).thenReturn(candidateOwner(true, 9L, "ADMINISTRATOR"));
        assertThrows(IllegalArgumentException.class, () -> storeService.assignOwner(5L, 21L));

        when(userFacade.getById(21L)).thenReturn(candidateOwner(true, null, "SELLER"));
        assertThrows(IllegalArgumentException.class, () -> storeService.assignOwner(5L, 21L));

        when(userFacade.getById(21L)).thenReturn(candidateOwner(false, null, "ADMINISTRATOR"));
        assertThrows(IllegalArgumentException.class, () -> storeService.assignOwner(5L, 21L));

        verify(userFacade, never()).assignStore(anyLong(), anyLong());
    }

    @Test
    void assignOwner_RejectedStoreOrUnknownStore_IsRefused() {
        when(storeRepository.findById(5L)).thenReturn(Optional.of(storeWithStatus("REJECTED")));
        assertThrows(IllegalArgumentException.class, () -> storeService.assignOwner(5L, 21L));

        when(storeRepository.findById(9L)).thenReturn(Optional.empty());
        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> storeService.assignOwner(9L, 21L));
    }

    private PlanEntity plan(String code, String name, int extra, int order) {
        var p = new PlanEntity();
        p.setCode(code);
        p.setName(name);
        p.setMaxAdditionalUsers(extra);
        p.setSortOrder(order);
        return p;
    }

    @Test
    void listPlans_ReturnsPlansWithTotalActiveUserCap() {
        when(planRepository.findAllByOrderBySortOrderAsc()).thenReturn(List.of(plan("BASIC", "Básico", 1, 1), plan("PRO", "Pro", 10, 3)));

        List<PlanDto> plans = storeService.listPlans();

        assertEquals(2, plans.size());
        assertEquals("BASIC", plans.get(0).code());
        assertEquals(1, plans.get(0).maxAdditionalUsers());
        assertEquals(2, plans.get(0).maxActiveUsers());
        assertEquals(11, plans.get(1).maxActiveUsers());
    }


    @Test
    void listPlans_ReturnsPricesAndKeepsRepositoryOrder() {
        var basic = plan("BASIC", "Básico", 1, 1);
        basic.setMonthlyPrice(new BigDecimal("49000.00"));
        var pro = plan("PRO", "Pro", 10, 3);
        when(planRepository.findAllByOrderBySortOrderAsc()).thenReturn(List.of(basic, pro));

        List<PlanDto> plans = storeService.listPlans();

        assertEquals(List.of("BASIC", "PRO"), plans.stream().map(PlanDto::code).toList());
        assertEquals(new BigDecimal("49000.00"), plans.get(0).monthlyPrice());
        assertNull(plans.get(0).yearlyPrice());
        assertNull(plans.get(1).monthlyPrice());
    }

    private static UpdatePlanCommand.ExtraPack extraPack(int documents, String price) {
        return new UpdatePlanCommand.ExtraPack(documents, new BigDecimal(price));
    }

    private static UpdatePlanCommand command(String name, int users, String monthly, String yearly, Integer docs,
                                             boolean billing, UpdatePlanCommand.ExtraPack... packs) {
        return new UpdatePlanCommand(name, users, monthly == null ? null : new BigDecimal(monthly),
                yearly == null ? null : new BigDecimal(yearly), docs, billing, List.of(packs));
    }

    private PlanExtraPack storedPack(String planCode, int documents, String price) {
        var pack = new PlanExtraPack();
        pack.setPlanCode(planCode);
        pack.setDocuments(documents);
        pack.setPrice(new BigDecimal(price));
        return pack;
    }

    @Test
    void listPlans_IncludesDocumentsBillingAndTheOrderedPacksOfEachPlan() {
        var standard = plan("STANDARD", "Negocio", 4, 2);
        standard.setIncludedDocumentsPerYear(300);
        standard.setBillingIncluded(true);
        var basic = plan("BASIC", "Emprendedor", 1, 1);
        when(planRepository.findAllByOrderBySortOrderAsc()).thenReturn(List.of(basic, standard));
        when(planExtraPackRepository.findAllByOrderByPlanCodeAscDocumentsAsc()).thenReturn(List.of(
                storedPack("STANDARD", 60, "26000.00"), storedPack("STANDARD", 140, "60000.00")));

        List<PlanDto> plans = storeService.listPlans();

        assertEquals(List.of("BASIC", "STANDARD"), plans.stream().map(PlanDto::code).toList());
        assertNull(plans.get(0).includedDocumentsPerYear());
        assertFalse(plans.get(0).billingIncluded());
        assertEquals(List.of(), plans.get(0).extraPacks());
        assertEquals(300, plans.get(1).includedDocumentsPerYear());
        assertTrue(plans.get(1).billingIncluded());
        assertEquals(List.of(new PlanExtraPackDto(60, new BigDecimal("26000.00")),
                new PlanExtraPackDto(140, new BigDecimal("60000.00"))), plans.get(1).extraPacks());
    }

    @Test
    void updatePlan_ReplacesEverything_NormalizesCode_TrimsName_AndReturnsDto() {
        var pro = plan("PRO", "Pro", 10, 3);
        pro.setMonthlyPrice(new BigDecimal("1.00"));
        when(planRepository.findByCodeForUpdate("PRO")).thenReturn(Optional.of(pro));
        when(planRepository.save(any(PlanEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(planExtraPackRepository.findByPlanCodeOrderByDocumentsAsc("PRO")).thenReturn(List.of());

        PlanDto dto = storeService.updatePlan(" pro ", command("  Profesional  ", 12, "89900.00", "899000.00", 1500, true,
                extraPack(140, "60000.00"), extraPack(60, "26000.00")));

        assertEquals("Profesional", pro.getName());
        assertEquals(12, pro.getMaxAdditionalUsers());
        assertEquals(3, pro.getSortOrder());
        assertEquals("PRO", pro.getCode());
        assertEquals(new BigDecimal("89900.00"), pro.getMonthlyPrice());
        assertEquals(new BigDecimal("899000.00"), pro.getYearlyPrice());
        assertEquals(1500, pro.getIncludedDocumentsPerYear());
        assertTrue(pro.isBillingIncluded());
        assertEquals("Profesional", dto.name());
        assertEquals(13, dto.maxActiveUsers());
        assertEquals(List.of(new PlanExtraPackDto(60, new BigDecimal("26000.00")),
                new PlanExtraPackDto(140, new BigDecimal("60000.00"))), dto.extraPacks());
        verifyNoInteractions(statusAuditRepository);
    }

    @Test
    void updatePlan_ReplacesPacksInOneTransaction_DeletingAndFlushingBeforeInserting() throws NoSuchMethodException {
        var pro = plan("PRO", "Pro", 10, 3);
        var oldPack = storedPack("PRO", 60, "26000.00");
        var otherOldPack = storedPack("PRO", 140, "60000.00");
        when(planRepository.findByCodeForUpdate("PRO")).thenReturn(Optional.of(pro));
        when(planRepository.save(any(PlanEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(planExtraPackRepository.findByPlanCodeOrderByDocumentsAsc("PRO")).thenReturn(List.of(oldPack, otherOldPack));

        // Same documents as an existing pack but another price: the unique key forces delete-then-insert.
        PlanDto dto = storeService.updatePlan("PRO", command("Pro", 10, null, null, null, false, extraPack(60, "27000.00")));

        var order = inOrder(planRepository, planExtraPackRepository);
        order.verify(planRepository).findByCodeForUpdate("PRO");
        order.verify(planExtraPackRepository).findByPlanCodeOrderByDocumentsAsc("PRO");
        order.verify(planExtraPackRepository).deleteByPlanCode("PRO");
        var saved = org.mockito.ArgumentCaptor.forClass(List.class);
        order.verify(planExtraPackRepository).saveAll(saved.capture());
        @SuppressWarnings("unchecked")
        List<PlanExtraPack> inserted = saved.getValue();
        assertEquals(1, inserted.size());
        assertEquals("PRO", inserted.get(0).getPlanCode());
        assertEquals(60, inserted.get(0).getDocuments());
        assertEquals(new BigDecimal("27000.00"), inserted.get(0).getPrice());
        assertEquals(List.of(new PlanExtraPackDto(60, new BigDecimal("27000.00"))), dto.extraPacks());
        assertTrue(StoreServiceImpl.class.getMethod("updatePlan", String.class, UpdatePlanCommand.class)
                .isAnnotationPresent(org.springframework.transaction.annotation.Transactional.class));
    }

    @Test
    void updatePlan_NullsAndANullPackList_ClearPricesDocumentsAndPacks() {
        var pro = plan("PRO", "Pro", 10, 3);
        pro.setMonthlyPrice(new BigDecimal("1.00"));
        pro.setYearlyPrice(new BigDecimal("2.00"));
        pro.setIncludedDocumentsPerYear(1500);
        pro.setBillingIncluded(true);
        var oldPack = storedPack("PRO", 60, "26000.00");
        when(planRepository.findByCodeForUpdate("PRO")).thenReturn(Optional.of(pro));
        when(planRepository.save(any(PlanEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(planExtraPackRepository.findByPlanCodeOrderByDocumentsAsc("PRO")).thenReturn(List.of(oldPack));

        PlanDto dto = storeService.updatePlan("PRO",
                new UpdatePlanCommand("Pro", 10, null, null, null, false, null));

        assertNull(pro.getMonthlyPrice());
        assertNull(pro.getYearlyPrice());
        assertNull(pro.getIncludedDocumentsPerYear());
        assertFalse(pro.isBillingIncluded());
        assertNull(dto.monthlyPrice());
        assertNull(dto.includedDocumentsPerYear());
        assertFalse(dto.billingIncluded());
        assertEquals(List.of(), dto.extraPacks());
        verify(planExtraPackRepository).deleteByPlanCode("PRO");
        var saved = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(planExtraPackRepository).saveAll(saved.capture());
        assertTrue(saved.getValue().isEmpty());
    }

    @Test
    void updatePlan_UnknownPlan_Is404AndSavesNothing() {
        when(planRepository.findByCodeForUpdate("NOPE")).thenReturn(Optional.empty());
        var valid = command("X", 1, null, null, null, false);

        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> storeService.updatePlan("nope", valid));
        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> storeService.updatePlan(" ", valid));
        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> storeService.updatePlan(null, valid));
        verify(planRepository, never()).save(any(PlanEntity.class));
        verifyNoInteractions(planExtraPackRepository);
    }

    @Test
    void updatePlan_DuplicatePackDocuments_Is400AndChangesNothing() {
        var pro = plan("PRO", "Pro", 10, 3);
        when(planRepository.findByCodeForUpdate("PRO")).thenReturn(Optional.of(pro));

        var ex = assertThrows(IllegalArgumentException.class, () -> storeService.updatePlan("PRO",
                command("Otro", 3, "5.00", null, null, true, extraPack(60, "1.00"), extraPack(60, "2.00"))));

        assertEquals("Los paquetes no pueden repetir la cantidad de documentos", ex.getMessage());
        assertEquals("Pro", pro.getName());
        verify(planRepository, never()).save(any(PlanEntity.class));
        verify(planExtraPackRepository, never()).deleteByPlanCode(any());
        verify(planExtraPackRepository, never()).saveAll(any());
    }

    /** Billing without a number of documents would mean no limit (DocumentQuotaService): it must be explicit. */
    @Test
    void updatePlan_BillingWithoutDocuments_Is400AndChangesNothing() {
        var pro = plan("PRO", "Pro", 10, 3);
        when(planRepository.findByCodeForUpdate("PRO")).thenReturn(Optional.of(pro));

        var ex = assertThrows(IllegalArgumentException.class, () -> storeService.updatePlan("PRO",
                command("Otro", 3, "5.00", null, null, true)));

        assertEquals("Un plan con facturación electrónica debe indicar cuántos documentos incluye por año", ex.getMessage());
        assertEquals("Pro", pro.getName());
        verify(planRepository, never()).save(any(PlanEntity.class));
        verify(planExtraPackRepository, never()).deleteByPlanCode(any());
        verify(planExtraPackRepository, never()).saveAll(any());
    }

    @Test
    void updatePlan_BlankNameOrMissingMandatoryFields_Is400AndChangesNothing() {
        var pro = plan("PRO", "Pro", 10, 3);
        when(planRepository.findByCodeForUpdate("PRO")).thenReturn(Optional.of(pro));

        assertThrows(IllegalArgumentException.class, () -> storeService.updatePlan("PRO", command("   ", 1, null, null, null, false)));
        assertThrows(IllegalArgumentException.class, () -> storeService.updatePlan("PRO",
                new UpdatePlanCommand("Pro", null, null, null, null, false, null)));
        assertThrows(IllegalArgumentException.class, () -> storeService.updatePlan("PRO",
                new UpdatePlanCommand("Pro", 1, null, null, null, null, null)));
        assertThrows(IllegalArgumentException.class, () -> storeService.updatePlan("PRO", null));
        verify(planRepository, never()).save(any(PlanEntity.class));
        verify(planExtraPackRepository, never()).saveAll(any());
    }

    @Test
    void getOwnPlanCatalog_ReturnsCurrentPlanOfTheTenantStoreAndOrderedCatalog() {
        StoreEntity store = storeWithStatus("ACTIVE");
        store.setPlanCode("STANDARD");
        TenantContext.setStoreId(5L);
        when(storeRepository.findById(5L)).thenReturn(Optional.of(store));
        when(planRepository.findAllByOrderBySortOrderAsc()).thenReturn(List.of(plan("BASIC", "Básico", 1, 1), plan("STANDARD", "Estándar", 4, 2)));

        StorePlanCatalogDto catalog = storeService.getOwnPlanCatalog();

        assertEquals("STANDARD", catalog.currentPlanCode());
        assertEquals(List.of("BASIC", "STANDARD"), catalog.plans().stream().map(PlanDto::code).toList());
        assertEquals(5, catalog.plans().get(1).maxActiveUsers());
    }

    @Test
    void getOwnPlanCatalog_NoStoreInContextOrUnknownStore_Is404() {
        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> storeService.getOwnPlanCatalog());

        TenantContext.setStoreId(9L);
        when(storeRepository.findById(9L)).thenReturn(Optional.empty());
        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> storeService.getOwnPlanCatalog());
    }

    @Test
    void getOwnPlanCatalog_ABranchHasNoPlanScreen() {
        TenantContext.setStoreId(8L);
        when(planStores.inheritsPlan(8L)).thenReturn(true);

        assertThrows(org.springframework.security.access.AccessDeniedException.class, () -> storeService.getOwnPlanCatalog());
    }

    @Test
    void changePlan_Success_UpdatesPlanAndAudits() {
        StoreEntity store = storeWithStatus("ACTIVE");
        store.setPlanCode("BASIC");
        when(storeRepository.findById(5L)).thenReturn(Optional.of(store));
        when(planRepository.findById("PRO")).thenReturn(Optional.of(plan("PRO", "Pro", 10, 3)));
        when(planRepository.findById("BASIC")).thenReturn(Optional.of(plan("BASIC", "Básico", 1, 1)));
        when(storeRepository.save(any(StoreEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        storeService.changePlan(5L, " pro ");

        assertEquals("PRO", store.getPlanCode());
        var captor = org.mockito.ArgumentCaptor.forClass(com.sciencebot.pos.stores.internal.entities.StoreStatusAuditEntity.class);
        verify(statusAuditRepository).save(captor.capture());
        assertEquals("PLAN_CHANGED", captor.getValue().getNewStatus());
        assertEquals("Plan: Básico -> Pro", captor.getValue().getReason());
        assertEquals("Tienda Rechazada", captor.getValue().getStoreName());
    }

    @Test
    void changePlan_TwoArguments_StillAuditsTheAuthenticatedUserAsTheActor() {
        StoreEntity store = storeWithStatus("ACTIVE");
        store.setPlanCode("BASIC");
        when(storeRepository.findById(5L)).thenReturn(Optional.of(store));
        when(planRepository.findById("PRO")).thenReturn(Optional.of(plan("PRO", "Pro", 10, 3)));
        when(planRepository.findById("BASIC")).thenReturn(Optional.of(plan("BASIC", "Básico", 1, 1)));
        when(storeRepository.save(any(StoreEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken("root", "x", List.of()));
        try {
            storeService.changePlan(5L, "PRO");
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }

        var captor = org.mockito.ArgumentCaptor.forClass(com.sciencebot.pos.stores.internal.entities.StoreStatusAuditEntity.class);
        verify(statusAuditRepository).save(captor.capture());
        assertEquals("root", captor.getValue().getPerformedBy());
    }

    @Test
    void changePlan_WithAnExplicitActor_AuditsThatActor_NotTheSecurityContext() {
        StoreEntity store = storeWithStatus("ACTIVE");
        store.setPlanCode("BASIC");
        when(storeRepository.findById(5L)).thenReturn(Optional.of(store));
        when(planRepository.findById("PRO")).thenReturn(Optional.of(plan("PRO", "Pro", 10, 3)));
        when(planRepository.findById("BASIC")).thenReturn(Optional.of(plan("BASIC", "Básico", 1, 1)));
        when(storeRepository.save(any(StoreEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.AnonymousAuthenticationToken("key", "anonymousUser",
                        List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
        try {
            storeService.changePlan(5L, " pro ", "wompi");
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }

        assertEquals("PRO", store.getPlanCode());
        var captor = org.mockito.ArgumentCaptor.forClass(com.sciencebot.pos.stores.internal.entities.StoreStatusAuditEntity.class);
        verify(statusAuditRepository).save(captor.capture());
        assertEquals("PLAN_CHANGED", captor.getValue().getNewStatus());
        assertEquals("Plan: Básico -> Pro", captor.getValue().getReason());
        assertEquals("wompi", captor.getValue().getPerformedBy());
    }

    @Test
    void changePlan_WithABlankActor_AuditsSystem_andStillValidatesThePlan() {
        StoreEntity store = storeWithStatus("ACTIVE");
        store.setPlanCode("BASIC");
        when(storeRepository.findById(5L)).thenReturn(Optional.of(store));
        when(planRepository.findById("PRO")).thenReturn(Optional.of(plan("PRO", "Pro", 10, 3)));
        when(planRepository.findById("BASIC")).thenReturn(Optional.of(plan("BASIC", "Básico", 1, 1)));
        when(storeRepository.save(any(StoreEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        storeService.changePlan(5L, "PRO", " ");

        var captor = org.mockito.ArgumentCaptor.forClass(com.sciencebot.pos.stores.internal.entities.StoreStatusAuditEntity.class);
        verify(statusAuditRepository).save(captor.capture());
        assertEquals("system", captor.getValue().getPerformedBy());
        assertThrows(IllegalArgumentException.class, () -> storeService.changePlan(5L, " ", "wompi"));
    }

    @Test
    void changePlan_OfABranchIsRefused_becauseItInheritsTheMainStores() {
        when(planStores.inheritsPlan(5L)).thenReturn(true);

        assertThrows(IllegalStateException.class, () -> storeService.changePlan(5L, "PRO"));
        verify(storeRepository, never()).save(any(StoreEntity.class));
    }

    @Test
    void changePlan_SamePlan_ChangesAndAuditsNothing() {
        StoreEntity store = storeWithStatus("ACTIVE");
        store.setPlanCode("PRO");
        when(storeRepository.findById(5L)).thenReturn(Optional.of(store));
        when(planRepository.findById("PRO")).thenReturn(Optional.of(plan("PRO", "Pro", 10, 3)));

        storeService.changePlan(5L, "PRO");

        verify(storeRepository, never()).save(any(StoreEntity.class));
        verifyNoInteractions(statusAuditRepository);
    }

    @Test
    void changePlan_InvalidPlanBlankOrUnknownStore_IsRefused() {
        when(planRepository.findById("NOPE")).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> storeService.changePlan(5L, "NOPE"));
        assertThrows(IllegalArgumentException.class, () -> storeService.changePlan(5L, " "));
        assertThrows(IllegalArgumentException.class, () -> storeService.changePlan(5L, null));

        when(planRepository.findById("PRO")).thenReturn(Optional.of(plan("PRO", "Pro", 10, 3)));
        when(storeRepository.findById(9L)).thenReturn(Optional.empty());
        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> storeService.changePlan(9L, "PRO"));
    }

    @Test
    void deleteStore_RejectedWithoutOperation_NeedsNoConfirmation_AuditsPurgesAndDeletesFiles() {
        when(storeRepository.findById(5L)).thenReturn(Optional.of(storeWithStatus("REJECTED")));
        when(storePurgeDao.findBusinessData(5L)).thenReturn(List.of());
        when(storePurgeDao.findDocumentFiles(5L)).thenReturn(List.of(
                new StorePurgeDao.DocumentFiles("https://cdn.test/documentos/abc.pdf", null),
                new StorePurgeDao.DocumentFiles("https://x/otro.png", null),
                new StorePurgeDao.DocumentFiles(null, "private/documentos/tienda-5/b.pdf")));

        storeService.deleteStore(5L, null);

        var captor = org.mockito.ArgumentCaptor.forClass(com.sciencebot.pos.stores.internal.entities.StoreStatusAuditEntity.class);
        verify(statusAuditRepository).save(captor.capture());
        assertEquals("DELETED", captor.getValue().getNewStatus());
        assertEquals("REJECTED", captor.getValue().getPreviousStatus());
        assertEquals("Tienda Rechazada", captor.getValue().getStoreName());
        assertEquals("rechazada@test.com", captor.getValue().getStoreEmail());
        assertEquals("900555", captor.getValue().getStoreTaxId());
        assertTrue(captor.getValue().getReason().contains("Documentos ilegibles"));
        verify(storePurgeDao).purge(5L);
        verify(storageFacade).deleteFile("documentos/abc.pdf");
        verify(storageFacade, times(1)).deleteFile(anyString());
        verify(privateStorage).delete("private/documentos/tienda-5/b.pdf");
    }

    @Test
    void getOwnStore_ReturnsTheActiveBranchOfTheSession_WhenTheOwnerSwitchedBranch() {
        when(userFacade.findByUsername("dueno")).thenReturn(Optional.of(
                new UserDto(5L, "Dueño", "dueno", "d@x.co", "ADMINISTRATOR", true, 1L, true)));
        when(storeRepository.findById(2L)).thenReturn(Optional.of(storeWithStatus("PENDING_VERIFICATION")));
        TenantContext.setStoreId(2L);
        try {
            storeService.getOwnStore("dueno");
        } finally {
            TenantContext.clear();
        }

        verify(storeRepository).findById(2L);
        verify(storeRepository, never()).findById(1L);
    }

    @Test
    void getOwnStore_ReturnsTheUsersOwnStore_WhenThereIsNoActiveBranch() {
        when(userFacade.findByUsername("dueno")).thenReturn(Optional.of(
                new UserDto(5L, "Dueño", "dueno", "d@x.co", "ADMINISTRATOR", true, 1L, true)));
        when(storeRepository.findById(1L)).thenReturn(Optional.of(storeWithStatus("ACTIVE")));

        storeService.getOwnStore("dueno");

        verify(storeRepository).findById(1L);
    }

    @Test
    void getOwnStore_IgnoresALeftoverTenantWhenTheUserHasNoStoreAnymore() {
        when(userFacade.findByUsername("dueno")).thenReturn(Optional.of(
                new UserDto(5L, "Dueño", "dueno", "d@x.co", "ADMINISTRATOR", true, null, true)));
        TenantContext.setStoreId(2L);
        try {
            assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> storeService.getOwnStore("dueno"));
        } finally {
            TenantContext.clear();
        }
        verify(storeRepository, never()).findById(anyLong());
    }

    @Test
    void deleteStore_WithInvoicePhotoEvidence_IsRefusedAndNothingIsPurged() {
        when(storeRepository.findById(5L)).thenReturn(Optional.of(storeWithStatus("REJECTED")));
        when(storePurgeDao.countPurchaseInvoiceEvidence(5L)).thenReturn(1L);

        var error = assertThrows(IllegalArgumentException.class, () -> storeService.deleteStore(5L, "Tienda Rechazada"));

        assertTrue(error.getMessage().contains("auditoría"));
        verify(storePurgeDao, never()).purge(anyLong());
        verify(storageFacade, never()).deleteFile(anyString());
    }

    @Test
    void deleteStore_TheMainStoreOfABusiness_IsRefusedWithAClearMessage() {
        when(storeRepository.findById(5L)).thenReturn(Optional.of(storeWithStatus("REJECTED")));
        when(storePurgeDao.findBusinessNameByMainStore(5L)).thenReturn(Optional.of("Mi Negocio"));

        var ex = assertThrows(IllegalArgumentException.class, () -> storeService.deleteStore(5L, null));

        assertTrue(ex.getMessage().contains("Mi Negocio"));
        verify(storePurgeDao, never()).purge(anyLong());
        verifyNoInteractions(statusAuditRepository, storageFacade);
    }

    @Test
    void createBranch_CreatesAPendingStoreInsideTheBusiness_AndSeedsItsSettings() {
        StoreEntity saved = storeWithStatus("PENDING_VERIFICATION");
        saved.setId(8L);
        when(storeRepository.existsByEmail("sucursal@test.com")).thenReturn(false);
        when(storeRepository.save(any(StoreEntity.class))).thenReturn(saved);
        when(storeRepository.findById(8L)).thenReturn(Optional.of(saved));
        when(storeMapper.toDto(any(), any())).thenReturn(new StoreDto(8L, "Sucursal", null, null, "300", "sucursal@test.com", null,
                "Calle 1", "900111", "PENDING_VERIFICATION", false, null, null, "BASIC", "RETAIL", "DEFAULT", List.of("RETAIL"), List.of()));

        storeService.createBranch(3L, new CreateStoreCommand("Sucursal", null, "300", "sucursal@test.com", null, "Calle 1", "900111"));

        assertEquals(3L, saved.getBusinessId());
        assertEquals("PENDING_VERIFICATION", saved.getStatus());
        verify(settingsFacade).seedSettings(eq(8L), any());
    }

    @Test
    void deleteStore_ActiveStoreWithOperation_RequiresTheExactName() {
        when(storeRepository.findById(5L)).thenReturn(Optional.of(storeWithStatus("ACTIVE")));
        when(storePurgeDao.findBusinessData(5L)).thenReturn(List.of("sales", "products"));

        assertThrows(IllegalArgumentException.class, () -> storeService.deleteStore(5L, null));
        assertThrows(IllegalArgumentException.class, () -> storeService.deleteStore(5L, "otro nombre"));
        verify(storePurgeDao, never()).purge(anyLong());
        verifyNoInteractions(statusAuditRepository, storageFacade);

        storeService.deleteStore(5L, "  tienda rechazada ");

        var captor = org.mockito.ArgumentCaptor.forClass(com.sciencebot.pos.stores.internal.entities.StoreStatusAuditEntity.class);
        verify(statusAuditRepository).save(captor.capture());
        assertEquals("ACTIVE", captor.getValue().getPreviousStatus());
        assertTrue(captor.getValue().getReason().contains("sales, products"));
        verify(storePurgeDao).purge(5L);
    }

    @Test
    void deleteStore_WithValidatedElectronicInvoices_IsRefusedEvenWithConfirmation() {
        when(storeRepository.findById(5L)).thenReturn(Optional.of(storeWithStatus("ACTIVE")));
        when(storePurgeDao.countValidatedInvoices(5L)).thenReturn(3L);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> storeService.deleteStore(5L, "Tienda Rechazada"));

        assertTrue(ex.getMessage().contains("DIAN"));
        verify(storePurgeDao, never()).purge(anyLong());
        verifyNoInteractions(statusAuditRepository, storageFacade);
    }

    @Test
    void deleteStore_UnknownStore_ThrowsNotFound() {
        when(storeRepository.findById(9L)).thenReturn(Optional.empty());

        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> storeService.deleteStore(9L, null));
    }

    @Test
    void rejectStore_WithoutReason_ThrowsException() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> storeService.rejectStore(1L, " "));
        assertTrue(ex.getMessage().contains("motivo"));
    }

    @Test
    void reviewDocument_Approved_Success() {
        StoreDocumentEntity doc = new StoreDocumentEntity();
        doc.setId(10L);
        doc.setStoreId(1L);
        doc.setStatus("PENDING");

        when(documentRepository.findById(10L)).thenReturn(Optional.of(doc));
        when(documentRepository.save(any())).thenReturn(doc);
        when(storeMapper.toDocumentDto(any())).thenReturn(new StoreDocumentDto(10L, 1L, "RUT", "APPROVED", null, null, null));

        StoreDocumentDto result = storeService.reviewDocument(1L, 10L, new ReviewDocumentCommand("APPROVED", null));
        assertNotNull(result);
        assertEquals("APPROVED", result.status());
        verify(notificationFacade, times(1)).createNotification(argThat(cmd ->
                cmd.storeId().equals(1L) && "DOCUMENT_APPROVED".equals(cmd.type())));
    }

    @Test
    void reviewDocument_Rejected_NotifiesStore() {
        StoreDocumentEntity doc = new StoreDocumentEntity();
        doc.setId(11L);
        doc.setStoreId(1L);
        doc.setDocumentType("RUT");
        doc.setStatus("PENDING");

        when(documentRepository.findById(11L)).thenReturn(Optional.of(doc));
        when(documentRepository.save(any())).thenReturn(doc);
        when(storeMapper.toDocumentDto(any())).thenReturn(new StoreDocumentDto(11L, 1L, "RUT", "REJECTED", "Ilegible", null, null));

        storeService.reviewDocument(1L, 11L, new ReviewDocumentCommand("REJECTED", "Ilegible"));

        verify(notificationFacade, times(1)).createNotification(argThat(cmd ->
                cmd.storeId().equals(1L) && "DOCUMENT_REJECTED".equals(cmd.type()) && cmd.message().contains("Ilegible")));
    }

    @Test
    void updateOwnStore_Success_UpdatesSafeFields() {
        UserDto owner = new UserDto(5L, "Carlos", "carlos", "carlos@test.com", "ADMINISTRATOR", true, 1L, true);
        when(userFacade.findByUsername("carlos")).thenReturn(Optional.of(owner));

        StoreEntity entity = new StoreEntity();
        entity.setId(1L);
        entity.setName("Tienda Vieja");
        entity.setEmail("tienda1@test.com");
        entity.setStatus("ACTIVE");
        when(storeRepository.findById(1L)).thenReturn(Optional.of(entity));
        when(storeRepository.save(any(StoreEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(storeMapper.toDto(any(), any())).thenAnswer(inv -> {
            StoreEntity e = inv.getArgument(0);
            return new StoreDto(e.getId(), e.getName(), null, null, e.getPhone(), e.getEmail(), e.getWebsite(), e.getAddress(), e.getTaxId(), e.getStatus(), e.isEmailVerified(), null, null, "BASIC", "RETAIL", "DEFAULT", java.util.List.of("RETAIL"), java.util.List.of());
        });

        UpdateOwnStoreCommand command = new UpdateOwnStoreCommand("Tienda Nueva", "3009999999", "https://nueva.com", "Calle Nueva 1", "900999999-1");
        StoreDto result = storeService.updateOwnStore("carlos", command);

        assertEquals("Tienda Nueva", result.name());
        assertEquals("3009999999", result.phone());
        assertEquals("900999999-1", result.taxId());
        // email y status no deben cambiar via esta ruta
        assertEquals("tienda1@test.com", result.email());
        assertEquals("ACTIVE", result.status());
    }

    @Test
    void updateOwnStore_OwnerHasNoStore_ThrowsException() {
        UserDto owner = new UserDto(5L, "Carlos", "carlos", "carlos@test.com", "ADMINISTRATOR", true, null, true);
        when(userFacade.findByUsername("carlos")).thenReturn(Optional.of(owner));

        UpdateOwnStoreCommand command = new UpdateOwnStoreCommand("Tienda", null, null, null, null);
        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> storeService.updateOwnStore("carlos", command));
        verify(storeRepository, never()).save(any());
    }

    @Test
    void getOwnDocuments_Success_ReturnsDocumentsOfOwnStore() {
        UserDto owner = new UserDto(5L, "Carlos", "carlos", "carlos@test.com", "ADMINISTRATOR", true, 1L, true);
        when(userFacade.findByUsername("carlos")).thenReturn(Optional.of(owner));
        when(storeRepository.existsById(1L)).thenReturn(true);

        StoreDocumentEntity doc = new StoreDocumentEntity();
        doc.setId(10L);
        doc.setStoreId(1L);
        when(documentRepository.findByStoreId(1L)).thenReturn(List.of(doc));
        when(storeMapper.toDocumentDto(doc)).thenReturn(new StoreDocumentDto(10L, 1L, "RUT", "PENDING", null, null, null));

        List<StoreDocumentDto> result = storeService.getOwnDocuments("carlos");

        assertEquals(1, result.size());
        assertEquals("RUT", result.get(0).documentType());
    }

    @Test
    void uploadOwnDocument_StoresThePrivateKeyAndNoPublicUrl() {
        when(userFacade.findByUsername("carlos")).thenReturn(Optional.of(
                new UserDto(7L, "Carlos", "carlos", "carlos@test.com", "ADMINISTRATOR", true, 1L, true)));
        MockMultipartFile file = new MockMultipartFile("file", "rut.pdf", "application/pdf", new byte[] {1, 2});
        when(privateStorage.store(any(), eq("application/pdf"), eq("documentos/tienda-1")))
                .thenReturn("private/documentos/tienda-1/a.pdf");
        when(documentRepository.save(any(StoreDocumentEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        storeService.uploadOwnDocument("carlos", "rut", file);

        var saved = org.mockito.ArgumentCaptor.forClass(StoreDocumentEntity.class);
        verify(documentRepository).save(saved.capture());
        assertEquals("private/documentos/tienda-1/a.pdf", saved.getValue().getDocumentKey());
        assertNull(saved.getValue().getDocumentUrl());
        assertEquals("RUT", saved.getValue().getDocumentType());
        assertEquals("PENDING", saved.getValue().getStatus());
        verifyNoInteractions(storageFacade);
    }

    @Test
    void uploadOwnDocument_ExtensionThatDoesNotMatchTheDeclaredType_IsRejected() {
        when(userFacade.findByUsername("carlos")).thenReturn(Optional.of(
                new UserDto(7L, "Carlos", "carlos", "carlos@test.com", "ADMINISTRATOR", true, 1L, true)));

        for (String name : new String[] {"page.html", "evil.exe", "photo.png", "sin-extension", null}) {
            MockMultipartFile file = new MockMultipartFile("file", name, "application/pdf", new byte[] {1});
            assertThrows(IllegalArgumentException.class, () -> storeService.uploadOwnDocument("carlos", "RUT", file));
        }

        verifyNoInteractions(privateStorage, storageFacade, documentRepository);
    }

    @Test
    void deleteStore_ALegacyDocumentNotYetLinked_AlsoRemovesAnyPrivateCopy() {
        when(storeRepository.findById(5L)).thenReturn(Optional.of(storeWithStatus("REJECTED")));
        when(storePurgeDao.findBusinessData(5L)).thenReturn(List.of());
        when(privateStorage.isAvailable()).thenReturn(true);
        when(storePurgeDao.findDocumentFiles(5L)).thenReturn(List.of(
                new StorePurgeDao.DocumentFiles("https://cdn.test/documentos/abc.pdf", null),
                new StorePurgeDao.DocumentFiles("https://cdn.test/stores/5/documents/old.pdf", null)));

        storeService.deleteStore(5L, null);

        verify(storageFacade).deleteFile("documentos/abc.pdf");
        verify(privateStorage).delete("private/documentos/abc.pdf");
        verify(storageFacade).deleteFile("stores/5/documents/old.pdf");
        verify(privateStorage).delete("private/stores/5/documents/old.pdf");
    }

    private void documentOfStore(Long storeId, String key) {
        StoreDocumentEntity doc = new StoreDocumentEntity();
        doc.setId(10L);
        doc.setStoreId(storeId);
        doc.setDocumentType("ID_CARD");
        doc.setDocumentKey(key);
        when(documentRepository.findById(10L)).thenReturn(Optional.of(doc));
    }

    @Test
    void getDocumentFile_ReturnsThePrivateBytesWithATypeAndAServerBuiltName() {
        documentOfStore(1L, "private/documentos/tienda-1/a.pdf");
        when(privateStorage.load("private/documentos/tienda-1/a.pdf")).thenReturn(new byte[] {4, 2});

        StoreDocumentFile result = storeService.getDocumentFile(1L, 10L);

        assertArrayEquals(new byte[] {4, 2}, result.content());
        assertEquals("application/pdf", result.contentType());
        assertEquals("id_card-10.pdf", result.filename());
    }

    @Test
    void getDocumentFile_OfAnotherStore_IsNotFoundAndReadsNothing() {
        documentOfStore(2L, "private/documentos/tienda-2/a.pdf");

        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> storeService.getDocumentFile(1L, 10L));

        verifyNoInteractions(privateStorage, storageFacade);
    }

    @Test
    void getDocumentFile_NotYetMovedToPrivateStorage_IsAConflict() {
        documentOfStore(1L, null);

        assertThrows(IllegalStateException.class, () -> storeService.getDocumentFile(1L, 10L));

        verifyNoInteractions(privateStorage, storageFacade);
    }

    @Test
    void uploadOwnDocument_InvalidType_ThrowsException() {
        UserDto owner = new UserDto(5L, "Carlos", "carlos", "carlos@test.com", "ADMINISTRATOR", true, 1L, true);
        when(userFacade.findByUsername("carlos")).thenReturn(Optional.of(owner));
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", "x".getBytes());

        assertThrows(IllegalArgumentException.class, () -> storeService.uploadOwnDocument("carlos", "NOT_A_TYPE", file));
        verifyNoInteractions(privateStorage, storageFacade);
    }

    @Test
    void uploadOwnDocument_OwnerHasNoStore_ThrowsException() {
        UserDto owner = new UserDto(5L, "Carlos", "carlos", "carlos@test.com", "ADMINISTRATOR", true, null, true);
        when(userFacade.findByUsername("carlos")).thenReturn(Optional.of(owner));
        MockMultipartFile file = new MockMultipartFile("file", "doc.pdf", "application/pdf", "x".getBytes());

        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> storeService.uploadOwnDocument("carlos", "RUT", file));
    }

    @Test
    void createCategory_StoresTheTemplateAndDefaultsToRetail() {
        when(categoryRepository.existsByNameIgnoreCase(anyString())).thenReturn(false);
        when(categoryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        storeService.createCategory(new CreateStoreCategoryCommand("Barbería", "x", "APPOINTMENTS", "BEAUTY"));
        storeService.createCategory(new CreateStoreCategoryCommand("Otra", "x"));

        var captor = org.mockito.ArgumentCaptor.forClass(com.sciencebot.pos.stores.internal.entities.StoreCategoryEntity.class);
        verify(categoryRepository, times(2)).save(captor.capture());
        assertEquals(java.util.Set.of(StoreTemplate.APPOINTMENTS), captor.getAllValues().get(0).getTemplates());
        assertEquals(java.util.Set.of(StoreTemplate.RETAIL), captor.getAllValues().get(1).getTemplates());
        assertEquals(StoreTheme.BEAUTY, captor.getAllValues().get(0).getTheme());
        assertEquals(StoreTheme.DEFAULT, captor.getAllValues().get(1).getTheme());
    }

    @Test
    void createCategory_UnknownTheme_IsRefused() {
        when(categoryRepository.existsByNameIgnoreCase(anyString())).thenReturn(false);

        assertThrows(IllegalArgumentException.class,
                () -> storeService.createCategory(new CreateStoreCategoryCommand("X", "x", "RETAIL", "NEON")));
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void updateCategory_ChangesTheThemeAndKeepsItWhenOmitted() {
        var entity = new com.sciencebot.pos.stores.internal.entities.StoreCategoryEntity();
        entity.setName("Salón");
        entity.setTheme(StoreTheme.DEFAULT);
        when(categoryRepository.findById(3L)).thenReturn(Optional.of(entity));
        when(categoryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        storeService.updateCategory(3L, new CreateStoreCategoryCommand("Salón", "x", null, "BEAUTY"));
        assertEquals(StoreTheme.BEAUTY, entity.getTheme());

        storeService.updateCategory(3L, new CreateStoreCategoryCommand("Salón", "x"));
        assertEquals(StoreTheme.BEAUTY, entity.getTheme());
    }

    @Test
    void createCategory_UnknownTemplate_IsRefused() {
        when(categoryRepository.existsByNameIgnoreCase(anyString())).thenReturn(false);

        assertThrows(IllegalArgumentException.class,
                () -> storeService.createCategory(new CreateStoreCategoryCommand("X", "x", "SPA")));
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void updateCategory_ChangesTheTemplateAndKeepsItWhenOmitted() {
        var entity = new com.sciencebot.pos.stores.internal.entities.StoreCategoryEntity();
        entity.setName("Salón");
        entity.setTemplates(new java.util.LinkedHashSet<>(java.util.Set.of(StoreTemplate.RETAIL)));
        when(categoryRepository.findById(3L)).thenReturn(Optional.of(entity));
        when(categoryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        storeService.updateCategory(3L, new CreateStoreCategoryCommand("Salón", "x", "APPOINTMENTS"));
        assertEquals(java.util.Set.of(StoreTemplate.APPOINTMENTS), entity.getTemplates());

        storeService.updateCategory(3L, new CreateStoreCategoryCommand("Salón", "x"));
        assertEquals(java.util.Set.of(StoreTemplate.APPOINTMENTS), entity.getTemplates());
    }

    private void givenStoreWithCategory(Long storeId, Long categoryId, StoreTemplate... categoryTemplates) {
        var category = new com.sciencebot.pos.stores.internal.entities.StoreCategoryEntity();
        category.setName("Boutique");
        category.setTemplates(new java.util.LinkedHashSet<>(java.util.List.of(categoryTemplates)));
        StoreEntity store = new StoreEntity();
        store.setId(storeId);
        store.setStoreCategoryId(categoryId);
        when(storeRepository.findById(storeId)).thenReturn(Optional.of(store));
        when(categoryRepository.findById(categoryId)).thenReturn(Optional.of(category));
        when(storeMapper.toDto(any(), any())).thenAnswer(inv -> {
            var c = (com.sciencebot.pos.stores.internal.entities.StoreCategoryEntity) inv.getArgument(1);
            StoreEntity st = inv.getArgument(0);
            var all = new java.util.TreeSet<StoreTemplate>(c.getTemplates());
            all.addAll(st.getExtraTemplates());
            return new StoreDto(storeId, "S", categoryId, c.getName(), null, "s@t.com", null, null, null, "ACTIVE", true, null, null, "BASIC",
                    StoreTemplate.primary(all).name(), "DEFAULT", all.stream().map(Enum::name).toList(),
                    st.getExtraTemplates().stream().map(Enum::name).toList());
        });
    }

    @Test
    void getTemplatesForStore_ReturnsCategoryTemplatesPlusExtras() {
        givenStoreWithCategory(4L, 9L, StoreTemplate.RETAIL);
        storeRepository.findById(4L).get().setExtraTemplates(new java.util.LinkedHashSet<>(java.util.Set.of(StoreTemplate.APPOINTMENTS)));

        assertEquals(java.util.Set.of(StoreTemplate.RETAIL, StoreTemplate.APPOINTMENTS), storeService.getTemplatesForStore(4L));
    }

    @Test
    void getTemplatesForStore_UnknownStore_ThrowsNotFound() {
        when(storeRepository.findById(404L)).thenReturn(Optional.empty());

        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> storeService.getTemplatesForStore(404L));
    }

    @Test
    void createCategory_AcceptsSeveralTemplates_AndTheLegacySingleTemplateField() {
        when(categoryRepository.existsByNameIgnoreCase(anyString())).thenReturn(false);
        when(categoryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        storeService.createCategory(new CreateStoreCategoryCommand("Boutique", "x", null, "FASHION", java.util.List.of("RETAIL", "APPOINTMENTS", "retail")));
        storeService.createCategory(new CreateStoreCategoryCommand("Barbería", "x", "APPOINTMENTS", "BEAUTY", null));

        var captor = org.mockito.ArgumentCaptor.forClass(com.sciencebot.pos.stores.internal.entities.StoreCategoryEntity.class);
        verify(categoryRepository, times(2)).save(captor.capture());
        assertEquals(java.util.Set.of(StoreTemplate.RETAIL, StoreTemplate.APPOINTMENTS), captor.getAllValues().get(0).getTemplates());
        assertEquals(java.util.Set.of(StoreTemplate.APPOINTMENTS), captor.getAllValues().get(1).getTemplates());
    }

    @Test
    void createCategory_UnknownTemplateInTheList_IsRefused() {
        when(categoryRepository.existsByNameIgnoreCase(anyString())).thenReturn(false);

        assertThrows(IllegalArgumentException.class,
                () -> storeService.createCategory(new CreateStoreCategoryCommand("X", "x", null, null, java.util.List.of("RETAIL", "SPA"))));
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void updateCategory_ReplacesTheTemplateSet_AndKeepsItWhenNoneIsSent() {
        var entity = new com.sciencebot.pos.stores.internal.entities.StoreCategoryEntity();
        entity.setName("Boutique");
        entity.setTemplates(new java.util.LinkedHashSet<>(java.util.Set.of(StoreTemplate.RETAIL)));
        when(categoryRepository.findById(3L)).thenReturn(Optional.of(entity));
        when(categoryRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        storeService.updateCategory(3L, new CreateStoreCategoryCommand("Boutique", "x", null, null, java.util.List.of("RETAIL", "APPOINTMENTS")));
        assertEquals(java.util.Set.of(StoreTemplate.RETAIL, StoreTemplate.APPOINTMENTS), entity.getTemplates());

        storeService.updateCategory(3L, new CreateStoreCategoryCommand("Boutique", "x"));
        assertEquals(java.util.Set.of(StoreTemplate.RETAIL, StoreTemplate.APPOINTMENTS), entity.getTemplates());

        storeService.updateCategory(3L, new CreateStoreCategoryCommand("Boutique", "x", null, null, java.util.List.of()));
        assertEquals(java.util.Set.of(StoreTemplate.RETAIL, StoreTemplate.APPOINTMENTS), entity.getTemplates());
    }

    @Test
    void updateExtraTemplates_SavesTheExtrasWithoutDuplicates_AndCanClearThem() {
        givenStoreWithCategory(4L, 9L, StoreTemplate.RETAIL);
        StoreEntity store = storeRepository.findById(4L).get();
        when(storeRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        StoreDto dto = storeService.updateExtraTemplates(4L, new UpdateStoreTemplatesCommand(java.util.List.of("APPOINTMENTS", "appointments")));
        assertEquals(java.util.Set.of(StoreTemplate.APPOINTMENTS), store.getExtraTemplates());
        assertEquals(java.util.List.of("RETAIL", "APPOINTMENTS"), dto.templates());

        storeService.updateExtraTemplates(4L, new UpdateStoreTemplatesCommand(java.util.List.of()));
        assertTrue(store.getExtraTemplates().isEmpty());
    }

    @Test
    void updateExtraTemplates_UnknownTemplateNullListOrUnknownStore_IsRefused() {
        givenStoreWithCategory(4L, 9L, StoreTemplate.RETAIL);
        when(storeRepository.findById(404L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> storeService.updateExtraTemplates(4L, new UpdateStoreTemplatesCommand(java.util.List.of("SPA"))));
        assertThrows(IllegalArgumentException.class, () -> storeService.updateExtraTemplates(4L, new UpdateStoreTemplatesCommand(null)));
        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> storeService.updateExtraTemplates(404L, new UpdateStoreTemplatesCommand(java.util.List.of())));
        verify(storeRepository, never()).save(any());
    }

    @Test
    void createBranch_allowsAnEmailAlreadyUsedInsideTheSameBusiness() {
        StoreEntity saved = storeWithStatus("PENDING_VERIFICATION");
        saved.setId(8L);
        when(storeRepository.existsByEmail("main@test.com")).thenReturn(true);
        when(storeRepository.existsByEmailOutsideBusiness("main@test.com", 3L)).thenReturn(false);
        when(storeRepository.save(any(StoreEntity.class))).thenReturn(saved);
        when(storeRepository.findById(8L)).thenReturn(Optional.of(saved));
        when(storeMapper.toDto(any(), any())).thenReturn(new StoreDto(8L, "Sucursal", null, null, "300", "main@test.com", null,
                "Calle 1", "900111", "PENDING_VERIFICATION", false, null, null, "BASIC", "RETAIL", "DEFAULT", List.of("RETAIL"), List.of()));

        storeService.createBranch(3L, new CreateStoreCommand("Sucursal", null, "300", "main@test.com", null, "Calle 1", "900111"));

        assertEquals(3L, saved.getBusinessId());
        verify(settingsFacade).seedSettings(8L, new com.sciencebot.pos.settings.SettingsDto(
                "Sucursal", "Calle 1", "300", "900111", "main@test.com", null));
    }

    @Test
    void createBranch_rejectsAnEmailOfAStoreOutsideTheBusiness() {
        when(storeRepository.existsByEmailOutsideBusiness("other@test.com", 3L)).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> storeService.createBranch(3L,
                new CreateStoreCommand("Sucursal", null, null, "other@test.com", null, null, null)));
        verify(storeRepository, never()).save(any());
    }

    @Test
    void updateStore_letsABranchTakeTheEmailOfItsBusiness() {
        StoreEntity branch = storeWithStatus("ACTIVE");
        branch.setEmail("branch@test.com");
        branch.setBusinessId(3L);
        when(storeRepository.findById(8L)).thenReturn(Optional.of(branch));
        when(storeRepository.existsByEmail("main@test.com")).thenReturn(true);
        when(storeRepository.save(branch)).thenReturn(branch);

        storeService.updateStore(8L, new UpdateStoreCommand("Sucursal", null, null, "main@test.com", null, null, null));

        assertEquals("main@test.com", branch.getEmail());
    }

    private StoreEntity storeToReset() {
        StoreEntity store = new StoreEntity();
        store.setId(1L);
        store.setName("Tienda 1");
        store.setStatus("ACTIVE");
        when(storeRepository.findById(1L)).thenReturn(java.util.Optional.of(store));
        return store;
    }

    @Test
    void resetSales_requiresTheExactStoreName() {
        storeToReset();

        assertThrows(IllegalArgumentException.class, () -> storeService.resetSales(1L, "Otra"));
        assertThrows(IllegalArgumentException.class, () -> storeService.resetSales(1L, null));

        verify(storePurgeDao, never()).resetSales(anyLong());
    }

    @Test
    void resetSales_isRefusedWithProductionDocuments() {
        storeToReset();
        when(storePurgeDao.countProductionDocuments(1L)).thenReturn(1L);

        assertThrows(IllegalArgumentException.class, () -> storeService.resetSales(1L, "Tienda 1"));

        verify(storePurgeDao, never()).resetSales(anyLong());
    }

    @Test
    void resetSales_deletesAndLeavesAnAuditEntry() {
        storeToReset();
        when(storePurgeDao.countSales(1L)).thenReturn(3L);

        storeService.resetSales(1L, " tienda 1 ");

        verify(storePurgeDao).resetSales(1L);
        var captor = org.mockito.ArgumentCaptor.forClass(
                com.sciencebot.pos.stores.internal.entities.StoreStatusAuditEntity.class);
        verify(statusAuditRepository).save(captor.capture());
        assertEquals("SALES_RESET", captor.getValue().getNewStatus());
        assertEquals("Ventas reiniciadas: 3 eliminadas", captor.getValue().getReason());
    }

    @Test
    void resetCatalog_isRefusedWithWrongName_productionDocuments_orPhotoEvidence() {
        storeToReset();
        TenantContext.setStoreId(1L);
        assertThrows(IllegalArgumentException.class, () -> storeService.resetCatalog("Otra"));

        when(storePurgeDao.countProductionDocuments(1L)).thenReturn(1L);
        assertThrows(IllegalArgumentException.class, () -> storeService.resetCatalog("Tienda 1"));

        when(storePurgeDao.countProductionDocuments(1L)).thenReturn(0L);
        when(storePurgeDao.countPurchaseInvoiceEvidence(1L)).thenReturn(1L);
        assertThrows(IllegalArgumentException.class, () -> storeService.resetCatalog("Tienda 1"));

        verify(storePurgeDao, never()).resetCatalog(anyLong());
    }

    @Test
    void resetCatalog_deletesTheStoreInContext_andLeavesAnAuditEntry() {
        storeToReset();
        TenantContext.setStoreId(1L);
        when(storePurgeDao.countProducts(1L)).thenReturn(4L);

        storeService.resetCatalog(" tienda 1 ");

        verify(storePurgeDao).resetCatalog(1L);
        var captor = org.mockito.ArgumentCaptor.forClass(
                com.sciencebot.pos.stores.internal.entities.StoreStatusAuditEntity.class);
        verify(statusAuditRepository).save(captor.capture());
        assertEquals("CATALOG_RESET", captor.getValue().getNewStatus());
    }
}
