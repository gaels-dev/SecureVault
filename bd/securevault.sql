DROP DATABASE IF EXISTS securevault;
CREATE DATABASE securevault CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE securevault;

CREATE TABLE roles (
    id_rol  TINYINT     PRIMARY KEY,
    nombre  VARCHAR(30) NOT NULL UNIQUE
) ENGINE=InnoDB;

CREATE TABLE usuarios (
    id_usuario        INT          AUTO_INCREMENT PRIMARY KEY,
    nombre_usuario    VARCHAR(30)  NOT NULL UNIQUE,
    id_rol            TINYINT      NOT NULL,
    hash_contrasena   VARCHAR(64)  NOT NULL,
    sal               VARCHAR(32)  NOT NULL,
    llave_publica     TEXT         NOT NULL,
    intentos_fallidos TINYINT      NOT NULL DEFAULT 0,
    bloqueado         BOOLEAN      NOT NULL DEFAULT FALSE,
    fecha_bloqueo     DATETIME     NULL,
    fecha_creacion    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (id_rol) REFERENCES roles(id_rol)
) ENGINE=InnoDB;

CREATE TABLE ordenes (
    id_orden              INT            AUTO_INCREMENT PRIMARY KEY,
    id_operador           INT            NOT NULL,
    monto_cifrado         VARBINARY(256) NOT NULL,
    beneficiario_cifrado  VARBINARY(512) NOT NULL,
    descripcion_cifrada   VARBINARY(2048) NOT NULL,
    fecha_hora_solicitud  VARCHAR(30)    NOT NULL,
    firma_operador        VARBINARY(256) NOT NULL,
    estado                ENUM('PENDIENTE','APROBADA','RECHAZADA') NOT NULL DEFAULT 'PENDIENTE',
    id_autorizador        INT            NULL,
    firma_autorizador     VARBINARY(256) NULL,
    fecha_hora_resolucion VARCHAR(30)    NULL,
    FOREIGN KEY (id_operador)    REFERENCES usuarios(id_usuario),
    FOREIGN KEY (id_autorizador) REFERENCES usuarios(id_usuario),
    CHECK (id_autorizador IS NULL OR id_autorizador <> id_operador)
) ENGINE=InnoDB;

CREATE TABLE documentos (
    id_documento      INT        AUTO_INCREMENT PRIMARY KEY,
    id_orden          INT        NOT NULL,
    tipo              ENUM('PDF','JPG','PNG') NOT NULL,
    tamano_bytes      INT        NOT NULL,
    sha256            CHAR(64)   NOT NULL,
    contenido_cifrado MEDIUMBLOB NOT NULL,
    FOREIGN KEY (id_orden) REFERENCES ordenes(id_orden)
) ENGINE=InnoDB;

