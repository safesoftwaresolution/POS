package com.sciencebot.pos.stores.internal.controllers;

import jakarta.validation.Valid;
import com.sciencebot.pos.stores.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@Tag(name = "Back Office - Locales", description = "Gestion de locales del SaaS (SUPER_ADMIN)")
public class StoreController {

    private final StoreFacade storeFacade;

    public StoreController(StoreFacade storeFacade) {
        this.storeFacade = storeFacade;
    }

    @GetMapping("/api/v1/backoffice/metrics")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Metricas SaaS del Back Office")
    public ResponseEntity<StoreMetricsDto> getMetrics() {
        return ResponseEntity.ok(storeFacade.getMetrics());
    }

    @GetMapping("/api/v1/backoffice/stores")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Listar/buscar locales con filtros")
    public ResponseEntity<Page<StoreDto>> searchStores(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            Pageable pageable) {
        return ResponseEntity.ok(storeFacade.searchStores(status, q, pageable));
    }

    @GetMapping("/api/v1/backoffice/store-status-audit")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Historial de auditoría (solo lectura) de cambios de estado de locales: registro, aprobación, rechazo...")
    public ResponseEntity<Page<StoreStatusAuditDto>> getStatusAudit(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            Pageable pageable) {
        return ResponseEntity.ok(storeFacade.getStatusAudit(status, q, pageable));
    }

    @GetMapping("/api/v1/backoffice/stores/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Obtener un local por ID")
    public ResponseEntity<StoreDto> getById(@PathVariable Long id) {
        return ResponseEntity.ok(storeFacade.getById(id));
    }

    @PostMapping("/api/v1/backoffice/stores")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Crear un nuevo local")
    public ResponseEntity<StoreDto> createStore(@Valid @RequestBody CreateStoreCommand command) {
        return ResponseEntity.status(HttpStatus.CREATED).body(storeFacade.createStore(command));
    }

    @PutMapping("/api/v1/backoffice/stores/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Actualizar datos de un local")
    public ResponseEntity<StoreDto> updateStore(@PathVariable Long id, @RequestBody UpdateStoreCommand command) {
        return ResponseEntity.ok(storeFacade.updateStore(id, command));
    }

    @PatchMapping("/api/v1/backoffice/stores/{id}/status")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Cambiar estado del local (ACTIVE, INACTIVE, SUSPENDED, PENDING_VERIFICATION)")
    public ResponseEntity<StoreDto> changeStatus(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return ResponseEntity.ok(storeFacade.changeStatus(id, body.get("status")));
    }

    @GetMapping("/api/v1/backoffice/plans")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Planes disponibles y su tope de usuarios")
    public ResponseEntity<List<PlanDto>> listPlans() {
        return ResponseEntity.ok(storeFacade.listPlans());
    }

    @PutMapping("/api/v1/backoffice/plans/{code}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Editar un plan (reemplazo completo)",
            description = "Reemplaza todo el contenido editable del plan: nombre, usuarios adicionales, precios mensual y anual, documentos incluidos por año, si incluye facturacion y sus paquetes adicionales (el codigo y el orden no cambian). Un precio o documentos null o ausente quedan sin definir y una lista de paquetes vacia o ausente quita los paquetes. Solo catalogo: no cuenta ni bloquea documentos electronicos. 400 si un dato es invalido (nombre vacio o de mas de 50 caracteres, usuarios fuera de 0-1000, precios negativos o de mas de 10 enteros / 2 decimales, documentos fuera de 0-1000000, mas de 5 paquetes o paquetes con la misma cantidad); 404 si el plan no existe. El cambio queda en el log, no en la auditoria.")
    public ResponseEntity<PlanDto> updatePlan(@PathVariable String code, @Valid @RequestBody UpdatePlanCommand command) {
        return ResponseEntity.ok(storeFacade.updatePlan(code, command));
    }

