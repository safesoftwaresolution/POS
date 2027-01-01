<!-- doc-version: 1.6 | last-updated: 2026-11-30 -->
# Seguridad del Sistema

## Autenticación (JWT + Refresh Token)
- **Access token**: JWT HMAC, stateless, de vida corta (`security.jwt.expiration-ms`, 15 minutos por defecto). jjwt elige HS256/384/512 según la longitud del secreto (`Keys.hmacShaKeyFor`); el algoritmo no se fija explícitamente. El secreto (`JWT_SECRET`) debe tener ≥ 32 bytes; hoy no se valida al arrancar.
- **Refresh token**: valor opaco aleatorio (Base64URL, 48 bytes) de vida larga (`security.jwt.refresh-expiration-ms`, 7 días). Se persiste **solo como hash SHA-256** en `refresh_tokens` (por `user_id`), por lo que es revocable y una fuga de la tabla no permite reconstruir tokens.
- **Rotación (single-use)**: cada `POST /api/v1/auth/refresh` revoca el token usado (con bloqueo pesimista) y emite uno nuevo dentro de la misma **familia** (`family_id`). La vida se reinicia en cada rotación (no hay caducidad absoluta).
- **Detección de reuso (RFC 6819)**: presentar un refresh token ya rotado se interpreta como robo y **revoca la familia completa**, **salvo** dentro de la ventana de gracia `security.jwt.refresh-reuse-grace-ms` (15 s por defecto), pensada para dos pestañas o un reintento de red. Un usuario desactivado durante una sesión también provoca la revocación de su familia.
- **Ciclo de vida**: en cada login se purgan los tokens caducados/revocados del usuario.
- **Frontend**: los tokens viven solo en memoria; `localStorage` guarda únicamente el perfil. La sesión real son las cookies `HttpOnly`, que el JavaScript no puede leer (verificado: la API responde con solo la cookie y `refresh` funciona por cookie).
- **Cierre de sesión**: `POST /api/v1/auth/logout` revoca el refresh token asociado y limpia ambas cookies. Exige un access token válido: con el token expirado no revoca.
- **Cookies**: `jwt_token` (path `/`) y `refresh_token` (path `/api/v1/auth`), ambas `HttpOnly`, `SameSite=Strict`. El atributo `Secure` lo controla `security.jwt.cookie-secure` (`JWT_COOKIE_SECURE`), **`false` por defecto**: activarlo en producción.
- **Payload JWT**: `sub` (username), `role`, `storeId` (null para SUPER_ADMIN), `iat`, `exp`. El rol efectivo se toma de la BD en cada solicitud.
- **Administrador sin local**: un `ADMINISTRATOR` con `storeId = null` solo accede a `/api/v1/auth/**` y al registro de su local; el resto responde `403 StoreOnboardingRequired`.
- **Sucursal activa distinta del local del usuario** (dueño de un negocio que cambió de sucursal, ver `modules/businesses/spec.md`): el `storeId` del JWT firmado no basta, porque lo pudieron sacar del negocio después de emitirlo (el access token dura 15 min). Cuando difiere de `users.store_id`, `JwtAuthenticationFilter` pregunta en cada petición a `BusinessFacade.accessibleBranchStatus` si el usuario es el dueño del negocio de esa sucursal; si no, responde `403 {"error":"StoreAccessDenied"}` (también si el módulo de negocios no está disponible: falla cerrado). Las rutas `/api/v1/auth/**` quedan exentas para poder volver a otra sucursal. El estado que cuenta para el bloqueo de "Local no activo" es el de la sucursal activa, no el del local de origen, y `GET /api/v1/business/me` se permite aunque la sucursal no opere, para poder listar y cambiar.
- **Local no activo**: cualquier rol del local (`ADMINISTRATOR`, `SUPERVISOR`, `SELLER`) de un local que no está `ACTIVE` (`PENDING_VERIFICATION`, `REJECTED`, `SUSPENDED`, `INACTIVE` o desconocido) recibe `403 {"error":"StoreNotActive","status":"...","message":"..."}` desde `JwtAuthenticationFilter`, salvo en `/api/v1/auth/**`, las rutas de onboarding, `GET/PUT /api/v1/stores/me`, `GET /api/v1/stores/me/status`, `GET/POST /api/v1/stores/me/documents`, `POST /api/v1/stores/me/resubmit`, `/api/v1/legal/**` y `/api/v1/support/**`. El estado lo carga `UserServiceImpl.loadUserByUsername` vía `StoreFacade.getStoreStatus` (una consulta liviana por petición) en `PosUserDetails.storeStatus`; el bloqueo aplica en la siguiente petición tras cambiar el estado, sin esperar a que venza el token. El filtro compara la ruta decodificada dentro de la aplicación que realmente se despacha (`UrlPathHelper.getPathWithinApplication`), no el `getRequestURI()` crudo, de modo que `/%61pi/v1/customers` cuenta como `/api/v1/customers`; lo mismo aplica a las exenciones de onboarding y de `/api/v1/auth/**`. El frontend (`RequireActiveStore`) muestra la pantalla de estado a todos los roles y `services/http.js` emite `store:not-active` al recibir ese 403.
- **Suscripción en solo lectura**: cuando la suscripción del local venció y terminó su gracia (estado efectivo `READ_ONLY`, ver `modules/subscriptions/spec.md`), `JwtAuthenticationFilter` deja pasar todo `GET`, `HEAD` y `OPTIONS`, pero cualquier otra petición del personal del local (`ADMINISTRATOR`, `SUPERVISOR`, `SELLER`) bajo `/api/` recibe `403 {"error":"SubscriptionReadOnly","message":"Tu suscripción venció. Puedes consultar tu información; para registrar operaciones renueva tu plan en Mi plan."}`. Lista permitida (escrituras que siguen funcionando; se compara la ruta decodificada que realmente se despacha, así que `/%61pi/v1/...` es `/api/v1/...`, y por segmentos completos: `/api/v1/stores/me-evil` o `/api/v1/authx/...` no coinciden): `/api/v1/auth/**`, `/api/v1/subscriptions/me/**`, `/api/v1/notifications/**`, `/api/v1/support/**`, `/api/v1/users/me/**`, `/api/v1/stores/me/**` y `PATCH /api/v1/users/{id}/password` solo cuando `{id}` es el usuario autenticado (el id sale de `PosUserDetails`, cargado por `UserServiceImpl.loadUserByUsername`; si no se conoce o no es numérico, lo bloquea). Se bloquean también las escrituras cuya ruta cruda contenga `..`, `;`, `//` o `%2e`. Todo lo demás se bloquea, incluidos `/api/v1/business/branches`, `/api/v1/storage/**`, `/api/v1/billing/**` y `/api/v1/voice-sales/**`. Se evalúa para el local efectivo: el `storeId` del JWT, que para el dueño de un negocio es la sucursal activa. Se consulta `SubscriptionFacade.isReadOnly` solo en las escrituras fuera de la lista permitida, después de `StoreNotActive` (un local no activo sigue recibiendo `StoreNotActive`: la suscripción es otra dimensión y no cambia el estado del local). El `SUPER_ADMIN` nunca se bloquea ni se consulta. **Falla cerrado**: si la comprobación lanza un error o el módulo no está disponible, responde `503 {"error":"SubscriptionCheckUnavailable","message":"No pudimos verificar tu suscripción. Intenta de nuevo."}` y no deja pasar la petición, también si falla la lectura de la ruta o la escritura de la respuesta (el `catch` general del filtro tragaría el error, por eso esta comprobación tiene el suyo). Los jobs en segundo plano (emisión DIAN, `InvoiceRetryJob`, avisos) no pasan por HTTP y no se ven afectados.

