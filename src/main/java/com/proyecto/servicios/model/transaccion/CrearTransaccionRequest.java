package com.proyecto.servicios.model.transaccion;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.util.UUID;

/** Ejecuta una compra autorizada (POST /transacciones/autorizacion) con el codigo de Google Authenticator. */
@Getter
@Setter
@ToString(exclude = "codigoAutenticador")
public class CrearTransaccionRequest extends DatosCompra {

    @Schema(description = "autorizacionId devuelto por POST /transacciones/autorizacion")
    @NotNull(message = "La autorizacion es obligatoria; primero confirma la operacion con tu NIP")
    private UUID autorizacionId;

    @Schema(description = "Codigo de 6 digitos de Google Authenticator", example = "123456")
    @NotBlank(message = "Escribe el codigo de Google Authenticator")
    @Pattern(regexp = "^[0-9]{6}$", message = "El codigo de Google Authenticator tiene 6 digitos")
    private String codigoAutenticador;
}
