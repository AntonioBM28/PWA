package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.onboarding.CodigoVerificacion;
import com.proyecto.servicios.entity.onboarding.Usuario;
import com.proyecto.servicios.enums.Plataforma;
import com.proyecto.servicios.model.onboarding.DesafioVerificacionResponse;

import java.util.UUID;

/**
 * Segundo factor del inicio de sesion con Google Authenticator. Despues de la contrasena se crea un
 * desafio; la app envia el codigo de 6 digitos junto con su id.
 */
public interface VerificacionCodigoService {

    /**
     * Crea el desafio del inicio de sesion. Si el usuario aun no vincula Google Authenticator, la
     * respuesta incluye el codigo QR y la clave para hacerlo.
     */
    DesafioVerificacionResponse crearDesafio(Usuario usuario, Plataforma plataforma, String dispositivo,
                                             boolean cerrarSesionAnterior);

    /**
     * Comprueba el codigo de Google Authenticator y marca el desafio como usado (un solo uso).
     *
     * @throws com.proyecto.servicios.exception.CodigoVerificacionException si es incorrecto, expiro,
     *                                                                       ya se uso o supero los intentos
     */
    CodigoVerificacion validar(UUID desafioId, String codigo);
}
