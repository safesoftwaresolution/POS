package com.sciencebot.pos.stores.internal.controllers;

import jakarta.validation.Valid;
import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreDocumentDto;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.StoreFacade;
import com.sciencebot.pos.stores.StorePlanCatalogDto;
import com.sciencebot.pos.stores.StoreStatusDto;
import com.sciencebot.pos.stores.StoreTemplateDto;
import jakarta.persistence.EntityNotFoundException;
import com.sciencebot.pos.stores.UpdateOwnStoreCommand;
import com.sciencebot.pos.stores.UpdatePosPreferenceCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/stores")
@Tag(name = "Onboarding de Locales", description = "Auto-registro del local por su propio ADMINISTRATOR")
public class StoreOnboardingController {

    private final StoreFacade storeFacade;

    private final com.sciencebot.pos.stores.PlanStoreResolver planStores;

    public StoreOnboardingController(StoreFacade storeFacade, com.sciencebot.pos.stores.PlanStoreResolver planStores) {
        this.planStores = planStores;
        this.storeFacade = storeFacade;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Registrar mi local", description = "Crea el local del ADMINISTRATOR autenticado (que aun no tiene uno). Queda en PENDING_VERIFICATION.")
    public ResponseEntity<StoreDto> registerOwnStore(@Valid @RequestBody CreateStoreCommand command, Authentication authentication) {
        StoreDto created = storeFacade.registerOwnStore(authentication.getName(), command);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Obtener mi local", description = "Retorna el local del ADMINISTRATOR autenticado.")
    public ResponseEntity<StoreDto> getOwnStore(Authentication authentication) {
        return ResponseEntity.ok(storeFacade.getOwnStore(authentication.getName()));
    }

    @GetMapping("/me/template")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Plantilla y tema de mi local", description = "Plantillas funcionales (RETAIL, FOOD, APPOINTMENTS: las de la categoria del local mas sus extras) y tema visual del local del usuario autenticado, para cualquier rol del local. `template` es la principal.")
    public ResponseEntity<StoreTemplateDto> getOwnTemplate() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new EntityNotFoundException("El usuario no pertenece a un local.");
        }
        StoreDto store = storeFacade.getById(storeId);
        return ResponseEntity.ok(new StoreTemplateDto(store.template(), store.theme(), store.templates(),
                storeFacade.usesPos(storeId), store.name(), planStores.inheritsPlan(storeId)));
    }

    @PostMapping("/me/reset-catalog")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Eliminar todos los productos de mi local", description = "Borra definitivamente productos, "
            + "inventario, ventas, compras, combos y caja del local en contexto. Conserva clientes, proveedores, "
            + "subcategorias y configuracion. Body {\"confirmName\": \"...\"}. 400 si el nombre no coincide, hay "
            + "documentos DIAN en produccion o compras con fotos de factura.")
    public ResponseEntity<Void> resetCatalog(@RequestBody(required = false) java.util.Map<String, String> body) {
        storeFacade.resetCatalog(body == null ? null : body.get("confirmName"));
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/me/pos")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Usar o no el punto de venta", description = "Muestra u oculta el punto de venta en el menu del local en contexto. Es solo una preferencia de pantalla.")
    public ResponseEntity<Void> updatePosPreference(@Valid @RequestBody UpdatePosPreferenceCommand command) {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new EntityNotFoundException("El usuario no pertenece a un local.");
        }
        storeFacade.updateUsesPos(storeId, command.usesPos());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me/status")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Estado de mi local", description = "Estado del local del usuario autenticado, para cualquier rol del local. Se puede consultar aunque el local no esté activo (el resto de la API responde 403 StoreNotActive).")
    public ResponseEntity<StoreStatusDto> getOwnStatus() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new EntityNotFoundException("El usuario no pertenece a un local.");
        }
        return ResponseEntity.ok(new StoreStatusDto(storeFacade.getStoreStatus(storeId)));
    }

    @GetMapping("/me/plans")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Mi plan y el catalogo de planes", description = "Plan actual del local en contexto (el de la sucursal activa) y todos los planes con su tope de usuarios y precios (null si no estan definidos). Solo un local ACTIVO llega aqui.")
    public ResponseEntity<StorePlanCatalogDto> getOwnPlans() {
        return ResponseEntity.ok(storeFacade.getOwnPlanCatalog());
    }

    @PutMapping("/me")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Actualizar mi local", description = "Actualiza nombre, teléfono, sitio web, dirección y NIT del local del ADMINISTRATOR autenticado. El correo y el estado de verificación no se pueden cambiar por esta vía.")
    public ResponseEntity<StoreDto> updateOwnStore(@RequestBody UpdateOwnStoreCommand command, Authentication authentication) {
        return ResponseEntity.ok(storeFacade.updateOwnStore(authentication.getName(), command));
    }

    @PostMapping("/me/resubmit")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Reenviar mi local a revisión", description = "Pasa el local rechazado del ADMINISTRATOR autenticado de REJECTED a PENDING_VERIFICATION y borra el motivo del rechazo. Responde 400 si el local no está rechazado.")
    public ResponseEntity<StoreDto> resubmitOwnStore(Authentication authentication) {
        return ResponseEntity.ok(storeFacade.resubmitOwnStore(authentication.getName()));
    }

    @GetMapping("/me/documents")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Listar mis documentos legales", description = "Documentos KYC subidos por el local del ADMINISTRATOR autenticado.")
    public ResponseEntity<List<StoreDocumentDto>> getOwnDocuments(Authentication authentication) {
        return ResponseEntity.ok(storeFacade.getOwnDocuments(authentication.getName()));
    }

    @PostMapping(value = "/me/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Subir un documento legal", description = "Sube un nuevo documento KYC (RUT, Cámara de Comercio, cédula, certificación bancaria u otro) para el local del ADMINISTRATOR autenticado. Queda en PENDING hasta que el backoffice lo revise.")
    public ResponseEntity<StoreDocumentDto> uploadOwnDocument(
            @RequestParam("documentType") String documentType,
            @RequestParam("file") MultipartFile file,
            Authentication authentication) {
        StoreDocumentDto uploaded = storeFacade.uploadOwnDocument(authentication.getName(), documentType, file);
        return ResponseEntity.status(HttpStatus.CREATED).body(uploaded);
    }
}
