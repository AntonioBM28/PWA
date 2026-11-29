package com.proyecto.servicios.model.onboarding;

import com.proyecto.servicios.model.GenericResponse;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Indica si un correo todavia se puede usar para registrar un cliente. */
@Getter
@Setter
@NoArgsConstructor
public class CorreoDisponibleResponse extends GenericResponse {
    private boolean disponible;
}
