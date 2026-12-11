# Matriz de riesgos: filas del Cliente (A)

Bug → Vulnerabilidad → Amenaza → Riesgo, con su categoría OWASP Top 10 (2021) y la mitigación aplicada en SecureVault.

Estas filas complementan las cuatro de `matriz_servidor.md` y `matriz_proxy.md`. El bug describe una debilidad potencial si no se aplicaran los controles; no significa que el sistema actual acepte ese ataque. La clasificación de riesgo inicial corresponde a ese escenario sin mitigación.

## Fila 5: Falsificación del token de sesión

| Elemento | Descripción |
|---|---|
| **Bug** | Aceptar el contenido del token enviado por el Cliente sin verificar su firma, o confiar únicamente en el rol y la vigencia que muestra la interfaz. Por ejemplo, leer `rol: OPERADOR` del payload y permitir cambiarlo por `SUPERVISOR` sin comprobar su autenticidad en Core. |
| **Vulnerabilidad** | Autenticación y gestión de sesión defectuosas: el servidor podría aceptar como auténticos datos de identidad o permisos que controla quien envía la petición. Codificar un JSON en Base64URL no evita que alguien lo modifique. |
| **Amenaza** | Un usuario con acceso al Cliente utiliza un depurador o un programa propio para alterar el identificador, el rol o la fecha de vencimiento del token y presenta una petición con una identidad o permisos diferentes. El canal cifrado no evita que el propio emisor cambie el mensaje antes de cifrarlo. |
| **Riesgo** | **Alto.** Probabilidad media, porque requiere obtener un token o construir uno e intentar usarlo. Impacto alto, porque permitiría suplantar usuarios, consultar información financiera o intentar operaciones reservadas a otro rol. |
| **OWASP** | **A07:2021 – Identification and Authentication Failures**, por aceptar una sesión sin comprobar correctamente su autenticidad y vigencia. |
| **Mitigación** | 1. Core emite el token después del login con MFA y protege `cabecera.payload` con HMAC-SHA256 usando `SECUREVAULT_TOKEN_SECRETO_BASE64`; este secreto no se entrega al Cliente. 2. `GestorTokens.validar` exige tres segmentos y recalcula el HMAC antes de utilizar el payload; compara las firmas con `MessageDigest.isEqual` y rechaza alteraciones con `TOKEN_INVALIDO`. 3. Core comprueba la expiración del token, cuya vigencia es de 1,800 segundos, y consulta su identificador `jti` en `tokens_revocados`. 4. Los permisos se comprueban en Core mediante `ServicioSesiones.exigirRol`; ocultar botones en JavaFX no sustituye esa autorización. 5. El Cliente adjunta el token a las peticiones y regresa al login cuando recibe un error de sesión. 6. Core registra los rechazos de token en la bitácora mediante el evento `TOKEN_RECHAZADO`. |
| **Evidencia** | Prueba manual realizada desde NetBeans: se detuvo una petición antes de enviarla, se localizó el inicio del payload en la posición 37 de ese token y se cambió su primer carácter de `e` a `f`, conservando la firma original. Al decodificar Base64URL, ese cambio altera un bit del payload. Tras continuar el envío, se inspeccionó la respuesta de Core: `TOKEN_INVALIDO`, «Sesión no válida». El Cliente regresó al inicio de sesión. Las capturas muestran el carácter antes y después, el error recibido y la pantalla de login; no acreditan por sí solas una consulta posterior a la BD ni la presencia del evento en bitácora. |
| **Riesgo residual** | Bajo para la modificación del token mientras el secreto de Core permanezca protegido. Un token válido robado puede utilizarse hasta que expire o se revoque; comprobar su firma no demuestra quién lo está presentando. Si se compromete el secreto de firma de Core, sería posible emitir tokens falsos válidos. |

## Fila 6: Exposición de credenciales y llaves en memoria