    @PatchMapping("/api/v1/backoffice/stores/{id}/plan")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Cambiar el plan de un local",
            description = "Bajar de plan no desactiva usuarios: el local conserva los que ya tiene pero no puede crear ni reactivar mas hasta estar dentro del limite.")
    public ResponseEntity<StoreDto> changePlan(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return ResponseEntity.ok(storeFacade.changePlan(id, body == null ? null : body.get("planCode")));
    }

    @PutMapping("/api/v1/backoffice/stores/{id}/templates")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Plantillas extra de un local",
            description = "Reemplaza las plantillas extra del local (RETAIL, FOOD, APPOINTMENTS), que se suman a las de su categoria. Una lista vacia las quita.")
    public ResponseEntity<StoreDto> updateExtraTemplates(@PathVariable Long id, @RequestBody UpdateStoreTemplatesCommand command) {
        return ResponseEntity.ok(storeFacade.updateExtraTemplates(id, command));
    }

    @PostMapping("/api/v1/backoffice/stores/{storeId}/assign-owner")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Asignar un ADMINISTRATOR sin local a un local sin administrador",
            description = "Solo locales sin administrador activo y usuarios ADMINISTRATOR verificados que aun no tienen local. No mueve usuarios ya asignados; queda en la auditoria.")
    public ResponseEntity<StoreDto> assignOwner(@PathVariable Long storeId, @RequestBody Map<String, Long> body) {
        Long userId = body == null ? null : body.get("userId");
        if (userId == null) {
            throw new IllegalArgumentException("userId es obligatorio.");
        }
        return ResponseEntity.ok(storeFacade.assignOwner(storeId, userId));
    }

    @GetMapping("/api/v1/backoffice/user-assignments")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Historial (solo lectura) de asignaciones de usuarios a locales")
    public ResponseEntity<Page<StoreUserAuditDto>> getOwnerAssignments(Pageable pageable) {
        return ResponseEntity.ok(storeFacade.getOwnerAssignments(pageable));
    }

    @PatchMapping("/api/v1/backoffice/stores/{id}/reject")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Rechazar un local pendiente (requiere motivo)")
    public ResponseEntity<StoreDto> rejectStore(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return ResponseEntity.ok(storeFacade.rejectStore(id, body.get("reason")));
    }

    @DeleteMapping("/api/v1/backoffice/stores/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Eliminar definitivamente un local",
            description = "Borra el local con todos sus datos y documentos; sus administradores quedan sin local (no se eliminan). "
                    + "Body opcional {\"confirmName\": \"...\"}: obligatorio salvo para un rechazado que nunca operó. "
                    + "400 si el nombre no coincide o el local tiene facturas electronicas validadas. "
                    + "La auditoria conserva un evento DELETED con los datos del local.")
    public ResponseEntity<Void> deleteStore(@PathVariable Long id,
                                            @RequestBody(required = false) Map<String, String> body) {
        storeFacade.deleteStore(id, body == null ? null : body.get("confirmName"));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/v1/backoffice/stores/{id}/reset-sales")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Reiniciar las ventas de un local",
            description = "Borra ventas, devoluciones, correcciones, turnos de caja, movimientos de fiado (saldos en 0) "
                    + "y documentos de prueba. Conserva productos, stock, clientes, compras y configuracion. Body "
                    + "{\"confirmName\": \"...\"}. 400 si el nombre no coincide o hay documentos en produccion.")
    public ResponseEntity<Void> resetSales(@PathVariable Long id,
                                           @RequestBody(required = false) Map<String, String> body) {
        storeFacade.resetSales(id, body == null ? null : body.get("confirmName"));
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/api/v1/backoffice/stores/{id}/verify-email")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Marcar correo del local como verificado")
    public ResponseEntity<StoreDto> verifyEmail(@PathVariable Long id) {
        return ResponseEntity.ok(storeFacade.verifyEmail(id));
    }

    @GetMapping("/api/v1/backoffice/stores/{storeId}/documents")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Listar documentos enviados por un local")
    public ResponseEntity<List<StoreDocumentDto>> getDocuments(@PathVariable Long storeId) {
        return ResponseEntity.ok(storeFacade.getDocuments(storeId));
    }

    @GetMapping("/api/v1/backoffice/stores/{storeId}/documents/{docId}/file")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Descargar el archivo de un documento del local",
            description = "Se lee del almacenamiento privado. 404 si el documento no es del local; 409 si aun no se "
                    + "ha trasladado o el almacenamiento privado no esta disponible.")
    public ResponseEntity<byte[]> getDocumentFile(@PathVariable Long storeId, @PathVariable Long docId) {
        StoreDocumentFile file = storeFacade.getDocumentFile(storeId, docId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.filename()).build().toString())
                .body(file.content());
    }

    @PatchMapping("/api/v1/backoffice/stores/{storeId}/documents/{docId}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Aprobar o rechazar un documento del local")
    public ResponseEntity<StoreDocumentDto> reviewDocument(
            @PathVariable Long storeId,
            @PathVariable Long docId,
            @RequestBody ReviewDocumentCommand command) {
        return ResponseEntity.ok(storeFacade.reviewDocument(storeId, docId, command));
    }

    @GetMapping("/api/v1/backoffice/store-categories")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Listar categorias de locales")
    public ResponseEntity<List<StoreCategoryDto>> listCategories() {
        return ResponseEntity.ok(storeFacade.listCategories());
    }

    @PostMapping("/api/v1/backoffice/store-categories")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Crear categoria de local")
    public ResponseEntity<StoreCategoryDto> createCategory(@RequestBody CreateStoreCategoryCommand command) {
        return ResponseEntity.status(HttpStatus.CREATED).body(storeFacade.createCategory(command));
    }

    @PutMapping("/api/v1/backoffice/store-categories/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Actualizar categoria de local")
    public ResponseEntity<StoreCategoryDto> updateCategory(@PathVariable Long id, @RequestBody CreateStoreCategoryCommand command) {
        return ResponseEntity.ok(storeFacade.updateCategory(id, command));
    }

    @DeleteMapping("/api/v1/backoffice/store-categories/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Desactivar categoria de local")
    public ResponseEntity<Void> deleteCategory(@PathVariable Long id) {
        storeFacade.deleteCategory(id);
        return ResponseEntity.noContent().build();
    }
}