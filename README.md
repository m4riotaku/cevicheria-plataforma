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
| `JWT_ACCESS_MINUTES` | Duración de la sesión del personal en minutos (480 por defecto). El superadministrador usa 30. |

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

### Consultas de documentos y aceptación de términos

Caja consulta DNI y RUC mediante APIsPerú. Configure `APISPERU_TOKEN` en el entorno del proceso Java y reinicie el servicio. La consulta requiere el permiso de facturación de la sucursal y permite continuar con ingreso manual cuando el proveedor no responde.

La misma clave sirve para dos consultas más: `GET /document-lookup/company?number=` (RUC, solo el superadministrador, al registrar una cevichería) y `GET /document-lookup/person?businessId=&number=` (DNI, solo el dueño, al registrar personal). Si la consulta falla, los datos se escriben a mano. `APISPERU_URL` permite usar otra dirección en las pruebas.

Antes de desplegar esta versión, ejecute [la migración de aceptación de términos](sql/20261204_operacion.sql) en la base de la plataforma. Cada usuario registra la versión aceptada una vez.

### Fotos de platos

`POST /menu/photos?businessId=&branchId=` recibe la imagen en el cuerpo (JPG, PNG o WebP, hasta 2 MB) y devuelve su dirección, que se guarda en el plato; también se acepta una dirección `https://` externa. Los archivos quedan en `PHOTOS_DIR` (por defecto, `cevichavo-fotos` en la carpeta del usuario que ejecuta Java). Inclúyala en las copias de seguridad: no está en la base de datos.

### IGV de las ventas

El precio de la carta incluye el IGV y el sistema lo separa según la ubicación de los locales y la tasa que declara el negocio. Antes de desplegar, ejecute [la migración del IGV](sql/20261210_igv.sql). Solo crea las tablas que falten. Las tasas están en `SalesTax` y las zonas exoneradas en `AmazonZone`.

### Despliegue en cPanel

La rama de despliegue es `development`. El webhook verifica la firma de GitHub y llama a `/home/cevicherias/private/deploy.sh`. cPanel utiliza esa misma entrada. Instale `scripts/deploy-entrypoint.sh` como el script privado, conservando antes una copia del anterior. Esa entrada actualiza `development` con avance rápido y ejecuta `scripts/deploy-vps.sh`. El arranque se realiza mediante `/home/cevicherias/start.sh`, que carga `/home/cevicherias/private/application.yaml`.

Antes de instalar esta versión, aplique `sql/20261204_operacion.sql` en la base del servidor. Guarde `APISPERU_TOKEN=valor` en `/home/cevicherias/private/apisperu.env`, con permisos `600`. Instale el `webhook.php` actualizado en la ubicación configurada en GitHub. El script privado anterior descargaba `main`, copiaba la configuración privada al código y arrancaba con Maven. El nuevo utiliza el JAR y la configuración externa del `start.sh` existente.

El despliegue ejecuta las pruebas, conserva el JAR anterior y comprueba que la ruta protegida de autenticación responda. Después deben verificarse el login y una venta completa. El commit desplegado queda registrado en `/home/cevicherias/private/deployed-backend.commit`. Si falla el arranque, se restaura el JAR anterior.
