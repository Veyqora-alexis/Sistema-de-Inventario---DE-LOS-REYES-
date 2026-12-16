# De los Reyes ERP — Documento de entrega

Sistema de inventario, ventas y servicio técnico automotriz (Peugeot, Citroën y
Renault) como **aplicación de escritorio para Windows que funciona sin Internet**.

---

## 1. Arquitectura final

```
┌──────────────── App de escritorio (Electron) ────────────────┐
│  Ventana  ──►  http://127.0.0.1:5180   (servidor local de la interfaz)
│                    ├─ /            → interfaz React (build de Vite)
│                    └─ /api/**      → reenvío al backend
│  Backend Spring Boot (JRE 17 incluido)  127.0.0.1:18080 /api/v1
│  PostgreSQL 16 portable                 127.0.0.1:54329
└───────────────────────────────────────────────────────────────┘
Datos: %LOCALAPPDATA%\DeLosReyesERP\   (fuera de la carpeta del programa)
```

- Al abrir la app: PostgreSQL → respaldo automático (si el último tiene > 20 h) → backend → ventana.
- Al cerrar: backend → **respaldo de cierre** → PostgreSQL se detiene ordenadamente.
- Nada escucha en la red salvo que se active el *modo red local* (ver §7).
- La única función que necesita Internet es **enviar boletas o enlaces de recuperación por correo**; si no hay conexión, se informa al usuario y todo lo demás sigue funcionando.

| Componente | Tecnología |
|---|---|
| Backend | Java 17, Spring Boot 3.2.4, Spring Security + JWT, JPA/Hibernate, Flyway (V1–V8) |
| Frontend | React 18, Vite 6, TypeScript 5, Tailwind 4, Zustand, React Query |
| Base de datos | PostgreSQL 16 (portable, sin Docker ni servicio de Windows) |
| Escritorio | Electron 33, instalador NSIS (electron-builder) |

---

## 2. Desarrollo (PC del programador)

```powershell
# Base de datos de desarrollo (Docker)
cd inventario; docker compose up -d
# Secretos locales: copiar config\erp-local.properties.example → config\erp-local.properties
#   (ya se generó uno con un JWT_SECRET aleatorio; NO se versiona)
.\mvnw.cmd spring-boot:run            # API en http://localhost:8080/api/v1

cd ..\Frontend-DelosReyes-main
npm install; npm run dev              # http://localhost:3000
```

Verificación completa (compila y prueba todo): `.\verificar.ps1`

---

## 3. Generar el instalador

