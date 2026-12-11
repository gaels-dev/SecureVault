# SecureVault Core (servidor)

Core es el servidor de SecureVault. Recibe del Proxy los mensajes autenticados con HMAC-SHA256, aplica las reglas de negocio y de seguridad, y es el único componente que se conecta a MySQL.

Responsabilidades:

- Login con contraseña (PBKDF2) y MFA por correo, sesiones con token y bloqueo de cuentas.
- Registro de órdenes firmadas por el Operador (SHA256withRSA), con idempotencia por `idSolicitud`.
- Cifrado en reposo con AES-256-GCM de montos, beneficiarios, descripciones y documentos.
- Aprobación o rechazo por el Supervisor con MFA y firma digital (no repudio).
- Bitácora encadenada con SHA-256 y auditoría criptográfica para el Oficial de Seguridad.
- Registro de los eventos de seguridad que reporta el Proxy.

## Requisitos

| Componente | Versión |
|---|---|
| JDK | 8 |
| Maven | 3.x (el que trae NetBeans sirve) |
| MySQL | 8.0 con SSL habilitado |
| NetBeans | 12 o superior (opcional) |

## 1. Base de datos

Ejecuta los scripts de `bd/` como `root` en MySQL Workbench, **en este orden**:

1. `01_crear_bd.sql`: crea la base `securevault`, las tablas y los roles.
2. `03_crear_usuario_bd.sql`: crea el usuario `securevault_app` con permisos mínimos y `REQUIRE SSL`. Antes de ejecutarlo, cambia `CAMBIAR_ANTES_DE_EJECUTAR` por una contraseña propia y no guardes el archivo con ella.
3. `02_insertar_usuarios.sql`: inserta los usuarios iniciales con su hash de contraseña y su llave pública.

El usuario de la aplicación no tiene `UPDATE` ni `DELETE` sobre `bitacora_seguridad` ni sobre `documentos`: el Core solo puede agregar registros.

### Generar usuarios y llaves nuevos (opcional)

`GeneradorUsuariosIniciales [directorio-nuevo-de-salida]` genera un nuevo `02_insertar_usuarios.sql` y el archivo `cliente.properties` con las llaves privadas cifradas. Ese directorio va en `local/`, que está en `.gitignore`. Nunca se sube.

## 2. Configuración

Copia `servidor.properties.ejemplo` a `servidor.properties` (está en `.gitignore`) y ajústalo:

| Propiedad | Valor por defecto | Uso |
|---|---|---|
| `servidor.host` | `127.0.0.1` | Dirección donde escucha Core |
| `servidor.puerto` | `5051` | Debe coincidir con `core.puerto` del Proxy |
| `servidor.hilos` | `10` | Peticiones atendidas al mismo tiempo (1 a 100) |
| `bd.url` | | URL JDBC con `sslMode=REQUIRED` |
| `bd.usuario` | | `securevault_app` |
| `correo.remitente` | | Cuenta que envía los códigos MFA |

Se recomienda dejar Core en `127.0.0.1` y en la misma computadora que el Proxy: el canal Proxy↔Core está autenticado con HMAC, pero no cifrado con TLS.

### Variables de entorno (secretos)

Los secretos no van en el código ni en el repositorio. Core no arranca si falta alguna:

| Variable | Contenido |
|---|---|
| `SECUREVAULT_ACCESS_KEY_ID` | Identificador del Proxy. Igual que en el Proxy |
| `SECUREVAULT_PSK_BASE64` | Llave HMAC compartida con el Proxy, 32 bytes en Base64. Igual que en el Proxy |
| `SECUREVAULT_BD_CONTRASENA` | Contraseña de `securevault_app` |
| `SECUREVAULT_TOKEN_SECRETO_BASE64` | Secreto para firmar los tokens de sesión. Distinto de la PSK |
| `SECUREVAULT_CORREO_CONTRASENA` | Contraseña de aplicación del correo remitente |
| `SECUREVAULT_LLAVE_MAESTRA_BASE64` | Llave AES-256 (32 bytes en Base64) para el cifrado en reposo |

