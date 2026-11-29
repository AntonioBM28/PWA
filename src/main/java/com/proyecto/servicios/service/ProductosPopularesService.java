package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.mongo.CatProducto;
import com.proyecto.servicios.exception.CatalogoProductosException;
import com.proyecto.servicios.mapper.GestoPagoProductoMapper;
import com.proyecto.servicios.model.ProductoResponse;
import com.proyecto.servicios.model.ProductosResponse;
import com.proyecto.servicios.repositorys.mongo.CatProductoRepository;
import com.proyecto.servicios.repositorys.onboarding.TransaccionRepository;
import com.proyecto.servicios.service.Impl.ProductoServiceImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Productos mas solicitados para la pantalla de inicio. Se cuentan las solicitudes de compra de
 * todos los clientes en los ultimos dias (sin exponer datos de nadie) y se toman sus datos vigentes
 * del catalogo. Si hay pocas compras, la lista se completa con productos destacados del catalogo
 * (uno por servicio), para que la seccion nunca quede vacia.
 */
@Service
@Slf4j
public class ProductosPopularesService {

    static final int CODIGO_EXITO = 0;
    static final String MENSAJE_EXITO = "Exito";
    static final int CANTIDAD = 8;
    /** Productos del catalogo que se revisan para completar la lista con destacados. */
    private static final int REVISION_DESTACADOS = 200;

    private final TransaccionRepository transaccionRepository;
    private final CatProductoRepository catalogo;
    private final GestoPagoProductoMapper mapper;
    private final Clock reloj;
    private final int dias;
    private final String urlImagenes;

    public ProductosPopularesService(TransaccionRepository transaccionRepository, CatProductoRepository catalogo,
                                     GestoPagoProductoMapper mapper, Clock reloj,
                                     @Value("${onboarding.productos.populares-dias:90}") int dias,
                                     @Value("${gestopago.imagenes.url-base:" + ProductoServiceImpl.URL_IMAGENES_DEFAULT + "}")
                                     String urlImagenes) {
        this.transaccionRepository = transaccionRepository;
        this.catalogo = catalogo;
        this.mapper = mapper;
        this.reloj = reloj;
        this.dias = dias;
        this.urlImagenes = urlImagenes.endsWith("/") ? urlImagenes : urlImagenes + "/";
    }

    public ProductosResponse consultar() {
        Map<Integer, Long> solicitudes = new LinkedHashMap<>();
        transaccionRepository.masSolicitados(OffsetDateTime.now(reloj).minusDays(dias), PageRequest.of(0, CANTIDAD))
                .forEach(p -> solicitudes.put(p.getIdProducto(), p.getSolicitudes()));

        List<ProductoResponse> productos = new ArrayList<>();
        try {
            // Los productos que ya no estan en el catalogo vigente se omiten
            Map<Integer, CatProducto> vigentes = catalogo.findAllById(solicitudes.keySet()).stream()
                    .collect(Collectors.toMap(CatProducto::getIdProducto, Function.identity()));
            solicitudes.forEach((id, total) -> {
                CatProducto producto = vigentes.get(id);
                if (producto != null) productos.add(respuesta(producto, total));
            });
            if (productos.size() < CANTIDAD) completarConDestacados(productos);
        } catch (DataAccessException e) {
            log.error("Fallo al consultar los productos populares: tipo={}", e.getClass().getSimpleName());
            throw new CatalogoProductosException("El catalogo de productos no esta disponible", e);
        }

        ProductosResponse response = new ProductosResponse();
        response.setCodigo(CODIGO_EXITO);
        response.setMensaje(MENSAJE_EXITO);
        response.setProductos(productos);
        return response;
    }

    /** Un producto por servicio que aun no este en la lista, en el orden del catalogo. */
    private void completarConDestacados(List<ProductoResponse> productos) {
        Set<Integer> servicios = new HashSet<>();
        Set<Integer> incluidos = new HashSet<>();
        productos.forEach(p -> {
            servicios.add(p.getIdServicio());
            incluidos.add(p.getIdProducto());
        });
        for (CatProducto producto : catalogo.findAll(
                PageRequest.of(0, REVISION_DESTACADOS, Sort.by("servicio", "nombre"))).getContent()) {
            if (productos.size() >= CANTIDAD) return;
            if (!incluidos.contains(producto.getIdProducto()) && servicios.add(producto.getIdServicio())) {
                productos.add(respuesta(producto, 0L));
            }
        }
    }

    private ProductoResponse respuesta(CatProducto producto, long totalSolicitudes) {
        ProductoResponse response = mapper.toResponse(producto);
        response.setSolicitudes(totalSolicitudes);
        if (producto.getIdServicio() != null) response.setImagenUrl(urlImagenes + producto.getIdServicio() + ".png");
        return response;
    }
}
