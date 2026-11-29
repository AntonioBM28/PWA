package com.proyecto.servicios.enums;

import java.util.Arrays;

/**
 * Catalogo de ocupaciones especificas que puede elegir un cliente (profesiones, oficios y
 * situaciones como estudiante o jubilado). Debe coincidir con el CHECK ck_clientes_ocupacion
 * (migracion V15) y con el catalogo de la app.
 */
public enum Ocupacion {
    // ----- Ingenierias y tecnologia
    INGENIERO_SISTEMAS,
    INGENIERO_SOFTWARE,
    INGENIERO_ELECTRICO,
    INGENIERO_ELECTRONICO,
    INGENIERO_MECANICO,
    INGENIERO_MECATRONICO,
    INGENIERO_INDUSTRIAL,
    INGENIERO_CIVIL,
    INGENIERO_QUIMICO,
    INGENIERO_AGRONOMO,
    PROGRAMADOR,
    TECNICO_SOPORTE,
    ARQUITECTO,
    // ----- Negocios y finanzas
    CONTADOR,
    ADMINISTRADOR,
    ECONOMISTA,
    ACTUARIO,
    MERCADOLOGO,
    EMPRESARIO,
    COMERCIANTE,
    VENDEDOR,
    // ----- Salud
    MEDICO,
    ENFERMERO,
    DENTISTA,
    PSICOLOGO,
    NUTRIOLOGO,
    QUIMICO_FARMACEUTICO,
    VETERINARIO,
    // ----- Derecho, educacion y comunicacion
    ABOGADO,
    DOCENTE,
    DISENADOR_GRAFICO,
    COMUNICOLOGO,
    // ----- Oficios y servicios
    ELECTRICISTA,
    MECANICO_AUTOMOTRIZ,
    PLOMERO,
    CARPINTERO,
    ALBANIL,
    CHOFER,
    CHEF,
    ESTILISTA,
    AGRICULTOR,
    // ----- Sector publico y seguridad
    SERVIDOR_PUBLICO,
    MILITAR,
    POLICIA,
    // ----- Otras situaciones
    ESTUDIANTE,
    HOGAR,
    JUBILADO_PENSIONADO,
    DESEMPLEADO,
    OTRA;

    /** true si el valor es el nombre de una ocupacion del catalogo. */
    public static boolean existe(String valor) {
        return Arrays.stream(values()).anyMatch(o -> o.name().equals(valor));
    }
}
