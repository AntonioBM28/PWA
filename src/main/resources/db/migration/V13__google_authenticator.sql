-- =====================================================================
-- Google Authenticator (TOTP) en lugar del codigo por correo
--
--  * autenticadores: secreto TOTP de cada usuario, CIFRADO con AES-GCM (el
--    servidor necesita leerlo para calcular el codigo, por eso no es hash).
--    Queda inactivo hasta que el usuario escribe su primer codigo.
--    ultimo_paso evita que un mismo codigo se use dos veces.
--  * codigos_verificacion sigue siendo el desafio del login (dispositivo,
--    intentos, vigencia), pero ya no guarda un codigo enviado por correo.
--  * autorizaciones_transaccion ya no guarda token: la compra se confirma con
--    el codigo de Google Authenticator.
-- =====================================================================

CREATE TABLE onboarding.autenticadores (
    usuario_id        INTEGER      PRIMARY KEY REFERENCES onboarding.usuarios (id),
    secreto_cifrado   VARCHAR(255) NOT NULL,
    activo            BOOLEAN      NOT NULL DEFAULT FALSE,
    ultimo_paso       BIGINT,
    fecha_creacion    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    fecha_activacion  TIMESTAMPTZ
);

ALTER TABLE onboarding.codigos_verificacion ALTER COLUMN codigo_hash DROP NOT NULL;
ALTER TABLE onboarding.autorizaciones_transaccion ALTER COLUMN token_hash DROP NOT NULL;
