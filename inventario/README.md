# De los Reyes — Accesorios y Repuestos ERP

Sistema ERP automotriz completo para gestión de repuestos y accesorios.
Especializado en **Peugeot**, **Citroën** y **Renault**.

---

## Stack tecnológico

| Capa            | Tecnología                    |
|-----------------|-------------------------------|
| Lenguaje        | Java 17                       |
| Framework       | Spring Boot 3.2               |
| Seguridad       | Spring Security + JWT (JJWT)  |
| Base de datos   | PostgreSQL 16                 |
| ORM             | Spring Data JPA / Hibernate   |
| Migraciones     | Flyway                        |
| Mapeo de objetos| MapStruct                     |
| Caché           | Spring Cache (Simple)         |
| Documentación   | SpringDoc OpenAPI / Swagger   |
| Reportes Excel  | Apache POI                    |
| Reportes PDF    | iText 5                       |
| Contenerización | Docker + Docker Compose       |

---

## Arquitectura

```
Monolito Modular — Package by Feature
src/main/java/com/delosreyes/
├── config/              → SecurityConfig, OpenApiConfig, JwtProperties
├── security/            → JwtService, JwtAuthenticationFilter, UserDetailsServiceImpl
├── shared/
│   ├── exceptions/      → GlobalExceptionHandler + excepciones personalizadas
│   ├── responses/       → ApiResponse<T>, PagedResponse<T>
│   ├── constants/       → AppConstants
│   └── utils/           → SaleNumberGenerator
└── modules/
    ├── auth/            → Login, logout, refresh, cambio de contraseña
    ├── users/           → CRUD de usuarios (solo ADMIN)
    ├── roles/           → Consulta de roles
    ├── categories/      → CRUD de categorías de productos
    ├── vehicles/        → Vehículos compatibles (Peugeot, Citroën, Renault)
    ├── products/        → CRUD completo + soft delete + compatibilidad
    ├── inventory/       → Entradas, salidas, ajustes de stock
    ├── movements/       → Historial de movimientos de inventario
    ├── sales/           → Registro de ventas + descuento automático de stock
    ├── customers/       → CRUD de clientes
    ├── dashboard/       → Métricas, totales, top productos, alertas
    ├── reports/         → Reportes JSON / Excel / PDF
    └── audit/           → Trazabilidad de todas las acciones
```

---

## Requisitos previos

- JDK 17 o superior
- Maven 3.9+ (o el wrapper `mvnw` incluido)
- PostgreSQL 16 (Docker en desarrollo; la app de escritorio trae el suyo)

---

## Inicio rápido

### 1. Clonar y configurar

```bash
git clone <repositorio>
cd delosreyes
```

### 2. Levantar PostgreSQL

```bash
docker compose up -d
```

### 3. Configurar secretos locales

Copiar `config/erp-local.properties.example` a `config/erp-local.properties`
y completar `JWT_SECRET` (mínimo 32 caracteres aleatorios) y `DB_PASSWORD`.
Ese archivo NO se versiona. Sin `JWT_SECRET` la aplicación no arranca (a propósito).

### 4. Ejecutar la aplicación

```bash
./mvnw spring-boot:run
```

La API estará disponible en: `http://localhost:8080/api/v1`

### 5. Acceder a Swagger

`http://localhost:8080/api/v1/swagger-ui.html`

---

## Variables de entorno

| Variable | Uso |
|---|---|
| `JWT_SECRET` | **Obligatoria.** Secreto de firma JWT (≥ 32 caracteres) |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Conexión a PostgreSQL (`DB_PASSWORD` obligatoria) |
| `DLR_DATA_DIR` | Carpeta de datos (imágenes en `uploads/`, `logs/`). Por defecto la del backend |
| `CORS_ORIGINS` | Orígenes permitidos, separados por coma |
| `FRONTEND_URL` | URL del frontend (enlace de recuperación de contraseña) |
| `SWAGGER_ENABLED` | `false` para ocultar Swagger |
| `RESEND_API_KEY`, `TEST_EMAIL_RECIPIENT` | Opcional: envío de boletas y recuperación por correo (requiere Internet) |

La app de escritorio define todas estas variables automáticamente (ver `../ENTREGA.md`).

---

## Usuario inicial

La migración V1 crea el usuario `admin@delosreyes.com` (rol ADMIN) con una
contraseña inicial conocida. **Cámbiela en el primer inicio de sesión**
(Configuración → Contraseña).

---

## Endpoints principales

### Autenticación

```
POST   /auth/login              → Iniciar sesión
POST   /auth/refresh            → Renovar access token
POST   /auth/logout             → Cerrar sesión
POST   /auth/change-password    → Cambiar contraseña
POST   /auth/forgot-password    → Solicitar recuperación
```