CREATE TABLE tokens_revocados (
    jti              CHAR(36) PRIMARY KEY,
    fecha_expiracion DATETIME NOT NULL,
    fecha_revocacion DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

CREATE TABLE bitacora_seguridad (
    id_registro   BIGINT       AUTO_INCREMENT PRIMARY KEY,
    fecha_hora    DATETIME(3)  NOT NULL,
    evento        VARCHAR(40)  NOT NULL,
    id_usuario    INT          NULL,
    detalle       VARCHAR(500) NOT NULL,
    hash_anterior CHAR(64)     NOT NULL,
    hash_actual   CHAR(64)     NOT NULL UNIQUE
) ENGINE=InnoDB;

INSERT INTO roles (id_rol, nombre) VALUES
    (1, 'OPERADOR'), (2, 'SUPERVISOR'), (3, 'OFICIAL_SEGURIDAD');

INSERT INTO usuarios (nombre_usuario, id_rol, hash_contrasena, sal, llave_publica) VALUES ('operador1', 1, 'gUmfR0iDP7Vkl08Z8gGf+YiluvXBteOe7+XvyKr+Ykw=', 'vC1wLtkf8B/Pu6Wg6ysOPw==', 'MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEArd5fA3sKCaHj8/6POL9WnU9oU4ScGax7XwF/mTkGPNgM2mYtl2Ud5hA2V409AHpGJp6C4gYRUHO0RUn6piwfAhc6T5ceLkFr0fN2zk1ikow9hOqm3o2FAeuREgiQvlQVyrYHfnZz44Lgzq2SaxGvcdl197rxSxJHq40CBg86b/mftkx5d3rtpa1bzdnhPR8Wq4kcyZYAlknNYcmGzsdpuWrJJV9bbfEUNSYZ4b8VrQWPbB2vmqqt9pA158ITa4sJkJxRknGf+v/P5MtVYvzfmxPIs1jFIaDYHKGFMnVxMW6YCGik0K3/V3iMjdtw8rIs+0eGzmx9cB2EJD2qOR155wIDAQAB');
INSERT INTO usuarios (nombre_usuario, id_rol, hash_contrasena, sal, llave_publica) VALUES ('operador2', 1, 'O6G067QGb5diAvTRj+r/TClkeEmvI85hXEQWpyk3v/A=', 'BRQAQ0JGeYi0jFUbnhx0Yg==', 'MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAo/ytu/0q6sdwizosC5EJe6oq/uj8C9VUUz88g58EUyU6SmoVbag3MgK+zQTu6H1JLGYXOmqDR1HCT1KF5SyHXmu6cwL51sFW6pr2I446jzEfw2YCQAThvy06WkAln5P420hy6NP6hv41zlWA7mcdy5CaCETRUoVqCiU4jnzGSrYSsRO8tEG9lany1sVIZ79xvcGUlpQKmJ8MFkxyh4rgF3WVHwIuL38PKbNB4NJbBDpwouOgL0IaBUeHatDxHdMIYUv0nCHNTvQ+HtTsiYMuE+TUwdRpRA8ckzwoTAnXgGjLjXYr2BxlDMfwIs0vD1ULgtg1pBon3qwosxHxoYFMcQIDAQAB');
INSERT INTO usuarios (nombre_usuario, id_rol, hash_contrasena, sal, llave_publica) VALUES ('operador3', 1, 'E1kGdwRdwIj/R82XS08lUh6vDrAsnqKvmiDGDZqwCcA=', 'r88m6IdXWIQZRMTtJEHGbw==', 'MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAvlTstqPOy8n9Vf244OjPFKOH3oGctIxuaszlOfTZbzlZ2xOr2xXVB6xgoAkaebLwukM/kh+gRE8KWRnT0B18IjtJkO8PGDiTt5l/xVJn9QASf0BGVJHmTDSF66ERBygrggyU/bbjeLqRCA0kfc+16pfX3qsNK2UFdWF/Quv95vbMe4MO0Zhpm8sVFasKzzN/uX7fJ1D1n/21Rgf2/oiW9oXyHuaIoDOTMx+ZPPmDLpzP76mTM4UAsRby8mCByjtSzhYZ2XAPTKacqSHaKEZvVUjdH0mBQKBkH6YCXrlJZcruEkYufRo/WwllqSwZfhllKzO7ziNkErxngDYlwXyLsQIDAQAB');
INSERT INTO usuarios (nombre_usuario, id_rol, hash_contrasena, sal, llave_publica) VALUES ('operador4', 1, 'tCuNE97xuRAW2j1RP2EWPabtnzSS3WyLrZr3o0k+5ps=', 'H754yReUZnfEgeCoqgpGCg==', 'MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEApza3rWkpp1W61g4tNUX0bVd3pGDYRQV2xtKbUNaPQRUnf/40Xccso4rxYu2qWWHxEbOqPbN4DmDpYxtaRbRXP4RC9bat8kAmVBjLYEvN1lA8RGPVAYY/ghKehq8D4lCxflWKkLHy/IpW++s3DPGIPjgPNBEwkMMEyrFqa8oeR+zMy1pZAk0XeNIvScFmzv9rO6ZRhfzcQvJPaY5a7/9LTGFE23un9wtW0tkgdaZX3V4+caIfEpwJzYWD5c+8XA/UANBlbrETgG+azsEfAWuYhQnMJ9N88SwDhV03RA0u47XLX7pB2cK7VcSMg/jzcs3sy6f/vSvPmb5RzvjXcJTAKwIDAQAB');

INSERT INTO usuarios (nombre_usuario, id_rol, hash_contrasena, sal, llave_publica) VALUES ('supervisor1', 2, '4rUwo3mPT7oHZFdwzkIP9cVqCnnGTOxoMc9RrS9o13Y=', 'aSDnwodhLeDtMYr3ZTDLAQ==', 'MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAtCyyyE5fqHmd7POMVnVFZpv9i/wGNMCpnfBPXBlZhZgbZ01AZ/1oNdxWdmAbdAW8jDYpmqynwMhYkgVJx8LtBoufJ6aN1EIQL3HpuYVsicV+ser6+Km0Y3v6k2Jjd0L+zY4SVv2CAn7B0B09p9pQCsjDFVaxMRj2525qzx9XmQgeuoSKHL4VR5WBQ5jYT5F27FXh09r/dOmeV28kPEsrHK5t7gjpzWHmY/gthpRUCgpUXLQtLB1MCOpqF9w/pgSPm48A2dTX/kXCN/Om6Mivzh2WzU3rZljFnEOJo8ArO4s8Kjo/Z/0l2YtAYahnC9vzEMfAQfy2SyBnOoRHfCFj0QIDAQAB');
INSERT INTO usuarios (nombre_usuario, id_rol, hash_contrasena, sal, llave_publica) VALUES ('supervisor2', 2, 'DvGvybxrsE6cBnRUPt2ysC38vZTc0fQdNCC8j39LyqY=', 'MDjWxLm8DhqEMFAwAe+4zA==', 'MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA0WINXHjT8kkk3oxH35Zq/4pQ51+CxyrCv4DJSsjyc7/WTitoVDwm9/NEi08GBO77rYWLDmCY0LWy+JNMb93IblwwvbABR7gYGP4nRMSHXISH4VyvyxTU86pAIf6MT4wDv5twvdsyraq2jL8SdHzjl8AcdLEVKR5Mpm+hfxUWOX0Ogv2WMoes4j+9jzoATm2ZZMaK+miQp+ln+lycC9nMVlbqC2lIo19rluYiJC4G2akQkPd57yGybsNtAb9z0oATsEtRhPKCXkbys6kDsqYSvTj3fA1UcXoz18/cuvdOwWhVQ4f5Fqf3kPIzRDnxuMiSRUSl4UB1hoei4oKn/w3hMQIDAQAB');
INSERT INTO usuarios (nombre_usuario, id_rol, hash_contrasena, sal, llave_publica) VALUES ('supervisor3', 2, 'UViw+Sl+fZbc+KkPv7WRlDpgyolP6Mg5Al44vK4JMhw=', 'znEY+kxgLhnmAhqUmW+cbg==', 'MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA7KPY5F0/DJV83eVf0nG9QD0ADQiNfBEkhNzc8evVKpYzXWTBrf7yy/YwQfiwWHLm+yTMAp/yN+FC1ptILLt5QOLiv56vuA36fTgfgoplYJC9WiSyng3r1RciSdK2DUwGCDndXPt+t+YU9LyTD4hbSGbTPUWEHbms6blSV0Z0ltGfl6aF/OrkxIHBtOU5X2Zx9M+W1zQXuNii1/hMmYO1qxn3hqT6dUb0ZdrWX2j2I/fSIDYDKLgyQjdHVaThG9R0/U9pduvA44wJ02tXz6elSeoAGWQNj6qpwh/2zup3WzvSxtd47+AsBSkISUliuHk1MXXbhyf3fT9LB4c3jiWmEwIDAQAB');

INSERT INTO usuarios (nombre_usuario, id_rol, hash_contrasena, sal, llave_publica) VALUES ('oficial1', 3, 'k369w2oSRYFzOxArfQmQZiY2E611DPJoNNc2sVlt2KY=', 'ee1xR6EH9dSa2m0fHHErrA==', 'MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAmlXyDj6oxC6iG3deujogSmHTZvKyvNX/3ZLGjO/9hDPRa0H1GfyDip7AZAq+aqj56ABltKFiJot9X8hNynz/MiLoNgqo9uz0e4EWA+kwhk526ZSyUcOH1Wb7LUD6W6IJINJ0BmyOMZk/IN/IFp+69oer4Ql8bebDMWKqzminf0nlSSuu+6iAeloLDG3ezTZ6bTO0aXNFF5M1q0AzYo6vWX6GoaiEcYFD/Sk068jCjqvHhu/9PsLZx2+VeWE2H7N135iGqVeLACTyjuWzz80RkXsoOJAg8Gt3tYFT/eFSBqW4efAe82+BNQWsbfi9nJSAFSTx2jzGoHbIfCZh65G+wwIDAQAB');
INSERT INTO usuarios (nombre_usuario, id_rol, hash_contrasena, sal, llave_publica) VALUES ('oficial2', 3, '4e8WzFNN0Vv3SdONxoS5Opd6IXnoYJcs8K70AycKFVE=', 'UPQrgtWyCGQO722lAPAqlQ==', 'MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA1Hg6sThKjfJ9DLJtxVXQcGt9jsgu18nt4XDUui2VSDd3CcbbHd1ZcZGQWrafNRJAUklXaGpISMo2E/v/U9Ak+q6pwuVefsaZLXCihH4W8w395esgHOAbbrm+pgDdT9umN4ReRIdNXDFZ1u175mlCK80ttQXwl0tjIWTHic02OgIjlXcgtP/w4FGfN7aysQypaLwhZ+lFOeao4DZt/P0aoGBJW/NWVGyLwLGD40wrXm54dFez8o6TsKK30z/XXBzJyHnzK8PIlhIZEbWluDUZylNPw7iFfZOIcaRMkBvJ1yIrGwM4VDyA/6bgYzoC4jbg3DomQGr9zqn7iidhycdlhwIDAQAB');

DROP USER IF EXISTS 'securevault_app'@'localhost';
CREATE USER 'securevault_app'@'localhost'
    IDENTIFIED BY 'CAMBIAR_ANTES_DE_EJECUTAR'
    REQUIRE SSL;

GRANT SELECT                 ON securevault.roles              TO 'securevault_app'@'localhost';
GRANT SELECT, INSERT, UPDATE ON securevault.usuarios           TO 'securevault_app'@'localhost';
GRANT SELECT, INSERT, UPDATE ON securevault.ordenes            TO 'securevault_app'@'localhost';
GRANT SELECT, INSERT         ON securevault.documentos         TO 'securevault_app'@'localhost';
GRANT SELECT, INSERT         ON securevault.tokens_revocados   TO 'securevault_app'@'localhost';
GRANT SELECT, INSERT         ON securevault.bitacora_seguridad TO 'securevault_app'@'localhost';
FLUSH PRIVILEGES;