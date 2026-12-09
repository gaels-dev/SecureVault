CREATE DATABASE securevault CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE securevault;

CREATE TABLE roles (
    id_rol  TINYINT     PRIMARY KEY,
    nombre  VARCHAR(30) NOT NULL UNIQUE
) ENGINE=InnoDB;

CREATE TABLE usuarios (
    id_usuario        INT          AUTO_INCREMENT PRIMARY KEY,
    nombre_usuario    VARCHAR(30)  NOT NULL UNIQUE,
    correo VARCHAR(254) NOT NULL UNIQUE,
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