Para generar un valor de 32 bytes en Base64 en PowerShell:

```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

Si se pierde la llave maestra, las órdenes y documentos ya guardados no se pueden descifrar.

## 3. Ejecución

### Desde NetBeans

1. Clic derecho en `securevault-core` → **Build with Dependencies**. No compiles el proyecto padre si tu JDK no trae JavaFX: el módulo del cliente lo necesita.
2. **Properties → Run**:
   - Main Class: `mx.uv.securevault.core.SecurevaultCore`
   - Arguments: `servidor.properties`
   - Working Directory: la carpeta `securevault-core`
3. **Properties → Actions → Run project**: agrega las 6 variables como `Env.NOMBRE=valor`. NetBeans las guarda en `nbactions.xml`, que está en `.gitignore`.
4. **Run**. Debe mostrar `Conexión a BD correcta` y `Core escuchando en 127.0.0.1:5051`.

### Orden de arranque

MySQL → Core → Proxy → Cliente.

### Dos computadoras

Proxy, Core y MySQL van en la PC servidora y el Cliente en la otra:

- Core se queda en `127.0.0.1:5051`.
- En `proxy.properties`, `proxy.escucha.host` lleva la IP de LAN de la PC servidora.
- En el firewall de la PC servidora se abre solo el puerto **5050** (el del Proxy). El 5051 y el 3306 no se abren.

## 4. Probadores de consola

Sirven para probar Core sin la interfaz gráfica. Se corren con Core en marcha, desde la carpeta del proyecto padre, en una terminal con las variables `SECUREVAULT_ACCESS_KEY_ID` y `SECUREVAULT_PSK_BASE64` definidas:

```powershell
$env:JAVA_HOME = "C:\Program Files\Zulu\zulu-8"
& "C:\Program Files\Apache NetBeans\java\maven\bin\mvn.cmd" -q -pl securevault-core exec:java "-Dexec.mainClass=mx.uv.securevault.core.herramientas.ProbadorOrden" "-Dexec.args=RUTA\cliente.properties"
```

| Probador | Qué prueba |
|---|---|
| `ProbadorLogin` | Login, MFA y logout |
| `ProbadorOrden` | Registro de una orden firmada, idempotencia, firma alterada, permisos, listado, detalle y descarga |
| `ProbadorDecision` | Aprobación con MFA y firma, no repudio (payload alterado), orden ya resuelta, bitácora y auditoría |

## 5. Acciones que atiende Core

| Acción | Rol |
|---|---|
| `PING`, `LOGIN`, `VERIFICAR_MFA`, `LOGOUT` | Cualquiera |
| `REGISTRAR_ORDEN` | Operador |
| `LISTAR_ORDENES`, `DETALLE_ORDEN`, `DESCARGAR_DOCUMENTO` | Supervisor |
| `SOLICITAR_MFA_OPERACION`, `APROBAR_ORDEN`, `RECHAZAR_ORDEN` | Supervisor |
| `CONSULTAR_BITACORA`, `EJECUTAR_AUDITORIA` | Oficial de Seguridad |
| `EVENTO_SEGURIDAD` | Solo el Proxy (HMAC). Tipos permitidos: `PING_DE_LA_MUERTE`, `EXCESO_PETICIONES`, `TRAMA_INVALIDA`, `CANAL_INVALIDO` |

## 6. Problemas comunes

| Síntoma | Causa |
|---|---|
| `connect timed out` | Core no está corriendo o escucha en otro puerto (revisa `servidor.puerto`) |
| `EOFException` en un probador | El Access Key ID o la PSK de la terminal no coinciden con los de Core |
| `La fecha de la orden no es actual` | El reloj de la PC está desfasado más de 10 minutos (las fechas van en UTC) |
| `Falta la variable de entorno: ...` | Falta una de las 6 variables en NetBeans |
| `package javafx... does not exist` | Se compiló el proyecto padre con un JDK sin JavaFX; compila solo `securevault-core` |
