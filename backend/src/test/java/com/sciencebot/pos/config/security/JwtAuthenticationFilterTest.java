package com.sciencebot.pos.config.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtAuthenticationFilterTest {

    @Mock
    private JwtService jwtService;

    @Mock
    private UserDetailsService userDetailsService;

    @Mock
    private FilterChain filterChain;

    @Mock
    private org.springframework.beans.factory.ObjectProvider<com.sciencebot.pos.businesses.BusinessFacade> businessFacadeProvider;

    @Mock
    private com.sciencebot.pos.businesses.BusinessFacade businessFacade;

    @Mock
    private org.springframework.beans.factory.ObjectProvider<com.sciencebot.pos.subscriptions.SubscriptionFacade> subscriptionFacadeProvider;

    @Mock
    private com.sciencebot.pos.subscriptions.SubscriptionFacade subscriptionFacade;

    // Built by hand: two ObjectProvider mocks have the same erased type and @InjectMocks cannot tell them apart.
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        SecurityContextHolder.clearContext();
        jwtAuthenticationFilter = new JwtAuthenticationFilter(
                jwtService, userDetailsService, businessFacadeProvider, subscriptionFacadeProvider);
        jwtAuthenticationFilter.setCookieName("jwt_token");
        when(businessFacadeProvider.getIfAvailable()).thenReturn(businessFacade);
        when(subscriptionFacadeProvider.getIfAvailable()).thenReturn(subscriptionFacade);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void doFilterInternal_AuthenticatesViaAuthorizationHeader() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer valid-header-token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        UserDetails userDetails = User.builder()
                .username("admin")
                .password("encodedPassword")
                .authorities(List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRATOR")))
                .build();

        when(jwtService.extractUsername("valid-header-token")).thenReturn("admin");
        when(userDetailsService.loadUserByUsername("admin")).thenReturn(userDetails);
        when(jwtService.isTokenValid("valid-header-token", userDetails)).thenReturn(true);

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals("admin", SecurityContextHolder.getContext().getAuthentication().getName());
    }

    @Test
    void doFilterInternal_AuthenticatesViaHttpOnlyCookieWhenHeaderIsMissing() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie("jwt_token", "valid-cookie-token"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        UserDetails userDetails = User.builder()
                .username("seller01")
                .password("encodedPassword")
                .authorities(List.of(new SimpleGrantedAuthority("ROLE_SELLER")))
                .build();

        when(jwtService.extractUsername("valid-cookie-token")).thenReturn("seller01");
        when(userDetailsService.loadUserByUsername("seller01")).thenReturn(userDetails);
        when(jwtService.isTokenValid("valid-cookie-token", userDetails)).thenReturn(true);

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals("seller01", SecurityContextHolder.getContext().getAuthentication().getName());
    }

    /** Autentica `username` (de un local con `storeStatus`) con el token "tok" en la cabecera. */
    private MockHttpServletRequest requestOf(String username, String role, String storeStatus, String method, String path) {
        return requestOf(username, role, storeStatus, method, path, null);
    }

    private MockHttpServletRequest requestOf(String username, String role, String storeStatus, String method, String path,
                                             Long userId) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.addHeader("Authorization", "Bearer tok");
        PosUserDetails userDetails = new PosUserDetails(username, "encoded", true,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)), 9L, storeStatus, userId);
        when(jwtService.extractUsername("tok")).thenReturn(username);
        when(userDetailsService.loadUserByUsername(username)).thenReturn(userDetails);
        when(jwtService.isTokenValid("tok", userDetails)).thenReturn(true);
        when(jwtService.extractStoreId("tok")).thenReturn(9L);
        when(jwtService.extractRole("tok")).thenReturn(role);
        return request;
    }

    /** Sesión de un dueño (local de origen 9, ACTIVE) que está trabajando en la sucursal 10. */
    private MockHttpServletRequest branchSessionOf(String method, String path) {
        MockHttpServletRequest request = requestOf("owner", "ADMINISTRATOR", "ACTIVE", method, path);
        when(jwtService.extractStoreId("tok")).thenReturn(10L);
        return request;
    }

    @Test
    void doFilterInternal_Branch_OfTheOwnersBusiness_Passes() throws ServletException, IOException {
        MockHttpServletRequest request = branchSessionOf("GET", "/api/v1/sales");
        when(businessFacade.accessibleBranchStatus("owner", 10L)).thenReturn(java.util.Optional.of("ACTIVE"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(200, response.getStatus());
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void doFilterInternal_Branch_NotOfTheUsersBusiness_Gets403StoreAccessDenied() throws ServletException, IOException {
        MockHttpServletRequest request = branchSessionOf("GET", "/api/v1/sales");
        when(businessFacade.accessibleBranchStatus("owner", 10L)).thenReturn(java.util.Optional.empty());
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"error\":\"StoreAccessDenied\""));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void doFilterInternal_Branch_NotActive_Gets403StoreNotActiveEvenIfTheHomeStoreIsActive() throws ServletException, IOException {
        MockHttpServletRequest request = branchSessionOf("GET", "/api/v1/sales");
        when(businessFacade.accessibleBranchStatus("owner", 10L)).thenReturn(java.util.Optional.of("PENDING_VERIFICATION"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"error\":\"StoreNotActive\""));
        assertTrue(response.getContentAsString().contains("\"status\":\"PENDING_VERIFICATION\""));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void doFilterInternal_Branch_ActiveWorksEvenIfTheHomeStoreIsSuspended() throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("owner", "ADMINISTRATOR", "SUSPENDED", "GET", "/api/v1/sales");
        when(jwtService.extractStoreId("tok")).thenReturn(10L);
        when(businessFacade.accessibleBranchStatus("owner", 10L)).thenReturn(java.util.Optional.of("ACTIVE"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(200, response.getStatus());
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void doFilterInternal_Branch_LetsTheOwnerListBranchesWhileTheBranchDoesNotOperate() throws ServletException, IOException {
        MockHttpServletRequest request = branchSessionOf("GET", "/api/v1/business/me");
        when(businessFacade.accessibleBranchStatus("owner", 10L)).thenReturn(java.util.Optional.of("SUSPENDED"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(200, response.getStatus());
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void doFilterInternal_Branch_AuthPathsStayReachable_WithoutAskingTheBusiness() throws ServletException, IOException {
        MockHttpServletRequest request = branchSessionOf("POST", "/api/v1/auth/switch-store");
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(200, response.getStatus());
        verify(businessFacade, never()).accessibleBranchStatus(any(), any());
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void doFilterInternal_Branch_WhenTheAccessCheckThrows_FailsClosed() throws ServletException, IOException {
        MockHttpServletRequest request = branchSessionOf("GET", "/api/v1/sales");
        when(businessFacade.accessibleBranchStatus("owner", 10L)).thenThrow(new IllegalStateException("db down"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"error\":\"StoreAccessDenied\""));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void doFilterInternal_Branch_WithoutTheBusinessModule_FailsClosed() throws ServletException, IOException {
        MockHttpServletRequest request = branchSessionOf("GET", "/api/v1/sales");
        when(businessFacadeProvider.getIfAvailable()).thenReturn(null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(403, response.getStatus());
        verify(filterChain, never()).doFilter(any(), any());
    }

    @ParameterizedTest
    @CsvSource({
            "SELLER, SUSPENDED, GET, /api/v1/products",
            "SUPERVISOR, INACTIVE, POST, /api/v1/purchases",
            "ADMINISTRATOR, PENDING_VERIFICATION, GET, /api/v1/sales",
            "ADMINISTRATOR, REJECTED, GET, /api/v1/stores/me/template",
            "ADMINISTRATOR, REJECTED, PUT, /api/v1/stores/me/resubmit",
            "ADMINISTRATOR, SUSPENDED, GET, /api/v1/stores/me/plans",
    })
    void doFilterInternal_StoreRoleOfANonActiveStore_Gets403StoreNotActive(String role, String status, String method, String path)
            throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("user", role, status, method, path);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentType().startsWith("application/json"));
        assertTrue(response.getContentAsString().contains("\"error\":\"StoreNotActive\""));
        assertTrue(response.getContentAsString().contains("\"status\":\"" + status + "\""));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @ParameterizedTest
    @CsvSource({
            "ADMINISTRATOR, REJECTED, GET, /api/v1/stores/me",
            "ADMINISTRATOR, REJECTED, PUT, /api/v1/stores/me",
            "ADMINISTRATOR, REJECTED, POST, /api/v1/stores/me/resubmit",
            "ADMINISTRATOR, PENDING_VERIFICATION, GET, /api/v1/stores/me/documents",
            "ADMINISTRATOR, PENDING_VERIFICATION, POST, /api/v1/stores/me/documents",
            "SELLER, SUSPENDED, GET, /api/v1/stores/me/status",
            "SELLER, SUSPENDED, POST, /api/v1/auth/logout",
            "SUPERVISOR, INACTIVE, GET, /api/v1/auth/me",
            "SELLER, SUSPENDED, GET, /api/v1/legal/terms",
            "SELLER, SUSPENDED, POST, /api/v1/support/tickets",
    })
    void doFilterInternal_StoreRoleOfANonActiveStore_CanStillUseTheStoreSetupPaths(String role, String status, String method, String path)
            throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("user", role, status, method, path);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertEquals(200, response.getStatus());
    }

    @Test
    void doFilterInternal_StoreRoleOfAnActiveStore_PassesThrough() throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("seller01", "SELLER", "ACTIVE", "GET", "/api/v1/products");
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertEquals(200, response.getStatus());
    }

    @Test
    void doFilterInternal_StoreWithUnknownStatus_IsTreatedAsNotActive() throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("seller01", "SELLER", null, "GET", "/api/v1/products");
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(403, response.getStatus());
        verify(filterChain, never()).doFilter(any(), any());
    }

    private static final String READ_ONLY_BODY = "{\"error\":\"SubscriptionReadOnly\",\"message\":"
            + "\"Tu suscripción venció. Puedes consultar tu información; para registrar operaciones renueva tu plan en Mi plan.\"}";
    private static final String CHECK_UNAVAILABLE_BODY = "{\"error\":\"SubscriptionCheckUnavailable\","
            + "\"message\":\"No pudimos verificar tu suscripción. Intenta de nuevo.\"}";

    @ParameterizedTest
    @CsvSource({
            "POST, /api/v1/sales",
            "PUT, /api/v1/products/1",
            "POST, /api/v1/inventory/movements",
            "POST, /api/v1/business/branches",
            "POST, /api/v1/storage/upload",
            "POST, /api/v1/billing/invoices/1/retry",
            "POST, /api/v1/voice-sales/agent/turn",
            "POST, /api/v1/users",
            "PATCH, /api/v1/users/77/password",
            "PUT, /api/v1/settings",
            "DELETE, /api/v1/customers/1",
            "POST, /api/v1/stores/me-evil",
            "POST, /api/v1/storesX",
            "POST, /api/v1/subscriptions/meX",
            "POST, /api/v1/authx/login",
            "POST, /api/v1/stores/me/../sales",
    })
    void doFilterInternal_ReadOnlySubscription_BlocksWritesOutsideTheAllowList(String method, String path)
            throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("seller01", "SELLER", "ACTIVE", method, path);
        when(subscriptionFacade.isReadOnly(9L)).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentType().startsWith("application/json"));
        assertEquals("UTF-8", response.getCharacterEncoding());
        assertEquals(READ_ONLY_BODY, response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/v1/sales",
            "HEAD, /api/v1/sales",
            "OPTIONS, /api/v1/sales",
            "POST, /api/v1/auth/logout",
            "POST, /api/v1/subscriptions/me/requests",
            "DELETE, /api/v1/subscriptions/me/requests/5",
            "PATCH, /api/v1/notifications/3/read",
            "POST, /api/v1/support/tickets",
            "POST, /api/v1/users/me/avatar",
            "PUT, /api/v1/stores/me",
            "POST, /api/v1/stores/me/documents",
            "POST, /swagger-ui/index.html",
    })
    void doFilterInternal_ReadOnlySubscription_LetsReadsAndTheAllowListThrough(String method, String path)
            throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("seller01", "SELLER", "ACTIVE", method, path);
        when(subscriptionFacade.isReadOnly(9L)).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(200, response.getStatus());
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void doFilterInternal_ReadOnlySubscription_SuperAdminIsNeverBlockedNorChecked() throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("root", "SUPER_ADMIN", "ACTIVE", "POST", "/api/v1/sales");
        when(subscriptionFacade.isReadOnly(any())).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verify(subscriptionFacade, never()).isReadOnly(any());
    }

    @Test
    void doFilterInternal_SubscriptionNotReadOnly_LetsTheWriteThrough() throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("seller01", "SELLER", "ACTIVE", "POST", "/api/v1/sales");
        when(subscriptionFacade.isReadOnly(9L)).thenReturn(false);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(200, response.getStatus());
        verify(filterChain).doFilter(request, response);
        verify(subscriptionFacade).isReadOnly(9L);
    }

    @ParameterizedTest
    @CsvSource({"GET, /api/v1/sales", "HEAD, /api/v1/sales", "OPTIONS, /api/v1/sales", "POST, /api/v1/auth/logout"})
    void doFilterInternal_ReadsAndAllowListedWrites_NeverAskTheSubscription(String method, String path)
            throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("seller01", "SELLER", "ACTIVE", method, path);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(subscriptionFacade);
    }

    @Test
    void doFilterInternal_ReadOnlyCheckThrows_FailsClosedWith503() throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("seller01", "SELLER", "ACTIVE", "POST", "/api/v1/sales");
        when(subscriptionFacade.isReadOnly(9L)).thenThrow(new IllegalStateException("db down"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(503, response.getStatus());
        assertTrue(response.getContentType().startsWith("application/json"));
        assertEquals(CHECK_UNAVAILABLE_BODY, response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void doFilterInternal_ReadOnlyCheckWithoutTheSubscriptionsBean_FailsClosedWith503() throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("seller01", "SELLER", "ACTIVE", "POST", "/api/v1/sales");
        when(subscriptionFacadeProvider.getIfAvailable()).thenReturn(null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(503, response.getStatus());
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void doFilterInternal_ReadOnlyCheckWhenGettingTheBeanThrows_FailsClosedWith503() throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("seller01", "SELLER", "ACTIVE", "POST", "/api/v1/sales");
        when(subscriptionFacadeProvider.getIfAvailable()).thenThrow(new IllegalStateException("bean cycle"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(503, response.getStatus());
        assertEquals(CHECK_UNAVAILABLE_BODY, response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void doFilterInternal_ReadOnlySubscription_EvaluatesTheActiveBranchNotTheHomeStore() throws ServletException, IOException {
        MockHttpServletRequest request = branchSessionOf("POST", "/api/v1/sales");
        when(businessFacade.accessibleBranchStatus("owner", 10L)).thenReturn(java.util.Optional.of("ACTIVE"));
        when(subscriptionFacade.isReadOnly(10L)).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(403, response.getStatus());
        assertEquals(READ_ONLY_BODY, response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        verify(subscriptionFacade, never()).isReadOnly(9L);
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void doFilterInternal_NonActiveStore_StillGetsStoreNotActiveBeforeTheSubscriptionCheck() throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("seller01", "SELLER", "SUSPENDED", "POST", "/api/v1/sales");
        when(subscriptionFacade.isReadOnly(9L)).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"error\":\"StoreNotActive\""));
        verifyNoInteractions(subscriptionFacade);
    }

    @Test
    void doFilterInternal_ReadOnlySubscription_UserChangingTheirOwnPassword_Passes() throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("seller01", "SELLER", "ACTIVE", "PATCH", "/api/v1/users/42/password", 42L);
        when(subscriptionFacade.isReadOnly(9L)).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(200, response.getStatus());
        verify(filterChain).doFilter(request, response);
    }

    @ParameterizedTest
    @CsvSource({
            "POST, /%61pi/v1/sales",
            "POST, /ap%69/v1/customers",
            "POST, /%61%70%69/v1/customers",
            "PATCH, /%61pi/v1/users/8/password",
            "POST, /api/v1/stores/%2e%2e/sales",
            "POST, /api/v1/stores/me/%2E%2E/sales",
    })
    void doFilterInternal_ReadOnlySubscription_PercentEncodedPathsAreEvaluatedDecoded(String method, String path)
            throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("seller01", "SELLER", "ACTIVE", method, path, 7L);
        when(subscriptionFacade.isReadOnly(9L)).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(403, response.getStatus());
        assertEquals(READ_ONLY_BODY, response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void doFilterInternal_ReadOnlySubscription_PercentEncodedOwnPasswordPath_Passes() throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("seller01", "SELLER", "ACTIVE", "PATCH", "/%61pi/v1/users/7/password", 7L);
        when(subscriptionFacade.isReadOnly(9L)).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(200, response.getStatus());
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void doFilterInternal_ReadOnlySubscription_WhenThePathCannotBeRead_FailsClosedWith503() throws ServletException, IOException {
        MockHttpServletRequest real = requestOf("seller01", "SELLER", "ACTIVE", "POST", "/api/v1/sales");
        // Reads the URI fine for the first callers, then fails: the read-only decision must still deny.
        jakarta.servlet.http.HttpServletRequest request = org.mockito.Mockito.spy(real);
        doThrow(new IllegalStateException("bad uri")).when(request).getRequestURI();
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(503, response.getStatus());
        assertEquals(CHECK_UNAVAILABLE_BODY, response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"77", ","})
    void doFilterInternal_ReadOnlySubscription_PasswordOfAnotherUserOrUnknownOwnId_Gets403(Long ownId)
            throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("seller01", "SELLER", "ACTIVE", "PATCH", "/api/v1/users/42/password", ownId);
        when(subscriptionFacade.isReadOnly(9L)).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(403, response.getStatus());
        assertEquals(READ_ONLY_BODY, response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @ParameterizedTest
    @CsvSource({
            "PATCH, /api/v1/users/42/password, 42, true",
            "PATCH, /api/v1/users/77/password, 42, false",
            "PATCH, /api/v1/users/42/password, , false",
            "PATCH, /api/v1/users/abc/password, 42, false",
            "PATCH, /api/v1/users//password, 42, false",
            "PATCH, /api/v1/users/42/password/x, 42, false",
            "PUT, /api/v1/users/42/password, 42, false",
            "PATCH, /api/v1/users/42, 42, false",
    })
    void isAllowedWhileReadOnly_PasswordChange_OnlyForTheAuthenticatedUsersOwnId(
            String method, String path, Long ownId, boolean expected) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);

        assertEquals(expected, jwtAuthenticationFilter.isAllowedWhileReadOnly(request, ownId));
    }

    /** Request as Tomcat hands it over: the raw URI keeps the encoding, the servlet path is already decoded. */
    private MockHttpServletRequest encodedRequestOf(String role, String status, String method, String rawUri, String decodedPath) {
        MockHttpServletRequest request = requestOf("user", role, status, method, rawUri);
        request.setServletPath(decodedPath);
        return request;
    }

    @ParameterizedTest
    @CsvSource({"/%61pi/v1/customers", "/ap%69/v1/customers", "/api/v1/%63ustomers"})
    void doFilterInternal_EncodedApiPathOfANonActiveStore_Gets403StoreNotActive(String rawUri)
            throws ServletException, IOException {
        MockHttpServletRequest request = encodedRequestOf("SELLER", "SUSPENDED", "POST", rawUri,
                "/api/v1/customers");
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"error\":\"StoreNotActive\""));
        assertTrue(response.getContentAsString().contains("\"status\":\"SUSPENDED\""));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void doFilterInternal_EncodedExemptPath_StaysExempt() throws ServletException, IOException {
        MockHttpServletRequest request = encodedRequestOf("SELLER", "SUSPENDED", "GET", "/ap%69/v1/stores/me/status",
                "/api/v1/stores/me/status");
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(200, response.getStatus());
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void doFilterInternal_NonApiPath_StaysExemptForANonActiveStore() throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("user", "SELLER", "SUSPENDED", "GET", "/v3/api-docs");
        request.setServletPath("/v3/api-docs");
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(200, response.getStatus());
        verify(filterChain).doFilter(request, response);
    }

    @Test
    void doFilterInternal_AdministratorWithoutStore_IsBlockedOutsideOnboarding() throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("owner", "ADMINISTRATOR", "ACTIVE", "GET", "/api/v1/sales");
        request.setServletPath("/api/v1/sales");
        when(jwtService.extractStoreId("tok")).thenReturn(null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"error\":\"StoreOnboardingRequired\""));
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void doFilterInternal_AdministratorWithoutStore_CanCreateTheStore() throws ServletException, IOException {
        MockHttpServletRequest request = requestOf("owner", "ADMINISTRATOR", "ACTIVE", "POST", "/api/v1/stores");
        request.setServletPath("/api/v1/stores");
        when(jwtService.extractStoreId("tok")).thenReturn(null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        assertEquals(200, response.getStatus());
        verify(filterChain).doFilter(request, response);
    }


    @Test
    void doFilterInternal_NoTokenPresent_ContinuesChainWithoutAuthentication() throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        jwtAuthenticationFilter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(jwtService);
    }
}
