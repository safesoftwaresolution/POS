<!-- spec-version: 1.5 | last-updated: 2026-11-05 -->
# Módulo: Stores (Locales / Comercios SaaS)

## Dependencias
- **Requiere**: users (asignar el local al administrador), storage (documentos KYC), notifications (aviso al aprobar/rechazar documentos)
- **Requerido por**: billing (el local es la unidad de habilitación), todos los módulos con `store_id`

## Bounded Context
Ciclo de vida de los comercios/locales de la plataforma SaaS: el **auto-registro** del dueño (onboarding), la verificación de documentos legales/KYC y la gestión desde el back office.

## Roles y Permisos
- `SUPER_ADMIN`: control total bajo `/api/v1/backoffice/**` (métricas, listado, alta, edición, estado, rechazo, verificación de correo y revisión de documentos KYC, categorías de comercio).
- `ADMINISTRATOR` **sin local** (recién registrado) o con local: `/api/v1/stores/**` para registrar y consultar **su propio** local y subir sus documentos.

## Reglas de Negocio
- **RN-STORE-001 (Unicidad de correo)**: cada local tiene un correo único en la plataforma.
- **RN-STORE-002 (Estados válidos)**: `PENDING_VERIFICATION`, `ACTIVE`, `INACTIVE`, `SUSPENDED` y `REJECTED` (este último desde `V7`; guarda `rejection_reason`). Los estados son `String` sin enum ni validación de transiciones.
- **RN-STORE-003 (Documentos KYC)**: tipos `RUT`, `COMMERCE_CHAMBER`, `ID_CARD`, `BANK_CERTIFICATE`, `OTHER`; estados de documento `PENDING`, `APPROVED`, `REJECTED`. La revisión exige motivo si se rechaza. Al revisar se notifica al local (`DOCUMENT_APPROVED` / `DOCUMENT_REJECTED`). Los archivos se guardan en el almacenamiento privado bajo `private/documentos/tienda-{storeId}/`; la API no devuelve URLs y solo el `SUPER_ADMIN` los descarga, a través del backend. Sin bucket privado configurado la subida responde `409`.
- **RN-STORE-004 (Rechazo)**: `PATCH …/reject` exige motivo y deja el local en `REJECTED`. `PATCH …/status` acepta `REJECTED` sin motivo (inconsistencia conocida).
- **RN-STORE-006 (Plantillas del local)**: un local usa **varias** plantillas funcionales (`RETAIL` por defecto, `FOOD`, `APPOINTMENTS`): las de su categoría (`store_category_templates`, `V36`) más los **extras** que el `SUPER_ADMIN` le suma a ese local (`store_templates`, `V36`). Las plantillas efectivas son la unión de ambas; si no hay ninguna (sin categoría y sin extras) es `RETAIL`. Solo los extras se guardan por local; lo demás se deriva de la categoría. El `SUPER_ADMIN` edita las de la categoría con `templates` (lista) en `POST|PUT …/store-categories` (vacío = `RETAIL` al crear y se conserva al editar; un valor fuera del enum responde `400`; se sigue aceptando el campo viejo `template`, de un frontend en caché) y los extras de un local con `PUT …/stores/{id}/templates` (`{ "extraTemplates": [...] }`; lista vacía los quita; nula o con un valor inválido responde `400`). Las respuestas traen `templates` (efectivas), `extraTemplates` (solo en `StoreDto`) y `template` (la principal, `APPOINTMENTS` > `FOOD` > `RETAIL`, por compatibilidad). `StoreCategorySeeder` siembra las de belleza con `APPOINTMENTS`, Restaurante / Cafetería con `FOOD` y Boutique con `RETAIL` + `APPOINTMENTS`. Un módulo se habilita si cualquiera de las plantillas lo habilita: `APPOINTMENTS` habilita el módulo de citas (ver `modules/appointments/spec.md`). La columna `store_categories.template` (`V33`) quedó sin uso ni mapeo (expand/contract); se eliminará en una migración posterior. Los cambios de extras no quedan en `store_status_audit`.
- **RN-STORE-007 (Tema visual del local)**: cada categoría de local lleva también un tema visual (`store_categories.theme`, `V35`): `DEFAULT`, `GROCERY`, `PHARMACY`, `BAKERY`, `STATIONERY`, `HARDWARE`, `FOOD`, `LIQUOR`, `PETS`, `BEAUTY` o `FASHION`. Igual que la plantilla, el tema de un local **no se guarda**: se deriva de su categoría y, sin categoría, es `DEFAULT`. El `SUPER_ADMIN` lo edita en la categoría (`theme` en `POST|PUT …/store-categories`; vacío = `DEFAULT` al crear y se conserva al editar; un valor fuera del enum responde `400`). El seeder y la migración asignan el tema de cada categoría base; una categoría propia queda en `DEFAULT` hasta que se le elija uno. El backend solo guarda la clave: los colores e iconos viven en el frontend (ver `DESIGN.md` §2.1b).
- **RN-STORE-005 (Onboarding)**: `POST /api/v1/stores` crea el local del administrador autenticado y se lo asigna (`users.store_id`). El token emitido antes de ese paso no lleva `storeId`; el frontend debe volver a iniciar sesión o refrescar. El frontend guía el alta en `/onboarding/store` y muestra la pantalla de revisión pendiente (`PendingStoreReviewBento`) mientras el `SUPER_ADMIN` decide. `CreateStoreCommand` se valida con Bean Validation (`@Valid` en `POST /api/v1/stores` y en el alta del backoffice): nombre obligatorio de máximo 100 caracteres, correo obligatorio con formato válido (máximo 100), teléfono máximo 20, NIT máximo 50, dirección y sitio web máximo 255; un dato inválido responde `400` con los mensajes en español. `/onboarding/store` exige sesión, saca a quien ya tiene local (o no es `ADMINISTRATOR`), ofrece cerrar sesión y, si el local se creó pero no se pudo renovar la sesión, pide iniciar sesión de nuevo en vez de reenviar el formulario.

