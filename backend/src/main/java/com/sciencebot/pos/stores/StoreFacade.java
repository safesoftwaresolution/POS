package com.sciencebot.pos.stores;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface StoreFacade {
    StoreMetricsDto getMetrics();
    Page<StoreDto> searchStores(String status, String q, Pageable pageable);
    StoreDto createStore(CreateStoreCommand command);
    StoreDto updateStore(Long id, UpdateStoreCommand command);
    StoreDto changeStatus(Long id, String newStatus);
    StoreDto verifyEmail(Long id);
    StoreDto getById(Long id);
    /** Estado del local (ACTIVE, PENDING_VERIFICATION...) o null si no existe; consulta liviana para el filtro JWT. */
    String getStoreStatus(Long storeId);
    /** Business the store belongs to, or null when it is standalone (or does not exist). */
    Long getBusinessId(Long storeId);
    /** Branches (stores) of a business, oldest first. */
    List<StoreDto> listByBusiness(Long businessId);
    /** Puts a standalone store into a business. Fails if the store does not exist or already has a business. */
    void attachToBusiness(Long storeId, Long businessId);
    /** Creates a pending-review store that already belongs to the business, with its settings seeded. */
    StoreDto createBranch(Long businessId, CreateStoreCommand command);
    /** Takes a store out of the given business without deleting it. Fails if it belongs to a different one. */
    void detachFromBusiness(Long storeId, Long businessId);
    /** Auto-registro self-service: crea el local del ADMINISTRATOR autenticado (que aun no tiene uno). */
    StoreDto registerOwnStore(String ownerUsername, CreateStoreCommand command);
    /** Local del ADMINISTRATOR autenticado. */
    StoreDto getOwnStore(String ownerUsername);
    /** Actualiza los datos "seguros" del local del ADMINISTRATOR autenticado (no email/status). */
    StoreDto updateOwnStore(String ownerUsername, UpdateOwnStoreCommand command);
    /** Documentos KYC subidos por el local del ADMINISTRATOR autenticado. */
    List<StoreDocumentDto> getOwnDocuments(String ownerUsername);
    /** Sube un nuevo documento KYC (queda en PENDING) para el local del ADMINISTRATOR autenticado. */
    StoreDocumentDto uploadOwnDocument(String ownerUsername, String documentType, MultipartFile file);
    /** Rechaza un local pendiente con un motivo obligatorio. */
    StoreDto rejectStore(Long id, String reason);
    /** Reenvía a revisión el local rechazado del ADMINISTRATOR autenticado: vuelve a PENDING_VERIFICATION sin motivo. */
    StoreDto resubmitOwnStore(String ownerUsername);
    /**
     * Elimina definitivamente un local con todos sus datos; sus administradores quedan sin local (no se borran).
     * Rechaza locales con facturas electrónicas validadas. Salvo un rechazado sin operación, exige el nombre exacto
     * del local en {@code confirmName}.
     */
    void deleteStore(Long id, String confirmName);

    /**
     * Borra las ventas del local y todo lo que cuelga de ellas (devoluciones, correcciones, caja, fiado y documentos
     * de prueba), conservando catálogo, stock y clientes. Exige el nombre exacto del local y lo rechaza si tiene
     * documentos electrónicos en producción.
     */
    void resetSales(Long id, String confirmName);
    /**
     * Borra todos los productos del local activo con su inventario y todo su historial (ventas, compras, movimientos,
     * caja). Exige el nombre exacto del local y lo rechaza si hay documentos electrónicos en producción o compras con
     * fotos de factura guardadas como auditoría.
     */
    void resetCatalog(String confirmName);
    /** Asigna un ADMINISTRATOR sin local a un local sin administrador activo (solo SUPER_ADMIN; auditado). */
    StoreDto assignOwner(Long storeId, Long userId);
    /** Historial de solo lectura de las asignaciones de usuarios a locales, de la más reciente a la más antigua. */
    Page<StoreUserAuditDto> getOwnerAssignments(Pageable pageable);
    /** Planes disponibles, del más básico al más alto. */
    List<PlanDto> listPlans();
    /** Cambia el plan de un local (SUPER_ADMIN; auditado). No borra usuarios si el nuevo tope es menor. */
    StoreDto changePlan(Long storeId, String planCode);
    /**
     * Igual que {@link #changePlan(Long, String)} pero con el actor explícito: lo usa un proceso sin sesión
     * (el pago en línea aprobado por el webhook) para que la auditoría diga quién cambió el plan en lugar de
     * tomarlo del {@code SecurityContext}. Un actor vacío cuenta como "system".
     */
    StoreDto changePlan(Long storeId, String planCode, String actor);
    /**
     * Reemplaza todo el contenido editable de un plan (SUPER_ADMIN): nombre, usuarios, precios, documentos, facturación
     * y paquetes; null limpia el precio o los documentos y una lista vacía quita los paquetes. Los documentos y la
     * facturación fijan el cupo anual de facturas (RN-BILL-022). Se registra en el log, no en auditoría.
     */
    PlanDto updatePlan(String planCode, UpdatePlanCommand command);
    /** Catálogo de planes y plan actual del local en contexto (TenantContext). Lanza EntityNotFoundException si no hay local. */
    StorePlanCatalogDto getOwnPlanCatalog();
    /** Historial de solo lectura de cambios de estado de locales (registro, aprobación, rechazo...). */
    Page<StoreStatusAuditDto> getStatusAudit(String newStatus, String q, Pageable pageable);
    List<StoreDocumentDto> getDocuments(Long storeId);
    StoreDocumentDto reviewDocument(Long storeId, Long docId, ReviewDocumentCommand command);
    /** File of a document of that store. The caller must have authorized the reader. */
    StoreDocumentFile getDocumentFile(Long storeId, Long docId);
    /** Templates the given store runs with: its category's plus its extras (RETAIL when it has none). */
    java.util.Set<StoreTemplate> getTemplatesForStore(Long storeId);
    /** Replaces the extra templates of a store (SUPER_ADMIN); an empty list removes them. */
    StoreDto updateExtraTemplates(Long storeId, UpdateStoreTemplatesCommand command);
    List<StoreCategoryDto> listCategories();
    /** Whether the store shows the point of sale (true unless its administrator turned it off). */
    boolean usesPos(Long storeId);
    /** Shows or hides the point of sale for that store; a UI preference, sales endpoints are not affected. */
    void updateUsesPos(Long storeId, boolean usesPos);
    StoreCategoryDto createCategory(CreateStoreCategoryCommand command);
    StoreCategoryDto updateCategory(Long id, CreateStoreCategoryCommand command);
    void deleteCategory(Long id);
}