package com.sciencebot.pos.config.security;

import com.sciencebot.pos.businesses.BusinessFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.subscriptions.SubscriptionFacade;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;

    @Value("${security.jwt.cookie-name:jwt_token}")
    private String cookieName = "jwt_token";

    /** Lazy, to avoid a cycle with the users module that already provides {@code userDetailsService}. */
    private final ObjectProvider<BusinessFacade> businessFacadeProvider;

    /** Lazy too: subscriptions depends on stores, and the filter is built very early. */
    private final ObjectProvider<SubscriptionFacade> subscriptionFacadeProvider;

    private static final String SUBSCRIPTION_READ_ONLY_BODY = "{\"error\":\"SubscriptionReadOnly\",\"message\":"
            + "\"Tu suscripción venció. Puedes consultar tu información; para registrar operaciones renueva tu plan en Mi plan.\"}";
    private static final String SUBSCRIPTION_CHECK_UNAVAILABLE_BODY = "{\"error\":\"SubscriptionCheckUnavailable\","
            + "\"message\":\"No pudimos verificar tu suscripción. Intenta de nuevo.\"}";

    /** Writes allowed while the subscription is read-only (under /api/v1), matched by whole segments. */
    private static final java.util.List<String> READ_ONLY_ALLOWED_PREFIXES = java.util.List.of(
            "/auth", "/subscriptions/me", "/notifications", "/support", "/users/me", "/stores/me");

    public JwtAuthenticationFilter(JwtService jwtService, UserDetailsService userDetailsService,
                                   ObjectProvider<BusinessFacade> businessFacadeProvider,
                                   ObjectProvider<SubscriptionFacade> subscriptionFacadeProvider) {
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
        this.businessFacadeProvider = businessFacadeProvider;
        this.subscriptionFacadeProvider = subscriptionFacadeProvider;
    }

    public void setCookieName(String cookieName) {
        this.cookieName = cookieName;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        final String jwt = extractToken(request);

        if (jwt == null) {
            filterChain.doFilter(request, response);
            return;
        }

        final String username;
        try {
            username = jwtService.extractUsername(jwt);
        } catch (Exception e) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                try {
                    UserDetails userDetails = this.userDetailsService.loadUserByUsername(username);
                    if (userDetails.isEnabled() && jwtService.isTokenValid(jwt, userDetails)) {
                        UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                                userDetails,
                                null,
                                userDetails.getAuthorities()
                        );
                        authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                        SecurityContextHolder.getContext().setAuthentication(authToken);

                        Long storeId = jwtService.extractStoreId(jwt);
                        TenantContext.setStoreId(storeId);

                        if (storeId == null && "ADMINISTRATOR".equals(jwtService.extractRole(jwt))
                                && !isOnboardingPath(request)) {
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType("application/json");
                            response.getWriter().write(
                                    "{\"error\":\"StoreOnboardingRequired\",\"message\":\"Completa el registro de tu local antes de continuar.\"}");
                            return;
                        }

                        // Sucursal activa distinta del local del usuario (cambio de sucursal del dueño de un negocio):
                        // el JWT firmado no basta, porque lo pudieron sacar del negocio después de emitirlo. Se
                        // comprueba en cada petición y el estado que cuenta es el de esa sucursal, no el del local de origen.
                        String effectiveStatus = userDetails instanceof PosUserDetails p ? p.getStoreStatus() : null;
                        if (storeId != null && userDetails instanceof PosUserDetails posUser
                                && posUser.getStoreId() != null && !storeId.equals(posUser.getStoreId())
                                && !"SUPER_ADMIN".equals(jwtService.extractRole(jwt))
                                && !isAuthPath(request)) {
                            java.util.Optional<String> branchStatus = branchStatus(username, storeId);
                            if (branchStatus.isEmpty()) {
                                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                                response.setContentType("application/json");
                                response.setCharacterEncoding("UTF-8");
                                response.getWriter().write("{\"error\":\"StoreAccessDenied\","
                                        + "\"message\":\"Ya no tienes acceso a esa sucursal. Vuelve a elegir una.\"}");
                                return;
                            }
                            effectiveStatus = branchStatus.get();
                        }

                        // Un local que no está ACTIVE (en revisión, rechazado, suspendido, inactivo) no opera:
                        // su personal solo puede consultar o corregir el local y usar autenticación y soporte.
                        if (storeId != null && userDetails instanceof PosUserDetails
                                && !"SUPER_ADMIN".equals(jwtService.extractRole(jwt))
                                && !"ACTIVE".equals(effectiveStatus)
                                && !isStoreSetupPath(request)) {
                            String status = effectiveStatus;
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType("application/json");
                            response.setCharacterEncoding("UTF-8");
                            response.getWriter().write("{\"error\":\"StoreNotActive\",\"status\":"
                                    + (status == null ? "null" : "\"" + status + "\"")
                                    + ",\"message\":\"Tu local no está activo. Revisa su estado para continuar.\"}");
                            return;
                        }

                        // Suscripción vencida (solo lectura): el personal del local solo puede consultar. Se evalúa
                        // para el local efectivo (storeId del JWT: la sucursal activa del dueño) y solo en escrituras.
                        if (storeId != null && !"SUPER_ADMIN".equals(jwtService.extractRole(jwt))
                                && rejectWhileReadOnly(request, userDetails, response, storeId)) {
                            return;
                        }
                    }
                } catch (Exception e) {
                    // Ignored
                }
            }

            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    private java.util.Optional<String> branchStatus(String username, Long storeId) {
        BusinessFacade businessFacade = businessFacadeProvider == null ? null : businessFacadeProvider.getIfAvailable();
        if (businessFacade == null) {
            return java.util.Optional.empty();
        }
        try {
            return businessFacade.accessibleBranchStatus(username, storeId);
        } catch (RuntimeException e) {
            // El catch general de doFilterInternal ignora errores y deja pasar la petición ya autenticada: aquí un
            // fallo al verificar el acceso debe negarlo, no permitirlo.
            logger.warn("No se pudo verificar el acceso a la sucursal " + storeId + "; se niega.", e);
            return java.util.Optional.empty();
        }
    }

    /**
     * The whole read-only decision (path evaluation, subscription check and response) fails closed: any error,
     * including one from reading the path or writing the 403, answers 503 instead of reaching the general catch of
     * {@code doFilterInternal}, which would let the request through. Returns true when the request must not continue.
     */
    private boolean rejectWhileReadOnly(HttpServletRequest request, UserDetails userDetails,
                                        HttpServletResponse response, Long storeId) {
        try {
            if (isAllowedWhileReadOnly(request, authenticatedUserId(userDetails))) {
                return false;
            }
            return rejectIfReadOnly(response, storeId);
        } catch (Exception e) {
            logger.warn("No se pudo evaluar la suscripción del local " + storeId + "; se niega.", e);
            try {
                writeJson(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, SUBSCRIPTION_CHECK_UNAVAILABLE_BODY);
            } catch (Exception ignored) {
                // The response is unusable; the request still must not continue.
            }
            return true;
        }
    }

    /**
     * Path within the application as the container decodes and dispatches it (percent-decoded, without the context
     * path and without path parameters): {@code /%61pi/v1/sales} is {@code /api/v1/sales}. Decisions must use this,
     * never the raw request URI.
     */
    private String dispatchedPath(HttpServletRequest request) {
        return UrlPathHelper.defaultInstance.getPathWithinApplication(request);
    }

    /**
     * Writes the 403 (read-only) or the 503 (check failed) and returns true when the request must not continue.
     * It has its own try/catch because the general catch of {@code doFilterInternal} swallows errors and would
     * let the write through: here a failed check denies.
     */
    private boolean rejectIfReadOnly(HttpServletResponse response, Long storeId) throws IOException {
        boolean readOnly;
        try {
            SubscriptionFacade facade = subscriptionFacadeProvider == null ? null : subscriptionFacadeProvider.getIfAvailable();
            if (facade == null) {
                throw new IllegalStateException("SubscriptionFacade is not available");
            }
            readOnly = facade.isReadOnly(storeId);
        } catch (RuntimeException e) {
            logger.warn("No se pudo verificar la suscripción del local " + storeId + "; se niega.", e);
            writeJson(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, SUBSCRIPTION_CHECK_UNAVAILABLE_BODY);
            return true;
        }
        if (readOnly) {
            writeJson(response, HttpServletResponse.SC_FORBIDDEN, SUBSCRIPTION_READ_ONLY_BODY);
            return true;
        }
        return false;
    }

    private void writeJson(HttpServletResponse response, int status, String body) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(body);
    }

    /** Id of the authenticated user, or null when {@link PosUserDetails} does not carry it (which blocks). */
    private Long authenticatedUserId(UserDetails userDetails) {
        return userDetails instanceof PosUserDetails p ? p.getUserId() : null;
    }

    /**
     * Whether a request of the staff of a store with an expired subscription may continue. Reads (GET, HEAD,
     * OPTIONS) and anything outside {@code /api/} always may; a write only on the allow-list: auth, own plan,
     * notifications, support, own profile, own store and the user's own password. Paths are matched by whole
     * segments, so {@code /api/v1/stores/me-evil} is not {@code /api/v1/stores/me/**}.
     *
     * @param ownUserId id of the authenticated user; null when unknown, which blocks the password change
     */
    boolean isAllowedWhileReadOnly(HttpServletRequest request, Long ownUserId) {
        String method = request.getMethod();
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method) || "OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        String path = dispatchedPath(request);
        if (path == null || !path.startsWith("/api/")) {
            return true;
        }
        String raw = request.getRequestURI();
        if (raw == null || raw.contains("..") || raw.contains(";") || raw.contains("//")
                || raw.toLowerCase(java.util.Locale.ROOT).contains("%2e")) {
            return false;
        }
        String v1 = "/api/v1";
        for (String allowed : READ_ONLY_ALLOWED_PREFIXES) {
            if (isWithin(path, v1 + allowed)) {
                return true;
            }
        }
        if ("PATCH".equalsIgnoreCase(method) && ownUserId != null && path.startsWith(v1 + "/users/")
                && path.endsWith("/password")) {
            String id = path.substring((v1 + "/users/").length(), path.length() - "/password".length());
            try {
                return !id.isEmpty() && id.chars().allMatch(Character::isDigit) && Long.parseLong(id) == ownUserId;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return false;
    }

    /** True when {@code path} is {@code base} or lies under it, by whole segments. */
    private static boolean isWithin(String path, String base) {
        return path.equals(base) || path.startsWith(base + "/");
    }

    private boolean isAuthPath(HttpServletRequest request) {
        return request.getRequestURI().startsWith(request.getContextPath() + "/api/v1/auth/");
    }

    /**
     * Rutas permitidas a un ADMINISTRATOR que aun no ha creado su local (storeId nulo en el JWT):
     * autenticacion y el propio endpoint de registro/consulta del local.
     */
    private boolean isOnboardingPath(HttpServletRequest request) {
        String path = request.getRequestURI();
        String method = request.getMethod();
        if (path.startsWith(request.getContextPath() + "/api/v1/auth/")) {
            return true;
        }
        String storesPath = request.getContextPath() + "/api/v1/stores";
        if (path.equals(storesPath) && "POST".equalsIgnoreCase(method)) {
            return true;
        }
        return path.equals(storesPath + "/me") && "GET".equalsIgnoreCase(method);
    }

    /**
     * Rutas permitidas al personal de un local que no está ACTIVE: las de onboarding, consultar y corregir el
     * local, sus documentos KYC, reenviarlo a revisión, su estado, autenticación, documentos legales y soporte.
     * Lo que no es de la API (Swagger, estáticos) no se bloquea aquí.
     */
    private boolean isStoreSetupPath(HttpServletRequest request) {
        String api = request.getContextPath() + "/api/";
        String path = request.getRequestURI();
        String method = request.getMethod();
        if (!path.startsWith(api) || isOnboardingPath(request)) {
            return true;
        }
        String v1 = api + "v1";
        if (path.startsWith(v1 + "/legal/") || path.startsWith(v1 + "/support/")) {
            return true;
        }
        // Para poder volver a otra sucursal estando en una que no opera, el dueño debe poder listarlas.
        if (path.equals(v1 + "/business/me")) {
            return "GET".equalsIgnoreCase(method);
        }
        String me = v1 + "/stores/me";
        if (path.equals(me)) {
            return "GET".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method);
        }
        if (path.equals(me + "/status")) {
            return "GET".equalsIgnoreCase(method);
        }
        if (path.equals(me + "/documents")) {
            return "GET".equalsIgnoreCase(method) || "POST".equalsIgnoreCase(method);
        }
        return path.equals(me + "/resubmit") && "POST".equalsIgnoreCase(method);
    }

    private String extractToken(HttpServletRequest request) {
        final String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7);
        }

        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (cookieName.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                    return cookie.getValue();
                }
            }
        }

        return null;
    }
}