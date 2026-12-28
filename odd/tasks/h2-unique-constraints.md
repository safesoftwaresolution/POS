# H2: global unique constraints from V1 survive

High risk: 1 (migration over existing data).

## Specs
- S1: "Corrijo el fallo de H2" -> user: "Sí, corrígelo". A second store must be able to make its first sale (its own "Cliente General") on the local H2 database.

## Tasks
| ID | S# | Task | Status | Evidence |
|----|----|------|--------|----------|
| T1 | S1 | red test: same identification / tax id / product code in two stores after all migrations | done | V61MigrationSqlTest red on CONSTRAINT_626 |
| T2 | S1 | V61 Java migration dropping the single-column unique constraints by looking them up | done | V61MigrationSqlTest green; backend suite exit 0 |
| T3 | S1 | check on a copy of the dev database; docs | done | dev DB copy: migrated to v61, first sale of store 2 = 201 with its own Cliente General; CLAUDE.md version note |

## Log
- L1: "Sí, corrígelo" (to: "un segundo local no puede hacer su primera venta porque choca con el Cliente General del primero. ¿Lo corrijo ahora?").
