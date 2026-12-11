# SecureVault: configuración en dos computadoras

Guía para levantar el sistema completo con el **Cliente en una computadora** y **Proxy + Core + MySQL en otra**.

| PC | Qué corre | Puertos |
|---|---|---|
| **PC servidora** | MySQL, Core (`securevault-core`) y Proxy (`securevault-consola`) | Abre a la red **solo el 5050** (Proxy). El 5051 (Core) y el 3306 (MySQL) no se abren |
| **PC cliente** | Cliente JavaFX (`securevault-cliente`) | Ninguno |

Reglas generales:
- **Ningún secreto va en el repositorio.** Contraseñas y llaves van en variables de entorno o en la carpeta `local/`. Ambas están en `.gitignore`.
- Los secretos se comparten entre integrantes **en privado** (USB o mensaje directo), nunca en el grupo.
- **No pongas la carpeta del repositorio en OneDrive, Google Drive o Dropbox si la usan dos PCs.** La sincronización corrompe la carpeta `.git`. Cada PC debe tener su propio `git clone`.

---

## Parte 1: programas (en las dos PCs)

1. **Git**.
2. **Apache NetBeans** (incluye Maven).
3. **JDK 8 con JavaFX**: Oracle JDK 8 (por ejemplo `jdk1.8.0_202`) o Azul **Zulu JDK 8 FX**.
   - NetBeans → Tools → Java Platforms → Add Platform → carpeta del JDK.
   - En cada módulo: clic derecho → Properties → Build → Compile → Java Platform → ese JDK.
4. **Solo en la PC servidora:** MySQL 8.0 y MySQL Workbench.

Clona el repositorio en cada PC y ábrelo en NetBeans (`File → Open Project → SecureVault`).

---

## Parte 2: PC servidora

### 2.1 Base de datos
En Workbench, como `root`, ejecuta los scripts de `bd/` **en este orden**:
1. `01_crear_bd.sql`
2. `03_crear_usuario_bd.sql`. **Antes de ejecutarlo**, cambia `CAMBIAR_ANTES_DE_EJECUTAR` por una contraseña nueva. **No guardes** el archivo con ese cambio. Esa contraseña es la variable `SECUREVAULT_BD_CONTRASENA`.
3. `02_insertar_usuarios.sql`

Comprueba que haya 9 usuarios:
```sql
SELECT nombre_usuario, correo FROM securevault.usuarios;
```

