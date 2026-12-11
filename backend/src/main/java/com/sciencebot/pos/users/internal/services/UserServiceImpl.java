package com.sciencebot.pos.users.internal.services;

import com.sciencebot.pos.config.security.PosUserDetails;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.users.*;
import com.sciencebot.pos.users.internal.entities.User;
import com.sciencebot.pos.users.internal.entities.UserDeletionAudit;
import com.sciencebot.pos.users.internal.repositories.UserDeletionAuditRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import com.sciencebot.pos.users.internal.repositories.UserRepository;
import com.sciencebot.pos.users.internal.mappers.UserMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sciencebot.pos.storage.StorageFacade;
import com.sciencebot.pos.stores.StoreFacade;
import org.springframework.beans.factory.ObjectProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import jakarta.persistence.EntityNotFoundException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@Transactional(readOnly = true)
public class UserServiceImpl implements UserFacade, UserDetailsService {

    private static final Logger log = LoggerFactory.getLogger(UserServiceImpl.class);

    private static final Set<String> ALLOWED_ROLES = Set.of("ADMINISTRATOR", "SUPERVISOR", "SELLER", "SUPER_ADMIN");

    private static final Set<String> DOCUMENT_TYPES = Set.of("CC", "CE", "TI", "PA", "PPT", "NIT");
    private static final Pattern DOCUMENT_NUMBER = Pattern.compile("[A-Za-z0-9-]{3,20}");

    /** Raíz de las fotos de perfil en R2; distinta de imagenes-productos/ para que la limpieza de huérfanas no las toque. */
    /** Appended (with the id) to the username of a deleted user so the original one can be registered again. */
    private static final String DELETED_SUFFIX = "~del";
    private static final int MAX_USERNAME_LENGTH = 50;
    private static final String AVATAR_ROOT = "imagenes-avatares/";
    private static final long AVATAR_MAX_BYTES = 512 * 1024;
    private static final int AVATAR_MAX_PX = 512;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;
    private final UserQuotaPolicy userQuotaPolicy;
    private final UserDeletionAuditRepository deletionAuditRepository;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;
    private final StorageFacade storageFacade;
    /** Diferido: StoreServiceImpl ya depende de UserFacade, así que inyectarlo directo crearía un ciclo. */
    private final ObjectProvider<StoreFacade> storeFacadeProvider;

    public UserServiceImpl(
            UserRepository userRepository,
            @org.springframework.context.annotation.Lazy PasswordEncoder passwordEncoder,
            UserMapper userMapper,
            UserQuotaPolicy userQuotaPolicy,
            UserDeletionAuditRepository deletionAuditRepository,
            org.springframework.context.ApplicationEventPublisher eventPublisher,
            @Autowired(required = false) StorageFacade storageFacade,
            ObjectProvider<StoreFacade> storeFacadeProvider) {
        this.storeFacadeProvider = storeFacadeProvider;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.userMapper = userMapper;
        this.userQuotaPolicy = userQuotaPolicy;
        this.deletionAuditRepository = deletionAuditRepository;
        this.eventPublisher = eventPublisher;
        this.storageFacade = storageFacade;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("Usuario no encontrado: " + username));

