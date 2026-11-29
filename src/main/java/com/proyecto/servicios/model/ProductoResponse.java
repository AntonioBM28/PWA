package com.proyecto.servicios.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
public class ProductoResponse {
    private Integer idProducto;
    private Integer idServicio;
    private Integer idCatTipoServicio;
    private String nombre;
    private String servicio;
    private BigDecimal precio;
    private Integer tipoFront;
    private Boolean hasDigitoVerificador;
    private Boolean showAyuda;
    private String tipoReferencia;
    private String leyenda;
    /** Imagen del servicio publicada por GestoPago (algunos servicios no tienen imagen). */
    private String imagenUrl;
    /** Solo en GET /productos/populares: solicitudes de compra en el periodo (0 = destacado del catalogo). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Long solicitudes;
}