## Endpoints

### Back office (SUPER_ADMIN)
- `GET /api/v1/backoffice/metrics`: métricas SaaS consolidadas (nota: el `total` no suma los `REJECTED`).
- `GET /api/v1/backoffice/stores`: búsqueda y listado paginado con filtros por estado y texto.
- `GET /api/v1/backoffice/stores/{id}`: detalle de local.
- `POST /api/v1/backoffice/stores`: creación de local.
- `PUT /api/v1/backoffice/stores/{id}`: actualización de datos.
- `PATCH /api/v1/backoffice/stores/{id}/status`: cambio de estado. Al pasar de `PENDING_VERIFICATION` a `ACTIVE` (aprobación) se envía, tras confirmar la transacción y en segundo plano (`StoreApprovalMailer`, `@Async`), un correo con la marca PosBento a los administradores del local (o al correo del local si aún no tiene) avisando que fue aprobado, con un botón a `/login`. Reactivar un local suspendido no lo envía; un fallo de SMTP no revierte la aprobación. La pantalla "en revisión" del administrador consulta el estado cada 15 s y abre el POS sola al aprobarse.
- `PATCH /api/v1/backoffice/stores/{id}/reject`: rechazo con motivo (`{ "reason": "..." }`). Tras confirmar la transacción se envía (`StoreApprovalMailer.sendRejected`, `@Async`) un correo a los mismos destinatarios que la aprobación con el motivo y un botón a `/login` para corregir el local.
- `PATCH /api/v1/backoffice/stores/{id}/verify-email`: verificación de correo.
- `GET /api/v1/backoffice/stores/{id}/documents`: listado de documentos KYC.
- `PATCH /api/v1/backoffice/stores/{id}/documents/{docId}`: aprobación/rechazo de documento.
- `GET /api/v1/backoffice/stores/{storeId}/documents/{docId}/file`: descarga el archivo (`Cache-Control: no-store, private`, `nosniff`, como adjunto). `404` si el documento no es de ese local; `409` si todavía no se ha trasladado o falta el bucket privado.
- `PUT /api/v1/backoffice/stores/{id}/templates` (`{ "extraTemplates": ["APPOINTMENTS"] }`, solo `SUPER_ADMIN`): reemplaza las plantillas extra del local.
- `GET /api/v1/stores/me/status`: estado del local (`{ "status": "ACTIVE" }`) para cualquier rol del local; responde aunque el local no esté activo (ver `_security.md`, "Local no activo").
- `GET /api/v1/stores/me/template`: plantillas y tema (`{ "template": "APPOINTMENTS", "theme": "BEAUTY", "templates": ["RETAIL", "APPOINTMENTS"] }`) del local del usuario autenticado, para cualquier rol del local (`/stores/me` es solo `ADMINISTRATOR`). `StoreDto` y `StoreCategoryDto` también exponen `template`.
- `GET|POST /api/v1/backoffice/store-categories`, `PUT|DELETE /api/v1/backoffice/store-categories/{id}`: categorías de comercios (DELETE desactiva).
- `GET /api/v1/backoffice/store-status-audit`: Historial de solo lectura de cambios de estado de locales (registro, aprobación, rechazo, suspensión…) con quién y cuándo. Filtros `status` (estado nuevo) y `q` (local, NIT, correo o responsable), paginado. Se alimenta de `store_status_audit` (V18), que solo se inserta; los locales anteriores a V18 tienen una fila de respaldo con `performed_by` nulo.
- `GET /api/v1/backoffice/onboarding/verified-users`: Usuarios `ADMINISTRATOR` que ya verificaron su correo (contraparte de `pending-users`); indica si ya registraron local (`storeId`).
- `DELETE /api/v1/backoffice/stores/{id}` (body opcional `{ "confirmName": "..." }`): Eliminación definitiva de un local de **cualquier estado** con todos sus datos (solo `SUPER_ADMIN`). Borra productos, subcategorías, clientes, proveedores, ventas, compras, movimientos, devoluciones, facturas, notificaciones, documentos KYC (y sus archivos en R2, solo tras confirmar la transacción), tickets de soporte, configuración y billing (incluidos el perfil fiscal, el diario de alta de la empresa, los rangos de numeración y los números asignados), y al personal (`SUPERVISOR`, `SELLER`), con SQL nativo en `StorePurgeDao` (excepción deliberada a "cada módulo toca sus tablas": el local es la raíz del tenant). **Los `ADMINISTRATOR` del local no se eliminan**: quedan con `store_id = NULL` (activos y verificados), se les cierran las sesiones y reaparecen como candidatos a asignar; el `SUPER_ADMIN` puede reasignarlos o eliminarlos desde el directorio de usuarios. Salvaguardas: `400` si el local tiene facturas electrónicas `VALIDATED` (documentos fiscales; se debe suspender o inactivar), y `400` si falta `confirmName` con el nombre exacto del local (sin distinguir mayúsculas), que solo se omite para un local `REJECTED` que nunca operó. Deja un evento `DELETED` en `store_status_audit` con el snapshot del local y los datos de operación que tenía.
- `DELETE /api/v1/backoffice/onboarding/pending-users/{userId}`: Elimina definitivamente a un `ADMINISTRATOR` sin correo verificado y sin local (borra también sus tokens vía `AuthFacade.deleteUnverifiedAccount`). Cualquier otro usuario devuelve `400`.
- `GET /api/v1/backoffice/users`: Directorio de solo lectura de todos los usuarios con su local (nombre y estado) y rol. Filtros `role`, `storeId`, `q` (nombre, usuario, correo o local) y `unassigned=true` (ADMINISTRATOR sin local); paginado. Lectura nativa en `UserDirectoryDao` (módulo `backoffice`).
- `PATCH /api/v1/backoffice/users/{userId}/status` (`{"active": bool}`): Inactiva o reactiva a un usuario (vía `AuthFacade.setAccountActive`). Al inactivar revoca sus sesiones. `400` si es `SUPER_ADMIN`, uno mismo o el último administrador activo del local; reactivar respeta el tope del plan.
- `DELETE /api/v1/backoffice/users/{userId}`: Elimina definitivamente a un usuario (vía `AuthFacade.deleteAccount`, borra también sus tokens). `400` si es `SUPER_ADMIN`, uno mismo o el único administrador activo del local; `409` si tiene ventas, compras, movimientos o devoluciones (solo se puede inactivar). No deja registro en las auditorías: queda solo en el log.
- `GET /api/v1/backoffice/users/assignable-owners`: ADMINISTRATOR activos con correo verificado y sin local (candidatos a asignar).
- `GET /api/v1/backoffice/stores-without-owner`: Locales no rechazados sin ningún ADMINISTRATOR activo.
- `POST /api/v1/backoffice/stores/{storeId}/assign-owner` (`{ "userId": n }`): Asigna un ADMINISTRATOR verificado y sin local a un local sin administrador activo. Rechaza (`400`) locales rechazados, usuarios que ya tienen local o no son ADMINISTRATOR, usuarios sin verificar y locales que ya tienen administrador: **no mueve usuarios ya asignados**. Queda en `store_user_audit` (V21).
- `GET /api/v1/backoffice/user-assignments`: Historial de solo lectura de esas asignaciones (más recientes primero).
- `GET /api/v1/backoffice/plans`: Planes (`code`, `name`, `maxAdditionalUsers`, `maxActiveUsers`) del más básico al más alto. Sembrados en `V22`: `BASIC` (1 adicional), `STANDARD` (4), `PRO` (10); los límites se ajustan en la tabla `plans` sin desplegar.
- `PATCH /api/v1/backoffice/stores/{id}/plan` (`{ "planCode": "PRO" }`): Cambia el plan de un local. Los locales existentes pasaron a `PRO` en `V22` y los nuevos empiezan en `BASIC`. Bajar de plan no desactiva usuarios (ver RN-USER-005 en el módulo users). Queda en `store_status_audit` como evento `PLAN_CHANGED` con el motivo `Plan: X -> Y`.
- `GET /api/v1/backoffice/store-plan-usage`: Plan de cada local y usuarios activos que usa frente a su tope (lectura nativa en `UserDirectoryDao`).
- `GET /api/v1/backoffice/stats/overview`: Panorama de toda la plataforma para el `SUPER_ADMIN` (solo lectura, módulo `backoffice`, agregaciones nativas en `BackofficeStatsDao`): indicadores (locales totales y activos, usuarios activos, locales nuevos, ventas e importe de los últimos 30 días, locales con ventas, locales en el tope de usuarios de su plan), locales por estado y por plan, usuarios activos por rol, facturas electrónicas por estado, locales nuevos y ventas (cantidad e importe) por mes en los últimos 12 meses (los meses sin datos vienen en 0) y el top 5 de locales por importe vendido en 30 días. La UI lo dibuja con SVG/CSS, sin librería de gráficos.

