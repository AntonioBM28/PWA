package com.proyecto.servicios.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;

/**
 * Limite de peticiones por IP en los endpoints publicos costosos: el login (BCrypt) y el registro de
 * clientes (BCrypt, base de datos y API de codigos postales). Al superarlo responde 429 con el header
 * Retry-After. Frena la fuerza bruta de contrasenas y que se use la API para saturar el servidor.
 * <p>
 * Se usa la IP de la conexion (getRemoteAddr). No se confia en X-Forwarded-For porque cualquier
 * cliente puede falsificarlo; si la app se publica detras de un proxy, hay que configurar el proxy
 * para que lo envie y Spring para que lo lea (server.forward-headers-strategy).
 */
@Component
@Slf4j
public class LimitePeticionesFilter extends OncePerRequestFilter {

    static final String RUTA_LOGIN = RutasPublicas.LOGIN;
    static final String RUTA_REGISTRO = "/clientes";
    private static final Duration MINUTO = Duration.ofMinutes(1);

    private final LimitadorPorVentana login;
    private final LimitadorPorVentana registro;
    /**
     * La revision del correo se llama mientras el usuario escribe, por eso admite mas peticiones que
     * el registro, pero tiene limite propio para que no se use para averiguar que correos existen.
     */
    private final LimitadorPorVentana correoDisponible;
    private final ObjectMapper objectMapper;

    @Autowired
    public LimitePeticionesFilter(@Value("${onboarding.limite.login-por-minuto}") int loginPorMinuto,
                                  @Value("${onboarding.limite.registro-por-minuto}") int registroPorMinuto,
                                  @Value("${onboarding.limite.correo-disponible-por-minuto:30}") int correoPorMinuto,
                                  ObjectMapper objectMapper) {
        this(new LimitadorPorVentana(loginPorMinuto, MINUTO), new LimitadorPorVentana(registroPorMinuto, MINUTO),
                new LimitadorPorVentana(correoPorMinuto, MINUTO), objectMapper);
    }

    LimitePeticionesFilter(LimitadorPorVentana login, LimitadorPorVentana registro,
                           LimitadorPorVentana correoDisponible, ObjectMapper objectMapper) {
        this.login = login;
        this.registro = registro;
        this.correoDisponible = correoDisponible;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return limitador(request) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        LimitadorPorVentana limitador = limitador(request);
        String ip = request.getRemoteAddr();
        if (limitador.registrar(ip)) {
            chain.doFilter(request, response);
            return;
        }
        long segundos = limitador.segundosRestantes(ip);
        log.warn("Limite de peticiones superado en {}", request.getServletPath());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(segundos));
        RespuestaJson.escribirError(response, objectMapper, HttpStatus.TOO_MANY_REQUESTS,
                "Demasiadas solicitudes desde su direccion; intente de nuevo en " + segundos + " segundos");
    }

    private LimitadorPorVentana limitador(HttpServletRequest request) {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            return null;
        }
        return switch (request.getServletPath()) {
            // El codigo de verificacion comparte el limite del login: probar codigos es fuerza bruta
            case RUTA_LOGIN, RutasPublicas.VERIFICAR_CODIGO -> login;
            case RUTA_REGISTRO -> registro;
            case RutasPublicas.CORREO_DISPONIBLE -> correoDisponible;
            default -> null;
        };
    }

    @Scheduled(fixedRate = 300_000)
    public void limpiar() {
        login.limpiarVencidas();
        registro.limpiarVencidas();
        correoDisponible.limpiarVencidas();
    }
}