### 2.2 Variables de entorno (7)
Para generar un valor aleatorio de 32 bytes en Base64, en PowerShell:
```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

| Variable | Quién la usa | Valor |
|---|---|---|
| `SECUREVAULT_ACCESS_KEY_ID` | Core y Proxy | Identificador del Proxy, por ejemplo `proxy-equipo-01`. **Igual en Core y Proxy** |
| `SECUREVAULT_PSK_BASE64` | Core y Proxy | Comando de arriba. **Igual en Core y Proxy** |
| `SECUREVAULT_BD_CONTRASENA` | Core | La contraseña que pusiste en `03_crear_usuario_bd.sql` |
| `SECUREVAULT_TOKEN_SECRETO_BASE64` | Core | Comando de arriba. **Distinto** de la PSK |
| `SECUREVAULT_CORREO_CONTRASENA` | Core | Contraseña de aplicación de la cuenta de Gmail que envía los códigos |
| `SECUREVAULT_LLAVE_MAESTRA_BASE64` | Core | Comando de arriba. Cifra órdenes y documentos en la BD. **Si cambia, lo ya guardado no se puede descifrar** |
| `SECUREVAULT_PROXY_LLAVE_PASS` | Proxy | Contraseña de la llave privada del Proxy |

Hay dos formas de definirlas:
- **En NetBeans** (recomendado). Clic derecho en el módulo → Properties → Actions → Run project → Set Properties, y agrega una línea `Env.NOMBRE=valor` por variable. Se guardan en `nbactions.xml`, que está en `.gitignore`.
- **En Windows**, con `setx NOMBRE "valor"`. Después cierra y vuelve a abrir NetBeans y las terminales.

### 2.3 Configuración del Core
Copia `securevault-core/servidor.properties.ejemplo` a `securevault-core/servidor.properties` y ajústalo:
```
servidor.host=127.0.0.1
servidor.puerto=5051
servidor.hilos=10
bd.url=jdbc:mysql://localhost:3306/securevault?sslMode=REQUIRED
bd.usuario=securevault_app
correo.remitente=<correo de Gmail que envía los códigos>
```
Core se queda en `127.0.0.1` aunque el Cliente esté en otra PC: quien recibe al Cliente es el Proxy.

En NetBeans, en `securevault-core` → Properties → Run:
- **Main Class:** `mx.uv.securevault.core.SecurevaultCore`
- **Arguments:** `servidor.properties`
- **Working Directory:** la carpeta `securevault-core`

### 2.4 Llaves y configuración del Proxy
1. **Llaves.** En la raíz del repositorio deben quedar:
   - `local/proxy/proxy-privada.cifrada`
   - `local/proxy/proxy-publica.pem`

   Si no las tienes, genéralas en PowerShell desde la raíz del repositorio. El tercer comando te pide la contraseña sin mostrarla:
   ```powershell
   $env:JAVA_HOME = "<carpeta del JDK 8>"
   ```
   ```powershell
   $s = Read-Host "Contraseña de la llave del proxy" -AsSecureString; $env:SECUREVAULT_PROXY_LLAVE_PASS = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($s))
   ```
   ```powershell
   & "C:\Program Files\Apache NetBeans\java\maven\bin\mvn.cmd" -q -pl securevault-consola compile exec:java "-Dexec.mainClass=mx.uv.securevault.consola.herramientas.GeneradorLlavesProxy" "-Dexec.args=local/proxy"
   ```
   Usa la misma contraseña que pusiste en `SECUREVAULT_PROXY_LLAVE_PASS`. Al terminar, cierra esa ventana.
2. **IP de la PC servidora.** Ejecuta `ipconfig` y copia la **Dirección IPv4** del adaptador Wi-Fi o Ethernet que estás usando (por ejemplo `192.168.1.81`). No copies la de adaptadores `vEthernet`, `VirtualBox` o `WSL`, ni una que empiece con `169.254`.
3. Copia `securevault-consola/proxy.properties.ejemplo` a `local/config/proxy.properties`:
   ```
   proxy.escucha.host=<IP de la PC servidora>
   proxy.escucha.puerto=5050
   core.host=127.0.0.1
   core.puerto=5051
   proxy.llaves.carpeta=../proxy
   ```
4. En NetBeans, `securevault-consola` → Properties → Run:
   - **Main Class:** `mx.uv.securevault.consola.SecurevaultConsola`
   - **Arguments:** `../local/config/proxy.properties`

### 2.5 Firewall
1. Configuración de Windows → Red e Internet → tu red → **Perfil de red: Privada**.
2. En PowerShell **como administrador**:
   ```powershell
   New-NetFirewallRule -DisplayName "SecureVault Proxy 5050" -Direction Inbound -Protocol TCP -LocalPort 5050 -Action Allow -Profile Private
   ```
3. Al terminar la demo, quita la regla:
   ```powershell
   Remove-NetFirewallRule -DisplayName "SecureVault Proxy 5050"
   ```

---

## Parte 3: PC cliente

No necesita MySQL ni variables de entorno.

1. Crea esta estructura en la raíz del repositorio (la carpeta `local/` está en `.gitignore`):
   ```
   local/
     config/cliente.properties                ← configuración (la creas tú)
     proxy/proxy-publica.pem                  ← copia de la PC servidora (solo la PÚBLICA)
     usuarios-generados/cliente.properties    ← llaves privadas cifradas de los usuarios (copia privada)
   ```
   Hay **dos archivos `cliente.properties`** distintos. El de `config/` es la configuración; el de `usuarios-generados/` contiene las llaves de los usuarios.
2. `local/config/cliente.properties`:
   ```
   proxy.host=<IP de la PC servidora>
   proxy.puerto=5050
   proxy.llave.publica=../proxy/proxy-publica.pem
   usuario.llaves=../usuarios-generados/cliente.properties
   ```
   Las rutas son **relativas a la carpeta `local/config`**, por eso empiezan con `../`.
3. Comprueba que la llave pública sea la misma en las dos PCs. Este comando debe dar el mismo resultado en ambas:
   ```powershell
   (Get-FileHash "local\proxy\proxy-publica.pem" -Algorithm SHA256).Hash
   ```
4. **Sincroniza la hora** en las dos PCs: Configuración → Hora e idioma → **Sincronizar ahora**. El canal rechaza mensajes con más de **30 segundos** de diferencia, y el Core rechaza órdenes con más de 10 minutos.
5. En NetBeans, `securevault-cliente` → **Build with Dependencies**.

---

## Parte 4: arranque y comprobación

Orden de arranque:
1. **PC servidora:** MySQL (servicio de Windows).
2. **PC servidora:** Core → `Conexión a BD correcta. Roles: 3` y `Core escuchando en 127.0.0.1:5051`.
3. **PC servidora:** Proxy → `Proxy escuchando en <IP>:5050 → Core en 127.0.0.1:5051`.
4. **PC cliente:** comprueba la red y el puerto:
   ```powershell
   Test-NetConnection <IP de la PC servidora> -Port 5050
   ```
   Debe decir `TcpTestSucceeded : True`.
5. **PC cliente:** ping de punta a punta, desde la raíz del repositorio:
   ```powershell
   $env:JAVA_HOME = "<carpeta del JDK 8 con JavaFX>"
   ```
   ```powershell
   & "C:\Program Files\Apache NetBeans\java\maven\bin\mvn.cmd" -q -pl securevault-cliente exec:java "-Dexec.mainClass=mx.uv.securevault.cliente.SecurevaultCliente" "-Dexec.args=--ping"
   ```
   Debe responder `Servidor disponible`.
6. **PC cliente:** Run de `securevault-cliente` e inicia sesión.

Si reinicias el Core o el Proxy, detén antes la ejecución anterior en la ventana Output de NetBeans (cuadro rojo). Dos Core corriendo a la vez chocan por el puerto.

---

## Problemas comunes

| Síntoma | Causa | Solución |
|---|---|---|
| `TcpTestSucceeded : False` y el ping de red sí responde | El Proxy no corre, escucha en `127.0.0.1` o el firewall bloquea | Revisa `proxy.escucha.host`, la regla del 5050 y el perfil Privado |
| Cliente: "No se pudo completar la conexión con el proxy" y el Proxy no muestra nada | Rutas de `local/config/cliente.properties` mal escritas | Deben empezar con `../` (Parte 3, paso 2) |
| Proxy: "Petición cifrada inválida" | La llave pública del Cliente no corresponde a la privada del Proxy, o los relojes difieren más de 30 s | Compara las huellas (Parte 3, paso 3) y sincroniza la hora |
| Cliente: `CORE_NO_DISPONIBLE` | El Access Key ID o la PSK del Proxy no coinciden con los del Core, o el Core no corre | Revisa esas 2 variables y reinicia Core y Proxy |
| `CORREO_NO_ENVIADO` | Falla la contraseña de aplicación de Gmail o no hay internet | Revisa `SECUREVAULT_CORREO_CONTRASENA` y `correo.remitente` |
| "La fecha de la orden no es actual" | Reloj desfasado | Sincroniza la hora en ambas PCs |
| "Falta la variable de entorno: ..." | NetBeans se abrió antes del `setx`, o falta la variable en Set Properties | Ciérralo y vuelve a abrirlo, o agrégala |
| `package javafx... does not exist` | Se compila con un JDK sin JavaFX | Usa un JDK 8 con JavaFX (Parte 1) |
| "Could not find the selected project in the reactor" | La terminal no está en la raíz del repositorio | `cd` a la carpeta que contiene `pom.xml` y `securevault-core` |
