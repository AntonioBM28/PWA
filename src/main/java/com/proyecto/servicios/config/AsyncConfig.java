package com.proyecto.servicios.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/** Habilita los metodos @Async (por ejemplo, el envio del ticket por correo). */
@Configuration
@EnableAsync
public class AsyncConfig {
}
