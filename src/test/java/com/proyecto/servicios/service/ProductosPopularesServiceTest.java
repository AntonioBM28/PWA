package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.mongo.CatProducto;
import com.proyecto.servicios.exception.CatalogoProductosException;
import com.proyecto.servicios.mapper.GestoPagoProductoMapper;
import com.proyecto.servicios.model.ProductoResponse;
import com.proyecto.servicios.repositorys.mongo.CatProductoRepository;
import com.proyecto.servicios.repositorys.onboarding.TransaccionRepository;
import com.proyecto.servicios.service.Impl.ProductoServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductosPopularesServiceTest {

    private static final Instant AHORA = Instant.parse("2026-11-28T18:00:00Z");

    @Mock
    private TransaccionRepository transaccionRepository;
    @Mock
    private CatProductoRepository catalogo;

    private ProductosPopularesService service;

    @BeforeEach
    void setUp() {
        GestoPagoProductoMapper mapper = Mappers.getMapper(GestoPagoProductoMapper.class);
        service = new ProductosPopularesService(transaccionRepository, catalogo, mapper,
                Clock.fixed(AHORA, ZoneOffset.UTC), 90, ProductoServiceImpl.URL_IMAGENES_DEFAULT);
    }

    @Test
    void ordenaPorSolicitudesYCuentaSoloLosUltimos90Dias() {
        List<CatProducto> ocho = IntStream.rangeClosed(1, 8).mapToObj(i -> producto(i, i)).toList();
        when(transaccionRepository.masSolicitados(any(), any())).thenReturn(
                IntStream.rangeClosed(1, 8).mapToObj(i -> solicitado(9 - i, 100L - i)).toList());
        when(catalogo.findAllById(anyIterable())).thenReturn(ocho);

        List<ProductoResponse> productos = service.consultar().getProductos();

        assertEquals(List.of(8, 7, 6, 5, 4, 3, 2, 1), productos.stream().map(ProductoResponse::getIdProducto).toList());
        assertEquals(99L, productos.get(0).getSolicitudes());
        assertEquals(ProductoServiceImpl.URL_IMAGENES_DEFAULT + "8.png", productos.get(0).getImagenUrl());
        ArgumentCaptor<OffsetDateTime> desde = ArgumentCaptor.forClass(OffsetDateTime.class);
        ArgumentCaptor<Pageable> pagina = ArgumentCaptor.forClass(Pageable.class);
        verify(transaccionRepository).masSolicitados(desde.capture(), pagina.capture());
        assertEquals(OffsetDateTime.ofInstant(AHORA, ZoneOffset.UTC).minusDays(90), desde.getValue());
        assertEquals(ProductosPopularesService.CANTIDAD, pagina.getValue().getPageSize());
        // Con 8 productos solicitados no hace falta completar con destacados
        verify(catalogo, never()).findAll(any(Pageable.class));
    }

    @Test
    void omiteLosQueYaNoEstanEnElCatalogoYCompletaConUnDestacadoPorServicio() {
        when(transaccionRepository.masSolicitados(any(), any()))
                .thenReturn(List.of(solicitado(10, 5L), solicitado(99, 3L)));
        when(catalogo.findAllById(anyIterable())).thenReturn(List.of(producto(10, 1)));
        when(catalogo.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(
                producto(10, 1), producto(11, 1), producto(20, 2), producto(21, 2), producto(30, 3))));

        List<ProductoResponse> productos = service.consultar().getProductos();

        assertEquals(List.of(10, 20, 30), productos.stream().map(ProductoResponse::getIdProducto).toList());
        assertEquals(List.of(5L, 0L, 0L), productos.stream().map(ProductoResponse::getSolicitudes).toList());
    }

    @Test
    void sinComprasMuestraDestacados() {
        when(transaccionRepository.masSolicitados(any(), any())).thenReturn(List.of());
        when(catalogo.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(producto(1, 1), producto(2, 2))));

        assertEquals(2, service.consultar().getProductos().size());
    }

    @Test
    void siFallaMongoRespondeCatalogoNoDisponible() {
        when(transaccionRepository.masSolicitados(any(), any())).thenReturn(List.of());
        when(catalogo.findAllById(anyIterable())).thenThrow(new DataAccessResourceFailureException("sin conexion"));

        assertThrows(CatalogoProductosException.class, () -> service.consultar());
    }

    private static TransaccionRepository.ProductoSolicitado solicitado(int idProducto, long solicitudes) {
        return new TransaccionRepository.ProductoSolicitado() {
            @Override
            public Integer getIdProducto() {
                return idProducto;
            }

            @Override
            public Long getSolicitudes() {
                return solicitudes;
            }
        };
    }

    private static CatProducto producto(int idProducto, int idServicio) {
        CatProducto producto = new CatProducto();
        producto.setIdProducto(idProducto);
        producto.setIdServicio(idServicio);
        producto.setNombre("Producto " + idProducto);
        producto.setServicio("Servicio " + idServicio);
        producto.setPrecio(new BigDecimal("50.00"));
        producto.setTipoFront(1);
        return producto;
    }
}
