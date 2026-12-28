package com.sciencebot.pos.stores.internal.services;

import com.sciencebot.pos.stores.*;
import com.sciencebot.pos.stores.internal.entities.StoreCategoryEntity;
import com.sciencebot.pos.stores.internal.entities.StoreDocumentEntity;
import com.sciencebot.pos.stores.internal.entities.PlanEntity;
import com.sciencebot.pos.stores.internal.entities.PlanExtraPack;
import com.sciencebot.pos.stores.internal.entities.StoreEntity;
import com.sciencebot.pos.stores.internal.entities.StoreStatusAuditEntity;
import com.sciencebot.pos.stores.internal.entities.StoreUserAuditEntity;
import com.sciencebot.pos.stores.internal.mappers.PlanMapper;
import com.sciencebot.pos.stores.internal.mappers.StoreMapper;
import com.sciencebot.pos.stores.internal.repositories.PlanExtraPackRepository;
import com.sciencebot.pos.stores.internal.repositories.PlanRepository;
import com.sciencebot.pos.stores.internal.repositories.StoreCategoryRepository;
import com.sciencebot.pos.stores.internal.repositories.StoreDocumentRepository;
import com.sciencebot.pos.stores.internal.repositories.StoreRepository;
import com.sciencebot.pos.stores.internal.repositories.StorePurgeDao;
import com.sciencebot.pos.stores.internal.repositories.StoreStatusAuditQueryDao;
import com.sciencebot.pos.stores.internal.repositories.StoreStatusAuditRepository;
import com.sciencebot.pos.stores.internal.repositories.StoreUserAuditRepository;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.notifications.CreateNotificationCommand;
import com.sciencebot.pos.notifications.NotificationFacade;
import com.sciencebot.pos.settings.SettingsDto;
import com.sciencebot.pos.settings.SettingsFacade;
import com.sciencebot.pos.storage.PrivateStorageFacade;
import com.sciencebot.pos.storage.StorageFacade;
import com.sciencebot.pos.users.UserDto;
import com.sciencebot.pos.users.UserFacade;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class StoreServiceImpl implements StoreFacade {

    private static final Set<String> VALID_STATUSES = Set.of("ACTIVE", "INACTIVE", "PENDING_VERIFICATION", "SUSPENDED", "REJECTED");
    private static final Logger log = LoggerFactory.getLogger(StoreServiceImpl.class);
    private static final Set<String> VALID_DOCUMENT_TYPES = Set.of("RUT", "COMMERCE_CHAMBER", "ID_CARD", "BANK_CERTIFICATE", "OTHER");

    private final StoreRepository storeRepository;
    private final StoreCategoryRepository categoryRepository;
    private final StoreDocumentRepository documentRepository;
    private final StoreMapper storeMapper;
    private final PlanMapper planMapper;
    private final UserFacade userFacade;
    private final StorageFacade storageFacade;
    private final PrivateStorageFacade privateStorage;
    private final NotificationFacade notificationFacade;
    private final StoreStatusAuditRepository statusAuditRepository;
    private final StoreStatusAuditQueryDao statusAuditQueryDao;
    private final StorePurgeDao storePurgeDao;
    private final StoreUserAuditRepository storeUserAuditRepository;
    private final PlanRepository planRepository;
    private final PlanExtraPackRepository planExtraPackRepository;
    private final StoreApprovalMailer approvalMailer;
    private final SettingsFacade settingsFacade;
    private final ApplicationEventPublisher eventPublisher;

    private final com.sciencebot.pos.stores.PlanStoreResolver planStores;

    public StoreServiceImpl(StoreRepository storeRepository,
                            StoreCategoryRepository categoryRepository,
                            StoreDocumentRepository documentRepository,
                            StoreMapper storeMapper,
                            PlanMapper planMapper,
                            UserFacade userFacade,
                            StorageFacade storageFacade,
                            PrivateStorageFacade privateStorage,
                            NotificationFacade notificationFacade,
                            StoreStatusAuditRepository statusAuditRepository,
                            StoreStatusAuditQueryDao statusAuditQueryDao,
                            StorePurgeDao storePurgeDao,
                            StoreUserAuditRepository storeUserAuditRepository,
                            PlanRepository planRepository,
                            PlanExtraPackRepository planExtraPackRepository,
                            StoreApprovalMailer approvalMailer,
                            SettingsFacade settingsFacade,
                            ApplicationEventPublisher eventPublisher,
                            com.sciencebot.pos.stores.PlanStoreResolver planStores) {
        this.planStores = planStores;
        this.storeRepository = storeRepository;
        this.categoryRepository = categoryRepository;
        this.documentRepository = documentRepository;
        this.storeMapper = storeMapper;
        this.planMapper = planMapper;
        this.userFacade = userFacade;
        this.storageFacade = storageFacade;
        this.privateStorage = privateStorage;
        this.notificationFacade = notificationFacade;
        this.statusAuditRepository = statusAuditRepository;
        this.statusAuditQueryDao = statusAuditQueryDao;
        this.storePurgeDao = storePurgeDao;
        this.storeUserAuditRepository = storeUserAuditRepository;
        this.planRepository = planRepository;
        this.planExtraPackRepository = planExtraPackRepository;
        this.approvalMailer = approvalMailer;
        this.settingsFacade = settingsFacade;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public StoreMetricsDto getMetrics() {
        long total    = storeRepository.count();
        long active   = storeRepository.countByStatus("ACTIVE");
        long inactive = storeRepository.countByStatus("INACTIVE");
        long pending  = storeRepository.countByStatus("PENDING_VERIFICATION");
        long suspended = storeRepository.countByStatus("SUSPENDED");
        long verified = storeRepository.countByEmailVerifiedTrue();
        return new StoreMetricsDto(total, active, inactive, pending, suspended, verified);
    }

    @Override
    public Page<StoreDto> searchStores(String status, String q, Pageable pageable) {
        String statusParam = (status == null || status.isBlank() || status.equalsIgnoreCase("ALL")) ? null : status.toUpperCase();
        String qParam = (q == null || q.isBlank()) ? null : q.trim();
        return storeRepository.searchStores(statusParam, qParam, pageable)
                .map(s -> toStoreDto(s));
    }

    @Override
    public StoreDto getById(Long id) {
        StoreEntity entity = storeRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + id));
        return toStoreDto(entity);
    }

    @Override
    public String getStoreStatus(Long storeId) {
        return storeId == null ? null : storeRepository.findStatusById(storeId).orElse(null);
    }

    @Override
    public Long getBusinessId(Long storeId) {
        return storeId == null ? null : storeRepository.findById(storeId).map(StoreEntity::getBusinessId).orElse(null);
    }

    @Override
    public List<StoreDto> listByBusiness(Long businessId) {
        return storeRepository.findByBusinessIdOrderByIdAsc(businessId).stream().map(this::toStoreDto).toList();
    }

    @Override
    @Transactional
    public void attachToBusiness(Long storeId, Long businessId) {
        StoreEntity store = storeRepository.findById(storeId)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + storeId));
        if (store.getBusinessId() != null) {
            throw new IllegalStateException("El local ya pertenece a un negocio.");
        }
        store.setBusinessId(businessId);
        storeRepository.save(store);
    }

    @Override
    @Transactional
    public StoreDto createBranch(Long businessId, CreateStoreCommand command) {
        StoreDto created = register(command, storeRepository.existsByEmailOutsideBusiness(command.email(), businessId));
        attachToBusiness(created.id(), businessId);
        // Igual que el alta del propio local: la configuración (recibos, facturas) arranca con los datos de la sucursal.
        settingsFacade.seedSettings(created.id(), new SettingsDto(
                command.name(), command.address(), command.phone(), command.taxId(), command.email(), null));
        return getById(created.id());
    }

    @Override
    @Transactional
    public void detachFromBusiness(Long storeId, Long businessId) {
        StoreEntity store = storeRepository.findById(storeId)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + storeId));
        if (!java.util.Objects.equals(store.getBusinessId(), businessId)) {
            throw new IllegalArgumentException("El local no pertenece a este negocio.");
        }
        store.setBusinessId(null);
        storeRepository.save(store);
    }

    @Override
    @Transactional
    public StoreDto createStore(CreateStoreCommand command) {
        return register(command, storeRepository.existsByEmail(command.email()));
    }

    private StoreDto register(CreateStoreCommand command, boolean emailTaken) {
        if (emailTaken) {
            throw new IllegalArgumentException("El correo ya está registrado para otro local.");
        }
        StoreEntity entity = new StoreEntity();
        entity.setName(command.name());
        entity.setStoreCategoryId(command.storeCategoryId());
        entity.setPhone(command.phone());
        entity.setEmail(command.email());
        entity.setWebsite(command.website());
        entity.setAddress(command.address());
        entity.setTaxId(command.taxId());
        entity.setStatus("PENDING_VERIFICATION");
        entity.setEmailVerified(false);
        StoreEntity saved = storeRepository.save(entity);
        recordStatusChange(saved, null, saved.getStatus(), null);
        return toStoreDto(saved);
    }

    @Override
    @Transactional
    public StoreDto updateStore(Long id, UpdateStoreCommand command) {
        StoreEntity entity = storeRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + id));
        entity.setName(command.name());
        entity.setStoreCategoryId(command.storeCategoryId());
        entity.setPhone(command.phone());
        entity.setWebsite(command.website());
        entity.setAddress(command.address());
        entity.setTaxId(command.taxId());
        if (!entity.getEmail().equalsIgnoreCase(command.email()) && emailTakenFor(entity, command.email())) {
            throw new IllegalArgumentException("El correo ya está registrado para otro local.");
        }
        entity.setEmail(command.email());
        return toStoreDto(storeRepository.save(entity));
    }

    /** Stores of one business may share the contact email; nobody else may. */
    private boolean emailTakenFor(StoreEntity store, String email) {
        return store.getBusinessId() == null
                ? storeRepository.existsByEmail(email)
                : storeRepository.existsByEmailOutsideBusiness(email, store.getBusinessId());
    }

    @Override
    @Transactional
    public StoreDto changeStatus(Long id, String newStatus) {
        if (!VALID_STATUSES.contains(newStatus.toUpperCase())) {
            throw new IllegalArgumentException("Estado invalido: " + newStatus);
        }
        StoreEntity entity = storeRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + id));
        String previousStatus = entity.getStatus();
        entity.setStatus(newStatus.toUpperCase());
        StoreEntity saved = storeRepository.save(entity);
        if (!saved.getStatus().equals(previousStatus)) {
            recordStatusChange(saved, previousStatus, saved.getStatus(), null);
            boolean toActive = "ACTIVE".equals(saved.getStatus());
            boolean fromPending = "PENDING_VERIFICATION".equals(previousStatus);
            // Approving is PENDING_VERIFICATION -> ACTIVE, or REJECTED -> ACTIVE directly (also an approval).
            // Synchronous listeners share this transaction (the subscription trial opens here).
            if (toActive && (fromPending || "REJECTED".equals(previousStatus))) {
                eventPublisher.publishEvent(new StoreApprovedEvent(saved.getId(), saved.getName()));
            }
            // The approval mail is unchanged: only for a pending store, and it waits for commit.
            if (toActive && fromPending) {
                notifyStoreApproved(saved);
            }
        }
        return toStoreDto(saved);
    }

    /**
     * Avisa por correo a los administradores del local (o, si aún no tiene, al correo del local) que fue aprobado.
     * Solo se envía al aprobar un local pendiente, no al reactivar uno suspendido, y únicamente si la
     * transacción confirma, para no avisar de una aprobación que luego se revierte.
     */
    private void notifyStoreApproved(StoreEntity store) {
        List<String> to = reviewRecipients(store);
        if (to.isEmpty()) {
            return;
        }
        String name = store.getName();
        runAfterCommit(() -> approvalMailer.sendApproved(name, to));
    }

    /** Igual que {@link #notifyStoreApproved}, pero para el rechazo: lleva el motivo para que puedan corregirlo. */
    private void notifyStoreRejected(StoreEntity store, String reason) {
        List<String> to = reviewRecipients(store);
        if (to.isEmpty()) {
            return;
        }
        String name = store.getName();
        runAfterCommit(() -> approvalMailer.sendRejected(name, reason, to));
    }

    /** Correos de los administradores activos del local o, si aún no tiene ninguno, el correo del propio local. */
    private List<String> reviewRecipients(StoreEntity store) {
        List<String> recipients = userFacade.listActiveByStoreAndRoles(store.getId(), List.of("ADMINISTRATOR"))
                .stream().map(UserDto::email).filter(e -> e != null && !e.isBlank()).distinct().toList();
        if (recipients.isEmpty() && store.getEmail() != null && !store.getEmail().isBlank()) {
            return List.of(store.getEmail());
        }
        return recipients;
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    @Override
    @Transactional
    public StoreDto verifyEmail(Long id) {
        StoreEntity entity = storeRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + id));
        entity.setEmailVerified(true);
        return toStoreDto(storeRepository.save(entity));
    }

    @Override
    @Transactional
    public StoreDto registerOwnStore(String ownerUsername, CreateStoreCommand command) {
        UserDto owner = userFacade.findByUsername(ownerUsername)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado: " + ownerUsername));
        if (!"ADMINISTRATOR".equals(owner.role())) {
            throw new AccessDeniedException("Solo un ADMINISTRATOR puede registrar un local.");
        }
        if (owner.storeId() != null) {
            throw new IllegalArgumentException("Ya tienes un local registrado.");
        }

        StoreDto created = createStore(command);
        userFacade.assignStore(owner.id(), created.id());
        // La configuración del negocio (recibos, facturas) arranca con los datos del local: no hay que volver a escribirlos.
        settingsFacade.seedSettings(created.id(), new SettingsDto(
                command.name(), command.address(), command.phone(), command.taxId(), command.email(), null));
        return created;
    }

    @Override
    public StoreDto getOwnStore(String ownerUsername) {
        UserDto owner = userFacade.findByUsername(ownerUsername)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado: " + ownerUsername));
        if (owner.storeId() == null) {
            throw new EntityNotFoundException("Aún no has registrado un local.");
        }
        return getById(activeStoreIdOf(owner));
    }

    /**
     * El local con el que trabaja la sesión: la sucursal activa de un dueño de negocio (el filtro JWT ya comprobó que
     * es suya) o, en cualquier otro caso, el local del usuario. Sin local propio no hay sucursal activa que valga.
     */
    private static Long activeStoreIdOf(UserDto owner) {
        Long active = com.sciencebot.pos.config.tenant.TenantContext.getStoreId();
        return active != null ? active : owner.storeId();
    }

    @Override
    @Transactional
    public StoreDto updateOwnStore(String ownerUsername, UpdateOwnStoreCommand command) {
        Long storeId = requireOwnStoreId(ownerUsername);
        StoreEntity entity = storeRepository.findById(storeId)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + storeId));

        if (command.name() == null || command.name().isBlank()) {
            throw new IllegalArgumentException("El nombre del local es obligatorio");
        }
        entity.setName(command.name().trim());
        entity.setPhone(command.phone());
        entity.setWebsite(command.website());
        entity.setAddress(command.address());
        entity.setTaxId(command.taxId());
        // Deliberadamente no se tocan email/status/emailVerified/storeCategoryId aqui: siguen
        // bajo control del backoffice (ver UpdateOwnStoreCommand).
        return toStoreDto(storeRepository.save(entity));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean usesPos(Long storeId) {
        return storeRepository.findById(storeId)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + storeId))
                .isUsesPos();
    }

    @Override
    @Transactional
    public void updateUsesPos(Long storeId, boolean usesPos) {
        StoreEntity entity = storeRepository.findById(storeId)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + storeId));
        entity.setUsesPos(usesPos);
        storeRepository.save(entity);
    }

    @Override
    public List<StoreDocumentDto> getOwnDocuments(String ownerUsername) {
        return getDocuments(requireOwnStoreId(ownerUsername));
    }

    @Override
    @Transactional
    public StoreDocumentDto uploadOwnDocument(String ownerUsername, String documentType, MultipartFile file) {
        Long storeId = requireOwnStoreId(ownerUsername);

        String type = documentType == null ? "" : documentType.trim().toUpperCase();
        if (!VALID_DOCUMENT_TYPES.contains(type)) {
            throw new IllegalArgumentException("Tipo de documento inválido. Use uno de: " + VALID_DOCUMENT_TYPES);
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Debes adjuntar un archivo.");
        }

        // Documentos de identidad y bancarios: van al almacenamiento privado, nunca a una URL pública.
        String key = privateStorage.store(readBytes(file), StoreDocumentFiles.contentTypeOf(file),
                StoreDocumentFiles.FOLDER + "/tienda-" + storeId);

        StoreDocumentEntity doc = new StoreDocumentEntity();
        doc.setStoreId(storeId);
        doc.setDocumentType(type);
        doc.setDocumentKey(key);
        doc.setStatus("PENDING");
        return storeMapper.toDocumentDto(documentRepository.save(doc));
    }

    /** Resuelve el storeId del ADMINISTRATOR autenticado, exigiendo que ya tenga un local registrado. */
    private Long requireOwnStoreId(String ownerUsername) {
        UserDto owner = userFacade.findByUsername(ownerUsername)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado: " + ownerUsername));
        if (owner.storeId() == null) {
            throw new EntityNotFoundException("Aún no has registrado un local.");
        }
        return activeStoreIdOf(owner);
    }

    @Override
    @Transactional
    public StoreDto rejectStore(Long id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Se requiere motivo de rechazo.");
        }
        StoreEntity entity = storeRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + id));
        String previousStatus = entity.getStatus();
        entity.setStatus("REJECTED");
        entity.setRejectionReason(reason);
        StoreEntity saved = storeRepository.save(entity);
        recordStatusChange(saved, previousStatus, "REJECTED", reason);
        notifyStoreRejected(saved, reason);
        return toStoreDto(saved);
    }

    @Override
    @Transactional
    public StoreDto resubmitOwnStore(String ownerUsername) {
        Long storeId = requireOwnStoreId(ownerUsername);
        StoreEntity entity = storeRepository.findById(storeId)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + storeId));
        if (!"REJECTED".equals(entity.getStatus())) {
            throw new IllegalArgumentException("Solo un local rechazado se puede reenviar a revisión.");
        }
        entity.setStatus("PENDING_VERIFICATION");
        entity.setRejectionReason(null);
        StoreEntity saved = storeRepository.save(entity);
        recordStatusChange(saved, "REJECTED", "PENDING_VERIFICATION", "Reenviado a revisión por el administrador del local");
        return toStoreDto(saved);
    }

    /**
     * Elimina definitivamente un local de cualquier estado con todos sus datos (también los archivos del
     * bucket). Los administradores del local no se borran: quedan sin local y se pueden reasignar o eliminar
     * desde el directorio de usuarios. Se rechaza si tiene facturas electrónicas validadas (documentos
     * fiscales). Si el local no es un rechazado sin operación, exige escribir su nombre exacto. Deja un evento
     * DELETED en la auditoría, que conserva los datos del local.
     */
    @Override
    @Transactional
    public void deleteStore(Long id, String confirmName) {
        StoreEntity store = storeRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + id));
        storePurgeDao.findBusinessNameByMainStore(id).ifPresent(name -> {
            throw new IllegalArgumentException("Es la sucursal principal del negocio \"" + name
                    + "\". Disuelve el negocio antes de eliminarla.");
        });
        if (storePurgeDao.countDocumentsBilledForOtherStores(id) > 0) {
            throw new IllegalArgumentException("Otras sucursales emitieron documentos con la empresa y la numeración de "
                    + "este local; deben conservarse. Suspende o inactiva el local en lugar de eliminarlo.");
        }
        if (storePurgeDao.countValidatedInvoices(id) > 0) {
            throw new IllegalArgumentException("El local tiene facturas electronicas validadas ante la DIAN, que son "
                    + "documentos fiscales y deben conservarse. Suspende o inactiva el local en lugar de eliminarlo.");
        }
        if (storePurgeDao.countPurchaseInvoiceEvidence(id) > 0) {
            throw new IllegalArgumentException("El local tiene compras con fotos de factura guardadas como auditoría, "
                    + "que deben conservarse. Suspende o inactiva el local en lugar de eliminarlo.");
        }
        List<String> withData = storePurgeDao.findBusinessData(id);
        boolean needsConfirmation = !"REJECTED".equals(store.getStatus()) || !withData.isEmpty();
        String storeName = store.getName() == null ? "" : store.getName().trim();
        if (needsConfirmation && (confirmName == null || !confirmName.trim().equalsIgnoreCase(storeName))) {
            throw new IllegalArgumentException("Para eliminar este local escribe su nombre exacto: " + store.getName());
        }

        List<StorePurgeDao.DocumentFiles> documentFiles = storePurgeDao.findDocumentFiles(id);
        String reason = "Eliminado definitivamente"
                + (store.getRejectionReason() != null ? " (motivo del rechazo: " + store.getRejectionReason() + ")" : "")
                + (withData.isEmpty() ? "" : " con datos de operacion: " + String.join(", ", withData));
        recordStatusChange(store, store.getStatus(), "DELETED", reason);
        storePurgeDao.purge(id);

        // Los archivos se borran solo si la transaccion confirma, para no perderlos si el borrado falla.
        runAfterCommit(() -> deleteDocumentFiles(id, documentFiles));
    }

    @Override
    @Transactional
    public void resetSales(Long id, String confirmName) {
        StoreEntity store = storeRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + id));
        String storeName = store.getName() == null ? "" : store.getName().trim();
        if (confirmName == null || !confirmName.trim().equalsIgnoreCase(storeName)) {
            throw new IllegalArgumentException("Para reiniciar las ventas escribe el nombre exacto del local: "
                    + store.getName());
        }
        if (storePurgeDao.countProductionDocuments(id) > 0) {
            throw new IllegalArgumentException("El local tiene documentos electrónicos emitidos ante la DIAN en "
                    + "producción, que deben conservarse. No se pueden reiniciar sus ventas.");
        }
        long sales = storePurgeDao.countSales(id);
        recordStatusChange(store, store.getStatus(), "SALES_RESET", "Ventas reiniciadas: " + sales + " eliminadas");
        storePurgeDao.resetSales(id);
    }

    @Override
    @Transactional
    public void resetCatalog(String confirmName) {
        Long id = TenantContext.getStoreId();
        if (id == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        StoreEntity store = storeRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + id));
        String storeName = store.getName() == null ? "" : store.getName().trim();
        if (confirmName == null || !confirmName.trim().equalsIgnoreCase(storeName)) {
            throw new IllegalArgumentException("Para eliminar todos los productos escribe el nombre exacto del local: "
                    + store.getName());
        }
        if (storePurgeDao.countProductionDocuments(id) > 0) {
            throw new IllegalArgumentException("El local tiene documentos electrónicos emitidos ante la DIAN en "
                    + "producción, que deben conservarse. No se pueden eliminar sus productos.");
        }
        if (storePurgeDao.countPurchaseInvoiceEvidence(id) > 0) {
            throw new IllegalArgumentException("El local tiene compras con fotos de factura guardadas como auditoría, "
                    + "que deben conservarse. No se pueden eliminar sus productos.");
        }
        long products = storePurgeDao.countProducts(id);
        recordStatusChange(store, store.getStatus(), "CATALOG_RESET", "Catálogo eliminado: " + products + " productos");
        storePurgeDao.resetCatalog(id);
    }

    private void deleteDocumentFiles(Long storeId, List<StorePurgeDao.DocumentFiles> files) {
        for (StorePurgeDao.DocumentFiles file : files) {
            if (file.key() != null) {
                deleteQuietly(storeId, () -> privateStorage.delete(file.key()));
            }
            StoreDocumentFiles.publicKeyOf(file.url()).ifPresent(publicKey -> {
                deleteQuietly(storeId, () -> storageFacade.deleteFile(publicKey));
                // A copy can exist without a linked row (failed verification or relocation in progress).
                if (file.key() == null && privateStorage.isAvailable()) {
                    deleteQuietly(storeId, () -> privateStorage.delete("private/" + publicKey));
                }
            });
        }
    }

    /** The key or URL of a document is never logged: a legacy one is still a working public link. */
    private void deleteQuietly(Long storeId, Runnable deletion) {
        try {
            deletion.run();
        } catch (RuntimeException e) {
            log.warn("No se pudo borrar un documento del local {} tras eliminarlo: {}", storeId,
                    e.getClass().getName());
        }
    }

    /**
     * Asigna un ADMINISTRATOR sin local (ya con el correo verificado) a un local que no tiene ningún
     * administrador activo. No mueve usuarios ya asignados. Queda registrado en la auditoría.
     */
    @Override
    @Transactional
    public StoreDto assignOwner(Long storeId, Long userId) {
        StoreEntity store = storeRepository.findById(storeId)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + storeId));
        if ("REJECTED".equals(store.getStatus())) {
            throw new IllegalArgumentException("No se puede asignar un usuario a un local rechazado.");
        }
        UserDto user = userFacade.getById(userId);
        if (!"ADMINISTRATOR".equals(user.role()) || user.storeId() != null) {
            throw new IllegalArgumentException("Solo se puede asignar un ADMINISTRATOR que aun no tiene local.");
        }
        if (!user.emailVerified()) {
            throw new IllegalArgumentException("El usuario debe verificar su correo antes de asignarlo a un local.");
        }
        if (!userFacade.listActiveByStoreAndRoles(storeId, List.of("ADMINISTRATOR")).isEmpty()) {
            throw new IllegalArgumentException("El local ya tiene un administrador asignado.");
        }

        userFacade.assignStore(userId, storeId);

        var authentication = SecurityContextHolder.getContext().getAuthentication();
        StoreUserAuditEntity entry = new StoreUserAuditEntity();
        entry.setStoreId(store.getId());
        entry.setStoreName(store.getName());
        entry.setUserId(user.id());
        entry.setUsername(user.username());
        entry.setFullName(user.fullName());
        entry.setRole(user.role());
        entry.setAction("OWNER_ASSIGNED");
        entry.setPerformedBy(authentication != null ? authentication.getName() : "system");
        storeUserAuditRepository.save(entry);

        return toStoreDto(store);
    }

    @Override
    public List<PlanDto> listPlans() {
        Map<String, List<PlanExtraPack>> packsByPlan = planExtraPackRepository.findAllByOrderByPlanCodeAscDocumentsAsc()
                .stream().collect(Collectors.groupingBy(PlanExtraPack::getPlanCode));
        return planRepository.findAllByOrderBySortOrderAsc().stream()
                .map(plan -> planMapper.toDto(plan, packsByPlan.getOrDefault(plan.getCode(), List.of())))
                .toList();
    }

    /**
     * Reemplaza todo el contenido editable del plan (nombre, usuarios, precios, documentos, facturación y paquetes);
     * el código y el orden no cambian. Primero se bloquea la fila del plan (las ediciones del mismo plan se serializan);
     * los paquetes se reemplazan en la misma transacción: un DELETE masivo de los anteriores (se ejecuta al instante)
     * y luego los nuevos, porque (plan, documentos) es único. No hay tabla de auditoría para catálogos globales:
     * queda en el log.
     */
    @Override
    @Transactional
    public PlanDto updatePlan(String planCode, UpdatePlanCommand command) {
        if (planCode == null || planCode.isBlank()) {
            throw new EntityNotFoundException("Plan no encontrado: " + planCode);
        }
        // The row lock comes first, before anything else of the plan is read: concurrent edits of the same plan
        // queue here, so each one replaces the content the previous one left (never a mix of two requests).
        PlanEntity plan = planRepository.findByCodeForUpdate(planCode.trim().toUpperCase())
                .orElseThrow(() -> new EntityNotFoundException("Plan no encontrado: " + planCode));
        List<PlanExtraPack> newPacks = validatedPacks(plan.getCode(), command);

        List<PlanExtraPack> previousPacks = planExtraPackRepository.findByPlanCodeOrderByDocumentsAsc(plan.getCode());
        String previous = describePlan(plan, previousPacks);

        plan.setName(command.name().trim());
        plan.setMaxAdditionalUsers(command.maxAdditionalUsers());
        plan.setMonthlyPrice(command.monthlyPrice());
        plan.setYearlyPrice(command.yearlyPrice());
        plan.setIncludedDocumentsPerYear(command.includedDocumentsPerYear());
        plan.setBillingIncluded(command.billingIncluded());
        PlanEntity saved = planRepository.save(plan);

        planExtraPackRepository.deleteByPlanCode(saved.getCode());
        planExtraPackRepository.saveAll(newPacks);

        var authentication = SecurityContextHolder.getContext().getAuthentication();
        log.info("Plan changed by {}: plan={} before [{}] after [{}]",
                authentication != null ? authentication.getName() : "system", saved.getCode(),
                previous, describePlan(saved, newPacks));
        return planMapper.toDto(saved, newPacks);
    }

    /** What Bean Validation already checks on the controller, kept here for callers of the facade that skip it. */
    private static List<PlanExtraPack> validatedPacks(String planCode, UpdatePlanCommand command) {
        if (command == null || command.name() == null || command.name().isBlank()) {
            throw new IllegalArgumentException("El nombre del plan es obligatorio");
        }
        if (command.name().trim().length() > 50) {
            throw new IllegalArgumentException("El nombre del plan admite hasta 50 caracteres");
        }
        if (command.maxAdditionalUsers() == null || command.billingIncluded() == null) {
            throw new IllegalArgumentException("El límite de usuarios y si incluye facturación son obligatorios");
        }
        List<UpdatePlanCommand.ExtraPack> requested = command.extraPacks() == null ? List.of() : command.extraPacks();
        for (UpdatePlanCommand.ExtraPack pack : requested) {
            if (pack == null || pack.documents() == null || pack.price() == null) {
                throw new IllegalArgumentException("Cada paquete necesita cantidad de documentos y precio");
            }
        }
        if (UpdatePlanCommand.hasRepeatedDocuments(requested)) {
            throw new IllegalArgumentException("Los paquetes no pueden repetir la cantidad de documentos");
        }
        if (!command.isDocumentsDefinedWhenBillingIncluded()) {
            throw new IllegalArgumentException(UpdatePlanCommand.DOCUMENTS_REQUIRED_MESSAGE);
        }
        return requested.stream().map(pack -> {
            PlanExtraPack entity = new PlanExtraPack();
            entity.setPlanCode(planCode);
            entity.setDocuments(pack.documents());
            entity.setPrice(pack.price());
            return entity;
        }).toList();
    }

    private static String describePlan(PlanEntity plan, List<PlanExtraPack> packs) {
        String packText = packs.stream()
                .sorted(java.util.Comparator.comparingInt(PlanExtraPack::getDocuments))
                .map(p -> p.getDocuments() + "x" + p.getPrice())
                .collect(Collectors.joining(","));
        return "name=" + plan.getName() + ", maxAdditionalUsers=" + plan.getMaxAdditionalUsers()
                + ", monthly=" + plan.getMonthlyPrice() + ", yearly=" + plan.getYearlyPrice()
                + ", documentsPerYear=" + plan.getIncludedDocumentsPerYear()
                + ", billingIncluded=" + plan.isBillingIncluded() + ", packs=" + packText;
    }

    @Override
    public StorePlanCatalogDto getOwnPlanCatalog() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new EntityNotFoundException("El usuario no pertenece a un local.");
        }
        if (planStores.inheritsPlan(storeId)) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "El plan de una sucursal se maneja desde el local principal.");
        }
        StoreEntity store = storeRepository.findById(storeId)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + storeId));
        return new StorePlanCatalogDto(store.getPlanCode(), listPlans());
    }

    /**
     * Cambia el plan del local. Bajar de plan no desactiva a nadie: si el local ya excede el nuevo tope,
     * conserva sus usuarios pero no podrá crear ni reactivar más hasta estar dentro del límite.
     */
    @Override
    @Transactional
    public StoreDto changePlan(Long storeId, String planCode) {
        return changePlan(storeId, planCode, currentActor());
    }

    /** El mismo cambio con el actor explícito (proceso sin sesión, p. ej. el pago en línea); un actor vacío cuenta como "system". */
    @Override
    @Transactional
    public StoreDto changePlan(Long storeId, String planCode, String actor) {
        if (planCode == null || planCode.isBlank()) {
            throw new IllegalArgumentException("planCode es obligatorio.");
        }
        if (planStores.inheritsPlan(storeId)) {
            throw new IllegalStateException("Una sucursal usa el plan de su local principal; cambia el plan allí.");
        }
        PlanEntity plan = planRepository.findById(planCode.trim().toUpperCase())
                .orElseThrow(() -> new IllegalArgumentException("Plan invalido: " + planCode));
        StoreEntity store = storeRepository.findById(storeId)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + storeId));
        String previousCode = store.getPlanCode();
        if (!plan.getCode().equals(previousCode)) {
            String previousName = planRepository.findById(previousCode).map(PlanEntity::getName).orElse(previousCode);
            store.setPlanCode(plan.getCode());
            store = storeRepository.save(store);
            recordStatusChange(store, null, "PLAN_CHANGED", "Plan: " + previousName + " -> " + plan.getName(),
                    actor == null || actor.isBlank() ? "system" : actor.trim());
        }
        return toStoreDto(store);
    }

    @Override
    public Page<StoreUserAuditDto> getOwnerAssignments(Pageable pageable) {
        Pageable newestFirst = org.springframework.data.domain.PageRequest.of(
                pageable.getPageNumber(), pageable.getPageSize(),
                org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "createdAt", "id"));
        return storeUserAuditRepository.findAll(newestFirst).map(a -> new StoreUserAuditDto(
                a.getId(), a.getStoreId(), a.getStoreName(), a.getUserId(), a.getUsername(), a.getFullName(),
                a.getRole(), a.getAction(), a.getPerformedBy(), a.getCreatedAt()));
    }

    @Override
    public Page<StoreStatusAuditDto> getStatusAudit(String newStatus, String q, Pageable pageable) {
        String statusParam = (newStatus == null || newStatus.isBlank() || newStatus.equalsIgnoreCase("ALL"))
                ? null : newStatus.toUpperCase();
        String qParam = (q == null || q.isBlank()) ? null : q.trim();
        return statusAuditQueryDao.search(statusParam, qParam, pageable);
    }

    /** Deja constancia inmutable de quién cambió el estado del local y cuándo. */
    private void recordStatusChange(StoreEntity store, String previousStatus, String newStatus, String reason) {
        recordStatusChange(store, previousStatus, newStatus, reason, currentActor());
    }

    private static String currentActor() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null ? authentication.getName() : "system";
    }

    private void recordStatusChange(StoreEntity store, String previousStatus, String newStatus, String reason,
                                    String performedBy) {
        StoreStatusAuditEntity entry = new StoreStatusAuditEntity();
        entry.setStoreId(store.getId());
        entry.setStoreName(store.getName());
        entry.setStoreEmail(store.getEmail());
        entry.setStoreTaxId(store.getTaxId());
        entry.setPreviousStatus(previousStatus);
        entry.setNewStatus(newStatus);
        entry.setReason(reason != null && reason.length() > 255 ? reason.substring(0, 255) : reason);
        entry.setPerformedBy(performedBy);
        statusAuditRepository.save(entry);
    }

    @Override
    public List<StoreDocumentDto> getDocuments(Long storeId) {
        if (!storeRepository.existsById(storeId)) {
            throw new EntityNotFoundException("Local no encontrado con ID: " + storeId);
        }
        return documentRepository.findByStoreId(storeId).stream()
                .map(storeMapper::toDocumentDto).toList();
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED) // no database transaction while reading from storage
    public StoreDocumentFile getDocumentFile(Long storeId, Long docId) {
        StoreDocumentEntity doc = documentRepository.findById(docId)
                .filter(found -> found.getStoreId().equals(storeId))
                .orElseThrow(() -> new EntityNotFoundException("Documento no encontrado con ID: " + docId));
        String key = doc.getDocumentKey();
        if (key == null) {
            throw new IllegalStateException("Este documento todavía no se ha trasladado al almacenamiento privado.");
        }
        String filename = doc.getDocumentType().toLowerCase(Locale.ROOT) + "-" + docId
                + StoreDocumentFiles.extensionOf(key);
        return new StoreDocumentFile(privateStorage.load(key), StoreDocumentFiles.contentTypeOfKey(key), filename);
    }

    private static byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer el archivo adjunto.");
        }
    }

    @Override
    @Transactional
    public StoreDocumentDto reviewDocument(Long storeId, Long docId, ReviewDocumentCommand command) {
        StoreDocumentEntity doc = documentRepository.findById(docId)
                .orElseThrow(() -> new EntityNotFoundException("Documento no encontrado con ID: " + docId));
        if (!doc.getStoreId().equals(storeId)) {
            throw new IllegalArgumentException("El documento no pertenece al local indicado.");
        }
        String newStatus = command.status().toUpperCase();
        if (!Set.of("APPROVED", "REJECTED").contains(newStatus)) {
            throw new IllegalArgumentException("Estado de documento invalido. Use APPROVED o REJECTED.");
        }
        if ("REJECTED".equals(newStatus) && (command.rejectionReason() == null || command.rejectionReason().isBlank())) {
            throw new IllegalArgumentException("Se requiere motivo de rechazo.");
        }
        doc.setStatus(newStatus);
        doc.setRejectionReason(command.rejectionReason());
        doc.setVerifiedAt(LocalDateTime.now());
        StoreDocumentDto reviewed = storeMapper.toDocumentDto(documentRepository.save(doc));

        boolean approved = "APPROVED".equals(newStatus);
        notificationFacade.createNotification(new CreateNotificationCommand(
                storeId,
                approved ? "DOCUMENT_APPROVED" : "DOCUMENT_REJECTED",
                approved ? "Documento aprobado" : "Documento rechazado",
                approved
                        ? "Tu " + documentTypeLabel(doc.getDocumentType()) + " fue aprobado."
                        : "Tu " + documentTypeLabel(doc.getDocumentType()) + " fue rechazado"
                                + (command.rejectionReason() != null ? ": " + command.rejectionReason() : "."),
                "/documents"
        ));

        return reviewed;
    }

    private static String documentTypeLabel(String documentType) {
        if (documentType == null) {
            return "documento";
        }
        return switch (documentType) {
            case "RUT" -> "RUT";
            case "COMMERCE_CHAMBER" -> "Cámara de Comercio";
            case "ID_CARD" -> "Cédula";
            case "BANK_CERTIFICATE" -> "Certificación Bancaria";
            default -> "documento";
        };
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Set<StoreTemplate> getTemplatesForStore(Long storeId) {
        return StoreTemplate.parseAll(getById(storeId).templates());
    }

    @Override
    @Transactional
    public StoreDto updateExtraTemplates(Long storeId, UpdateStoreTemplatesCommand command) {
        if (command == null || command.extraTemplates() == null) {
            throw new IllegalArgumentException("Las plantillas extra son obligatorias (puede ser una lista vacía).");
        }
        StoreEntity entity = storeRepository.findById(storeId)
                .orElseThrow(() -> new EntityNotFoundException("Local no encontrado con ID: " + storeId));
        entity.setExtraTemplates(new java.util.LinkedHashSet<>(StoreTemplate.parseAll(command.extraTemplates())));
        return toStoreDto(storeRepository.save(entity));
    }

    @Override
    public List<StoreCategoryDto> listCategories() {
        return categoryRepository.findByActiveTrue().stream()
                .map(storeMapper::toCategoryDto).toList();
    }

    @Override
    @Transactional
    public StoreCategoryDto createCategory(CreateStoreCategoryCommand command) {
        if (categoryRepository.existsByNameIgnoreCase(command.name())) {
            throw new IllegalArgumentException("Ya existe una categoria con ese nombre.");
        }
        StoreCategoryEntity entity = new StoreCategoryEntity();
        entity.setName(command.name());
        entity.setDescription(command.description());
        java.util.Set<StoreTemplate> templates = StoreTemplate.parseAll(command.templateKeys());
        entity.setTemplates(new java.util.LinkedHashSet<>(templates.isEmpty() ? java.util.Set.of(StoreTemplate.RETAIL) : templates));
        entity.setTheme(StoreTheme.parse(command.theme(), StoreTheme.DEFAULT));
        entity.setActive(true);
        return storeMapper.toCategoryDto(categoryRepository.save(entity));
    }

    @Override
    @Transactional
    public StoreCategoryDto updateCategory(Long id, CreateStoreCategoryCommand command) {
        StoreCategoryEntity entity = categoryRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Categoria no encontrada con ID: " + id));
        entity.setName(command.name());
        entity.setDescription(command.description());
        java.util.Set<StoreTemplate> templates = StoreTemplate.parseAll(command.templateKeys());
        if (!templates.isEmpty()) {
            entity.setTemplates(new java.util.LinkedHashSet<>(templates));
        }
        entity.setTheme(StoreTheme.parse(command.theme(), entity.getTheme()));
        return storeMapper.toCategoryDto(categoryRepository.save(entity));
    }

    @Override
    @Transactional
    public void deleteCategory(Long id) {
        StoreCategoryEntity entity = categoryRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Categoria no encontrada con ID: " + id));
        entity.setActive(false);
        categoryRepository.save(entity);
    }

    private StoreDto toStoreDto(StoreEntity store) {
        StoreCategoryEntity category = store.getStoreCategoryId() == null ? null
                : categoryRepository.findById(store.getStoreCategoryId()).orElse(null);
        return storeMapper.toDto(store, category);
    }
}