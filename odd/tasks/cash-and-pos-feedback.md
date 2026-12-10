# Cash by cashier, quick customer, visible store name, mobile fixes

Status: in progress.
Engram mirror `odd/cash-and-pos-feedback/tasks`: pending (engram server failed to connect in this session).

## Specs

User's words, verbatim (Spanish):

- S1: "mira en movil como se ve esto al momento de cambiar de sucursal"
- S2: "en la factura me gustari que hubiera un apartado para poder crear rapidamente un cliente para hacer una factura"
- S3: "mira ese video de lo que esta pasando" (recording: the "Abrir mi caja" dialog flickers and jumps)
- S4: "siento que lo de caja esta muy simple me entiendes, tapoco esta un poco distraido"
- S5: "el nombre del local me gustaria que fuera mucho mas visible"
- S6: "lo del tema del la caja consolidada para el administrador, no es muy clara, tampoco el administrador puede saber cuanto hay en caja de cada cajero [...] desde la vista del administrador"
- S7: "se crea una sucursal pero salen con estos, no se supone que si es una sucursal, se deben quedar con el mismo plan [...] hereda el plan, y estas sucursales no deberian tener acceso a los planes"

## Tasks

| ID | Spec | Route | Status | Commit / evidence |
|---|---|---|---|---|
| T1 | S3 | `Modal` renders into `document.body` | pending | |
| T2 | S1, S5 | store name prominent; own row on phones; branch list inside the screen | pending | |
| T3 | S2 | quick customer dialog from the POS ticket | pending | |
| T4 | S4, S6 | cash page: what each cashier has now, then history, then period sales | pending | |
| T5 | S7 | a branch uses the main store's subscription; no plan screen in a branch | pending | |

Not included, needs the user's word: cash-in / cash-out movements in a shift (new data and migration), cash across all branches at once.

## Log

- L1 (verbatim request): "mira en movil como se ve esto al momento de cambiar de sucursal, y en la factura me gustari que hubiera un apartado para poder crear rapidamente un cliente para hacer una factura me entiendes tambie mira ese video de lo que esta pasando, por ejemplo siento que lo de caja esta muy simple me entiendes, tapoco esta un poco distraido otra cosa el nombre del local me gustaria  que fuera mucho mas visible, otra cosa lo del tema del la caja consolidada para el administrador, no es muy clara, tampoco el administrador puede saber cuanto hay en caja de cada cajero me entiendes propiamente desde la vista del administrador y asi me entiendes, por que lo veo complicado arreglemos eso"
- L2: user, mid-work: "bueno sabes por ejemplo se crea una sucursal pero salen con estos [...] estas sucursales no deberian tener acceso a los planes" (S7).
