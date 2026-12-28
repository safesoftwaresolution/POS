# Prueba de carga (k6)

Valida la Fase 5 del plan de escalabilidad. **No lo apuntes a H2/dev**: usa una réplica con la misma forma
del VPS (2 vCPU / 8 GB, Postgres) o producción en horario valle con tiendas de prueba.

## Requisitos
- [k6](https://k6.io/docs/get-started/installation/) instalado.
- Cuentas `ADMINISTRATOR` de tiendas de prueba, con productos activos y stock suficiente. Los reportes exigen
  `ADMINISTRATOR`, por eso el script usa esa cuenta para ambos flujos.

## Ejecución
```bash
# 50, 100 y 200 locales (cada uno ~0,5 req/s) + 10 reportes concurrentes
k6 run -e BASE_URL=https://api.ejemplo.com -e PROFILE=50  -e USERS='t1:Clave1,t2:Clave2' pos-load.js
k6 run -e BASE_URL=https://api.ejemplo.com -e PROFILE=100 -e USERS='t1:Clave1,t2:Clave2' pos-load.js
k6 run -e BASE_URL=https://api.ejemplo.com -e PROFILE=200 -e USERS='t1:Clave1,t2:Clave2' pos-load.js

# Línea base sin reportes
k6 run -e PROFILE=100 -e REPORT_VUS=0 pos-load.js
```

| Variable | Default | Descripción |
|---|---|---|
| `BASE_URL` | `http://localhost:8080` | API a probar |
| `PROFILE` | `50` | Locales simulados (VUs) |
| `USERS` | `admin:Password123` | Cuentas `usuario:clave` separadas por coma; los VUs las reparten |
| `REPORT_VUS` | `10` | Reportes concurrentes (`0` desactiva) |
| `REPORT_DAYS` | `30` | Ventana de los reportes |
| `DURATION` | `10m` | Duración en régimen (más 2 min de subida y 1 de bajada) |

Umbrales (fallan la corrida si no se cumplen): `sale_duration p95 < 800 ms`, `report_duration p95 < 5 s`,
errores HTTP y de negocio < 1 %.

## Qué observar durante la corrida
- Dokploy → Monitoring: CPU y RAM del backend y de Postgres.
- Conexiones del pool: `SELECT state, count(*) FROM pg_stat_activity WHERE datname = 'app_db' GROUP BY state;`
  (esperar `idle in transaction` bajo y sin crecer; si hay hilos esperando, subir `HIKARI_MAX_POOL_SIZE`).
- Comparar el p95 de `sales_create` con y sin reportes concurrentes.
- Con los resultados, reemplazar las estimaciones de `docs/_deployment.md` ("Capacidad y límites") por números medidos.

## Alternativa con JMeter

`pos-load.jmx` simula sesiones de caja: cada usuario inicia sesión una vez y luego consulta productos y crea ventas con claves de idempotencia únicas. Usa cuentas de tiendas **de prueba**, productos activos con stock abundante y una base de datos desechable. No mide la capacidad del VPS si se ejecuta contra la máquina local. La carga se genera desde otra máquina para no consumir los recursos del servidor medido.

1. Instala [Apache JMeter](https://jmeter.apache.org/download_jmeter.cgi) y Java 17 o posterior.
2. Crea fuera del repositorio un CSV UTF-8 sin encabezado con filas `usuario,clave` (sin comas dentro de esos campos). Prepara al menos tantas cuentas como sesiones concurrentes; una cuenta por tienda permite probar aislamiento y distribución. `USERS` representa sesiones, no solicitudes por segundo. No publiques ni incluyas ese CSV en los resultados.
3. Desde `backend/loadtest`, ejecuta en modo no gráfico (PowerShell):

```powershell
$jmeter = 'C:\ruta\apache-jmeter-5.6.3\bin\ApacheJMeter.jar'
$accounts = 'C:\ruta\privada\usuarios-prueba.csv'
& java -jar $jmeter -n -t .\pos-load.jmx -l C:\ruta\resultados\resultado.jtl -e -o C:\ruta\resultados\reporte `
  "-JUSERS_CSV=$accounts" -JHOST=localhost -JPORT=8080 -JPROTOCOL=http `
  -JUSERS=10 -JRAMP_SECONDS=60 -JLOOPS=100 -JTHINK_MS=1000
```

`HOST`, `PORT` y `PROTOCOL` deben señalar **solo** un entorno autorizado. El directorio de `-o` no debe existir antes de la corrida. Empieza con 1 usuario y 1 iteración, luego incrementa usuarios de forma escalonada. Cada iteración realiza una consulta y una venta; el inicio de sesión ocurre solo una vez por usuario. Este plan no carga reportes; el script k6 anterior cubre ese flujo. Revisa errores HTTP/negocio, throughput, p95/p99 de `sales_create`, CPU/RAM, pool de conexiones y stock final. Un timeout no prueba que una venta no se haya confirmado: comprueba las ventas en la base de datos. El límite operativo se alcanza cuando la latencia o los errores superan el objetivo acordado de forma sostenida, no por un pico aislado de CPU. Los archivos JTL y el reporte pueden contener datos del entorno: guárdalos fuera del repositorio para pruebas reales.
