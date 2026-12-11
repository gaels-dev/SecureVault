# Matriz de riesgos: filas del Servidor (C)

Bug → Vulnerabilidad → Amenaza → Riesgo, con su categoría OWASP Top 10 (2021) y la mitigación aplicada en SecureVault.

## Fila 1: Concatenación de entradas en consultas SQL

| Elemento | Descripción |
|---|---|
| **Bug** | Armar una consulta SQL concatenando texto que viene del usuario, por ejemplo `"SELECT ... WHERE nombre_usuario = '" + usuario + "'"`. |
| **Vulnerabilidad** | Inyección SQL (CWE-89): el texto del usuario se interpreta como parte de la sentencia y no como dato. |
| **Amenaza** | Un atacante escribe en el login `' OR '1'='1' -- ` para entrar sin contraseña, o usa `UNION SELECT` para leer hashes y llaves públicas de otros usuarios, o modifica y borra órdenes. |
| **Riesgo** | **Alto.** Probabilidad alta, porque el login está expuesto en la red. Impacto alto, porque permite suplantar a un Supervisor y aprobar pagos, o filtrar toda la base. |
| **OWASP** | **A03:2021 – Injection** |
| **Mitigación** | 1. Todas las consultas del Core usan `PreparedStatement` con parámetros `?`; no hay ningún `Statement` ni concatenación de entradas. 2. Validación de entradas antes de llegar a la BD: longitud máxima de usuario (30) y contraseña (128), `idSolicitud` en formato UUID, montos con `BigDecimal` y rangos, tipos de evento en lista blanca. 3. Mínimo privilegio: `securevault_app` solo tiene `SELECT`/`INSERT`/`UPDATE` en las tablas que usa, sin `DELETE`, `DROP` ni `GRANT`. Aunque existiera una inyección, no podría borrar la bitácora ni cambiar el esquema. |
| **Evidencia** | Prueba manual: login con `' OR '1'='1' -- ` → rechazado como credenciales inválidas y registrado como `LOGIN_FALLIDO` en la bitácora. |
| **Riesgo residual** | Bajo. |

## Fila 2: Modificación directa de la bitácora

| Elemento | Descripción |
|---|---|
| **Bug** | Guardar la bitácora como registros independientes, sin nada que relacione cada registro con su contenido ni con el anterior. |
| **Vulnerabilidad** | Falta de integridad en los registros de seguridad (CWE-117/CWE-345): quien tenga acceso a la BD puede editar o borrar registros sin que se note. |
| **Amenaza** | Un administrador de BD malicioso, o un atacante que obtuvo la contraseña de `root`, aprueba una orden fraudulenta y luego edita o borra en `bitacora_seguridad` los registros que lo delatan (`SOLICITUD_APROBADA`, `MFA_FALLIDO`, etc.). |
| **Riesgo** | **Alto.** Probabilidad media, porque requiere acceso a la BD. Impacto alto, porque se pierde la trazabilidad y el no repudio de las operaciones. |
| **OWASP** | **A09:2021 – Security Logging and Monitoring Failures** (también A08:2021 – Software and Data Integrity Failures) |
| **Mitigación** | 1. Bitácora encadenada: cada registro guarda `hash_actual = SHA-256(fecha \| evento \| idUsuario \| detalle \| hash_anterior)`. 2. Auditoría criptográfica (`EJECUTAR_AUDITORIA`, rol Oficial de Seguridad): recalcula cada hash y revisa la cadena; marca "Registro modificado" o "Cadena rota". 3. El usuario de la aplicación solo tiene `SELECT, INSERT` en `bitacora_seguridad`, así que ni el Core ni una inyección pueden editarla. 4. La auditoría también revisa las órdenes: firma del Operador, hash de cada documento y firma del Supervisor. |
| **Evidencia** | Prueba de tampering: `UPDATE` directo como `root` al `detalle` de un registro `SOLICITUD_APROBADA` → la auditoría marca ese registro como "Registro modificado: el hash no corresponde a su contenido". |
| **Riesgo residual** | Medio. **Borrar los últimos registros** de la cadena no se detecta, porque los registros que quedan siguen encadenados entre sí. Tampoco se detecta si alguien recalcula todos los hashes después de editar, porque el hash no lleva llave secreta. Se acepta para este proyecto. En producción se mitigaría firmando los registros con HMAC o enviando una copia de la bitácora a un servidor externo de solo escritura. |

## Riesgos aceptados del servidor

| Riesgo | Por qué se acepta |
|---|---|
| El canal Proxy↔Core no usa TLS, solo HMAC-SHA256 con nonce y marca de tiempo. | Core escucha solo en `127.0.0.1`, en la misma PC que el Proxy. HMAC garantiza integridad, autenticidad y protección contra repetición, pero no confidencialidad. |
| Los secretos se guardan en variables de entorno de NetBeans (`nbactions.xml`, fuera del repositorio). | Proyecto académico. En producción irían en un gestor de secretos. |
| La misma llave privada del Proxy y los mismos usuarios de prueba se comparten entre los integrantes del equipo. | Solo existen para las pruebas y la demo. Nunca se suben al repositorio. |
