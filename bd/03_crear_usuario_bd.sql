CREATE USER 'securevault_app'@'localhost'
    IDENTIFIED BY 'CAMBIAR_ANTES_DE_EJECUTAR'
    REQUIRE SSL;

GRANT SELECT                 ON securevault.roles              TO 'securevault_app'@'localhost';
GRANT SELECT, INSERT, UPDATE ON securevault.usuarios           TO 'securevault_app'@'localhost';
GRANT SELECT, INSERT, UPDATE ON securevault.ordenes            TO 'securevault_app'@'localhost';
GRANT SELECT, INSERT         ON securevault.documentos         TO 'securevault_app'@'localhost';
GRANT SELECT, INSERT         ON securevault.tokens_revocados   TO 'securevault_app'@'localhost';
GRANT SELECT, INSERT         ON securevault.bitacora_seguridad TO 'securevault_app'@'localhost';