Requisitos en la PC de desarrollo (solo para construir, con Internet):
JDK 17+ (con `JAVA_HOME`), Node.js 20+ y el **zip de binarios de PostgreSQL 16
para Windows x64** (https://www.enterprisedb.com/download-postgresql-binaries).

```powershell
cd desktop\scripts
.\preparar-recursos.ps1 -PgZip C:\Descargas\postgresql-16.x-windows-x64-binaries.zip -Instalador
```

Resultado: `desktop\dist\DeLosReyesERP-Setup-1.0.0.exe`. El script compila y prueba
backend y frontend, crea un Java recortado (jlink), extrae PostgreSQL y empaqueta.
Para probar sin instalar: `cd desktop; npm start`.

---

## 4. Instalación y primer inicio en la PC del cliente (sin Internet)

1. Ejecutar `DeLosReyesERP-Setup-1.0.0.exe`. Sin firma de código, Windows muestra
   SmartScreen: **Más información → Ejecutar de todas formas**. No requiere administrador.
2. Abrir **De los Reyes ERP** (acceso directo del escritorio).
   El primer inicio tarda un poco más: crea la base de datos y sus tablas.
3. Iniciar sesión con `admin@delosreyes.com` y la contraseña inicial (se entrega aparte; usuario inicial de la
   migración V1) y **cambiar la contraseña de inmediato** en Configuración.
4. Crear los usuarios trabajadores en **Usuarios**.

### Traer los datos actuales (Docker) a la app de escritorio

```powershell
cd desktop\scripts
.\migrar-desde-docker.ps1        # crea en el Escritorio respaldo-erp-desde-docker-<fecha>\
```
Luego en la app: **Archivo → Restaurar copia de seguridad…** → elegir el
`base-de-datos.dump` de esa carpeta. Se cargan la base y las imágenes; al
iniciar, el backend aplica las migraciones nuevas (V5–V8) automáticamente.
No modifica ni borra nada en Docker.

---

## 5. Dónde están los datos

`%LOCALAPPDATA%\DeLosReyesERP\` (Archivo → Abrir carpeta de datos)

| Carpeta | Contenido |
|---|---|
| `pgdata\` | Base de datos PostgreSQL (**no copiar con la app abierta**) |
| `data\uploads\` | Fotos de productos y avatares |
| `backups\` | Copias de seguridad |
| `logs\` | Registros: `desktop.log`, `backend.log`, `postgresql.log` |
| `config\settings.json` | Puertos, modo red local, nº de respaldos a conservar |
| `config\secrets.json` | Contraseña de BD y secreto JWT, generados al azar y cifrados con DPAPI de Windows |

Desinstalar la app **no borra** esta carpeta.

---

## 6. Copias de seguridad y restauración

- **Automáticas:** al abrir (si la última tiene más de 20 h) y al cerrar la app.
  Se conservan las últimas 30 (`keepBackups` en `settings.json`).
- **Manual:** Archivo → Crear copia de seguridad ahora.
- Cada copia es una carpeta `backups\AAAA-MM-DD_HHMMSS_<tipo>\` con
  `base-de-datos.dump` (pg_dump), `uploads\` e `info.json`. Una copia interrumpida
  (p. ej. por un corte de luz) nunca aparece como válida.
- **Recomendación:** copiar la carpeta `backups` a un USB o disco externo una vez por semana.
- **Restaurar:** Archivo → Restaurar copia de seguridad… → `base-de-datos.dump`.
  Antes de restaurar se guarda automáticamente una copia `antes-de-restaurar`.
  Las imágenes anteriores se conservan en `data\uploads_antes_de_restaurar_<fecha>`.
- **Equipo nuevo:** instalar la app, abrirla una vez, y restaurar la última copia.

---

## 7. Varias PCs en la red local (opcional)

En la PC servidor, editar `config\settings.json` → `"lanMode": true`, reabrir la app
y permitir el puerto **5180** (TCP, red privada) en el Firewall de Windows. Las
demás PCs abren `http://<IP-del-servidor>:5180` en su navegador. El backend y la
base de datos siguen escuchando solo en el servidor (127.0.0.1). Las ventas
simultáneas son seguras: el stock se bloquea por fila mientras se descuenta.

---

## 8. Solución de problemas

| Síntoma | Causa / solución |
|---|---|
| "Los puertos … están ocupados" | Otro programa usa 18080 o 5180: cambiar `backendPort`/`uiPort` en `settings.json` |
| "No se pudo iniciar" al abrir | Revisar `logs\desktop.log` y `logs\backend.log` (Ayuda → Abrir registros) |
| La app no responde tras un apagón | Cerrar y volver a abrir: PostgreSQL se recupera solo (WAL) |
| "La carpeta de datos … no está vacía" | `pgdata` dañado o ajeno: moverlo (no borrarlo) y restaurar la última copia |
| No llega el correo de recuperación | Sin Internet no se envía: un ADMIN asigna una contraseña en Usuarios (ícono 🔒) |
| No se envía la boleta por correo | Requiere Internet y `RESEND_API_KEY`; descargar o imprimir el PDF |
| Se perdió `secrets.json` | No se puede abrir la BD existente: reinstalar en carpeta de datos nueva y restaurar la última copia |

---

## 9. Correcciones realizadas (resumen)

**Seguridad:** se eliminaron `/auth/encode` y `/auth/debug-password`; un refresh
token ya no sirve como access token; un usuario suspendido pierde acceso al
instante; sesión sin token → 401 (antes 403, impedía renovar la sesión); refresh
token en cookie HttpOnly; sin secretos por defecto en el código; errores 500 ya
no exponen mensajes SQL; CORS configurable.

**Datos e integridad:** cancelar una venta ya no suma el stock dos veces ni falla
(antes siempre daba error 500); número de venta desde una secuencia de BD (antes
se repetía al reiniciar); bloqueo de fila al mover stock (sin sobreventa con varias
PCs); **IGV incluido en el precio**, igual que el punto de venta (antes se sumaba
18 % encima); descuentos acotados; el stock inicial queda en el kardex; código de
producto reutilizable tras eliminarlo; no se puede quitar el rol al último ADMIN.

**Funciones que el frontend esperaba y faltaban:** guías de entrada con proveedor
y factura (PB10), motivo obligatorio en salidas (PB11; antes toda salida daba 400),
inventario valorizado JSON/Excel/PDF (PB14), recuperación de contraseña por
correo, asignación de contraseña por ADMIN, cambio de estado de usuario (daba 400).

**Offline:** sin Google Fonts; sin dependencia de Docker; datos fuera de la
carpeta de instalación; respaldo/restauración integrados.

Migraciones nuevas (solo agregan, no borran datos): V5 secuencia de ventas,
V6 guías de entrada y motivo de salida, V7 códigos de recuperación, V8 código de
producto único entre activos.

---

## 10. Pruebas

| Prueba | Dónde | Estado al entregar |
|---|---|---|
| TypeScript estricto del frontend (`tsc --noEmit`) | Entorno de revisión | ✅ 0 errores |
| ESLint del frontend (`--max-warnings 0`) | Entorno de revisión | ✅ 0 errores/avisos |
| App de escritorio: 11 pruebas (servidor local, proxy y cookie, rutas SPA, `../`, secretos cifrados, respaldos y rotación) | Entorno de revisión | ✅ 11/11 |
| Sintaxis de los 109 archivos Java, incluidas las pruebas nuevas (parser de `javac`) | Entorno de revisión | ✅ sin errores de sintaxis |
| Backend: compilación y pruebas unitarias nuevas (ventas/IGV, stock, guías, ajustes, JWT, inventario valorizado, numeración) | `.\verificar.ps1` | ⏳ ejecutar en la PC de desarrollo |
| Frontend: Vitest (incluye 2 pruebas nuevas de restauración de sesión) y build | `.\verificar.ps1` | ⏳ ejecutar en la PC de desarrollo |
| Instalación limpia sin Internet, reinicio de Windows, respaldo y restauración | PC Windows de prueba | ⏳ lista de verificación §11 |

---

## 11. Lista de verificación de aceptación (PC Windows limpia, sin Internet)

1. Desconectar la red. Instalar con el `.exe`. Abrir la app → aparece el login.
2. Ingresar como admin, cambiar la contraseña, crear un usuario WORKER.
3. Crear categoría y producto con stock inicial 10 → el kardex muestra "Stock inicial".
4. Registrar una guía de entrada (2 productos) → stock y número GE-… correctos.
5. Venta de 2 unidades → total en caja = total registrado; IGV "incluido" en la boleta PDF.
6. Intentar vender más que el stock → mensaje "Stock insuficiente".
7. Cancelar la venta → el stock vuelve exactamente al valor anterior.
8. Salida manual sin motivo → no se permite; con motivo → se registra.
9. WORKER: no ve Usuarios; un endpoint de ADMIN responde "No tiene permisos".
10. Suspender al WORKER con su sesión abierta → su siguiente acción lo saca.
11. Cerrar la app, **reiniciar Windows**, abrir → los datos siguen ahí; se cerró y abrió sin errores.
12. Archivo → Crear copia → borrar un producto → Restaurar la copia → el producto vuelve.
13. Inventario valorizado del mes → Excel y PDF se descargan.

---

## 12. Limitaciones conocidas

- El instalador **no está firmado** (SmartScreen avisa la primera vez). Para quitar
  el aviso se necesita un certificado de firma de código.
- Envío de boletas y recuperación por correo **requieren Internet** (Resend).
- La renovación de sesión por cookie requiere abrir la interfaz desde el mismo
  servidor (app de escritorio o `http://<servidor>:5180`), no desde otra URL.
- Ventas registradas **antes** de esta versión guardan el IGV sumado; la boleta
  las rotula "IGV (18%)" y a las nuevas "IGV (18%) incluido". Sus importes no se modifican.
- Las salidas manuales antiguas no tienen motivo (no se inventó uno).
- El backend se detiene de forma inmediata al cerrar; la integridad la garantizan
  las transacciones de PostgreSQL (una operación se guarda completa o no se guarda).
