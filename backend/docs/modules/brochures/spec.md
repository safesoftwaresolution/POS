# Módulo brochures: catálogo / brochure del local

El `ADMINISTRATOR` sube archivos de su catálogo (PDF o imágenes), los ordena y los elimina desde Configuración, y comparte una sola página pública con sus clientes.

## Reglas
- **RN-BRO-001** — Gestionar el catálogo es solo del `ADMINISTRATOR`, siempre con un local en la sesión (`TenantContext`). Un local nunca ve, ordena ni borra archivos de otro (otro id responde 404).
- **RN-BRO-002** — Los archivos van a R2 bajo `brochure/tienda-{storeId}/{UUID}.{ext}`. El módulo llama a `StorageFacade.uploadFile` directamente; la lista de carpetas de `POST /api/v1/storage/upload` (RN-STO-003) no cambia.
- **RN-BRO-003** — PDF, JPG, PNG, WebP o GIF (los tipos de `storage`, RN-STO-001), 10 MB por archivo (RN-STO-005) y hasta 10 archivos por local. Pasado el tope, subir responde 400 sin llamar a R2.
- **RN-BRO-004** — El título es opcional: sin él se usa el nombre del archivo sin extensión (120 caracteres como máximo; «Catálogo» si no queda nada).
- **RN-BRO-005** — Ordenar recibe los ids de **todos** los archivos del local, sin repetir ni ajenos; si no coinciden, 400 y no cambia nada. Las posiciones quedan 1..n.
- **RN-BRO-006** — Eliminar borra la fila y, solo si esa transacción confirma, el objeto en R2. Un fallo de R2 se registra y no deshace el borrado; `BrochureOrphanCleaner` (diario, `brochures.cleanup.cron`, por defecto 03:45) borra de `brochure/` los objetos sin fila con más de `brochures.cleanup.retention-hours` (24) horas. Si la fila no se puede guardar después de subir, el objeto se borra en el acto.
- **RN-BRO-007** — Cada local tiene un código público aleatorio (12 caracteres de `a-z` y `2-9` sin `i`, `l`, `o`, `0`, `1`; `SecureRandom`), creado la primera vez que se pide. La dirección es `/catalogo/{código}`. El `ADMINISTRATOR` puede generar uno nuevo: el anterior deja de funcionar al instante.
- **RN-BRO-008** — La página pública (`GET /api/v1/public/brochures/{code}`, sin sesión, `Cache-Control: no-store`) devuelve solo el nombre del local y sus archivos (título, URL, tipo) en orden. Código desconocido o local que no está `ACTIVE`: 404, igual en ambos casos.
- **RN-BRO-009** — Al eliminar un local (`StorePurgeDao`) se borran sus filas; los objetos quedan para el limpiador de huérfanos.

## API
| Método y ruta | Rol | Qué hace |
|---|---|---|
| `GET /api/v1/brochures` | ADMINISTRATOR | Archivos del local en orden |
| `POST /api/v1/brochures` | ADMINISTRATOR | Multipart `file` y `title` opcional |
| `PUT /api/v1/brochures/order` | ADMINISTRATOR | `{ ids: [...] }` en el orden deseado |
| `DELETE /api/v1/brochures/{id}` | ADMINISTRATOR | 204 |
| `GET /api/v1/brochures/link` | ADMINISTRATOR | `{ code }` (se crea si no existe) |
| `POST /api/v1/brochures/link/regenerate` | ADMINISTRATOR | Código nuevo |
| `GET /api/v1/public/brochures/{code}` | público | `{ storeName, files[] }` |

`SecurityConfig` deja pasar sin sesión solo `/api/v1/public/**`.

## Datos (V56)
`store_brochure_links` (una fila por local: `public_code` único) y `store_brochure_files` (`file_key` único, `position`). Detalle en `_database-schema.md`.

## Frontend
- Configuración (`SettingsBento` → `components/settings/BrochureManager`): subir, subir/bajar, eliminar con confirmación, dirección con «Copiar» y «Generar nueva». Solo el `ADMINISTRATOR`.
- `/catalogo/:code` (`pages/public/BrochurePage`): sin sesión; las imágenes se ven en la página y los PDF se abren en una pestaña nueva.

## Límites conocidos
- Las URLs de los archivos son públicas y permanentes mientras exista el objeto: regenerar el código corta la página, no los enlaces directos a los archivos que alguien ya copió. Para retirar un archivo hay que eliminarlo.
- La página pública no tiene límite de peticiones por IP.
- Sin vista previa de PDF dentro de la página; sin título editable después de subir; el orden se cambia con flechas, no arrastrando.
- Sin probar contra un R2 real: las pruebas simulan `StorageFacade`.
