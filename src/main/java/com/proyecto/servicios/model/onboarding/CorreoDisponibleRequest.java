package com.proyecto.servicios.model.onboarding;

import com.proyecto.servicios.validation.Patrones;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.apache.commons.lang3.StringUtils;

/** Correo que se quiere usar al registrarse (POST /clientes/correo-disponible). */
@Getter
@Setter
@NoArgsConstructor
public class CorreoDisponibleRequest {

    @Schema(description = "Correo electronico a revisar", example = "cliente@correo.com")
    @NotBlank(message = "El correo electronico es obligatorio")
    @Size(max = 100, message = Patrones.MENSAJE_LONGITUD_CORREO)
    @Pattern(regexp = Patrones.CORREO, message = Patrones.MENSAJE_CORREO)
    private String correo;

    /** Igual que en el registro: la unicidad no depende de mayusculas ni espacios. */
    public void setCorreo(String correo) {
        this.correo = StringUtils.lowerCase(StringUtils.trim(correo));
    }
}
