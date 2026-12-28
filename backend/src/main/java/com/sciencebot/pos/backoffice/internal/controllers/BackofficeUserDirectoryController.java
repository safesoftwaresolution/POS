package com.sciencebot.pos.backoffice.internal.controllers;

import com.sciencebot.pos.auth.AuthFacade;
import com.sciencebot.pos.backoffice.BackofficeUserDto;
import com.sciencebot.pos.backoffice.StorePlanUsageDto;
import com.sciencebot.pos.backoffice.StoreWithoutOwnerDto;
import com.sciencebot.pos.backoffice.internal.repositories.UserDirectoryDao;
import com.sciencebot.pos.stores.StoreFacade;
import com.sciencebot.pos.users.CreateUserCommand;
import com.sciencebot.pos.users.UserDeletionAuditDto;
import com.sciencebot.pos.users.UserDto;
import com.sciencebot.pos.users.UserFacade;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/backoffice")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Back Office - Directorio de usuarios",
        description = "Usuarios de la plataforma con su local y rol, alta de usuarios de local, locales sin dueño y candidatos a asignar")
public class BackofficeUserDirectoryController {

    private static final Set<String> ROLES = Set.of("SUPER_ADMIN", "ADMINISTRATOR", "SUPERVISOR", "SELLER");

    private static final Set<String> STORE_ROLES = Set.of("ADMINISTRATOR", "SUPERVISOR", "SELLER");

    private final UserDirectoryDao userDirectoryDao;
    private final AuthFacade authFacade;
    private final UserFacade userFacade;
    private final StoreFacade storeFacade;

    public BackofficeUserDirectoryController(UserDirectoryDao userDirectoryDao, AuthFacade authFacade, UserFacade userFacade,
                                             StoreFacade storeFacade) {
        this.userDirectoryDao = userDirectoryDao;
        this.authFacade = authFacade;
        this.userFacade = userFacade;
        this.storeFacade = storeFacade;
    }

    @PostMapping("/users")
    @Operation(summary = "Crear un usuario de un local",
            description = "Rol ADMINISTRATOR, SUPERVISOR o SELLER; el local y el correo son obligatorios. Responde 404 si el local "
                    + "no existe y 400 si el rol no es de local, el usuario o correo ya existen o el plan no admite mas usuarios.")
    public ResponseEntity<UserDto> createStoreUser(@Valid @RequestBody CreateUserCommand command) {
        if (!STORE_ROLES.contains(command.role().toUpperCase())) {
            throw new IllegalArgumentException("El rol debe ser ADMINISTRATOR, SUPERVISOR o SELLER.");
        }
        if (command.storeId() == null) {
            throw new IllegalArgumentException("El local es obligatorio.");
        }
        if (command.email() == null || command.email().isBlank()) {
            throw new IllegalArgumentException("El correo electrónico es obligatorio.");
        }
        if (storeFacade.getStoreStatus(command.storeId()) == null) {
            throw new EntityNotFoundException("Local no encontrado con ID: " + command.storeId());
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(userFacade.createUser(command));
    }

    @GetMapping("/users")
    @Operation(summary = "Directorio de usuarios con su local y rol",
            description = "Filtros opcionales: role, storeId, q (nombre, usuario, correo o local) y unassigned=true (ADMINISTRATOR sin local).")
    public ResponseEntity<Page<BackofficeUserDto>> search(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) Long storeId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "false") boolean unassigned,
            Pageable pageable) {
        String roleParam = (role == null || role.isBlank() || role.equalsIgnoreCase("ALL")) ? null : role.toUpperCase();
        if (roleParam != null && !ROLES.contains(roleParam)) {
            throw new IllegalArgumentException("Rol invalido: " + role);
        }
        String qParam = (q == null || q.isBlank()) ? null : q.trim();
        return ResponseEntity.ok(userDirectoryDao.search(roleParam, storeId, qParam, unassigned, pageable));
    }

    @GetMapping("/users/assignable-owners")
    @Operation(summary = "ADMINISTRATOR verificados que aun no tienen local (candidatos a asignar)")
    public ResponseEntity<List<BackofficeUserDto>> assignableOwners() {
        return ResponseEntity.ok(userDirectoryDao.findAssignableOwners());
    }

    @GetMapping("/store-plan-usage")
    @Operation(summary = "Plan de cada local y usuarios activos que usa frente a su tope")
    public ResponseEntity<List<StorePlanUsageDto>> storePlanUsage() {
        return ResponseEntity.ok(userDirectoryDao.findStorePlanUsage());
    }

    @GetMapping("/stores-without-owner")
    @Operation(summary = "Locales sin ningun administrador activo")
    public ResponseEntity<List<StoreWithoutOwnerDto>> storesWithoutOwner() {
        return ResponseEntity.ok(userDirectoryDao.findStoresWithoutOwner());
    }

    @PatchMapping("/users/{userId}/status")
    @Operation(summary = "Inactivar o reactivar a un usuario",
            description = "Body {\"active\": true|false}. Al inactivar se cierran sus sesiones. Responde 400 si es un super administrador, "
                    + "uno mismo o el ultimo administrador activo del local, y 409 si reactivar supera el tope del plan.")
    public ResponseEntity<Void> changeStatus(@PathVariable Long userId, @RequestBody Map<String, Boolean> body) {
        Boolean active = body == null ? null : body.get("active");
        if (active == null) {
            throw new IllegalArgumentException("El campo 'active' es requerido");
        }
        authFacade.setAccountActive(userId, active);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/user-deletions")
    @Operation(summary = "Historial de usuarios eliminados definitivamente",
            description = "Solo lectura, el mas reciente primero: quien era, de que local, quien lo elimino y cuando. "
                    + "Los locales eliminados quedan en la auditoria de locales (estado DELETED).")
    public ResponseEntity<Page<UserDeletionAuditDto>> userDeletions(Pageable pageable) {
        return ResponseEntity.ok(userFacade.listDeletionAudit(pageable));
    }

    @DeleteMapping("/users/{userId}")
    @Operation(summary = "Eliminar definitivamente a un usuario",
            description = "No se puede deshacer. Responde 409 si el usuario tiene ventas, compras, movimientos o devoluciones "
                    + "(en ese caso solo se puede inactivar) y 400 si es un super administrador, uno mismo o el unico administrador activo del local.")
    public ResponseEntity<Void> deleteUser(@PathVariable Long userId) {
        authFacade.deleteAccount(userId);
        return ResponseEntity.noContent().build();
    }
}
