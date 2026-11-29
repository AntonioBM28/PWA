package com.proyecto.servicios.model.transaccion;

import com.proyecto.servicios.model.GenericResponse;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * NIP correcto: la compra se confirma con el codigo de Google Authenticator y el autorizacionId.
 */
@Getter
@Setter
@NoArgsConstructor
public class AutorizacionTransaccionResponse extends GenericResponse {
    private UUID autorizacionId;
    private long vigenciaSegundos;
    private OffsetDateTime expiraEn;
}