### Auto-servicio del administrador (`/api/v1/stores`, rol `ADMINISTRATOR`)
- `POST /api/v1/stores`: registrar el propio local (`CreateStoreCommand`).
- `GET /api/v1/stores/me`: consultar el propio local. `PUT /api/v1/stores/me`: editarlo (`UpdateOwnStoreCommand`).
- `POST /api/v1/stores/me/resubmit` (`ADMINISTRATOR`): reenvía a revisión el local rechazado: `REJECTED` → `PENDING_VERIFICATION`, borra `rejection_reason` y deja el cambio en `store_status_audit`. `400` si el local no está `REJECTED`. La pantalla de revisión (`PendingStoreReviewBento`) muestra un texto por estado (en revisión, rechazado, suspendido, inactivo, error de carga) y, si fue rechazado, el formulario del local (el mismo del alta, `components/store/StoreProfileFields`) con "Reenviar a revisión" (`PUT /stores/me` y luego `resubmit`).
- **Sucursal activa**: si el `ADMINISTRATOR` es dueño de un negocio con varias sucursales (`modules/businesses/spec.md`), `GET|PUT /stores/me`, `GET|POST /stores/me/documents` y `POST /stores/me/resubmit` trabajan sobre la sucursal con la que está operando (`TenantContext`, ya validada por el filtro JWT); en cualquier otro caso, sobre su propio local.
- `GET /api/v1/stores/me/documents`: documentos propios. `POST /api/v1/stores/me/documents` (multipart): subir un documento. Los documentos son opcionales (no se exigen para aprobar ni para facturar). El frontend del local ya no tiene pantalla para subirlos ni consultarlos (se quitaron `/documents` y el bloque de la pantalla de revisión); los endpoints y la revisión del backoffice se conservan.

