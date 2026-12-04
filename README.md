# Cevichavo · API de gestión para cevicherías

La API de Cevichavo gestiona las operaciones de cevicherías con uno o varios locales. Centraliza el acceso de usuarios, la carta y los precios por sucursal, las existencias, la atención de pedidos y la liquidación de ventas. Es el servicio utilizado por la [aplicación web de Cevichavo](https://github.com/m4riotaku/cevicheria-frontend).

Proyecto de Lenguaje de Programación III de la Universidad Nacional de San Martín.

## Dominios

| Dominio | Operaciones |
| --- | --- |
| Organización y acceso | Negocios, locales, cuentas, membresías, roles y permisos. |
| Carta y abastecimiento | Productos, recetas, promociones, proveedores, compras, almacenes, lotes y movimientos de inventario. |
| Atención | Clientes, reservas, mesas, pedidos, comandas de cocina y delivery. |
| Caja y facturación | Turnos, cuentas por pedido, cobros, pagos y comprobantes. La integración tributaria depende de la configuración del emisor y del proveedor. |

## Arquitectura y configuración

Servicio REST desarrollado en Java 21 con Spring Boot y persistencia en MySQL. Las rutas se publican bajo `/api`. La autenticación utiliza JWT y los permisos de operación se evalúan según la cuenta, el negocio y el local.

| Variable | Uso |
| --- | --- |
| `DB_URL` | URL JDBC de la base de datos. |
| `DB_USERNAME` y `DB_PASSWORD` | Credenciales de acceso a MySQL. |
| `JWT_SECRET` | Secreto utilizado para la firma de tokens. |

El puerto configurado es `2250`. Hibernate utiliza `ddl-auto: none`, por lo que el esquema de base de datos debe estar aprovisionado antes de iniciar el servicio. Los secretos se suministran mediante el entorno.

## Compilación

El proyecto incluye Maven Wrapper. En Windows, `./mvnw.cmd clean package` genera el artefacto en `target/` y `./mvnw.cmd spring-boot:run` inicia la aplicación con la configuración del entorno. En sistemas Unix se utiliza `./mvnw`.

## Equipo

| Integrante | Participación |
| --- | --- |
| [m4riotaku](https://github.com/m4riotaku) | Creador del proyecto |
| [turinovi](https://github.com/turinovi) | Colaborador |
| [MarcoGZRo](https://github.com/MarcoGZRo) | Colaborador |
| [KEV1Npkrl](https://github.com/KEV1Npkrl) | Colaborador |
| [v0oidzx](https://github.com/v0oidzx) | Pruebas |
