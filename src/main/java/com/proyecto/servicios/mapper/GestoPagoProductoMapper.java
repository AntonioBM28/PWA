package com.proyecto.servicios.mapper;

import com.proyecto.servicios.entity.mongo.CatProducto;
import com.proyecto.servicios.model.ProductoResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

/** Convierte los productos del catalogo guardado en MongoDB a la respuesta de la API. */
@Mapper(componentModel = "spring")
public interface GestoPagoProductoMapper {

    @Mapping(target = "imagenUrl", ignore = true)
    @Mapping(target = "solicitudes", ignore = true)
    ProductoResponse toResponse(CatProducto producto);

    List<ProductoResponse> toResponseList(List<CatProducto> productos);
}