        return new PosUserDetails(
                user.getUsername(),
                user.getPassword(),
                user.isActive() && user.isEmailVerified(),
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole())),
                user.getStoreId(),
                storeStatusOf(user.getStoreId()),
                user.getId()
        );
    }

    /** Estado del local vía su fachada; JwtAuthenticationFilter lo usa para bloquear a los locales no activos. */
    private String storeStatusOf(Long storeId) {
        if (storeId == null || storeFacadeProvider == null) {
            return null;
        }
        StoreFacade storeFacade = storeFacadeProvider.getIfAvailable();
        return storeFacade == null ? null : storeFacade.getStoreStatus(storeId);
    }

    @Override
    public Optional<UserDto> findByUsername(String username) {
        return userRepository.findByUsername(username).map(userMapper::toDto);
    }

    @Override
    public Optional<UserDto> findByEmail(String email) {
        return userRepository.findByEmail(email).map(userMapper::toDto);
    }

    @Override
    @Transactional
    public UserDto createUser(CreateUserCommand command) {
        return create(command, true);
    }

    @Override
    @Transactional
    public UserDto createUnverifiedUser(CreateUserCommand command) {
        return create(command, false);
    }

    private UserDto create(CreateUserCommand command, boolean emailVerified) {
        validateRole(command.role());
        validatePasswordStrength(command.password());

        // Si quien crea es un ADMINISTRATOR autenticado de un local (hay un local en el
        // contexto de la solicitud), el nuevo usuario SIEMPRE pertenece a ESE local, sin
        // importar que storeId venga en el comando (evita que cree personal en otro local), y
        // jamas puede asignarse a si mismo el rol SUPER_ADMIN a traves de este endpoint. Cuando
        // no hay local en contexto (SUPER_ADMIN vía backoffice, o el seeder en el arranque) se
        // respeta el storeId/rol tal como venían, igual que antes.
        Long callerStoreId = TenantContext.getStoreId();
        Long effectiveStoreId = command.storeId();
        String effectiveRole = command.role().toUpperCase();
        if (callerStoreId != null) {
            if ("SUPER_ADMIN".equals(effectiveRole)) {
                throw new IllegalArgumentException("No tiene permisos para crear un usuario SUPER_ADMIN.");
            }
            effectiveStoreId = callerStoreId;
        }

        if ("SUPER_ADMIN".equals(effectiveRole) && effectiveStoreId != null) {
            throw new IllegalArgumentException("El rol SUPER_ADMIN no puede estar asociado a un local.");
        }
        if (!"SUPER_ADMIN".equals(effectiveRole) && effectiveStoreId == null) {
            throw new IllegalArgumentException("El campo storeId es obligatorio para roles del POS (ADMINISTRATOR, SUPERVISOR, SELLER).");
        }

        String email = normalizeEmail(command.email());
        requireEmailForPlatformOperator(effectiveRole, email);

        if (userRepository.existsByUsername(command.username())) {
            throw new IllegalArgumentException("El nombre de usuario ya está registrado");
        }
        if (!"SUPER_ADMIN".equals(effectiveRole)) {
            enforceUserQuota(effectiveStoreId);
        }
        if (email != null && userRepository.existsByEmail(email)) {
            throw new IllegalArgumentException("El correo electrónico ya está registrado");
        }

        User user = new User();
        user.setFullName(command.fullName());
        user.setUsername(command.username());
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(command.password()));
        user.setRole(effectiveRole);
        user.setActive(true);
        user.setEmailVerified(emailVerified);
        user.setStoreId(effectiveStoreId);
        applyDocument(user, command.documentType(), command.documentNumber());

        User saved = userRepository.save(user);
        return userMapper.toDto(saved);
    }

    @Override
    @Transactional
    public UserDto updateUser(Long id, UpdateUserCommand command) {
        User user = userRepository.findById(id)
                .filter(this::belongsToCallerStoreOrGlobalCaller)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado con ID: " + id));

        validateRole(command.role());

        // Mismo invariante que createUser: SUPER_ADMIN nunca se asigna por este endpoint
        // (evita que un ADMINISTRATOR se promueva a si mismo o a un tercero y llegue a
        // /backoffice/**) y los roles del POS siempre llevan local.
        String newRole = command.role().toUpperCase();
        if ("SUPER_ADMIN".equals(newRole) && !"SUPER_ADMIN".equals(user.getRole())) {
            throw new IllegalArgumentException("No tiene permisos para asignar el rol SUPER_ADMIN.");
        }
        if (!"SUPER_ADMIN".equals(newRole) && user.getStoreId() == null) {
            throw new IllegalArgumentException("Un usuario sin local solo puede tener el rol SUPER_ADMIN.");
        }

        String email = normalizeEmail(command.email());
        requireEmailForPlatformOperator(newRole, email);
        if (email != null && !email.equalsIgnoreCase(user.getEmail()) && userRepository.existsByEmail(email)) {
            throw new IllegalArgumentException("El correo electrónico ya está registrado");
        }

        if (user.getRole().equals("ADMINISTRATOR") && !command.role().equalsIgnoreCase("ADMINISTRATOR")) {
            long adminCount = countActiveAdmins(user.getStoreId());
            if (adminCount <= 1) {
                throw new IllegalArgumentException("No se puede cambiar el rol del ultimo administrador activo");
            }
        }

        user.setFullName(command.fullName());
        user.setEmail(email);
        user.setRole(command.role().toUpperCase());
        if (command.documentType() != null || command.documentNumber() != null) {
            applyDocument(user, command.documentType(), command.documentNumber());
        }

        User saved = userRepository.save(user);
        return userMapper.toDto(saved);
    }

    @Override
    @Transactional
    public void deleteUser(Long id) {
        User user = userRepository.findById(id)
                .filter(this::belongsToCallerStoreOrGlobalCaller)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado con ID: " + id));

        String currentUsername = getCurrentUsername();
        if (user.getUsername().equalsIgnoreCase(currentUsername)) {
            throw new IllegalArgumentException("No puedes eliminar a tu propio usuario");
        }

        if (user.getRole().equals("ADMINISTRATOR")) {
            long adminCount = countActiveAdmins(user.getStoreId());
            if (adminCount <= 1) {
                throw new IllegalArgumentException("No se puede eliminar al ultimo administrador activo");
            }
        }

        // The row stays (sales and audit point to it) but its identity is released: both columns are unique across
        // the whole platform, so without this the username and email could never be used again.
        String suffix = DELETED_SUFFIX + user.getId();
        String base = user.getUsername();
        user.setUsername(base.substring(0, Math.min(base.length(), MAX_USERNAME_LENGTH - suffix.length())) + suffix);
        user.setEmail(null);
        user.setActive(false);
        userRepository.save(user);
    }

    @Override
    @Transactional
    public void changeStatus(Long id, boolean active) {
        User user = userRepository.findById(id)
                .filter(this::belongsToCallerStoreOrGlobalCaller)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado con ID: " + id));

        String currentUsername = getCurrentUsername();
        if (user.getUsername().equalsIgnoreCase(currentUsername) && !active) {
            throw new IllegalArgumentException("No puedes desactivar a tu propio usuario");
        }

        // Solo al desactivar a un administrador que hoy esta activo; reactivar nunca deja un local sin administrador.
        if (!active && user.isActive() && user.getRole().equals("ADMINISTRATOR")) {
            long adminCount = countActiveAdmins(user.getStoreId());
            if (adminCount <= 1) {
                throw new IllegalArgumentException("No se puede desactivar al ultimo administrador activo");
            }
        }

        if (active && !user.isActive() && user.getStoreId() != null) {
            enforceUserQuota(user.getStoreId()); // reactivar ocupa un cupo igual que crear
        }
        user.setActive(active);
        userRepository.save(user);
    }

    @Override
    @Transactional
    public void changePassword(Long id, ChangePasswordCommand command) {
        User user = userRepository.findById(id)
                .filter(this::belongsToCallerStoreOrGlobalCaller)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado con ID: " + id));

        String currentUsername = getCurrentUsername();

        if (user.getUsername().equalsIgnoreCase(currentUsername)) {
            if (command.currentPassword() == null || command.currentPassword().isBlank()) {
                throw new IllegalArgumentException("La contrasena actual es requerida para cambiar tu contrasena");
            }
            if (!passwordEncoder.matches(command.currentPassword(), user.getPassword())) {
                throw new IllegalArgumentException("La contrasena actual es incorrecta");
            }
        } else {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null) {
                throw new org.springframework.security.access.AccessDeniedException("No autenticado");
            }
            boolean isAdmin = auth.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_ADMINISTRATOR") || a.getAuthority().equals("ROLE_SUPER_ADMIN"));
            // Un SUPERVISOR solo restablece cuentas SELLER: si pudiera resetear la de un
            // ADMINISTRATOR tomaria su cuenta (escalada de privilegios).
            boolean isSupervisorResettingSeller = "SELLER".equals(user.getRole())
                    && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_SUPERVISOR"));
            if (!isAdmin && !isSupervisorResettingSeller) {
                throw new org.springframework.security.access.AccessDeniedException("No tiene permisos para restablecer la contrasena de otro usuario");
            }
        }

        validatePasswordStrength(command.newPassword());
        user.setPassword(passwordEncoder.encode(command.newPassword()));
        userRepository.save(user);
        if (!user.getUsername().equalsIgnoreCase(currentUsername)) {
            eventPublisher.publishEvent(new PasswordResetByAdminEvent(user.getId(), user.getUsername()));
        }
    }

    @Override
    public UserDto getById(Long id) {
        return userRepository.findById(id)
                .filter(this::belongsToCallerStoreOrGlobalCaller)
                .map(userMapper::toDto)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado con ID: " + id));
    }

    @Override
    public Optional<String> findUsernameById(Long id) {
        return id == null ? Optional.empty() : userRepository.findById(id).map(User::getUsername);
    }

    @Override
    public Page<UserDto> listUsers(Pageable pageable) {
        Long callerStoreId = TenantContext.getStoreId();
        if (callerStoreId != null) {
            return userRepository.findAllByStoreIdAndActiveTrue(callerStoreId, pageable).map(userMapper::toDto);
        }
        return userRepository.findAllByActiveTrue(pageable)
                .map(userMapper::toDto);
    }

    @Override
    public Page<UserDto> listUsersByRole(String role, Pageable pageable) {
        Long callerStoreId = TenantContext.getStoreId();
        if (callerStoreId != null) {
            return userRepository.findAllByStoreIdAndRole(callerStoreId, role.toUpperCase(), pageable).map(userMapper::toDto);
        }
        return userRepository.findAllByRole(role.toUpperCase(), pageable)
                .map(userMapper::toDto);
    }

    @Override
    @Transactional
    public UserDto registerPendingAdmin(RegisterOwnerCommand command) {
        validatePasswordStrength(command.password());
        if (normalizeEmail(command.email()) == null) {
            throw new IllegalArgumentException("El correo electrónico es obligatorio.");
        }

        if (userRepository.existsByUsername(command.username())) {
            throw new IllegalArgumentException("El nombre de usuario ya está registrado");
        }
        if (userRepository.existsByEmail(command.email())) {
            throw new IllegalArgumentException("El correo electrónico ya está registrado");
        }

        User user = new User();
        user.setFullName(command.fullName());
        user.setUsername(command.username());
        user.setEmail(command.email());
        user.setPassword(passwordEncoder.encode(command.password()));
        user.setRole("ADMINISTRATOR");
        user.setActive(true);
        user.setEmailVerified(false);
        user.setStoreId(null);

        User saved = userRepository.save(user);
        return userMapper.toDto(saved);
    }

    @Override
    @Transactional
    public void deleteUnverifiedOwner(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado con ID: " + userId));
        if (!"ADMINISTRATOR".equals(user.getRole()) || user.isEmailVerified() || user.getStoreId() != null) {
            throw new IllegalArgumentException(
                    "Solo se puede eliminar a un usuario que no verifico su correo y no tiene un local.");
        }
        userRepository.delete(user);
        recordDeletion(user, UserDeletionAudit.KIND_UNVERIFIED);
    }

    @Override
    @Transactional
    public void deleteUserPermanently(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado con ID: " + userId));
        if ("SUPER_ADMIN".equals(user.getRole())) {
            throw new IllegalArgumentException("No se puede eliminar a un super administrador.");
        }
        if (user.getUsername().equalsIgnoreCase(getCurrentUsername())) {
            throw new IllegalArgumentException("No puedes eliminar a tu propio usuario");
        }
        if (user.isActive() && "ADMINISTRATOR".equals(user.getRole()) && user.getStoreId() != null
                && countActiveAdmins(user.getStoreId()) <= 1) {
            throw new IllegalArgumentException(
                    "Es el unico administrador activo del local. Asigna otro administrador antes de eliminarlo.");
        }
        try {
            userRepository.delete(user);
            userRepository.flush(); // fuerza las llaves foraneas aqui para traducirlas a un mensaje claro
            recordDeletion(user, UserDeletionAudit.KIND_PERMANENT);
            releaseAvatar(user.getAvatarUrl());
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new IllegalStateException(
                    "El usuario tiene ventas, compras, movimientos o devoluciones registrados y no se puede eliminar. "
                            + "Inactívalo para impedir su acceso.");
        }
    }

    @Override
    public Page<UserDeletionAuditDto> listDeletionAudit(Pageable pageable) {
        Pageable newestFirst = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        return deletionAuditRepository.findAll(newestFirst)
                .map(a -> new UserDeletionAuditDto(a.getId(), a.getUserId(), a.getUsername(), a.getFullName(),
                        a.getEmail(), a.getRole(), a.getStoreId(), a.getKind(), a.getPerformedBy(), a.getCreatedAt()));
    }

    /** Misma transaccion que el borrado: si uno falla, el otro se revierte. */
    private void recordDeletion(User user, String kind) {
        UserDeletionAudit entry = new UserDeletionAudit();
        entry.setUserId(user.getId());
        entry.setUsername(user.getUsername());
        entry.setFullName(user.getFullName());
        entry.setEmail(user.getEmail());
        entry.setRole(user.getRole());
        entry.setStoreId(user.getStoreId());
        entry.setKind(kind);
        String actor = getCurrentUsername();
        entry.setPerformedBy(actor != null ? actor : "system");
        deletionAuditRepository.save(entry);
    }

    @Override
    @Transactional
    public void resetPassword(Long userId, String newPassword) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado con ID: " + userId));
        validatePasswordStrength(newPassword);
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
    }

    @Override
    @Transactional
    public UserDto markEmailVerified(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado con ID: " + userId));
        user.setEmailVerified(true);
        return userMapper.toDto(userRepository.save(user));
    }

    @Override
    @Transactional
    public UserDto assignStore(Long userId, Long storeId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado con ID: " + userId));
        if (user.getStoreId() != null) {
            throw new IllegalArgumentException("El usuario ya tiene un local asignado.");
        }
        user.setStoreId(storeId);
        return userMapper.toDto(userRepository.save(user));
    }

    @Override
    public Page<UserDto> listPendingVerificationUsers(Pageable pageable) {
        return userRepository.findAllByRoleAndEmailVerifiedFalse("ADMINISTRATOR", pageable)
                .map(userMapper::toDto);
    }

    @Override
    public Page<UserDto> listVerifiedOwners(Pageable pageable) {
        return userRepository.findAllByRoleAndEmailVerifiedTrue("ADMINISTRATOR", pageable)
                .map(userMapper::toDto);
    }

    @Override
    public List<UserDto> listActiveByStoreAndRoles(Long storeId, List<String> roles) {
        return userRepository.findAllByStoreIdAndRoleInAndActiveTrue(storeId, roles).stream()
                .map(userMapper::toDto)
                .toList();
    }

    /**
     * Cuando quien llama es un ADMINISTRATOR autenticado (hay un local en el contexto de la
     * solicitud), el usuario objetivo debe pertenecer a ESE local; de lo contrario se trata
     * como inexistente en vez de exponer su existencia en otro local. Cuando no hay local en
     * contexto (SUPER_ADMIN vía backoffice, o una llamada interna del arranque/otros módulos
     * sin request HTTP) se preserva el comportamiento sin restricción anterior.
     */
    /** Rechaza ocupar un cupo más si el local ya alcanzó el tope de usuarios activos de su plan. */
    private void enforceUserQuota(Long storeId) {
        userQuotaPolicy.quotaFor(storeId).ifPresent(quota -> {
            long active = userRepository.countByStoreIdAndActiveTrue(storeId);
            if (active >= quota.maxActiveUsers()) {
                throw new IllegalArgumentException("El plan " + quota.planName() + " de este local permite hasta "
                        + quota.maxActiveUsers() + " usuarios activos (administrador incluido) y ya los alcanzo. "
                        + "Desactiva un usuario o pide cambiar de plan.");
            }
        });
    }

    @Override
    public Optional<UserQuotaStatusDto> getQuotaStatus() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            return Optional.empty();
        }
        return userQuotaPolicy.quotaFor(storeId).map(quota -> {
            long active = userRepository.countByStoreIdAndActiveTrue(storeId);
            return new UserQuotaStatusDto(quota.planName(), active, quota.maxActiveUsers(), active < quota.maxActiveUsers());
        });
    }

    private boolean belongsToCallerStoreOrGlobalCaller(User user) {
        Long callerStoreId = TenantContext.getStoreId();
        return callerStoreId == null || callerStoreId.equals(user.getStoreId());
    }

    /** "Ultimo administrador activo" se cuenta por local cuando el usuario pertenece a uno. */
    private long countActiveAdmins(Long storeId) {
        return storeId != null
                ? userRepository.countByStoreIdAndRoleAndActiveTrue(storeId, "ADMINISTRATOR")
                : userRepository.countByRoleAndActiveTrue("ADMINISTRATOR");
    }

    private void validateRole(String role) {
        if (role == null || !ALLOWED_ROLES.contains(role.toUpperCase())) {
            throw new IllegalArgumentException("Rol invalido. Roles permitidos: SUPER_ADMIN, ADMINISTRATOR, SUPERVISOR, SELLER");
        }
    }

    /** Tipo y numero van juntos; ambos vacios dejan al usuario sin documento. */
    private void applyDocument(User user, String documentType, String documentNumber) {
        String type = documentType == null ? "" : documentType.trim().toUpperCase();
        String number = documentNumber == null ? "" : documentNumber.trim();
        if (type.isEmpty() && number.isEmpty()) {
            user.setDocumentType(null);
            user.setDocumentNumber(null);
            return;
        }
        if (!DOCUMENT_TYPES.contains(type)) {
            throw new IllegalArgumentException("Tipo de documento inválido. Use uno de: CC, CE, TI, PA, PPT, NIT.");
        }
        if (!DOCUMENT_NUMBER.matcher(number).matches()) {
            throw new IllegalArgumentException("El número de documento debe tener entre 3 y 20 letras, números o guiones.");
        }
        user.setDocumentType(type);
        user.setDocumentNumber(number);
    }

    /** A blank email means "no email": it is stored as NULL so it never collides with the unique constraint. */
    private static String normalizeEmail(String email) {
        return email == null || email.isBlank() ? null : email.trim();
    }

    /** Operators are invited and recover their access by email. */
    private static void requireEmailForPlatformOperator(String role, String email) {
        if ("SUPER_ADMIN".equals(role) && email == null) {
            throw new IllegalArgumentException("El correo electrónico es obligatorio para un operador de la plataforma.");
        }
    }

    private void validatePasswordStrength(String password) {
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("La contrasena debe tener al menos 8 caracteres");
        }
        boolean hasLetter = false;
        boolean hasDigit = false;
        for (char c : password.toCharArray()) {
            if (Character.isLetter(c)) {
                hasLetter = true;
            } else if (Character.isDigit(c)) {
                hasDigit = true;
            }
        }
        if (!hasLetter || !hasDigit) {
            throw new IllegalArgumentException("La contrasena debe contener al menos una letra y un numero");
        }
    }

    @Override
    @Transactional
    public UserDto updateMyAvatar(MultipartFile file) {
        User user = currentUser();
        validateAvatar(file);
        if (storageFacade == null) {
            throw new IllegalStateException("El almacenamiento de archivos no está configurado.");
        }
        String folder = user.getStoreId() != null
                ? AVATAR_ROOT + "tienda-" + user.getStoreId()
                : AVATAR_ROOT + "plataforma";
        String previous = user.getAvatarUrl();
        user.setAvatarUrl(storageFacade.uploadFile(file, folder).url());
        User saved = userRepository.save(user);
        releaseAvatar(previous);
        return userMapper.toDto(saved);
    }

    @Override
    @Transactional
    public UserDto removeMyAvatar() {
        User user = currentUser();
        String previous = user.getAvatarUrl();
        user.setAvatarUrl(null);
        User saved = userRepository.save(user);
        releaseAvatar(previous);
        return userMapper.toDto(saved);
    }

    private User currentUser() {
        String username = getCurrentUsername();
        if (username == null) {
            throw new org.springframework.security.access.AccessDeniedException("No autenticado");
        }
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado: " + username));
    }

    private void validateAvatar(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Debe proporcionar una imagen no vacía.");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        String type = file.getContentType() == null ? "" : file.getContentType().toLowerCase().trim();
        boolean extOk = name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg");
        boolean typeOk = type.isEmpty() || type.equals("image/png") || type.equals("image/jpeg")
                || type.equals("image/jpg") || type.equals("image/pjpeg");
        if (!extOk || !typeOk) {
            throw new IllegalArgumentException("Formato no permitido. Solo se aceptan imágenes PNG o JPG.");
        }
        if (file.getSize() > AVATAR_MAX_BYTES) {
            throw new IllegalArgumentException(String.format(
                    "La foto pesa %.0f KB y el máximo permitido es %d KB.", file.getSize() / 1024.0, AVATAR_MAX_BYTES / 1024));
        }
        java.awt.image.BufferedImage image;
        try (java.io.InputStream in = file.getInputStream()) {
            image = javax.imageio.ImageIO.read(in);
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException("No se pudo leer la imagen.", e);
        }
        if (image == null) {
            throw new IllegalArgumentException("El archivo no es una imagen válida o está corrupto.");
        }
        if (image.getWidth() > AVATAR_MAX_PX || image.getHeight() > AVATAR_MAX_PX) {
            throw new IllegalArgumentException(String.format(
                    "Las dimensiones (%dx%d px) superan el máximo de %dx%d px.",
                    image.getWidth(), image.getHeight(), AVATAR_MAX_PX, AVATAR_MAX_PX));
        }
    }

    /** Borra la foto anterior del almacenamiento tras confirmar la transacción; un fallo solo se registra. */
    private void releaseAvatar(String previousUrl) {
        if (previousUrl == null || previousUrl.isBlank() || storageFacade == null) {
            return;
        }
        Runnable delete = () -> {
            try {
                storageFacade.deleteFileByUrl(previousUrl, AVATAR_ROOT);
            } catch (RuntimeException e) {
                log.warn("No se pudo borrar la foto de perfil anterior {}", previousUrl, e);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    delete.run();
                }
            });
        } else {
            delete.run();
        }
    }

    private String getCurrentUsername() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return null;
        }
        return auth.getName();
    }
}