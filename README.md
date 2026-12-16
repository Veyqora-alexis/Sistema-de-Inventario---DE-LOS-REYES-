# De los Reyes ERP

Sistema de inventario, ventas y servicio técnico automotriz (Peugeot, Citroën y Renault) para **Repuestos De los Reyes**. Se distribuye como **aplicación de escritorio para Windows que funciona sin Internet**, con base de datos local y copias de seguridad automáticas.

## Funcionalidades

- Inicio de sesión con JWT, usuarios y roles
- Productos, categorías y fotos de productos
- Inventario y movimientos de stock (entradas, salidas y ajustes)
- Ventas y boletas, con envío por correo
- Clientes y vehículos
- Dashboard y reportes
- Auditoría de acciones
- Respaldos automáticos al abrir y cerrar la app, y restauración desde el menú

## Tecnologías

| Componente | Tecnología |
|---|---|
| Backend (`inventario/`) | Java 17, Spring Boot 3.2, Spring Security + JWT, JPA/Hibernate, Flyway |
| Frontend (`Frontend-DelosReyes-main/`) | React 18, Vite, TypeScript, Tailwind CSS 4, Zustand, React Query |
| Base de datos | PostgreSQL 16 (portable en la app de escritorio, Docker en desarrollo) |
| Escritorio (`desktop/`) | Electron 33, instalador NSIS con electron-builder |

## Estructura

```
inventario/                 API REST Spring Boot (/api/v1)
Frontend-DelosReyes-main/   Interfaz web React + Vite (con guías en docs/)
desktop/                    App Electron que levanta PostgreSQL, backend e interfaz
ENTREGA.md                  Documento de entrega: arquitectura, instalación y respaldos
verificar.ps1               Compila y prueba todo el proyecto
```

## Desarrollo rápido

```powershell
# Base de datos de desarrollo: copiar inventario\.env.example a inventario\.env y poner contraseñas
cd inventario; docker compose up -d
# Copiar config\erp-local.properties.example a config\erp-local.properties y completar los secretos
.\mvnw.cmd spring-boot:run          # API en http://localhost:8080/api/v1

cd ..\Frontend-DelosReyes-main
npm install; npm run dev            # http://localhost:3000
```

Para generar el instalador de Windows y conocer todos los detalles, consulta [ENTREGA.md](ENTREGA.md).