## Traslado de documentos KYC
Para los documentos subidos antes del almacenamiento privado (columna `document_url`). Lo ejecuta una vez al arrancar `StoreDocumentRelocationJob`, según `STORE_DOCUMENT_RELOCATION_MODE` (`off` por defecto; un valor desconocido impide arrancar). Resume en el log cuántos archivos y qué ids de documento, nunca claves ni URLs.

El job trata como documentos KYC los archivos de `documentos/` y los de la carpeta anterior `stores/{id}/documents/`.

**Una sola base de datos por bucket público:** si varios entornos comparten el bucket, no ejecutar `copy` ni `delete-public`: el job ve como huérfanos los documentos de las otras bases, los copia a su propio bucket privado y borra los originales sin que esas filas queden enlazadas.

1. Crear el bucket privado, sin *Public Development URL* ni dominio propio, definir `R2_PRIVATE_BUCKET_NAME` y dar al token acceso a ambos buckets.
2. `dry-run`: no modifica nada. Informa los archivos encontrados, huérfanos (sin fila), filas con una URL inesperada y filas cuyo archivo no existe.
3. `copy`: copia **todos** esos archivos (también los huérfanos) a `private/` + su clave original, verifica el tamaño y guarda `document_key` en las filas cuya copia quedó bien. No borra nada y se puede repetir. Hasta completar este paso, los documentos antiguos responden `409` al descargarlos.
4. Comprobar en el back office que los documentos se descargan y revisar que `failed` sea 0.
5. `delete-public` (**irreversible**): borra del bucket público solo los archivos con copia verificada cuyas filas ya tienen `document_key`. Mientras no se ejecute, los enlaces antiguos siguen funcionando. Con un dominio propio con caché, purgarla después.
6. Volver a `off`.

`document_url` se conserva; se eliminará en una migración posterior.

## Modelo de Datos
Tablas `store_categories`, `stores` y `store_documents` (`V3`; `V7` añade `stores.rejection_reason`; `V51` añade `store_documents.document_key` y deja `document_url` opcional; `V33` añade `store_categories.template`; `V35` añade `store_categories.theme`; `V36` añade `store_category_templates` y `store_templates`). Ver `_database-schema.md`.

## Pendiente
- Faltan enum de estados, validación de transiciones y un formato de spec completo (modelo de datos y RF numerados).
- La subida de documentos comprueba que el archivo no esté vacío y su tipo declarado (JPG, PNG, WebP, GIF o PDF), que debe corresponder a la extensión; no inspecciona el contenido.
- `StoreFacade` expone `MultipartFile` (tipo web) en la API pública del módulo.
- Sin tests de controlador ni de roles.