### Productos

```
GET    /products                → Listar (filtros: search, categoryId, status)
GET    /products/{id}           → Por ID
GET    /products/code/{code}    → Por código (búsqueda rápida en caja)
GET    /products/low-stock      → Con stock bajo
GET    /products/vehicle/{id}   → Compatibles con un vehículo
POST   /products                → Crear
PUT    /products/{id}           → Actualizar
DELETE /products/{id}           → Eliminar soft (solo ADMIN)
```

### Inventario

```
POST   /inventory/entry                  → Entrada de mercadería
POST   /inventory/exit                   → Salida manual
POST   /inventory/adjustment             → Ajuste de stock (solo ADMIN)
GET    /inventory/movements              → Historial de movimientos
GET    /inventory/movements/product/{id} → Por producto
GET    /inventory/movements/recent       → Últimos movimientos
```

### Ventas

```
POST   /sales                   → Registrar venta (descuenta stock automáticamente)
GET    /sales                   → Historial de ventas
GET    /sales/{id}              → Por ID
GET    /sales/number/{number}   → Por número de venta
GET    /sales/recent            → Últimas ventas
POST   /sales/{id}/cancel       → Cancelar venta (solo ADMIN)
```

### Dashboard

```
GET    /dashboard               → Datos completos del panel
GET    /dashboard/summary       → Resumen (cacheado)
GET    /dashboard/top-products  → Productos más vendidos
GET    /dashboard/low-stock     → Alertas de stock
GET    /dashboard/recent-sales  → Últimas ventas
GET    /dashboard/worker-activity → Actividad de trabajadores
```

### Reportes (solo ADMIN)

```
GET    /reports/sales/daily             → Ventas diarias (JSON)
GET    /reports/sales/daily/excel       → Descarga Excel
GET    /reports/sales/daily/pdf         → Descarga PDF
GET    /reports/sales/top-products      → Top productos
GET    /reports/inventory/low-stock     → Stock bajo (JSON)
GET    /reports/inventory/low-stock/excel → Descarga Excel
```

### Auditoría (solo ADMIN)

```
GET    /audit                    → Todos los registros
GET    /audit/user/{id}          → Por usuario
GET    /audit/module/{modulo}    → Por módulo
GET    /audit/date-range         → Por rango de fechas
```

---

## Formato de respuesta estándar

Todos los endpoints retornan:

```json
{
  "success": true,
  "message": "Operación exitosa",
  "data": { },
  "errors": [],
  "timestamp": "2024-01-15T10:30:00"
}
```

---

## Flujo de venta (React → API)

```
1. POST /auth/login
   → Obtener accessToken

2. GET /customers/document/12345678
   → Buscar cliente por DNI (opcional)

3. GET /products/code/PRD-001
   → Buscar producto por código (escáner o manual)

4. POST /sales
   Body: {
     "customerId": 1,
     "paymentMethod": "CASH",
     "items": [
       { "productId": 1, "quantity": 2, "discount": 0 }
     ]
   }
   → Stock se descuenta automáticamente
   → Movimiento SALE registrado
   → Auditoría registrada

5. GET /sales/{id}
   → Obtener ticket para imprimir
```

---

## Roles y permisos

| Operación              | ADMIN | WORKER |
|------------------------|:-----:|:------:|
| Gestionar usuarios     | ✅    | ❌     |
| Crear/editar productos | ✅    | ✅     |
| Eliminar productos     | ✅    | ❌     |
| Registrar ventas       | ✅    | ✅     |
| Cancelar ventas        | ✅    | ❌     |
| Ajustar inventario     | ✅    | ❌     |
| Ver reportes           | ✅    | ❌     |
| Ver auditoría          | ✅    | ❌     |
| Ver dashboard          | ✅    | ✅     |

---

## Escalabilidad futura

El sistema está diseñado para escalar:

- **Múltiples sucursales**: Agregar campo `branchId` a User, Product, Sale.
- **Notificaciones**: Módulo `notifications/` con WebSocket o email para alertas de stock bajo.
- **Facturación electrónica**: Módulo `invoicing/` que consume API SUNAT.
- **App móvil**: La API REST es consumible desde React Native sin cambios.
- **Microservicios**: Los módulos `auth`, `sales`, `inventory` están desacoplados
  y pueden extraerse como microservicios independientes sin romper el resto.

---

## Ejecutar tests

```bash
./mvnw test
```

---

*Desarrollado con Java 21 + Spring Boot 3.2 — Arquitectura Monolito Modular*