### Endpoints públicos (sin token)
Definidos en `SecurityConfig`:
- `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, `POST /api/v1/auth/register`, `GET /api/v1/auth/verify-email`
- `POST /api/v1/auth/resend-verification` — reenvía el enlace de verificación; responde `204` siempre (no revela qué correos existen) y limita a un envío por correo por minuto.
- `POST /api/v1/auth/forgot-password` — envía un enlace de recuperación (un solo uso, 1 h) solo a cuentas activas con correo verificado; mismas garantías (`204` siempre, 1 envío/min).
- `POST /api/v1/auth/reset-password` — consume el token, fija la nueva contraseña (misma política de fortaleza), **revoca todas las sesiones** del usuario y limpia su bloqueo por intentos. Tokens: opacos, solo se guarda su SHA-256 (`password_reset_tokens`, V19).
- `POST /api/v1/payments/wompi/events` — webhook de Wompi. No lleva JWT: su única autenticación es la firma del evento (SHA-256 de los valores de `signature.properties`, el `timestamp` y el secreto de eventos, comparada en tiempo constante) más el `environment` del evento, que debe ser el configurado; firma o ambiente inválidos responden `401` y no tocan nada. Con `payments.wompi.enabled=false` responde `404`. El `permitAll` está declarado antes de `/api/v1/**` y solo para `POST`.
- `GET /api/v1/legal/**` (políticas y términos vigentes)
- `POST /api/v1/support/tickets` y `GET /api/v1/support/tickets/track/**` (el seguimiento devuelve solo estado y resolución, no datos de contacto)
- `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html` (abierta en `dev`; en el perfil `prod` está **apagada** salvo `SWAGGER_ENABLED=true`)
- Cualquier ruta que **no** empiece por `/api/v1/` también queda abierta (`anyRequest().permitAll()`), por ejemplo `/h2-console` en `dev`.

### CORS
`SecurityConfig.corsConfigurationSource` usa una **lista explícita de orígenes** (`app.cors.allowed-origins`; por defecto `APP_FRONTEND_URL`) con `allowCredentials(true)`. Ya no se refleja cualquier `Origin` (antes `allowedOriginPatterns("*")`). En producción debe coincidir con la URL pública del SPA.

### CSRF
Deshabilitado; la sesión viaja en cookies, y la mitigación es `SameSite=Strict` más CORS cerrado. Si se relaja cualquiera de los dos, hay que reintroducir protección CSRF.

### Bloqueo y límites
- **Bloqueo de login**: 5 intentos fallidos en 15 minutos → 30 min de bloqueo (`403`). El contador está en memoria (se pierde al reiniciar, no se comparte entre instancias).
- **No hay rate limiting** en `/register`, `/refresh`, `/verify-email` ni `/support/tickets`. Pendiente (`_roadmap.md`). `/resend-verification` y `/forgot-password` solo limitan a un envío por correo por minuto, con el contador en memoria.
- **Contraseñas**: BCrypt costo 10; mínimo 8 caracteres con una letra y un número.

## Roles del Sistema (RBAC)
- **SUPER_ADMIN**: equipo de la plataforma. Control total del Back Office (`/api/v1/backoffice/**`) y único que escribe las categorías globales. Sin local (`store_id = null`). Solo se crea desde `/backoffice/staff` o por el seeder; **ningún endpoint del local puede asignarlo**.
- **ADMINISTRATOR**: dueño de un local.
- **SUPERVISOR**: encargado de tienda. Consulta el stock y su historial, pero no lo cambia por movimientos, compras, importación, lotes ni stock inicial (las ventas y sus devoluciones sí lo mueven).
- **SELLER**: vendedor / cajero.

### Matriz de Permisos (verificada contra los `@PreAuthorize`)
| Módulo | SUPER_ADMIN | Administrador | Supervisor | Vendedor | Público |
|---|---|---|---|---|---|
| Back Office (locales, KYC, métricas, staff, onboarding) | CRUD | - | - | - | - |
| Registro/consulta del propio local (`/api/v1/stores/**`) | - | ✓ | - | - | - |
| Categorías (globales) | CRUD | R | R | R | - |
| Subcategorías (por local) | - | CRUD | CRUD | R | - |
| Textos Legales | CRUD / Publicar | - | - | - | R (vigentes) |
| Soporte / PQRs | CRUD / Resolver | - | - | - | Crear / R estado por radicado |
| Usuarios del local | - (usa staff) | CRUD | - | - | - |
| Productos | - | CRUD | CRU (sin borrar; sin stock inicial) | R | - |
| Lotes de vencimiento | - | CRUD | R | - | - |
| Clientes | - | CRUD | CRU | CRU | - |
| Proveedores | - | CRUD | CRU | - | - |
| Compras | - | C R | R | - | - |
| Inventario (movimientos) | - | C R | R | R | - |
| Inventario (importación y conteo por Excel) | - | ✓ | - | - | - |
| Ventas / devoluciones | - | C R | C R | C R | - |
| Reportes | - | Todos | Solo stock | - | - |
| Configuración del negocio | - | R / U | R | - | - |
| Catálogos de parámetros | CRUD | R | R | R | - |
| Logo del negocio | - | ✓ | - | - | - |
| Storage (subir / borrar archivos) | - | ✓ | ✓ | - | - |
| Notificaciones | - | ✓ | ✓ | ✓ | - |
| Facturas, notas crédito/débito | - | ✓ | ✓ | Consultar / descargar | - |
| Rangos de Numeración DIAN | - | CRUD | R | - | - |
| Credenciales de Facturación Electrónica | CRUD | - | - | - | - |
| Estado de Facturación del propio local | R (cualquiera) | R / Solicitar | R | - | - |

El detalle por operación está en el `spec.md` de cada módulo. Salvo los endpoints públicos, **todo endpoint debe llevar `@PreAuthorize`**: sin él queda abierto a cualquier usuario autenticado (así estuvo `storage` y `PATCH /users/{id}/password`; este último sigue sin anotación y aplica su regla en el servicio).

## Aislamiento entre locales
Cada solicitud lleva el `storeId` en `TenantContext`. El aislamiento es manual en cada servicio (no hay `@Filter` de Hibernate ni RLS). Reglas vigentes:
- Un recurso de otro local se trata como inexistente (404), no como prohibido.
- Las operaciones de facturación y archivos **exigen** local; no existe respaldo al local 1.
- Los archivos de R2 subidos por el endpoint HTTP van bajo `{carpeta}/tienda-{storeId}/` (ej. `imagenes-productos/tienda-4/`) y solo se borran claves de ese prefijo (o del prefijo antiguo `tienda-{storeId}/`).

## Documentos KYC
- Se guardan en el bucket privado; la API no devuelve URLs y solo el `SUPER_ADMIN` descarga el archivo, por el backend y sin caché.
- Los subidos antes siguen accesibles por su enlace público hasta ejecutar `copy` y `delete-public` (`modules/stores/spec.md`, «Traslado de documentos KYC»).

## Facturas de compra desde fotos
- Solo `ADMINISTRATOR`, aislado por local; apagado por defecto (`PURCHASE_IMPORTS_ENABLED`) y, además, activado local por local solo por el `SUPER_ADMIN`.
- Las fotos se envían a Groq para leerlas. La respuesta es texto no confiable: se limpia y una persona la revisa.
- La lectura va firmada con una clave derivada de `JWT_SECRET` (24 h, ligada al local); confirmar exige las mismas fotos.
- La evidencia se guarda en un bucket privado distinto del público y solo se descarga por el backend, con verificación de huella. La configuración "sin acceso público" del bucket es responsabilidad de quien despliega.

## Datos sembrados
`DatabaseSeeder` ya no crea cuentas con contraseña conocida en producción: el `SUPER_ADMIN` solo se siembra si se define `SEED_SUPERADMIN_PASSWORD`, y `admin`/local 1 solo en el perfil `dev`. Cualquier entorno que haya arrancado antes con la versión anterior puede tener `superadmin / SuperAdmin123!` y `admin / Password123`: **rotarlas**.

## Facturación electrónica: Alegra (por defecto)

Con `billing.provider=alegra` el secreto es **un token de plataforma por entorno** (`ALEGRA_API_TOKEN_SANDBOX` / `ALEGRA_API_TOKEN_PRODUCTION`), no uno por local:

- **Custodia**: es una variable de entorno del despliegue. Nunca va en la base de datos, en el repositorio (`.env.example` y `docker-compose.prod.yml` solo traen la variable vacía o una referencia `${...}`; un test lo verifica) ni en los logs. `AlegraAccess.toString()` lo omite y los mensajes de error de Alegra nunca lo incluyen.
- **Aislamiento entre locales: `company.id` + `TenantContext`, nunca el token.** Cada local es una empresa asociada en Alegra; su `company.id` se guarda por local y entorno (`store_billing_config.sandbox_company_id` / `production_company_id`) y solo lo escribe el SUPER_ADMIN (`PUT /api/v1/backoffice/stores/{storeId}/billing/company-id`). `AlegraAccessResolver` resuelve siempre el local en contexto y falla si no está `ACTIVE` o le falta el `company.id`: no hay respaldo al de otro local. Un `company.id` equivocado significa facturar como otra empresa, por eso es una carga de back office y los endpoints del local no lo aceptan.
- **Descargas de archivos**: Alegra devuelve enlaces temporales firmados (60 min). Solo se siguen enlaces `https` de dominios `alegra.com` o de un bucket `api-alegra-e-provider-*` de S3; las redirecciones se siguen a mano (máximo 3) validando cada salto, el cliente de descarga no sigue redirecciones por su cuenta, y el token nunca se envía a esos enlaces. Lectura con tope de tamaño y el archivo se valida (PDF o XML) antes de devolverlo.
- **Sin secretos por local en la base**: con Alegra el único secreto es el token de plataforma (variable de entorno). Las credenciales cifradas de Factus y la clave `BILLING_ENCRYPTION_KEY` se retiraron (`V41`).

## Pagos en línea: Wompi

Los secretos de Wompi (`WOMPI_PUBLIC_KEY`, `WOMPI_PRIVATE_KEY`, `WOMPI_EVENTS_SECRET`, `WOMPI_INTEGRITY_SECRET`) son variables de entorno del despliegue, un solo juego por despliegue (el ambiente lo fija `WOMPI_ENVIRONMENT`). Nunca van en el repositorio, en la base ni en un log; `.env.example` y `docker-compose.prod.yml` solo traen las variables vacías.

- **Arranque**: con `WOMPI_ENABLED=true`, una llave vacía o de otro ambiente aborta el arranque con un mensaje que nombra la propiedad, no el valor.
- **Llave privada**: solo sale hacia Wompi, como `Authorization: Bearer` de la consulta de transacciones (`OutboundHttp.restClient()`, con tiempos límite y fuera de toda transacción). El secreto de integridad solo firma en el servidor; la URL del checkout lleva la firma y la llave pública, nunca los secretos.
- **Webhook**: ver "Endpoints públicos". Un evento solo se aplica tras verificar su firma y su ambiente; la lista de propiedades firmadas se lee del evento. Aplicar una transacción es idempotente y toma un bloqueo de escritura del intento, así que reenvíos y envíos concurrentes (webhook, regreso del usuario y job de conciliación) no aprueban dos veces.
- **Aislamiento entre locales**: la consulta del pago al volver de Wompi solo acepta referencias de intentos del local de la sesión (404 si no, sin distinguir si existe en otro local).

## Facturación electrónica: auditoría y proveedor

- **Auditoría**: `store_billing_config.updated_by` guarda quién tocó la configuración por última vez, y
  `numbering_range_audit` registra cada cambio sobre los rangos de numeración (acción, valor anterior y nuevo,
  usuario y fecha).
- **Proveedor y timeouts**: `billing.provider` (`alegra` por defecto, `mock`) desconocido falla (sin respaldo a `mock`) y las llamadas salientes tienen timeouts (ver `modules/billing/spec.md`, RN-BILL-017/018).