| Elemento | Descripción |
|---|---|
| **Bug** | Mantener contraseñas, códigos MFA, tokens o llaves privadas descifradas durante más tiempo del necesario; guardarlos en campos `String`, dejarlos en controles de la interfaz después de usarlos o imprimirlos en consola. |
| **Vulnerabilidad** | Exposición de información sensible en memoria (CWE-316). Los objetos `String` son inmutables y no permiten sobrescribir su contenido de forma directa. Conservar referencias o copias innecesarias amplía el tiempo durante el cual un secreto podría recuperarse del proceso. |
| **Amenaza** | Un atacante con acceso al proceso, un depurador o malware en la computadora del usuario inspecciona la memoria y recupera una contraseña, un PIN, un token activo o material de la llave privada. Un keylogger de teclado físico también puede capturar credenciales durante su entrada. |
| **Riesgo** | **Alto.** Probabilidad media, porque requiere acceso local al equipo o al proceso. Impacto alto, porque permite secuestrar una sesión y, si se obtiene la llave privada y su protección, firmar operaciones en nombre del usuario. |
| **OWASP** | **A02:2021 – Cryptographic Failures**, por la protección insuficiente de datos sensibles y material criptográfico. La debilidad concreta de memoria se identifica como CWE-316; esta asociación con OWASP es temática, no una afirmación de correspondencia exclusiva entre ambas clasificaciones. |
| **Mitigación** | 1. `EntradaSecreta` captura contraseñas y PIN en `char[]`, muestra únicamente una máscara y sobrescribe el arreglo al consumirlo o limpiarlo. 2. Los controladores y servicios limpian contraseñas y buffers temporales con `Arrays.fill` o `Memoria.limpiar`, también en rutas de error. 3. `PeticionConSecretos` serializa los campos secretos desde arreglos y los limpia al cerrar la petición; `SesionCliente` mantiene el token activo en `char[]` y lo sobrescribe al cerrar la sesión. 4. `GestorLlavesCliente` carga la llave privada cifrada del archivo local, la descifra para firmar y limpia la contraseña y el arreglo PKCS#8 utilizado. Su protección usa PBKDF2-HMAC-SHA256 y AES-256-GCM. 5. El código MFA se captura mediante el teclado numérico de JavaFX, sin escribir los dígitos con el teclado físico, y su arreglo se consume y limpia. 6. Se retiró la impresión temporal de códigos MFA en consola. Las llaves privadas y los archivos de configuración reales permanecen fuera del repositorio. |
| **Evidencia** | Revisión de `EntradaSecreta`, `SesionCliente`, `PeticionConSecretos`, `GestorLlavesCliente` y los controladores de acceso. Pruebas automatizadas existentes: `GestorLlavesClienteTest` comprueba la limpieza de la contraseña al firmar, al fallar su validación y al faltar la entrada del usuario; `ServicioAccesoClienteTest` comprueba limpieza ante pérdida de respuesta y del token al cerrar localmente aunque falle el cierre remoto. Estas pruebas verifican arreglos controlados por la aplicación; no son un análisis completo del heap ni demuestran ausencia de todas las copias de secretos. |
| **Riesgo residual** | Medio. Java, Gson y los proveedores criptográficos pueden crear copias internas que la aplicación no puede sobrescribir, incluidos `String` temporales, `PKCS8EncodedKeySpec` y objetos `PrivateKey`. Los secretos deben existir en claro mientras se utilizan. El teclado virtual reduce la exposición de los PIN a keyloggers de teclado físico, pero no protege las contraseñas escritas ni evita capturas de pantalla, registro del ratón o malware con acceso al proceso. |

## Límites de la protección del Cliente

| Situación | Alcance |
|---|---|
| El Cliente puede modificarse o ejecutarse con un depurador. | Los límites de campos, botones y roles de la interfaz mejoran el uso, pero no son una barrera de seguridad frente a un cliente manipulado. Core debe repetir las validaciones y comprobar sesión, permisos y firmas. |
| Las llaves y contraseñas de usuarios de prueba se comparten para la demo. | Es una práctica limitada al entorno académico. Una firma demuestra el uso de una llave privada; compartirla impide atribuir con certeza su uso a una sola persona. |

## Referencias de clasificación

- [OWASP Top 10 2021: A07 – Identification and Authentication Failures](https://owasp.org/Top10/2021/A07_2021-Identification_and_Authentication_Failures/).
- [OWASP Top 10 2021: A02 – Cryptographic Failures](https://owasp.org/Top10/2021/A02_2021-Cryptographic_Failures/).
- [MITRE CWE-316: Cleartext Storage of Sensitive Information in Memory](https://cwe.mitre.org/data/definitions/316.html).
